package com.xiaoliang.simukraft.employment.service;

import com.mojang.logging.LogUtils;
import com.xiaoliang.simukraft.building.CommercialBuildingConfig;
import com.xiaoliang.simukraft.building.CommercialBuildingManager;
import com.xiaoliang.simukraft.building.ControlBoxDataManager;
import com.xiaoliang.simukraft.building.IndustrialBuildingManager;
import com.xiaoliang.simukraft.building.MedicalBuildingManager;
import com.xiaoliang.simukraft.employment.domain.EmploymentAssignment;
import com.xiaoliang.simukraft.employment.domain.EmploymentStatus;
import com.xiaoliang.simukraft.employment.domain.JobType;
import com.xiaoliang.simukraft.employment.domain.WorkBlockType;
import com.xiaoliang.simukraft.entity.CustomEntity;
import com.xiaoliang.simukraft.entity.WorkStatus;
import com.xiaoliang.simukraft.event.WorldEvents;
import com.xiaoliang.simukraft.init.ModBlocks;
import com.xiaoliang.simukraft.job.core.JobRuntimeService;
import com.xiaoliang.simukraft.job.jobs.doctor.DoctorWorkService;
import com.xiaoliang.simukraft.job.jobs.farmer.FarmerWorkService;
import com.xiaoliang.simukraft.job.jobs.industrialgeneric.IndustrialWorkHandler;
import com.xiaoliang.simukraft.job.jobs.planner.PlannerWorkService;
import com.xiaoliang.simukraft.network.EmploymentSnapshotPacket;
import com.xiaoliang.simukraft.network.EmploymentStateChangedPacket;
import com.xiaoliang.simukraft.network.NPCWorkStatusPacket;
import com.xiaoliang.simukraft.network.NetworkManager;
import com.xiaoliang.simukraft.network.SyncBuildBoxHireStatusPacket;
import com.xiaoliang.simukraft.network.SyncFarmlandDataPacket;
import com.xiaoliang.simukraft.network.SyncLogisticsHireStatusPacket;
import com.xiaoliang.simukraft.network.SyncWorkBlockHireStatusPacket;
import com.xiaoliang.simukraft.planning.PlanningTaskManager;
import com.xiaoliang.simukraft.utils.CityMessageUtils;
import com.xiaoliang.simukraft.utils.FileUtils;
import com.xiaoliang.simukraft.utils.NPCDataManager;
import com.xiaoliang.simukraft.utils.NPCEntityLocator;
import com.xiaoliang.simukraft.world.BuildBoxHiredData;
import com.xiaoliang.simukraft.world.CommercialHiredData;
import com.xiaoliang.simukraft.world.ConstructionTaskData;
import com.xiaoliang.simukraft.world.FarmlandHiredData;
import com.xiaoliang.simukraft.world.IndustrialHiredData;
import com.xiaoliang.simukraft.world.LogisticsHiredData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;

import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiPredicate;

/**
 * 服务端雇佣动作协调器。
 * 统一承载雇佣/解雇命令执行、NPC 副作用、历史存储兼容清理和状态广播，
 * 避免服务端业务类反向依赖网络包类。
 */
@SuppressWarnings("null")
public final class EmploymentActionHandler {
    private static final Logger LOGGER = LogUtils.getLogger();

    private final EmploymentService employmentService;
    private final EmploymentQueryService queryService;
    private final BiPredicate<MinecraftServer, UUID> pregnancyChecker;
    private final LegacyCleanupGateway legacyGateway;

    EmploymentActionHandler(EmploymentService employmentService,
                            EmploymentQueryService queryService,
                            BiPredicate<MinecraftServer, UUID> pregnancyChecker,
                            LegacyCleanupGateway legacyGateway) {
        this.employmentService = Objects.requireNonNull(employmentService);
        this.queryService = Objects.requireNonNull(queryService);
        this.pregnancyChecker = Objects.requireNonNull(pregnancyChecker);
        this.legacyGateway = Objects.requireNonNull(legacyGateway);
    }

    private static EmploymentActionHandler forServer(MinecraftServer server) {
        DefaultEmploymentService service = EmploymentServices.get(server);
        return new EmploymentActionHandler(
                service,
                service,
                NPCDataManager::isNPCPregnantOrInLabor,
                DefaultLegacyCleanupGateway.INSTANCE
        );
    }

    public static void handlePlayerCommand(@Nullable ServerPlayer player, @Nullable EmploymentActionRequest request) {
        if (player == null || request == null || request.action() == null) {
            return;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }

        String actualDimension = request.dimensionId() == null || request.dimensionId().isBlank()
                ? player.serverLevel().dimension().location().toString()
                : request.dimensionId();

        EmploymentActionHandler handler = forServer(server);
        LOGGER.debug("[EmploymentActionHandler] action={}, npcUuid={}, workplacePos={}, workBlockType={}, jobType={}",
                request.action(), request.npcUuid(), request.workplacePos(), request.workBlockType(), request.jobType());

        EmploymentResult result = handler.executeWithRetry(request, actualDimension, server);

        LOGGER.debug("[EmploymentActionHandler] result success={}, code={}, message={}",
                result.success(), result.code(), result.message());

        Optional<EmploymentAssignment> snapshot = handler.resolveSnapshot(request, actualDimension);

        NetworkManager.sendToPlayer(
                new EmploymentSnapshotPacket(
                        result.success(),
                        result.code().name(),
                        result.message(),
                        snapshot.orElse(null),
                        actualDimension,
                        request.workplacePos()
                ),
                player
        );

        if (result.success() && result.assignment() != null) {
            JobRuntimeService.get().invalidateAssignmentCache();
            LOGGER.debug("[EmploymentActionHandler] applying side effects for assignment={}", result.assignment());
            applyNpcSideEffects(server, result.assignment(), request.action(), request.workplacePos(), request.jobType(), true);

            var stateChanged = new EmploymentStateChangedPacket(result.assignment());
            server.getPlayerList().getPlayers().forEach(p -> NetworkManager.sendToPlayer(stateChanged, p));

            String npcName = NPCDataManager.getNPCNameByUUID(server, result.assignment().npcUuid());
            WorkStatus broadcastStatus = resolveBroadcastStatus(request.action(), result.assignment().jobType());
            String broadcastJob = resolveBroadcastJob(result.assignment(), request.jobType());

            server.getPlayerList().getPlayers().forEach(p ->
                    NetworkManager.sendToPlayer(
                            new NPCWorkStatusPacket(
                                    result.assignment().npcUuid(),
                                    broadcastStatus,
                                    result.assignment().workplacePos(),
                                    npcName,
                                    broadcastJob
                            ),
                            p
                    )
            );

            broadcastLegacyClientSync(server, result.assignment(), npcName, broadcastJob, request.action());
        }
    }

