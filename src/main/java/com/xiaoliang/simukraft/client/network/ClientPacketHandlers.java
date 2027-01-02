package com.xiaoliang.simukraft.client.network;

import com.xiaoliang.simukraft.Simukraft;
import com.xiaoliang.simukraft.building.BuildingDataPack;
import com.xiaoliang.simukraft.client.CityNameCache;
import com.xiaoliang.simukraft.client.ClientCityChunkData;
import com.xiaoliang.simukraft.client.ClientSimukraftData;
import com.xiaoliang.simukraft.client.ClientToastHUDOverlay;
import com.xiaoliang.simukraft.client.NPCFamilyInfoCache;
import com.xiaoliang.simukraft.client.NPCResidenceCache;
import com.xiaoliang.simukraft.client.gui.AbstractHireScreen;
import com.xiaoliang.simukraft.client.gui.BlockFillScreen;
import com.xiaoliang.simukraft.client.gui.BlockReplacementScreen;
import com.xiaoliang.simukraft.client.gui.BuildBoxData;
import com.xiaoliang.simukraft.client.gui.BuildBoxScreen;
import com.xiaoliang.simukraft.client.gui.BuildingListScreen;
import com.xiaoliang.simukraft.client.gui.ChannelCreateScreen;
import com.xiaoliang.simukraft.client.gui.CityCitizenScreen;
import com.xiaoliang.simukraft.client.gui.CityInfoScreen;
import com.xiaoliang.simukraft.client.gui.CityManagementScreen;
import com.xiaoliang.simukraft.client.gui.CityNamingScreen;
import com.xiaoliang.simukraft.client.gui.CityOfficialScreen;
import com.xiaoliang.simukraft.client.gui.CityUpgradeScreen;
import com.xiaoliang.simukraft.client.gui.ClientConnectionData;
import com.xiaoliang.simukraft.client.gui.CommercialBuyScreen;
import com.xiaoliang.simukraft.client.gui.CommercialClientData;
import com.xiaoliang.simukraft.client.gui.CommercialControlBoxScreen;
import com.xiaoliang.simukraft.client.gui.CommercialSellScreen;
import com.xiaoliang.simukraft.client.gui.EmployeeInfoScreen;
import com.xiaoliang.simukraft.client.gui.FarmlandData;
import com.xiaoliang.simukraft.client.gui.IndustrialClientData;
import com.xiaoliang.simukraft.client.gui.IndustrialControlBoxLDLibScreen;
import com.xiaoliang.simukraft.client.gui.LogisticsBoxData;
import com.xiaoliang.simukraft.client.gui.LogisticsClientData;
import com.xiaoliang.simukraft.client.gui.MaterialRequirementsScreen;
import com.xiaoliang.simukraft.client.gui.NPCInteractionScreen;
import com.xiaoliang.simukraft.client.gui.NPCPathDebugClientCache;
import com.xiaoliang.simukraft.client.gui.OtherControlBoxClientData;
import com.xiaoliang.simukraft.client.gui.OtherControlBoxScreen;
import com.xiaoliang.simukraft.client.gui.ResidentialControlBoxScreen;
import com.xiaoliang.simukraft.client.gui.WarehouseGridContainerScreen;
import com.xiaoliang.simukraft.client.gui.guidebook.GuideBookLoader;
import com.xiaoliang.simukraft.client.gui.map.CityMapCanvas;
import com.xiaoliang.simukraft.entity.CustomEntity;
import com.xiaoliang.simukraft.entity.WorkStatus;
import com.xiaoliang.simukraft.farmland.FarmlandPlot;
import com.xiaoliang.simukraft.init.ModBlocks;
import com.xiaoliang.simukraft.init.ModSoundEvents;
import com.xiaoliang.simukraft.network.BuildingListResponsePacket;
import com.xiaoliang.simukraft.network.BuyChunkResponsePacket;
import com.xiaoliang.simukraft.network.ChannelItemsResponsePacket;
import com.xiaoliang.simukraft.network.CitizenListResponsePacket;
import com.xiaoliang.simukraft.network.CityControlBoxesResponsePacket;
import com.xiaoliang.simukraft.network.ClientRoutesResponsePacket;
import com.xiaoliang.simukraft.network.ClientStorageResponsePacket;
import com.xiaoliang.simukraft.network.ContainerListResponsePacket;
import com.xiaoliang.simukraft.network.EmployeeListRequestPacket;
import com.xiaoliang.simukraft.network.LogisticsNetworkResponsePacket;
import com.xiaoliang.simukraft.network.LogisticsRoutesSyncPacket;
import com.xiaoliang.simukraft.network.LogisticsSyncPacket;
import com.xiaoliang.simukraft.network.MaterialRequirementsResponsePacket;
import com.xiaoliang.simukraft.network.NPCListPacket;
import com.xiaoliang.simukraft.network.OfficialListResponsePacket;
import com.xiaoliang.simukraft.network.SyncAllCityCoresPacket;
import com.xiaoliang.simukraft.network.SyncBuildingMaterialStockPacket;
import com.xiaoliang.simukraft.utils.BlockNameTranslator;
import com.xiaoliang.simukraft.utils.NPCDataManager;
import com.xiaoliang.simukraft.world.CityPermissionManager;
import com.xiaoliang.simukraft.world.CommercialHiredData;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Dedicated client-only S2C packet handlers.
 * Kept isolated under client/ so common packet classes never load net.minecraft.client.* on a dedicated server.
 */
