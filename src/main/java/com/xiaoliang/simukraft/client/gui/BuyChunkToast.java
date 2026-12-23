package com.xiaoliang.simukraft.client.gui;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;

import javax.annotation.Nonnull;
import java.util.Objects;

public class BuyChunkToast extends AbstractWidget {
    private ChunkPos chunkPos;
    private double cost;
    private boolean success;
    private String errorMessage;
    private long startedAt; // 动画开始的真实时间（毫秒），与帧率无关
    private boolean leaving = false;
    private float opacity = 1.0F;
    private final int totalAnimationTime = 3000; // 总动画时间（毫秒）
    private boolean isVisible = true;
    private final int slideInTime = 300; // 滑入时间（毫秒）
    private final int displayTime = 2000; // 显示时间（毫秒）
    private final int slideOutTime = 700; // 滑出时间（毫秒）
    private final int originalX; // 原始X坐标（屏幕外）
    private final int originalY; // 原始Y坐标（屏幕外）
    private final int targetX; // 目标X坐标（屏幕内）

    public BuyChunkToast(int x, int y, ChunkPos chunkPos, double cost, boolean success, String errorMessage) {
        super(x, y, 200, 50, Component.empty());
        this.chunkPos = chunkPos;
        this.cost = cost;
        this.success = success;
        this.errorMessage = errorMessage;
        
        // 设置目标坐标（屏幕内）
        this.targetX = x;
        
        // 设置原始坐标（屏幕外，从右下角滑入）
        this.originalX = x + this.width;
        this.originalY = y;
        
        // 初始位置设置为屏幕外
        this.setX(originalX);
        this.setY(originalY);
        this.startedAt = Util.getMillis();
        playUiSound(SoundEvents.UI_TOAST_IN);
    }

    /**
     * 用新的购买结果替换当前内容。已停留的弹窗保持原位并重新计时；正在滑出的弹窗从当前位置滑回。
     */
    public void show(ChunkPos chunkPos, double cost, boolean success, String errorMessage) {
        this.chunkPos = chunkPos;
        this.cost = cost;
        this.success = success;
        this.errorMessage = errorMessage;
        // 由当前位置反推滑入进度，避免弹窗跳回屏幕外。
        float shown = Mth.clamp((float) (originalX - this.getX()) / (originalX - targetX), 0.0F, 1.0F);
        this.startedAt = Util.getMillis() - (long) (slideInTime * inverseEaseOut(shown));
        this.leaving = false;
        this.isVisible = true;
        playUiSound(SoundEvents.UI_TOAST_IN);
    }

