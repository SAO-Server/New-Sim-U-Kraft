package com.xiaoliang.simukraft.building;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BuildingNbtResourcesTest {

    private static final long MAX_COMPRESSED_NBT_BYTES = 1_048_576L;

    @Test
    void allBuildingNbtFilesParseCleanlyWithoutMinecraftAirBloat() throws IOException {
        Path buildingRoot = Path.of("src/main/resources/assets/simukraft/building");
        assertTrue(Files.isDirectory(buildingRoot), "Building resources directory must exist");

        List<Path> nbtFiles;
        try (Stream<Path> walk = Files.walk(buildingRoot)) {
            nbtFiles = walk.filter(path -> path.toString().endsWith(".nbt"))
                    .sorted()
                    .toList();
        }

        assertFalse(nbtFiles.isEmpty(), "Expected bundled building .nbt files");

        for (Path nbtFile : nbtFiles) {
            long compressedBytes = Files.size(nbtFile);
            assertTrue(
                    compressedBytes <= MAX_COMPRESSED_NBT_BYTES,
                    () -> nbtFile + " exceeds 1 MiB compressed (" + compressedBytes + " bytes)"
            );

            CompoundTag root;
            try (InputStream in = Files.newInputStream(nbtFile)) {
                root = NbtIo.readCompressed(in);
            }

            ListTag sizeTag = root.getList("size", Tag.TAG_INT);
            assertEquals(3, sizeTag.size(), () -> nbtFile + " must have 3-element size tag");
            int sx = sizeTag.getInt(0);
            int sy = sizeTag.getInt(1);
            int sz = sizeTag.getInt(2);
            assertTrue(sx > 0 && sy > 0 && sz > 0, () -> nbtFile + " must have positive dimensions");

            ListTag palette = root.getList("palette", Tag.TAG_COMPOUND);
            assertFalse(palette.isEmpty(), () -> nbtFile + " must have non-empty palette");
            for (int i = 0; i < palette.size(); i++) {
                final int paletteIndex = i;
                String blockName = palette.getCompound(i).getString("Name");
                assertNotEquals(
                        "minecraft:air",
                        blockName,
                        () -> nbtFile + " still contains minecraft:air in palette at index " + paletteIndex
                );
            }

            ListTag blocks = root.getList("blocks", Tag.TAG_COMPOUND);
            assertFalse(blocks.isEmpty(), () -> nbtFile + " must have non-empty blocks list");
            for (int i = 0; i < blocks.size(); i++) {
                final int blockIndex = i;
                CompoundTag block = blocks.getCompound(i);
                int state = block.getInt("state");
                assertTrue(
                        state >= 0 && state < palette.size(),
                        () -> nbtFile + " block " + blockIndex + " has out-of-range state " + state
                );

                ListTag pos = block.getList("pos", Tag.TAG_INT);
                assertEquals(3, pos.size(), () -> nbtFile + " block " + blockIndex + " must have 3-element pos");
                int bx = pos.getInt(0);
                int by = pos.getInt(1);
                int bz = pos.getInt(2);
                assertTrue(
                        bx >= 0 && bx < sx && by >= 0 && by < sy && bz >= 0 && bz < sz,
                        () -> nbtFile + " block " + blockIndex + " pos (" + bx + "," + by + "," + bz + ") out of bounds"
                );
            }
        }
    }
}
