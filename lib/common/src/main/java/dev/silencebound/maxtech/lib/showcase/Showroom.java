package dev.silencebound.maxtech.lib.showcase;

import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.api.showcase.CameraSpot;
import dev.silencebound.maxtech.lib.api.showcase.FloorColor;
import dev.silencebound.maxtech.lib.api.showcase.PadTemplate;
import dev.silencebound.maxtech.lib.api.showcase.ShowcaseArea;
import dev.silencebound.maxtech.lib.api.showcase.ShowcaseStation;
import dev.silencebound.maxtech.lib.api.showcase.Showcases;
import dev.silencebound.maxtech.lib.save.LegacySavedData;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The showroom: its dimension, the hall in it (hub, rows, pads) and moving players in and out. The hall is laid lazily:
 * the hub on the first visit, a row when its first station is assigned, a station's build on its first visit or when
 * its version changed. Everything here runs on the server thread and checks no permissions; {@link ShowcaseServer} does
 * that.
 */
public final class Showroom {
    /** The showroom dimension, a flat void ({@code data/maxtech_lib/dimension/showroom.json}). */
    public static final ResourceKey<Level> KEY = ResourceKey.create(Registries.DIMENSION, MaxtechLib.id("showroom"));
    /** The height of the hall's floor top. */
    public static final int FLOOR_Y = 64;
    /** The hall's origin in the showroom: the hub's centre on top of the floor. */
    private static final BlockPos ORIGIN = new BlockPos(0, FLOOR_Y, 0);
    private static final BlockState WALKWAY = Blocks.STONE_BRICKS.defaultBlockState();
    private static final BlockState HUB_FLOOR = Blocks.POLISHED_ANDESITE.defaultBlockState();
    private static final BlockState HUB_EDGE = Blocks.CHISELED_STONE_BRICKS.defaultBlockState();
    private static final BlockState BACK_PAD = Blocks.CRYING_OBSIDIAN.defaultBlockState();

    /** The hall's level and the offset its layout ({@link HallLayout}) counts from. */
    public record Hall(ServerLevel level, BlockPos origin) {
        public HallData data() {
            return LegacySavedData.computeIfAbsent(level, HallData.TYPE);
        }

        /** The north-west corner on top of the floor of the pad in {@code slot}. */
        BlockPos pad(HallData.Slot slot) {
            return origin.offset(HallLayout.pad(slot.side(), slot.row(), slot.column()));
        }

        /** The pad of {@code station}, if it has one. */
        public Optional<BlockPos> pad(ResourceLocation station) {
            return data().slot(station).map(this::pad);
        }

        /** The station whose pad holds {@code pos}, if any. */
        public Optional<ResourceLocation> stationAt(BlockPos pos) {
            for (Map.Entry<ResourceLocation, HallData.Slot> entry : data().slots().entrySet()) {
                BlockPos pad = pad(entry.getValue());
                int x = pos.getX() - pad.getX();
                int z = pos.getZ() - pad.getZ();
                if (x >= 0 && x < PadTemplate.SIZE && z >= 0 && z < PadTemplate.SIZE) {
                    return Optional.of(entry.getKey());
                }
            }
            return Optional.empty();
        }

        /** Whether {@code pos} holds a row's header sign, which stands on the walkway. */
        boolean isHeader(BlockPos pos) {
            for (HallData.Row row : data().rows()) {
                if (origin.offset(HallLayout.header(row.side(), row.index())).equals(pos)) {
                    return true;
                }
            }
            return false;
        }

        boolean contains(ServerPlayer player) {
            return player.level().dimension().equals(level.dimension());
        }
    }

    private Showroom() {
    }

