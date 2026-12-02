package dev.silencebound.maxtech.storage.crafting.provider;

import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.shim.saving.Nbt;
import dev.silencebound.maxtech.lib.shim.saving.PortSaving;
import dev.silencebound.maxtech.lib.shim.saving.ValueInput;
import dev.silencebound.maxtech.lib.shim.saving.ValueOutput;
import dev.silencebound.maxtech.storage.api.crafting.CraftingPattern;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.config.StorageServerConfig;
import dev.silencebound.maxtech.storage.crafting.assembler.AssemblerCore;
import dev.silencebound.maxtech.storage.crafting.assembler.CraftingAssemblerBlockEntity;
import dev.silencebound.maxtech.storage.crafting.job.CraftingRuns;
import dev.silencebound.maxtech.storage.crafting.job.PatternDispatch;
import dev.silencebound.maxtech.storage.crafting.pattern.PatternItem;
import dev.silencebound.maxtech.storage.crafting.pattern.PatternPriorities;
import dev.silencebound.maxtech.storage.crafting.pattern.PatternProvider;
import dev.silencebound.maxtech.storage.crafting.worker.MachineRun;
import dev.silencebound.maxtech.storage.network.DeviceLink;
import dev.silencebound.maxtech.storage.network.FacingAccess;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageTask;
import dev.silencebound.maxtech.storage.network.StorageTransfer;
import dev.silencebound.maxtech.storage.redstone.RedstoneSignal;
import dev.silencebound.maxtech.storage.research.ResearchGates;
import dev.silencebound.maxtech.storage.research.ResearchUnlocks;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import it.unimi.dsi.fastutil.ints.IntLists;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponentHolder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
// PLATFORM-LEAK: the crafter's own buffer is a NeoForge transfer handler its run pulls from (PRD 7.2).
import dev.silencebound.maxtech.lib.shim.transfer.ResourceHandler;
// PLATFORM-LEAK: see above.
import dev.silencebound.maxtech.lib.shim.transfer.item.ItemResource;
import org.jspecify.annotations.Nullable;

/**
 * What every pattern provider does, whatever its form (M7 C2, C12 to C15): it holds encoded patterns and runs them on
 * the one block it faces. It is the network's {@link PatternProvider} and, for the executor, a {@link PatternDispatch}.
 *
 * <p>
 * The push into the machine and the pull of its outputs are the shared {@link MachineRun} (recipe book PR 5), which
 * interfaces in their craft role use too. Crafting patterns go to a {@link CraftingAssemblerBlockEntity} instead, which
 * crafts them on the spot; the run then pulls the results from the assembler's buffer.
 *
 * <p>
 * Blocking mode (on by default; processing patterns only) holds new batches while one is in flight or the machine still
 * holds any of the pattern's inputs. The first nine slots always work; {@code crafting.providerExtraSlots} more open
 * once the owner's team has {@link #EXTRA_SLOTS_GATE}.
 *
 * <p>
 * The lock mode (B09 item 26, AE2's) holds batches on top of blocking: while the provider gets a redstone signal, while
 * it gets none, after each batch until a redstone pulse, or after each batch until that batch's main output entered the
 * network (counted from {@link CraftingDeliveries}, so a machine that pushes into an interface unlocks it too). A
 * locked provider accepts nothing, so dispatch picks another provider or the job waits and names the lock as its stuck
 * reason; an unlock, or any provider on the network finishing its batches, wakes the jobs held that way. The signal is
 * read on neighbour updates only, never polled.
 *
 * <p>
 * The crafter (B09 item 29) is a provider with its own {@link AssemblerCore} in place of a machine: it takes crafting,
 * stonecutting and smithing patterns only, in nine slots without research, crafts every batch itself and pulls the
 * results from its own buffer; it faces no block, so no land claim check applies. Never ticks; server thread.
 */
