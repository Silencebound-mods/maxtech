package dev.silencebound.maxtech.farms.bench;

import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.farms.research.FarmsResearch;
import dev.silencebound.maxtech.farms.research.ResearchSetting;
import dev.silencebound.maxtech.farms.research.TabCounters;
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
 * {@link ResearchView}s, here of the bench owner's team, for both tabs: the research grid and the experiment.
 * <p>
 * Clicks arrive as container button ids, so vanilla checks the container, spectators and {@code stillValid} first:
 * {@link #START}, which only a member of the owner's team may press (anyone may look), {@link #CLEAR}, and Lib's
 * {@link ResearchAction}s: {@code REFRESH} asks for views, {@code OPTION} on a bench cell selects it (a bench cell
 * clicked in the grid), {@code SPEND_POINTS} buys a cell for the owner's team, again only for its members. The numbers
 * travel as data slots, which vanilla sends as shorts: the status, the run's progress in thousandths, the selected and
 * running cells' indices in the tree, the owner's team's Mobs and Minerals counters (Lib's view carries no progress for
 * Farms' milestone option), the research setting, whether the viewer is a member and the medium in the lab hub's tank.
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
    /** Data slots: the owner's team's Mobs cycles, low and high 15 bits (a short each on the wire). */
    public static final int DATA_CYCLES_LOW = 4;
    public static final int DATA_CYCLES_HIGH = 5;
    /** Data slot: the different mobs the owner's team cultured, at most {@link Short#MAX_VALUE}. */
    public static final int DATA_MOBS = 6;
    /** Data slot: the {@link ResearchSetting}: 0 tree, 1 milestones, 2 off. */
    public static final int DATA_SETTING = 7;
    /** Data slot: 1 when the viewer is on the owner's team, so may buy cells and press Start. */
    public static final int DATA_MEMBER = 8;
    /** Data slots: mB in the lab hub's tank, low and high 15 bits; 0 without a hub. */
    public static final int DATA_MEDIUM_LOW = 9;
    public static final int DATA_MEDIUM_HIGH = 10;
    /** Data slots: the owner's team's Minerals cycles, low and high 15 bits. */
    public static final int DATA_MINERAL_CYCLES_LOW = 11;
    public static final int DATA_MINERAL_CYCLES_HIGH = 12;
    /** Data slot: the different minerals the owner's team cultured, at most {@link Short#MAX_VALUE}. */
    public static final int DATA_MINERALS = 13;
    /** Data slots: the owner's team's Crops cycles, low and high 15 bits. */
    public static final int DATA_CROP_CYCLES_LOW = 14;
    public static final int DATA_CROP_CYCLES_HIGH = 15;
    /** Data slot: the different crops and saplings the owner's team cultured, at most {@link Short#MAX_VALUE}. */
    public static final int DATA_PLANTS = 16;
    /** Data slots: the owner's team's Animals cycles, low and high 15 bits. */
    public static final int DATA_ANIMAL_CYCLES_LOW = 17;
    public static final int DATA_ANIMAL_CYCLES_HIGH = 18;
    /** Data slot: the different animals the owner's team cultured, at most {@link Short#MAX_VALUE}. */
    public static final int DATA_ANIMALS = 19;
    private static final int DATA = 20;
    /** The button id that clears the selection. */
    public static final int CLEAR = -2;
    private static final int PIECE_BITS = 15;
    private static final int PIECE = (1 << PIECE_BITS) - 1;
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
    /** Whether the bench's and the player's slots show: the Experiment tab; client only. */
    private boolean slotsShown = true;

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
            addSlot(new TabSlot(slots, i, INPUT_X + i * 18, INPUT_Y));
        }
        addSlot(new SpecimenSlot(slots, ExperimentBenchBlockEntity.SPECIMEN, SPECIMEN_X, SPECIMEN_Y));
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 9; column++) {
                addSlot(new TabSlot(inventory, column + row * 9 + 9, INVENTORY_X + column * 18,
                        INVENTORY_Y + row * 18));
            }
        }
        for (int column = 0; column < 9; column++) {
            addSlot(new TabSlot(inventory, column, INVENTORY_X + column * 18, INVENTORY_Y + 3 * 18 + 4));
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

    /** The owner's team's successful cycles in the Mobs tab, as last synced. */
    public long cycles() {
        return (data.get(DATA_CYCLES_LOW) & PIECE) | (long) (data.get(DATA_CYCLES_HIGH) & PIECE) << PIECE_BITS;
    }

    /** The owner's team's successful cycles in the Minerals tab, as last synced. */
    public long mineralCycles() {
        return (data.get(DATA_MINERAL_CYCLES_LOW) & PIECE)
                | (long) (data.get(DATA_MINERAL_CYCLES_HIGH) & PIECE) << PIECE_BITS;
    }

    /** The different minerals the owner's team cultured, as last synced; a crystal seed counts as one. */
    public int minerals() {
        return data.get(DATA_MINERALS) & Short.MAX_VALUE;
    }

    /** The owner's team's successful cycles in the Crops tab, as last synced. */
    public long cropCycles() {
        return (data.get(DATA_CROP_CYCLES_LOW) & PIECE)
                | (long) (data.get(DATA_CROP_CYCLES_HIGH) & PIECE) << PIECE_BITS;
    }

    /** The different crops and saplings the owner's team cultured, as last synced. */
    public int plants() {
        return data.get(DATA_PLANTS) & Short.MAX_VALUE;
    }

    /** The owner's team's successful cycles in the Animals tab, as last synced. */
    public long animalCycles() {
        return (data.get(DATA_ANIMAL_CYCLES_LOW) & PIECE)
                | (long) (data.get(DATA_ANIMAL_CYCLES_HIGH) & PIECE) << PIECE_BITS;
    }

    /** The different animals the owner's team cultured, as last synced. */
    public int animals() {
        return data.get(DATA_ANIMALS) & Short.MAX_VALUE;
    }

    /** mB of medium in the lab hub's tank, as last synced; 0 without a hub. */
    public long medium() {
        return (data.get(DATA_MEDIUM_LOW) & PIECE) | (long) (data.get(DATA_MEDIUM_HIGH) & PIECE) << PIECE_BITS;
    }

    /** The different mobs the owner's team cultured, as last synced. */
    public int mobs() {
        return data.get(DATA_MOBS) & Short.MAX_VALUE;
    }

    /** The server's research setting, as last synced. */
    public ResearchSetting setting() {
        return switch (data.get(DATA_SETTING)) {
            case 1 -> ResearchSetting.MILESTONES;
            case 2 -> ResearchSetting.OFF;
            default -> ResearchSetting.TREE;
        };
    }

    /** Whether the viewer is on the owner's team. */
    public boolean member() {
        return data.get(DATA_MEMBER) != 0;
    }

    /** Shows or hides the slots (the Research tab hides them); the client's screen calls it. */
    public void showSlots(boolean shown) {
        slotsShown = shown;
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
        if (id == CLEAR) {
            return at.running().isEmpty() && at.selected().isPresent() && at.select(null);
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
        if (!(at.getLevel() instanceof ServerLevel server)) {
            return false;
        }
        List<ResearchTree.Entry> entries = Research.data(server.getServer(), FarmsResearch.TREE).index().entries();
        if (action.entry() >= entries.size()) {
            return false;
        }
        ResourceLocation entry = entries.get(action.entry()).id();
        return switch (action.kind()) {
            case OPTION -> at.select(entry);
            case SPEND_POINTS -> spend(clicker, at, server, entry);
            default -> false;
        };
    }

    /**
     * Buys cell {@code id} with the owner's team's points: only for a member of that team, and only with the whole tree
     * on (with milestones only a cell costs nothing, with research off everything is open). Lib checks that the cell is
     * available and the points suffice.
     */
    private boolean spend(Player clicker, ExperimentBenchBlockEntity at, ServerLevel server, ResourceLocation id) {
        UUID owner = at.owner().orElse(null);
        if (owner == null || FarmsResearch.setting() != ResearchSetting.TREE || !at.isMember(clicker.getUUID())) {
            return false;
        }
        ResearchState team = Research.team(server.getServer(), FarmsResearch.TREE, owner);
        if (Research.spendPoints(team, id) != Research.Result.DONE) {
            return false;
        }
        nextCheck = 0;
        return true;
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

    /** A slot shown only on the Experiment tab; the server never asks {@link Slot#isActive}. */
    private class TabSlot extends Slot {
        TabSlot(Container container, int slot, int x, int y) {
            super(container, slot, x, y);
        }

        @Override
        public boolean isActive() {
            return slotsShown;
        }
    }

    /** The specimen slot: specimens only, one at a time. */
    private final class SpecimenSlot extends TabSlot {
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
                case DATA_CYCLES_LOW -> (int) (cycles(TabCounters.MOBS) & PIECE);
                case DATA_CYCLES_HIGH -> (int) (cycles(TabCounters.MOBS) >>> PIECE_BITS & PIECE);
                case DATA_MOBS -> kinds(TabCounters.MOBS);
                case DATA_MINERAL_CYCLES_LOW -> (int) (cycles(TabCounters.MINERALS) & PIECE);
                case DATA_MINERAL_CYCLES_HIGH -> (int) (cycles(TabCounters.MINERALS) >>> PIECE_BITS & PIECE);
                case DATA_MINERALS -> kinds(TabCounters.MINERALS);
                case DATA_CROP_CYCLES_LOW -> (int) (cycles(TabCounters.CROPS) & PIECE);
                case DATA_CROP_CYCLES_HIGH -> (int) (cycles(TabCounters.CROPS) >>> PIECE_BITS & PIECE);
                case DATA_PLANTS -> kinds(TabCounters.CROPS);
                case DATA_ANIMAL_CYCLES_LOW -> (int) (cycles(TabCounters.ANIMALS) & PIECE);
                case DATA_ANIMAL_CYCLES_HIGH -> (int) (cycles(TabCounters.ANIMALS) >>> PIECE_BITS & PIECE);
                case DATA_ANIMALS -> kinds(TabCounters.ANIMALS);
                case DATA_SETTING -> switch (FarmsResearch.setting()) {
                    case TREE -> 0;
                    case MILESTONES -> 1;
                    case OFF -> 2;
                };
                case DATA_MEMBER -> bench.isMember(viewer) ? 1 : 0;
                case DATA_MEDIUM_LOW -> (int) (medium() & PIECE);
                case DATA_MEDIUM_HIGH -> (int) (medium() >>> PIECE_BITS & PIECE);
                default -> 0;
            };
        }

        /** The lab hub's medium, kept within the two 15-bit pieces. */
        private long medium() {
            LabHubBlockEntity hub = bench.labHub();
            return hub == null ? 0 : Math.clamp(hub.storage().tank().amount(), 0L, (1L << 30) - 1);
        }

        /** The owner's team's cycles in {@code tab}, kept within the two 15-bit pieces. */
        private long cycles(TabCounters tab) {
            ResearchState team = ownerTeam();
            return team == null ? 0 : Math.clamp(team.counter(tab.cyclesCounter()), 0L, (1L << 30) - 1);
        }

        /** The different kinds the owner's team cultured in {@code tab}, at most {@link Short#MAX_VALUE}. */
        private int kinds(TabCounters tab) {
            ResearchState team = ownerTeam();
            return team == null ? 0 : Math.min(team.seen(tab.culturedSet()).size(), Short.MAX_VALUE);
        }

        private @Nullable ResearchState ownerTeam() {
            UUID owner = bench.owner().orElse(null);
            if (owner == null || !(bench.getLevel() instanceof ServerLevel server)) {
                return null;
            }
            return Research.team(server.getServer(), FarmsResearch.TREE, owner);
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
