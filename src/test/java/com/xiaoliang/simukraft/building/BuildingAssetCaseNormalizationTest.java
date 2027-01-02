package com.xiaoliang.simukraft.building;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BuildingAssetCaseNormalizationTest {

    private static final Pattern RESOURCE_LOCATION_PATH = Pattern.compile("[a-z0-9/._-]+");
    private static final List<String> CATEGORIES = List.of("commercial", "industry", "other", "public", "residential");
    private static final Set<Double> VALID_BLOCK_ROTATION_ANGLES = Set.of(-45.0, -22.5, 0.0, 22.5, 45.0);

    @Test
    void allBundledBuildingAssetsAreLowercaseAndLoadViaExactResourceLocation() throws IOException {
        Path buildingRoot = Path.of("src/main/resources/assets/simukraft/building");
        assertTrue(Files.isDirectory(buildingRoot), "Building resources root must exist");

        ClassLoader classLoader = BuildingAssetCaseNormalizationTest.class.getClassLoader();
        int nbtCount = 0;
        int skCount = 0;
        int jsonCount = 0;

        for (String category : CATEGORIES) {
            Path categoryDir = buildingRoot.resolve(category);
            assertTrue(Files.isDirectory(categoryDir), "Missing building category directory: " + category);

            List<String> actualFiles;
            try (Stream<Path> entries = Files.list(categoryDir)) {
                actualFiles = entries
                        .filter(Files::isRegularFile)
                        .map(p -> p.getFileName().toString())
                        .filter(name -> !"_files.txt".equals(name))
                        .sorted()
                        .toList();
            }

            // Verify _files.txt manifest matches actual directory contents 1:1 in exact lowercase
            Path manifestPath = categoryDir.resolve("_files.txt");
            assertTrue(Files.isRegularFile(manifestPath), "Missing manifest: " + manifestPath);
            List<String> manifestEntries = Files.readAllLines(manifestPath, StandardCharsets.UTF_8).stream()
                    .map(String::trim)
                    .filter(line -> !line.isEmpty() && !line.startsWith("#"))
                    .sorted()
                    .toList();
            assertEquals(actualFiles, manifestEntries, "Manifest mismatch in category " + category);

            for (String fileName : actualFiles) {
                assertEquals(
                        fileName.toLowerCase(Locale.ROOT),
                        fileName,
                        () -> "Building asset filename must be strictly lowercase: " + category + "/" + fileName
                );

                String relativePath = "building/" + category + "/" + fileName;
                assertTrue(
                        RESOURCE_LOCATION_PATH.matcher(relativePath).matches(),
                        () -> "Invalid ResourceLocation path: " + relativePath
                );

                ResourceLocation location = ResourceLocation.tryBuild("simukraft", relativePath);
                assertNotNull(location, () -> "ResourceLocation.tryBuild rejected: " + relativePath);
                assertEquals("simukraft:" + relativePath, location.toString());

                String classpathResource = "assets/" + location.getNamespace() + "/" + location.getPath();
                try (InputStream stream = classLoader.getResourceAsStream(classpathResource)) {
                    assertNotNull(stream, () -> "Classpath resource not found via exact ResourceLocation: " + classpathResource);

                    if (fileName.endsWith(".nbt")) {
                        nbtCount++;
                        CompoundTag root = NbtIo.readCompressed(stream);
                        assertNotNull(root, () -> "Failed to parse NBT: " + classpathResource);
                        assertTrue(root.contains("palette"), () -> "NBT missing palette: " + classpathResource);
                        assertTrue(root.contains("blocks"), () -> "NBT missing blocks: " + classpathResource);
                    } else if (fileName.endsWith(".sk")) {
                        skCount++;
                        String baseName = fileName.substring(0, fileName.length() - 3);
                        String displayName = ControlBoxDataManager.getBuildingNameFromSkFile(baseName, category);
                        assertNotNull(displayName);
                        assertFalse(displayName.isBlank(), () -> "Blank building name for " + classpathResource);
                        assertNotEquals(baseName, displayName, () -> "Expected name: field to resolve for " + classpathResource);
                    } else if (fileName.endsWith(".json")) {
                        jsonCount++;
                        try (InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                            JsonElement parsed = JsonParser.parseReader(reader);
                            assertTrue(parsed.isJsonObject(), () -> "Building JSON must be an object: " + classpathResource);
                        }
                    }
                }
            }
        }

        assertEquals(229, nbtCount, "Expected all 229 building .nbt files to load cleanly");
        assertEquals(229, skCount, "Expected all 229 building .sk files to load cleanly");
        assertTrue(jsonCount >= 20, "Expected at least 20 building .json configs, found " + jsonCount);
    }

    @Test
    void legacyMixedCaseBuildingIdsResolveCleanlyAcrossManagers() {
        List<String[]> legacySamples = List.of(
                new String[]{"commercial", "breadShop", "breadshop"},
                new String[]{"commercial", "JCSD", "jcsd"},
                new String[]{"commercial", "SimuFriedChicken", "simufriedchicken"},
                new String[]{"industry", "YYJ", "yyj"},
                new String[]{"industry", "cheeseFactory", "cheesefactory"},
                new String[]{"industry", "woolFarm", "woolfarm"},
                new String[]{"other", "townWarehouse", "townwarehouse"},
                new String[]{"public", "YY", "yy"},
                new String[]{"public", "YH", "yh"},
                new String[]{"residential", "qingLing001", "qingling001"}
        );

        for (String[] sample : legacySamples) {
            String category = sample[0];
            String legacyId = sample[1];
            String lowerId = sample[2];

            String lowerName = ControlBoxDataManager.getBuildingNameFromSkFile(lowerId, category);
            String legacyName = ControlBoxDataManager.getBuildingNameFromSkFile(legacyId, category);
            assertNotEquals(lowerId, lowerName, () -> "Lowercase lookup failed for " + category + "/" + lowerId);
            assertEquals(lowerName, legacyName, () -> "Legacy mixed-case lookup diverged for " + category + "/" + legacyId);

            String lowerSize = ControlBoxDataManager.getBuildingSizeFromSkFile(lowerId, category);
            String legacySize = ControlBoxDataManager.getBuildingSizeFromSkFile(legacyId, category);
            assertNotNull(lowerSize, () -> "Expected size: field for " + category + "/" + lowerId);
            assertEquals(lowerSize, legacySize, () -> "Legacy mixed-case size diverged for " + category + "/" + legacyId);
        }

        MedicalBuildingConfig upperHospital = MedicalBuildingManager.getConfig("YY");
        MedicalBuildingConfig lowerHospital = MedicalBuildingManager.getConfig("yy");
        assertNotNull(upperHospital, "Legacy uppercase YY hospital must resolve");
        assertNotNull(lowerHospital, "Lowercase yy hospital must resolve");
        assertEquals(upperHospital.buildingName(), lowerHospital.buildingName());
        assertTrue(upperHospital.medical());
    }

    @Test
    void controlBoxesAndLogisticsTerminalsUseUpgradedModelsAnd32x32Textures() throws IOException {
        Path modelsDir = Path.of("src/main/resources/assets/simukraft/models/block");
        Path texturesDir = Path.of("src/main/resources/assets/simukraft/textures/block");

        List<String> baseControlBoxes = List.of(
                "residential_control_box",
                "commercial_control_box",
                "industrial_control_box",
                "public_control_box",
                "other_control_box"
        );

        Set<String> distinctFrontTextures = new HashSet<>();
        for (String baseName : baseControlBoxes) {
            JsonObject model = JsonParser.parseString(Files.readString(modelsDir.resolve(baseName + ".json"))).getAsJsonObject();
            assertEquals("minecraft:block/cube", model.get("parent").getAsString(),
                    () -> baseName + " must use multi-face minecraft:block/cube instead of cube_all");

            JsonObject textures = model.getAsJsonObject("textures");
            String front = textures.get("north").getAsString();
            String side = textures.get("east").getAsString();
            String top = textures.get("up").getAsString();
            String bottom = textures.get("down").getAsString();
            assertNotEquals(front, side, () -> baseName + " front and side textures must differ");
            assertNotEquals(front, top, () -> baseName + " front and top textures must differ");
            assertNotEquals(side, top, () -> baseName + " side and top textures must differ");
            distinctFrontTextures.add(front);

            for (String texRef : List.of(front, side, top, bottom)) {
                assert32x32PotTexture(texturesDir, texRef);
            }
        }
        assertEquals(5, distinctFrontTextures.size(), "All 5 control box categories must have distinct front textures");

        // Ensure no control_box block model still uses plain cube_all
        List<Path> controlBoxModels;
        try (Stream<Path> walk = Files.list(modelsDir)) {
            controlBoxModels = walk
                    .filter(p -> p.getFileName().toString().contains("control_box") && p.toString().endsWith(".json"))
                    .sorted()
                    .toList();
        }
        assertTrue(controlBoxModels.size() >= 31, "Expected all control box models to remain present");
        for (Path modelPath : controlBoxModels) {
            JsonObject model = JsonParser.parseString(Files.readString(modelPath)).getAsJsonObject();
            String parent = model.get("parent").getAsString();
            assertFalse(parent.endsWith("cube_all"), () -> modelPath + " must not use plain cube_all");
        }

        // Verify logistics_server_box and logistics_client_box are sculpted multi-element 3D models with 32x32 textures
        for (String logisticsName : List.of("logistics_server_box", "logistics_client_box")) {
            JsonObject model = JsonParser.parseString(Files.readString(modelsDir.resolve(logisticsName + ".json"))).getAsJsonObject();
            JsonArray elements = model.getAsJsonArray("elements");
            assertNotNull(elements, () -> logisticsName + " must define 3D elements");
            assertTrue(elements.size() >= 8, () -> logisticsName + " must be a sculpted multi-element terminal, found " + elements.size());

            boolean hasAngledElement = false;
            List<String> elementNames = new ArrayList<>();
            for (JsonElement el : elements) {
                JsonObject obj = el.getAsJsonObject();
                if (obj.has("name")) {
                    elementNames.add(obj.get("name").getAsString());
                }
                for (String key : List.of("from", "to")) {
                    JsonArray coords = obj.getAsJsonArray(key);
                    assertEquals(3, coords.size());
                    for (int i = 0; i < 3; i++) {
                        double c = coords.get(i).getAsDouble();
                        assertTrue(c >= 0.0 && c <= 16.0, () -> logisticsName + " coord out of [0,16]: " + c);
                    }
                }
                if (obj.has("rotation")) {
                    double angle = obj.getAsJsonObject("rotation").get("angle").getAsDouble();
                    assertTrue(VALID_BLOCK_ROTATION_ANGLES.contains(angle), () -> "Invalid Minecraft rotation angle: " + angle);
                    if (angle != 0.0) {
                        hasAngledElement = true;
                    }
                }
                JsonObject faces = obj.getAsJsonObject("faces");
                for (String faceKey : faces.keySet()) {
                    JsonArray uv = faces.getAsJsonObject(faceKey).getAsJsonArray("uv");
                    for (int i = 0; i < 4; i++) {
                        double u = uv.get(i).getAsDouble();
                        assertTrue(u >= 0.0 && u <= 16.0, () -> logisticsName + " UV out of [0,16]: " + u);
                    }
                }
            }
            assertTrue(hasAngledElement, () -> logisticsName + " must include an angled display screen element");
            assertTrue(elementNames.contains("base_plinth"), () -> logisticsName + " missing base_plinth");
            assertTrue(elementNames.contains("status_led_bar"), () -> logisticsName + " missing status_led_bar");
            assertTrue(elementNames.contains("angled_display_screen"), () -> logisticsName + " missing angled_display_screen");

            JsonObject textures = model.getAsJsonObject("textures");
            for (String key : textures.keySet()) {
                assert32x32PotTexture(texturesDir, textures.get(key).getAsString());
            }
        }
    }

    private static void assert32x32PotTexture(Path texturesDir, String texRef) throws IOException {
        assertTrue(texRef.startsWith("simukraft:block/"), () -> "Unexpected texture reference: " + texRef);
        String name = texRef.substring("simukraft:block/".length());
        Path pngPath = texturesDir.resolve(name + ".png");
        assertTrue(Files.isRegularFile(pngPath), () -> "Missing texture file: " + pngPath);
        BufferedImage img = ImageIO.read(pngPath.toFile());
        assertNotNull(img, () -> "Failed to decode PNG: " + pngPath);
        assertEquals(32, img.getWidth(), () -> pngPath + " must be 32px wide");
        assertEquals(32, img.getHeight(), () -> pngPath + " must be 32px tall");
    }
}
