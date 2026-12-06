package com.xiaoliang.simukraft.building;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;

/** 校验 Agent 编写的覆盖字段，复用原有解析器生成独立配置。 */
final class BuildingDataPackRules {
    private static final Gson GSON = new Gson();
    private static final int MAX_LIST_ENTRIES = 64;
    private static final int MAX_QUANTITY = 4096;
    private static final int MAX_PRICE = 1_000_000_000;

    private BuildingDataPackRules() {
    }

    static IndustrialBuildingConfig industrial(IndustrialBuildingConfig base, JsonObject json) {
        fields(json, "jobName", "heldItem", "workTime", "hasLunchBreak", "materials", "products", "recipes", "messages");
        common(json);
        items(json, "materials", false);
        products(json);
        Set<String> recipeIds = new HashSet<>();
        objects(json, "recipes", recipe -> {
            fields(recipe, "recipeId", "recipeName", "heldItem", "workTime", "hasLunchBreak", "materials", "products");
            String id = text(recipe, "recipeId");
            require(id.matches("[a-z0-9_./-]+") && recipeIds.add(id), "recipeId 格式无效或重复: " + id);
            optionalText(recipe, "recipeName");
            common(recipe);
            items(recipe, "materials", false);
            products(recipe);
        });

        IndustrialBuildingConfig config = GSON.fromJson(GSON.toJsonTree(base), IndustrialBuildingConfig.class);
        if (json.has("materials")) {
            config.setMaterials(new ArrayList<>());
        }
        if (json.has("products")) {
            config.setProducts(new ArrayList<>());
        }
        if (json.has("recipes")) {
            config.setRecipes(new ArrayList<>());
        }
        IndustrialBuildingManager.parseJsonConfig(config, json);
        if (json.has("hasLunchBreak")) {
            config.setHasLunchBreak(json.get("hasLunchBreak").getAsBoolean());
        }
        if (json.has("recipes")) {
            for (int index = 0; index < config.getRecipes().size(); index++) {
                JsonObject recipe = json.getAsJsonArray("recipes").get(index).getAsJsonObject();
                if (recipe.has("hasLunchBreak")) {
                    config.getRecipes().get(index).setHasLunchBreak(recipe.get("hasLunchBreak").getAsBoolean());
                }
            }
        }
        return config;
    }

    static CommercialBuildingConfig commercial(CommercialBuildingConfig base, JsonObject json) {
        fields(json, "jobName", "heldItem", "workTime", "hasLunchBreak", "shopMode", "restockTime", "workBlockHint",
                "requireMaterialsForSale", "materials", "trades", "buyTrades", "messages");
        common(json);
        optionalText(json, "workBlockHint");
        if (json.has("shopMode")) {
            CommercialBuildingConfig.ShopMode.valueOf(text(json, "shopMode"));
        }
        integer(json, "restockTime", 0, 23999);
        bool(json, "requireMaterialsForSale");
        items(json, "materials", true);
        Set<String> sellItems = new HashSet<>();
        objects(json, "trades", trade -> {
            fields(trade, "item", "buyPrice", "sellPrice", "maxStock", "restockAmount", "requiredMaterials", "retail");
            require(sellItems.add(item(trade, "item").toString()), "trades 内的物品 ID 重复");
            number(trade, "buyPrice", 0, MAX_PRICE);
            number(trade, "sellPrice", 0, MAX_PRICE);
            integer(trade, "maxStock", 0, MAX_QUANTITY);
            integer(trade, "restockAmount", 0, MAX_QUANTITY);
            items(trade, "requiredMaterials", false);
            bool(trade, "retail");
        });
        Set<String> buyItems = new HashSet<>();
        objects(json, "buyTrades", trade -> {
            fields(trade, "item", "buyPrice", "maxBuyAmount");
            require(buyItems.add(item(trade, "item").toString()), "buyTrades 内的物品 ID 重复");
            number(trade, "buyPrice", 0, MAX_PRICE);
            integer(trade, "maxBuyAmount", 0, MAX_QUANTITY);
        });

        CommercialBuildingConfig config = GSON.fromJson(GSON.toJsonTree(base), CommercialBuildingConfig.class);
        if (json.has("materials")) {
            config.setMaterials(new ArrayList<>());
        }
        if (json.has("trades")) {
            config.setTrades(new ArrayList<>());
        }
        if (json.has("buyTrades")) {
            config.setBuyTrades(new ArrayList<>());
        }
        CommercialBuildingManager.parseJsonConfig(config, json);
        if (json.has("hasLunchBreak")) {
            config.setHasLunchBreak(json.get("hasLunchBreak").getAsBoolean());
        }
        return config;
    }