    public static void applyFireSideEffectsAndBroadcast(@Nullable MinecraftServer server,
                                                        @Nullable EmploymentAssignment assignment,
                                                        boolean sendDefaultCityMessage) {
        if (server == null || assignment == null) {
            return;
        }
        JobRuntimeService.get().invalidateAssignmentCache();
        String legacyJob = LegacyJobTypeMapper.toLegacy(assignment.jobType());
        applyNpcSideEffects(server, assignment, EmploymentAction.FIRE_BY_NPC, assignment.workplacePos(), legacyJob, sendDefaultCityMessage);

        EmploymentStateChangedPacket stateChanged = new EmploymentStateChangedPacket(assignment);
        server.getPlayerList().getPlayers().forEach(player -> NetworkManager.sendToPlayer(stateChanged, player));

        BlockPos workplacePos = assignment.workplacePos();
        if (workplacePos != null) {
            String foundNpcName = NPCDataManager.getNPCNameByUUID(server, assignment.npcUuid());
            final String npcName = foundNpcName == null ? "" : foundNpcName;
            server.getPlayerList().getPlayers().forEach(player ->
                    NetworkManager.sendToPlayer(
                            new NPCWorkStatusPacket(
                                    assignment.npcUuid(),
                                    WorkStatus.IDLE,
                                    workplacePos,
                                    npcName,
                                    "unemployed"
                            ),
                            player
                    )
            );
            broadcastLegacyClientSync(server, assignment, npcName, "unemployed", EmploymentAction.FIRE_BY_NPC);
        }
    }

    EmploymentResult executeWithRetry(EmploymentActionRequest request, String actualDimension, @Nullable MinecraftServer server) {
        EmploymentResult initialResult = executeCommand(request, actualDimension, server);
        if (!initialResult.success() && initialResult.code() == EmploymentErrorCode.NPC_ALREADY_ASSIGNED) {
            LOGGER.debug("[EmploymentActionHandler] NPC already assigned, retrying after legacy cleanup. npcUuid={}", request.npcUuid());
            legacyGateway.cleanupAllLegacyDataByNpc(server, request.npcUuid());
            employmentService.fireByNpc(new EmploymentCommands.FireByNpcCommand(request.npcUuid()));
            return executeCommand(request, actualDimension, server);
        }
        return initialResult;
    }

    private EmploymentResult executeCommand(EmploymentActionRequest request, String actualDimension, @Nullable MinecraftServer server) {
        return switch (request.action()) {
            case HIRE -> executeHire(request, actualDimension, server);
            case FIRE_BY_NPC -> {
                EmploymentResult result = employmentService.fireByNpc(new EmploymentCommands.FireByNpcCommand(request.npcUuid()));
                if (!result.success() && request.npcUuid() != null && server != null) {
                    EmploymentResult legacyResult = legacyGateway.cleanupLegacyDataByNpcAndCreateAssignment(server, request.npcUuid(), actualDimension);
                    if (legacyResult != null) {
                        yield legacyResult;
                    }
                    legacyGateway.cleanupAllLegacyDataByNpc(server, request.npcUuid());
                    EmploymentResult orphanTaskResult = legacyGateway.cleanupOrphanConstructionTask(server, request.npcUuid(), actualDimension);
                    if (orphanTaskResult != null) {
                        yield orphanTaskResult;
                    }
                }
                yield result;
            }
            case FIRE_BY_WORKPLACE -> {
                EmploymentResult result = employmentService.fireByWorkplace(new EmploymentCommands.FireByWorkplaceCommand(actualDimension, request.workplacePos()));
                if (!result.success() && request.workplacePos() != null && server != null) {
                    EmploymentResult legacyResult = legacyGateway.cleanupLegacyDataByWorkplaceAndCreateAssignment(server, request.workplacePos(), actualDimension);
                    if (legacyResult != null) {
                        yield legacyResult;
                    }
                }
                yield result;
            }
            case QUERY_SNAPSHOT -> EmploymentResult.ok("Snapshot queried", null);
        };
    }

    private EmploymentResult executeHire(EmploymentActionRequest request, String actualDimension, @Nullable MinecraftServer server) {
        if (request.npcUuid() == null || request.workplacePos() == null) {
            LOGGER.debug("[EmploymentActionHandler] executeHire aborted because npcUuid/workplacePos is null");
            return EmploymentResult.error(EmploymentErrorCode.INVALID_COMMAND, "npcUuid/workplacePos required for HIRE");
        }
        if (pregnancyChecker.test(server, request.npcUuid())) {
            return EmploymentResult.error(EmploymentErrorCode.INVALID_COMMAND, "NPC is pregnant or in labor");
        }

        WorkBlockType resolvedType = WorkBlockType.fromLegacyKey(request.workBlockType());
        LOGGER.debug("[EmploymentActionHandler] resolved workBlockType {} -> {}", request.workBlockType(), resolvedType);
        if (resolvedType == null) {
            return EmploymentResult.error(EmploymentErrorCode.INVALID_WORKBLOCK, "Unknown work block type: " + request.workBlockType());
        }

        JobType resolvedJob = LegacyJobTypeMapper.fromLegacy(request.jobType(), request.workBlockType());
        LOGGER.debug("[EmploymentActionHandler] resolved jobType {} -> {}", request.jobType(), resolvedJob);
        return employmentService.hire(new EmploymentCommands.HireCommand(
                request.npcUuid(),
                actualDimension,
                request.workplacePos(),
                resolvedType,
                resolvedJob
        ));
    }