public final class ProviderLogic implements PatternProvider, PatternDispatch, PatternPriorities {
    /** The research unlock that opens the extra slots (area D's Crafting branch). */
    public static final ResourceLocation EXTRA_SLOTS_GATE = ResearchGates.PROVIDER_SLOTS;
    public static final int BASE_SLOTS = 9;
    /** Slots the container has: nine, plus the most {@code crafting.providerExtraSlots} allows. */
    public static final int MAX_SLOTS = 36;
    /** Ticks per craft assumed for a pattern whose recipe gives no duration (a vanilla furnace's). */
    static final int DEFAULT_TICKS = MachineRun.DEFAULT_TICKS;
    /** See {@link MachineRun#MAX_LEFTOVER_TICKS}. */
    public static final int MAX_LEFTOVER_TICKS = MachineRun.MAX_LEFTOVER_TICKS;
    private static final String SLOTS = "patterns";
    private static final String BLOCKING = "blocking";
    private static final String LOCK = "lock_mode";
    private static final String LOCK_POWERED = "lock_powered";
    private static final String LOCK_PULSE = "lock_pulse";
    private static final String LOCK_RESULT = "lock_result";

    private final ProviderDevice device;
    private final DeviceLink link;
    private final Runnable saved;
    private final Supplier<BlockPos> pos;
    private final Supplier<Direction> facing;
    private final Slots slots = new Slots();
    private final MachineRun run;
    private List<CraftingPattern> patterns = List.of();
    /** The priority of each of {@link #patterns}, from its pattern item (M7C item 2). */
    private IntList priorities = IntList.of();
    /** The slot each of {@link #patterns} sits in. */
    private IntList patternSlots = IntList.of();
    private boolean blocking = true;
    private LockMode lockMode = LockMode.NONE;
    /** The redstone signal at the last reading; read only while the lock mode uses it. */
    private boolean lockPowered;
    /** In a mode without redstone, updates are not read: the reading may be old until the mode changes. */
    private boolean lockStale = true;
    /** Pulse mode: a batch went and no rising edge came since. */
    private boolean awaitingPulse;
    /** Result mode: the main output the last batch owes before the next may go, or null while unlocked. */
    private @Nullable StoredKey<?> resultKey;
    private long resultOwed;
    private int usable = BASE_SLOTS;
    private @Nullable ServerLevel level;
    private @Nullable CraftingAssemblerBlockEntity assembler;
    private boolean assemblerKnown;
    /** The crafter's own crafting part, or null for a provider that works on the block it faces. */
    private final @Nullable AssemblerCore own;

    /**
     * @param pos
     *            the provider's block position (a part's cable)
     * @param facing
     *            the side the target machine is on
     * @param saved
     *            marks the holder for saving
     */
    public ProviderLogic(ProviderDevice device, Supplier<BlockPos> pos, Supplier<Direction> facing, Runnable saved) {
        this(device, pos, facing, saved, null);
    }

    /**
     * A provider that crafts itself with {@code own} (the crafter) when it is not null; see the class comment.
     *
     * @param facing
     *            for the crafter, the side its window faces
     */
    public ProviderLogic(ProviderDevice device, Supplier<BlockPos> pos, Supplier<Direction> facing, Runnable saved,
            @Nullable AssemblerCore own) {
        this.own = own;
        this.device = device;
        this.link = device.deviceLink();
        this.pos = pos;
        this.facing = facing;
        this.saved = saved;
        this.run = new MachineRun(device, pos, facing, new RunHost());
    }

    /** Whether this is a crafter's logic: crafting patterns only, crafted on the spot. */
    public boolean crafter() {
        return own != null;
    }

    /** Whether {@code stack} may go into a pattern slot: a pattern, and for a crafter one it can craft itself. */
    public static boolean accepts(ItemStack stack, boolean crafter) {
        CraftingPattern pattern = PatternItem.pattern(stack);
        return pattern != null && (!crafter || pattern.kind() == CraftingPattern.Kind.CRAFTING);
    }