@OnlyIn(Dist.CLIENT)
@SuppressWarnings("null")
public final class ClientPacketHandlers {

    private ClientPacketHandlers() {
    }

    public static void handleBuildBoxDestroyed(BlockPos buildBoxPos) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level != null) {
            BuildBoxData.clearHiredBuilder(buildBoxPos);
            BuildBoxData.clearHiredPlanner(buildBoxPos);
            Simukraft.LOGGER.debug("[BuildBoxDestroyedPacket] Client cleared hire data for build box {} ", buildBoxPos);

            if (minecraft.screen instanceof BuildBoxScreen screen) {
                if (screen.getBuildBoxPos().equals(buildBoxPos)) {
                    screen.refreshButtonStates();
                    Simukraft.LOGGER.debug("[BuildBoxDestroyedPacket] Refreshing build box screen state");
                }
            }
        }
    }

    public static void handleBuildingListResponse(List<BuildingListResponsePacket.BuildingInfo> buildingInfos) {
        BuildingListScreen.setBuildingList(buildingInfos);
    }

    public static void handleBuyChunkResponse(boolean success, UUID cityId, Set<Long> cityChunks,
                                              String errorMessage, long chunkPosLong, double cost) {
        ClientCityChunkData.getInstance().updateCityChunks(cityId, cityChunks);
        BuyChunkResponsePacket.BuyChunkResultEvent.INSTANCE.fire(success, chunkPosLong, cost, errorMessage);
    }

    public static void handleChannelItemsResponse(ChannelItemsResponsePacket packet) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof ChannelItemsResponsePacket.ChannelCreateScreenReceiver receiver) {
            List<ChannelCreateScreen.ItemEntry> screenItems = new ArrayList<>();
            for (ChannelItemsResponsePacket.ItemEntry entry : packet.getItems()) {
                ResourceLocation itemLocation = ResourceLocation.tryParse(entry.itemId);
                Item item = itemLocation == null ? null : ForgeRegistries.ITEMS.getValue(itemLocation);
                if (item != null) {
                    ItemStack stack = new ItemStack(item);
                    if (entry.nbt != null) {
                        stack.setTag(entry.nbt);
                    }
                    screenItems.add(new ChannelCreateScreen.ItemEntry(stack, entry.itemId, entry.count));
                }
            }
            receiver.onChannelItemsReceived(screenItems);
        }
    }

    public static void handleChestScanResponse(BlockPos chestPos, Map<Block, Integer> chestContents) {
        BlockReplacementScreen.updateChestContents(chestPos, chestContents);
        BlockFillScreen.updateChestContents(chestPos, chestContents);
    }

    public static void handleCitizenListResponse(List<CitizenListResponsePacket.CitizenInfo> citizenInfos) {
        CityCitizenScreen.setCitizenList(citizenInfos);
    }

    public static void handleCityChunksResponse(UUID currentCityId, Map<UUID, Set<Long>> allCityChunks) {
        ClientCityChunkData.getInstance().updateAllCityChunks(currentCityId, allCityChunks);
    }

    public static void handleCityControlBoxesResponse(List<CityControlBoxesResponsePacket.ControlBoxData> controlBoxes) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof CityControlBoxesResponsePacket.CityControlBoxesReceiver receiver) {
            receiver.onCityControlBoxesReceived(controlBoxes);
        } else {
            CityMapCanvas canvas = CityMapCanvas.getCurrentInstance();
            if (canvas != null) {
                canvas.onCityControlBoxesReceived(controlBoxes);
            }
        }
    }

    public static void handleCityInfoResponse(BlockPos cityCorePos, String cityName, int population, String mayorName) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null) {
            minecraft.setScreen(new CityInfoScreen(cityCorePos, cityName, population, mayorName));
        }
    }

    public static void handleCityLevelResponse(BlockPos cityCorePos, int cityLevel) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null) {
            minecraft.setScreen(new CityUpgradeScreen(cityCorePos, cityLevel));
        }
    }

    public static void handleCityNameResponse(UUID cityId, String cityName) {
        CityNameCache.put(cityId, cityName);
    }

    public static void handleCityStatusResponse(boolean hasCity, boolean isOwner, boolean hasData,
                                                BlockPos cityCorePos, String cityName, int population, String mayorName) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null) {
            Screen screen;
            if (hasCity) {
                if (isOwner) {
                    screen = new CityManagementScreen(cityCorePos);
                } else {
                    screen = new CityInfoScreen(cityCorePos, cityName, population, mayorName);
                }
            } else if (hasData) {
                screen = new CityInfoScreen(cityCorePos, cityName, population, mayorName);
            } else {
                screen = new CityNamingScreen(cityCorePos);
            }
            minecraft.setScreen(screen);
        }
    }

    public static void handleCityUpgradeResult(boolean success, Component message) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            mc.player.sendSystemMessage(message);
        }
        if (mc.screen instanceof CityUpgradeScreen screen) {
            screen.handleUpgradeResult(success, message);
        }
    }

    public static void handleClientRoutesResponse(ClientRoutesResponsePacket packet) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof ClientRoutesResponsePacket.ClientRoutesReceiver receiver) {
            receiver.onClientRoutesReceived(packet);
        }
    }

    public static void handleClientStorageResponse(ClientStorageResponsePacket packet) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof ClientStorageResponsePacket.ClientStorageScreenReceiver receiver) {
            receiver.onClientStorageDataReceived(packet);
        }
    }

    public static void handleConstructionProgress(BlockPos buildBoxPos, int progress) {
        BuildBoxData.setBuildProgress(buildBoxPos, progress);
        if (progress >= 100) {
            Minecraft minecraft = Minecraft.getInstance();
            minecraft.execute(() -> {
                if (minecraft.player != null) {
                    Component messageComponent = Component.translatable("message.simukraft.construction.complete_reminder")
                            .withStyle(style -> style.withColor(0x00FF00));
                    minecraft.player.displayClientMessage(messageComponent, false);
                    minecraft.getSoundManager().play(
                            SimpleSoundInstance.forUI(ModSoundEvents.BUILDING_START.get(), 1.0F, 1.0F)
                    );
                }
            });
        }
    }

    public static void handleContainerListResponse(ContainerListResponsePacket packet) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof ContainerListResponsePacket.ContainerListReceiver receiver) {
            receiver.onContainerListReceived(packet);
        }
    }

    public static void handleControlBoxInfoResponse(BlockPos controlBoxPos, String buildingName, boolean homeTeleportToAbove) {
        Minecraft minecraft = Minecraft.getInstance();
        Screen currentScreen = minecraft.screen;
        if (currentScreen instanceof ResidentialControlBoxScreen screen) {
            if (screen.getControlBoxPos().equals(controlBoxPos)) {
                screen.setBuildingName(buildingName != null && !buildingName.isEmpty() ? buildingName : null);
                screen.setHomeTeleportToAbove(homeTeleportToAbove);
            }
        }
    }

    public static void handleEmployeeListResponse(Map<UUID, EmployeeListRequestPacket.EmployeeData> employees) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof EmployeeInfoScreen screen) {
            screen.updateEmployeeData(employees);
        }
    }

    public static void handleLogisticsClientRenameSync(UUID clientId, String newName) {
        LogisticsClientData.updateClientName(clientId, newName);
    }

    public static void handleLogisticsNetworkResponse(LogisticsNetworkResponsePacket packet) {
        Minecraft mc = Minecraft.getInstance();
        for (LogisticsNetworkResponsePacket.ClientData client : packet.getClients()) {
            LogisticsClientData.updateClientName(client.clientId, client.name != null ? client.name : "");
        }
        if (mc.screen instanceof LogisticsNetworkResponsePacket.LogisticsNetworkScreenReceiver receiver) {
            receiver.onLogisticsNetworkDataReceived(packet);
        }
    }

    public static void handleLogisticsRoutesSync(LogisticsRoutesSyncPacket packet) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof LogisticsRoutesSyncPacket.LogisticsRoutesSyncReceiver receiver) {
            receiver.onRoutesSynced(packet);
        }
    }

    public static void handleLogisticsSync(LogisticsSyncPacket packet) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof LogisticsSyncPacket.LogisticsSyncReceiver receiver) {
            receiver.onLogisticsSync(packet);
        } else {
            Simukraft.LOGGER.debug("[LogisticsSyncPacket] 当前屏幕不是 LogisticsSyncReceiver: {}",
                    (mc.screen != null ? mc.screen.getClass().getName() : "null"));
        }
    }

    public static void handleMaterialRequirementsResponse(List<MaterialRequirementsResponsePacket.TaskMaterialInfo> tasks) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof MaterialRequirementsScreen screen) {
            List<MaterialRequirementsScreen.TaskMaterialInfo> taskInfos = new ArrayList<>();
            for (MaterialRequirementsResponsePacket.TaskMaterialInfo task : tasks) {
                List<MaterialRequirementsScreen.MaterialInfo> materialInfos = new ArrayList<>();
                for (MaterialRequirementsResponsePacket.MaterialInfo material : task.materials) {
                    ItemStack itemStack = createItemStackFromBlockId(material.blockId);
                    String chineseName = BlockNameTranslator.getItemName(itemStack);
                    materialInfos.add(new MaterialRequirementsScreen.MaterialInfo(
                            itemStack,
                            chineseName,
                            material.count
                    ));
                }
                taskInfos.add(new MaterialRequirementsScreen.TaskMaterialInfo(
                        task.taskName,
                        task.builderName,
                        materialInfos
                ));
            }
            screen.setTasks(taskInfos);
        }
    }

    private static ItemStack createItemStackFromBlockId(String blockId) {
        if (blockId != null && !blockId.isBlank()) {
            ResourceLocation resourceLocation = ResourceLocation.tryParse(blockId);
            if (resourceLocation != null) {
                Block block = ForgeRegistries.BLOCKS.getValue(resourceLocation);
                if (block != null && block.asItem() != Items.AIR) {
                    return new ItemStack(block.asItem());
                }
            }
        }
        return new ItemStack(Items.BARRIER);
    }

    public static void handleNPCFamilyInfoResponse(UUID npcUuid, String spouseName, String pregnancyStage) {
        Minecraft.getInstance().execute(() ->
                NPCFamilyInfoCache.put(npcUuid, spouseName, pregnancyStage)
        );
    }

    public static void handleNPCList(List<NPCListPacket.NPCInfo> npcList) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof AbstractHireScreen screen) {
            screen.updateNPCList(npcList);
        }
    }

    public static void handleNPCResidenceResponse(String npcName, boolean hasResidence, String position) {
        NPCResidenceCache.setResidenceInfo(npcName, hasResidence, position);
    }

    public static void handleNPCWorkStatus(UUID entityUUID, WorkStatus newStatus, BlockPos buildBoxPos) {
        try {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.level != null) {
                CustomEntity targetNPC = null;
                for (Entity entity : minecraft.level.entitiesForRendering()) {
                    if (entity instanceof CustomEntity npc && entity.getUUID().equals(entityUUID)) {
                        targetNPC = npc;
                        break;
                    }
                }

                if (targetNPC != null) {
                    if (newStatus == WorkStatus.IDLE) {
                        clearClientSideRecordsByUUIDOnly(targetNPC.getUUID());
                    } else if (buildBoxPos != null) {
                        setClientSideRecord(targetNPC, buildBoxPos, minecraft.level.getBlockState(buildBoxPos).getBlock());
                    }
                } else {
                    if (newStatus == WorkStatus.IDLE) {
                        clearClientSideRecordsByUUIDOnly(entityUUID);
                    } else if (buildBoxPos != null) {
                        setClientSideRecordByUUIDOnly(entityUUID, buildBoxPos, minecraft.level.getBlockState(buildBoxPos).getBlock());
                    }
                }
            }
        } catch (Exception e) {
            // preserve silent handling of legacy client cache updates
        }
    }

    private static void clearClientSideRecordsByUUIDOnly(UUID npcUuid) {
        try {
            clearClientSideRecordsByUUID("com.xiaoliang.simukraft.client.gui.BuildBoxData", "clearHiredBuilderByUuid", npcUuid);
            clearClientSideRecordsByUUID("com.xiaoliang.simukraft.client.gui.WoolFarmData", "fireEmployeeByUUID", npcUuid);
            clearClientSideRecordsByUUID("com.xiaoliang.simukraft.client.gui.CommercialBuildingClientData", "fireEmployeeByUUID", npcUuid);
            clearClientSideRecordsByUUID("com.xiaoliang.simukraft.client.gui.BeefFarmData", "fireEmployeeByUUID", npcUuid);
            clearClientSideRecordsByUUID("com.xiaoliang.simukraft.client.gui.FarmlandData", "fireEmployeeByUUID", npcUuid);
        } catch (Exception e) {
            // silent
        }
    }

    private static void clearClientSideRecordsByUUID(String className, String methodName, UUID npcUuid) {
        try {
            Class<?> dataClass = Class.forName(className);
            dataClass.getMethod(methodName, UUID.class).invoke(null, npcUuid);
        } catch (Exception e) {
            // silent
        }
    }

    private static void setClientSideRecordByUUIDOnly(UUID npcUuid, BlockPos pos, Block block) {
        try {
            if (block == ModBlocks.BUILD_BOX.get()) {
                Class<?> buildBoxDataClass = Class.forName("com.xiaoliang.simukraft.client.gui.BuildBoxData");
                buildBoxDataClass.getMethod("setHiredBuilder", BlockPos.class, UUID.class)
                        .invoke(null, pos, npcUuid);
            } else if (block == ModBlocks.INDUSTRIAL_CONTROL_BOX.get()) {
                Class<?> industrialDataClass = Class.forName("com.xiaoliang.simukraft.client.gui.IndustrialClientData");
                industrialDataClass.getMethod("setHiredEmployee", BlockPos.class, UUID.class, String.class)
                        .invoke(null, pos, npcUuid, "worker");
            } else if (block == ModBlocks.COMMERCIAL_CONTROL_BOX.get()) {
                Class<?> commercialDataClass = Class.forName("com.xiaoliang.simukraft.client.gui.CommercialClientData");
                commercialDataClass.getMethod("setHiredEmployee", BlockPos.class, UUID.class, String.class)
                        .invoke(null, pos, npcUuid, "merchant");
            } else if (block == ModBlocks.NSUK_FARMLAND_BOX.get()) {
                Class<?> farmlandDataClass = Class.forName("com.xiaoliang.simukraft.client.gui.FarmlandData");
                farmlandDataClass.getMethod("setHiredEmployee", BlockPos.class, UUID.class)
                        .invoke(null, pos, npcUuid);
            }
        } catch (Exception e) {
            // silent
        }
    }

    private static void setClientSideRecord(CustomEntity npc, BlockPos pos, Block block) {
        try {
            if (block == ModBlocks.BUILD_BOX.get()) {
                Class<?> buildBoxDataClass = Class.forName("com.xiaoliang.simukraft.client.gui.BuildBoxData");
                buildBoxDataClass.getMethod("setHiredBuilder", BlockPos.class, CustomEntity.class)
                        .invoke(null, pos, npc);
            } else if (block == ModBlocks.INDUSTRIAL_CONTROL_BOX.get()) {
                Class<?> woolFarmDataClass = Class.forName("com.xiaoliang.simukraft.client.gui.WoolFarmData");
                woolFarmDataClass.getMethod("setHiredEmployee", BlockPos.class, CustomEntity.class)
                        .invoke(null, pos, npc);
            } else if (block == ModBlocks.COMMERCIAL_CONTROL_BOX.get()) {
                Class<?> commercialDataClass = Class.forName("com.xiaoliang.simukraft.client.gui.CommercialClientData");
                commercialDataClass.getMethod("setHiredEmployee", BlockPos.class, CustomEntity.class, String.class)
                        .invoke(null, pos, npc, "merchant");
            } else if (block == ModBlocks.NSUK_FARMLAND_BOX.get()) {
                Class<?> farmlandDataClass = Class.forName("com.xiaoliang.simukraft.client.gui.FarmlandData");
                farmlandDataClass.getMethod("setHiredEmployee", BlockPos.class, CustomEntity.class)
                        .invoke(null, pos, npc);
            }
        } catch (Exception e) {
            // silent
        }
    }

    public static void handleOfficialListResponse(List<OfficialListResponsePacket.OfficialInfo> officials) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof CityOfficialScreen screen) {
            screen.updateOfficialList(officials);
        }
    }

    public static void handleReloadGuideBook() {
        try {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.getResourceManager() != null) {
                int pages = GuideBookLoader.reload(minecraft.getResourceManager());
                Simukraft.LOGGER.info("[ReloadGuideBookPacket] 客户端指南书已热重载，共 {} 页", pages);
            }
        } catch (Exception e) {
            Simukraft.LOGGER.error("[ReloadGuideBookPacket] 客户端重载指南书失败", e);
        }
    }

    public static void handleResidentInfoResponse(BlockPos controlBoxPos, String residentName) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof ResidentialControlBoxScreen screen) {
            if (screen.getControlBoxPos().equals(controlBoxPos)) {
                screen.setResidentName(residentName);
            }
        }
    }

    public static void handleShowCityName(String cityName) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            ClientToastHUDOverlay.showCityName(cityName, mc.player.getUUID());
        }
    }

    public static void handleShowToast(String toastType, int upgradeLevel) {
        Minecraft mc = Minecraft.getInstance();
        var player = mc.player;
        if (player != null) {
            ClientToastHUDOverlay.showToast(toastType, upgradeLevel, player.getUUID());
            Simukraft.LOGGER.debug("[ShowToastPacket] Received: type={}, upgradeLevel={}, player={}",
                    toastType, upgradeLevel, player.getName().getString());
        } else {
            Simukraft.LOGGER.debug("[ShowToastPacket] Received but player is null: {}", toastType);
        }
    }

    public static void handleSyncAllCityChunks(UUID currentCityId, Map<UUID, Set<Long>> allCityChunks) {
        ClientCityChunkData ccd = ClientCityChunkData.getInstance();
        UUID cityId = currentCityId;
        if (cityId != null && cityId.equals(new UUID(0, 0))) {
            cityId = null;
        }
        ccd.updateAllCityChunks(cityId, allCityChunks);
    }

    public static void handleSyncAllCityCores(Map<UUID, SyncAllCityCoresPacket.CoreInfo> allCityCores) {
        Simukraft.LOGGER.info("[SyncAllCityCores] Received {} city cores from server", allCityCores.size());
        ClientCityChunkData ccd = ClientCityChunkData.getInstance();
        Map<UUID, ClientCityChunkData.CityCoreCacheEntry> cores = new HashMap<>();
        for (Map.Entry<UUID, SyncAllCityCoresPacket.CoreInfo> entry : allCityCores.entrySet()) {
            Simukraft.LOGGER.info("[SyncAllCityCores] City: {} at ({}, {}, {}), name: {}",
                    entry.getKey(), entry.getValue().pos.getX(),
                    entry.getValue().pos.getY(), entry.getValue().pos.getZ(),
                    entry.getValue().cityName);
            cores.put(entry.getKey(), new ClientCityChunkData.CityCoreCacheEntry(
                    entry.getValue().pos, entry.getValue().cityName));
        }
        ccd.updateAllCityCores(cores);
    }

    public static void handleSyncBuildBoxHireStatus(BlockPos buildBoxPos, UUID builderUuid, UUID plannerUuid) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level != null) {
            if (builderUuid != null) {
                BuildBoxData.setHiredBuilder(buildBoxPos, builderUuid);
            } else {
                BuildBoxData.clearHiredBuilder(buildBoxPos);
            }
            if (plannerUuid != null) {
                BuildBoxData.setHiredPlanner(buildBoxPos, plannerUuid);
            } else {
                BuildBoxData.clearHiredPlanner(buildBoxPos);
            }

            if (minecraft.screen instanceof BuildBoxScreen screen) {
                if (screen.getBuildBoxPos().equals(buildBoxPos)) {
                    screen.refreshButtonStates();
                }
            }
        }
    }

    public static void handleSyncBuildingDataPack(byte[] payload) {
        if (Minecraft.getInstance().getSingleplayerServer() == null) {
            BuildingDataPack.acceptServerSnapshot(payload);
        }
    }

    public static void handleSyncBuildingMaterialStock(BlockPos pos,
                                                       Map<String, SyncBuildingMaterialStockPacket.StockData> stockDataMap) {
        for (Map.Entry<String, SyncBuildingMaterialStockPacket.StockData> entry : stockDataMap.entrySet()) {
            SyncBuildingMaterialStockPacket.StockData data = entry.getValue();
            CommercialHiredData.StockInfo stockInfo = new CommercialHiredData.StockInfo(
                    data.itemId,
                    data.currentStock,
                    data.maxStock,
                    data.lastRestockTime,
                    0,
                    data.restockAmount
            );
            CommercialClientData.updateStock(pos, data.itemId, stockInfo);
        }

        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof CommercialBuyScreen screen) {
            screen.onStockSyncReceived();
        } else if (mc.screen instanceof CommercialSellScreen screen) {
            screen.onStockSyncReceived();
        }
    }

    public static void handleSyncDay(int currentDay) {
        ClientSimukraftData.setCurrentDay(currentDay);
    }

    public static void handleSyncFarmlandDataResponse(BlockPos farmlandBoxPos, UUID hiredFarmerUuid,
                                                      String npcName, String selectedCrop,
                                                      int selectedArea, FarmlandPlot selectedPlot) {
        Simukraft.LOGGER.debug("[SyncFarmlandDataPacket.Response] received data for {} - Farmer: {}, Crop: {}, Area: {}",
                farmlandBoxPos, hiredFarmerUuid != null ? "yes" : "no", selectedCrop, selectedArea);
        FarmlandData.setHiredFarmerFromServer(farmlandBoxPos, hiredFarmerUuid, npcName);
        FarmlandData.setSelectedCropFromServer(farmlandBoxPos, selectedCrop);
        FarmlandData.setSelectedAreaFromServer(farmlandBoxPos, selectedArea);
        FarmlandData.setSelectedPlotFromServer(farmlandBoxPos, selectedPlot);
    }

    public static void handleSyncHUDData(int currentDay, int worldPopulation, String cityName,
                                         double cityFunds, int cityPopulation,
                                         int permissionLevel, boolean creativeMode) {
        ClientSimukraftData.setCurrentDay(currentDay);
        ClientSimukraftData.setCurrentPopulation(worldPopulation);
        ClientSimukraftData.setCurrentCityData(cityName, cityFunds, cityPopulation);
        ClientSimukraftData.setCreativeMode(creativeMode);

        CityPermissionManager.PermissionLevel level = CityPermissionManager.PermissionLevel.values()[permissionLevel];
        ClientSimukraftData.setPlayerPermissionLevel(level);
    }

    public static void handleSyncLogisticsClientData(BlockPos blockPos, UUID clientId, List<BlockPos> containerPositions) {
        ClientConnectionData.updateClientData(blockPos, clientId, containerPositions);
    }

    public static void handleSyncLogisticsHireStatus(BlockPos serverBoxPos, UUID serverNpcUuid,
                                                     BlockPos clientBoxPos, UUID clientNpcUuid) {
        if (serverBoxPos != null) {
            if (serverNpcUuid != null) {
                LogisticsBoxData.setServerBoxHired(serverBoxPos, serverNpcUuid);
            } else {
                LogisticsBoxData.clearServerBoxHired(serverBoxPos);
            }
        }
        if (clientBoxPos != null) {
            if (clientNpcUuid != null) {
                LogisticsBoxData.setClientBoxHired(clientBoxPos, clientNpcUuid);
            } else {
                LogisticsBoxData.clearClientBoxHired(clientBoxPos);
            }
        }
    }

    public static void handleSyncNPCDelete(UUID npcUuid) {
        Simukraft.LOGGER.debug("[SyncNPCDeletePacket] Received NPC delete sync: NPC={}", npcUuid);

        Minecraft client = Minecraft.getInstance();
        if (client != null && client.level != null) {
            boolean found = false;
            for (Entity entity : client.level.entitiesForRendering()) {
                if (entity instanceof CustomEntity && entity.getUUID().equals(npcUuid)) {
                    entity.remove(Entity.RemovalReason.DISCARDED);
                    Simukraft.LOGGER.debug("[SyncNPCDeletePacket] Removed client entity NPC: {}", npcUuid);
                    found = true;
                    break;
                }
            }
            if (!found) {
                Simukraft.LOGGER.debug("[SyncNPCDeletePacket] NPC entity not found on client: {}", npcUuid);
            }
        }

        try {
            NPCDataManager.removeNPCFromCache(npcUuid);
            Simukraft.LOGGER.debug("[SyncNPCDeletePacket] Updated client NPC cache: {}", npcUuid);
        } catch (Exception e) {
            Simukraft.LOGGER.error("[SyncNPCDeletePacket] Failed to update client cache: {}", e.getMessage());
        }

        if (client != null && client.screen != null) {
            if (client.screen instanceof CityCitizenScreen screen) {
                screen.refreshCitizenList();
                Simukraft.LOGGER.debug("[SyncNPCDeletePacket] Refreshed CityCitizenScreen");
            }
            if (client.screen instanceof AbstractHireScreen screen) {
                screen.refreshNPCList();
                Simukraft.LOGGER.debug("[SyncNPCDeletePacket] Refreshed hire screen");
            }
        }

        Simukraft.LOGGER.debug("[SyncNPCDeletePacket] Client NPC delete sync complete: {}", npcUuid);
    }

    public static void handleSyncNPCName(UUID npcUuid, String newName) {
        Simukraft.LOGGER.debug("[SyncNPCNamePacket] Received NPC name sync: NPC={}, newName={}", npcUuid, newName);
        NPCDataManager.updateNPCNameCache(npcUuid, newName);

        Minecraft client = Minecraft.getInstance();
        if (client != null && client.level != null) {
            boolean found = false;
            for (Entity entity : client.level.entitiesForRendering()) {
                if (entity instanceof CustomEntity npc && entity.getUUID().equals(npcUuid)) {
                    npc.syncNameFromPacket(newName);
                    Simukraft.LOGGER.debug("[SyncNPCNamePacket] Updated client entity NPC name: {} -> {}", npcUuid, newName);
                    found = true;
                    break;
                }
            }
            if (!found) {
                Simukraft.LOGGER.debug("[SyncNPCNamePacket] NPC entity not found on client: {}", npcUuid);
            }
        }

        if (client != null && client.screen != null) {
            if (client.screen instanceof NPCInteractionScreen) {
                Simukraft.LOGGER.debug("[SyncNPCNamePacket] NPCInteractionScreen is open, will update on next render");
            }
            if (client.screen instanceof AbstractHireScreen hireScreen) {
                hireScreen.refreshNPCList();
                Simukraft.LOGGER.debug("[SyncNPCNamePacket] Hire screen refreshed");
            }
            if (client.screen instanceof CityCitizenScreen) {
                Simukraft.LOGGER.debug("[SyncNPCNamePacket] CityCitizenScreen is open, local update already handled");
            }
        }

        Simukraft.LOGGER.debug("[SyncNPCNamePacket] NPC name sync complete: {} -> {}", npcUuid, newName);
    }

    public static void handleSyncNPCPathDebug(UUID npcUuid, int currentIndex, List<Vec3> nodes,
                                              List<String> nodeTypes, List<Double> nodeCosts,
                                              List<String> nodeCostReasons, boolean clear, boolean blocked) {
        if (clear) {
            NPCPathDebugClientCache.removePath(npcUuid);
        } else {
            NPCPathDebugClientCache.updatePath(npcUuid, currentIndex, nodes, nodeTypes, nodeCosts, nodeCostReasons, blocked);
        }
    }

    public static void handleSyncPopulation(int population) {
        ClientSimukraftData.setCurrentPopulation(population);
    }

    public static void handleSyncRecipe(String recipeId, boolean multiRecipe) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof IndustrialControlBoxLDLibScreen screen) {
            screen.onRecipeSyncReceived(recipeId, multiRecipe);
        }
    }

    public static void handleSyncWorkBlockHireStatus(BlockPos workBlockPos, String workBlockType,
                                                     UUID employeeUuid, String jobType, String buildingFileName) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) return;

        switch (workBlockType) {
            case "commercial":
                if (employeeUuid != null) {
                    CommercialClientData.setHiredEmployee(workBlockPos, employeeUuid, jobType, buildingFileName);
                } else {
                    CommercialClientData.clearHiredEmployee(workBlockPos);
                }
                if (buildingFileName != null && !buildingFileName.isEmpty()) {
                    CommercialClientData.setBuildingFileName(workBlockPos, buildingFileName);
                }
                if (jobType != null && !jobType.isEmpty() && !"worker".equals(jobType)) {
                    CommercialClientData.setJobType(workBlockPos, jobType);
                }
                if (minecraft.screen instanceof CommercialControlBoxScreen screen) {
                    if (screen.getControlBoxPos().equals(workBlockPos)) {
                        screen.refreshButtonStates();
                    }
                }
                break;

            case "industrial":
                if (employeeUuid != null) {
                    IndustrialClientData.setHiredEmployee(workBlockPos, employeeUuid, jobType, buildingFileName);
                } else {
                    IndustrialClientData.clearHiredEmployee(workBlockPos);
                }
                if (buildingFileName != null && !buildingFileName.isEmpty()) {
                    IndustrialClientData.setBuildingFileName(workBlockPos, buildingFileName);
                }
                if (minecraft.screen instanceof IndustrialControlBoxLDLibScreen screen) {
                    if (screen.getControlBoxPos().equals(workBlockPos)) {
                        screen.refreshButtonStates();
                    }
                }
                break;

            case "other":
            case "other_control_box":
                if (employeeUuid != null) {
                    OtherControlBoxClientData.setHiredDoctor(workBlockPos, employeeUuid);
                } else {
                    OtherControlBoxClientData.clearHiredDoctor(workBlockPos);
                }
                if (buildingFileName != null && !buildingFileName.isEmpty()) {
                    OtherControlBoxClientData.setBuildingFileName(workBlockPos, buildingFileName);
                }
                if (minecraft.screen instanceof OtherControlBoxScreen screen) {
                    if (screen.getControlBoxPos().equals(workBlockPos)) {
                        screen.refreshButtonStates();
                    }
                }
                break;

            default:
                break;
        }
    }

    public static void handleWarehouseGridResponse(List<ItemStack> items, List<BlockPos> containerPositions,
                                                   List<Integer> actualCounts) {
        Screen screen = Minecraft.getInstance().screen;
        if (screen instanceof WarehouseGridContainerScreen containerScreen) {
            containerScreen.receiveItems(items, containerPositions, actualCounts);
        }
    }
}
