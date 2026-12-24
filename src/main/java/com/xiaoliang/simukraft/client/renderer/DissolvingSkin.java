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

/**
 * 正在成形或消散的皮肤：按每个像素在身体上的高度决定先后，再加一点错落，边缘不是一条直线。
 * 直接改写皮肤贴图，不用自定义着色器，所以光照和光影包的表现与平时一样。
 * 每个正在传送的 NPC 各有一份，用完须调用 {@link #close()}。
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

    private final NativeImage skin;
    private final DynamicTexture body;
    private final DynamicTexture edge;
    final ResourceLocation bodyLocation;
    final ResourceLocation edgeLocation;
    private int drawn = Integer.MIN_VALUE;

    private DissolvingSkin(NativeImage skin) {
        this.skin = skin;
        this.body = new DynamicTexture(skin.getWidth(), skin.getHeight(), false);
        this.edge = new DynamicTexture(skin.getWidth(), skin.getHeight(), false);
        var textures = Minecraft.getInstance().getTextureManager();
        this.bodyLocation = textures.register(Simukraft.MOD_ID + "_teleport_body", this.body);
        this.edgeLocation = textures.register(Simukraft.MOD_ID + "_teleport_edge", this.edge);
    }

    /** 读不到皮肤时返回 null，此时 NPC 按原样直接显示。 */
    @Nullable
    static DissolvingSkin of(ResourceLocation skin) {
        try (InputStream in = Minecraft.getInstance().getResourceManager().open(skin)) {
            return new DissolvingSkin(NativeImage.read(in));
        } catch (IOException e) {
            Simukraft.LOGGER.debug("[DissolvingSkin] Cannot read skin {}", skin, e);
            return null;
        }
    }

    /** front 为 0 到 1，表示光已经升到身体的哪个高度；appearing 为 true 时光以下的部分可见，否则光以上的部分可见。 */
    void show(float front, boolean appearing) {
        int step = Math.round(front * 64.0F) * 2 + (appearing ? 1 : 0);
        if (step == this.drawn) {
            return;
        }
        this.drawn = step;
        NativeImage bodyPixels = this.body.getPixels();
        NativeImage edgePixels = this.edge.getPixels();
        if (bodyPixels == null || edgePixels == null) {
            return;
        }
        float at = reach(front);
        int width = this.skin.getWidth();
        int height = this.skin.getHeight();
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                float past = at - threshold(x * LAYOUT / width, y * LAYOUT / width);
                float inside = appearing ? past : -past;
                boolean solid = inside > 0.0F && this.skin.getPixelRGBA(x, y) >>> 24 > 25;
                bodyPixels.setPixelRGBA(x, y, solid ? this.skin.getPixelRGBA(x, y) : 0);
                edgePixels.setPixelRGBA(x, y, solid && inside < EDGE ? glow(1.0F - inside / EDGE) : 0);
            }
        }
        this.body.upload();
        this.edge.upload();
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
        this.skin.close();
    }
}