    Optional<EmploymentAssignment> resolveSnapshot(EmploymentActionRequest request, String actualDimension) {
        if (request.workplacePos() == null) {
            return Optional.empty();
        }

        WorkBlockType resolvedType = WorkBlockType.fromLegacyKey(request.workBlockType());
        if (resolvedType == WorkBlockType.BUILD_BOX) {
            JobType resolvedJob = LegacyJobTypeMapper.fromLegacy(request.jobType(), request.workBlockType());
            return queryService.findByWorkplaceAndJob(actualDimension, request.workplacePos(), resolvedJob);
        }

        return queryService.findByWorkplace(actualDimension, request.workplacePos());
    }

    static WorkStatus resolveBroadcastStatus(EmploymentAction action, JobType jobType) {
        if (action == EmploymentAction.FIRE_BY_NPC || action == EmploymentAction.FIRE_BY_WORKPLACE) {
            return WorkStatus.IDLE;
        }
        return WorkStatus.WORKING;
    }

    static String resolveBroadcastJob(EmploymentAssignment assignment, @Nullable String rawJobType) {
        if (assignment.jobType() == JobType.COMMERCIAL_GENERIC && rawJobType != null && !rawJobType.isBlank()) {
            return rawJobType;
        }
        return LegacyJobTypeMapper.toLegacy(assignment.jobType());
    }

    static String resolveFireMessageKey(JobType jobType) {
        String legacyJob = LegacyJobTypeMapper.toLegacy(jobType);
        if (CommercialBuildingManager.isCommercialJobType(legacyJob)) {
            return "message.simukraft.commercial_employee.fired";
        }
        return switch (legacyJob) {
            case "builder" -> "message.simukraft.builder.fired";
            case "planner" -> "message.simukraft.planner.fired";
            case "farmer" -> "message.simukraft.farmer.fired";
            case "shepherd", "butcher" -> "message.simukraft.industrial_employee.fired";
            case "doctor" -> "message.simukraft.doctor.fired";
            case "warehouse_manager" -> "message.simukraft.warehouse_manager.fired";
            default -> "message.simukraft.builder.fired";
        };
    }

    @Nullable
    static String resolveHireMessageKey(WorkBlockType workBlockType, String npcJob) {
        String messageKey;
        if (CommercialBuildingManager.isCommercialJobType(npcJob)) {
            messageKey = "message.simukraft.commercial_employee.hired";
        } else {
            messageKey = switch (npcJob) {
                case "builder" -> "message.simukraft.builder.hired";
                case "planner" -> "message.simukraft.planner.hired";
                case "farmer" -> "message.simukraft.farmer.hired";
                case "shepherd", "butcher" -> "message.simukraft.industrial_employee.hired";
                case "doctor" -> "message.simukraft.doctor.hired";
                case "warehouse_manager" -> "message.simukraft.warehouse_manager.hired";
                default -> null;
            };
        }

        if (messageKey == null && workBlockType == WorkBlockType.INDUSTRIAL_CONTROL_BOX) {
            messageKey = "message.simukraft.industrial_employee.hired";
        }
        return messageKey;
    }

