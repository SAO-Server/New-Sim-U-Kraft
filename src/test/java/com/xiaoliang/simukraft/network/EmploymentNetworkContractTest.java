package com.xiaoliang.simukraft.network;

import com.xiaoliang.simukraft.employment.service.EmploymentAction;
import com.xiaoliang.simukraft.employment.service.EmploymentActionRequest;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class EmploymentNetworkContractTest {

    @Test
    void employmentCommandPacketPreservesWireFormatRoundTripForAllCommandTypes() {
        UUID npcUuid = UUID.fromString("11111111-2222-3333-4444-555555555555");
        BlockPos clinicPos = new BlockPos(-42, 71, 128);

        EmploymentActionRequest hireDecoded = roundTrip(
                EmploymentCommandPacket.hire(npcUuid, clinicPos, "other_control_box", "doctor", "minecraft:overworld")
        ).toActionRequest();
        assertEquals(EmploymentAction.HIRE, hireDecoded.action());
        assertEquals(npcUuid, hireDecoded.npcUuid());
        assertEquals(clinicPos, hireDecoded.workplacePos());
        assertEquals("other_control_box", hireDecoded.workBlockType());
        assertEquals("doctor", hireDecoded.jobType());
        assertEquals("minecraft:overworld", hireDecoded.dimensionId());

        EmploymentActionRequest fireNpcDecoded = roundTrip(
                EmploymentCommandPacket.fireByNpc(npcUuid)
        ).toActionRequest();
        assertEquals(EmploymentAction.FIRE_BY_NPC, fireNpcDecoded.action());
        assertEquals(npcUuid, fireNpcDecoded.npcUuid());
        assertNull(fireNpcDecoded.workplacePos());
        assertEquals("", fireNpcDecoded.workBlockType());
        assertEquals("", fireNpcDecoded.jobType());
        assertEquals("", fireNpcDecoded.dimensionId());

        EmploymentActionRequest fireWorkplaceDecoded = roundTrip(
                EmploymentCommandPacket.fireByWorkplace(clinicPos, "minecraft:the_nether")
        ).toActionRequest();
        assertEquals(EmploymentAction.FIRE_BY_WORKPLACE, fireWorkplaceDecoded.action());
        assertNull(fireWorkplaceDecoded.npcUuid());
        assertEquals(clinicPos, fireWorkplaceDecoded.workplacePos());
        assertEquals("minecraft:the_nether", fireWorkplaceDecoded.dimensionId());

        EmploymentActionRequest queryDecoded = roundTrip(
                EmploymentCommandPacket.querySnapshot(clinicPos, "other_control_box", "minecraft:overworld")
        ).toActionRequest();
        assertEquals(EmploymentAction.QUERY_SNAPSHOT, queryDecoded.action());
        assertNull(queryDecoded.npcUuid());
        assertEquals(clinicPos, queryDecoded.workplacePos());
        assertEquals("other_control_box", queryDecoded.workBlockType());
        assertEquals("", queryDecoded.jobType());
        assertEquals("minecraft:overworld", queryDecoded.dimensionId());
    }

    @Test
    void employmentCommandPacketHandlesOutOfBoundsOrdinalSafely() {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        buf.writeInt(999);
        buf.writeBoolean(false);
        buf.writeBoolean(false);
        buf.writeUtf("");
        buf.writeUtf("");
        buf.writeUtf("");

        EmploymentActionRequest decoded = new EmploymentCommandPacket(buf).toActionRequest();
        assertEquals(EmploymentAction.QUERY_SNAPSHOT, decoded.action());
        assertNull(decoded.npcUuid());
        assertNull(decoded.workplacePos());
    }

    @Test
    void employeeListRequestPacketMapsDoctorToOtherControlBoxWorkplace() {
        assertEquals("other_control_box", EmployeeListRequestPacket.getWorkplaceTypeByJob("doctor"));
    }

    private static EmploymentCommandPacket roundTrip(EmploymentCommandPacket packet) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        packet.encode(buf);
        return new EmploymentCommandPacket(buf);
    }
}