    /** The hall of {@code server}: in the showroom, or in the GameTests' stand-in while the showroom is missing. */
    public static Optional<Hall> hall(MinecraftServer server) {
        ServerLevel showroom = server.getLevel(KEY);
        if (showroom != null) {
            return Optional.of(new Hall(showroom, ORIGIN));
        }
        ShowcaseEnvironment.StandIn standIn = ShowcaseEnvironment.standIn();
        if (standIn != null) {
            ServerLevel level = server.getLevel(standIn.dimension());
            if (level != null) {
                return Optional.of(new Hall(level, standIn.origin()));
            }
        }
        return Optional.empty();
    }

    /** Lays the hub and every row and pad not laid yet; cheap when nothing is new. */
    public static void ensure(Hall hall) {
        HallData data = hall.data();
        if (!data.hub()) {
            layHub(hall);
            data.hubLaid();
        }
        data.assign(Showcases.stations());
        for (HallData.Row row : List.copyOf(data.rows())) {
            if (!row.laid()) {
                layRow(hall, data, row);
                data.rowLaid(row);
            }
        }
    }

    private static void layHub(Hall hall) {
        ServerLevel level = hall.level();
        BlockPos o = hall.origin();
        int reach = HallLayout.HUB + PadTemplate.WALKWAY;
        for (int x = HallLayout.floorWest(); x <= HallLayout.floorEast(); x++) {
            for (int z = -reach; z <= reach; z++) {
                boolean hub = Math.abs(x) <= HallLayout.HUB && Math.abs(z) <= HallLayout.HUB;
                boolean edge = hub && (Math.abs(x) == HallLayout.HUB || Math.abs(z) == HallLayout.HUB);
                BlockState state = !hub ? WALKWAY : edge ? HUB_EDGE : HUB_FLOOR;
                if (hub && HallLayout.onBackPad(x, z)) {
                    state = BACK_PAD;
                }
                level.setBlock(o.offset(x, -1, z), state, Block.UPDATE_CLIENTS);
            }
        }
        Pads.post(level, o.offset(HallLayout.LECTERN));
        Pads.sign(level, o.offset(HallLayout.MENU_SIGN), Component.translatable(ShowcaseTexts.SIGN_MENU),
                Component.translatable(ShowcaseTexts.SIGN_MENU_HINT));
        Pads.sign(level, o.offset(HallLayout.BACK_SIGN), Component.translatable(ShowcaseTexts.SIGN_BACK),
                Component.translatable(ShowcaseTexts.SIGN_BACK_HINT));
    }

    /**
     * Lays a row's walkway floor (around and between the pads; a free pad's square stays walkway), its header sign, and
     * the pads of its stations that are not built: floor, sign and post, or for a station whose mods are missing, the
     * floor and a sign saying so.
     */
    private static void layRow(Hall hall, HallData data, HallData.Row row) {
        ServerLevel level = hall.level();
        BlockPos o = hall.origin();
        int z0 = HallLayout.rowZ(row.side(), row.index());
        for (int x = HallLayout.floorWest(); x <= HallLayout.floorEast(); x++) {
            for (int z = z0 - PadTemplate.WALKWAY; z < z0 + PadTemplate.SIZE; z++) {
                int column = Math.floorDiv(x - HallLayout.ROW_X, HallLayout.STEP);
                int inColumn = x - HallLayout.ROW_X - column * HallLayout.STEP;
                boolean onPad = z >= z0 && column >= 0 && column < row.used() && inColumn < PadTemplate.SIZE;
                if (!onPad) {
                    level.setBlock(o.offset(x, -1, z), WALKWAY, Block.UPDATE_CLIENTS);
                }
            }
        }
        Optional<ShowcaseArea> area = HallData.area(row);
        Pads.sign(level, o.offset(HallLayout.header(row.side(), row.index())),
                area.map(ShowcaseArea::title).orElse(Component.literal(row.area().toString())),
                Component.literal(ShowcaseEnvironment.name(row.area().getNamespace())));
        for (Map.Entry<ResourceLocation, HallData.Slot> entry : data.slots().entrySet()) {
            HallData.Slot slot = entry.getValue();
            if (slot.side() != row.side() || slot.row() != row.index() || data.builtVersion(entry.getKey()) > 0) {
                continue;
            }
            BlockPos pad = hall.pad(slot);
            FloorColor color = area.map(ShowcaseArea::color).orElse(FloorColor.GREY);
            Optional<ShowcaseStation> station = Showcases.station(entry.getKey());
            Pads.clear(level, pad, hall::isHeader);
            Pads.floor(level, pad, color);
            if (station.isPresent() && Showcases.available(station.get())) {
                Pads.dress(level, pad, station.get(), List.of());
            } else {
                Component title = station.map(ShowcaseStation::title)
                        .orElse(Component.literal(entry.getKey().toString()));
                String mods = station.map(s -> String.join(", ", s.requiredMods())).orElse("?");
                Pads.sign(level, pad.offset(PadTemplate.SIGN_X, 0, 0), title,
                        Component.translatable(ShowcaseTexts.SIGN_MISSING, mods));
            }
        }
    }

