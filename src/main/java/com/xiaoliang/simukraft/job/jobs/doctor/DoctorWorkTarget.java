package com.xiaoliang.simukraft.job.jobs.doctor;

import com.xiaoliang.simukraft.building.MedicalBuildingConfig;
import com.xiaoliang.simukraft.job.api.WorkTarget;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import javax.annotation.Nullable;

public record DoctorWorkTarget(
        ServerLevel level,
        BlockPos mainPos,
        BlockPos clinicPos,
        @Nullable String buildingFileName,
        @Nullable MedicalBuildingConfig medicalConfig
) implements WorkTarget {

    @Override
    public boolean isValid() {
        return level != null
                && mainPos != null
                && isValidMedicalMetadata(clinicPos, buildingFileName, medicalConfig);
    }

    public boolean canAssistParturition() {
        return medicalConfig != null && medicalConfig.canParturition();
    }

    public static boolean isValidMedicalMetadata(@Nullable BlockPos clinicPos,
                                                 @Nullable String buildingFileName,
                                                 @Nullable MedicalBuildingConfig medicalConfig) {
        if (clinicPos == null) {
            return false;
        }
        if (buildingFileName != null && !buildingFileName.isBlank()) {
            return medicalConfig != null && medicalConfig.medical();
        }
        return medicalConfig == null || medicalConfig.medical();
    }
}
