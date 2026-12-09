package com.xiaoliang.simukraft.command;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.xiaoliang.simukraft.building.CommercialBuildingManager;
import com.xiaoliang.simukraft.building.ConstructionBoxMapping;
import com.xiaoliang.simukraft.building.ControlBoxDataManager;
import com.xiaoliang.simukraft.building.PlacedBuildingManager;
import com.xiaoliang.simukraft.employment.service.EmploymentServices;
import com.xiaoliang.simukraft.init.ModBlocks;
import com.xiaoliang.simukraft.job.jobs.commercialgeneric.CommercialWorkHandler;
import com.xiaoliang.simukraft.utils.ContainerUtils;
import com.xiaoliang.simukraft.utils.FileUtils;
import com.xiaoliang.simukraft.utils.ResidentManager;
import com.xiaoliang.simukraft.world.CityChunkData;
import com.xiaoliang.simukraft.world.CityData;
import com.xiaoliang.simukraft.world.CommercialHiredData;
import com.xiaoliang.simukraft.world.LogisticsData;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

final class NewCityBuildingCommand {
    private static final Gson GSON = new Gson();
    private static final String ID = "[A-Za-z0-9][A-Za-z0-9_-]{0,63}";
    private static final String ID_FIELD = "new_city_building_id";
    private static final List<String> CONTROL_DIRECTORIES = List.of("residence", "commercial", "industrial", "other", "fruit");

    private NewCityBuildingCommand() {}

    static LiteralArgumentBuilder<CommandSourceStack> command() {
        return Commands.literal("new-city").requires(source -> source.hasPermission(4))
                .then(Commands.literal("preview").then(Commands.argument("manifest", StringArgumentType.word())
                        .executes(context -> run(context.getSource(), StringArgumentType.getString(context, "manifest"), false))))
                .then(Commands.literal("apply").then(Commands.argument("manifest", StringArgumentType.word())
                        .executes(context -> run(context.getSource(), StringArgumentType.getString(context, "manifest"), true))));
    }

    private record Manifest(String dimension, UUID cityId, List<Building> buildings) {}
    private record Building(String id, String type, String buildingId, List<Integer> controlBox,
                            List<Integer> entrance, List<Integer> bedFoot, List<Integer> bedHead, List<Integer> container) {}
    private record Plan(Building building, BlockPos box, BlockPos container, Path file, String job, boolean registered) {}

    private static int run(CommandSourceStack source, String name, boolean apply) {
        try {
            if (!name.matches(ID)) throw new IllegalArgumentException("Invalid manifest name");
            var server = source.getServer();
            ServerLevel level = server.overworld();
            Path root = server.getWorldPath(LevelResource.ROOT).resolve("simukraft");
            Path manifestFile = root.resolve("new-city").resolve(name + ".json");
            if (Files.size(manifestFile) > 262_144) throw new IllegalArgumentException("Manifest exceeds 256 KiB");
            Manifest manifest;
            try (Reader reader = Files.newBufferedReader(manifestFile)) {
                manifest = GSON.fromJson(reader, Manifest.class);
            }
            if (manifest == null || !Level.OVERWORLD.location().toString().equals(manifest.dimension())
                    || manifest.cityId() == null || CityData.get(level).getCity(manifest.cityId()) == null
                    || manifest.buildings() == null || manifest.buildings().isEmpty() || manifest.buildings().size() > 128) {
                throw new IllegalArgumentException("Supply minecraft:overworld, an existing city UUID, and 1–128 buildings");
            }

            Map<String, Path> registeredIds = registeredIds(root);
            Set<String> ids = new HashSet<>();
            Set<BlockPos> targets = new HashSet<>();
            List<Plan> pending = new ArrayList<>();
            boolean errors = false;
            for (Building building : manifest.buildings()) {
                try {
                    Plan plan = check(level, root, manifest.cityId(), building, ids, targets, registeredIds);
                    feedback(source, building.id() + " " + plan.box().toShortString()
                            + (plan.registered() ? " ALREADY REGISTERED" : " READY"));
                    if (!plan.registered()) pending.add(plan);
                } catch (IllegalArgumentException | IOException ex) {
                    errors = true;
                    source.sendFailure(Component.literal((building == null ? "(missing building)" : building.id()
                            + " " + building.controlBox()) + " " + ex.getMessage()));
                }
            }
            if (errors) {
                source.sendFailure(Component.literal("Manifest has conflicts or missing blocks. No entries applied."));
                return 0;
            }
            int applied = 0;
            if (apply) {
                for (Plan plan : pending) {
                    try {
                        register(level, manifest.cityId(), plan);
                        applied++;
                        feedback(source, plan.building().id() + " REGISTERED");
                    } catch (IOException ex) {
                        source.sendFailure(Component.literal(plan.building().id() + " write failed after " + applied
                                + " registrations: " + ex.getMessage()));
                        return 0;
                    }
                }
            }
            feedback(source, "Ready " + pending.size() + ", already registered "
                    + (manifest.buildings().size() - pending.size()) + ", applied " + applied);
            return apply ? applied : pending.size();
        } catch (IOException | JsonParseException | IllegalArgumentException ex) {
            source.sendFailure(Component.literal("New city manifest: " + ex.getMessage()));
            return 0;
        }
    }

