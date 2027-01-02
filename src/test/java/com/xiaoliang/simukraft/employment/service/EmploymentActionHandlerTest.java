package com.xiaoliang.simukraft.employment.service;

import com.xiaoliang.simukraft.employment.domain.EmploymentAssignment;
import com.xiaoliang.simukraft.employment.domain.EmploymentStatus;
import com.xiaoliang.simukraft.employment.domain.JobType;
import com.xiaoliang.simukraft.employment.domain.WorkBlockType;
import com.xiaoliang.simukraft.employment.persistence.EmploymentRepository;
import com.xiaoliang.simukraft.entity.WorkStatus;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import org.junit.jupiter.api.Test;

import javax.annotation.Nullable;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EmploymentActionHandlerTest {
    private static final String OVERWORLD = "minecraft:overworld";

    @Test
    void hireRejectsNullNpcOrWorkplace() {
        var repo = new InMemoryEmploymentRepository();
        var service = new DefaultEmploymentService(repo);
        var handler = new EmploymentActionHandler(service, service, (s, u) -> false, new RecordingLegacyGateway());

        var missingNpc = handler.executeWithRetry(
                new EmploymentActionRequest(EmploymentAction.HIRE, null, new BlockPos(1, 64, 1), "other_control_box", "doctor", OVERWORLD),
                OVERWORLD,
                null
        );
        assertFalse(missingNpc.success());
        assertEquals(EmploymentErrorCode.INVALID_COMMAND, missingNpc.code());

        var missingPos = handler.executeWithRetry(
                new EmploymentActionRequest(EmploymentAction.HIRE, UUID.randomUUID(), null, "other_control_box", "doctor", OVERWORLD),
                OVERWORLD,
                null
        );
        assertFalse(missingPos.success());
        assertEquals(EmploymentErrorCode.INVALID_COMMAND, missingPos.code());
    }

    @Test
    void hireRejectsPregnantOrInLaborNpc() {
        var repo = new InMemoryEmploymentRepository();
        var service = new DefaultEmploymentService(repo);
        AtomicBoolean pregnant = new AtomicBoolean(true);
        var handler = new EmploymentActionHandler(service, service, (s, u) -> pregnant.get(), new RecordingLegacyGateway());

        var result = handler.executeWithRetry(
                new EmploymentActionRequest(EmploymentAction.HIRE, UUID.randomUUID(), new BlockPos(4, 64, 4), "other_control_box", "doctor", OVERWORLD),
                OVERWORLD,
                null
        );

        assertFalse(result.success());
        assertEquals(EmploymentErrorCode.INVALID_COMMAND, result.code());
        assertTrue(repo.loadAll().isEmpty());
    }

    @Test
    void hireRejectsUnknownWorkBlockType() {
        var repo = new InMemoryEmploymentRepository();
        var service = new DefaultEmploymentService(repo);
        var handler = new EmploymentActionHandler(service, service, (s, u) -> false, new RecordingLegacyGateway());

        var result = handler.executeWithRetry(
                new EmploymentActionRequest(EmploymentAction.HIRE, UUID.randomUUID(), new BlockPos(4, 64, 4), "unknown_block", "doctor", OVERWORLD),
                OVERWORLD,
                null
        );

        assertFalse(result.success());
        assertEquals(EmploymentErrorCode.INVALID_WORKBLOCK, result.code());
    }

    @Test
    void hireDoctorAtOtherControlBoxSucceedsAndResolvesSnapshot() {
        var repo = new InMemoryEmploymentRepository();
        var service = new DefaultEmploymentService(repo);
        var handler = new EmploymentActionHandler(service, service, (s, u) -> false, new RecordingLegacyGateway());

        UUID doctorUuid = UUID.randomUUID();
        BlockPos clinicPos = new BlockPos(100, 64, -20);
        var hireRequest = new EmploymentActionRequest(
                EmploymentAction.HIRE, doctorUuid, clinicPos, "other_control_box", "doctor", OVERWORLD
        );

        EmploymentResult hireResult = handler.executeWithRetry(hireRequest, OVERWORLD, null);
        assertTrue(hireResult.success());
        assertNotNull(hireResult.assignment());
        assertEquals(JobType.DOCTOR, hireResult.assignment().jobType());
        assertEquals(WorkBlockType.OTHER_CONTROL_BOX, hireResult.assignment().workBlockType());
        assertEquals(clinicPos, hireResult.assignment().workplacePos());

        Optional<EmploymentAssignment> snapshot = handler.resolveSnapshot(
                new EmploymentActionRequest(EmploymentAction.QUERY_SNAPSHOT, null, clinicPos, "other_control_box", "", OVERWORLD),
                OVERWORLD
        );
        assertTrue(snapshot.isPresent());
        assertEquals(doctorUuid, snapshot.get().npcUuid());
        assertEquals(JobType.DOCTOR, snapshot.get().jobType());
    }

    @Test
    void hireRetriesAfterCleaningUpExistingAssignmentWhenNpcAlreadyAssignedElsewhere() {
        var repo = new InMemoryEmploymentRepository();
        var service = new DefaultEmploymentService(repo);
        var legacyGateway = new RecordingLegacyGateway();
        var handler = new EmploymentActionHandler(service, service, (s, u) -> false, legacyGateway);

        UUID npcUuid = UUID.randomUUID();
        BlockPos oldWorkplace = new BlockPos(10, 64, 10);
        BlockPos newClinic = new BlockPos(50, 64, 50);

        EmploymentResult firstHire = handler.executeWithRetry(
                new EmploymentActionRequest(EmploymentAction.HIRE, npcUuid, oldWorkplace, "farmland", "farmer", OVERWORLD),
                OVERWORLD,
                null
        );
        assertTrue(firstHire.success());
        assertEquals(0, legacyGateway.fullCleanupCalls.get());

        EmploymentResult reassigned = handler.executeWithRetry(
                new EmploymentActionRequest(EmploymentAction.HIRE, npcUuid, newClinic, "other_control_box", "doctor", OVERWORLD),
                OVERWORLD,
                null
        );
        assertTrue(reassigned.success());
        assertEquals(1, legacyGateway.fullCleanupCalls.get());
        assertEquals(newClinic, reassigned.assignment().workplacePos());
        assertEquals(JobType.DOCTOR, reassigned.assignment().jobType());
        assertTrue(service.findByWorkplace(OVERWORLD, oldWorkplace).isEmpty());
        assertTrue(service.findByWorkplace(OVERWORLD, newClinic).isPresent());
    }

    @Test
    void fireByNpcAndFireByWorkplaceReleaseActiveAssignments() {
        var repo = new InMemoryEmploymentRepository();
        var service = new DefaultEmploymentService(repo);
        var handler = new EmploymentActionHandler(service, service, (s, u) -> false, new RecordingLegacyGateway());

        UUID doctorA = UUID.randomUUID();
        UUID doctorB = UUID.randomUUID();
        BlockPos clinicA = new BlockPos(1, 64, 2);
        BlockPos clinicB = new BlockPos(3, 64, 4);

        assertTrue(handler.executeWithRetry(
                new EmploymentActionRequest(EmploymentAction.HIRE, doctorA, clinicA, "other_control_box", "doctor", OVERWORLD),
                OVERWORLD,
                null
        ).success());
        assertTrue(handler.executeWithRetry(
                new EmploymentActionRequest(EmploymentAction.HIRE, doctorB, clinicB, "other_control_box", "doctor", OVERWORLD),
                OVERWORLD,
                null
        ).success());

        EmploymentResult firedByNpc = handler.executeWithRetry(
                new EmploymentActionRequest(EmploymentAction.FIRE_BY_NPC, doctorA, null, "", "", OVERWORLD),
                OVERWORLD,
                null
        );
        assertTrue(firedByNpc.success());
        assertEquals(EmploymentStatus.RELEASED, firedByNpc.assignment().status());
        assertTrue(service.findByNpc(doctorA).isEmpty());

        EmploymentResult firedByWorkplace = handler.executeWithRetry(
                new EmploymentActionRequest(EmploymentAction.FIRE_BY_WORKPLACE, null, clinicB, "", "", OVERWORLD),
                OVERWORLD,
                null
        );
        assertTrue(firedByWorkplace.success());
        assertEquals(EmploymentStatus.RELEASED, firedByWorkplace.assignment().status());
        assertTrue(service.findByWorkplace(OVERWORLD, clinicB).isEmpty());
    }

    @Test
    void resolveSnapshotDistinguishesBuildBoxBuilderAndPlannerSlots() {
        var repo = new InMemoryEmploymentRepository();
        var service = new DefaultEmploymentService(repo);
        var handler = new EmploymentActionHandler(service, service, (s, u) -> false, new RecordingLegacyGateway());

        UUID builderUuid = UUID.randomUUID();
        UUID plannerUuid = UUID.randomUUID();
        BlockPos buildBoxPos = new BlockPos(20, 70, 30);

        assertTrue(handler.executeWithRetry(
                new EmploymentActionRequest(EmploymentAction.HIRE, builderUuid, buildBoxPos, "build_box", "builder", OVERWORLD),
                OVERWORLD,
                null
        ).success());
        assertTrue(handler.executeWithRetry(
                new EmploymentActionRequest(EmploymentAction.HIRE, plannerUuid, buildBoxPos, "build_box", "planner", OVERWORLD),
                OVERWORLD,
                null
        ).success());

        var builderSnapshot = handler.resolveSnapshot(
                new EmploymentActionRequest(EmploymentAction.QUERY_SNAPSHOT, null, buildBoxPos, "build_box", "builder", OVERWORLD),
                OVERWORLD
        );
        var plannerSnapshot = handler.resolveSnapshot(
                new EmploymentActionRequest(EmploymentAction.QUERY_SNAPSHOT, null, buildBoxPos, "build_box", "planner", OVERWORLD),
                OVERWORLD
        );

        assertTrue(builderSnapshot.isPresent());
        assertEquals(builderUuid, builderSnapshot.get().npcUuid());
        assertTrue(plannerSnapshot.isPresent());
        assertEquals(plannerUuid, plannerSnapshot.get().npcUuid());
    }

    @Test
    void broadcastStatusJobAndMessageKeyResolutionCoverDoctorAndCommercialJobs() {
        assertEquals(WorkStatus.WORKING, EmploymentActionHandler.resolveBroadcastStatus(EmploymentAction.HIRE, JobType.DOCTOR));
        assertEquals(WorkStatus.IDLE, EmploymentActionHandler.resolveBroadcastStatus(EmploymentAction.FIRE_BY_NPC, JobType.DOCTOR));
        assertEquals(WorkStatus.IDLE, EmploymentActionHandler.resolveBroadcastStatus(EmploymentAction.FIRE_BY_WORKPLACE, JobType.DOCTOR));

        EmploymentAssignment doctorAssignment = new EmploymentAssignment(
                UUID.randomUUID(), OVERWORLD, new BlockPos(0, 64, 0),
                WorkBlockType.OTHER_CONTROL_BOX, JobType.DOCTOR, EmploymentStatus.ASSIGNED, 1L, 1000L
        );
        EmploymentAssignment commercialAssignment = new EmploymentAssignment(
                UUID.randomUUID(), OVERWORLD, new BlockPos(0, 64, 0),
                WorkBlockType.COMMERCIAL_CONTROL_BOX, JobType.COMMERCIAL_GENERIC, EmploymentStatus.ASSIGNED, 1L, 1000L
        );

        assertEquals("doctor", EmploymentActionHandler.resolveBroadcastJob(doctorAssignment, "doctor"));
        assertEquals("boatShopOwner", EmploymentActionHandler.resolveBroadcastJob(commercialAssignment, "boatShopOwner"));
        assertEquals("shopkeeper", EmploymentActionHandler.resolveBroadcastJob(commercialAssignment, ""));

        assertEquals("message.simukraft.doctor.hired", EmploymentActionHandler.resolveHireMessageKey(WorkBlockType.OTHER_CONTROL_BOX, "doctor"));
        assertEquals("message.simukraft.doctor.fired", EmploymentActionHandler.resolveFireMessageKey(JobType.DOCTOR));
        assertEquals("message.simukraft.industrial_employee.hired", EmploymentActionHandler.resolveHireMessageKey(WorkBlockType.INDUSTRIAL_CONTROL_BOX, "custom_factory_job"));
    }

    @Test
    void serverSideClassesContainZeroCodeReferencesToEmploymentCommandPacket() throws IOException {
        Path root = Path.of("src/main/java/com/xiaoliang/simukraft");
        try (Stream<Path> stream = Files.walk(root)) {
            List<Path> offending = stream
                    .filter(p -> p.toString().endsWith(".java"))
                    .filter(p -> {
                        String normalized = p.toString().replace('\\', '/');
                        if (normalized.contains("/client/")) {
                            return false;
                        }
                        if (normalized.endsWith("/network/EmploymentCommandPacket.java")
                                || normalized.endsWith("/network/NetworkManager.java")) {
                            return false;
                        }
                        try {
                            return Files.readAllLines(p).stream()
                                    .map(line -> {
                                        int commentIdx = line.indexOf("//");
                                        return commentIdx >= 0 ? line.substring(0, commentIdx) : line;
                                    })
                                    .anyMatch(code -> code.contains("EmploymentCommandPacket"));
                        } catch (IOException e) {
                            throw new RuntimeException(e);
                        }
                    })
                    .toList();

            assertTrue(offending.isEmpty(),
                    "Server-side classes must depend on EmploymentActionHandler instead of EmploymentCommandPacket: " + offending);
        }
    }

    private static final class InMemoryEmploymentRepository implements EmploymentRepository {
        private List<EmploymentAssignment> assignments = new ArrayList<>();

        @Override
        public List<EmploymentAssignment> loadAll() {
            return new ArrayList<>(assignments);
        }

        @Override
        public boolean saveAll(List<EmploymentAssignment> assignments) {
            this.assignments = new ArrayList<>(assignments);
            return true;
        }
    }

    private static final class RecordingLegacyGateway implements EmploymentActionHandler.LegacyCleanupGateway {
        final AtomicInteger fullCleanupCalls = new AtomicInteger();

        @Override
        public void cleanupAllLegacyDataByNpc(@Nullable MinecraftServer server, UUID npcUuid) {
            fullCleanupCalls.incrementAndGet();
        }

        @Override
        @Nullable
        public EmploymentResult cleanupLegacyDataByNpcAndCreateAssignment(MinecraftServer server, UUID npcUuid, String dimensionId) {
            return null;
        }

        @Override
        @Nullable
        public EmploymentResult cleanupOrphanConstructionTask(MinecraftServer server, UUID npcUuid, String dimensionId) {
            return null;
        }

        @Override
        @Nullable
        public EmploymentResult cleanupLegacyDataByWorkplaceAndCreateAssignment(MinecraftServer server, BlockPos workplacePos, String dimensionId) {
            return null;
        }
    }
}
