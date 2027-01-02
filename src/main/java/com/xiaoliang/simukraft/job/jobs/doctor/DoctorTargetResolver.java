package com.xiaoliang.simukraft.job.jobs.doctor;

import com.xiaoliang.simukraft.building.ControlBoxDataManager;
import com.xiaoliang.simukraft.building.MedicalBuildingConfig;
import com.xiaoliang.simukraft.building.MedicalBuildingManager;
import com.xiaoliang.simukraft.employment.domain.JobType;
import com.xiaoliang.simukraft.job.api.JobContext;
import com.xiaoliang.simukraft.job.api.WorkTargetResolver;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;

import javax.annotation.Nullable;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.Function;

public final class DoctorTargetResolver implements WorkTargetResolver<DoctorWorkTarget> {
    private final BiFunction<MinecraftServer, BlockPos, String> buildingFileNameLookup;
    private final Function<String, MedicalBuildingConfig> medicalConfigLookup;

    public DoctorTargetResolver() {
        this(DoctorTargetResolver::readOtherBuildingFileName, MedicalBuildingManager::getConfig);
    }

    DoctorTargetResolver(BiFunction<MinecraftServer, BlockPos, String> buildingFileNameLookup,
                         Function<String, MedicalBuildingConfig> medicalConfigLookup) {
        this.buildingFileNameLookup = Objects.requireNonNull(buildingFileNameLookup);
        this.medicalConfigLookup = Objects.requireNonNull(medicalConfigLookup);
    }

    @Override
    public Optional<DoctorWorkTarget> resolve(JobContext context) {
        if (context == null || context.assignment() == null || context.level() == null) {
            return Optional.empty();
        }
        var assignment = context.assignment();
        if (assignment.workplacePos() == null || assignment.jobType() != JobType.DOCTOR) {
            return Optional.empty();
        }

        BlockPos clinicPos = assignment.workplacePos();
        String buildingFileName = buildingFileNameLookup.apply(context.server(), clinicPos);
        MedicalBuildingConfig medicalConfig = (buildingFileName != null && !buildingFileName.isBlank())
                ? medicalConfigLookup.apply(buildingFileName)
                : null;

        return Optional.of(new DoctorWorkTarget(
                context.level(),
                clinicPos,
                clinicPos,
                buildingFileName,
                medicalConfig
        ));
    }

    @Nullable
    static String readOtherBuildingFileName(@Nullable MinecraftServer server, @Nullable BlockPos workplacePos) {
        if (server == null || workplacePos == null) {
            return null;
        }
        ControlBoxDataManager.ControlBoxData controlBoxData =
                ControlBoxDataManager.readControlBox(server, workplacePos, "other_control_box");
        if (controlBoxData == null || controlBoxData.buildingFileName == null || controlBoxData.buildingFileName.isBlank()) {
            return null;
        }
        return controlBoxData.buildingFileName;
    }
}
