package com.xiaoliang.simukraft.building;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import com.xiaoliang.simukraft.Simukraft;
import com.xiaoliang.simukraft.network.NetworkManager;
import com.xiaoliang.simukraft.network.SyncBuildingDataPackPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.event.OnDatapackSyncEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;

/** 把存档的数据包规则解析为现有建筑配置，并把生效的配置同步给联机玩家。 */
@Mod.EventBusSubscriber(modid = Simukraft.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class BuildingDataPack extends SimpleJsonResourceReloadListener {
    private static final int MAX_SYNC_BYTES = 512 * 1024;
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Gson GSON = new Gson();
    private static final Snapshot EMPTY = new Snapshot(Map.of(), Map.of(), Map.of());
    private static byte[] serverPayload = encode(EMPTY);

    private BuildingDataPack() {
        super(GSON, "simukraft_buildings");
    }

    // 使用 Forge 的服务器资源重载入口，遵守原版数据包优先级。
    @SubscribeEvent
    public static void onAddReloadListener(AddReloadListenerEvent event) {
        event.addListener(new BuildingDataPack());
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager manager, ProfilerFiller profiler) {
        IndustrialBuildingManager.init(null);
        CommercialBuildingManager.init(null);
        var industrial = new HashMap<String, IndustrialBuildingConfig>();
        var commercial = new HashMap<String, CommercialBuildingConfig>();
        var medical = new HashMap<String, MedicalBuildingConfig>();

        for (var entry : new TreeMap<>(files).entrySet()) {
            ResourceLocation resource = entry.getKey();
            if (!Simukraft.MOD_ID.equals(resource.getNamespace())) {
                continue;
            }
            try {
                String[] path = resource.getPath().split("/", -1);
                if (path.length != 2 || !path[1].matches("[a-z0-9_-]+")) {
                    throw new IllegalArgumentException("路径应为 <industry|commercial|medical>/<建筑文件名小写>.json");
                }
                String id = path[1];
                JsonObject json = entry.getValue().getAsJsonObject();
                switch (path[0]) {
                    case "industry" -> industrial.put(id, BuildingDataPackRules.industrial(
                            requireBuilding(IndustrialBuildingManager.getBaseConfig(id)), json));
                    case "commercial" -> commercial.put(id, BuildingDataPackRules.commercial(
                            requireBuilding(CommercialBuildingManager.getBaseConfig(id)), json));
                    case "medical" -> medical.put(id, BuildingDataPackRules.medical(id, json));
                    default -> throw new IllegalArgumentException("未知的建筑规则类别 " + path[0]);
                }
            } catch (RuntimeException exception) {
                LOGGER.warn("忽略无效的 Sim-U-Kraft 数据包规则 {}，使用本地建筑配置。{}", resource, exception.getMessage());
            }
        }

        Snapshot snapshot = new Snapshot(industrial, commercial, medical);
        byte[] encoded = encode(snapshot);
        if (encoded.length > MAX_SYNC_BYTES) {
            LOGGER.error("Sim-U-Kraft 建筑数据包规则超过 {} 字节，保留上一次规则。", MAX_SYNC_BYTES);
            return;
        }
        install(snapshot);
        serverPayload = encoded;
        LOGGER.info("已加载 Sim-U-Kraft 数据包规则。工业 {}，商业 {}，医疗 {}。",
                industrial.size(), commercial.size(), medical.size());
    }

    // 登录及 /reload 完成时，把服务器解析出的结果发给客户端。
    @SubscribeEvent
    public static void onDatapackSync(OnDatapackSyncEvent event) {
        SyncBuildingDataPackPacket packet = new SyncBuildingDataPackPacket(serverPayload);
        var joiningPlayer = event.getPlayer();
        if (joiningPlayer != null) {
            NetworkManager.sendToPlayer(packet, joiningPlayer);
        } else {
            event.getPlayerList().getPlayers().forEach(player -> NetworkManager.sendToPlayer(packet, player));
        }
    }

    // 关服时释放该存档的数据包配置。
    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        serverPayload = encode(EMPTY);
        clear();
    }

    /** 客户端应用服务器已验证的配置快照。 */
    public static void acceptServerSnapshot(byte[] payload) {
        try {
            install(GSON.fromJson(new String(payload, StandardCharsets.UTF_8), Snapshot.class));
        } catch (RuntimeException exception) {
            LOGGER.warn("无法读取服务器的 Sim-U-Kraft 数据包规则。", exception);
        }
    }

    /** 离开存档或服务器时恢复本地建筑配置。 */
    public static void clear() {
        install(EMPTY);
    }

    /** 校验数据包配置同步包的大小。 */
    public static int maxSyncBytes() {
        return MAX_SYNC_BYTES;
    }

    static <T> T requireBuilding(T config) {
        if (config == null) {
            throw new IllegalArgumentException("找不到对应的本地建筑 .sk 文件或建筑类型不匹配");
        }
        return config;
    }

    private static byte[] encode(Snapshot snapshot) {
        return GSON.toJson(snapshot).getBytes(StandardCharsets.UTF_8);
    }

    private static void install(Snapshot snapshot) {
        IndustrialBuildingManager.setDatapackConfigs(snapshot.industrial());
        CommercialBuildingManager.setDatapackConfigs(snapshot.commercial());
        MedicalBuildingManager.setDatapackConfigs(snapshot.medical());
    }

    private record Snapshot(Map<String, IndustrialBuildingConfig> industrial,
                            Map<String, CommercialBuildingConfig> commercial,
                            Map<String, MedicalBuildingConfig> medical) {
        private Snapshot {
            industrial = Map.copyOf(industrial);
            commercial = Map.copyOf(commercial);
            medical = Map.copyOf(medical);
        }
    }
}
