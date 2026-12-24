package com.xiaoliang.simukraft.client.renderer;

import com.mojang.blaze3d.platform.NativeImage;
import com.xiaoliang.simukraft.Simukraft;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

import javax.annotation.Nullable;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

/**
 * 正在成形或消散的皮肤：按每个像素在身体上的高度决定先后，再加一点错落，边缘不是一条直线。
 * 直接改写皮肤贴图，不用自定义着色器，所以光照和光影包的表现与平时一样。
 * 每个仔细画的传送中的 NPC 各有一份，用完须调用 {@link #close()}。
 */
final class DissolvingSkin implements AutoCloseable {
    /** 皮肤布局的边长（像素）；高清皮肤按比例对应。 */
    private static final int LAYOUT = 64;
    private static final float MODEL_HEIGHT = 32.0F;
    /** 发亮边缘的宽度，与 {@link #threshold} 同一单位。 */
    static final float EDGE = 0.11F;
    /** 错落的幅度。 */
    private static final float RAGGED = 0.12F;
    private static final int EDGE_PALE = 0xF6ECFF;
    private static final int EDGE_VIOLET = 0x8A3CFF;

    /** 传送期间读过的皮肤；成批传送时很多 NPC 用同一张，不必各读各算。 */
    private static final Map<ResourceLocation, Source> SOURCES = new HashMap<>();

    /** 一张皮肤里不随进度变化的部分，按行排列：每个像素的颜色（ABGR，看不见的为 0），以及光升到多高时轮到它。 */
    record Source(int width, int height, int[] colors, float[] thresholds) {
        static Source of(NativeImage skin) {
            int width = skin.getWidth();
            int height = skin.getHeight();
            int[] colors = new int[width * height];
            float[] thresholds = new float[width * height];
            for (int y = 0, i = 0; y < height; y++) {
                for (int x = 0; x < width; x++, i++) {
                    int color = skin.getPixelRGBA(x, y);
                    colors[i] = color >>> 24 > 25 ? color : 0;
                    thresholds[i] = threshold(x * LAYOUT / width, y * LAYOUT / width);
                }
            }
            return new Source(width, height, colors, thresholds);
        }
    }

    private final Source source;
    private final DynamicTexture body;
    private final DynamicTexture edge;
    final ResourceLocation bodyLocation;
    final ResourceLocation edgeLocation;
    private int drawn = Integer.MIN_VALUE;

    private DissolvingSkin(Source source) {
        this.source = source;
        this.body = new DynamicTexture(source.width(), source.height(), true);
        this.edge = new DynamicTexture(source.width(), source.height(), true);
        var textures = Minecraft.getInstance().getTextureManager();
        this.bodyLocation = textures.register(Simukraft.MOD_ID + "_teleport_body", this.body);
        this.edgeLocation = textures.register(Simukraft.MOD_ID + "_teleport_edge", this.edge);
    }

    /** 读不到皮肤时返回 null，此时 NPC 按原样直接显示。 */
    @Nullable
    static DissolvingSkin of(ResourceLocation skin) {
        Source known = SOURCES.get(skin);
        if (known != null) {
            return new DissolvingSkin(known);
        }
        try (InputStream in = Minecraft.getInstance().getResourceManager().open(skin); NativeImage image = NativeImage.read(in)) {
            Source read = Source.of(image);
            SOURCES.put(skin, read);
            return new DissolvingSkin(read);
        } catch (IOException e) {
            Simukraft.LOGGER.debug("[DissolvingSkin] Cannot read skin {}", skin, e);
            return null;
        }
    }

    /** 没有身体在传送时丢掉读过的皮肤，资源包换了也不会用到旧的。 */
    static void forget() {
        SOURCES.clear();
    }