    private static void applyNpcSideEffects(MinecraftServer server,
                                            EmploymentAssignment assignment,
                                            EmploymentAction action,
                                            @Nullable BlockPos targetPos,
                                            @Nullable String requestedJobType,
                                            boolean sendDefaultCityMessage) {
        LOGGER.info("[EmploymentActionHandler] applyNpcSideEffects action={}, workBlockType={}, jobType={}",
                action, assignment.workBlockType(), assignment.jobType());
        CustomEntity npc = BuildBoxHiredData.findNPCByUuid(server, assignment.npcUuid());
        if (action == EmploymentAction.HIRE && npc == null) {
            npc = tryRestoreNpcEntityForHire(server, assignment);
        }
        LOGGER.info("[EmploymentActionHandler] side-effect npc resolved={}, npcUuid={}", npc != null, assignment.npcUuid());

        if (action == EmploymentAction.FIRE_BY_NPC || action == EmploymentAction.FIRE_BY_WORKPLACE) {
            // 1. 物流系统仍保留独立存储，其余职业关系已统一到 v2 仓储
            cleanupLegacyDataOnFire(server, assignment.npcUuid(), assignment);
            WorldEvents.clearPendingEmploymentRestoration(assignment.npcUuid(), assignment.workBlockType());
            syncFarmlandClientStateOnFire(server, assignment);

            if (assignment.jobType() == JobType.DOCTOR) {
                DoctorWorkService.INSTANCE.clearDoctorState(assignment.npcUuid());
            }

            // 2. 取消规划师活跃任务
            if (assignment.jobType() == JobType.PLANNER) {
                for (ServerLevel level : server.getAllLevels()) {
                    var taskManager = PlanningTaskManager.get(level);
                    var activeTask = taskManager.getActiveTaskByNpc(assignment.npcUuid());
                    if (activeTask != null) {
                        taskManager.cancelTask(activeTask.getTaskId());
                        PlannerWorkService.INSTANCE.removePlanningTask(server, activeTask.getTaskId());
                        LOGGER.info("[EmploymentActionHandler] 规划师 {} 被解雇，规划任务已取消", assignment.npcUuid().toString().substring(0, 8));
                    }
                }
                PlannerWorkService.INSTANCE.removePlanningTaskByNpc(server, assignment.npcUuid());
            }

            // 2.5. 取消建筑师建造任务
            if (assignment.jobType() == JobType.BUILDER) {
                if (npc != null) {
                    var constructionTask = npc.getConstructionTask();
                    if (constructionTask != null && !constructionTask.isCompleted()) {
                        constructionTask.cancel();
                    }
                    npc.setConstructionTask(null);
                    LOGGER.info("[EmploymentActionHandler] 建筑师 {} 被解雇，建造任务已取消", npc.getFullName());
                }
                ConstructionTaskData.removeTask(server, assignment.npcUuid());
            }

            // 3. 物流仓库：清除 npcUuid - 照抄建筑盒模式
            if (assignment.workBlockType() == WorkBlockType.LOGISTICS_SERVER_BOX) {
                var syncPacket = new SyncLogisticsHireStatusPacket(
                        assignment.workplacePos(), null,
                        null, null
                );
                server.getPlayerList().getPlayers().forEach(p ->
                        NetworkManager.sendToPlayer(syncPacket, p)
                );
            }

            // 4. NPC实体副作用
            if (npc != null) {
                npc.setWorkStatus(WorkStatus.IDLE);
                npc.setJob("unemployed");
                npc.resetToIdle();
                npc.setItemInHand(npc.getUsedItemHand(), ItemStack.EMPTY);
                NPCDataManager.saveJobData(npc);

                // 5. 发送解雇消息到城市群组（根据职业类型使用不同的本地化键）
                String fireMessageKey = resolveFireMessageKey(assignment.jobType());
                if (sendDefaultCityMessage) {
                    Component npcName = npc.getCustomName() != null ? npc.getCustomName() : Component.literal(npc.getFullName());
                    Component fireMsg = Component.translatable(fireMessageKey, npcName)
                            .withStyle(style -> style.withColor(0xFF5555));
                    CityMessageUtils.sendToCityGroup(server, npc.getCityId(), fireMsg);
                }
            } else {
                // NPC未加载，直接修改jobdata.sk文件
                LOGGER.info("[EmploymentActionHandler] NPC未加载，直接修改jobdata.sk文件 - NPC: {}",
                        assignment.npcUuid().toString().substring(0, 8));
                String npcId = NPCDataManager.getNPCIdByUUID(server, assignment.npcUuid());
                if (npcId != null) {
                    NPCDataManager.saveJobData(server, npcId, "idle", "unemployed");
                    LOGGER.info("[EmploymentActionHandler] 已设置NPC为空闲状态 - NPC ID: {}", npcId);
                } else {
                    LOGGER.warn("[EmploymentActionHandler] 无法找到NPC ID，无法设置空闲状态 - UUID: {}",
                            assignment.npcUuid().toString().substring(0, 8));
                }
            }
            return;
        }

        // HIRE path
        // 1. 物流系统仍保留独立存储，其余职业关系已统一到 v2 仓储
        writeLegacyDataOnHire(server, assignment);

        // 2. NPC实体副作用
        if (npc == null) {
            LOGGER.warn("[EmploymentActionHandler] hire side-effects skipped because npc entity could not be restored. npcUuid={}", assignment.npcUuid());
            return;
        }

        String legacyJob = LegacyJobTypeMapper.toLegacy(assignment.jobType());
        String npcJob = resolveNpcJobForHire(server, assignment, requestedJobType, legacyJob);

        LOGGER.debug("[EmploymentActionHandler] set npc status=WORKING, npcJob={}, sourceJobType={}, legacyJob={}",
                npcJob, requestedJobType, legacyJob);
        npc.setWorkStatus(WorkStatus.WORKING);
        npc.setJob(npcJob);

        if (assignment.workBlockType() == WorkBlockType.BUILD_BOX && npc.level() instanceof ServerLevel serverLevel) {
            spawnBuildBoxHireSuccessParticles(serverLevel, npc.blockPosition(), assignment.workplacePos());
        }

        if (targetPos != null) {
            LOGGER.debug("[EmploymentActionHandler] schedule hire arrival teleport to {}", targetPos);
            npc.scheduleHireArrivalTeleport(targetPos);
        } else {
            LOGGER.debug("[EmploymentActionHandler] targetPos is null, skip hire arrival teleport");
        }

        // 3. 根据职业设置手持物品
        ItemStack heldItem = resolveHeldItemForHire(npcJob, legacyJob);
        npc.setItemInHand(npc.getUsedItemHand(), heldItem);

        NPCDataManager.saveJobData(npc);

        // 4. 发送雇佣消息到城市群组
        String messageKey = resolveHireMessageKey(assignment.workBlockType(), npcJob);
        if (messageKey != null) {
            Component npcName = npc.getCustomName() != null ? npc.getCustomName() : Component.literal(npc.getFullName());
            Component msg = Component.translatable(messageKey, npcName)
                    .withStyle(style -> style.withColor(0x55FF55));
            CityMessageUtils.sendToCityGroup(server, npc.getCityId(), msg);
        }

        // 5. 工业建筑特殊逻辑
        if (targetPos != null) {
            var block = npc.level().getBlockState(targetPos).getBlock();
            if (block == ModBlocks.INDUSTRIAL_CONTROL_BOX.get()) {
                String buildingFileName = IndustrialWorkHandler.getBuildingFileName(
                        (ServerLevel) npc.level(), targetPos);
                IndustrialWorkHandler.onIndustrialNpcHired(
                        npc, (ServerLevel) npc.level(), targetPos,
                        buildingFileName != null ? buildingFileName : "industrial");
            }
        }

        // 6. 物流仓库：同步 npcUuid - 照抄建筑盒模式
        if (assignment.workBlockType() == WorkBlockType.LOGISTICS_SERVER_BOX && targetPos != null) {
            var syncPacket = new SyncLogisticsHireStatusPacket(
                    targetPos, assignment.npcUuid(),
                    null, null
            );
            server.getPlayerList().getPlayers().forEach(p ->
                    NetworkManager.sendToPlayer(syncPacket, p)
            );
        }
    }

    private static String resolveNpcJobForHire(MinecraftServer server,
                                               EmploymentAssignment assignment,
                                               @Nullable String requestedJobType,
                                               String legacyJob) {
        if (assignment.workBlockType() == WorkBlockType.COMMERCIAL_CONTROL_BOX) {
            if (requestedJobType != null && !requestedJobType.isBlank() && !"shopkeeper".equals(requestedJobType)) {
                LOGGER.debug("[EmploymentActionHandler] commercial job using provided jobType: {}", requestedJobType);
                return requestedJobType;
            }
            String buildingFileName = FileUtils.readCommercialBuildingFileNameCached(server, assignment.workplacePos());
            String jobTypeFromConfig = readJobTypeFromCommercialConfig(buildingFileName);
            String resolved = jobTypeFromConfig != null ? jobTypeFromConfig : legacyJob;
            LOGGER.debug("[EmploymentActionHandler] commercial job resolved to {} from {}", resolved, buildingFileName);
            return resolved;
        }
        if (assignment.workBlockType() == WorkBlockType.INDUSTRIAL_CONTROL_BOX) {
            if (requestedJobType != null && !requestedJobType.isBlank()) {
                LOGGER.debug("[EmploymentActionHandler] industrial job using provided jobType: {}", requestedJobType);
                return requestedJobType;
            }
            String buildingFileName = FileUtils.readIndustrialBuildingFileNameCached(server, assignment.workplacePos());
            String jobTypeFromConfig = readJobTypeFromIndustrialConfig(buildingFileName);
            String resolved = jobTypeFromConfig != null ? jobTypeFromConfig : legacyJob;
            LOGGER.debug("[EmploymentActionHandler] industrial job resolved to {} from {}", resolved, buildingFileName);
            return resolved;
        }
        if (assignment.workBlockType() == WorkBlockType.OTHER_CONTROL_BOX) {
            String buildingFileName = readOtherBuildingFileName(server, assignment.workplacePos());
            var medicalConfig = MedicalBuildingManager.getConfig(buildingFileName);
            if (medicalConfig != null && medicalConfig.isDoctorJob()) {
                return medicalConfig.jobType();
            }
            if (requestedJobType != null && !requestedJobType.isBlank()) {
                return requestedJobType;
            }
            return legacyJob;
        }
        if (assignment.jobType() == JobType.COMMERCIAL_GENERIC && requestedJobType != null && !requestedJobType.isBlank()) {
            return requestedJobType;
        }
        return legacyJob;
    }