    @Override
    public void renderWidget(@Nonnull GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTicks) {
        GuiGraphics safeGuiGraphics = nn(guiGraphics);
        var font = nn(Minecraft.getInstance().font);

        if (!isVisible) {
            return;
        }

        int textAlpha = Math.round(255 * opacity);
        // 字体渲染会把接近 0 的透明度当作不透明，因此提前停止绘制。
        if (textAlpha < 8) {
            return;
        }
        int bgAlpha = Math.round(128 * opacity); // 半透明背景
        int backgroundColor = (bgAlpha << 24) | 0x333333; // ARGB格式
        
        // 绘制背景
        safeGuiGraphics.fill(this.getX(), this.getY(), this.getX() + this.width, this.getY() + this.height, backgroundColor);
        
        // 绘制边框
        int borderColor = (bgAlpha << 24) | 0x000000; // 黑色边框
        safeGuiGraphics.fill(this.getX(), this.getY(), this.getX() + this.width, this.getY() + 1, borderColor); // 上边框
        safeGuiGraphics.fill(this.getX(), this.getY() + this.height - 1, this.getX() + this.width, this.getY() + this.height, borderColor); // 下边框
        safeGuiGraphics.fill(this.getX(), this.getY(), this.getX() + 1, this.getY() + this.height, borderColor); // 左边框
        safeGuiGraphics.fill(this.getX() + this.width - 1, this.getY(), this.getX() + this.width, this.getY() + this.height, borderColor); // 右边框
        
        // 绘制标题
        Component title;
        int titleColor;
        
        if (success) {
            // 购买成功
            title = Component.translatable("gui.buy_chunk_toast.title");
            titleColor = (textAlpha << 24) | 0x00FF00; // 绿色标题
            
            // 绘制区块位置
            String chunkCoords = safeString(String.format("(%d, %d)", chunkPos.x, chunkPos.z));
            Component coords = nn(Component.literal(chunkCoords));
            int coordsColor = (textAlpha << 24) | 0xFFFFFF; // 白色区块坐标
            safeGuiGraphics.drawString(font, coords, this.getX() + 10, this.getY() + 25, coordsColor);
            
            // 绘制花费金额
            String costText = safeString(String.format("$%.2f", cost));
            Component costComponent = nn(Component.literal(costText));
            int costColor = (textAlpha << 24) | 0x00FF00; // 绿色花费金额
            safeGuiGraphics.drawString(font, costComponent, this.getX() + 10, this.getY() + 40, costColor);
        } else {
            // 购买失败
            title = nn(Component.translatable("gui.buy_chunk_toast.failed"));
            titleColor = (textAlpha << 24) | 0xFF0000; // 红色标题
            
            // 绘制错误信息
            Component errorComponent = errorMessage != null && !errorMessage.isEmpty()
                    ? nn(Component.translatable(safeString(errorMessage)))
                    : nn(Component.empty());
            int errorColor = (textAlpha << 24) | 0xFFFFFF; // 白色错误信息
            safeGuiGraphics.drawString(font, errorComponent, this.getX() + 10, this.getY() + 25, errorColor);
        }
        
        safeGuiGraphics.drawString(font, nn(title), this.getX() + 10, this.getY() + 10, titleColor);
    }

    @Override
    public void updateWidgetNarration(@Nonnull NarrationElementOutput narrationElementOutput) {
        // 不需要旁白
    }

    /**
     * 更新动画
     */
    public void update() {
        long currentTime = Util.getMillis() - startedAt;

        // 1. 滑入阶段：先快后慢
        if (currentTime < slideInTime) {
            float progress = easeOut((float) currentTime / slideInTime);
            this.setX(Math.round(Mth.lerp(progress, originalX, targetX)));
            this.opacity = progress;
        }
        // 2. 显示阶段
        else if (currentTime < slideInTime + displayTime) {
            this.setX(targetX);
            this.opacity = 1.0F;
        }
        // 3. 滑出阶段：先慢后快，同时淡出
        else if (currentTime < totalAnimationTime) {
            if (!leaving) {
                leaving = true;
                playUiSound(SoundEvents.UI_TOAST_OUT);
            }
            float progress = (float) (currentTime - slideInTime - displayTime) / slideOutTime;
            progress = progress * progress * progress;
            this.setX(Math.round(Mth.lerp(progress, targetX, originalX)));
            this.opacity = 1.0F - progress;
        }
        // 4. 动画结束
        else {
            isVisible = false;
        }
    }

    private static float easeOut(float progress) {
        float left = 1.0F - progress;
        return 1.0F - left * left * left;
    }

    private static float inverseEaseOut(float value) {
        return 1.0F - (float) Math.cbrt(1.0F - value);
    }

    /**
     * 检查弹窗是否可见
     */
    public boolean isVisible() {
        return isVisible;
    }

    private static void playUiSound(SoundEvent soundEvent) {
        Minecraft.getInstance().getSoundManager().play(
                nn(SimpleSoundInstance.forUI(nn(soundEvent), 1.0F))
        );
    }

    @Nonnull
    private static <T> T nn(T value) {
        return Objects.requireNonNull(value);
    }

    @Nonnull
    private static String safeString(String value) {
        return nn(value);
    }
}
