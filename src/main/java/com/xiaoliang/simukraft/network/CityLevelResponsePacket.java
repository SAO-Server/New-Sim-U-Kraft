package com.xiaoliang.simukraft.network;

import com.xiaoliang.simukraft.client.network.ClientPacketHandlers;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

@SuppressWarnings("null")
public class CityLevelResponsePacket {
    private final BlockPos cityCorePos;
    private final int cityLevel;

    public CityLevelResponsePacket(BlockPos cityCorePos, int cityLevel) {
        this.cityCorePos = cityCorePos;
        this.cityLevel = cityLevel;
    }

    public CityLevelResponsePacket(FriendlyByteBuf buf) {
        this.cityCorePos = buf.readBlockPos();
        this.cityLevel = buf.readInt();
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeBlockPos(this.cityCorePos);
        buf.writeInt(this.cityLevel);
    }

    public static CityLevelResponsePacket decode(FriendlyByteBuf buf) {
        return new CityLevelResponsePacket(buf);
    }

    public static void handle(CityLevelResponsePacket message, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(
                Dist.CLIENT,
                () -> () -> ClientPacketHandlers.handleCityLevelResponse(message.cityCorePos, message.cityLevel)
        ));
        ctx.get().setPacketHandled(true);
    }
}