    static MedicalBuildingConfig medical(String id, JsonObject json) {
        fields(json, "buildingId", "canParturition");
        String buildingId = json.has("buildingId") ? text(json, "buildingId") : id;
        require(buildingId.toLowerCase(Locale.ROOT).equals(id), "buildingId 必须与文件名对应");
        MedicalBuildingConfig base = BuildingDataPack.requireBuilding(MedicalBuildingManager.getBaseConfig(buildingId));
        require(json.has("canParturition"), "医疗规则需要 canParturition");
        bool(json, "canParturition");
        return new MedicalBuildingConfig(base.buildingFileName(), base.buildingName(), base.jobType(),
                json.get("canParturition").getAsBoolean(), base.medical());
    }

    private static void common(JsonObject json) {
        optionalText(json, "jobName");
        if (json.has("heldItem")) {
            item(json, "heldItem");
        }
        if (json.has("workTime")) {
            JsonObject time = json.getAsJsonObject("workTime");
            fields(time, "start", "end");
            integer(time, "start", 0, 23999);
            integer(time, "end", 0, 24000);
        }
        bool(json, "hasLunchBreak");
        if (json.has("messages")) {
            JsonObject messages = json.getAsJsonObject("messages");
            require(messages.size() <= MAX_LIST_ENTRIES, "messages 条目过多");
            for (String key : messages.keySet()) {
                text(messages, key);
            }
        }
    }

    private static void items(JsonObject json, String field, boolean allowZero) {
        objects(json, field, entry -> {
            fields(entry, "item", "count", "consume");
            item(entry, "item");
            integer(entry, "count", allowZero ? 0 : 1, MAX_QUANTITY);
            bool(entry, "consume");
        });
    }

    private static void products(JsonObject json) {
        objects(json, "products", product -> {
            fields(product, "item", "baseAmount", "randomRange", "probability", "ignoreMultiplier");
            item(product, "item");
            integer(product, "baseAmount", 0, MAX_QUANTITY);
            integer(product, "randomRange", 0, MAX_QUANTITY);
            number(product, "probability", 0, 1);
            bool(product, "ignoreMultiplier");
        });
    }

    private static void objects(JsonObject json, String field, Consumer<JsonObject> validate) {
        if (!json.has(field)) {
            return;
        }
        var list = json.getAsJsonArray(field);
        require(list.size() <= MAX_LIST_ENTRIES, field + " 条目过多");
        for (JsonElement entry : list) {
            validate.accept(entry.getAsJsonObject());
        }
    }

    private static void fields(JsonObject json, String... allowed) {
        Set<String> known = Set.of(allowed);
        for (String key : json.keySet()) {
            require(known.contains(key), "未知字段 " + key);
        }
    }

    private static ResourceLocation item(JsonObject json, String field) {
        String value = text(json, field);
        ResourceLocation id = ResourceLocation.tryParse(value);
        require(value.indexOf(':') > 0 && id != null && ForgeRegistries.ITEMS.containsKey(id), "未知物品 ID " + value);
        require("heldItem".equals(field) || !"minecraft:air".equals(value), field + " 不能是 minecraft:air");
        return id;
    }

    private static String text(JsonObject json, String field) {
        JsonElement entry = json.get(field);
        require(entry != null && entry.isJsonPrimitive() && entry.getAsJsonPrimitive().isString(), field + " 需要字符串");
        String value = entry.getAsString();
        require(!value.isBlank() && value.length() <= 256, field + " 需要 1–256 个字符");
        return value;
    }

    private static void optionalText(JsonObject json, String field) {
        if (json.has(field)) {
            text(json, field);
        }
    }

    private static void bool(JsonObject json, String field) {
        if (json.has(field)) {
            JsonElement value = json.get(field);
            require(value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean(), field + " 需要布尔值");
        }
    }

    private static void integer(JsonObject json, String field, int min, int max) {
        if (json.has(field)) {
            double value = number(json, field, min, max);
            require(value == Math.rint(value), field + " 需要整数");
        }
    }

    private static double number(JsonObject json, String field, double min, double max) {
        if (!json.has(field)) {
            return min;
        }
        JsonElement entry = json.get(field);
        require(entry.isJsonPrimitive() && entry.getAsJsonPrimitive().isNumber(), field + " 需要数字");
        double value = entry.getAsDouble();
        require(Double.isFinite(value) && value >= min && value <= max, field + " 超出范围 " + min + "–" + max);
        return value;
    }

    private static void require(boolean valid, String error) {
        if (!valid) {
            throw new IllegalArgumentException(error);
        }
    }
}
