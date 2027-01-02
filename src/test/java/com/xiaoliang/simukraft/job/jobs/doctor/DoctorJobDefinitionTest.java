package com.xiaoliang.simukraft.job.jobs.doctor;

import com.xiaoliang.simukraft.building.MedicalBuildingConfig;
import com.xiaoliang.simukraft.building.MedicalBuildingManager;
import com.xiaoliang.simukraft.employment.domain.EmploymentAssignment;
import com.xiaoliang.simukraft.employment.domain.EmploymentStatus;
import com.xiaoliang.simukraft.employment.domain.JobType;
import com.xiaoliang.simukraft.employment.domain.WorkBlockType;
import com.xiaoliang.simukraft.job.ModJobs;
import com.xiaoliang.simukraft.job.api.JobContext;
import com.xiaoliang.simukraft.job.api.JobDefinition;
import com.xiaoliang.simukraft.job.api.JobResult;
import com.xiaoliang.simukraft.job.api.JobResultType;
import com.xiaoliang.simukraft.job.api.JobSchedule;
import com.xiaoliang.simukraft.job.core.JobRegistry;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DoctorJobDefinitionTest {

    @Test
    void modJobsRegistersDefinitionForEveryJobTypeIncludingDoctor() {
        ModJobs.register();

        for (JobType type : JobType.values()) {
            Optional<JobDefinition> registered = JobRegistry.get(type);
            assertTrue(registered.isPresent(), "Missing JobDefinition registration for JobType." + type.name());
            assertEquals(type, registered.get().type());
        }

        JobDefinition doctorDef = JobRegistry.get(JobType.DOCTOR).orElseThrow();
        assertInstanceOf(DoctorJobDefinition.class, doctorDef);
        assertEquals(JobSchedule.ALWAYS, doctorDef.schedule());
        assertNotNull(doctorDef.displayName());
        assertNotNull(doctorDef.workflow());
        assertNotNull(doctorDef.targetResolver());
        assertNotNull(doctorDef.policy());
    }

    @Test
    void doctorScheduleIsAlwaysOnDutyForDayAndNightParturition() {
        DoctorJobDefinition definition = new DoctorJobDefinition();
        JobSchedule schedule = definition.schedule();

        assertTrue(schedule.isWorkTime(0L));
        assertTrue(schedule.isWorkTime(6000L));
        assertTrue(schedule.isWorkTime(12000L));
        assertTrue(schedule.isWorkTime(18000L));
        assertTrue(schedule.isWorkTime(23999L));
    }

    @Test
    void doctorWorkTargetValidatesMedicalBuildingMetadataAgainstBuiltinClinic() {
        BlockPos clinicPos = new BlockPos(12, 64, -8);
        MedicalBuildingConfig clinicConfig = MedicalBuildingManager.getConfig("yy");

        assertNotNull(clinicConfig, "Built-in clinic yy.sk must resolve via MedicalBuildingManager");
        assertTrue(clinicConfig.medical());
        assertTrue(clinicConfig.isDoctorJob());
        assertTrue(clinicConfig.canParturition());

        assertTrue(DoctorWorkTarget.isValidMedicalMetadata(clinicPos, "yy.sk", clinicConfig));
        assertTrue(DoctorWorkTarget.isValidMedicalMetadata(clinicPos, "", null));
        assertFalse(DoctorWorkTarget.isValidMedicalMetadata(null, "yy.sk", clinicConfig));
        assertFalse(DoctorWorkTarget.isValidMedicalMetadata(clinicPos, "non_medical_house.sk", null));
        assertFalse(DoctorWorkTarget.isValidMedicalMetadata(
                clinicPos,
                "generic_other.sk",
                new MedicalBuildingConfig("generic_other", "Other", "", false, false)
        ));

        DoctorWorkTarget targetWithoutLevel = new DoctorWorkTarget(null, clinicPos, clinicPos, "yy.sk", clinicConfig);
        assertFalse(targetWithoutLevel.isValid(), "WorkTarget without a loaded ServerLevel must not be valid");
        assertTrue(targetWithoutLevel.canAssistParturition());
    }

    @Test
    void doctorResolverAndWorkflowHandleMissingContextSafelyWithoutCrashing() {
        DoctorTargetResolver resolver = new DoctorTargetResolver(
                (server, pos) -> "yy.sk",
                MedicalBuildingManager::getConfig
        );
        DoctorWorkflow workflow = new DoctorWorkflow(resolver, DoctorWorkService.INSTANCE);
        DoctorJobDefinition definition = new DoctorJobDefinition();

        assertTrue(resolver.resolve(null).isEmpty());
        assertFalse(workflow.canWork(null));
        JobResult nullContextResult = workflow.tick(null);
        assertEquals(JobResultType.PAUSED, nullContextResult.type());

        EmploymentAssignment doctorAssignment = new EmploymentAssignment(
                UUID.randomUUID(),
                "minecraft:overworld",
                new BlockPos(5, 64, 5),
                WorkBlockType.OTHER_CONTROL_BOX,
                JobType.DOCTOR,
                EmploymentStatus.ASSIGNED,
                1L,
                1000L
        );
        JobContext unloadedContext = new JobContext(null, null, null, doctorAssignment, definition, 6000L);
        assertTrue(resolver.resolve(unloadedContext).isEmpty());
        assertFalse(workflow.canWork(unloadedContext));
        assertEquals(JobResultType.PAUSED, workflow.tick(unloadedContext).type());

        assertDoesNotThrow(() -> workflow.onStartWork(null));
        assertDoesNotThrow(() -> workflow.onStartWork(unloadedContext));
        assertDoesNotThrow(() -> workflow.onStopWork(null));
        assertDoesNotThrow(() -> workflow.onStopWork(unloadedContext));
    }

    @Test
    void doctorWorkServiceHandlesNullInputsSafely() {
        assertDoesNotThrow(() -> DoctorWorkService.INSTANCE.startDailyWork(null));
        assertDoesNotThrow(() -> DoctorWorkService.INSTANCE.restoreWorkState(null, null, null));
        assertDoesNotThrow(() -> DoctorWorkService.INSTANCE.handleContinuousWork(null));
        assertDoesNotThrow(() -> DoctorWorkService.INSTANCE.tickClinicCare(null, null));
        assertDoesNotThrow(() -> DoctorWorkService.INSTANCE.clearDoctorState(null));
        assertFalse(DoctorWorkService.INSTANCE.shouldSuppressWorkplacePull(null, null, null));
    }
}
