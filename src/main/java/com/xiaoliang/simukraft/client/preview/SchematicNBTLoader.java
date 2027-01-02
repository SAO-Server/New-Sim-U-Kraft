package com.xiaoliang.simukraft.client.preview;

import com.xiaoliang.simukraft.Simukraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Objects;

@SuppressWarnings("null")
public class SchematicNBTLoader {

    public record SchematicBlock(BlockPos pos, BlockState blockState) {
    }

    public record SchematicData(List<SchematicBlock> blocks, @Nullable Vec3i size, boolean hasExplicitAir) {
        public static final SchematicData EMPTY = new SchematicData(List.of(), null, false);
    }

    public static List<SchematicBlock> loadSchematicBlocks(String filePath) {
        return loadSchematicData(filePath).blocks();
    }

    public static SchematicData loadSchematicData(String filePath) {
        File file = resolveSchematicFile(filePath);
        if (file != null && file.exists()) {
            try (FileInputStream fis = new FileInputStream(file)) {
                CompoundTag nbtData = NbtIo.readCompressed(fis);
                Simukraft.LOGGER.info(Component.translatable("message.preview.nbt_loader.loading_file", file.getPath()).getString());
                return parseStructureData(nbtData);
            } catch (IOException e) {
                Simukraft.LOGGER.error(Component.translatable("message.preview.nbt_loader.load_failed", e.getMessage()).getString());
                return SchematicData.EMPTY;
            }
        }

        try (InputStream resourceStream = openBundledSchematicStream(filePath)) {
            if (resourceStream != null) {
                return loadSchematicDataFromStream(resourceStream);
            }
        } catch (IOException e) {
            Simukraft.LOGGER.error(Component.translatable("message.preview.nbt_loader.load_failed", e.getMessage()).getString());
            return SchematicData.EMPTY;
        }

        Simukraft.LOGGER.error(Component.translatable("message.preview.nbt_loader.file_not_found", filePath).getString());
        return SchematicData.EMPTY;
    }

    @Nullable
    private static File resolveSchematicFile(@Nullable String filePath) {
        if (filePath == null || filePath.isBlank()) {
            return null;
        }
        File exact = new File(filePath);
        if (exact.exists()) {
            return exact;
        }
        String name = exact.getName();
        String lowerName = name.toLowerCase(java.util.Locale.ROOT);
        if (!name.equals(lowerName)) {
            File lower = exact.getParentFile() != null
                    ? new File(exact.getParentFile(), lowerName)
                    : new File(lowerName);
            if (lower.exists()) {
                return lower;
            }
        }
        return exact;
    }

    @Nullable
    private static InputStream openBundledSchematicStream(@Nullable String filePath) {
        if (filePath == null || filePath.isBlank()) {
            return null;
        }
        String normalized = filePath.replace('\\', '/');
        String prefix = "simukraftbuilding/";
        int idx = normalized.indexOf(prefix);
        if (idx < 0) {
            return null;
        }
        String relative = normalized.substring(idx + prefix.length());
        String lowerRelative = relative.toLowerCase(java.util.Locale.ROOT);
        ClassLoader cl = SchematicNBTLoader.class.getClassLoader();
        InputStream stream = cl.getResourceAsStream("assets/simukraft/building/" + lowerRelative);
        if (stream != null || lowerRelative.equals(relative)) {
            return stream;
        }
        return cl.getResourceAsStream("assets/simukraft/building/" + relative);
    }

    public static List<SchematicBlock> loadSchematicBlocksFromStream(InputStream inputStream) {
        return loadSchematicDataFromStream(inputStream).blocks();
    }

    public static SchematicData loadSchematicDataFromStream(InputStream inputStream) {
        try {
            CompoundTag nbtData = NbtIo.readCompressed(Objects.requireNonNull(inputStream));
            return parseStructureData(nbtData);
        } catch (IOException e) {
            Simukraft.LOGGER.error(Component.translatable("message.preview.nbt_loader.load_stream_failed", e.getMessage()).getString());
            return SchematicData.EMPTY;
        }
    }

