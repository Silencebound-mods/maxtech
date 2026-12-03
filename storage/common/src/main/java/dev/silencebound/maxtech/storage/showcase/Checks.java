package dev.silencebound.maxtech.storage.showcase;

import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.showcase.PadZone;
import dev.silencebound.maxtech.lib.api.showcase.StationPad;
import dev.silencebound.maxtech.lib.api.showcase.StepCheck;
import dev.silencebound.maxtech.lib.api.showcase.StepResult;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.api.StorageNetwork;
import dev.silencebound.maxtech.storage.cell.CellInventory;
import dev.silencebound.maxtech.storage.drive.DriveBlockEntity;
import dev.silencebound.maxtech.storage.network.NetworkNotices;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageNetworks;
import dev.silencebound.maxtech.storage.terminal.ResourceDescriptions;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jspecify.annotations.Nullable;

/**
 * The smoke-test checks Storage's stations share. A check waits until what it looks for happens and fails with what it
 * found instead after {@link #PATIENCE} ticks, a little before Lib's own timeout, so the result names the problem.
 * Positions come from the pad, the way the build placed them. Server thread.
 */
final class Checks {
    /** Ticks a check waits before it fails with its own reason. */
    static final int PATIENCE = StepCheck.TIMEOUT_TICKS - 10;
    private static final String KEY = "showcase." + MaxtechStorage.MOD_ID + ".fail.";
    static final String OFFLINE = KEY + "offline";
    static final String AT_LEAST = KEY + "at_least";
    static final String BELOW = KEY + "below";
    static final String NOT_EMPTY = KEY + "not_empty";
    static final String MISSING_ITEM = KEY + "missing_item";
    static final String DARK = KEY + "dark";
    static final String NO_RESOURCE = KEY + "no_resource";

    private Checks() {
    }

    /** The English failure reasons, for the language provider. */
    static void translations() {
        StorageShowcase.english(OFFLINE, "Expected the network online and powered; it is %s");
        StorageShowcase.english(AT_LEAST, "Expected at least %s %s in the network, found %s");
        StorageShowcase.english(BELOW, "Expected less than %s %s in the network, found %s");
        StorageShowcase.english(NOT_EMPTY, "Expected the container at pad %s to empty, it still holds items");
        StorageShowcase.english(MISSING_ITEM, "Expected %s in the container at pad %s, found none");
        StorageShowcase.english(DARK, "Expected the lamp at pad %s to light");
        StorageShowcase.english(NO_RESOURCE, "Expected %s to exist; its mod does not register it");
    }

    /**
     * Where a check looks: a zone position on the pad, as the build placed it.
     *
     * @param zone
     *            the zone
     * @param dx
     *            zone-relative x
     * @param dy
     *            zone-relative y
     * @param dz
     *            zone-relative z
     */
    record At(PadZone zone, int dx, int dy, int dz) {
        BlockPos apply(StationPad pad) {
            return pad.pos(zone, dx, dy, dz);
        }
    }

    /** The standard network's controller ({@link Kit#network()}). */
    static final At HUB = new At(PadZone.MACHINERY, Kit.HUB_DX, 0, Kit.MACHINE_DZ);

    /** Passes once {@code done} holds; fails with {@code why} after {@link #PATIENCE} ticks. */
    static StepResult until(int ticks, boolean done, Supplier<Component> why) {
        if (done) {
            return StepResult.pass();
        }
        return ticks >= PATIENCE ? StepResult.fail(why.get()) : StepResult.waiting();
    }

    /** Does {@code action} on the first tick, then runs {@code then} from the next tick on. */
    static StepCheck act(Consumer<StationPad> action, StepCheck then) {
        return (pad, ticks) -> {
            if (ticks == 0) {
                action.accept(pad);
                return StepResult.waiting();
            }
            return then.check(pad, ticks - 1);
        };
    }

    static @Nullable NetworkState network(StationPad pad, At at) {
        return StorageNetworks.network(pad.level(), StorageNetworks.ID, at.apply(pad));
    }

    static long count(StationPad pad, At at, StoredKey<?> key) {
        NetworkState network = network(pad, at);
        return network == null ? 0 : network.contents().amount(key);
    }