    private static Plan check(ServerLevel level, Path root, UUID city, Building entry, Set<String> ids,
                              Set<BlockPos> targets, Map<String, Path> registeredIds) throws IOException {
        if (entry == null || entry.id() == null || !entry.id().matches(ID) || !ids.add(entry.id())) {
            throw new IllegalArgumentException("Invalid or duplicate building ID");
        }
        BlockPos box = point(level, entry.controlBox(), "control box");
        BlockPos entrance = point(level, entry.entrance(), "entrance");
        if (!level.getBlockState(entrance).getCollisionShape(level, entrance).isEmpty()) {
            throw new IllegalArgumentException("Entrance feet position is obstructed at " + entrance.toShortString());
        }
        if (!targets.add(box)) throw new IllegalArgumentException("Control box is already used in this manifest");
        requireCity(level, city, box);
        requireCity(level, city, entrance);
        if (ConstructionBoxMapping.getBoxInfo(level, box) != null
                || PlacedBuildingManager.getBuildingByControlBox(box) != null) {
            throw new IllegalArgumentException("Control box belongs to an existing construction");
        }

        String directory;
        String job = "";
        BlockPos container = null;
        if ("residential".equals(entry.type())) {
            requireBox(level, box, ModBlocks.RESIDENTIAL_CONTROL_BOX.get());
            BlockPos foot = point(level, entry.bedFoot(), "bed foot");
            BlockPos head = point(level, entry.bedHead(), "bed head");
            requireCity(level, city, foot);
            requireCity(level, city, head);
            var footState = level.getBlockState(foot);
            var headState = level.getBlockState(head);
            if (!(footState.getBlock() instanceof BedBlock) || !headState.is(footState.getBlock())
                    || footState.getValue(BedBlock.PART) != BedPart.FOOT || headState.getValue(BedBlock.PART) != BedPart.HEAD
                    || !head.equals(foot.relative(footState.getValue(BedBlock.FACING)))
                    || headState.getValue(BedBlock.FACING) != footState.getValue(BedBlock.FACING)
                    || !targets.add(foot) || !targets.add(head)) {
                throw new IllegalArgumentException("Missing, mismatched or reused bed at " + foot.toShortString());
            }
            directory = "residence";
        } else if ("commercial".equals(entry.type()) || "warehouse".equals(entry.type())) {
            boolean bakery = "commercial".equals(entry.type());
            requireBox(level, box, bakery ? ModBlocks.COMMERCIAL_CONTROL_BOX.get() : ModBlocks.LOGISTICS_SERVER_BOX.get());
            container = point(level, entry.container(), "container");
            requireCity(level, city, container);
            if (!ContainerUtils.isContainer(level, container) || !targets.add(container)) {
                throw new IllegalArgumentException("Missing or reused container at " + container.toShortString());
            }
            if (bakery) {
                var config = CommercialBuildingManager.getConfig(entry.buildingId());
                if (config == null || config.getJobType() == null || !config.getJobType().matches(ID)) {
                    throw new IllegalArgumentException("Missing commercial rule or job");
                }
                if (Math.abs(container.getX() - box.getX()) > 5 || Math.abs(container.getZ() - box.getZ()) > 5
                        || Math.abs(container.getY() - box.getY()) > 2) {
                    throw new IllegalArgumentException("Container outside shop restock scan at " + container.toShortString());
                }
                job = config.getJobType();
            }
            directory = bakery ? "commercial" : null;
        } else {
            throw new IllegalArgumentException("Unknown building type");
        }
        if (directory != null && (entry.buildingId() == null || !entry.buildingId().matches(ID)
                || "unknown".equalsIgnoreCase(entry.buildingId()))) {
            throw new IllegalArgumentException("Invalid building rule ID");
        }

        String name = box.getX() + "_" + box.getY() + "_" + box.getZ() + ".sk";
        Path file = directory == null ? null : root.resolve(directory).resolve(name);
        Path previous = registeredIds.get(entry.id());
        if (previous != null && !previous.equals(file)) throw new IllegalArgumentException("Building ID already registered at " + previous.getFileName());
        for (String other : CONTROL_DIRECTORIES) {
            Path candidate = root.resolve(other).resolve(name);
            if (!candidate.equals(file) && Files.exists(candidate)) {
                throw new IllegalArgumentException("Control data already exists in " + other);
            }
        }
        LogisticsData logistics = LogisticsData.get(level);
        var warehouse = logistics.getWarehouseByBlockPos(box);
        var warehouseById = logistics.getWarehouse(warehouseId(entry.id()));
        if (warehouse != null || warehouseById != null) {
            if (file == null && warehouse != null && warehouse == warehouseById && city.equals(warehouse.getCityId())
                    && warehouse.getContainerPositions().contains(container)) {
                return new Plan(entry, box, container, null, job, true);
            }
            throw new IllegalArgumentException("Existing warehouse conflicts with this entry");
        }
        boolean hasRecord = file != null && Files.exists(file);
        Map<String, String> fields = hasRecord ? fields(file) : Map.of();
        boolean same = entry.id().equals(fields.get(ID_FIELD)) && city.toString().equals(fields.get("cityid"))
                && entry.buildingId().equals(fields.get("building_file_name"))
                && (container == null ? coordinates(entry.bedFoot()) : container).toShortString().equals(fields.get("new_city_target"));
        if (!same && hasRecord && !placeholder(fields, box, entry.type())) {
            throw new IllegalArgumentException("Existing control-box data conflicts with this entry");
        }
        if (!same && (EmploymentServices.get(level.getServer()).findByWorkplace(Level.OVERWORLD.location().toString(), box).isPresent()
                || !CommercialHiredData.getAllStockAtPos(box).isEmpty())) {
            throw new IllegalArgumentException("Existing employment or inventory conflicts with this entry");
        }
        return new Plan(entry, box, container, file, job, same);
    }