    private static ItemStack resolveHeldItemForHire(String npcJob, String legacyJob) {
        ItemStack heldItem = ItemStack.EMPTY;
        if (CommercialBuildingManager.isCommercialJobType(npcJob)) {
            List<CommercialBuildingConfig> configs = CommercialBuildingManager.getConfigsByJobType(npcJob);
            if (!configs.isEmpty()) {
                String heldItemId = configs.get(0).getHeldItem();
                if (heldItemId != null && !heldItemId.isEmpty()) {
                    try {
                        ResourceLocation itemId = ResourceLocation.tryParse(heldItemId);
                        if (itemId != null) {
                            var item = ForgeRegistries.ITEMS.getValue(itemId);
                            heldItem = item != null ? new ItemStack(item) : ItemStack.EMPTY;
                        }
                    } catch (Exception e) {
                        // 解析失败，使用默认物品
                    }
                }
            }
        }

        if (heldItem.isEmpty()) {
            heldItem = switch (legacyJob) {
                case "builder" -> new ItemStack(Items.COBBLESTONE);
                case "planner" -> new ItemStack(Items.IRON_SHOVEL);
                case "shepherd" -> new ItemStack(Items.SHEARS);
                case "butcher" -> new ItemStack(Items.GOLDEN_AXE);
                case "farmer" -> new ItemStack(Items.STONE_HOE);
                case "doctor" -> new ItemStack(Items.POTION);
                case "warehouse_manager" -> new ItemStack(Items.BOOK);
                default -> ItemStack.EMPTY;
            };
        }
        return heldItem;
    }

    private static void spawnBuildBoxHireSuccessParticles(ServerLevel level, BlockPos npcPos, BlockPos workplacePos) {
        if (level == null) {
            return;
        }

        spawnHappyVillagerParticles(level, npcPos);
        if (workplacePos != null && !workplacePos.equals(npcPos)) {
            spawnHappyVillagerParticles(level, workplacePos);
        }

        BlockPos soundPos = workplacePos != null ? workplacePos : npcPos;
        if (soundPos != null) {
            level.playSound(
                    null,
                    soundPos,
                    SoundEvents.VILLAGER_CELEBRATE,
                    SoundSource.NEUTRAL,
                    0.7F,
                    1.0F
            );
        }
    }

    private static void spawnHappyVillagerParticles(ServerLevel level, BlockPos pos) {
        if (level == null || pos == null) {
            return;
        }
        level.sendParticles(
                ParticleTypes.HAPPY_VILLAGER,
                pos.getX() + 0.5D,
                pos.getY() + 1.1D,
                pos.getZ() + 0.5D,
                12,
                0.45D,
                0.35D,
                0.45D,
                0.02D
        );
    }

    @Nullable
    private static CustomEntity tryRestoreNpcEntityForHire(MinecraftServer server, EmploymentAssignment assignment) {
        if (server == null || assignment == null) {
            return null;
        }
        return NPCEntityLocator.findNpc(server, assignment.npcUuid(), assignment.workplacePos(), true);
    }

    private static void cleanupLegacyDataOnFire(MinecraftServer server, UUID npcUuid, EmploymentAssignment assignment) {
        try {
            switch (assignment.workBlockType()) {
                case FARMLAND_BOX -> {
                    FarmlandHiredData.loadAllFarmlandData(server);
                    if (FarmlandHiredData.getHiredFarmer(assignment.workplacePos()) != null) {
                        FarmlandHiredData.clearHiredFarmer(assignment.workplacePos());
                        FarmlandHiredData.saveAllFarmlandData(server);
                        LOGGER.info("[EmploymentActionHandler] 清除FarmlandHiredData记录 - NPC: {}, 农田盒: {}",
                                npcUuid.toString().substring(0, 8), assignment.workplacePos());
                    }
                }
                case INDUSTRIAL_CONTROL_BOX -> {
                    var industrialData = IndustrialHiredData.loadHiredEmployees(server);
                    if (industrialData.remove(assignment.workplacePos()) != null) {
                        IndustrialHiredData.saveHiredEmployees(server, industrialData);
                        LOGGER.info("[EmploymentActionHandler] 清除IndustrialHiredData记录 - NPC: {}, 工业盒: {}",
                                npcUuid.toString().substring(0, 8), assignment.workplacePos());
                    }
                }
                case COMMERCIAL_CONTROL_BOX -> CommercialHiredData.clearHiredEmployeesCache();
                case LOGISTICS_SERVER_BOX -> LogisticsHiredData.removeServerBoxHired(server, assignment.workplacePos());
                case BUILD_BOX -> {
                    if (assignment.jobType() == JobType.BUILDER) {
                        var hiredBuilders = BuildBoxHiredData.loadHiredBuilders(server);
                        if (hiredBuilders.remove(assignment.workplacePos()) != null) {
                            BuildBoxHiredData.saveHiredBuilders(server, hiredBuilders);
                            LOGGER.info("[EmploymentActionHandler] 清除BuildBoxHiredData建筑师记录 - NPC: {}, 建筑盒: {}",
                                    npcUuid.toString().substring(0, 8), assignment.workplacePos());
                        }
                    } else if (assignment.jobType() == JobType.PLANNER) {
                        var hiredPlanners = BuildBoxHiredData.loadHiredPlanners(server);
                        if (hiredPlanners.remove(assignment.workplacePos()) != null) {
                            BuildBoxHiredData.saveHiredPlanners(server, hiredPlanners);
                            LOGGER.info("[EmploymentActionHandler] 清除BuildBoxHiredData规划师记录 - NPC: {}, 建筑盒: {}",
                                    npcUuid.toString().substring(0, 8), assignment.workplacePos());
                        }
                    }
                }
                default -> {
                }
            }
        } catch (Exception e) {
            LOGGER.error("[EmploymentActionHandler] legacy cleanup error", e);
        }
    }

