package dev.silencebound.maxtech.farms.stall;

import dev.silencebound.maxtech.farms.animal.AnimalYield;
import dev.silencebound.maxtech.farms.animal.ToolCardItem;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.hub.HubHandlers;
import dev.silencebound.maxtech.farms.rack.PlotLamp;
import dev.silencebound.maxtech.farms.rack.RackController;
import dev.silencebound.maxtech.farms.rack.RackGates;
import dev.silencebound.maxtech.farms.rack.RackScan;
import dev.silencebound.maxtech.farms.research.FarmsGate;
import dev.silencebound.maxtech.farms.research.FarmsGates;
import dev.silencebound.maxtech.farms.vat.VatUpgrades;
import dev.silencebound.maxtech.lib.api.inventory.FluidTank;
import dev.silencebound.maxtech.lib.api.inventory.ItemSlots;
import dev.silencebound.maxtech.lib.api.research.Gate;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.save.SaveViews;
import dev.silencebound.maxtech.lib.api.upgrade.UpgradeSlots;
import dev.silencebound.maxtech.lib.shim.saving.ValueInput;
import dev.silencebound.maxtech.lib.shim.saving.ValueOutput;
// PLATFORM-LEAK: NeoForge's transfer types; Lib's handlers of its inventories are NeoForge handlers.
import dev.silencebound.maxtech.lib.shim.transfer.ResourceHandler;
// PLATFORM-LEAK: see above.
import dev.silencebound.maxtech.lib.shim.transfer.fluid.FluidResource;
// PLATFORM-LEAK: see above.
import dev.silencebound.maxtech.lib.shim.transfer.item.ItemResource;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.Fluid;
// PLATFORM-LEAK: AnimalYield hands fluid products over as NeoForge fluid stacks.
import net.neoforged.neoforge.fluids.FluidStack;
import org.jetbrains.annotations.VisibleForTesting;
import org.jspecify.annotations.Nullable;

/**
 * The stall row's controller (FM6 item 3a; form E5, owner 2026-12-10): one per row and the row's one lab tube
 * connection, on the rack code it shares with the soil rack ({@link RackController}). It holds what the row's stalls
 * share: four upgrade slots (speed and batch cards), five tool card slots (cards last forever, owner 2026-12-10), four
 * input slots for empty containers ({@link StallContent#CONTAINERS}: buckets, bottles, bowls) and two output tanks of
 * {@code animals.rowTankMb} each for the products that come out as fluid (milk, honey), one fluid per tank. It never
 * ticks.
 * <p>
 * A product with a container fills one empty from the input per item; without empties it goes into a tank holding its
 * fluid, else an empty one (fluid first, fill empties; a stew without a bowl is skipped). Fluid that does not fit waits
 * in the row's fluid overflow (saved with the row), never lost, and the row's stalls roll nothing until it is in the
 * tanks: draining a tank has the overflow go in on the next tick. Research is the Animals tab's ({@code animal_*}
 * gates; open until FM6 item 4 adds the cells): an unresearched upgrade card counts nothing, an unresearched tool card
 * makes nothing, an unresearched rate runs Normal, an animal of an unresearched medium tier idles its stall. The block
 * drops itself with its cards, empties, tank contents, overflow, rate and zones. Server thread only.
 */