    public static List<SchematicBlock> parseStructureNBT(CompoundTag nbtData) {
        return parseStructureData(nbtData).blocks();
    }

    public static SchematicData parseStructureData(CompoundTag nbtData) {
        List<SchematicBlock> blocks = new ArrayList<>();
        Vec3i size = parseStructureSize(nbtData);
        boolean hasExplicitAir = false;

        Simukraft.LOGGER.info(Component.translatable("message.preview.nbt_loader.parse_start").getString());
        Simukraft.LOGGER.info(Component.translatable("message.preview.nbt_loader.nbt_keys", nbtData.getAllKeys()).getString());

        if (nbtData.contains("blocks", 9) && nbtData.contains("palette", 9)) {
            ListTag blocksList = nbtData.getList("blocks", 10);
            ListTag palette = nbtData.getList("palette", 10);

            Simukraft.LOGGER.info(Component.translatable("message.preview.nbt_loader.found_blocks", blocksList.size()).getString());
            Simukraft.LOGGER.info(Component.translatable("message.preview.nbt_loader.found_palette", palette.size()).getString());

            int validCount = 0;

            for (int i = 0; i < blocksList.size(); i++) {
                CompoundTag blockTag = blocksList.getCompound(i);

                try {
                    int x = 0, y = 0, z = 0;

                    if (blockTag.contains("x", 3)) {
                        x = blockTag.getInt("x");
                    } else if (blockTag.contains("posX", 3)) {
                        x = blockTag.getInt("posX");
                    } else if (blockTag.contains("X", 3)) {
                        x = blockTag.getInt("X");
                    }

                    if (blockTag.contains("y", 3)) {
                        y = blockTag.getInt("y");
                    } else if (blockTag.contains("posY", 3)) {
                        y = blockTag.getInt("posY");
                    } else if (blockTag.contains("Y", 3)) {
                        y = blockTag.getInt("Y");
                    }

                    if (blockTag.contains("z", 3)) {
                        z = blockTag.getInt("z");
                    } else if (blockTag.contains("posZ", 3)) {
                        z = blockTag.getInt("posZ");
                    } else if (blockTag.contains("Z", 3)) {
                        z = blockTag.getInt("Z");
                    }

                    if (blockTag.contains("pos", 9)) {
                        ListTag posList = blockTag.getList("pos", 3);
                        x = posList.getInt(0);
                        y = posList.getInt(1);
                        z = posList.getInt(2);
                    }

                    BlockState state = null;

                    try {
                        if (blockTag.contains("state", 3) && !palette.isEmpty()) {
                            int stateIndex = blockTag.getInt("state");
                            if (stateIndex >= 0 && stateIndex < palette.size()) {
                                CompoundTag stateTag = palette.getCompound(stateIndex);
                                state = parseBlockState(stateTag);
                            }
                        } else if (blockTag.contains("state", 8)) {
                            String blockName = blockTag.getString("state");
                            state = parseBlockName(blockName);
                        } else if (blockTag.contains("nbt", 10)) {
                            CompoundTag nbt = blockTag.getCompound("nbt");
                            if (nbt.contains("id", 8)) {
                                String blockName = nbt.getString("id");
                                state = parseBlockName(blockName);
                            }
                        } else if (blockTag.contains("state", 10)) {
                            CompoundTag stateTag = blockTag.getCompound("state");
                            state = parseBlockState(stateTag);
                        } else if (blockTag.contains("Name", 8)) {
                            CompoundTag stateTag = new CompoundTag();
                            stateTag.putString("Name", Objects.requireNonNull(blockTag.getString("Name")));
                            if (blockTag.contains("Properties", 10)) {
                                stateTag.put("Properties", Objects.requireNonNull(blockTag.getCompound("Properties")));
                            }
                            state = parseBlockState(stateTag);
                        }

                        if (state != null) {
                            if (state.is(Blocks.AIR)) {
                                hasExplicitAir = true;
                            }
                            blocks.add(new SchematicBlock(new BlockPos(x, y, z), state));
                            validCount++;
                        } else {
                            Simukraft.LOGGER.warn(Component.translatable("message.preview.nbt_loader.state_parse_failed", blockTag).getString());
                        }
                    } catch (Exception e) {
                        Simukraft.LOGGER.error(Component.translatable("message.preview.nbt_loader.state_parse_error", e.getMessage()).getString());
                    }
                } catch (Exception e) {
                    Simukraft.LOGGER.error(Component.translatable("message.preview.nbt_loader.block_parse_error", i, e.getMessage()).getString());
                }
            }

            Simukraft.LOGGER.info(Component.translatable("message.preview.nbt_loader.parse_success", validCount, blocksList.size()).getString());
        } else if (nbtData.contains("Schematic", 10)) {
            CompoundTag schematicTag = nbtData.getCompound("Schematic");
            Simukraft.LOGGER.info(Component.translatable("message.preview.nbt_loader.found_schematic_tag").getString());
            return parseStructureData(schematicTag);
        } else {
            Simukraft.LOGGER.error(Component.translatable("message.preview.nbt_loader.invalid_format").getString());
        }

        Simukraft.LOGGER.info(Component.translatable("message.preview.nbt_loader.parse_complete", blocks.size()).getString());
        return new SchematicData(blocks, size, hasExplicitAir);
    }