    private static void writeLegacyDataOnHire(MinecraftServer server, EmploymentAssignment assignment) {
        try {
            switch (assignment.workBlockType()) {
                case COMMERCIAL_CONTROL_BOX -> CommercialHiredData.clearHiredEmployeesCache();
                case LOGISTICS_SERVER_BOX -> LogisticsHiredData.setServerBoxHired(server, assignment.workplacePos(), assignment.npcUuid());
                default -> {
                }
            }
        } catch (Exception e) {
            LOGGER.error("[EmploymentActionHandler] legacy dual-write error", e);
        }
    }

    @Nullable
    private static String readJobTypeFromCommercialConfig(@Nullable String buildingFileName) {
        try {
            if (buildingFileName != null && !buildingFileName.isEmpty()) {
                var config = CommercialBuildingManager.getConfig(
                        buildingFileName.replace(".sk", "").toLowerCase()
                );
                if (config != null && config.getJobType() != null) {
                    return config.getJobType();
                }
            }
        } catch (Exception e) {
            LOGGER.error("[EmploymentActionHandler] failed to read commercial jobType for {}", buildingFileName, e);
        }
        return null;
    }

    @Nullable
    private static String readJobTypeFromIndustrialConfig(@Nullable String buildingFileName) {
        try {
            if (buildingFileName != null && !buildingFileName.isEmpty()) {
                var config = IndustrialBuildingManager.getConfig(
                        buildingFileName.replace(".sk", "").toLowerCase()
                );
                if (config != null && config.getJobType() != null) {
                    return config.getJobType();
                }
            }
        } catch (Exception e) {
            LOGGER.error("[EmploymentActionHandler] failed to read industrial jobType for {}", buildingFileName, e);
        }
        return null;
    }

    private static void syncFarmlandClientStateOnFire(MinecraftServer server, EmploymentAssignment assignment) {
        if (assignment.workBlockType() != WorkBlockType.FARMLAND_BOX) {
            return;
        }

        BlockPos farmlandPos = assignment.workplacePos();
        FarmlandHiredData.clearHiredFarmer(farmlandPos);
        FarmlandHiredData.clearSelectedCrop(farmlandPos);
        FarmlandHiredData.clearSelectedArea(farmlandPos);
        FarmlandHiredData.clearSelectedPlot(farmlandPos);
        FarmlandHiredData.clearBoundChest(farmlandPos);
        FarmerWorkService.INSTANCE.clearTimers(farmlandPos);
        FarmlandHiredData.saveAllFarmlandData(server);

        SyncFarmlandDataPacket.Response syncPacket = new SyncFarmlandDataPacket.Response(
                farmlandPos,
                null,
                null,
                null,
                0
        );
        server.getPlayerList().getPlayers().forEach(player -> NetworkManager.sendToPlayer(syncPacket, player));
    }

    private static void broadcastLegacyClientSync(MinecraftServer server,
                                                  EmploymentAssignment assignment,
                                                  String npcName,
                                                  String broadcastJob,
                                                  EmploymentAction action) {
        switch (assignment.workBlockType()) {
            case BUILD_BOX -> {
                var service = EmploymentServices.get(server);
                String dimensionId = assignment.dimensionId();

                UUID builderUuid = service.findByWorkplaceAndJob(dimensionId, assignment.workplacePos(), JobType.BUILDER)
                        .map(EmploymentAssignment::npcUuid)
                        .orElse(null);
                UUID plannerUuid = service.findByWorkplaceAndJob(dimensionId, assignment.workplacePos(), JobType.PLANNER)
                        .map(EmploymentAssignment::npcUuid)
                        .orElse(null);

                String builderName = builderUuid != null
                        ? NPCDataManager.getNPCNameByUUID(server, builderUuid)
                        : null;
                String plannerName = plannerUuid != null
                        ? NPCDataManager.getNPCNameByUUID(server, plannerUuid)
                        : null;

                SyncBuildBoxHireStatusPacket syncPacket = new SyncBuildBoxHireStatusPacket(
                        assignment.workplacePos(),
                        builderUuid,
                        plannerUuid,
                        builderName,
                        plannerName
                );
                server.getPlayerList().getPlayers().forEach(player -> NetworkManager.sendToPlayer(syncPacket, player));
            }
            case COMMERCIAL_CONTROL_BOX -> {
                boolean hired = action == EmploymentAction.HIRE;
                String buildingFileName = FileUtils.readCommercialBuildingFileNameCached(server, assignment.workplacePos());
                String syncType = resolveCommercialSyncType(buildingFileName);
                String syncJobType = readJobTypeFromCommercialConfig(buildingFileName);
                if (syncJobType == null || syncJobType.isBlank()) {
                    syncJobType = broadcastJob;
                }
                SyncWorkBlockHireStatusPacket syncPacket = new SyncWorkBlockHireStatusPacket(
                        assignment.workplacePos(),
                        syncType,
                        hired ? assignment.npcUuid() : null,
                        hired ? npcName : null,
                        syncJobType,
                        buildingFileName
                );
                server.getPlayerList().getPlayers().forEach(player -> NetworkManager.sendToPlayer(syncPacket, player));
            }
            case INDUSTRIAL_CONTROL_BOX -> {
                boolean hired = action == EmploymentAction.HIRE;
                String buildingFileName = FileUtils.readIndustrialBuildingFileNameCached(server, assignment.workplacePos());
                String syncJobType = readJobTypeFromIndustrialConfig(buildingFileName);
                if (syncJobType == null || syncJobType.isBlank()) {
                    syncJobType = broadcastJob;
                }
                SyncWorkBlockHireStatusPacket syncPacket = new SyncWorkBlockHireStatusPacket(
                        assignment.workplacePos(),
                        "industrial",
                        hired ? assignment.npcUuid() : null,
                        hired ? npcName : null,
                        syncJobType,
                        buildingFileName
                );
                server.getPlayerList().getPlayers().forEach(player -> NetworkManager.sendToPlayer(syncPacket, player));
            }
            case OTHER_CONTROL_BOX -> {
                boolean hired = action == EmploymentAction.HIRE;
                String buildingFileName = readOtherBuildingFileName(server, assignment.workplacePos());
                String syncJobType = broadcastJob;
                var medicalConfig = MedicalBuildingManager.getConfig(buildingFileName);
                if (medicalConfig != null && medicalConfig.jobType() != null && !medicalConfig.jobType().isBlank()) {
                    syncJobType = medicalConfig.jobType();
                }
                SyncWorkBlockHireStatusPacket syncPacket = new SyncWorkBlockHireStatusPacket(
                        assignment.workplacePos(),
                        "other_control_box",
                        hired ? assignment.npcUuid() : null,
                        hired ? npcName : null,
                        syncJobType,
                        buildingFileName
                );
                server.getPlayerList().getPlayers().forEach(player -> NetworkManager.sendToPlayer(syncPacket, player));
            }
            default -> {
            }
        }
    }