    /** The pattern slots; a change re-reads the patterns and tells the network. */
    public SimpleContainer slots() {
        return slots;
    }

    /** Slots that work now: nine, plus the extra slots once researched. */
    public int usableSlots() {
        return usable;
    }

    public boolean blocking() {
        return blocking;
    }

    /** Switches blocking mode; saved with the provider and kept in its item. */
    public void setBlocking(boolean on) {
        if (blocking != on) {
            blocking = on;
            saved.run();
        }
    }

    public LockMode lockMode() {
        return lockMode;
    }

    /**
     * Sets the lock mode; a lock the old mode held is dropped, the signal is read again for a redstone mode (without
     * counting an edge), and jobs waiting for the provider are woken. Saved with the provider and kept in its item.
     */
    public void setLockMode(LockMode mode) {
        if (lockMode == mode) {
            return;
        }
        boolean wasLocked = locked() != null;
        lockMode = mode;
        awaitingPulse = false;
        resultKey = null;
        resultOwed = 0;
        if (mode.redstone() && lockStale) {
            readSignal();
        }
        saved.run();
        if (wasLocked && locked() == null) {
            unlocked();
        }
    }

    /** The redstone signal as last read by the lock. */
    public boolean lockPowered() {
        return lockPowered;
    }

    /**
     * Why the lock mode holds batches now, or null while it lets them go. Allocation-free; called by every
     * {@link #canAccept}.
     */
    public @Nullable StuckReason locked() {
        return switch (lockMode) {
            case NONE -> null;
            case WITH_SIGNAL -> lockPowered ? StuckReason.LOCKED_SIGNAL : null;
            case WITHOUT_SIGNAL -> lockPowered ? null : StuckReason.LOCKED_NO_SIGNAL;
            case UNTIL_PULSE -> awaitingPulse ? StuckReason.LOCKED_PULSE : null;
            case UNTIL_RESULT -> resultKey != null ? StuckReason.LOCKED_RESULT : null;
        };
    }

    /**
     * A neighbour changed: reads the signal for a redstone lock mode; a rising edge ends a pulse lock. Other modes only
     * note that the reading is old, so most providers pay nothing per update. A neighbour in an unloaded chunk keeps
     * the last reading.
     */
    public void redstoneChanged() {
        if (!lockMode.redstone()) {
            lockStale = true;
            return;
        }
        ServerLevel current = level;
        if (current == null) {
            return;
        }
        int read = RedstoneSignal.read(current, pos.get());
        if (read == RedstoneSignal.UNKNOWN) {
            return;
        }
        boolean now = read == RedstoneSignal.POWERED;
        if (now == lockPowered) {
            return;
        }
        boolean wasLocked = locked() != null;
        lockPowered = now;
        if (now) {
            // A rising edge; pulses are not banked, as in AE2.
            awaitingPulse = false;
        }
        saved.run();
        if (wasLocked && locked() == null) {
            unlocked();
        }
    }

    /** Reads the signal without counting an edge (start, mode change). */
    private void readSignal() {
        ServerLevel current = level;
        if (current == null) {
            return;
        }
        lockStale = false;
        int read = RedstoneSignal.read(current, pos.get());
        if (read != RedstoneSignal.UNKNOWN) {
            lockPowered = read == RedstoneSignal.POWERED;
        }
    }

    /**
     * {@code amount} of {@code key} entered the network (a {@link CraftingDeliveries} report): counts against the main
     * output a result lock waits for; every provider that waits for the key counts the whole report, as in AE2.
     */
    void resultDelivered(StoredKey<?> key, long amount) {
        if (amount <= 0 || !awaitsResult(key)) {
            return;
        }
        resultOwed -= amount;
        if (resultOwed <= 0) {
            resultKey = null;
            resultOwed = 0;
            unlocked();
        }
        saved.run();
    }

