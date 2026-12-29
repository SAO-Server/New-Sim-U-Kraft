package com.xiaoliang.simukraft.network;

import com.xiaoliang.simukraft.client.network.ClientPacketHandlers;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

@SuppressWarnings("null")
public class CityInfoResponsePacket {
    private final String cityName;
    private final int population;
    private final String mayorName;
    private final BlockPos cityCorePos;
    private final int cityLevel;

    public CityInfoResponsePacket(String cityName, int population, String mayorName, BlockPos cityCorePos, int cityLevel) {
        this.cityName = cityName;
        this.population = population;
        this.mayorName = mayorName;
        this.cityCorePos = cityCorePos;
        this.cityLevel = cityLevel;
    }

    public CityInfoResponsePacket(FriendlyByteBuf buf) {
        this.cityName = buf.readUtf();
        this.population = buf.readInt();
        this.mayorName = buf.readUtf();
        this.cityCorePos = buf.readBlockPos();
        this.cityLevel = buf.readInt();
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeUtf(this.cityName);
        buf.writeInt(this.population);
        buf.writeUtf(this.mayorName);
        buf.writeBlockPos(this.cityCorePos);
        buf.writeInt(this.cityLevel);
    }

    public static CityInfoResponsePacket decode(FriendlyByteBuf buf) {
        return new CityInfoResponsePacket(buf);
    }

    public static void handle(CityInfoResponsePacket message, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(
                Dist.CLIENT,
                () -> () -> ClientPacketHandlers.handleCityInfoResponse(
                        message.cityCorePos,
                        message.cityName,
                        message.population,
                        message.mayorName
                )
        ));
        ctx.get().setPacketHandled(true);
    }
}