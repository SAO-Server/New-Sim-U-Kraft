package com.xiaoliang.simukraft.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * Client-only screen openers invoked from common block/item classes via DistExecutor.
 */
@OnlyIn(Dist.CLIENT)
public final class ClientScreenHooks {
    private ClientScreenHooks() {
    }

    public static void openOtherControlBoxScreen(BlockPos pos) {
        Minecraft.getInstance().setScreen(new OtherControlBoxScreen(pos));
    }
}
