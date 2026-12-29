package com.xiaoliang.simukraft.network;

import com.xiaoliang.simukraft.client.network.ClientPacketHandlers;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

@SuppressWarnings("null")
public class MaterialRequirementsResponsePacket {
    private final List<TaskMaterialInfo> tasks;

    public MaterialRequirementsResponsePacket(List<TaskMaterialInfo> tasks) {
        this.tasks = tasks;
    }

    public MaterialRequirementsResponsePacket(FriendlyByteBuf buf) {
        int taskSize = buf.readInt();
        this.tasks = new ArrayList<>();
        for (int t = 0; t < taskSize; t++) {
            String taskName = buf.readUtf();
            String builderName = buf.readUtf();
            int materialSize = buf.readInt();
            List<MaterialInfo> materials = new ArrayList<>();
            for (int i = 0; i < materialSize; i++) {
                String blockId = buf.readUtf();
                String displayName = buf.readUtf();
                int count = buf.readInt();
                materials.add(new MaterialInfo(blockId, displayName, count));
            }
            this.tasks.add(new TaskMaterialInfo(taskName, builderName, materials));
        }
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeInt(tasks.size());
        for (TaskMaterialInfo task : tasks) {
            buf.writeUtf(task.taskName);
            buf.writeUtf(task.builderName);
            buf.writeInt(task.materials.size());
            for (MaterialInfo material : task.materials) {
                buf.writeUtf(material.blockId);
                buf.writeUtf(material.displayName);
                buf.writeInt(material.count);
            }
        }
    }

    public static MaterialRequirementsResponsePacket decode(FriendlyByteBuf buf) {
        return new MaterialRequirementsResponsePacket(buf);
    }

    public static void handle(MaterialRequirementsResponsePacket packet, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(
                Dist.CLIENT,
                () -> () -> ClientPacketHandlers.handleMaterialRequirementsResponse(packet.tasks)
        ));
        ctx.get().setPacketHandled(true);
    }

    public static class TaskMaterialInfo {
        public final String taskName;
        public final String builderName;
        public final List<MaterialInfo> materials;

        public TaskMaterialInfo(String taskName, String builderName, List<MaterialInfo> materials) {
            this.taskName = taskName;
            this.builderName = builderName;
            this.materials = materials;
        }
    }

    public static class MaterialInfo {
        public final String blockId;
        public final String displayName;
        public final int count;

        public MaterialInfo(String blockId, String displayName, int count) {
            this.blockId = blockId;
            this.displayName = displayName;
            this.count = count;
        }
    }
}
