package com.xiaoliang.simukraft.job.jobs.doctor;

import com.xiaoliang.simukraft.employment.domain.JobType;
import com.xiaoliang.simukraft.job.api.JobDefinition;
import com.xiaoliang.simukraft.job.api.JobPolicy;
import com.xiaoliang.simukraft.job.api.JobSchedule;
import com.xiaoliang.simukraft.job.api.JobWorkflow;
import com.xiaoliang.simukraft.job.api.WorkTargetResolver;
import net.minecraft.network.chat.Component;

public final class DoctorJobDefinition implements JobDefinition {
    private final DoctorTargetResolver targetResolver = new DoctorTargetResolver();
    private final DoctorWorkflow workflow = new DoctorWorkflow(targetResolver);

    @Override
    public JobType type() {
        return JobType.DOCTOR;
    }

    @Override
    public Component displayName() {
        return Component.translatable("job.simukraft.doctor");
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
        return targetResolver;
    }

    @Override
    public JobPolicy policy() {
        return new JobPolicy(true, false, false, 3, 40);
    }
}