    /** front 为 0 到 1，表示光已经升到身体的哪个高度；appearing 为 true 时光以下的部分可见，否则光以上的部分可见。 */
    void show(float front, boolean appearing) {
        int step = Math.round(front * 64.0F) * 2 + (appearing ? 1 : 0);
        if (step == this.drawn) {
            return;
        }
        // 新贴图在显存里的内容不确定，第一次总要上传；以后只上传像素真的变了的那张。
        boolean bodyChanged = this.drawn == Integer.MIN_VALUE;
        boolean edgeChanged = bodyChanged;
        this.drawn = step;
        NativeImage bodyPixels = this.body.getPixels();
        NativeImage edgePixels = this.edge.getPixels();
        if (bodyPixels == null || edgePixels == null) {
            return;
        }
        float at = reach(front);
        int[] colors = this.source.colors();
        float[] thresholds = this.source.thresholds();
        for (int y = 0, i = 0; y < this.source.height(); y++) {
            for (int x = 0; x < this.source.width(); x++, i++) {
                if (colors[i] == 0) {
                    continue;
                }
                float past = at - thresholds[i];
                float inside = appearing ? past : -past;
                int color = inside > 0.0F ? colors[i] : 0;
                int light = inside > 0.0F && inside < EDGE ? glow(1.0F - inside / EDGE) : 0;
                if (bodyPixels.getPixelRGBA(x, y) != color) {
                    bodyPixels.setPixelRGBA(x, y, color);
                    bodyChanged = true;
                }
                if (edgePixels.getPixelRGBA(x, y) != light) {
                    edgePixels.setPixelRGBA(x, y, light);
                    edgeChanged = true;
                }
            }
        }
        if (bodyChanged) {
            this.body.upload();
        }
        if (edgeChanged) {
            this.edge.upload();
        }
    }

    /** 0 到 1 的进度换算成与 {@link #threshold} 可比的值：0 时一个像素都没到，1 时连发亮的边缘也走完了。 */
    static float reach(float front) {
        return -RAGGED + front * (1.0F + 2.0F * RAGGED + EDGE);
    }

    /** 最前沿接近白色，随后是紫色并逐渐变淡。返回 NativeImage 用的 ABGR。 */
    private static int glow(float heat) {
        float white = Mth.clamp((heat - 0.45F) / 0.4F, 0.0F, 1.0F);
        int red = Math.round(Mth.lerp(white, EDGE_VIOLET >> 16 & 255, EDGE_PALE >> 16 & 255));
        int green = Math.round(Mth.lerp(white, EDGE_VIOLET >> 8 & 255, EDGE_PALE >> 8 & 255));
        int blue = Math.round(Mth.lerp(white, EDGE_VIOLET & 255, EDGE_PALE & 255));
        int alpha = Math.round(255.0F * Mth.clamp(heat * 1.7F, 0.0F, 1.0F));
        return alpha << 24 | blue << 16 | green << 8 | red;
    }

    /** 皮肤上 (u, v) 处的像素在光升到多高时轮到它：脚底约为 0，头顶约为 1。 */
    static float threshold(int u, int v) {
        // 相邻的 2×2 像素倾向于一起出现，再加逐像素的错落，看起来是一块块碎开而不是雪花。
        float clump = hash(u >> 1, v >> 1) * 0.6F + hash(u + 97, v + 31) * 0.4F;
        return heightOf(u, v) / MODEL_HEIGHT + (clump - 0.5F) * 2.0F * RAGGED;
    }

    /** 皮肤布局中一个像素离脚底的高度（模型像素，0 到 32）。每个部件的展开图上方是顶面和底面，下方是四个侧面。 */
    static float heightOf(int u, int v) {
        if (v < 16) {
            return partHeight(u % 32, v, 8, 8, 8, 32);
        }
        int row = (v - 16) % 16;
        boolean lower = v >= 48;
        if (lower ? u < 32 : u < 16) {
            return partHeight(u % 16, row, 4, 12, 4, 12);
        }
        if (!lower && u < 40) {
            return partHeight(u - 16, row, 8, 12, 4, 24);
        }
        return partHeight(lower ? u % 16 : (u - 40) % 16, row, 4, 12, 4, 24);
    }

    private static float partHeight(int column, int row, int width, int height, int depth, int top) {
        if (row >= depth) {
            return top - (row - depth) - 0.5F;
        }
        return column < depth + width ? top : top - height;
    }

    private static float hash(int x, int y) {
        int h = x * 374761393 + y * 668265263;
        h = (h ^ h >>> 13) * 1274126177;
        return ((h ^ h >>> 16) & 0xFFFF) / 65535.0F;
    }

    @Override
    public void close() {
        var textures = Minecraft.getInstance().getTextureManager();
        textures.release(this.bodyLocation);
        textures.release(this.edgeLocation);
    }
}
