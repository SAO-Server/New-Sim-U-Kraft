package com.xiaoliang.simukraft.employment.service;

import net.minecraft.core.BlockPos;

import javax.annotation.Nullable;
import java.util.UUID;

public record EmploymentActionRequest(
        EmploymentAction action,
        @Nullable UUID npcUuid,
        @Nullable BlockPos workplacePos,
        String workBlockType,
        String jobType,
        String dimensionId
) {
}
