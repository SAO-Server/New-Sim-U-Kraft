package com.xiaoliang.simukraft.security;

import com.xiaoliang.simukraft.client.CityNameCache;
import com.xiaoliang.simukraft.client.ClientCityChunkData;
import com.xiaoliang.simukraft.client.gui.BuildBoxData;
import com.xiaoliang.simukraft.client.gui.ClientConnectionData;
import com.xiaoliang.simukraft.client.gui.CommercialClientData;
import com.xiaoliang.simukraft.client.gui.FarmlandData;
import com.xiaoliang.simukraft.client.gui.IndustrialClientData;
import com.xiaoliang.simukraft.client.gui.LogisticsBoxData;
import com.xiaoliang.simukraft.client.gui.LogisticsClientData;
import com.xiaoliang.simukraft.client.gui.OtherControlBoxClientData;
import com.xiaoliang.simukraft.client.preview.SchematicNBTLoader;
import com.xiaoliang.simukraft.event.ServerTickHandler;
import com.xiaoliang.simukraft.utils.BuildingDataManager;
import com.xiaoliang.simukraft.world.CommercialHiredData;
import com.xiaoliang.simukraft.world.IndustrialHiredData;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class ConcurrencyAndCacheClearRegressionTest {

    @AfterEach
    void cleanupCaches() {
        ServerTickHandler.onServerStopping(null);
        BuildBoxData.clearAll();
        CommercialClientData.resetDataLoaded();
        IndustrialClientData.resetDataLoaded();
        FarmlandData.clearAll();
        LogisticsBoxData.clearAll();
        LogisticsClientData.clear();
        OtherControlBoxClientData.clearAll();
        ClientConnectionData.clear();
        CityNameCache.clear();
        ClientCityChunkData.getInstance().clear();
    }

    @Test
    void serverStoppingClearsServerCachesWithoutThrowing() {
        BlockPos pos = new BlockPos(10, 64, 20);
        UUID npcId = UUID.randomUUID();
        IndustrialHiredData.markAnimalsGenerated(pos, "minecraft:cow", 4);
        LogisticsBoxData.setServerBoxHired(pos, npcId);
        LogisticsBoxData.setClientBoxHired(pos, npcId);

        assertTrue(IndustrialHiredData.hasGeneratedAnimals(pos, "minecraft:cow"));
        assertTrue(LogisticsBoxData.hasServerBoxHired(pos));
        assertTrue(LogisticsBoxData.hasClientBoxHired(pos));

        ServerTickHandler.onServerStopping(null);

        assertFalse(IndustrialHiredData.hasGeneratedAnimals(pos, "minecraft:cow"));
        assertFalse(LogisticsBoxData.hasServerBoxHired(pos));
        assertTrue(LogisticsBoxData.hasClientBoxHired(pos), "Server stop should clear server logistics map only");
        LogisticsBoxData.clearClientAll();
        assertFalse(LogisticsBoxData.hasClientBoxHired(pos));
    }

    @Test
    void clientCachesHandleNullsAndClearAllState() {
        BlockPos pos = new BlockPos(1, 70, 2);
        UUID id = UUID.randomUUID();

        // Null inputs must not throw NPE even with ConcurrentHashMap backing
        assertDoesNotThrow(() -> {
            LogisticsBoxData.setServerBoxHired(null, id);
            LogisticsBoxData.setServerBoxHired(pos, null);
            LogisticsBoxData.setClientBoxHired(null, id);
            LogisticsBoxData.setClientBoxHired(pos, null);
            LogisticsClientData.updateClientName(null, "test");
            LogisticsClientData.updateClientName(id, null);
            CityNameCache.put(null, "city");
            CityNameCache.put(id, null);
            ClientConnectionData.updateClientData(null, id, null);
            ClientConnectionData.updateClientData(pos, id, null);
            OtherControlBoxClientData.setHiredDoctor(null, id);
            OtherControlBoxClientData.setHiredDoctor(pos, null);
            CommercialClientData.setStock(null, null);
            CommercialClientData.updateStock(pos, "minecraft:bread", null);
            CommercialClientData.fireEmployee(null);
            CommercialClientData.fireEmployeeByUUID(null);
            IndustrialClientData.fireEmployee(null);
            IndustrialClientData.fireEmployeeByUUID(null);
            BuildBoxData.fireNPC(null);
            BuildBoxData.clearHiredBuilderByUuid(null);
            BuildBoxData.setUpdateFrequency(null, 10);
            IndustrialHiredData.markAnimalsGenerated(null, "minecraft:pig", 1);
            assertFalse(IndustrialHiredData.hasGeneratedAnimals(null, null));
            assertTrue(BuildingDataManager.getBuildingsByCategory(null).isEmpty());
            assertTrue(BuildingDataManager.getBuildingsByCategory("   ").isEmpty());
        });

        // Populate and verify full clearAll/resetDataLoaded
        BuildBoxData.setUpdateFrequency(pos, 5);
        BuildBoxData.setBuildProgress(pos, 42);
        assertEquals(5, BuildBoxData.getUpdateFrequency(pos));
        assertEquals(42, BuildBoxData.getBuildProgress(pos));
        BuildBoxData.clearAll();
        assertEquals(BuildBoxData.getDefaultUpdateFrequency(), BuildBoxData.getUpdateFrequency(pos));
        assertEquals(0, BuildBoxData.getBuildProgress(pos));

        CommercialClientData.setBuildingFileName(pos, "bakery.sk");
        CommercialClientData.setJobType(pos, "chef");
        CommercialClientData.updateStock(pos, "minecraft:bread", new CommercialHiredData.StockInfo("minecraft:bread", 5, 100L));
        assertTrue(CommercialClientData.hasStockData(pos));
        CommercialClientData.resetDataLoaded();
        assertFalse(CommercialClientData.hasStockData(pos));
        assertNull(CommercialClientData.getBuildingFileName(pos));

        IndustrialClientData.setBuildingFileName(pos, "mine.sk");
        assertEquals("mine.sk", IndustrialClientData.getBuildingFileName(pos));
        IndustrialClientData.resetDataLoaded();
        assertNull(IndustrialClientData.getBuildingFileName(pos));

        FarmlandData.setHiredFarmerFromServer(pos, id, "Farmer");
        FarmlandData.setSelectedCropFromServer(pos, "wheat");
        FarmlandData.setSelectedAreaFromServer(pos, 9);
        assertTrue(FarmlandData.hasHiredFarmer(pos));
        FarmlandData.clearAll();
        assertFalse(FarmlandData.hasHiredFarmer(pos));
        assertFalse(FarmlandData.hasSelectedArea(pos));

        OtherControlBoxClientData.setHiredDoctor(pos, id);
        OtherControlBoxClientData.setBuildingFileName(pos, "clinic.sk");
        assertTrue(OtherControlBoxClientData.hasHiredDoctor(pos));
        OtherControlBoxClientData.clearAll();
        assertFalse(OtherControlBoxClientData.hasHiredDoctor(pos));
        assertNull(OtherControlBoxClientData.getBuildingFileName(pos));

        ClientCityChunkData.getInstance().updateCityChunks(id, Set.of(123L, 456L));
        assertTrue(ClientCityChunkData.getInstance().isChunkInCurrentCity(123L));
        ClientCityChunkData.getInstance().clear();
        assertFalse(ClientCityChunkData.getInstance().isChunkInCurrentCity(123L));
        assertNull(ClientCityChunkData.getInstance().getCityId());
    }

    @Test
    void concurrentReadsAndWritesAcrossStaticCachesDoNotThrow() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            List<Callable<Void>> tasks = new ArrayList<>();
            for (int t = 0; t < 4; t++) {
                final int worker = t;
                tasks.add(() -> {
                    for (int i = 0; i < 200; i++) {
                        BlockPos pos = new BlockPos(worker, 64, i % 16);
                        UUID id = new UUID(worker, i);
                        LogisticsBoxData.setServerBoxHired(pos, id);
                        LogisticsBoxData.hasServerBoxHired(pos);
                        LogisticsBoxData.setClientBoxHired(pos, id);
                        LogisticsClientData.updateClientName(id, "box-" + i);
                        LogisticsClientData.getClientName(id);
                        CityNameCache.put(id, "city-" + i);
                        CityNameCache.get(id);
                        ClientConnectionData.updateClientData(pos, id, List.of(pos));
                        ClientConnectionData.getContainerCount(pos);
                        OtherControlBoxClientData.setHiredDoctor(pos, id);
                        OtherControlBoxClientData.getHiredDoctorUuid(pos);
                        IndustrialHiredData.markAnimalsGenerated(pos, "minecraft:sheep", i);
                        IndustrialHiredData.hasGeneratedAnimals(pos, "minecraft:sheep");
                        CommercialClientData.updateStock(pos, "minecraft:apple", new CommercialHiredData.StockInfo("minecraft:apple", i, i));
                        CommercialClientData.getStock(pos);
                        FarmlandData.setHiredFarmerFromServer(pos, id, "NPC-" + i);
                        FarmlandData.getAllHiredFarmerUuids();
                        ClientCityChunkData.getInstance().updateCityChunks(id, Set.of((long) i));
                        ClientCityChunkData.getInstance().getAllCityChunks();
                        if (i % 50 == 0) {
                            LogisticsBoxData.clearServerBoxHired(pos);
                            CommercialClientData.clearStock(pos);
                        }
                    }
                    return null;
                });
            }
            List<Future<Void>> futures = pool.invokeAll(tasks);
            for (Future<Void> future : futures) {
                future.get(15, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
            pool.awaitTermination(5, TimeUnit.SECONDS);
        }
    }

    @Test
    void schematicNbtLoaderRejectsMalformedResourceLocationsWithoutCrashing() throws Exception {
        Method parseBlockState = SchematicNBTLoader.class.getDeclaredMethod("parseBlockState", CompoundTag.class);
        parseBlockState.setAccessible(true);
        Method parseBlockName = SchematicNBTLoader.class.getDeclaredMethod("parseBlockName", String.class);
        parseBlockName.setAccessible(true);

        CompoundTag badTag = new CompoundTag();
        badTag.putString("Name", "INVALID UPPERCASE:Bad Block!");
        assertNull(parseBlockState.invoke(null, badTag));
        assertNull(parseBlockState.invoke(null, new CompoundTag()));
        assertNull(parseBlockState.invoke(null, (Object) null));

        assertNull(parseBlockName.invoke(null, "INVALID UPPERCASE:Bad Block!"));
        assertNull(parseBlockName.invoke(null, ""));
        assertNull(parseBlockName.invoke(null, (Object) null));
    }
}
