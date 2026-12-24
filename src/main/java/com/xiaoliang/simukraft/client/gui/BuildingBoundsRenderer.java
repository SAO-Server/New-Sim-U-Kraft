package com.xiaoliang.simukraft.client.gui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.xiaoliang.simukraft.Simukraft;
import com.xiaoliang.simukraft.building.PlacedBuildingManager;
import com.xiaoliang.simukraft.client.ClientCityChunkData;
import com.xiaoliang.simukraft.client.preview.BuildingPreviewManager;
import com.xiaoliang.simukraft.client.preview.SchematicBlockData;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 建筑界限渲染器（menglannnn: 在客户端渲染建筑界限和预览侵入检测）
 * 功能：
 * 1. 已放置建筑界限：白色线条框
 * 2. 建造预览时检测与附近建筑界限的侵入关系，以不同颜色高亮显示冲突方块
 */
@SuppressWarnings("null")
@OnlyIn(Dist.CLIENT)
@Mod.EventBusSubscriber(modid = Simukraft.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public class BuildingBoundsRenderer {
    // 存储需要显示界限的控制盒位置
    private static final Map<BlockPos, Boolean> buildingBoundsVisible = new ConcurrentHashMap<>();

    // 颜色定义 (ARGB)
    private static final int COLOR_BUILDING_BOUNDS = 0xFFFFFFFF; // 白色
    private static final int COLOR_INTRUSION_AIR = 0x60FFFF00;   // 黄色（侵入空气）
    private static final int COLOR_INTRUSION_BLOCK = 0x60FF0000; // 红色（侵入方块）
    private static final int COLOR_INTRUSION_SAME = 0x60FF8000;  // 橙色（同种类方块）
    // 纹理：不靠颜色也能分辨。方块冲突为交叉斜纹，同种方块为单向斜纹，侵入空气为逐格的细网格
    private static final int COLOR_HATCH_BLOCK = 0xB0FF4A44;
    private static final int COLOR_HATCH_SAME = 0xA0FFA238;
    // 表面只铺很淡的一层，冲突范围靠边缘的亮线和拐角交代；方块本身的样子仍然看得清
    private static final float FILL_ALPHA = 0.16f;
    private static final float FILL_ALPHA_AIR = 0.07f;
    private static final float GRID_ALPHA = 0.30f;
    private static final double GRID_WIDTH = 0.018;
    private static final float EDGE_ALPHA = 1.0f;
    /** 边线宽度随距离略微加粗，远处也不会细到断开；取整个区域离镜头最近处的距离，线宽处处一致。 */
    private static final double EDGE_WIDTH = 0.040;
    private static final double EDGE_WIDTH_PER_BLOCK = 0.0030;
    private static final double EDGE_WIDTH_MAX = 0.16;
    /** 亮线内侧的一圈深色，天空和雪地前也能看清亮线。 */
    private static final float RIM_ALPHA = 0.60f;
    private static final double RIM = 1.6;
    private static final double GLOW_WIDTH = 0.16;
    /** 拐角处加粗的一段：沿两条边各伸出这么长，宽度为边线的几倍。 */
    private static final double CORNER_LENGTH = 0.42;
    private static final double CORNER_WIDTH = 2.2;
    /** 背向镜头的面只留淡淡的轮廓，前后不会混在一起。 */
    private static final float FAR_SIDE = 0.38f;
    /** 一道光自下而上扫过冲突区域：每秒上升的格数、尾迹长度和两次之间的停顿（格）。 */
    private static final double SCAN_SPEED = 3.2;
    private static final double SCAN_TAIL = 1.1;
    private static final double SCAN_PAUSE = 5.0;
    private static final int COLOR_CITY_BORDER = 0x553C66FF;
    private static final int CITY_BORDER_MIN_HEIGHT = -64;
    private static final int CITY_BORDER_MAX_HEIGHT = 320;
    private static final double CITY_BORDER_RENDER_DISTANCE = 192.0;
    private static final double CITY_BORDER_FADE_START = 128.0;
    // 城市边界墙以视线高度为中心，向上下逐渐淡出（相对相机的高度，透明度系数）
    private static final double[][] CITY_BORDER_BANDS = {
            {-48.0, 0.0}, {-12.0, 0.8}, {0.0, 1.0}, {12.0, 0.8}, {48.0, 0.0}
    };
    // 覆盖面和线框略微外扩，避免与方块表面深度相同而闪烁
    private static final double OVERLAY_INFLATE = 0.004;
    private static final float OUTLINE_WIDTH = 2.0f;
    private static final float OUTLINE_ALPHA = 0.70f;
    /** 建筑界限框的拐角：每条边两端各加粗一段，长度不超过这么多格，也不超过边长的四分之一。 */
    private static final float OUTLINE_CORNER_WIDTH = 4.5f;
    private static final double OUTLINE_CORNER_LENGTH = 1.5;
    private static final double[][][] HATCH_STRIPES = hatchStripes(2, 0.13);

    /** 侵入检测的结果。预览有上万个方块时逐帧重查很费，所以预览挪动时重查，否则每几刻重查一次（世界方块和建筑会变）。 */
    private static final int INTRUSION_REFRESH_TICKS = 5;
    private static Map<BlockPos, Integer> cachedIntrusions = Map.of();
    private static Set<PlacedBuildingManager.PlacedBuildingData> cachedIntruded = Set.of();
    private static int cachedRevision = -1;
    private static long cachedAt;
    private static Object cachedLevel;

    // 预览侵入检测开关（仅放置者可见）
    private static UUID previewPlayerId = null;

    /**
     * 设置建筑界限显示状态
     * @param controlBoxPos 控制盒位置
     * @param visible 是否显示
     */
    public static void setBuildingBoundsVisible(BlockPos controlBoxPos, boolean visible) {
        BlockPos immutablePos = controlBoxPos.immutable();
        if (visible) {
            buildingBoundsVisible.put(immutablePos, true);
        } else {
            buildingBoundsVisible.remove(immutablePos);
        }
    }

    /**
     * 检查建筑界限是否正在显示
     * @param controlBoxPos 控制盒位置
     * @return 是否显示
     */
    public static boolean isBuildingBoundsVisible(BlockPos controlBoxPos) {
        return buildingBoundsVisible.containsKey(controlBoxPos.immutable());
    }

    /**
     * 设置当前正在放置预览的玩家ID（menglannnn: 用于限制侵入检测仅放置者可见）
     * @param playerId 玩家UUID，null表示没有玩家正在放置
     */
    public static void setPreviewPlayerId(UUID playerId) {
        previewPlayerId = playerId;
    }

    /**
     * 获取当前正在放置预览的玩家ID
     */
    public static UUID getPreviewPlayerId() {
        return previewPlayerId;
    }

    /**
     * 渲染事件处理
     */
    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;

        PoseStack poseStack = event.getPoseStack();
        Vec3 cameraPos = event.getCamera().getPosition();

        // 渲染已放置建筑的界限（白色线条）
        if (!buildingBoundsVisible.isEmpty()) {
            for (BlockPos controlBoxPos : buildingBoundsVisible.keySet()) {
                renderBuildingBounds(poseStack, cameraPos, controlBoxPos);
            }
        }

        // 渲染预览侵入检测（仅放置者可见）
        if (BuildingPreviewManager.isPreviewActive() && previewPlayerId != null
                && mc.player.getUUID().equals(previewPlayerId)) {
            renderCityBoundaryWall(poseStack, cameraPos, mc);
            renderPreviewIntrusions(poseStack, cameraPos, mc);
        }
    }

    private static void renderCityBoundaryWall(PoseStack poseStack, Vec3 cameraPos, Minecraft mc) {
        ClientCityChunkData cityData = ClientCityChunkData.getInstance();
        Set<Long> cityChunks = cityData.getCurrentCityChunks();
        if (cityChunks.isEmpty()) return;

        Set<Long> renderedEdges = new HashSet<>();
        double maxDistanceSqr = CITY_BORDER_RENDER_DISTANCE * CITY_BORDER_RENDER_DISTANCE;

        RenderSystem.enableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.depthMask(false);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);

        Tesselator tesselator = Tesselator.getInstance();
        BufferBuilder buffer = tesselator.getBuilder();
        buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);

        float red = ((COLOR_CITY_BORDER >> 16) & 0xFF) / 255.0f;
        float green = ((COLOR_CITY_BORDER >> 8) & 0xFF) / 255.0f;
        float blue = (COLOR_CITY_BORDER & 0xFF) / 255.0f;
        float alpha = ((COLOR_CITY_BORDER >> 24) & 0xFF) / 255.0f;
        Matrix4f matrix = poseStack.last().pose();

        for (long chunkLong : cityChunks) {
            int chunkX = (int) chunkLong;
            int chunkZ = (int) (chunkLong >> 32);
            if (!isChunkNearCamera(chunkX, chunkZ, cameraPos, maxDistanceSqr)) {
                continue;
            }

            addBoundaryFaceIfNeeded(buffer, matrix, renderedEdges, cityChunks, chunkX, chunkZ, 0, -1, red, green, blue, alpha, cameraPos);
            addBoundaryFaceIfNeeded(buffer, matrix, renderedEdges, cityChunks, chunkX, chunkZ, 0, 1, red, green, blue, alpha, cameraPos);
            addBoundaryFaceIfNeeded(buffer, matrix, renderedEdges, cityChunks, chunkX, chunkZ, -1, 0, red, green, blue, alpha, cameraPos);
            addBoundaryFaceIfNeeded(buffer, matrix, renderedEdges, cityChunks, chunkX, chunkZ, 1, 0, red, green, blue, alpha, cameraPos);
        }

        tesselator.end();
        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
    }

    private static boolean isChunkNearCamera(int chunkX, int chunkZ, Vec3 cameraPos, double maxDistanceSqr) {
        double centerX = chunkX * 16.0 + 8.0;
        double centerZ = chunkZ * 16.0 + 8.0;
        double dx = centerX - cameraPos.x;
        double dz = centerZ - cameraPos.z;
        return dx * dx + dz * dz <= maxDistanceSqr;
    }

    private static void addBoundaryFaceIfNeeded(BufferBuilder buffer, Matrix4f matrix, Set<Long> renderedEdges,
                                                Set<Long> cityChunks, int chunkX, int chunkZ, int offsetX, int offsetZ,
                                                float red, float green, float blue, float alpha, Vec3 cameraPos) {
        long neighbor = net.minecraft.world.level.ChunkPos.asLong(chunkX + offsetX, chunkZ + offsetZ);
        if (cityChunks.contains(neighbor)) {
            return;
        }

        long edgeKey = makeBoundaryEdgeKey(chunkX, chunkZ, offsetX, offsetZ);
        if (!renderedEdges.add(edgeKey)) {
            return;
        }

        double minX = chunkX * 16.0 - cameraPos.x;
        double maxX = minX + 16.0;
        double minZ = chunkZ * 16.0 - cameraPos.z;
        double maxZ = minZ + 16.0;

        if (offsetZ < 0) {
            drawBoundaryFace(buffer, matrix, minX, minZ, maxX, minZ, red, green, blue, alpha, cameraPos.y);
        } else if (offsetZ > 0) {
            drawBoundaryFace(buffer, matrix, maxX, maxZ, minX, maxZ, red, green, blue, alpha, cameraPos.y);
        } else if (offsetX < 0) {
            drawBoundaryFace(buffer, matrix, minX, maxZ, minX, minZ, red, green, blue, alpha, cameraPos.y);
        } else if (offsetX > 0) {
            drawBoundaryFace(buffer, matrix, maxX, minZ, maxX, maxZ, red, green, blue, alpha, cameraPos.y);
        }
    }

    /**
     * 绘制一段边界墙：按高度分带渐变，并随水平距离淡出，避免整面硬边和远处突然消失。
     * 坐标均相对相机。
     */
    private static void drawBoundaryFace(BufferBuilder buffer, Matrix4f matrix,
                                         double x1, double z1, double x2, double z2,
                                         float red, float green, float blue, float alpha, double cameraY) {
        float near = alpha * boundaryDistanceFade(x1, z1);
        float far = alpha * boundaryDistanceFade(x2, z2);
        if (near <= 0.0f && far <= 0.0f) {
            return;
        }
        double worldBottom = CITY_BORDER_MIN_HEIGHT - cameraY;
        double worldTop = CITY_BORDER_MAX_HEIGHT - cameraY;
        for (int band = 1; band < CITY_BORDER_BANDS.length; band++) {
            double bottom = Math.max(CITY_BORDER_BANDS[band - 1][0], worldBottom);
            double top = Math.min(CITY_BORDER_BANDS[band][0], worldTop);
            if (bottom >= top) {
                continue;
            }
            float low = (float) CITY_BORDER_BANDS[band - 1][1];
            float high = (float) CITY_BORDER_BANDS[band][1];
            buffer.vertex(matrix, (float) x1, (float) bottom, (float) z1).color(red, green, blue, near * low).endVertex();
            buffer.vertex(matrix, (float) x2, (float) bottom, (float) z2).color(red, green, blue, far * low).endVertex();
            buffer.vertex(matrix, (float) x2, (float) top, (float) z2).color(red, green, blue, far * high).endVertex();
            buffer.vertex(matrix, (float) x1, (float) top, (float) z1).color(red, green, blue, near * high).endVertex();
        }
    }

    private static float boundaryDistanceFade(double x, double z) {
        double distance = Math.sqrt(x * x + z * z);
        double left = (CITY_BORDER_RENDER_DISTANCE - distance) / (CITY_BORDER_RENDER_DISTANCE - CITY_BORDER_FADE_START);
        return (float) Math.max(0.0, Math.min(1.0, left));
    }

    private static long makeBoundaryEdgeKey(int chunkX, int chunkZ, int offsetX, int offsetZ) {
        int edgeX = offsetX < 0 ? chunkX * 2 : offsetX > 0 ? chunkX * 2 + 2 : chunkX * 2 + 1;
        int edgeZ = offsetZ < 0 ? chunkZ * 2 : offsetZ > 0 ? chunkZ * 2 + 2 : chunkZ * 2 + 1;
        return (((long) edgeX) << 32) ^ (edgeZ & 0xFFFFFFFFL);
    }

    /**
     * 渲染建筑界限（白色线条框）
     * menglannnn: minPos/maxPos是相对于控制盒的坐标，需要加上控制盒位置转换为世界坐标
     */
    private static void renderBuildingBounds(PoseStack poseStack, Vec3 cameraPos, BlockPos controlBoxPos) {
        PlacedBuildingManager.PlacedBuildingData building =
            PlacedBuildingManager.getBuildingByControlBox(controlBoxPos);

        if (building == null) {
            return;
        }

        // 计算建筑边界（相对坐标 + 控制盒位置 = 世界坐标）
        BlockPos minPos = building.minPos.offset(controlBoxPos);
        BlockPos maxPos = building.maxPos.offset(controlBoxPos);

        // 创建AABB
        AABB bounds = new AABB(
            minPos.getX(), minPos.getY(), minPos.getZ(),
            maxPos.getX() + 1, maxPos.getY() + 1, maxPos.getZ() + 1
        );

        // 渲染白色线条框
        renderBoxOutline(poseStack, cameraPos, bounds, COLOR_BUILDING_BOUNDS);
    }

    /**
     * 渲染预览图与附近建筑的侵入检测（menglannnn: 检测预览方块是否侵入已有建筑界限）
     * 仅放置预览图的玩家可见，同时显示被侵入建筑的白色界限框
     */
    private static void renderPreviewIntrusions(PoseStack poseStack, Vec3 cameraPos, Minecraft mc) {
        int revision = BuildingPreviewManager.getBlocksRevision();
        long now = mc.level.getGameTime();
        if (revision != cachedRevision || mc.level.dimension() != cachedLevel || Math.abs(now - cachedAt) >= INTRUSION_REFRESH_TICKS) {
            cachedRevision = revision;
            cachedLevel = mc.level.dimension();
            cachedAt = now;
            findIntrusions(mc);
        }
        renderIntrusions(poseStack, cameraPos, cachedIntrusions);

        // 渲染所有被侵入建筑的白色界限框（menglannnn: 让玩家清楚看到被侵入的建筑范围）
        for (PlacedBuildingManager.PlacedBuildingData building : cachedIntruded) {
            renderBuildingBoundsForIntrusion(poseStack, cameraPos, building);
        }
    }

    private static void findIntrusions(Minecraft mc) {
        cachedIntrusions = Map.of();
        cachedIntruded = Set.of();
        List<SchematicBlockData> previewBlocks = BuildingPreviewManager.getActiveBlocks();
        if (previewBlocks.isEmpty()) return;

        // 获取所有已放置的建筑
        var allBuildings = PlacedBuildingManager.getAllBuildings();
        if (allBuildings.isEmpty()) return;

        String currentWorldId = mc.level.dimension().location().toString();
        List<PlacedBuildingManager.PlacedBuildingData> candidates = new ArrayList<>();
        for (PlacedBuildingManager.PlacedBuildingData building : allBuildings) {
            // 只检测同一世界的建筑
            if (building.worldId.equals(currentWorldId)) candidates.add(building);
        }
        if (candidates.isEmpty()) return;

        // 记录被侵入的建筑，用于后续渲染界限框（menglannnn: 避免重复渲染同一建筑的界限）
        Set<PlacedBuildingManager.PlacedBuildingData> intrudedBuildings = new HashSet<>();
        Map<BlockPos, Integer> intrusions = new HashMap<>();

        for (SchematicBlockData previewBlock : previewBlocks) {
            BlockPos pos = previewBlock.pos();
            for (PlacedBuildingManager.PlacedBuildingData building : candidates) {
                // 检查预览方块是否在该建筑界限内
                if (!isPosInBuildingBounds(pos, building)) continue;

                BlockState worldState = mc.level.getBlockState(pos);
                int color;
                if (worldState.isAir()) {
                    // 侵入部分是空气 -> 半透明黄色
                    color = COLOR_INTRUSION_AIR;
                } else if (worldState.getBlock() == previewBlock.blockState().getBlock()) {
                    // 侵入部分是同种类方块 -> 半透明橙色
                    color = COLOR_INTRUSION_SAME;
                } else {
                    // 侵入部分是其他方块 -> 半透明红色
                    color = COLOR_INTRUSION_BLOCK;
                }
                intrusions.put(pos.immutable(), color);
                intrudedBuildings.add(building);
                break; // 找到一个侵入即可，不需要检查其他建筑
            }
        }
        cachedIntrusions = intrusions;
        cachedIntruded = intrudedBuildings;
    }

    /**
     * 渲染被侵入建筑的界限框（menglannnn: 专用于侵入检测时显示被侵入建筑的范围）
     */
    private static void renderBuildingBoundsForIntrusion(PoseStack poseStack, Vec3 cameraPos,
                                                          PlacedBuildingManager.PlacedBuildingData building) {
        // 计算建筑边界（相对坐标 + 控制盒位置 = 世界坐标）
        BlockPos minPos = building.minPos.offset(building.controlBoxPos);
        BlockPos maxPos = building.maxPos.offset(building.controlBoxPos);

        // 创建AABB
        AABB bounds = new AABB(
            minPos.getX(), minPos.getY(), minPos.getZ(),
            maxPos.getX() + 1, maxPos.getY() + 1, maxPos.getZ() + 1
        );

        // 渲染白色线条框
        renderBoxOutline(poseStack, cameraPos, bounds, COLOR_BUILDING_BOUNDS);
    }

    /**
     * 检查位置是否在建筑界限内（menglannnn: 包含边界）
     */
    private static boolean isPosInBuildingBounds(BlockPos pos, PlacedBuildingManager.PlacedBuildingData building) {
        BlockPos relPos = pos.subtract(building.controlBoxPos);
        return relPos.getX() >= building.minPos.getX() && relPos.getX() <= building.maxPos.getX()
            && relPos.getY() >= building.minPos.getY() && relPos.getY() <= building.maxPos.getY()
            && relPos.getZ() >= building.minPos.getZ() && relPos.getZ() <= building.maxPos.getZ();
    }

    /**
     * 渲染侵入方块的高亮面（menglannnn: 半透明彩色面覆盖在方块上）
     * 所有方块合并为一次绘制；同色相邻方块之间的内部面不绘制，避免颜色叠深。
     */
    private static void renderIntrusions(PoseStack poseStack, Vec3 cameraPos, Map<BlockPos, Integer> intrusions) {
        if (intrusions.isEmpty()) return;

        RenderSystem.enableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.depthMask(false);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);

        Tesselator tesselator = Tesselator.getInstance();
        BufferBuilder buffer = tesselator.getBuilder();
        buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        Matrix4f matrix = poseStack.last().pose();
        double lowest = Double.MAX_VALUE;
        double highest = -Double.MAX_VALUE;
        double nearest = Double.MAX_VALUE;
        for (BlockPos pos : intrusions.keySet()) {
            lowest = Math.min(lowest, pos.getY());
            highest = Math.max(highest, pos.getY() + 1);
            nearest = Math.min(nearest, pos.distToCenterSqr(cameraPos));
        }
        double scan = scanHeight(lowest, highest, Util.getMillis() / 1000.0);
        double line = edgeWidth(Math.sqrt(nearest));
        for (Map.Entry<BlockPos, Integer> entry : intrusions.entrySet()) {
            float fill = entry.getValue() == COLOR_INTRUSION_AIR ? FILL_ALPHA_AIR : FILL_ALPHA;
            for (Direction side : Direction.values()) {
                if (exposed(intrusions, entry.getKey(), side, entry.getValue())) {
                    addFace(buffer, matrix, cameraPos, entry.getKey(), side, fade(entry.getValue(), fill));
                }
            }
        }
        // 纹理、扫描光和边缘排在所有底色之后，混合顺序才固定；背向镜头的面先画。
        for (boolean facing : new boolean[] {false, true}) {
            float strength = facing ? 1.0f : FAR_SIDE;
            for (Map.Entry<BlockPos, Integer> entry : intrusions.entrySet()) {
                BlockPos pos = entry.getKey();
                int fill = entry.getValue();
                for (Direction side : Direction.values()) {
                    if (facing != faces(cameraPos, pos, side) || !exposed(intrusions, pos, side, fill)) continue;
                    if (fill == COLOR_INTRUSION_BLOCK) {
                        addHatching(buffer, matrix, cameraPos, pos, side, false, COLOR_HATCH_BLOCK);
                        addHatching(buffer, matrix, cameraPos, pos, side, true, COLOR_HATCH_BLOCK);
                    } else if (fill == COLOR_INTRUSION_SAME) {
                        addHatching(buffer, matrix, cameraPos, pos, side, false, COLOR_HATCH_SAME);
                    }
                    addScan(buffer, matrix, cameraPos, pos, side, fill, scan, strength);
                    addEdges(buffer, matrix, cameraPos, intrusions, pos, side, fill, line, strength);
                }
            }
        }
        tesselator.end();

        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
    }

    private static boolean exposed(Map<BlockPos, Integer> intrusions, BlockPos pos, Direction side, int color) {
        Integer beyond = intrusions.get(pos.relative(side));
        return beyond == null || beyond != color;
    }

    private static int fade(int color, float alpha) {
        return Math.round(Math.max(0.0f, Math.min(1.0f, alpha)) * 255.0f) << 24 | color & 0xFFFFFF;
    }

    /** 边缘和扫描光用同一色相里更亮的颜色。 */
    static int brighter(int color) {
        int result = 0;
        for (int shift = 16; shift >= 0; shift -= 8) {
            int channel = color >> shift & 0xFF;
            result |= channel + Math.round((255 - channel) * 0.34f) << shift;
        }
        return result;
    }

    /** 衬在亮线内侧的深色，同一色相。 */
    static int darker(int color) {
        int result = 0;
        for (int shift = 16; shift >= 0; shift -= 8) {
            result |= Math.round((color >> shift & 0xFF) * 0.30f) << shift;
        }
        return result;
    }

    /** 扫描光此刻的高度；扫完整个区域后停顿一会儿再从底部开始。 */
    static double scanHeight(double lowest, double highest, double seconds) {
        double travel = highest - lowest + SCAN_TAIL + SCAN_PAUSE;
        double moved = seconds * SCAN_SPEED % travel;
        return lowest + moved;
    }

    /** 边线此刻的宽度（格）；distance 为镜头到冲突区域的距离。 */
    static double edgeWidth(double distance) {
        return Math.max(EDGE_WIDTH, Math.min(EDGE_WIDTH_MAX, distance * EDGE_WIDTH_PER_BLOCK));
    }

    /** 这个面是否朝向镜头。 */
    private static boolean faces(Vec3 cameraPos, BlockPos pos, Direction side) {
        double plane = side.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1.0 : 0.0;
        return switch (side.getAxis()) {
            case X -> (cameraPos.x - pos.getX() - plane) * side.getStepX() > 0.0;
            case Y -> (cameraPos.y - pos.getY() - plane) * side.getStepY() > 0.0;
            case Z -> (cameraPos.z - pos.getZ() - plane) * side.getStepZ() > 0.0;
        };
    }

    /**
     * 冲突区域的轮廓：只在这一片面的外沿描边，一条细而亮的实线，内侧衬一圈深色和一点向里淡出的光；
     * 两条边相交的拐角加粗。同一片面内部的格线，只有侵入空气时画成很淡的细网格。
     */
    private static void addEdges(BufferBuilder buffer, Matrix4f matrix, Vec3 cameraPos, Map<BlockPos, Integer> intrusions, BlockPos pos, Direction side, int color, double line, float strength) {
        int bright = brighter(color);
        int dark = darker(color);
        boolean[] outline = new boolean[4];
        for (int edge = 0; edge < 4; edge++) {
            boolean far = edge % 2 == 1;
            Direction toward = Direction.fromAxisAndDirection(planeAxis(side, edge < 2), far ? Direction.AxisDirection.POSITIVE : Direction.AxisDirection.NEGATIVE);
            BlockPos beside = pos.relative(toward);
            Integer other = intrusions.get(beside);
            // 旁边是同一片面的延续时不描边；旁边凸出来一块则仍然是一条折线。
            outline[edge] = other == null || other != color || !exposed(intrusions, beside, side, color);
            if (outline[edge]) {
                addQuad(buffer, matrix, cameraPos, pos, side, OVERLAY_INFLATE * 3.0, fade(bright, 0.30f * strength), fade(bright, 0.0f), strip(edge < 2, far, line * RIM, line * RIM + GLOW_WIDTH));
                addQuad(buffer, matrix, cameraPos, pos, side, OVERLAY_INFLATE * 3.0, fade(dark, RIM_ALPHA * strength), fade(dark, RIM_ALPHA * strength), strip(edge < 2, far, line, line * RIM));
            } else if (color == COLOR_INTRUSION_AIR) {
                addQuad(buffer, matrix, cameraPos, pos, side, OVERLAY_INFLATE * 2.0, fade(bright, GRID_ALPHA * strength), fade(bright, GRID_ALPHA * strength), strip(edge < 2, far, 0.0, Math.max(GRID_WIDTH, line * 0.4)));
            }
        }
        for (int edge = 0; edge < 4; edge++) {
            if (outline[edge]) {
                addQuad(buffer, matrix, cameraPos, pos, side, OVERLAY_INFLATE * 4.0, fade(bright, EDGE_ALPHA * strength), fade(bright, EDGE_ALPHA * strength), strip(edge < 2, edge % 2 == 1, 0.0, line));
            }
        }
        int corner = fade(brighter(bright), EDGE_ALPHA * strength);
        int behind = fade(dark, RIM_ALPHA * strength);
        double wide = line * CORNER_WIDTH;
        double rim = line * (RIM - 1.0);
        for (int first = 0; first < 2; first++) {
            for (int second = 2; second < 4; second++) {
                if (outline[first] && outline[second]) {
                    addQuad(buffer, matrix, cameraPos, pos, side, OVERLAY_INFLATE * 5.0, behind, bracket(true, first == 1, second == 3, wide + rim, CORNER_LENGTH + rim));
                    addQuad(buffer, matrix, cameraPos, pos, side, OVERLAY_INFLATE * 5.0, behind, bracket(false, second == 3, first == 1, wide + rim, CORNER_LENGTH + rim));
                    addQuad(buffer, matrix, cameraPos, pos, side, OVERLAY_INFLATE * 6.0, corner, bracket(true, first == 1, second == 3, wide, CORNER_LENGTH));
                    addQuad(buffer, matrix, cameraPos, pos, side, OVERLAY_INFLATE * 6.0, corner, bracket(false, second == 3, first == 1, wide, CORNER_LENGTH));
                }
            }
        }
    }

    /** 拐角的一臂：贴着 (alongV, far) 这条边，从 end 指定的一端伸出 length。 */
    static double[][] bracket(boolean alongV, boolean far, boolean end, double width, double length) {
        double[][] corners = strip(alongV, far, 0.0, width);
        int along = alongV ? 1 : 0;
        for (double[] corner : corners) {
            corner[along] = end ? 1.0 - (1.0 - corner[along]) * length : corner[along] * length;
        }
        return corners;
    }

    /** 面内坐标 u（alongV 为 true 时要跨过的方向）和 v 各对应哪条世界轴，与 {@link #addQuad} 一致。 */
    private static Direction.Axis planeAxis(Direction side, boolean u) {
        return switch (side.getAxis()) {
            case X -> u ? Direction.Axis.Y : Direction.Axis.Z;
            case Y -> u ? Direction.Axis.X : Direction.Axis.Z;
            case Z -> u ? Direction.Axis.X : Direction.Axis.Y;
        };
    }

    /** 贴着一条边、从 from 到 to 的窄条；前两个角在外沿，后两个角在内侧。 */
    static double[][] strip(boolean alongV, boolean far, double from, double to) {
        double outer = far ? 1.0 - from : from;
        double inner = far ? 1.0 - to : to;
        return alongV ? new double[][] {{outer, 0.0}, {outer, 1.0}, {inner, 1.0}, {inner, 0.0}}
                : new double[][] {{0.0, outer}, {1.0, outer}, {1.0, inner}, {0.0, inner}};
    }

    /** 一道光从下往上扫过侧面，身后拖一段渐隐的尾迹；经过顶面时整面亮一下。 */
    private static void addScan(BufferBuilder buffer, Matrix4f matrix, Vec3 cameraPos, BlockPos pos, Direction side, int color, double scan, float strength) {
        int bright = brighter(color);
        if (side.getAxis() == Direction.Axis.Y) {
            double height = pos.getY() + (side == Direction.UP ? 1 : 0);
            double passed = scan - height;
            if (passed >= 0.0 && passed < SCAN_TAIL) {
                addFace(buffer, matrix, cameraPos, pos, side, fade(bright, 0.24f * strength * (float) (1.0 - passed / SCAN_TAIL)));
            }
            return;
        }
        double top = Math.min(1.0, scan - pos.getY());
        double bottom = Math.max(0.0, scan - SCAN_TAIL - pos.getY());
        if (top <= 0.0 || bottom >= 1.0) return;
        boolean vertical = side.getAxis() == Direction.Axis.X;
        double[][] corners = vertical ? new double[][] {{top, 0.0}, {top, 1.0}, {bottom, 1.0}, {bottom, 0.0}} : new double[][] {{0.0, top}, {1.0, top}, {1.0, bottom}, {0.0, bottom}};
        float head = (float) (1.0 - (scan - pos.getY() - top) / SCAN_TAIL);
        float tail = (float) (1.0 - (scan - pos.getY() - bottom) / SCAN_TAIL);
        addQuad(buffer, matrix, cameraPos, pos, side, OVERLAY_INFLATE * 2.5, fade(bright, 0.34f * strength * head * head), fade(bright, 0.34f * strength * tail * tail), corners);
    }

    private static void addFace(BufferBuilder buffer, Matrix4f matrix, Vec3 cameraPos, BlockPos pos, Direction side, int color) {
        addQuad(buffer, matrix, cameraPos, pos, side, OVERLAY_INFLATE, color, new double[][] {{0.0, 0.0}, {1.0, 0.0}, {1.0, 1.0}, {0.0, 1.0}});
    }

    /** 在一个面上绘制斜纹；间距能整除一格，相邻方块的斜纹首尾相接。 */
    private static void addHatching(BufferBuilder buffer, Matrix4f matrix, Vec3 cameraPos, BlockPos pos, Direction side, boolean mirrored, int color) {
        for (double[][] stripe : HATCH_STRIPES) {
            double[][] corners = new double[4][];
            for (int corner = 0; corner < 4; corner++) {
                corners[corner] = new double[] {mirrored ? 1.0 - stripe[corner][0] : stripe[corner][0], stripe[corner][1]};
            }
            addQuad(buffer, matrix, cameraPos, pos, side, OVERLAY_INFLATE * 2.0, color, corners);
        }
    }

    /** 单位正方形内的斜纹（u + v 在每条带内），四个角依次相连。 */
    static double[][][] hatchStripes(int perBlock, double width) {
        double[][][] stripes = new double[perBlock * 2][][];
        for (int i = 0; i < stripes.length; i++) {
            double from = (double) i / perBlock;
            double to = from + width;
            // 前一半从左边缘连到下边缘，后一半从上边缘连到右边缘。
            stripes[i] = i < perBlock
                    ? new double[][] {{from, 0.0}, {to, 0.0}, {0.0, to}, {0.0, from}}
                    : new double[][] {{1.0, from - 1.0}, {1.0, to - 1.0}, {to - 1.0, 1.0}, {from - 1.0, 1.0}};
        }
        return stripes;
    }

    /** 把面内坐标 (u, v) 放到方块的指定面上。只沿法线方向外扩；若同时放大面的边长，相邻面会重叠出深色线。 */
    private static void addQuad(BufferBuilder buffer, Matrix4f matrix, Vec3 cameraPos, BlockPos pos, Direction side, double shift, int color, double[][] corners) {
        addQuad(buffer, matrix, cameraPos, pos, side, shift, color, color, corners);
    }

    /** 前两个角用 first，后两个角用 last，中间渐变。 */
    private static void addQuad(BufferBuilder buffer, Matrix4f matrix, Vec3 cameraPos, BlockPos pos, Direction side, double shift, int first, int last, double[][] corners) {
        double x = pos.getX() - cameraPos.x + side.getStepX() * shift;
        double y = pos.getY() - cameraPos.y + side.getStepY() * shift;
        double z = pos.getZ() - cameraPos.z + side.getStepZ() * shift;
        double plane = side.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1.0 : 0.0;
        for (int i = 0; i < corners.length; i++) {
            double u = corners[i][0];
            double v = corners[i][1];
            int color = i < 2 ? first : last;
            double dx = side.getAxis() == Direction.Axis.X ? plane : u;
            double dy = side.getAxis() == Direction.Axis.Y ? plane : side.getAxis() == Direction.Axis.X ? u : v;
            double dz = side.getAxis() == Direction.Axis.Z ? plane : v;
            buffer.vertex(matrix, (float) (x + dx), (float) (y + dy), (float) (z + dz))
                    .color((color >> 16) & 0xFF, (color >> 8) & 0xFF, color & 0xFF, (color >> 24) & 0xFF).endVertex();
        }
    }

    /**
     * 渲染立方体边框（线条）
     */
    private static void renderBoxOutline(PoseStack poseStack, Vec3 cameraPos, AABB box, int color) {
        // 设置渲染状态
        RenderSystem.enableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();

        // 使用线条着色器，线宽才会在所有显卡上生效
        RenderSystem.setShader(GameRenderer::getRendertypeLinesShader);
        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);

        // 提取颜色分量
        float red = ((color >> 16) & 0xFF) / 255.0f;
        float green = ((color >> 8) & 0xFF) / 255.0f;
        float blue = (color & 0xFF) / 255.0f;
        float alpha = ((color >> 24) & 0xFF) / 255.0f;

        // 相对于相机的偏移
        box = box.inflate(OVERLAY_INFLATE);
        double minX = box.minX - cameraPos.x;
        double minY = box.minY - cameraPos.y;
        double minZ = box.minZ - cameraPos.z;
        double maxX = box.maxX - cameraPos.x;
        double maxY = box.maxY - cameraPos.y;
        double maxZ = box.maxZ - cameraPos.z;

        PoseStack.Pose matrix = poseStack.last();
        double[] low = {minX, minY, minZ};
        double[] high = {maxX, maxY, maxZ};

        // 先画完整的细线，再把每条边的两端加粗成拐角
        RenderSystem.lineWidth(OUTLINE_WIDTH);
        drawBoxEdges(matrix, low, high, red, green, blue, alpha * OUTLINE_ALPHA, false);
        RenderSystem.lineWidth(OUTLINE_CORNER_WIDTH);
        drawBoxEdges(matrix, low, high, red, green, blue, alpha, true);

        // 恢复渲染状态
        RenderSystem.lineWidth(1.0f);
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
    }

    /** 绘制立方体的 12 条边；cornersOnly 为 true 时每条边只画两端。 */
    private static void drawBoxEdges(PoseStack.Pose pose, double[] low, double[] high, float r, float g, float b, float a, boolean cornersOnly) {
        Tesselator tesselator = Tesselator.getInstance();
        BufferBuilder buffer = tesselator.getBuilder();
        buffer.begin(VertexFormat.Mode.LINES, DefaultVertexFormat.POSITION_COLOR_NORMAL);
        for (int axis = 0; axis < 3; axis++) {
            for (int side = 0; side < 4; side++) {
                double[] from = low.clone();
                from[(axis + 1) % 3] = (side & 1) == 0 ? low[(axis + 1) % 3] : high[(axis + 1) % 3];
                from[(axis + 2) % 3] = (side & 2) == 0 ? low[(axis + 2) % 3] : high[(axis + 2) % 3];
                double[] to = from.clone();
                to[axis] = high[axis];
                if (!cornersOnly) {
                    drawLine(buffer, pose, from[0], from[1], from[2], to[0], to[1], to[2], r, g, b, a);
                    continue;
                }
                double length = Math.min(OUTLINE_CORNER_LENGTH, (high[axis] - low[axis]) * 0.25);
                double[] near = from.clone();
                near[axis] += length;
                double[] far = to.clone();
                far[axis] -= length;
                drawLine(buffer, pose, from[0], from[1], from[2], near[0], near[1], near[2], r, g, b, a);
                drawLine(buffer, pose, to[0], to[1], to[2], far[0], far[1], far[2], r, g, b, a);
            }
        }
        tesselator.end();
    }

    /**
     * 绘制线段
     */
    private static void drawLine(BufferBuilder buffer, PoseStack.Pose pose,
                                  double x1, double y1, double z1,
                                  double x2, double y2, double z2,
                                  float r, float g, float b, float a) {
        float dx = (float) (x2 - x1);
        float dy = (float) (y2 - y1);
        float dz = (float) (z2 - z1);
        float length = Math.max(1.0E-4f, (float) Math.sqrt(dx * dx + dy * dy + dz * dz));
        buffer.vertex(pose.pose(), (float) x1, (float) y1, (float) z1).color(r, g, b, a)
                .normal(pose.normal(), dx / length, dy / length, dz / length).endVertex();
        buffer.vertex(pose.pose(), (float) x2, (float) y2, (float) z2).color(r, g, b, a)
                .normal(pose.normal(), dx / length, dy / length, dz / length).endVertex();
    }
}
