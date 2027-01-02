package com.xiaoliang.simukraft.job.jobs.doctor;

import com.xiaoliang.simukraft.employment.domain.EmploymentAssignment;
import com.xiaoliang.simukraft.employment.domain.JobType;
import com.xiaoliang.simukraft.employment.service.EmploymentServices;
import com.xiaoliang.simukraft.entity.CustomEntity;
import com.xiaoliang.simukraft.entity.WorkStatus;
import com.xiaoliang.simukraft.entity.WorkSubState;
import com.xiaoliang.simukraft.job.api.JobContext;
import com.xiaoliang.simukraft.job.core.services.AbstractWorkService;
import com.xiaoliang.simukraft.utils.NPCEntityLocator;
import com.xiaoliang.simukraft.utils.NPCRestHandler;
import com.xiaoliang.simukraft.utils.SelfFeedingManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

public class DoctorWorkService extends AbstractWorkService {
    public static final DoctorWorkService INSTANCE = new DoctorWorkService();

    static final long CLINIC_CARE_INTERVAL_TICKS = 40L;
    static final double CLINIC_CARE_RADIUS = 12.0D;
    static final double CLINIC_CARE_RADIUS_SQR = CLINIC_CARE_RADIUS * CLINIC_CARE_RADIUS;
    static final float CLINIC_HEAL_AMOUNT = 2.0F;

    private final ConcurrentMap<UUID, Long> lastClinicCareTicks = new ConcurrentHashMap<>();

    public void startDailyWork(ServerLevel level) {
        if (level == null || level.getServer() == null) {
            return;
        }
        MinecraftServer server = level.getServer();
        List<EmploymentAssignment> assignments = EmploymentServices.get(server).listByCity(null);
        for (EmploymentAssignment assignment : assignments) {
            if (assignment == null || !assignment.isAssigned() || assignment.jobType() != JobType.DOCTOR) {
                continue;
            }
            CustomEntity npc = NPCEntityLocator.findLoadedNpc(server, assignment.npcUuid());
            if (npc != null) {
                restoreWorkState(npc, assignment.npcUuid(), level);
            }
        }
    }

    @Override
    public void restoreWorkState(CustomEntity npc, UUID npcUuid, ServerLevel level) {
        if (npc == null || npcUuid == null || level == null) {
            return;
        }
        if (npc.isTeleportingForWork() || SelfFeedingManager.shouldBlockWorkPull(npc)) {
            return;
        }
        if (NPCRestHandler.isNpcInRestWorkflow(npcUuid)) {
            return;
        }
        WorkSubState subState = npc.getWorkSubState();
        if (subState == WorkSubState.RESTING
                || subState == WorkSubState.LUNCH_BREAK
                || subState == WorkSubState.BUYING_FOOD) {
            return;
        }

        if (npc.getWorkStatus() != WorkStatus.WORKING) {
            npc.setWorkStatus(WorkStatus.WORKING);
            npc.setWorkSubState(WorkSubState.WORKING);
            npc.setWorking(true);
        }

        if (!"doctor".equals(npc.getJob())) {
            npc.setJob("doctor");
        }

        if (npc.getMainHandItem().isEmpty()) {
            ItemStack potion = new ItemStack(Objects.requireNonNull(Items.POTION));
            npc.setItemInHand(Objects.requireNonNull(npc.getUsedItemHand()), potion);
        }
    }

    @Override
    public void handleContinuousWork(JobContext context) {
        if (context == null || context.level() == null || context.npc() == null || context.assignment() == null) {
            return;
        }
        BlockPos clinicPos = context.assignment().workplacePos();
        if (clinicPos == null) {
            return;
        }
        tickClinicCare(context.npc(), context.level(), clinicPos);
    }

    public void tickClinicCare(CustomEntity doctor, DoctorWorkTarget target) {
        if (doctor == null || target == null || !target.isValid()) {
            return;
        }
        tickClinicCare(doctor, target.level(), target.clinicPos());
    }

    private void tickClinicCare(CustomEntity doctor, ServerLevel level, BlockPos clinicPos) {
        if (doctor == null || level == null || clinicPos == null || !doctor.isAlive() || doctor.isSleeping()) {
            return;
        }
        if (NPCRestHandler.isNpcInRestWorkflow(doctor.getUUID()) || SelfFeedingManager.shouldBlockWorkPull(doctor)) {
            return;
        }

        long gameTime = level.getGameTime();
        Long lastTick = lastClinicCareTicks.get(doctor.getUUID());
        if (lastTick != null && gameTime - lastTick < CLINIC_CARE_INTERVAL_TICKS) {
            return;
        }
        lastClinicCareTicks.put(doctor.getUUID(), gameTime);

        if (!isWithinClinicArea(doctor, clinicPos)) {
            return;
        }

        AABB clinicBounds = new AABB(clinicPos).inflate(CLINIC_CARE_RADIUS);
        List<CustomEntity> injuredPatients = level.getEntitiesOfClass(
                CustomEntity.class,
                clinicBounds,
                patient -> patient != null
                        && patient.isAlive()
                        && patient.getHealth() < patient.getMaxHealth()
        );
        for (CustomEntity patient : injuredPatients) {
            patient.heal(CLINIC_HEAL_AMOUNT);
            level.sendParticles(
                    Objects.requireNonNull(ParticleTypes.HEART),
                    patient.getX(),
                    patient.getY() + 1.8D,
                    patient.getZ(),
                    2,
                    0.25D,
                    0.25D,
                    0.25D,
                    0.02D
            );
        }
    }

    /**
     * 医生在诊所 12 格范围内照护病患或协助分娩时，避免通用漂移校正强行把医生拉回控制箱。
     */
    public boolean shouldSuppressWorkplacePull(@Nullable ServerLevel level,
                                               @Nullable BlockPos workplacePos,
                                               @Nullable CustomEntity npc) {
        if (workplacePos == null || npc == null) {
            return false;
        }
        return isWithinClinicArea(npc, workplacePos);
    }

    public static boolean isWithinClinicArea(CustomEntity npc, BlockPos clinicPos) {
        if (npc == null || clinicPos == null) {
            return false;
        }
        return npc.distanceToSqr(
                clinicPos.getX() + 0.5D,
                clinicPos.getY() + 1.0D,
                clinicPos.getZ() + 0.5D
        ) <= CLINIC_CARE_RADIUS_SQR;
    }

    public void clearDoctorState(@Nullable UUID npcUuid) {
        if (npcUuid != null) {
            lastClinicCareTicks.remove(npcUuid);
        }
    }

    @Override
    protected void onServerStart0(MinecraftServer server, ServerLevel level) {
        dataInitialized = false;
        lastClinicCareTicks.clear();
    }

    @Override
    protected void onServerStop0(ServerLevel level) {
        lastClinicCareTicks.clear();
    }

    @Override
    protected void handleDailyXp0(ServerLevel level) {
    }
}