    /** Whether a result lock waits for {@code key}. */
    boolean awaitsResult(StoredKey<?> key) {
        StoredKey<?> waiting = resultKey;
        return waiting != null && waiting.equals(key);
    }

    /** The lock let go: jobs on the network held by a lock run again. */
    private void unlocked() {
        freed();
    }

    /**
     * The provider may take work again (its lock let go, its last batch came back, its buffer emptied): jobs on the
     * network held by a lock run again, since this provider may hold their step's pattern unlocked (B09 item 26).
     */
    private void freed() {
        NetworkState network = link.network();
        if (network != null) {
            CraftingRuns.wakeHeld(network);
        }
    }

    /** Crafts pushed and not yet come back. */
    public int inFlight() {
        return run.inFlight();
    }

    /** Game time of the last push, for round robin; 0 before the first. */
    public long lastDispatch() {
        return run.lastDispatch();
    }

    /** The scheduled output task, for tests and diagnostics. */
    public StorageTask task() {
        return run.task();
    }

    /** Starts work in {@code level}: reads the patterns and schedules the output task. */
    public void start(ServerLevel level) {
        this.level = level;
        run.start(level);
        if (lockMode.redstone()) {
            readSignal();
        }
        refresh();
    }

    /** The machine changed or was replaced: forget the cached assembler and look at its output again. */
    public void targetChanged() {
        run.targetChanged();
    }

    /** Re-reads which slots work (the research may have completed) and the patterns in them. */
    public void refresh() {
        ServerLevel current = level;
        int extra = (int) StorageServerConfig
                .loadedOr(() -> StorageServerConfig.CRAFTING_PROVIDER_EXTRA_SLOTS.getAsInt(), 0);
        boolean unlocked = own == null && extra > 0 && current != null
                && ResearchUnlocks.isUnlocked(current, device.ownerRecord(), EXTRA_SLOTS_GATE);
        usable = Math.min(MAX_SLOTS, BASE_SLOTS + (unlocked ? extra : 0));
        List<CraftingPattern> next = new ArrayList<>(usable);
        IntArrayList nextPriorities = new IntArrayList(usable);
        IntArrayList nextSlots = new IntArrayList(usable);
        for (int i = 0; i < usable; i++) {
            ItemStack stack = slots.getItem(i);
            CraftingPattern pattern = PatternItem.pattern(stack);
            if (pattern != null && (own == null || pattern.kind() == CraftingPattern.Kind.CRAFTING)) {
                next.add(pattern);
                nextPriorities.add(PatternItem.priority(stack));
                nextSlots.add(i);
            }
        }
        if (!next.equals(patterns) || !nextPriorities.equals(priorities)) {
            if (!next.equals(patterns)) {
                run.forgetTicks();
            }
            patterns = List.copyOf(next);
            priorities = IntLists.unmodifiable(nextPriorities);
            patternSlots = IntLists.unmodifiable(nextSlots);
            link.patternsChanged();
        } else if (!nextSlots.equals(patternSlots)) {
            // The same patterns moved to other slots.
            patternSlots = IntLists.unmodifiable(nextSlots);
        }
    }

    @Override
    public PatternProvider provider() {
        return this;
    }

    @Override
    public long nodePos() {
        return device.nodePos();
    }

    @Override
    public List<CraftingPattern> patterns() {
        return patterns;
    }

    @Override
    public int priority(int index) {
        return priorities.getInt(index);
    }

    /** The slot {@code patterns().get(index)} sits in. */
    public int slotOf(int index) {
        return patternSlots.getInt(index);
    }

    /**
     * Sets the priority of the pattern in {@code slot} (M7C item 2) on its item, clamped to the pattern item's range,
     * and tells the network. False for a slot without a pattern. Server thread.
     */
    public boolean setPriority(int slot, int priority) {
        if (slot < 0 || slot >= MAX_SLOTS) {
            return false;
        }
        ItemStack stack = slots.getItem(slot);
        if (PatternItem.pattern(stack) == null) {
            return false;
        }
        ItemStack changed = stack.copy();
        PatternItem.setPriority(changed, priority);
        slots.setItem(slot, changed);
        return true;
    }

