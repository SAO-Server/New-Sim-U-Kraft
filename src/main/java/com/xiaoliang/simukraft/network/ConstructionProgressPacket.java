package com.xiaoliang.simukraft.network;

import com.xiaoliang.simukraft.client.network.ClientPacketHandlers;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

@SuppressWarnings("null")
public class ConstructionProgressPacket {
    private final BlockPos buildBoxPos;
    private final String buildingName;
    private final int progress;

    public ConstructionProgressPacket(BlockPos buildBoxPos, String buildingName, int progress) {
        this.buildBoxPos = buildBoxPos;
        this.buildingName = buildingName;
        this.progress = progress;
    }

    public ConstructionProgressPacket(FriendlyByteBuf buf) {
        this.buildBoxPos = buf.readBlockPos();
        this.buildingName = buf.readUtf();
        this.progress = buf.readInt();
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeBlockPos(buildBoxPos);
        buf.writeUtf(buildingName);
        buf.writeInt(progress);
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(
                Dist.CLIENT,
                () -> () -> ClientPacketHandlers.handleConstructionProgress(buildBoxPos, progress)
        ));
        ctx.get().setPacketHandled(true);
    }

    public BlockPos getBuildBoxPos() {
        return buildBoxPos;
    }

    public String getBuildingName() {
        return buildingName;
    }

    public int getProgress() {
        return progress;
    }
}