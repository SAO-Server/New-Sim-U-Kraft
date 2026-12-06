package com.xiaoliang.simukraft.building;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BuildingDataPackRulesTest {
    @Test
    void replacesIndustrialRecipesAndPreservesBase() {
        var base = new IndustrialBuildingConfig();
        base.setJobType("miller");
        base.addRecipe(new RecipeConfig("old", "旧配方"));

        var config = BuildingDataPackRules.industrial(base, JsonParser.parseString("""
                {"jobName":"新作坊", "workTime":{"start":2000}, "hasLunchBreak":false,
                 "recipes":[{"recipeId":"new", "hasLunchBreak":true}]}
                """).getAsJsonObject());

        assertEquals("miller", config.getJobType());
        assertEquals("新作坊", config.getJobName());
        assertEquals(2000, config.getWorkStartTime());
        assertEquals(12000, config.getWorkEndTime());
        assertFalse(config.isHasLunchBreak());
        assertTrue(config.getDefaultRecipe().isHasLunchBreak(false));
        assertEquals(List.of("new"), config.getRecipes().stream().map(RecipeConfig::getRecipeId).toList());
        assertEquals("old", base.getDefaultRecipe().getRecipeId());
    }

    @Test
    void duplicateRecipeIdsRejectEntireOverride() {
        var base = new IndustrialBuildingConfig();
        base.addRecipe(new RecipeConfig("original", "原配方"));
        var invalid = JsonParser.parseString("""
                {"recipes":[{"recipeId":"duplicate"}, {"recipeId":"duplicate"}]}
                """).getAsJsonObject();

        assertThrows(IllegalArgumentException.class, () -> BuildingDataPackRules.industrial(base, invalid));
        assertEquals("original", base.getDefaultRecipe().getRecipeId());
    }

    @Test
    void replacesCommercialTradesWhileKeepingOtherSettings() {
        var base = new CommercialBuildingConfig();
        base.setJobType("merchant");
        base.addTrade(new CommercialBuildingConfig.TradeItem("minecraft:bread", 0, 1, 64, 16));
        var patch = JsonParser.parseString("""
                {"shopMode":"PLAYER_SELL", "restockTime":2400, "trades":[]}
                """).getAsJsonObject();

        var config = BuildingDataPackRules.commercial(base, patch);

        assertEquals("merchant", config.getJobType());
        assertEquals(CommercialBuildingConfig.ShopMode.PLAYER_SELL, config.getShopMode());
        assertEquals(2400, config.getRestockTime());
        assertTrue(config.getTrades().isEmpty());
        assertEquals(1, base.getTrades().size());
    }

    @Test
    void rejectsFractionalTicksAndUnknownFields() {
        var base = new CommercialBuildingConfig();
        var fractional = JsonParser.parseString("""
                {"restockTime":200.5}
                """).getAsJsonObject();
        var unknown = JsonParser.parseString("""
                {"workTime":{"end":5000,"starts":10}}
                """).getAsJsonObject();

        assertThrows(IllegalArgumentException.class, () -> BuildingDataPackRules.commercial(base, fractional));
        assertThrows(IllegalArgumentException.class, () -> BuildingDataPackRules.commercial(base, unknown));
    }
}