    private static String readOtherBuildingFileName(MinecraftServer server, BlockPos workplacePos) {
        ControlBoxDataManager.ControlBoxData controlBoxData =
                ControlBoxDataManager.readControlBox(server, workplacePos, "other_control_box");
        if (controlBoxData == null || controlBoxData.buildingFileName == null || controlBoxData.buildingFileName.isBlank()) {
            return "";
        }
        return controlBoxData.buildingFileName;
    }

    private static String resolveCommercialSyncType(String buildingFileName) {
        if (buildingFileName != null && !buildingFileName.isBlank()) {
            var config = CommercialBuildingManager.getConfig(buildingFileName.replace(".sk", "").toLowerCase());
            if (config != null) {
                String buildingType = config.getBuildingName();
                if (buildingType != null && !buildingType.isBlank()) {
                    return buildingType;
                }
                if (config.getWorkBlockHint() != null && !config.getWorkBlockHint().isBlank()) {
                    return config.getWorkBlockHint();
                }
            }
        }
        return "commercial";
    }

    interface LegacyCleanupGateway {
        void cleanupAllLegacyDataByNpc(@Nullable MinecraftServer server, UUID npcUuid);

        @Nullable
        EmploymentResult cleanupLegacyDataByNpcAndCreateAssignment(MinecraftServer server, UUID npcUuid, String dimensionId);

        @Nullable
        EmploymentResult cleanupOrphanConstructionTask(MinecraftServer server, UUID npcUuid, String dimensionId);

        @Nullable
        EmploymentResult cleanupLegacyDataByWorkplaceAndCreateAssignment(MinecraftServer server, BlockPos workplacePos, String dimensionId);
    }

    private enum DefaultLegacyCleanupGateway implements LegacyCleanupGateway {
        INSTANCE;

        @Override
        public void cleanupAllLegacyDataByNpc(@Nullable MinecraftServer server, UUID npcUuid) {
            if (server == null || npcUuid == null) {
                return;
            }
            try {
                CommercialHiredData.clearHiredEmployeesCache();
                FarmlandHiredData.loadAllFarmlandData(server);
                boolean farmlandChanged = false;
                for (var entry : new ArrayList<>(FarmlandHiredData.getHiredFarmers().entrySet())) {
                    if (entry.getValue().equals(npcUuid)) {
                        FarmlandHiredData.clearHiredFarmer(entry.getKey());
                        farmlandChanged = true;
                    }
                }
                if (farmlandChanged) {
                    FarmlandHiredData.saveAllFarmlandData(server);
                }

                var industrialData = IndustrialHiredData.loadHiredEmployees(server);
                boolean industrialChanged = industrialData.entrySet().removeIf(entry -> entry.getValue().getNpcUuid().equals(npcUuid));
                if (industrialChanged) {
                    IndustrialHiredData.saveHiredEmployees(server, industrialData);
                }

                BlockPos logisticsPos = LogisticsHiredData.findByNpcUuid(server, npcUuid);
                if (logisticsPos != null) {
                    LogisticsHiredData.removeServerBoxHired(server, logisticsPos);
                }
            } catch (Exception e) {
                LOGGER.error("[EmploymentActionHandler] legacy full cleanup error", e);
            }
        }