    @Nullable
    private static Vec3i parseStructureSize(CompoundTag nbtData) {
        if (!nbtData.contains("size", 9)) {
            return null;
        }
        ListTag sizeList = nbtData.getList("size", 3);
        if (sizeList.size() != 3) {
            return null;
        }
        int sx = sizeList.getInt(0);
        int sy = sizeList.getInt(1);
        int sz = sizeList.getInt(2);
        return (sx > 0 && sy > 0 && sz > 0) ? new Vec3i(sx, sy, sz) : null;
    }

    private static BlockState parseBlockState(CompoundTag stateTag) {
        if (stateTag == null) {
            return null;
        }
        String blockName = stateTag.getString("Name");
        if (blockName.isBlank()) {
            return null;
        }
        ResourceLocation blockId = ResourceLocation.tryParse(blockName);
        if (blockId == null) {
            com.mojang.logging.LogUtils.getLogger().warn("SchematicNBTLoader: invalid block id '{}'", blockName);
            return null;
        }
        Block block = ForgeRegistries.BLOCKS.getValue(blockId);

        if (block == null) {
            Simukraft.LOGGER.warn(Component.translatable("message.preview.nbt_loader.block_not_found", blockName).getString());
            return null;
        }

        BlockState blockState = block.defaultBlockState();

        if (stateTag.contains("Properties", 10)) {
            CompoundTag propertiesTag = stateTag.getCompound("Properties");
            for (String propertyName : propertiesTag.getAllKeys()) {
                Property<?> property = blockState.getBlock().getStateDefinition().getProperty(propertyName);
                if (property != null) {
                    String value = propertiesTag.getString(propertyName);
                    blockState = setValue(blockState, property, value);
                }
            }
        }

        return blockState;
    }

    private static BlockState parseBlockName(String blockName) {
        if (blockName == null || blockName.isBlank()) {
            return null;
        }
        ResourceLocation blockId = ResourceLocation.tryParse(blockName);
        if (blockId == null) {
            com.mojang.logging.LogUtils.getLogger().error("SchematicNBTLoader: invalid block name '{}'", blockName);
            return null;
        }
        Block block = ForgeRegistries.BLOCKS.getValue(blockId);
        return block != null ? block.defaultBlockState() : null;
    }

    private static <T extends Comparable<T>> BlockState setValue(BlockState blockState, Property<T> property, String value) {
        Optional<T> parsedValue = property.getValue(value);
        return parsedValue.map(v -> blockState.setValue(property, v)).orElse(blockState);
    }
}
