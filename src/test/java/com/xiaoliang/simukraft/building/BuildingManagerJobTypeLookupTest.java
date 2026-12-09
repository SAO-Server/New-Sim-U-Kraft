package com.xiaoliang.simukraft.building;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BuildingManagerJobTypeLookupTest {

    @AfterEach
    void cleanup() {
        IndustrialBuildingManager.setDatapackConfigs(Map.of());
        CommercialBuildingManager.setDatapackConfigs(Map.of());
    }

    @Test
    void industrialLookupSkipsConfigsWithoutJobType() {
        IndustrialBuildingConfig malformed = new IndustrialBuildingConfig();
        malformed.setBuildingId("broken-industrial");

        IndustrialBuildingConfig valid = new IndustrialBuildingConfig();
        valid.setBuildingId("valid-industrial");
        valid.setJobType("shepherd");
        valid.setJobName("牧羊人");

        IndustrialBuildingManager.setDatapackConfigs(Map.of(
                "broken-industrial", malformed, "valid-industrial", valid));

        assertEquals(1, IndustrialBuildingManager.getConfigsByJobType("shepherd").size());
        assertEquals("valid-industrial", IndustrialBuildingManager.getConfigsByJobType("shepherd").get(0).getBuildingId());
        assertTrue(IndustrialBuildingManager.getConfigsByJobType(null).isEmpty());
        assertTrue(IndustrialBuildingManager.getConfigsByJobType("   ").isEmpty());
    }

    @Test
    void commercialLookupSkipsConfigsWithoutJobType() {
        CommercialBuildingConfig malformed = new CommercialBuildingConfig();
        malformed.setBuildingId("broken-commercial");

        CommercialBuildingConfig valid = new CommercialBuildingConfig();
        valid.setBuildingId("valid-commercial");
        valid.setJobType("doctor");
        valid.setJobName("医生");

        CommercialBuildingManager.setDatapackConfigs(Map.of(
                "broken-commercial", malformed, "valid-commercial", valid));

        assertEquals(1, CommercialBuildingManager.getConfigsByJobType("doctor").size());
        assertEquals("valid-commercial", CommercialBuildingManager.getConfigsByJobType("doctor").get(0).getBuildingId());
        assertTrue(CommercialBuildingManager.getConfigsByJobType(null).isEmpty());
        assertTrue(CommercialBuildingManager.getConfigsByJobType("   ").isEmpty());
    }
}
