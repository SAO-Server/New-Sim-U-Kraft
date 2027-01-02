package com.xiaoliang.simukraft.job.core;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.xiaoliang.simukraft.config.ServerConfig;
import com.xiaoliang.simukraft.employment.domain.EmploymentAssignment;
import com.xiaoliang.simukraft.employment.domain.EmploymentStatus;
import com.xiaoliang.simukraft.employment.domain.JobType;
import com.xiaoliang.simukraft.employment.domain.WorkBlockType;
import com.xiaoliang.simukraft.job.ModJobs;
import com.xiaoliang.simukraft.job.api.JobContext;
import com.xiaoliang.simukraft.job.api.JobDefinition;
import com.xiaoliang.simukraft.job.api.JobResult;
import com.xiaoliang.simukraft.job.api.JobRuntimeState;
import com.xiaoliang.simukraft.job.api.JobSchedule;
import com.xiaoliang.simukraft.job.api.JobWorkflow;
import com.xiaoliang.simukraft.job.api.WorkTarget;
import com.xiaoliang.simukraft.job.api.WorkTargetResolver;
import com.xiaoliang.simukraft.utils.NPCEntityLocator;
import com.xiaoliang.simukraft.world.BaseBuildingHiredData;
import com.xiaoliang.simukraft.world.BuildBoxHiredData;
import com.xiaoliang.simukraft.world.CommercialHiredData;
import com.xiaoliang.simukraft.world.IndustrialHiredData;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class JobRuntimeServiceTest {
    private static final UUID SHIMINGREN_UUID = UUID.fromString("d8c44ec4-1dc8-4832-b280-422db9386822");
    private static final BlockPos WORKPLACE_POS = new BlockPos(-96, 64, 1840);

    @AfterEach
    void tearDown() {
        NPCEntityLocator.clearRestoreAttemptHistory();
        ServerConfig.SPEC.setConfig(null);
        ServerConfig.clearCache();
    }

    @Test
    void pausedAssignmentWithUnloadedNpcStaysPausedWithoutWorkflowOrExistenceDiskChecks() {
        RecordingWorkflow workflow = new RecordingWorkflow();
        JobDefinition definition = testDefinition(JobType.COMMERCIAL_GENERIC, workflow);
        EmploymentAssignment assignment = assigned(SHIMINGREN_UUID, JobType.COMMERCIAL_GENERIC);

        AtomicInteger lookupCalls = new AtomicInteger();
        AtomicInteger existenceCalls = new AtomicInteger();

        JobRuntimeService service = new JobRuntimeService(
                server -> List.of(assignment),
                (server, uuid) -> {
                    lookupCalls.incrementAndGet();
                    return null;
                },
                (server, uuid) -> {
                    existenceCalls.incrementAndGet();
                    return true;
                },
                type -> Optional.of(definition)
        );
        service.setStateForTesting(SHIMINGREN_UUID, JobRuntimeState.PAUSED);

        // 连续运行 100 tick（远超原 40 tick 强载重试周期），应保持 PAUSED 且不触发工作流或磁盘存在性检查
        for (long tick = 0; tick < 100L; tick++) {
            service.tickForRuntime(null, null, tick, 6000L);
        }

        assertEquals(JobRuntimeState.PAUSED, service.getState(SHIMINGREN_UUID));
        assertEquals(100, lookupCalls.get());
        assertEquals(0, existenceCalls.get());
        assertEquals(0, workflow.canWorkCalls);
        assertEquals(0, workflow.onStartWorkCalls);
        assertEquals(0, workflow.tickCalls);
    }

    @Test
    void workingAssignmentTransitionsToPausedWhenNpcUnloadsEvenWhenForceLoadConfigIsTrue() {
        CommentedConfig config = CommentedConfig.inMemory();
        ServerConfig.SPEC.correct(config);
        config.set("general.forceLoadNpcChunks", true);
        ServerConfig.SPEC.setConfig(config);
        ServerConfig.clearCache();

        RecordingWorkflow workflow = new RecordingWorkflow();
        JobDefinition definition = testDefinition(JobType.INDUSTRIAL_GENERIC, workflow);
        EmploymentAssignment assignment = assigned(SHIMINGREN_UUID, JobType.INDUSTRIAL_GENERIC);

        AtomicInteger existenceCalls = new AtomicInteger();
        JobRuntimeService service = new JobRuntimeService(
                server -> List.of(assignment),
                NPCEntityLocator::findLoadedNpc,
                (server, uuid) -> {
                    existenceCalls.incrementAndGet();
                    return true;
                },
                type -> Optional.of(definition)
        );
        service.setStateForTesting(SHIMINGREN_UUID, JobRuntimeState.WORKING);

        service.tickForRuntime(null, null, 1L, 6000L);
        assertEquals(JobRuntimeState.PAUSED, service.getState(SHIMINGREN_UUID));
        assertEquals(1, existenceCalls.get());

        // 后续处于 PAUSED 时不再重复触发存在性检查，也不执行工作流
        for (long tick = 2L; tick <= 80L; tick++) {
            service.tickForRuntime(null, null, tick, 6000L);
        }
        assertEquals(JobRuntimeState.PAUSED, service.getState(SHIMINGREN_UUID));
        assertEquals(1, existenceCalls.get());
        assertEquals(0, workflow.tickCalls);
    }

    @Test
    void missingNpcRecordMarksAssignmentInvalidWhenNotAlreadyPaused() {
        RecordingWorkflow workflow = new RecordingWorkflow();
        JobDefinition definition = testDefinition(JobType.BUILDER, workflow);
        EmploymentAssignment assignment = assigned(SHIMINGREN_UUID, JobType.BUILDER);

        JobRuntimeService service = new JobRuntimeService(
                server -> List.of(assignment),
                (server, uuid) -> null,
                (server, uuid) -> false,
                type -> Optional.of(definition)
        );
        service.setStateForTesting(SHIMINGREN_UUID, JobRuntimeState.IDLE);

        service.tickForRuntime(null, null, 1L, 6000L);

        assertEquals(JobRuntimeState.INVALID, service.getState(SHIMINGREN_UUID));
        assertEquals(0, workflow.tickCalls);
    }

    @Test
    void defaultNpcLookupAndHiredDataLookupsRemainSafeWithoutServer() {
        EmploymentAssignment assignment = assigned(SHIMINGREN_UUID, JobType.COMMERCIAL_GENERIC);
        RecordingWorkflow workflow = new RecordingWorkflow();
        JobDefinition definition = testDefinition(JobType.COMMERCIAL_GENERIC, workflow);

        JobRuntimeService service = JobRuntimeService.createWithDefaultNpcLookup(
                server -> List.of(assignment),
                type -> Optional.of(definition)
        );
        service.setStateForTesting(SHIMINGREN_UUID, JobRuntimeState.PAUSED);
        service.tickForRuntime(null, null, 1L, 6000L);

        assertEquals(JobRuntimeState.PAUSED, service.getState(SHIMINGREN_UUID));
        assertNull(BaseBuildingHiredData.findNPCByUuid(null, SHIMINGREN_UUID));
        assertNull(BuildBoxHiredData.findNPCByUuid(null, SHIMINGREN_UUID));
        assertNull(CommercialHiredData.findNPCByUuid(null, SHIMINGREN_UUID));
        assertNull(IndustrialHiredData.findNPCByUuid(null, SHIMINGREN_UUID));
    }

    @Test
    void registeredDoctorAssignmentDoesNotBecomeInvalidWhenNpcIsUnloaded() {
        ModJobs.register();
        UUID doctorUuid = UUID.randomUUID();
        EmploymentAssignment doctorAssignment = new EmploymentAssignment(
                doctorUuid,
                "minecraft:overworld",
                WORKPLACE_POS,
                WorkBlockType.OTHER_CONTROL_BOX,
                JobType.DOCTOR,
                EmploymentStatus.ASSIGNED,
                1L,
                1000L
        );

        JobRuntimeService service = new JobRuntimeService(
                server -> List.of(doctorAssignment),
                (server, uuid) -> null,
                (server, uuid) -> true,
                JobRegistry::get
        );

        service.tickForRuntime(null, null, 1L, 6000L);
        assertEquals(JobRuntimeState.PAUSED, service.getState(doctorUuid));

        service.tickForRuntime(null, null, 2L, 18000L);
        assertEquals(JobRuntimeState.PAUSED, service.getState(doctorUuid));
    }

    private static EmploymentAssignment assigned(UUID npcUuid, JobType jobType) {
        return new EmploymentAssignment(
                npcUuid,
                "minecraft:overworld",
                WORKPLACE_POS,
                WorkBlockType.COMMERCIAL_CONTROL_BOX,
                jobType,
                EmploymentStatus.ASSIGNED,
                1L,
                1000L
        );
    }

    private static JobDefinition testDefinition(JobType jobType, JobWorkflow workflow) {
        WorkTargetResolver<WorkTarget> resolver = context -> Optional.empty();
        return new JobDefinition() {
            @Override
            public JobType type() {
                return jobType;
            }

            @Override
            public Component displayName() {
                return Component.literal(jobType.name());
            }

            @Override
            public JobSchedule schedule() {
                return JobSchedule.ALWAYS;
            }

            @Override
            public JobWorkflow workflow() {
                return workflow;
            }

            @Override
            public WorkTargetResolver<?> targetResolver() {
                return resolver;
            }
        };
    }

    private static final class RecordingWorkflow implements JobWorkflow {
        int canWorkCalls;
        int onStartWorkCalls;
        int tickCalls;

        @Override
        public boolean canWork(JobContext context) {
            canWorkCalls++;
            return true;
        }

        @Override
        public void onStartWork(JobContext context) {
            onStartWorkCalls++;
        }

        @Override
        public JobResult tick(JobContext context) {
            tickCalls++;
            return JobResult.success();
        }
    }
}
