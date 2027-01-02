package com.xiaoliang.simukraft.network;

import com.xiaoliang.simukraft.employment.service.EmploymentAction;
import com.xiaoliang.simukraft.employment.service.EmploymentActionHandler;
import com.xiaoliang.simukraft.employment.service.EmploymentActionRequest;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

@SuppressWarnings("null")
public class EmploymentCommandPacket {
    private final EmploymentCommandType commandType;
    private final UUID npcUuid;
    private final BlockPos workplacePos;
    private final String workBlockType;
    private final String jobType;
    private final String dimensionId;

    public EmploymentCommandPacket(EmploymentCommandType commandType, UUID npcUuid, BlockPos workplacePos, String workBlockType, String jobType, String dimensionId) {
        this.commandType = commandType;
        this.npcUuid = npcUuid;
        this.workplacePos = workplacePos;
        this.workBlockType = workBlockType;
        this.jobType = jobType;
        this.dimensionId = dimensionId;
    }

    // ==================== 工厂方法 ====================

    /**
     * 创建雇佣命令包
     * @param npcUuid NPC的UUID
     * @param workplacePos 工作位置
     * @param workBlockType 工作方块类型 (如 "build_box", "industrial", "farmland" 等)
     * @param jobType 职业类型 (如 "builder", "planner", "shepherd" 等)
     * @param dimensionId 维度ID (如 "minecraft:overworld")
     */
    public static EmploymentCommandPacket hire(UUID npcUuid, BlockPos workplacePos,
                                               String workBlockType, String jobType, String dimensionId) {
        return new EmploymentCommandPacket(EmploymentCommandType.HIRE, npcUuid, workplacePos,
                                          workBlockType, jobType, dimensionId);
    }

    /**
     * 创建解雇命令包（通过NPC）
     * @param npcUuid NPC的UUID
     */
    public static EmploymentCommandPacket fireByNpc(UUID npcUuid) {
        return new EmploymentCommandPacket(EmploymentCommandType.FIRE_BY_NPC, npcUuid, null, "", "", "");
    }

    /**
     * 创建解雇命令包（通过工作地点）
     * @param workplacePos 工作位置
     * @param dimensionId 维度ID
     */
    public static EmploymentCommandPacket fireByWorkplace(BlockPos workplacePos, String dimensionId) {
        return new EmploymentCommandPacket(EmploymentCommandType.FIRE_BY_WORKPLACE, null, workplacePos, "", "", dimensionId);
    }

    /**
     * 创建查询快照命令包
     * @param workplacePos 工作位置
     * @param workBlockType 工作方块类型
     * @param dimensionId 维度ID
     */
    public static EmploymentCommandPacket querySnapshot(BlockPos workplacePos, String workBlockType, String dimensionId) {
        return new EmploymentCommandPacket(EmploymentCommandType.QUERY_SNAPSHOT, null, workplacePos,
                                          workBlockType, "", dimensionId);
    }

    public EmploymentCommandPacket(FriendlyByteBuf buf) {
        int ordinal = buf.readInt();
        EmploymentCommandType[] types = EmploymentCommandType.values();
        this.commandType = (ordinal >= 0 && ordinal < types.length)
                ? types[ordinal]
                : EmploymentCommandType.QUERY_SNAPSHOT;
        this.npcUuid = buf.readBoolean() ? buf.readUUID() : null;
        this.workplacePos = buf.readBoolean() ? buf.readBlockPos() : null;
        this.workBlockType = buf.readUtf();
        this.jobType = buf.readUtf();
        this.dimensionId = buf.readUtf();
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeInt(commandType.ordinal());
        buf.writeBoolean(npcUuid != null);
        if (npcUuid != null) {
            buf.writeUUID(npcUuid);
        }
        buf.writeBoolean(workplacePos != null);
        if (workplacePos != null) {
            buf.writeBlockPos(workplacePos);
        }
        buf.writeUtf(workBlockType != null ? workBlockType : "");
        buf.writeUtf(jobType != null ? jobType : "");
        buf.writeUtf(dimensionId != null ? dimensionId : "");
    }

    public EmploymentActionRequest toActionRequest() {
        return new EmploymentActionRequest(
                toAction(commandType),
                npcUuid,
                workplacePos,
                workBlockType != null ? workBlockType : "",
                jobType != null ? jobType : "",
                dimensionId != null ? dimensionId : ""
        );
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player == null) {
                return;
            }
            EmploymentActionHandler.handlePlayerCommand(player, toActionRequest());
        });
        ctx.get().setPacketHandled(true);
    }

    private static EmploymentAction toAction(EmploymentCommandType commandType) {
        if (commandType == null) {
            return EmploymentAction.QUERY_SNAPSHOT;
        }
        return switch (commandType) {
            case HIRE -> EmploymentAction.HIRE;
            case FIRE_BY_NPC -> EmploymentAction.FIRE_BY_NPC;
            case FIRE_BY_WORKPLACE -> EmploymentAction.FIRE_BY_WORKPLACE;
            case QUERY_SNAPSHOT -> EmploymentAction.QUERY_SNAPSHOT;
        };
    }
}