    /** What building a station gave: its pad, and the error that stopped the build script, if any. */
    public record Built(Pads.Pad pad, @Nullable RuntimeException error) {
    }

    /**
     * Clears the station's pad and builds it anew for {@code player} (null for none): floor, sign, post, then the
     * station's script; records the version and markers. The hall must be laid ({@link #ensure}).
     */
    public static Built build(Hall hall, ShowcaseStation station, @Nullable ServerPlayer player) {
        HallData data = hall.data();
        BlockPos origin = hall.pad(station.id()).orElseThrow();
        ServerLevel level = hall.level();
        Pads.clear(level, origin, hall::isHeader);
        Pads.floor(level, origin, Showcases.area(station.area()).map(ShowcaseArea::color).orElse(FloorColor.GREY));
        Pads.Pad pad = new Pads.Pad(level, origin, station, player);
        Pads.dress(level, origin, station, List.of());
        RuntimeException error = null;
        try {
            station.build().build(pad);
        } catch (RuntimeException e) {
            error = e;
            pad.warn(String.valueOf(e.getMessage()));
        }
        data.built(station.id(), station.version(), pad.markers);
        return new Built(pad, error);
    }

    /** Builds the station if it is not built or was built at another version; empty if nothing was built. */
    public static Optional<Built> buildIfStale(Hall hall, ShowcaseStation station, @Nullable ServerPlayer player) {
        if (hall.data().builtVersion(station.id()) == station.version()) {
            return Optional.empty();
        }
        return Optional.of(build(hall, station, player));
    }

    /** Clears a station's pad back to an empty, dressed pad and forgets that it was built. */
    static void clearStation(Hall hall, ShowcaseStation station) {
        BlockPos origin = hall.pad(station.id()).orElseThrow();
        Pads.clear(hall.level(), origin, hall::isHeader);
        Pads.floor(hall.level(), origin,
                Showcases.area(station.area()).map(ShowcaseArea::color).orElse(FloorColor.GREY));
        Pads.dress(hall.level(), origin, station, List.of());
        hall.data().cleared(station.id());
    }

    /**
     * Moves {@code player} into the hall at the eye position and angles given; on entering from outside, remembers
     * where they came from. Lets a player who may fly fly, so camera spots in the air hold.
     */
    public static void teleport(Hall hall, ServerPlayer player, Vec3 feet, float yaw, float pitch) {
        if (!hall.contains(player)) {
            ShowcasePlayer.save(player,
                    ShowcasePlayer.of(player)
                            .withBack(Optional.of(new ShowcasePlayer.ReturnPoint(player.level().dimension(),
                                    player.position(), player.getYRot(), player.getXRot()))));
        }
        player.teleportTo(hall.level(), feet.x, feet.y, feet.z, yaw, pitch);
        if (player.getAbilities().mayfly && !player.getAbilities().flying) {
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
        }
    }