    /** The provider this logic belongs to. */
    public ProviderDevice device() {
        return device;
    }

    /** The side the target machine is on. */
    public Direction facing() {
        return facing.get();
    }

    /** The provider's block position (a part's cable). */
    public BlockPos pos() {
        return pos.get();
    }

    /** Whether a land claim keeps the provider from the block it faces, at the last check. */
    public boolean claimBlocked() {
        return run.claimBlocked();
    }

    /** The provider's claim check; tests read it. */
    public FacingAccess access() {
        return run.access();
    }

    /** The crafter's own core, else that of the assembler the provider faces, or null; cached until it changes. */
    private @Nullable AssemblerCore assembler() {
        if (own != null) {
            return own;
        }
        ServerLevel current = level;
        if (current == null) {
            return null;
        }
        CraftingAssemblerBlockEntity cached = assembler;
        if (!assemblerKnown || (cached != null && cached.isRemoved())) {
            BlockPos target = run.target();
            cached = current.isLoaded(target)
                    && current.getBlockEntity(target) instanceof CraftingAssemblerBlockEntity found ? found : null;
            assembler = cached;
            assemblerKnown = true;
        }
        return cached == null ? null : cached.core();
    }

    /**
     * Whether a batch of {@code pattern} can go now: the provider has it and faces something that takes it (an
     * assembler with room for crafting patterns, any inventory or tank for processing ones), and blocking mode does not
     * hold it.
     */
    @Override
    public boolean canAccept(CraftingPattern pattern) {
        // Turned off by logic (M7L): no dispatch reaches the provider until it is on again.
        if (link.stopped() || !run.ready() || !patterns.contains(pattern)) {
            return false;
        }
        if (locked() != null) {
            // The lock names itself as the stuck reason (stuck()); dispatch picks another provider meanwhile.
            return false;
        }
        if (pattern.kind() == CraftingPattern.Kind.CRAFTING) {
            AssemblerCore target = assembler();
            if (target != null && !target.hasRoom()) {
                run.setDispatchStuck(StuckReason.MACHINE_FULL);
            }
            return target != null && target.hasRoom();
        }
        if (own != null) {
            // A crafter has no machine for processing patterns; its slots never hold one.
            return false;
        }
        CraftingPattern filled = run.fill(pattern);
        if (blocking && run.holdsInput(filled)) {
            // With nothing in flight, inputs left in the machine mean it is not working them off: it is full.
            if (run.inFlight() == 0) {
                run.setDispatchStuck(StuckReason.MACHINE_FULL);
            }
            return false;
        }
        return run.anyHandler(filled) && !(blocking && run.inFlight() > 0);
    }

    /**
     * Puts {@code crafts} crafts' inputs into the machine (or the assembler), all or nothing. Must be called outside
     * any open transaction: it commits its own.
     */
    @Override
    public boolean pushKinds(CraftingPattern pattern, int crafts, Object2LongMap<StoredKey<?>> inputs) {
        if (crafts < 1 || !canAccept(pattern)) {
            return false;
        }
        ServerLevel current = level;
        if (current == null) {
            return false;
        }
        if (pattern.kind() == CraftingPattern.Kind.CRAFTING) {
            AssemblerCore target = assembler();
            NetworkState state = link.network();
            // A batch the network cannot pay for is refused whole; the dispatcher halves it until one fits.
            if (target != null && state != null && target.craft(current, pattern, crafts, inputs, state, link)) {
                pushed(pattern, crafts, current.getGameTime());
                return true;
            }
            if (target != null && target.recipeChanged()) {
                run.setDispatchStuck(StuckReason.RECIPE_CHANGED);
            }
            return false;
        }
        CraftingPattern filled = run.fill(pattern);
        StoredKey<?>[] keys = run.insertAll(filled, crafts, inputs);
        if (keys == null) {
            // Every input had somewhere to go, yet the machine refused some of the batch.
            run.setDispatchStuck(StuckReason.MACHINE_FULL);
            return false;
        }
        pushed(pattern, crafts, current.getGameTime());
        run.expectReturns(filled, crafts, keys);
        return true;
    }

