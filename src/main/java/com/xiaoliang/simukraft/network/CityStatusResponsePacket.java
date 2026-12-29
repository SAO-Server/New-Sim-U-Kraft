package com.xiaoliang.simukraft.network;

import com.xiaoliang.simukraft.client.network.ClientPacketHandlers;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

@SuppressWarnings("null")
public class CityStatusResponsePacket {
    private final boolean hasCity;
    private final boolean isOwner;
    private final boolean hasData;
    private final BlockPos cityCorePos;
    private final String cityName;
    private final int population;
    private final String mayorName;

    public CityStatusResponsePacket(boolean hasCity, boolean isOwner, boolean hasData, BlockPos cityCorePos, String cityName, int population, String mayorName) {
        this.hasCity = hasCity;
        this.isOwner = isOwner;
        this.hasData = hasData;
        this.cityCorePos = cityCorePos;
        this.cityName = cityName;
        this.population = population;
        this.mayorName = mayorName;
    }

    public CityStatusResponsePacket(FriendlyByteBuf buf) {
        this.hasCity = buf.readBoolean();
        this.isOwner = buf.readBoolean();
        this.hasData = buf.readBoolean();
        this.cityCorePos = buf.readBlockPos();
        this.cityName = buf.readUtf();
        this.population = buf.readInt();
        this.mayorName = buf.readUtf();
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeBoolean(this.hasCity);
        buf.writeBoolean(this.isOwner);
        buf.writeBoolean(this.hasData);
        buf.writeBlockPos(this.cityCorePos);
        buf.writeUtf(this.cityName);
        buf.writeInt(this.population);
        buf.writeUtf(this.mayorName);
    }

    public static CityStatusResponsePacket decode(FriendlyByteBuf buf) {
        return new CityStatusResponsePacket(buf);
    }

    public static void handle(CityStatusResponsePacket message, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(
                Dist.CLIENT,
                () -> () -> ClientPacketHandlers.handleCityStatusResponse(
                        message.hasCity,
                        message.isOwner,
                        message.hasData,
                        message.cityCorePos,
                        message.cityName,
                        message.population,
                        message.mayorName
                )
        ));
        ctx.get().setPacketHandled(true);
    }
}