        @Override
        @Nullable
        public EmploymentResult cleanupLegacyDataByNpcAndCreateAssignment(MinecraftServer server, UUID npcUuid, String dimensionId) {
            try {
                var hiredBuilders = BuildBoxHiredData.loadHiredBuilders(server);
                for (var entry : hiredBuilders.entrySet()) {
                    if (entry.getValue().equals(npcUuid)) {
                        BlockPos buildBoxPos = entry.getKey();
                        LOGGER.info("[EmploymentActionHandler] 在BuildBoxHiredData中找到建筑师记录，执行legacy解雇清理 - NPC: {}, 建筑盒: {}",
                                npcUuid.toString().substring(0, 8), buildBoxPos);
                        hiredBuilders.remove(buildBoxPos);
                        BuildBoxHiredData.saveHiredBuilders(server, hiredBuilders);
                        CustomEntity npc = BuildBoxHiredData.findNPCByUuid(server, npcUuid);
                        if (npc != null && npc.getConstructionTask() != null) {
                            var constructionTask = npc.getConstructionTask();
                            if (!constructionTask.isCompleted()) {
                                constructionTask.cancel();
                            }
                            npc.setConstructionTask(null);
                            ConstructionTaskData.removeTask(server, npcUuid);
                            LOGGER.info("[EmploymentActionHandler] 建筑师 {} 被解雇，建造任务已取消（legacy建筑师路径）", npc.getFullName());
                        }
                        var legacyAssignment = new EmploymentAssignment(
                                npcUuid, dimensionId, buildBoxPos,
                                WorkBlockType.BUILD_BOX,
                                JobType.BUILDER,
                                EmploymentStatus.ASSIGNED,
                                System.currentTimeMillis(),
                                System.currentTimeMillis()
                        );
                        return EmploymentResult.ok("Fired from BuildBoxHiredData legacy", legacyAssignment);
                    }
                }

                var hiredPlanners = BuildBoxHiredData.loadHiredPlanners(server);
                for (var entry : hiredPlanners.entrySet()) {
                    if (entry.getValue().equals(npcUuid)) {
                        BlockPos buildBoxPos = entry.getKey();
                        LOGGER.info("[EmploymentActionHandler] 在BuildBoxHiredData中找到规划师记录，执行legacy解雇清理 - NPC: {}, 建筑盒: {}",
                                npcUuid.toString().substring(0, 8), buildBoxPos);
                        hiredPlanners.remove(buildBoxPos);
                        BuildBoxHiredData.saveHiredPlanners(server, hiredPlanners);
                        var legacyAssignment = new EmploymentAssignment(
                                npcUuid, dimensionId, buildBoxPos,
                                WorkBlockType.BUILD_BOX,
                                JobType.PLANNER,
                                EmploymentStatus.ASSIGNED,
                                System.currentTimeMillis(),
                                System.currentTimeMillis()
                        );
                        return EmploymentResult.ok("Fired from BuildBoxHiredData legacy (planner)", legacyAssignment);
                    }
                }

                CustomEntity npc = BuildBoxHiredData.findNPCByUuid(server, npcUuid);
                if (npc != null && npc.getConstructionTask() != null) {
                    LOGGER.info("[EmploymentActionHandler] 在BuildBoxHiredData中无记录，但NPC有建造任务，执行清理 - NPC: {}",
                            npcUuid.toString().substring(0, 8));
                    var constructionTask = npc.getConstructionTask();
                    if (!constructionTask.isCompleted()) {
                        constructionTask.cancel();
                    }
                    npc.setConstructionTask(null);
                    ConstructionTaskData.removeTask(server, npcUuid);
                    LOGGER.info("[EmploymentActionHandler] 建筑师 {} 被解雇，建造任务已取消（legacy路径）", npc.getFullName());
                }
            } catch (Exception e) {
                LOGGER.error("[EmploymentActionHandler] legacy cleanup by NPC error", e);
            }
            return null;
        }

        @Override
        @Nullable
        public EmploymentResult cleanupOrphanConstructionTask(MinecraftServer server, UUID npcUuid, String dimensionId) {
            CustomEntity npc = BuildBoxHiredData.findNPCByUuid(server, npcUuid);
            if (npc != null && npc.getConstructionTask() != null) {
                LOGGER.info("[EmploymentActionHandler] v2和legacy都无记录，但NPC有建造任务，执行清理 - NPC: {}",
                        npcUuid.toString().substring(0, 8));
                var constructionTask = npc.getConstructionTask();
                if (!constructionTask.isCompleted()) {
                    constructionTask.cancel();
                }
                npc.setConstructionTask(null);
                ConstructionTaskData.removeTask(server, npcUuid);
                LOGGER.info("[EmploymentActionHandler] 建筑师 {} 被解雇，建造任务已取消（无记录路径）", npc.getFullName());
                var fallbackAssignment = new EmploymentAssignment(
                        npcUuid, actualDimensionOrDefault(dimensionId), npc.blockPosition(),
                        WorkBlockType.BUILD_BOX,
                        JobType.BUILDER,
                        EmploymentStatus.ASSIGNED,
                        System.currentTimeMillis(),
                        System.currentTimeMillis()
                );
                return EmploymentResult.ok("Fired with construction task cleanup", fallbackAssignment);
            }
            return null;
        }

        @Override
        @Nullable
        public EmploymentResult cleanupLegacyDataByWorkplaceAndCreateAssignment(MinecraftServer server, BlockPos workplacePos, String dimensionId) {
            try {
                UUID farmlandNpcUuid = FarmlandHiredData.getHiredFarmer(workplacePos);
                if (farmlandNpcUuid != null) {
                    LOGGER.info("[EmploymentActionHandler] 在FarmlandHiredData中找到农民记录，执行legacy解雇清理 - NPC: {}, 农田盒: {}",
                            farmlandNpcUuid.toString().substring(0, 8), workplacePos);
                    var legacyAssignment = new EmploymentAssignment(
                            farmlandNpcUuid,
                            dimensionId,
                            workplacePos,
                            WorkBlockType.FARMLAND_BOX,
                            JobType.FARMER,
                            EmploymentStatus.ASSIGNED,
                            System.currentTimeMillis(),
                            System.currentTimeMillis()
                    );
                    return EmploymentResult.ok("Fired from FarmlandHiredData legacy", legacyAssignment);
                }

                var industrialData = IndustrialHiredData.loadHiredEmployees(server);
                var industrialHire = industrialData.get(workplacePos);
                if (industrialHire != null && industrialHire.getNpcUuid() != null) {
                    LOGGER.info("[EmploymentActionHandler] 在IndustrialHiredData中找到工业记录，执行legacy解雇清理 - NPC: {}, 工业盒: {}",
                            industrialHire.getNpcUuid().toString().substring(0, 8), workplacePos);
                    var legacyAssignment = new EmploymentAssignment(
                            industrialHire.getNpcUuid(),
                            dimensionId,
                            workplacePos,
                            WorkBlockType.INDUSTRIAL_CONTROL_BOX,
                            LegacyJobTypeMapper.fromLegacy(industrialHire.getJobType(), "industrial"),
                            EmploymentStatus.ASSIGNED,
                            System.currentTimeMillis(),
                            System.currentTimeMillis()
                    );
                    return EmploymentResult.ok("Fired from IndustrialHiredData legacy", legacyAssignment);
                }
            } catch (Exception e) {
                LOGGER.error("[EmploymentActionHandler] legacy cleanup by workplace error", e);
            }
            return null;
        }

        private static String actualDimensionOrDefault(@Nullable String dimensionId) {
            return dimensionId == null || dimensionId.isBlank() ? "minecraft:overworld" : dimensionId;
        }
    }
}
