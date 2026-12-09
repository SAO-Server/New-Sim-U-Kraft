package com.xiaoliang.simukraft.client;

import com.xiaoliang.simukraft.client.gui.ManifestScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;

public final class ManifestClientHooks {
    private ManifestClientHooks() {
    }

    public static void openManifestScreen(ItemStack stack) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level != null) {
            minecraft.setScreen(new ManifestScreen(stack));
        }
    }
}
