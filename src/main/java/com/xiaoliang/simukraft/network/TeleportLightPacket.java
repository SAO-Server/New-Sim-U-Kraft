package com.xiaoliang.simukraft.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 告诉客户端某个 NPC 正在传送，由客户端自己画光。只影响画面，走可选频道 {@link NetworkManager#EFFECTS}。
 *
 * @param npcId  NPC 的实体编号；身体的成形与消散只作用于这一个实体，旁边的 NPC 不受影响
 * @param kind   {@link #DEPART}、{@link #ARRIVE}、{@link #GATHER} 或 {@link #LINGER}
 * @param at     脚下的位置
 * @param height NPC 身高（格）
 * @param motes  后两种的光点数
 */
public record TeleportLightPacket(int npcId, int kind, Vec3 at, float height, int motes) {
    public static final int DEPART = 0, ARRIVE = 1, GATHER = 2, LINGER = 3;

    public static void encode(TeleportLightPacket packet, FriendlyByteBuf buffer) {
        buffer.writeVarInt(packet.npcId);
        buffer.writeByte(packet.kind);
        buffer.writeDouble(packet.at.x);
        buffer.writeDouble(packet.at.y);
        buffer.writeDouble(packet.at.z);
        buffer.writeFloat(packet.height);
        buffer.writeByte(packet.motes);
    }

    public static TeleportLightPacket decode(FriendlyByteBuf buffer) {
        return new TeleportLightPacket(buffer.readVarInt(), buffer.readByte(),
                new Vec3(buffer.readDouble(), buffer.readDouble(), buffer.readDouble()), buffer.readFloat(), buffer.readByte());
    }

    public static void handle(TeleportLightPacket packet, Supplier<NetworkEvent.Context> context) {
        context.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> com.xiaoliang.simukraft.client.renderer.TeleportingBodies.receive(packet)));
        context.get().setPacketHandled(true);
    }
}
