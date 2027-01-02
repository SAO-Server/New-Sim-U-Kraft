package com.xiaoliang.simukraft.client.gui;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;

import javax.annotation.Nonnull;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 购买区块结果弹窗，从地图右下角滑入。宽度随内容变化，超出可用宽度的提示自动换行并向上增高。
 */
public class BuyChunkToast extends AbstractWidget {
    private static final int MIN_WIDTH = 200;
    private static final int MAX_WIDTH = 280;
    private static final int PADDING = 10;
    private static final int TITLE_GAP = 15; // 标题到正文的行距
    private static final int LINE_HEIGHT = 11;
    private static final int COLOR_SUCCESS = 0x55FF55;
    private static final int COLOR_FAILED = 0xFF5555;
    private static final int COLOR_TEXT = 0xFFFFFF;

    private final int right; // 停留时的右边缘
    private final int bottom; // 下边缘，内容变高时向上生长
    private final int availableWidth;
    private boolean success;
    private Component title = Component.empty();
    private List<FormattedCharSequence> lines = List.of();
    private int displayTime; // 停留时间（毫秒）
    private long startedAt; // 动画开始的真实时间（毫秒），与帧率无关
    private boolean leaving = false;
    private float opacity = 1.0F;
    private boolean isVisible = true;
    private final int slideInTime = 300; // 滑入时间（毫秒）
    private final int slideOutTime = 700; // 滑出时间（毫秒）
    private int originalX; // 滑入前的X坐标（屏幕外）
    private int targetX; // 停留时的X坐标（屏幕内）

    /**
     * @param right 停留时的右边缘
     * @param bottom 停留时的下边缘
     * @param availableWidth 允许占用的最大宽度
     */
    public BuyChunkToast(int right, int bottom, int availableWidth, ChunkPos chunkPos, double cost, boolean success, String errorMessage) {
        super(right, bottom, MIN_WIDTH, 0, Component.empty());
        this.right = right;
        this.bottom = bottom;
        this.availableWidth = availableWidth;
        layout(chunkPos, cost, success, errorMessage);
        this.setX(originalX);
        this.startedAt = Util.getMillis();
        playUiSound(SoundEvents.UI_TOAST_IN);
    }

    /**
     * 用新的购买结果替换当前内容。已停留的弹窗保持原位并重新计时；正在滑出的弹窗从当前位置滑回。
     */
    public void show(ChunkPos chunkPos, double cost, boolean success, String errorMessage) {
        // 由当前位置反推滑入进度，避免弹窗跳回屏幕外。
        float shown = Mth.clamp((float) (originalX - this.getX()) / (originalX - targetX), 0.0F, 1.0F);
        layout(chunkPos, cost, success, errorMessage);
        this.startedAt = Util.getMillis() - (long) (slideInTime * inverseEaseOut(shown));
        this.leaving = false;
        this.isVisible = true;
        playUiSound(SoundEvents.UI_TOAST_IN);
    }

    /** 按内容计算文字、尺寸和停留时间。 */
    private void layout(ChunkPos chunkPos, double cost, boolean success, String errorMessage) {
        Font font = nn(Minecraft.getInstance().font);
        this.success = success;
        this.title = Component.translatable(success ? "gui.buy_chunk_toast.title" : "gui.buy_chunk_toast.failed");
        List<Component> body = new ArrayList<>();
        if (success) {
            body.add(Component.literal(String.format("(%d, %d)", chunkPos.x, chunkPos.z)));
            body.add(Component.literal(String.format("$%.2f", cost)).withStyle(style -> style.withColor(COLOR_SUCCESS)));
        } else if (errorMessage != null && !errorMessage.isEmpty()) {
            body.add(Component.translatable(errorMessage));
        }
        int widest = font.width(title);
        for (Component line : body) {
            widest = Math.max(widest, font.width(line));
        }
        this.width = fitWidth(widest, availableWidth);
        List<FormattedCharSequence> wrapped = new ArrayList<>();
        for (Component line : body) {
            wrapped.addAll(font.split(line, this.width - PADDING * 2));
        }
        this.lines = wrapped;
        this.height = PADDING + TITLE_GAP + wrapped.size() * LINE_HEIGHT + PADDING - 3;
        this.targetX = right - this.width;
        this.originalX = right + PADDING;
        this.setY(bottom - this.height);
        // 失败原因需要读完，停得更久。
        this.displayTime = success ? 2000 : 3500;
    }

    /** 内容宽度加边距，限制在最小、最大和可用宽度之间。 */
    static int fitWidth(int textWidth, int availableWidth) {
        return Math.min(Math.max(MIN_WIDTH, Math.min(MAX_WIDTH, textWidth + PADDING * 2)), Math.max(PADDING * 4, availableWidth));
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
        int bgAlpha = Math.round(208 * opacity); // 压住下方的地图颜色，保证文字可读
        int backgroundColor = (bgAlpha << 24) | 0x1E1E1E; // ARGB格式
        
        // 绘制背景
        safeGuiGraphics.fill(this.getX(), this.getY(), this.getX() + this.width, this.getY() + this.height, backgroundColor);
        
        // 绘制边框
        int borderColor = (bgAlpha << 24) | 0x000000; // 黑色边框
        safeGuiGraphics.fill(this.getX(), this.getY(), this.getX() + this.width, this.getY() + 1, borderColor); // 上边框
        safeGuiGraphics.fill(this.getX(), this.getY() + this.height - 1, this.getX() + this.width, this.getY() + this.height, borderColor); // 下边框
        safeGuiGraphics.fill(this.getX(), this.getY(), this.getX() + 1, this.getY() + this.height, borderColor); // 左边框
        safeGuiGraphics.fill(this.getX() + this.width - 1, this.getY(), this.getX() + this.width, this.getY() + this.height, borderColor); // 右边框
        
        // 左侧色条与标题同色
        int accent = success ? COLOR_SUCCESS : COLOR_FAILED;
        safeGuiGraphics.fill(this.getX() + 1, this.getY() + 1, this.getX() + 4, this.getY() + this.height - 1, (textAlpha << 24) | accent);

        safeGuiGraphics.drawString(font, title, this.getX() + PADDING, this.getY() + PADDING, (textAlpha << 24) | accent);
        int lineY = this.getY() + PADDING + TITLE_GAP;
        for (FormattedCharSequence line : lines) {
            safeGuiGraphics.drawString(font, line, this.getX() + PADDING, lineY, (textAlpha << 24) | COLOR_TEXT);
            lineY += LINE_HEIGHT;
        }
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
        else if (currentTime < slideInTime + displayTime + slideOutTime) {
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
}
