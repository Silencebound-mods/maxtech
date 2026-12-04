package dev.silencebound.maxtech.storage.hologram;

import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuCoreBlockEntity;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuMenu;
import dev.silencebound.maxtech.storage.display.DisplaySourceKind;
import dev.silencebound.maxtech.storage.display.ScreenRows;
import dev.silencebound.maxtech.storage.display.crafting.CpuFeed;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.terminal.TerminalContent;
import dev.silencebound.maxtech.storage.terminal.TerminalMenu;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Clicking a projected panel (owner 2026-12-03: click to open what it shows or toggle a value, no typing). The client
 * names only the lead projector whose panel it clicked; the server finds the spot itself from the player's eye and look
 * ({@link ProjectorGeometry}), within reach and in sight (no block between the eye and the spot), at most one click per
 * player every {@link #MIN_TICKS} ticks, and only on a lit panel no rule hid. What the click does follows the display
 * source: a storage source (item and tag counts, top items, bytes, kinds) opens a terminal on the projector's network,
 * a crafting source opens a CPU's view (the clicked one's for the CPU list), and another list (tasks, alarms,
 * materials) takes the row click as a display wall does; a button panel ({@link ProjectionStyle#BUTTON}) fires logic
 * rules' Hologram clicked instead. Every one of them checks the player's access on the network; nothing is typed.
 * Server thread.
 */
public final class ProjectorClicks {
    /** Fewest ticks between two clicks of one player. */
    static final int MIN_TICKS = 4;
    /** Reach beyond the player's block reach, as for clicking a display wall's rows. */
    private static final double REACH_BUFFER = 1.0;
    /** Players remembered for the rate limit before the stale ones are dropped. */
    private static final int PRUNE_AT = 64;

    /** What a click did; for tests. */
    public enum Result {
        TERMINAL, CPU, ROW, PRESSED, NOTHING, DENIED, MISSED
    }

    /** Client to server: a click on the panel of the lead projector at {@code pos}. */
    public record Click(BlockPos pos) implements CustomPacketPayload {
        public static final Type<Click> TYPE = new Type<>(MaxtechStorage.id("hologram_click"));
        public static final StreamCodec<FriendlyByteBuf, Click> STREAM_CODEC = BlockPos.STREAM_CODEC
                .map(Click::new, Click::pos).cast();

        @Override
        public Type<Click> type() {
            return TYPE;
        }
    }

    private static final Object2LongOpenHashMap<UUID> LAST_CLICK = new Object2LongOpenHashMap<>();
    private static final ProjectorGeometry GEOMETRY = new ProjectorGeometry();
    private static final float[] HIT = new float[2];

    static {
        LAST_CLICK.defaultReturnValue(Long.MIN_VALUE);
    }

    private ProjectorClicks() {
    }

    /** Registers the click payload; during mod construction. */
    static void register() {
        Platform.get().network().registerToServer(MaxtechStorage.MOD_ID, Click.TYPE, Click.STREAM_CODEC,
                ProjectorClicks::handle);
        Platform.get().lifecycle().onServerStopped(server -> LAST_CLICK.clear());
    }

    private static void handle(Click click, Player player) {
        if (player instanceof ServerPlayer serverPlayer) {
            click(serverPlayer, click.pos());
        }
    }

    /** Sends a click on the panel of the lead projector at {@code pos}; client side. */
    public static void send(BlockPos pos) {
        Platform.get().network().sendToServer(new Click(pos));
    }

    /** Handles {@code player}'s click on the panel of the lead projector at {@code pos}. */
    public static Result click(ServerPlayer player, BlockPos pos) {
        return act(player, pos, true);
    }

    /**
     * What {@code player}'s click on the panel at {@code pos} would do, with every check of {@link #click} (the rate
     * limit too) but without opening a screen or clicking a row; for GameTests, whose players cannot open screens.
     */
    public static Result check(ServerPlayer player, BlockPos pos) {
        return act(player, pos, false);
    }

    private static Result act(ServerPlayer player, BlockPos pos, boolean perform) {
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();
        long last = LAST_CLICK.getLong(player.getUUID());
        if (last != Long.MIN_VALUE && now - last < MIN_TICKS && now >= last) {
            return Result.NOTHING;
        }
        if (LAST_CLICK.size() >= PRUNE_AT) {
            prune(now);
        }
        LAST_CLICK.put(player.getUUID(), now);
        if (!level.isLoaded(pos) || !(level.getBlockEntity(pos) instanceof HologramProjectorBlockEntity projector)
                || !projector.isLead() || !projector.shown()) {
            return Result.MISSED;
        }
        ProjectorSettings settings = projector.projector();
        GEOMETRY.set(pos, projector.facing(), projector.groupColumns(), projector.groupRows(), settings);
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1.0F);
        double distance = GEOMETRY.hit(eye.x, eye.y, eye.z, look.x, look.y, look.z, HIT);
        if (distance < 0 || distance > player.blockInteractionRange() + REACH_BUFFER
                || blocked(player, eye, eye.add(look.scale(distance)))) {
            return Result.MISSED;
        }
        if (settings.style() == ProjectionStyle.BUTTON) {
            return press(player, projector, perform);
        }
        DisplaySourceKind source = projector.settings().source();
        if (crafting(source)) {
            return openCpu(player, level, projector, perform,
                    source == DisplaySourceKind.CRAFTING_CPUS && settings.style() == ProjectionStyle.PANEL
                            ? ScreenRows.rowAt(settings.width(), settings.height(), 0, HIT[1])
                            : 0,
                    pos);
        }
        if (source.rows()) {
            if (settings.style() != ProjectionStyle.PANEL) {
                return Result.NOTHING;
            }
            int row = ScreenRows.rowAt(settings.width(), settings.height(), 0, HIT[1]);
            return row >= 0 && (!perform || projector.worker().clickRow(player, row)) ? Result.ROW : Result.NOTHING;
        }
        if (storage(source)) {
            if (projector.network() == null || !projector.terminal().canAccess(player)) {
                if (perform) {
                    player.displayClientMessage(Component.translatable(TerminalContent.DENIED_KEY), true);
                }
                return Result.DENIED;
            }
            if (perform) {
                TerminalMenu.open(player, projector.terminal(), pos, projector.getBlockState().getBlock().getName());
            }
            return Result.TERMINAL;
        }
        return Result.NOTHING;
    }

    /** Whether a click on a screen of {@code source} opens a terminal: the sources about what the network stores. */
    public static boolean storage(DisplaySourceKind source) {
        return switch (source) {
            case ITEM_COUNT, TAG_COUNT, TOP_ITEMS, BYTES_USED, BYTES_FREE, STORAGE_KINDS -> true;
            default -> false;
        };
    }

    private static boolean crafting(DisplaySourceKind source) {
        return switch (source) {
            case CRAFTING_STATUS, CRAFTING_BLOCKERS, CRAFTING_STEPS, CRAFTING_CPUS -> true;
            default -> false;
        };
    }

    /**
     * A click on a button panel: for a player with access to the projector's network (as for opening a CPU's view),
     * tells the network, whose logic rules' Hologram clicked fire; nothing opens. The player's level must reach the
     * projector's press level (default craft): a press starts rules that act with the owner's authority.
     */
    private static Result press(ServerPlayer player, HologramProjectorBlockEntity projector, boolean perform) {
        NetworkState network = projector.network();
        if (network == null) {
            return Result.NOTHING;
        }
        if (!network.canAccess(player)) {
            if (perform) {
                player.displayClientMessage(Component.translatable(TerminalContent.DENIED_KEY), true);
            }
            return Result.DENIED;
        }
        if (!network.accessLevel(player).atLeast(projector.projector().pressLevel())) {
            if (perform) {
                player.displayClientMessage(Component.translatable(ProjectorContent.PRESS_DENIED_KEY), true);
            }
            return Result.DENIED;
        }
        if (perform) {
            network.hologramClicked(projector);
        }
        return Result.PRESSED;
    }

    /** Whether a block stands between {@code eye} and the clicked spot {@code at} on the panel. */
    private static boolean blocked(ServerPlayer player, Vec3 eye, Vec3 at) {
        return player.serverLevel()
                .clip(new ClipContext(eye, at, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player))
                .getType() != HitResult.Type.MISS;
    }

    /** Drops the players whose last click no longer limits them. */
    private static void prune(long now) {
        ObjectIterator<Object2LongMap.Entry<UUID>> entries = LAST_CLICK.object2LongEntrySet().iterator();
        while (entries.hasNext()) {
            long last = entries.next().getLongValue();
            if (now - last >= MIN_TICKS || now < last) {
                entries.remove();
            }
        }
    }

    /**
     * Opens the view of the network's CPU at {@code row} of the CPU list (0 for other crafting sources), kept open
     * while the player stays near the projector at {@code opened}; a row past the list does nothing.
     */
    private static Result openCpu(ServerPlayer player, ServerLevel level, HologramProjectorBlockEntity projector,
            boolean perform, int row, BlockPos opened) {
        NetworkState network = projector.network();
        if (network == null) {
            return Result.NOTHING;
        }
        if (!network.canAccess(player)) {
            return Result.DENIED;
        }
        List<CpuCoreBlockEntity> cores = CpuFeed.cores(level, network);
        if (row < 0 || row >= cores.size()) {
            return Result.NOTHING;
        }
        CpuCoreBlockEntity core = cores.get(row);
        if (!perform) {
            return CpuMenu.mayOpen(player, core) ? Result.CPU : Result.DENIED;
        }
        return CpuMenu.use(player, core, core.getBlockState().getBlock().getName(), opened)
                ? Result.CPU
                : Result.DENIED;
    }
}