    /** Puts the player at the station's arrival spot: the pad's front centre, looking in. */
    static void toStation(Hall hall, ServerPlayer player, ShowcaseStation station) {
        BlockPos origin = hall.pad(station.id()).orElseThrow();
        teleport(hall, player,
                new Vec3(origin.getX() + PadTemplate.STAND_X, origin.getY(), origin.getZ() + PadTemplate.STAND_Z), 0,
                15);
    }

    /** Puts the player's eye at the station's camera spot {@code index}. */
    static void toCamera(Hall hall, ServerPlayer player, ShowcaseStation station, int index) {
        BlockPos origin = hall.pad(station.id()).orElseThrow();
        CameraSpot spot = station.cameras().get(index);
        teleport(hall, player, new Vec3(origin.getX() + spot.x(), origin.getY() + spot.y() - player.getEyeHeight(),
                origin.getZ() + spot.z()), spot.yaw(), spot.pitch());
    }

    /** Puts the player in the hub, facing the rows north of it. */
    static void toHub(Hall hall, ServerPlayer player) {
        BlockPos o = hall.origin();
        teleport(hall, player, new Vec3(o.getX() + 0.5, o.getY(), o.getZ() + 0.5), 180, 0);
    }

    /**
     * Takes the player back to where they entered the hall from, or to the world spawn if that dimension is gone. False
     * if they are not in the hall.
     */
    public static boolean leave(ServerPlayer player) {
        MinecraftServer server = player.server;
        Optional<Hall> hall = hall(server);
        if (hall.isEmpty() || !hall.get().contains(player)) {
            return false;
        }
        ShowcasePlayer data = ShowcasePlayer.of(player);
        ShowcasePlayer.ReturnPoint back = data.back().orElse(null);
        ServerLevel target = back == null ? null : server.getLevel(back.dimension());
        ShowcasePlayer.save(player, data.withBack(Optional.empty()));
        if (back == null || target == null || target.dimension().equals(hall.get().level().dimension())) {
            ServerLevel overworld = server.overworld();
            BlockPos spawn = overworld.getSharedSpawnPos();
            player.teleportTo(overworld, spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5, player.getYRot(), 0);
        } else {
            player.teleportTo(target, back.pos().x, back.pos().y, back.pos().z, back.yaw(), back.pitch());
        }
        return true;
    }

    /**
     * Sends players standing on the hub's teleport-back pad back to the world; every level's tick calls it, so it
     * returns at once outside the hall's dimension and allocates nothing until someone stands on the pad.
     */
    public static void checkBackPad(ServerLevel level) {
        if (level.getGameTime() % 10 != 0 || level.players().isEmpty()) {
            return;
        }
        BlockPos o;
        if (level.dimension().equals(KEY)) {
            o = ORIGIN;
        } else {
            ShowcaseEnvironment.StandIn standIn = ShowcaseEnvironment.standIn();
            if (standIn == null || !level.dimension().equals(standIn.dimension())
                    || level.getServer().getLevel(KEY) != null) {
                return;
            }
            o = standIn.origin();
        }
        List<ServerPlayer> leaving = null;
        for (ServerPlayer player : level.players()) {
            BlockPos feet = player.blockPosition();
            if (feet.getY() == o.getY() && player.onGround()
                    && HallLayout.onBackPad(feet.getX() - o.getX(), feet.getZ() - o.getZ())) {
                if (leaving == null) {
                    leaving = new ArrayList<>();
                }
                leaving.add(player);
            }
        }
        if (leaving != null) {
            for (ServerPlayer player : leaving) {
                leave(player);
            }
        }
    }

    /** Players in the hall other than {@code player}. */
    static int others(Hall hall, @Nullable ServerPlayer player) {
        int count = 0;
        for (ServerPlayer other : hall.level().players()) {
            if ((player == null || !other.getUUID().equals(player.getUUID())) && !other.isSpectator()) {
                count++;
            }
        }
        return count;
    }
}
