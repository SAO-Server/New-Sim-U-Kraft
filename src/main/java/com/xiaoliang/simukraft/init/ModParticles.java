package com.xiaoliang.simukraft.init;

import com.xiaoliang.simukraft.Simukraft;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public class ModParticles {
    public static final DeferredRegister<ParticleType<?>> PARTICLE_TYPES =
            DeferredRegister.create(ForgeRegistries.PARTICLE_TYPES, Simukraft.MOD_ID);

    /** NPC 传送光柱。以 count = 0 发送：x 速度大于 0 表示到达，否则表示离开；y 速度是 NPC 身高。 */
    public static final RegistryObject<SimpleParticleType> TELEPORT =
            PARTICLE_TYPES.register("teleport", () -> new SimpleParticleType(false));
}
