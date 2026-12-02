package dev.silencebound.maxtech.storage.terminal;

import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.lib.conduit.ConduitBlockEntity;
import dev.silencebound.maxtech.lib.highlight.Highlights;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.drive.DriveBlockEntity;
import dev.silencebound.maxtech.storage.network.NetworkDevice;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageProvider;
import dev.silencebound.maxtech.storage.registry.ModContent;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * The terminal's locate action (M7C item 4): finds which blocks of the network hold a key, with the cell slot for a
 * drive and the amount each holds, largest first, and sends them to the player's terminal as a result panel
 * ({@link LocatePayloads.Result}) while outlining those blocks through walls with the same highlight as the
 * controller's Locate button. Storage seen through a subnet controller is found in the subnet's own drives. Only
 * devices in loaded chunks are listed; nothing is ever loaded. Amounts are what the network's index was told, i.e.
 * committed amounts. A player's click, never per tick; server thread. Access checks are the caller's.
 */
public final class ItemLocator {
    /** Rows the panel lists at most; the rest are counted in one line. A bound on the packet, not a balance value. */
    public static final int MAX_ROWS = 10;
    /** Blocks outlined at most. A bound on the highlight packet, not a balance value. */
    public static final int MAX_OUTLINES = 64;
    /** Ticks the outlines stay, as long as the controller's Locate. */
    public static final int LOCATE_TICKS = 200;

    public static final String FOUND_KEY = key("found");
    public static final String NONE_KEY = key("none");
    public static final String LINE_KEY = key("line");
    public static final String CELL_LINE_KEY = key("cell_line");
    public static final String LABELLED_KEY = key("labelled");
    public static final String MORE_KEY = key("more");
    public static final String STORAGE_KEY = key("storage");
    public static final String HINT_KEY = key("hint");

    static {
        ModContent.CONTENT.translation(FOUND_KEY, "%s: %s stored in %s places");
        ModContent.CONTENT.translation(NONE_KEY, "%s: not found in the network's storage");
        ModContent.CONTENT.translation(LINE_KEY, "%s at %s: %s");
        ModContent.CONTENT.translation(CELL_LINE_KEY, "%s at %s, cell %s: %s");
        ModContent.CONTENT.translation(LABELLED_KEY, "%s \"%s\"");
        ModContent.CONTENT.translation(MORE_KEY, "and %s more places");
        ModContent.CONTENT.translation(STORAGE_KEY, "Storage");
        ModContent.CONTENT.translation(HINT_KEY, "Click a place to outline only it, the title for all");
    }

    /** One block holding the key: its position, the drive slot (-1 for none) and the amount. */
    public record Place(BlockPos pos, int slot, long amount, Component name) {
    }

    private ItemLocator() {
    }

    /** Loads the class so its lang keys are queued, and registers the payload; during mod construction. */
    static void init() {
        LocatePayloads.init();
    }

    /**
     * Every place of {@code network} that holds {@code key}, largest amount first; empty when none does and for energy
     * and unknown resources. A device whose chunk is not loaded is left out.
     */
    public static List<Place> places(NetworkState network, StoredKey<?> key) {
        List<Place> places = new ArrayList<>();
        if (!StorageKeys.storable(key)) {
            return places;
        }
        network.forEachHolder(key, (owner, device, provider, amount) -> {
            if (loaded(device)) {
                places.add(new Place(BlockPos.of(device.blockPos()), slot(device, provider), amount, name(device)));
            }
        });
        places.sort(Comparator.comparingLong(Place::amount).reversed());
        return places;
    }

    /**
     * Whether the device is in a loaded chunk; a device that is no block entity cannot be told and counts as loaded.
     */
    public static boolean loaded(NetworkDevice device) {
        if (!(device instanceof BlockEntity entity)) {
            return true;
        }
        Level level = entity.getLevel();
        return !entity.isRemoved() && level != null
                && ConduitBlockEntity.isChunkPresent(level, entity.getBlockPos().getX(), entity.getBlockPos().getZ());
    }

    /** The panel's data for {@code places}, largest first: a total, the biggest rows and the blocks to outline. */
    public static LocatePayloads.Result result(int containerId, List<Place> places, Component keyName) {
        long total = 0;
        for (Place place : places) {
            total += place.amount();
        }
        List<LocatePayloads.Row> rows = new ArrayList<>();
        List<BlockPos> outlines = new ArrayList<>();
        for (int i = 0; i < places.size() && i < MAX_OUTLINES; i++) {
            Place place = places.get(i);
            outlines.add(place.pos());
            if (i < MAX_ROWS) {
                rows.add(new LocatePayloads.Row(place.pos(), place.slot(), place.amount(), place.name()));
            }
        }
        return new LocatePayloads.Result(containerId, keyName, total, places.size(), rows, outlines);
    }

    /**
     * Answers {@code player}'s locate of {@code key} in {@code network}: sends the result panel's data and outlines the
     * blocks; returns how many places hold it.
     */
    public static int locate(ServerPlayer player, NetworkState network, StoredKey<?> key, Component keyName,
            int containerId) {
        List<Place> places = places(network, key);
        LocatePayloads.Result result = result(containerId, places, keyName);
        // A player with no connection (a GameTest's) cannot receive the packet.
        if (player.connection != null) {
            Platform.get().network().sendToPlayer(player, result);
        }
        if (!result.outlines().isEmpty()) {
            Highlights.locate(player, LOCATE_TICKS, result.outlines().toArray(new BlockPos[0]));
        }
        return places.size();
    }

    /** The panel's title line: the total and the place count, or that the entry is nowhere. */
    public static Component title(LocatePayloads.Result result) {
        return result.places() == 0
                ? Component.translatable(NONE_KEY, result.keyName())
                : Component.translatable(FOUND_KEY, result.keyName(), AmountFormat.full(result.total()),
                        result.places());
    }

    /** One row of the panel: the block's name, where it is, the cell for a drive and the amount. */
    public static Component line(LocatePayloads.Row row) {
        String at = row.pos().getX() + ", " + row.pos().getY() + ", " + row.pos().getZ();
        return row.slot() >= 0
                ? Component.translatable(CELL_LINE_KEY, row.name(), at, row.slot() + 1, AmountFormat.full(row.amount()))
                : Component.translatable(LINE_KEY, row.name(), at, AmountFormat.full(row.amount()));
    }

    /** The drive slot {@code provider} is mounted in; -1 for a provider that is no drive's cell. */
    @SuppressWarnings("ReferenceEquality") // a mounted cell is one object
    private static int slot(NetworkDevice device, StorageProvider provider) {
        if (device instanceof DriveBlockEntity drive) {
            for (int slot = 0; slot < DriveBlockEntity.SLOTS; slot++) {
                if (drive.cell(slot) == provider) {
                    return slot;
                }
            }
        }
        return -1;
    }

    /** The device's block name, read from its block entity (never from the level, which could load a chunk). */
    private static Component name(NetworkDevice device) {
        MutableComponent name = device instanceof BlockEntity entity
                ? entity.getBlockState().getBlock().getName()
                : Component.translatable(STORAGE_KEY);
        return device.label().isEmpty() ? name : Component.translatable(LABELLED_KEY, name, device.label().text());
    }

    private static String key(String name) {
        return "message." + MaxtechStorage.MOD_ID + ".locate." + name;
    }
}