public final class StallRowControllerBlockEntity extends RackController<StallBlockEntity>
        implements
            AnimalYield.Containers {
    /** Upgrade slots per row, as on a soil rack. */
    public static final int UPGRADES = 4;
    /** Tool card slots, one for each tool card kind. */
    public static final int CARDS = 5;
    /** Input slots for empty containers. */
    public static final int INPUTS = 4;
    public static final int CARD_FIRST = UPGRADES;
    public static final int INPUT_FIRST = CARD_FIRST + CARDS;
    public static final int SIZE = INPUT_FIRST + INPUTS;
    /** The output tanks. */
    public static final int TANKS = 2;
    /** The upgrade slots: speed and batch cards. */
    public static final UpgradeSlots.Spec UPGRADE_SLOTS = UpgradeSlots.spec(UPGRADES).accept(VatUpgrades.SPEED)
            .accept(VatUpgrades.BATCH).reloadsWith(FarmsServerConfig::generation).build();
    /** The slots' shape: upgrades, tool cards, empties. */
    public static final ItemSlots.Builder SHAPE = ItemSlots.builder(SIZE).input(0, UPGRADES, UPGRADE_SLOTS::accepts)
            .limit(0, UPGRADES, 1).input(CARD_FIRST, INPUT_FIRST, stack -> stack.getItem() instanceof ToolCardItem)
            .limit(CARD_FIRST, INPUT_FIRST, 1).input(INPUT_FIRST, SIZE, stack -> stack.is(StallContent.CONTAINERS));
    /** The Animals tab's gates. */
    private static final RackGates GATES = new RackGates(FarmsGates.ANIMAL_RATE_BOOST, FarmsGates.ANIMAL_RATE_AUTO,
            FarmsGates.ANIMAL_ENRICHED, FarmsGates.ANIMAL_ADVANCED, FarmsGates::ofAnimalCard);
    /** Default name of a new zone, before its number. */
    public static final String ZONE_NAME_KEY = "gui.maxtech_farms.stall_row.zone.default_name";
    private static final String STATUS_KEY = "gui.maxtech_farms.stall_row.status.";
    private static final String TANK = "tank_";
    private static final String OVERFLOW = "fluid_overflow";

    private final FluidTank[] tanks = new FluidTank[TANKS];
    private @Nullable ResourceHandler<FluidResource> fluidHandler;
    private @Nullable ResourceHandler<ItemResource> itemHandler;
    /** Fluid that did not fit the tanks; while it holds any, the row's stalls do not roll. */
    private final ObjectArrayList<FluidStack> overflow = new ObjectArrayList<>();
    /** One cycle's yield, reused by every stall of the row (the lab's pass rolls one stall at a time). */
    private final AnimalYield.Cycle cycle = new AnimalYield.Cycle();
    /** The researched tool cards in the card slots, kept by {@link #cards()}. */
    private final ReferenceOpenHashSet<Item> cards = new ReferenceOpenHashSet<>();
    private boolean cardsKnown;
    private final FarmsGate.@Nullable Cache[] toolGates = new FarmsGate.Cache[CARDS];
    private boolean toolGatesKnown;
    private int lockedTools;
    private boolean tickPending;

    public StallRowControllerBlockEntity(BlockPos pos, BlockState state) {
        super(StallContent.CONTROLLER_ENTITY.get(), pos, state, SHAPE, UPGRADE_SLOTS, UPGRADES, GATES, CARDS,
                StallBlockEntity::accepts);
        int capacity = FarmsServerConfig.animalsRowTankMb();
        for (int i = 0; i < TANKS; i++) {
            tanks[i] = FluidTank.create(capacity, this::tankChanged);
        }
    }

    // ---- the kind

    @Override
    protected RackScan.Cells cells(ServerLevel level) {
        return StallRows.cells(level);
    }

    @Override
    protected int maxPlots() {
        return FarmsServerConfig.animalsMaxStallsPerRow();
    }

    @Override
    protected int maxLayers() {
        return FarmsServerConfig.animalsMaxLayersPerRow();
    }

    @Override
    protected int maxAisle() {
        return FarmsServerConfig.animalsMaxAisleWidth();
    }

    /** The controller may stand in the mouth of the aisle, diagonal to the first stall of each row (E5). */
    @Override
    protected boolean joinsDiagonally() {
        return true;
    }

    @Override
    protected int maxZones() {
        return FarmsServerConfig.animalsMaxZonesPerRow();
    }

    @Override
    protected String zoneNameKey() {
        return ZONE_NAME_KEY;
    }

    @Override
    protected String statusKeyPrefix() {
        return STATUS_KEY;
    }

    @Override
    protected @Nullable StallBlockEntity asPlot(@Nullable BlockEntity entity) {
        return entity instanceof StallBlockEntity stall ? stall : null;
    }

    @Override
    protected void attach(StallBlockEntity plot, boolean joined) {
        plot.setRack(joined ? this : null);
    }

    @Override
    protected EnumProperty<PlotLamp> lampProperty() {
        return StallRowControllerBlock.LAMP;
    }

    // ---- cards and empties

    /** Puts one tool card of {@code stack} into a free card slot, unless the row holds that kind already. */
    public boolean insertToolCard(ItemStack stack) {
        if (!(stack.getItem() instanceof ToolCardItem card)) {
            return false;
        }
        for (int slot = CARD_FIRST; slot < INPUT_FIRST; slot++) {
            if (slots().stack(slot).getItem() instanceof ToolCardItem held && held.kind() == card.kind()) {
                return false;
            }
        }
        return insertOne(stack, CARD_FIRST, INPUT_FIRST);
    }

    /**
     * Puts as many of {@code stack} as fit into the input slots when they take it (an empty container); returns how
     * many went in. The caller shrinks its stack by that.
     */
    public int insertEmpties(ItemStack stack) {
        if (!stack.is(StallContent.CONTAINERS)) {
            return 0;
        }
        int moved = 0;
        for (int slot = INPUT_FIRST; slot < SIZE && moved < stack.getCount(); slot++) {
            moved += slots().insert(slot, stack.copyWithCount(stack.getCount() - moved), false);
        }
        return moved;
    }

    /** Takes the last empty container stack, else the last tool card, else the last upgrade card; empty for none. */
    public ItemStack takeLastItem() {
        ItemStack taken = takeLast(INPUT_FIRST, SIZE);
        if (taken.isEmpty()) {
            taken = takeLast(CARD_FIRST, INPUT_FIRST);
        }
        return taken.isEmpty() ? takeCard() : taken;
    }

    /**
     * The tool cards whose products the row's stalls make: those in the card slots that the owner's team researched.
     * Live, read only; allocates only after the cards or the research changed.
     */
    public Set<Item> cards() {
        ensureResearch();
        if (!cardsKnown) {
            cardsKnown = true;
            cards.clear();
            for (int i = 0; i < CARDS; i++) {
                ItemStack stack = slots().stack(CARD_FIRST + i);
                if ((lockedTools & 1 << i) == 0 && stack.getItem() instanceof ToolCardItem) {
                    cards.add(stack.getItem());
                }
            }
        }
        return cards;
    }

    /** One bit per tool card slot whose card the owner's team has not researched, as last asked. */
    public int lockedToolCards() {
        ensureResearch();
        return lockedTools;
    }

    @Override
    protected void otherSlotChanged(int slot) {
        if (slot >= CARD_FIRST && slot < INPUT_FIRST) {
            cardsKnown = false;
            toolGatesKnown = false;
        }
    }

    @Override
    protected void refreshMoreResearch(ServerLevel at, @Nullable Gate[] wanted, int from) {
        if (!toolGatesKnown) {
            toolGatesKnown = true;
            for (int i = 0; i < CARDS; i++) {
                toolGates[i] = slots().stack(CARD_FIRST + i).getItem() instanceof ToolCardItem card
                        ? FarmsGates.ofToolCard(card.kind()).cache()
                        : null;
            }
        }
        int locked = 0;
        for (int i = 0; i < CARDS; i++) {
            FarmsGate.Cache gate = toolGates[i];
            if (gate != null && !gate.test(at, ownerRecord())) {
                locked |= 1 << i;
                wanted[from + i] = gate.gate().deciding(at.getServer());
            } else {
                wanted[from + i] = null;
            }
        }
        if (locked != lockedTools) {
            lockedTools = locked;
            cardsKnown = false;
        }
    }

    /**
     * Takes up to {@code count} of {@code empty} from the input slots for products to fill; returns how many it took.
     * Each taken item is one filled item the caller makes, so nothing is lost or made twice. Server thread, outside a
     * transfer transaction (the lab's pass has committed its own).
     */
    @Override
    public int take(Item empty, int count) {
        int taken = 0;
        ItemSlots slots = slots();
        for (int slot = INPUT_FIRST; slot < SIZE && taken < count; slot++) {
            ItemStack stack = slots.stack(slot);
            if (!slots.unknown(slot) && stack.is(empty)) {
                int moved = slots.extract(slot, count - taken, false);
                taken += moved;
            }
        }
        return taken;
    }

    /** How many of {@code empty} the input slots hold, for previews. */
    public int available(Item empty) {
        int sum = 0;
        for (int slot = INPUT_FIRST; slot < SIZE; slot++) {
            ItemStack stack = slots().stack(slot);
            if (stack.is(empty)) {
                sum += stack.getCount();
            }
        }
        return sum;
    }

    /** The cycle the row's stalls roll into, reused; for {@link StallBlockEntity#succeed} only. */
    AnimalYield.Cycle cycle() {
        return cycle;
    }

    // ---- tanks

    /** Output tank {@code index}, 0 or 1. */
    public FluidTank tank(int index) {
        return tanks[index];
    }

    /** The tanks as one fluid handler for pipes and buckets: both give, neither takes. */
    public ResourceHandler<FluidResource> fluidHandler() {
        ResourceHandler<FluidResource> handler = fluidHandler;
        if (handler == null) {
            handler = new StallFluidHandler(HubHandlers.fluids(tanks[0]), HubHandlers.fluids(tanks[1]));
            fluidHandler = handler;
        }
        return handler;
    }

    /** The slots for automation, roles applied: cards and empties go in. */
    public ResourceHandler<ItemResource> itemHandler() {
        ResourceHandler<ItemResource> handler = itemHandler;
        if (handler == null) {
            handler = new StallItemHandler(HubHandlers.playerItems(slots()));
            itemHandler = handler;
        }
        return handler;
    }

    /** Whether fluid waits in the overflow, which keeps the row's stalls from rolling. */
    public boolean isTankBlocked() {
        return !overflow.isEmpty();
    }

    /** The fluid waiting in the overflow; live, read only. For tests and the screen. */
    public ObjectArrayList<FluidStack> fluidOverflow() {
        return overflow;
    }

    /**
     * Puts a stall's fluid product into the tanks: the one holding its fluid first, else an empty one; what does not
     * fit, and all of it while fluid already waits, goes to the overflow and pauses the row. Counts only what the tanks
     * took. Server thread, outside a transfer transaction.
     */
    void acceptFluid(FluidStack stack) {
        if (stack.isEmpty()) {
            return;
        }
        long rest = stack.getAmount();
        if (overflow.isEmpty()) {
            rest -= fill(FluidKey.of(stack.getFluid()), rest);
        }
        if (rest > 0) {
            addOverflow(stack.getFluid(), (int) rest);
            setChanged();
            scheduleRefresh();
        }
    }

    /** Puts up to {@code amount} of {@code key} into the tanks; returns how much went in. */
    private long fill(FluidKey key, long amount) {
        long moved = 0;
        // A tank already holding the fluid first, so two fluids never share a tank and one fluid spreads only when
        // its tank is full.
        for (int pass = 0; pass < 2 && moved < amount; pass++) {
            for (int i = 0; i < TANKS && moved < amount; i++) {
                FluidTank tank = tanks[i];
                boolean holds = tank.resource().filter(key::equals).isPresent();
                if (pass == 0 ? holds : tank.amount() == 0 && !tank.unknown()) {
                    moved += tank.insert(key, amount - moved, false);
                }
            }
        }
        return moved;
    }

    private void addOverflow(Fluid fluid, int amount) {
        for (int i = 0; i < overflow.size(); i++) {
            FluidStack waiting = overflow.get(i);
            if (waiting.is(fluid) && waiting.getAmount() <= Integer.MAX_VALUE - amount) {
                waiting.grow(amount);
                return;
            }
        }
        overflow.add(new FluidStack(fluid, amount));
    }

    private void tankChanged() {
        setChanged();
        if (!overflow.isEmpty()) {
            // Room may have opened; the overflow goes in on the scheduled tick, outside the handler's transaction.
            scheduleRefresh();
        }
    }

    private void scheduleRefresh() {
        if (tickPending || !isLive() || !(level instanceof ServerLevel server)) {
            return;
        }
        tickPending = true;
        server.scheduleTick(worldPosition, getBlockState().getBlock(), 1);
    }

    /**
     * The scheduled tick after the overflow or the tanks changed: moves the overflow into the tanks as far as it fits,
     * wakes the lab when the row may roll again, and has the stalls show their state. Runs only after such an event.
     */
    void refreshOverflow() {
        tickPending = false;
        if (!isLive() || !(level instanceof ServerLevel)) {
            return;
        }
        boolean wasBlocked = !overflow.isEmpty();
        for (int i = 0; i < overflow.size(); i++) {
            FluidStack waiting = overflow.get(i);
            long moved = fill(FluidKey.of(waiting.getFluid()), waiting.getAmount());
            waiting.shrink((int) moved);
            if (waiting.isEmpty()) {
                overflow.remove(i);
                i--;
            }
        }
        setChanged();
        if (wasBlocked && overflow.isEmpty()) {
            labChanged();
        }
        for (int i = 0; i < plots().size(); i++) {
            plots().get(i).refreshLook();
        }
    }

    // ---- life cycle

    @Override
    protected void leave() {
        super.leave();
        tickPending = false;
    }

    /** Whether the controller holds nothing worth keeping on its dropped item. */
    @Override
    public boolean isPristine() {
        if (!super.isPristine() || !overflow.isEmpty()) {
            return false;
        }
        for (FluidTank tank : tanks) {
            if (tank.amount() > 0 || tank.unknown()) {
                return false;
            }
        }
        return true;
    }

    @Override
    protected void saveContents(ValueOutput out, CompoundTag tag, HolderLookup.Provider registries) {
        super.saveContents(out, tag, registries);
        for (int i = 0; i < TANKS; i++) {
            if (tanks[i].amount() > 0 || tanks[i].unknown()) {
                tanks[i].save(SaveViews.output(out.child(TANK + i)));
            }
        }
        if (!overflow.isEmpty()) {
            ListTag list = new ListTag();
            for (int i = 0; i < overflow.size(); i++) {
                list.add(overflow.get(i).save(registries));
            }
            tag.put(OVERFLOW, list);
        }
    }

    @Override
    protected void loadContents(ValueInput in, CompoundTag tag, HolderLookup.Provider registries) {
        for (int i = 0; i < TANKS; i++) {
            FluidTank tank = tanks[i];
            tank.clear();
            in.child(TANK + i).map(SaveViews::input).ifPresent(tank::load);
        }
        overflow.clear();
        ListTag list = tag.getList(OVERFLOW, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            FluidStack stack = FluidStack.parseOptional(registries, list.getCompound(i));
            if (!stack.isEmpty()) {
                overflow.add(stack);
            }
        }
        cardsKnown = false;
        toolGatesKnown = false;
    }

    /** Empties the overflow and both tanks; for GameTests. */
    @VisibleForTesting
    public void clearFluids() {
        overflow.clear();
        for (FluidTank tank : tanks) {
            if (!tank.unknown()) {
                tank.clear();
            }
        }
    }
}