    private static void register(ServerLevel level, UUID city, Plan plan) throws IOException {
        Building building = plan.building();
        if (plan.file() == null) {
            LogisticsData.get(level).createWarehouse(warehouseId(building.id()), plan.box(), city)
                    .getContainerPositions().add(plan.container());
            return;
        }
        boolean home = "residential".equals(building.type());
        String key = building.buildingId();
        boolean instanceName = home && key.equals(building.id());
        double rent = instanceName ? 0 : ControlBoxDataManager.getRentFromSkFile(key, building.type());
        String displayName = instanceName ? key : ControlBoxDataManager.getBuildingNameFromSkFile(key, building.type());
        List<String> lines = new ArrayList<>(List.of(
                "position: " + plan.box().toShortString(),
                "type: " + building.type() + "_control_box",
                "world: " + level.getServer().getWorldPath(LevelResource.ROOT).getFileName(),
                "building_name: " + displayName,
                "building_file_name: " + key, "cityid: " + city, ID_FIELD + ": " + building.id(),
                String.format(Locale.ROOT, "%s: %.2f元", home ? "rent" : "amount", home ? rent / 2 : rent)));
        lines.add(home ? "home_teleport_to_above: true" : "job_type: " + plan.job());
        BlockPos target = home ? coordinates(building.bedFoot()) : plan.container();
        lines.add("new_city_target: " + target.toShortString());
        Path dir = Files.createDirectories(plan.file().getParent());
        Path temp = Files.createTempFile(dir, "new-city-", ".tmp");
        try {
            Files.write(temp, lines);
            Files.move(temp, plan.file(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
        if (home) {
            ResidentManager.assignResidenceToCityNPCs(level.getServer(), plan.box(), city);
        } else {
            FileUtils.updateSkFileCache("commercial", plan.box(), key);
            CommercialWorkHandler.invalidateBuildingFileName(plan.file());
        }
    }

    private static BlockPos point(ServerLevel level, List<Integer> xyz, String label) {
        if (xyz == null || xyz.size() != 3 || xyz.contains(null)) {
            throw new IllegalArgumentException("Expected world coordinates for " + label);
        }
        BlockPos pos = coordinates(xyz);
        if (!Level.isInSpawnableBounds(pos) || level.isOutsideBuildHeight(pos)
                || !level.getWorldBorder().isWithinBounds(pos)
                || level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null) {
            throw new IllegalArgumentException(label + " outside bounds or unloaded at " + pos.toShortString());
        }
        return pos;
    }

    private static BlockPos coordinates(List<Integer> xyz) {
        return new BlockPos(xyz.get(0), xyz.get(1), xyz.get(2));
    }

    private static void requireBox(ServerLevel level, BlockPos pos, net.minecraft.world.level.block.Block block) {
        if (!level.getBlockState(pos).is(block)) {
            throw new IllegalArgumentException("Missing matching control box at " + pos.toShortString());
        }
    }

    private static void requireCity(ServerLevel level, UUID city, BlockPos pos) {
        UUID owner = CityChunkData.get(level).getChunkOwner(new ChunkPos(pos).toLong());
        if (owner != null && !owner.equals(city)) {
            throw new IllegalArgumentException("Position claimed by another city at " + pos.toShortString());
        }
    }

    private static Map<String, Path> registeredIds(Path root) throws IOException {
        Map<String, Path> ids = new HashMap<>();
        for (String directory : List.of("residence", "commercial")) {
            Path path = root.resolve(directory);
            if (!Files.isDirectory(path)) continue;
            try (var files = Files.newDirectoryStream(path, "*.sk")) {
                for (Path file : files) {
                    String id = fields(file).get(ID_FIELD);
                    if (id != null && ids.putIfAbsent(id, file) != null) {
                        throw new IllegalArgumentException("Duplicate saved building ID " + id);
                    }
                }
            }
        }
        return ids;
    }

    private static Map<String, String> fields(Path file) throws IOException {
        Map<String, String> result = new HashMap<>();
        for (String line : Files.readAllLines(file)) {
            int split = line.indexOf(':');
            if (split >= 0) result.put(line.substring(0, split).trim(), line.substring(split + 1).trim());
        }
        return result;
    }

    private static boolean placeholder(Map<String, String> fields, BlockPos pos, String type) {
        boolean home = "residential".equals(type);
        Set<String> expected = home
                ? Set.of("position", "type", "world", "building_name", "building_file_name", "rent", "home_teleport_to_above")
                : Set.of("position", "type", "world", "building_file_name", "amount");
        return fields.keySet().equals(expected) && pos.toShortString().equals(fields.get("position"))
                && (type + "_control_box").equals(fields.get("type"))
                && "unknown".equals(fields.get("building_file_name"))
                && "0.00元".equals(fields.get(home ? "rent" : "amount"))
                && (!home || ("unknown".equals(fields.get("building_name"))
                && "true".equals(fields.get("home_teleport_to_above"))));
    }

    private static UUID warehouseId(String id) {
        return UUID.nameUUIDFromBytes(("simukraft:new-city:" + id).getBytes(StandardCharsets.UTF_8));
    }

    private static void feedback(CommandSourceStack source, String message) {
        source.sendSuccess(() -> Component.literal(message), false);
    }
}