    private void pushed(CraftingPattern pattern, int crafts, long now) {
        PatternOutput main = pattern.mainOutput();
        if (lockMode == LockMode.UNTIL_PULSE) {
            awaitingPulse = true;
        } else if (lockMode == LockMode.UNTIL_RESULT) {
            // A main output that is only a chance unlocks with the first one that comes.
            resultKey = main.key();
            resultOwed = main.guaranteed() ? main.amount() * crafts : 1;
        }
        run.pushed(pattern, crafts, now);
    }

    /** Ticks one craft of {@code pattern} takes by its recipe, or {@link #DEFAULT_TICKS} when unknown. */
    public int ticksPerCraft(CraftingPattern pattern) {
        return run.ticksPerCraft(pattern);
    }

    /** One run of the output task: pulls what the machine has of the expected outputs. */
    int pull(StorageTransfer transfer, long now) {
        return run.pull(transfer, now);
    }

    /** The delay before the next retry for results left in a buffer, 0 while none is due; for tests. */
    public int leftoverDelay() {
        return run.leftoverDelay();
    }

    /** How much of {@code key} the provider still means to take back as a returned input; for tests. */
    public long returnOwed(StoredKey<?> key) {
        return run.returnOwed(key);
    }

    /**
     * Why the provider holds a craft up now (M7C item 9), or null: its network has no power, the last output pass found
     * outputs that storage would not take or a machine without FE, or the machine refused the last batch. Server
     * thread; allocation-free.
     */
    public @Nullable StuckReason stuck() {
        NetworkState network = link.network();
        if (network != null && !network.isPowered()) {
            return StuckReason.NO_POWER;
        }
        StuckReason output = run.outputStuck();
        if (output != null) {
            return output;
        }
        if (run.shortBatch()) {
            return StuckReason.SHORT_BATCH;
        }
        StuckReason lock = locked();
        return lock != null ? lock : run.dispatchStuck();
    }

    /** Twice the in-flight crafts' estimated time, at least {@link MachineRun#MIN_GIVE_UP_TICKS}. */
    long giveUpTicks() {
        return run.giveUpTicks();
    }

    /**
     * Forgets every batch in flight: what comes out later stays in the machine. A result lock goes with them, since the
     * provider no longer waits for the output.
     */
    public void clearPending() {
        run.clearPending();
    }

    /** Writes the patterns, the blocking setting, the lock and the batches in flight. */
    public void save(ValueOutput output) {
        PortSaving.saveAllItems(output.child(SLOTS), slots.getItems());
        output.putBoolean(BLOCKING, blocking);
        if (lockMode != LockMode.NONE) {
            output.putInt(LOCK, lockMode.id());
        }
        if (lockPowered) {
            output.putBoolean(LOCK_POWERED, true);
        }
        if (awaitingPulse) {
            output.putBoolean(LOCK_PULSE, true);
        }
        StoredKey<?> waiting = resultKey;
        if (waiting != null) {
            output.store(LOCK_RESULT, MachineRun.Expected.CODEC, new MachineRun.Expected(waiting, resultOwed));
        }
        run.save(output);
    }

