package com.xiaoliang.simukraft.job.jobs.doctor;

import com.xiaoliang.simukraft.entity.CustomEntity;
import com.xiaoliang.simukraft.job.api.JobContext;
import com.xiaoliang.simukraft.job.api.JobResult;
import com.xiaoliang.simukraft.job.api.JobWorkflow;
import com.xiaoliang.simukraft.utils.NPCRestHandler;

import java.util.Objects;

public final class DoctorWorkflow implements JobWorkflow {
    private final DoctorTargetResolver targetResolver;
    private final DoctorWorkService workService;

    public DoctorWorkflow(DoctorTargetResolver targetResolver) {
        this(targetResolver, DoctorWorkService.INSTANCE);
    }

    DoctorWorkflow(DoctorTargetResolver targetResolver, DoctorWorkService workService) {
        this.targetResolver = Objects.requireNonNull(targetResolver);
        this.workService = Objects.requireNonNull(workService);
    }

    @Override
    public boolean canWork(JobContext context) {
        return targetResolver.resolve(context)
                .map(DoctorWorkTarget::isValid)
                .orElse(false);
    }

    @Override
    public void onStartWork(JobContext context) {
        if (context == null || context.assignment() == null) {
            return;
        }
        CustomEntity npc = context.npc();
        DoctorWorkTarget target = targetResolver.resolve(context)
                .filter(DoctorWorkTarget::isValid)
                .orElse(null);
        if (npc != null && target != null) {
            workService.restoreWorkState(npc, context.assignment().npcUuid(), target.level());
        }
    }

    @Override
    public void onStopWork(JobContext context) {
        if (context == null) {
            return;
        }
        CustomEntity npc = context.npc();
        if (npc != null && context.level() != null) {
            NPCRestHandler.startResting(npc, context.level());
        }
    }

    @Override
    public JobResult tick(JobContext context) {
        return targetResolver.resolve(context)
                .filter(DoctorWorkTarget::isValid)
                .map(target -> {
                    CustomEntity npc = context.npc();
                    if (npc != null && context.assignment() != null) {
                        workService.restoreWorkState(npc, context.assignment().npcUuid(), target.level());
                        workService.tickClinicCare(npc, target);
                    }
                    return JobResult.success();
                })
                .orElseGet(() -> JobResult.paused("missing_medical_target"));
    }
}
