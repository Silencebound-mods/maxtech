package dev.silencebound.maxtech.farms.bench;

import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.farms.research.FarmsResearch;
import dev.silencebound.maxtech.lib.api.net.Payloads;
import dev.silencebound.maxtech.lib.api.research.Research;
import dev.silencebound.maxtech.lib.api.research.ResearchAction;
import dev.silencebound.maxtech.lib.api.research.ResearchState;
import dev.silencebound.maxtech.lib.api.research.ResearchTree;
import dev.silencebound.maxtech.lib.api.research.ResearchView;
import java.util.List;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The experiment bench's menu (FM3 menu A): the bench's input and specimen slots, the player's inventory, and the
 * synced state the screen draws. Farms' own menu rather than a Lib {@code MenuDefinition}, since Lib's menus have no
 * page tabs, plain buttons or entry text (owner 2026-12-05); like Storage's research terminal it takes Lib's
 * {@link ResearchView}s, here of the bench owner's team, so the screen knows which cells the team can run and item 4's
 * research grid can show the same view.
 * <p>
 * Clicks arrive as container button ids, so vanilla checks the container, spectators and {@code stillValid} first:
 * {@link #START}, which only a member of the owner's team may press (anyone may look), and Lib's
 * {@link ResearchAction}s: {@code REFRESH} asks for views, {@code OPTION} on a bench cell selects it (what a click on a
 * bench cell in the grid will do). The numbers travel as data slots, which vanilla sends as shorts: the status, the
 * run's progress in thousandths and the selected and running cells' indices in the tree.
 */
public final class ExperimentBenchMenu extends AbstractContainerMenu implements ResearchView.Receiver {
    /** The button id of Start. */
    public static final int START = -1;
    /** Data slot: the {@link BenchStatus} id. */
    public static final int DATA_STATUS = 0;
    /** Data slot: the run's progress in thousandths. */
    public static final int DATA_PROGRESS = 1;
    /** Data slot: the selected cell's index in the tree, or -1. */
    public static final int DATA_SELECTED = 2;
    /** Data slot: the running cell's index in the tree, or -1. */
    public static final int DATA_RUNNING = 3;
    private static final int DATA = 4;
    /** Where the input slots' items sit in the panel; the specimen slot below them, the inventory at the bottom. */
    public static final int INPUT_X = 8;
    public static final int INPUT_Y = 38;
    public static final int SPECIMEN_X = 8;
    public static final int SPECIMEN_Y = 72;
    public static final int INVENTORY_X = 38;
    public static final int INVENTORY_Y = 130;
    /** How often an open menu looks at its team's revision, as Lib's research menus. */
    private static final int CHECK_TICKS = 10;
    private static final int PLAYER_SLOTS = 36;

    private final ContainerData data;
    private final ContainerLevelAccess access;
    private final @Nullable ExperimentBenchBlockEntity bench;
    private final @Nullable ServerPlayer player;
    private @Nullable ResearchView view;
    private boolean requested;
    private @Nullable ResearchState sentTeam;
    private int sentRevision;
    private boolean sentOff;
    private long nextCheck;

    /** The client's menu. */
    public ExperimentBenchMenu(int containerId, Inventory inventory) {
        this(containerId, inventory, new SimpleContainer(ExperimentBenchBlockEntity.SLOTS),
                new SimpleContainerData(DATA), ContainerLevelAccess.NULL, null);
        data.set(DATA_SELECTED, -1);
        data.set(DATA_RUNNING, -1);
    }

    /** The server's menu of {@code bench}. */
    public ExperimentBenchMenu(int containerId, Inventory inventory, ExperimentBenchBlockEntity bench) {
        this(containerId, inventory, bench.slots(), new BenchData(bench, inventory.player.getUUID()),
                ContainerLevelAccess.create(bench.getLevel() == null ? inventory.player.level() : bench.getLevel(),
                        bench.getBlockPos()),
                bench);
    }

    private ExperimentBenchMenu(int containerId, Inventory inventory, Container slots, ContainerData data,
            ContainerLevelAccess access, @Nullable ExperimentBenchBlockEntity bench) {
        super(FarmsContent.EXPERIMENT_BENCH_MENU.get(), containerId);
        this.data = data;
        this.access = access;
        this.bench = bench;
        this.player = inventory.player instanceof ServerPlayer server ? server : null;
        for (int i = 0; i < ExperimentBenchBlockEntity.INPUTS; i++) {
            addSlot(new Slot(slots, i, INPUT_X + i * 18, INPUT_Y));
        }
        addSlot(new SpecimenSlot(slots, ExperimentBenchBlockEntity.SPECIMEN, SPECIMEN_X, SPECIMEN_Y));
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 9; column++) {
                addSlot(new Slot(inventory, column + row * 9 + 9, INVENTORY_X + column * 18, INVENTORY_Y + row * 18));
            }
        }
        for (int column = 0; column < 9; column++) {
            addSlot(new Slot(inventory, column, INVENTORY_X + column * 18, INVENTORY_Y + 3 * 18 + 4));
        }
        addDataSlots(data);
    }

    /** The bench's status. */
    public BenchStatus status() {
        return BenchStatus.of(data.get(DATA_STATUS));
    }

    /** The run's progress from 0 to 1. */
    public float progress() {
        return Math.clamp(data.get(DATA_PROGRESS) / 1000F, 0F, 1F);
    }

    /** The selected cell's index in the tree, or -1. */
    public int selectedIndex() {
        return data.get(DATA_SELECTED);
    }

    /** The running cell's index in the tree, or -1. */
    public int runningIndex() {
        return data.get(DATA_RUNNING);
    }

    /** The last view of the owner's team the server sent; null until the first arrives or for a bench nobody owns. */
    public @Nullable ResearchView view() {
        return view;
    }

    @Override
    public void accept(ResearchView received) {
        view = received;
    }

    @Override
    public boolean clickMenuButton(Player clicker, int id) {
        ExperimentBenchBlockEntity at = bench;
        if (at == null) {
            return false;
        }
        if (id == START) {
            return at.running().isEmpty() && at.start(clicker.getUUID()) == BenchStatus.RUNNING;
        }
        if (id < 0) {
            return false;
        }
        ResearchAction action = ResearchAction.decode(id);
        if (action.kind() == ResearchAction.Kind.REFRESH) {
            requested = true;
            sentTeam = null;
            nextCheck = 0;
            return true;
        }
        if (action.kind() != ResearchAction.Kind.OPTION || !(at.getLevel() instanceof ServerLevel server)) {
            return false;
        }
        List<ResearchTree.Entry> entries = Research.data(server.getServer(), FarmsResearch.TREE).index().entries();
        return action.entry() < entries.size() && at.select(entries.get(action.entry()).id());
    }

    @Override
    public void broadcastChanges() {
        super.broadcastChanges();
        ServerPlayer viewer = player;
        ExperimentBenchBlockEntity at = bench;
        if (!requested || viewer == null || at == null) {
            return;
        }
        long now = viewer.serverLevel().getGameTime();
        if (now < nextCheck) {
            return;
        }
        nextCheck = now + CHECK_TICKS;
        UUID owner = at.owner().orElse(null);
        if (owner == null) {
            sentTeam = null;
            return;
        }
        ResearchState team = Research.team(viewer.serverLevel().getServer(), FarmsResearch.TREE, owner);
        boolean off = !FarmsResearch.TREE.active();
        if (team != sentTeam || team.revision() != sentRevision || off != sentOff) {
            sentTeam = team;
            sentRevision = team.revision();
            sentOff = off;
            Payloads.sendToPlayer(viewer, ResearchView.of(team, containerId));
        }
    }

    @Override
    public ItemStack quickMoveStack(Player clicker, int index) {
        Slot slot = index >= 0 && index < this.slots.size() ? getSlot(index) : null;
        if (slot == null || !slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();
        int benchSlots = ExperimentBenchBlockEntity.SLOTS;
        if (index < benchSlots) {
            if (!moveItemStackTo(stack, benchSlots, benchSlots + PLAYER_SLOTS, true)) {
                return ItemStack.EMPTY;
            }
        } else {
            boolean moved = ExperimentBenchBlockEntity.isSpecimen(stack)
                    ? moveItemStackTo(stack, ExperimentBenchBlockEntity.SPECIMEN, benchSlots, false)
                    : moveItemStackTo(stack, 0, ExperimentBenchBlockEntity.INPUTS, false);
            if (!moved) {
                return ItemStack.EMPTY;
            }
        }
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return copy;
    }

    @Override
    public boolean stillValid(Player viewer) {
        return stillValid(access, viewer, FarmsContent.EXPERIMENT_BENCH.get());
    }

    /** The specimen slot: specimens only, one at a time. */
    private static final class SpecimenSlot extends Slot {
        SpecimenSlot(Container container, int slot, int x, int y) {
            super(container, slot, x, y);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return ExperimentBenchBlockEntity.isSpecimen(stack);
        }

        @Override
        public int getMaxStackSize() {
            return 1;
        }
    }

    /** The server's numbers, read from the bench whenever vanilla looks for changes. */
    private static final class BenchData implements ContainerData {
        private final ExperimentBenchBlockEntity bench;
        private final UUID viewer;

        BenchData(ExperimentBenchBlockEntity bench, UUID viewer) {
            this.bench = bench;
            this.viewer = viewer;
        }

        @Override
        public int get(int index) {
            return switch (index) {
                case DATA_STATUS -> bench.status(viewer).id();
                case DATA_PROGRESS ->
                    bench.progressTotal() <= 0 ? 0 : (int) ((long) bench.progress() * 1000 / bench.progressTotal());
                case DATA_SELECTED -> indexOf(bench.selected().orElse(null));
                case DATA_RUNNING -> indexOf(bench.running().orElse(null));
                default -> 0;
            };
        }

        private int indexOf(@Nullable ResourceLocation id) {
            if (id == null || !(bench.getLevel() instanceof ServerLevel server)) {
                return -1;
            }
            return Research.data(server.getServer(), FarmsResearch.TREE).index().entry(id)
                    .map(ResearchTree.Entry::index).orElse(-1);
        }

        @Override
        public void set(int index, int value) {
        }

        @Override
        public int getCount() {
            return DATA;
        }
    }
}