    /** Reads what {@link #save} wrote, without saving or telling the network. */
    public void load(ValueInput input) {
        slots.getItems().clear();
        input.child(SLOTS).ifPresent(child -> PortSaving.loadAllItems(child, slots.getItems()));
        blocking = Nbt.getBooleanOr(input, BLOCKING, true);
        lockMode = LockMode.byId(Nbt.getIntOr(input, LOCK, LockMode.NONE.id()));
        lockPowered = Nbt.getBooleanOr(input, LOCK_POWERED, false);
        lockStale = !lockMode.redstone();
        awaitingPulse = lockMode == LockMode.UNTIL_PULSE && Nbt.getBooleanOr(input, LOCK_PULSE, false);
        // A result whose key no longer loads (a removed mod) cannot come back: the lock is dropped.
        MachineRun.Expected result = lockMode == LockMode.UNTIL_RESULT
                ? input.read(LOCK_RESULT, MachineRun.Expected.CODEC).orElse(null)
                : null;
        resultKey = result == null ? null : result.key();
        resultOwed = result == null ? 0 : result.amount();
        run.load(input);
    }

    /**
     * Writes the patterns (vanilla's container component, listed by its tooltip), a non-default blocking setting and
     * lock mode into an item; a lock that holds is not kept. Batches in flight are not kept: what is in the machine
     * stays there.
     */
    public void write(DataComponentMap.Builder components) {
        if (!slots.isEmpty()) {
            List<ItemStack> held = new ArrayList<>(MAX_SLOTS);
            for (int i = 0; i < MAX_SLOTS; i++) {
                held.add(slots.getItem(i).copy());
            }
            components.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(held));
        }
        if (!blocking) {
            components.set(ProviderContent.nonBlockingType(), true);
        }
        if (lockMode != LockMode.NONE) {
            components.set(ProviderContent.lockType(), lockMode);
        }
    }

    /** Reads {@link #write}'s components (a placed item), replacing the patterns and the setting. */
    public void read(DataComponentHolder components) {
        NonNullList<ItemStack> held = NonNullList.withSize(MAX_SLOTS, ItemStack.EMPTY);
        ItemContainerContents contents = components.get(DataComponents.CONTAINER);
        if (contents != null) {
            contents.copyInto(held);
        }
        slots.getItems().clear();
        for (int i = 0; i < MAX_SLOTS; i++) {
            slots.getItems().set(i, held.get(i));
        }
        blocking = !Boolean.TRUE.equals(components.get(ProviderContent.nonBlockingType()));
        lockMode = components.getOrDefault(ProviderContent.lockType(), LockMode.NONE);
        lockStale = true;
        awaitingPulse = false;
        resultKey = null;
        resultOwed = 0;
    }

    /** Encoded patterns only, one per slot; a change re-reads the patterns. */
    private final class Slots extends SimpleContainer {
        Slots() {
            super(MAX_SLOTS);
        }

        @Override
        public int getMaxStackSize() {
            return 1;
        }

        @Override
        public boolean canPlaceItem(int slot, ItemStack stack) {
            return accepts(stack, own != null);
        }

        @Override
        public void setChanged() {
            super.setChanged();
            saved.run();
            if (level != null) {
                refresh();
            }
        }
    }

    /** What the provider adds to its machine run: the lock, the assembler and the crafter's own buffer. */
    private final class RunHost implements MachineRun.Host {
        @Override
        public void saved() {
            saved.run();
        }

        @Override
        public void freed() {
            ProviderLogic.this.freed();
        }

        @Override
        public void targetChanged() {
            assemblerKnown = false;
        }

        @Override
        public boolean cleared() {
            boolean held = resultKey != null;
            resultKey = null;
            resultOwed = 0;
            return held;
        }

        @Override
        public boolean facesBlock() {
            return own == null;
        }

        @Override
        public @Nullable ResourceHandler<ItemResource> ownOutput() {
            AssemblerCore self = own;
            return self == null ? null : self.output();
        }

        @Override
        public boolean everything() {
            return assembler() != null;
        }

        @Override
        public boolean bufferEmpty() {
            AssemblerCore core = assembler();
            return core == null || core.isEmpty();
        }
    }
}
