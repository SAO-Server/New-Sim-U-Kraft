package com.xiaoliang.simukraft.client;

import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;

/** SAO 整合包各客户端模组共用的演出设置，由整合包界面写在本地玩家数据里；没有装它时取默认值。再加上原版的“隐藏闪电闪光”。 */
public final class EffectComfort {
    private EffectComfort() {
    }

    /** 0 为最简，1 为精简，2 为完整。只增减附加层次，不影响看清发生了什么。 */
    public static int quality(Minecraft mc) {
        if (mc.player == null) {
            return 2;
        }
        var tag = mc.player.getPersistentData();
        return tag.contains("sao_fx_quality") ? Mth.clamp(tag.getInt("sao_fx_quality"), 0, 2) : 2;
    }

    /** 玩家是否要求减弱闪光。 */
    public static boolean calm(Minecraft mc) {
        return mc.options.hideLightningFlash().get() || mc.player != null && mc.player.getPersistentData().getBoolean("sao_fx_no_flash");
    }
}
