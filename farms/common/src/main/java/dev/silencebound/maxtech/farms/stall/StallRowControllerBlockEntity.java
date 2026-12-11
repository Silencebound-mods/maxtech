package dev.silencebound.maxtech.farms.stall;

import dev.silencebound.maxtech.farms.animal.AnimalYield;
import dev.silencebound.maxtech.farms.animal.ToolCardItem;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.hub.HubHandlers;
import dev.silencebound.maxtech.farms.machine.MachineDisplay;
import dev.silencebound.maxtech.farms.rack.PlotLamp;
import dev.silencebound.maxtech.farms.rack.RackController;
import dev.silencebound.maxtech.farms.rack.RackGates;
import dev.silencebound.maxtech.farms.rack.RackLook;
import dev.silencebound.maxtech.farms.rack.RackScan;
import dev.silencebound.maxtech.farms.research.FarmsGate;
import dev.silencebound.maxtech.farms.research.FarmsGates;
import dev.silencebound.maxtech.farms.vat.VatUpgrades;
import dev.silencebound.maxtech.lib.api.inventory.FluidTank;
import dev.silencebound.maxtech.farms.booster.Boosters;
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
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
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
    /** The catalyst slot, the first booster slot ({@link Boosters}) the row's stalls share; the inputs end here. */
    public static final int CATALYST = INPUT_FIRST + INPUTS;
    /** All slots. */
    public static final int SIZE = CATALYST + Boosters.COUNT;
    /** The output tanks. */
    public static final int TANKS = 2;
    /** The upgrade slots: speed and batch cards. */
    public static final UpgradeSlots.Spec UPGRADE_SLOTS = UpgradeSlots.spec(UPGRADES).accept(VatUpgrades.SPEED)
            .accept(VatUpgrades.BATCH).reloadsWith(FarmsServerConfig::generation).build();
    /** The slots' shape: upgrades, tool cards, empties, boosters. */
    public static final ItemSlots.Builder SHAPE = Boosters.shape(ItemSlots.builder(SIZE)
            .input(0, UPGRADES, UPGRADE_SLOTS::accepts).limit(0, UPGRADES, 1)
            .input(CARD_FIRST, INPUT_FIRST, stack -> stack.getItem() instanceof ToolCardItem)
            .limit(CARD_FIRST, INPUT_FIRST, 1).input(INPUT_FIRST, CATALYST, stack -> stack.is(StallContent.CONTAINERS)),
            CATALYST);
    /** The Animals tab's gates. */
    private static final RackGates GATES = new RackGates(FarmsGates.ANIMAL_RATE_BOOST, FarmsGates.ANIMAL_RATE_AUTO,
            FarmsGates.ANIMAL_ENRICHED, FarmsGates.ANIMAL_ADVANCED, FarmsGates::ofAnimalCard);
    /** Default name of a new zone, before its number. */
    public static final String ZONE_NAME_KEY = "gui.maxtech_farms.stall_row.zone.default_name";
    private static final String STATUS_KEY = "gui.maxtech_farms.stall_row.status.";
    private static final String TANK = "tank_";
    private static final String OVERFLOW = "fluid_overflow";
    private static final String DISPLAY = "display";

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
    private final RackLook<StallPanel> look = new RackLook<>(StallPanel.EMPTY, StallPanel::read);
    /** A fingerprint of the empties in the input slots, to tell when what the hologram shows of them may differ. */
    private int emptiesKey;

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
        for (int slot = INPUT_FIRST; slot < CATALYST && moved < stack.getCount(); slot++) {
            moved += slots().insert(slot, stack.copyWithCount(stack.getCount() - moved), false);
        }
        return moved;
    }

    /** Takes the last empty container stack, else the last tool card, else the last upgrade card; empty for none. */
    public ItemStack takeLastItem() {
        ItemStack taken = takeLast(INPUT_FIRST, CATALYST);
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

    /** Whether the catalyst opens drops in the loot of an animal of one of the row's stalls. */
    @Override
    public boolean catalystOpens() {
        if (catalystTier() == 0 || !(level instanceof ServerLevel server)) {
            return false;
        }
        ObjectArrayList<StallBlockEntity> stalls = plots();
        for (int i = 0; i < stalls.size(); i++) {
            Entity animal = stalls.get(i).rollEntity(server);
            if (animal != null && AnimalYield.opensWithCatalyst(server, animal)) {
                return true;
            }
        }
        return false;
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
            hologramChanged();
        } else if (slot >= INPUT_FIRST) {
            // Empties used by a cycle change the counts only; the products shown change when a kind runs out or comes.
            int key = 1;
            for (int i = INPUT_FIRST; i < CATALYST; i++) {
                ItemStack stack = slots().stack(i);
                key = key * 31 + (stack.isEmpty() ? 0 : stack.getItem().hashCode());
            }
            if (key != emptiesKey) {
                emptiesKey = key;
                hologramChanged();
            }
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
            hologramChanged();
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
        for (int slot = INPUT_FIRST; slot < CATALYST && taken < count; slot++) {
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
        for (int slot = INPUT_FIRST; slot < CATALYST; slot++) {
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

    // ---- hologram

    /** The hologram's settings: panels on or off, when they light, which side the summary stands on. */
    public MachineDisplay display() {
        return look.display();
    }

    /** Sets the hologram's settings and sends them to clients. Server thread. */
    public void setDisplay(MachineDisplay value) {
        if (look.setDisplay(value)) {
            setChanged();
            sendUpdate();
        }
    }

    /** The side the summary panel's side counts from: the one that faced the player who placed the controller. */
    public Direction front() {
        return look.front();
    }

    /** Takes {@code facing} (horizontal) as the front, when placed. Server thread. */
    void placedFacing(Direction facing) {
        if (look.setFront(facing)) {
            sendUpdate();
        }
    }

    /**
     * What the row shows may have changed (a stall's state, the stalls themselves, the cards or empties): one refresh
     * runs on the next tick, however many calls come before it. Nothing is made or sent until then, and nothing runs
     * while the row stands still.
     */
    @Override
    public void hologramChanged() {
        if (look.pending() || !isLive() || !(level instanceof ServerLevel server)) {
            return;
        }
        look.setPending(true);
        server.scheduleTick(worldPosition, getBlockState().getBlock(), 1);
    }

    /** Makes the panel again and sends it to clients if it differs from the last one sent. */
    void refreshHologram() {
        look.setPending(false);
        if (!isLive() || !(level instanceof ServerLevel)) {
            return;
        }
        look.panelBuilt();
        StallPanel panel = StallPanel.of(this);
        if (!panel.equals(look.serverPanel())) {
            look.markSent(panel, true);
            sendUpdate();
        }
    }

    /** The scheduled tick: the overflow after the tanks changed, the hologram after something it shows changed. */
    void scheduledTick() {
        if (tickPending) {
            refreshOverflow();
        }
        if (look.pending()) {
            refreshHologram();
        }
    }

    private void sendUpdate() {
        Level at = level;
        if (at instanceof ServerLevel && !isRemoved()) {
            at.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    /** The hologram's state: settings, front, the last panel sent or received, the renderer's data. */
    public RackLook<StallPanel> look() {
        return look;
    }

    /** What a client draws: the panel as last received. */
    public StallPanel shownPanel() {
        return look.shown();
    }

    /** The settings, the front and the panel only; the row's cards, empties and tanks stay on the server. */
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        StallPanel panel = look.serverPanel();
        if (level instanceof ServerLevel && isLive()) {
            // A new tracker gets the panel as it is now; later changes are measured from it.
            panel = StallPanel.of(this);
            look.markSent(panel, false);
        }
        look.write(tag, panel);
        return tag;
    }

    @Override
    public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider registries) {
        look.read(tag);
    }

    @Override
    public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    /** NeoForge's default would run loadAdditional on the update tag; the client's view is read by handleUpdateTag. */
    @Override
    public void onDataPacket(Connection connection, ClientboundBlockEntityDataPacket packet,
            HolderLookup.Provider registries) {
        handleUpdateTag(packet.getTag(), registries);
    }

    // ---- life cycle

    @Override
    protected void leave() {
        super.leave();
        tickPending = false;
        look.setPending(false);
    }

    /** Whether the controller holds nothing worth keeping on its dropped item. */
    @Override
    public boolean isPristine() {
        if (!super.isPristine() || !overflow.isEmpty() || !look.display().equals(RackLook.DEFAULT_DISPLAY)) {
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
        if (!look.display().equals(RackLook.DEFAULT_DISPLAY)) {
            out.store(DISPLAY, MachineDisplay.CODEC, look.display());
        }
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
        look.setDisplay(in.read(DISPLAY, MachineDisplay.CODEC).orElse(RackLook.DEFAULT_DISPLAY));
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
