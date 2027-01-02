package com.xiaoliang.simukraft.client.model;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FloatingBuildBoxModelAndAssetsTest {

    private static final Path TEXTURE_ROOT = Path.of("src/main/resources/assets/simukraft/textures");

    @Test
    void floatingBuildBoxModelBuildsMultiPartFrameAndAnimatesSmoothly() {
        LayerDefinition layer = FloatingBuildBoxModel.createBodyLayer();
        assertNotNull(layer, "LayerDefinition must not be null");

        ModelPart bakedRoot = layer.bakeRoot();
        FloatingBuildBoxModel model = new FloatingBuildBoxModel(bakedRoot);

        ModelPart root = model.getRootPart();
        ModelPart core = model.getCorePart();
        ModelPart frame = model.getFramePart();
        ModelPart ring = model.getStabilizerRingPart();

        assertFalse(core.isEmpty(), "Core cube must have geometry");
        assertFalse(frame.isEmpty(), "Corner bracket frame must have geometry");
        assertFalse(ring.isEmpty(), "Orbiting stabilizer ring must have geometry");

        model.setupAnim(null, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F);
        float yAt0 = root.y;
        float yRotAt0 = root.yRot;
        float ringYRotAt0 = ring.yRot;

        model.setupAnim(null, 0.0F, 0.0F, 15.0F, 0.0F, 0.0F);
        float yAt15 = root.y;
        float yRotAt15 = root.yRot;
        float coreYRotAt15 = core.yRot;
        float ringYRotAt15 = ring.yRot;

        model.setupAnim(null, 0.0F, 0.0F, 45.0F, 0.0F, 0.0F);
        float yAt45 = root.y;
        float yRotAt45 = root.yRot;

        // Smooth sinusoidal vertical bobbing changes sign over a half-cycle
        assertEquals(0.0F, yAt0, 1.0E-4F);
        assertTrue(yAt15 > 1.0F, "Expected upward/positive bobbing peak around tick 15, got " + yAt15);
        assertTrue(yAt45 < -1.0F, "Expected opposite bobbing phase around tick 45, got " + yAt45);

        // Steady Y-axis rotation on outer frame & counter-rotation on core and stabilizer ring
        assertTrue(yRotAt15 > yRotAt0 && yRotAt45 > yRotAt15, "Outer frame must rotate steadily around Y");
        assertTrue(coreYRotAt15 < 0.0F, "Core must counter-rotate around Y");
        assertTrue(ringYRotAt15 < ringYRotAt0, "Stabilizer ring must counter-orbit around Y");
        assertNotEquals(0.0F, ring.xRot, "Stabilizer ring should exhibit subtle gyroscopic tilt");
    }

    @Test
    void rerenderedGuiBackgroundsPreserveAspectRatioAndHaveZeroMetadataBloat() throws IOException {
        Path updataBg = TEXTURE_ROOT.resolve("gui/updatabg.png");
        BufferedImage updataImg = readAndVerifyCleanPng(updataBg);
        assertEquals(1024, updataImg.getWidth());
        assertEquals(670, updataImg.getHeight());
        assertEquals(2520.0 / 1650.0, (double) updataImg.getWidth() / updataImg.getHeight(), 0.002);

        Path tanBg = TEXTURE_ROOT.resolve("gui/tan.png");
        BufferedImage tanImg = readAndVerifyCleanPng(tanBg);
        assertEquals(730, tanImg.getWidth());
        assertEquals(900, tanImg.getHeight());
        assertEquals(1460.0 / 1800.0, (double) tanImg.getWidth() / tanImg.getHeight(), 0.0001);
    }

    @Test
    void woodenFenceTextureIsCrispOpaqueWoodGrainNotBlankPlaceholder() throws IOException {
        Path fencePath = TEXTURE_ROOT.resolve("block/wooden_fence.png");
        BufferedImage img = readAndVerifyCleanPng(fencePath);
        assertEquals(32, img.getWidth());
        assertEquals(32, img.getHeight());

        Set<Integer> uniqueColors = new HashSet<>();
        for (int y = 0; y < img.getHeight(); y++) {
            for (int x = 0; x < img.getWidth(); x++) {
                int argb = img.getRGB(x, y);
                int alpha = (argb >>> 24) & 0xFF;
                assertEquals(255, alpha, "wooden_fence.png must be fully opaque at (" + x + "," + y + ")");
                uniqueColors.add(argb);
            }
        }
        assertTrue(uniqueColors.size() >= 12, "Expected rich wood-grain palette, found only " + uniqueColors.size() + " colors");
    }

    @Test
    void floatingBuildBoxAtlasMatchesModelDimensionsAndHasZeroMetadataBloat() throws IOException {
        Path boxPath = TEXTURE_ROOT.resolve("entity/floating_build_box.png");
        BufferedImage img = readAndVerifyCleanPng(boxPath);
        assertEquals(FloatingBuildBoxModel.TEXTURE_WIDTH, img.getWidth());
        assertEquals(FloatingBuildBoxModel.TEXTURE_HEIGHT, img.getHeight());
    }

    @Test
    void guideBookTabTexturesHaveXmpMetadataStripped() throws IOException {
        for (String name : List.of("tab_city.png", "tab_commerce.png", "tab_logistics.png", "tab_return.png")) {
            Path tabPath = TEXTURE_ROOT.resolve("gui/guide_book").resolve(name);
            readAndVerifyCleanPng(tabPath);
            long size = Files.size(tabPath);
            assertTrue(size < 512L, () -> name + " should be compact (<512B) after XMP stripping, was " + size + "B");
        }
    }

    private static BufferedImage readAndVerifyCleanPng(Path path) throws IOException {
        assertTrue(Files.isRegularFile(path), () -> "Missing texture: " + path);
        byte[] bytes = Files.readAllBytes(path);
        assertNoBloatPngChunks(path, bytes);
        BufferedImage img = ImageIO.read(new ByteArrayInputStream(bytes));
        assertNotNull(img, () -> "Failed to decode PNG: " + path);
        return img;
    }

    private static void assertNoBloatPngChunks(Path path, byte[] bytes) throws IOException {
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes))) {
            long sig = in.readLong();
            assertEquals(0x89504E470D0A1A0AL, sig, () -> "Invalid PNG signature: " + path);
            while (in.available() >= 12) {
                int length = in.readInt();
                byte[] typeBytes = new byte[4];
                in.readFully(typeBytes);
                String chunkType = new String(typeBytes, StandardCharsets.US_ASCII);
                assertFalse(
                        chunkType.equals("iTXt") || chunkType.equals("tEXt") || chunkType.equals("zTXt")
                                || chunkType.equals("iCCP") || chunkType.equals("eXIf"),
                        () -> path + " still contains metadata bloat chunk '" + chunkType + "' (" + length + " bytes)"
                );
                int skipped = in.skipBytes(length + 4); // data + CRC
                assertEquals(length + 4, skipped, () -> "Truncated PNG chunk in " + path);
                if ("IEND".equals(chunkType)) {
                    break;
                }
            }
        }
    }
}