    /** The network at {@code at} is online and powered. */
    static StepCheck online(At at) {
        return (pad, ticks) -> {
            NetworkState network = network(pad, at);
            boolean up = network != null && network.isPowered() && network.status() == StorageNetwork.Status.ONLINE;
            return until(ticks, up,
                    () -> Component.translatable(OFFLINE,
                            network == null
                                    ? "missing"
                                    : network.status().name().toLowerCase(java.util.Locale.ROOT)
                                            + (network.isPowered() ? "" : ", unpowered")));
        };
    }

    static StepCheck online() {
        return online(HUB);
    }

    /** The network at {@code at} holds at least {@code amount} of {@code key}. */
    static StepCheck atLeast(At at, StoredKey<?> key, long amount) {
        return (pad, ticks) -> {
            long count = count(pad, at, key);
            return until(ticks, count >= amount, () -> Component.translatable(AT_LEAST, amount, name(key), count));
        };
    }

    static StepCheck atLeast(StoredKey<?> key, long amount) {
        return atLeast(HUB, key, amount);
    }

    /** The network at {@code at} holds less than {@code amount} of {@code key}. */
    static StepCheck below(At at, StoredKey<?> key, long amount) {
        return (pad, ticks) -> {
            long count = count(pad, at, key);
            return until(ticks, count < amount, () -> Component.translatable(BELOW, amount, name(key), count));
        };
    }

    /** The container at {@code at} is empty. */
    static StepCheck emptied(At at) {
        return (pad, ticks) -> {
            BlockPos pos = at.apply(pad);
            boolean empty = pad.level().getBlockEntity(pos) instanceof Container container && container.isEmpty();
            return until(ticks, empty, () -> Component.translatable(NOT_EMPTY, local(pad, pos)));
        };
    }

    /** The container at {@code at} holds some {@code item}. */
    static StepCheck holds(At at, Supplier<Item> wanted) {
        return (pad, ticks) -> {
            Item item = wanted.get();
            BlockPos pos = at.apply(pad);
            boolean has = pad.level().getBlockEntity(pos) instanceof Container container
                    && container.countItem(item) > 0;
            return until(ticks, has,
                    () -> Component.translatable(MISSING_ITEM, item.getDescription(), local(pad, pos)));
        };
    }

    /** A key's name for the reasons: an item's or fluid's name, else what the terminal shows. */
    static Component name(StoredKey<?> key) {
        if (key.key() instanceof ItemKey item) {
            return item.item().getDescription();
        }
        if (key.key() instanceof FluidKey fluid) {
            return Component.literal(BuiltInRegistries.FLUID.getKey(fluid.fluid()).toString());
        }
        return ResourceDescriptions.name(key);
    }

    /** The lamp at {@code at} is lit. */
    static StepCheck lit(At at) {
        return (pad, ticks) -> {
            BlockPos pos = at.apply(pad);
            return until(ticks, lit(pad.level().getBlockState(pos)),
                    () -> Component.translatable(DARK, local(pad, pos)));
        };
    }

    static boolean lit(BlockState state) {
        return state.hasProperty(BlockStateProperties.LIT) && state.getValue(BlockStateProperties.LIT);
    }

    /** Passes once {@code done} holds, else fails with {@code why} after {@link #PATIENCE} ticks. */
    static StepCheck when(Function<StationPad, Boolean> done, Function<StationPad, Component> why) {
        return (pad, ticks) -> until(ticks, done.apply(pad), () -> why.apply(pad));
    }

    /** Whether the network at {@code at} shows a notice reading {@code text}. */
    static boolean noticed(StationPad pad, At at, String text) {
        NetworkState network = network(pad, at);
        if (network == null) {
            return false;
        }
        for (NetworkNotices.Notice notice : network.displayNotices().lines()) {
            if (notice.text().equals(text)) {
                return true;
            }
        }
        return false;
    }

    /** Whether a cell mounted in {@code drive} stores anything. */
    static boolean stores(DriveBlockEntity drive) {
        for (int slot = 0; slot < DriveBlockEntity.SLOTS; slot++) {
            CellInventory cell = drive.cell(slot);
            if (cell != null && cell.kinds() > 0) {
                return true;
            }
        }
        return false;
    }

    /** A position as the reasons show it: pad-local x, y, z. */
    static String local(StationPad pad, BlockPos pos) {
        return pos.subtract(pad.origin()).toShortString();
    }
}
