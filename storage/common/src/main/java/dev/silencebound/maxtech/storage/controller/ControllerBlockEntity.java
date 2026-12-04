package dev.silencebound.maxtech.storage.controller;

// PLATFORM-LEAK: FE is NeoForge's energy transfer type; Storage runs on it (PRD 7.2).
// PLATFORM-LEAK: see above.
// PLATFORM-LEAK: see above.
// PLATFORM-LEAK: see above.
// PLATFORM-LEAK: the face's glow phase goes to the baked model through getModelData (ADR-0002 allows it there).
import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import dev.silencebound.maxtech.lib.api.energy.EnergyEndpoint;
import dev.silencebound.maxtech.lib.api.energy.EnergyPriority;
import dev.silencebound.maxtech.lib.api.info.BlockInfoRequest;
import dev.silencebound.maxtech.lib.api.info.BlockInfoSink;
import dev.silencebound.maxtech.lib.api.info.InfoFormat;
import dev.silencebound.maxtech.lib.api.multiblock.Multiblock;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockCore;
import dev.silencebound.maxtech.lib.api.multiblock.Multiblocks;
import dev.silencebound.maxtech.lib.api.save.SaveViews;
import it.unimi.dsi.fastutil.longs.LongCollection;
import it.unimi.dsi.fastutil.longs.LongIterator;
import dev.silencebound.maxtech.lib.api.network.NetworkManager;
import dev.silencebound.maxtech.lib.api.network.NetworkType;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import dev.silencebound.maxtech.lib.config.ServerConfig;
import dev.silencebound.maxtech.lib.energy.EndpointBuffer;
import dev.silencebound.maxtech.lib.energy.FeBuffer;
import dev.silencebound.maxtech.lib.info.EnergyInfo;
import dev.silencebound.maxtech.lib.shim.misc.ComponentInputs;
import dev.silencebound.maxtech.lib.shim.saving.Nbt;
import dev.silencebound.maxtech.lib.shim.saving.PortSaving;
import dev.silencebound.maxtech.lib.shim.saving.TagValueInput;
import dev.silencebound.maxtech.lib.shim.saving.TagValueOutput;
import dev.silencebound.maxtech.lib.shim.saving.ValueInput;
import dev.silencebound.maxtech.lib.shim.saving.ValueOutput;
import dev.silencebound.maxtech.storage.api.StorageNetwork;
import dev.silencebound.maxtech.storage.config.StorageModules;
import dev.silencebound.maxtech.storage.config.StorageServerConfig;
import dev.silencebound.maxtech.storage.controller.alarm.Alarm;
import dev.silencebound.maxtech.storage.controller.alarm.AlarmCenter;
import dev.silencebound.maxtech.storage.controller.card.CardContent;
import dev.silencebound.maxtech.storage.controller.card.CardKind;
import dev.silencebound.maxtech.storage.controller.card.ControllerCards;
import dev.silencebound.maxtech.storage.controller.module.AlarmSettings;
import dev.silencebound.maxtech.storage.controller.module.AnchorChunks;
import dev.silencebound.maxtech.storage.controller.module.ExpansionBlockEntity;
import dev.silencebound.maxtech.storage.controller.module.ExpansionContent;
import dev.silencebound.maxtech.storage.controller.module.LedgerBook;
import dev.silencebound.maxtech.storage.controller.module.ModuleKind;
import dev.silencebound.maxtech.storage.controller.module.SecuritySettings;
import dev.silencebound.maxtech.storage.controller.module.TelemetryRecorder;
import dev.silencebound.maxtech.storage.controller.recorder.ControllerRecorders;
import dev.silencebound.maxtech.storage.controller.recorder.RecordTexts;
import dev.silencebound.maxtech.storage.controller.recovery.RecoveryBin;
import dev.silencebound.maxtech.storage.crafting.job.CraftLimits;
import dev.silencebound.maxtech.storage.crafting.job.JobQueue;
import dev.silencebound.maxtech.storage.display.task.TaskBoards;
import dev.silencebound.maxtech.storage.energy.EnergyCellBlockEntity;
import dev.silencebound.maxtech.storage.energy.ItemEnergy;
import dev.silencebound.maxtech.storage.network.AccessLevel;
import dev.silencebound.maxtech.storage.network.ClusterNode;
import dev.silencebound.maxtech.storage.network.NetworkController;
import dev.silencebound.maxtech.storage.network.NetworkHistory;
import dev.silencebound.maxtech.storage.network.NetworkInfo;
import dev.silencebound.maxtech.storage.network.NetworkNames;
import dev.silencebound.maxtech.storage.network.NetworkService;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageDeviceBlockEntity;
import dev.silencebound.maxtech.storage.network.TeamCaps;
import dev.silencebound.maxtech.storage.registry.ModDataComponents;
import dev.silencebound.maxtech.storage.research.ResearchGates;
import dev.silencebound.maxtech.storage.research.ResearchUnlocks;
import dev.silencebound.maxtech.storage.save.KeptList;
import dev.silencebound.maxtech.storage.save.StorageSaveFormats;
import dev.silencebound.maxtech.storage.signal.SignalContent;
import dev.silencebound.maxtech.storage.signal.WirelessCoverage;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongList;
import it.unimi.dsi.fastutil.longs.LongLists;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Predicate;
import java.util.stream.LongStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentHolder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import dev.silencebound.maxtech.lib.shim.transfer.TransferPreconditions;
import dev.silencebound.maxtech.lib.shim.transfer.energy.EnergyHandler;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.TransactionContext;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * A block of a storage controller (PRD 7.2, Controller; M7R item 1): identical controller blocks placed face to face in
 * any shape form one multiblock controller. One block, the <em>primary</em>, holds the network's state: the FE buffer,
 * the settings, the name, the alarms and the recovery bin; the others are members that point to it. Every face of an
 * active block that touches a storage cable or device is a root link ({@link #exitNodes()}, counted by the network at a
 * rebuild). Each active block adds {@code controller.bufferFe} and {@code controller.inputPerTick}
 * ({@link ClusterStats}). Blocks over the size cap (research steps, {@code controller.size.*}) are dark: they belong to
 * the multiblock but add nothing and carry no routes.
 *
 * <p>
 * The multiblock is found by a breadth-first fill from the primary only when a controller block is placed or broken, a
 * module is placed, or research raises the cap (a block tick, so several changes in one tick cost one fill); the fill
 * stops at {@code controller.size.max} blocks. Its result is saved, so nothing is searched when chunks load; a member
 * that loads checks once that its primary still claims it. Two multiblocks that touch merge: the one placed first keeps
 * its state and takes the other's FE and recovery rows. Breaking the primary hands the whole state to another active
 * block; breaking a member keeps the FE in the primary (a lower capacity only drains it). Nothing ticks.
 *
 * <p>
 * The upgrade cards (M7R item 2) sit in the primary's {@link #cards()}: {@code controller.cards.*} slots by active
 * blocks, none without the Upgrade Cards research. A fill that shrinks the slots moves cards into free ones or drops
 * them where the block was broken; a handover moves them with the state; a fill turns the old batch amplifier,
 * efficiency core and surge regulator blocks it meets into cards. The telemetry history, the ledger and the redstone
 * alarm rules (M7R item 3) are the primary's {@link #recorders()}; they move with the state like the cards, and a fill
 * moves the rows and settings of the old ledger and alarm module blocks it meets into them, once. The security module,
 * network anchor, antenna mount, wireless access mount and dimension bridge are network devices since M7R item 4: the
 * primary keeps the security rules and the anchor's chunks, and applies them while the network has such a device
 * anywhere ({@link #secured()}, {@link #anchored()}); nothing attaches to the multiblock any more. Of several separate
 * controllers in one network the one placed first runs it and the others are on standby (M7N item 3,
 * {@link NetworkState#isStandby}). Never ticks; the block's {@link ControllerBlock#STATUS} changes only when the
 * network's state or power does.
 */
public final class ControllerBlockEntity extends StorageDeviceBlockEntity implements NetworkController, ClusterNode {
    private static final Logger LOGGER = LogUtils.getLogger();
    /**
     * Set by the save migration of an old cluster core (M7R item 1, {@code StorageSaveFormats}): the block finds its
     * multiblock once after it loads, which also lets the retired expansions go.
     */
    public static final String REDETECT = "redetect";
    private static final String ENERGY = "energy";
    private static final String SHEDDING_ARMED = "shedding_armed";
    private static final String MEMBERS = "members";
    private static final String KINDS = "kinds";
    private static final String PRIMARY = "primary";
    private static final String DARK_PART = "dark_part";
    private static final String SECURITY = "security";
    private static final String NETWORK_NAME = "network_name";
    private static final String CRAFT_LIMITS = "craft_limits";
    private static final String ALARMS = "alarms";
    private static final String RECOVERY = "recovery";
    private static final Codec<KeptList<RecoveryBin.Row>> RECOVERY_CODEC = KeptList.codec(RecoveryBin.Row.CODEC);
    private static final String PLACED_AT = "placed_at";
    private static final String CARD_SLOTS = "card_slots";
    private static final String GLOW_CENTRE_KEY = "glow_centre";
    /**
     * Where the multiblock's centre lies from this block ({@link ControllerFace#packCentre}), for the face model's glow
     * phase (M7R item 7). Synced to clients; changes only when the multiblock does.
     */
    public static final ModelProperty<Integer> GLOW_CENTRE = new ModelProperty<>();
    /** {@link #placedAt} before the block first loaded in a level. */
    private static final long UNPLACED = Long.MIN_VALUE;
    /** {@link #primaryPos} of a primary block. */
    private static final long NO_PRIMARY = Long.MIN_VALUE;
    /**
     * Ticks after loading in which the anchor keeps every chunk it held, while the chunks its tickets load bring the
     * network back together. A correctness bound, not a balance value.
     */
    static final int ANCHOR_GRACE_TICKS = 100;
    private static final Direction[] SIDES = Direction.values();
    /** Loaded controller blocks, so research can find them; weak, since a server that stops does not unload them. */
    private static final Set<ControllerBlockEntity> LOADED = Collections.newSetFromMap(new WeakHashMap<>());

    private final TickLimitedBuffer buffer = new TickLimitedBuffer(this);
    /** Load shedding armed on this network (M7L2): charged past the highest resume level once; saved. */
    private boolean sheddingArmed;
    /** The capability's handler; it picks its target on each call, since capabilities cache the instance. */
    private final EnergyHandler input = new CoreInput();
    /** The primary block's position, or {@link #NO_PRIMARY} when this block is the primary. Saved. */
    private long primaryPos = NO_PRIMARY;
    /**
     * The primary found by the last {@link #primary()} lookup; checked on each use, so FE fed into a member every tick
     * costs no block entity lookup. Not saved.
     */
    private @Nullable ControllerBlockEntity primaryCache;
    /** A member over the size cap: it belongs to the multiblock but adds nothing. Saved. */
    private boolean darkPart;
    /**
     * Primary only: the active member blocks in fill order, and the dark ones, as Lib's view had them at the last
     * settle or load (Lib saves them with the core). A cache for stats, routes and status.
     */
    private final LongArrayList blocks = new LongArrayList();
    private final LongArrayList darkBlocks = new LongArrayList();
    /** Primary only: the attached modules in fill order, and their kinds' indices. Saved. */
    private final LongArrayList members = new LongArrayList();
    private final IntArrayList kinds = new IntArrayList();
    /**
     * Primary only: where the capacitor banks of an old save stood (M7R item 5, {@link StorageSaveFormats#BANK_CELLS}),
     * now tier-1 energy cells that take the FE above the buffer's capacity at the next fill. Saved; empty once done.
     */
    private final LongArrayList bankCells = new LongArrayList();
    private LongList exits = LongLists.EMPTY_LIST;
    private int[] counts = new int[ModuleKind.count()];
    private @Nullable ClusterStats stats;
    /** Whether the last settle found more blocks than the size cap allows (the rest stay dark). */
    private boolean over;
    /** The size cap at the last settle. */
    private int cap;
    /** What Lib keeps for this block while it is its multiblock's core: saved, restored when the chunk loads. */
    private final MultiblockCore<ControllerMultiblock.State> core = Multiblocks.newCore(ControllerMultiblock.TYPE);
    /** A settle was asked for and runs on the next block tick. Not saved. */
    private boolean settlePending;
    /** This broken core handed its state to another block of the multiblock. Not saved. */
    private boolean handedOver;
    /** Find the multiblock once after loading (an old save, {@link #REDETECT}). */
    private boolean redetect;
    /** Game time the block was placed at; saved, so which controller is in charge survives reloads. */
    private long placedAt = UNPLACED;
    /** On standby as of the last {@link #refreshStatus()}: another controller runs this network. Not saved. */
    private boolean standby;
    private SecuritySettings security = SecuritySettings.DEFAULT;
    /** The network's name (M7L2 row 13), claimed in {@link NetworkNames} when the primary loads; empty before. */
    private String networkName = "";
    private CraftLimits craftLimits = CraftLimits.DEFAULT;
    /** The anchored chunk set may have changed (network or cluster change); worked out on the next tick. */
    private boolean anchorDirty;
    /** Chunks the anchor wanted and holds after its last update; for the info lines. */
    private int anchorWanted;
    private int anchorHeld;
    /** Whether this block's graph node carries Lib's anchor flag (keeps a paused network ticking). */
    private boolean graphAnchored;
    /** The built-in recorders (M7R item 3); a primary's only, the ledger and rules saved with it. */
    private final ControllerRecorders recorders = new ControllerRecorders(this);
    /** The network's alarm panel (M7C item 16); saved with the primary. */
    private final AlarmCenter alarms = new AlarmCenter(this);
    private final RecoveryBin recovery = new RecoveryBin();
    /** Recovery rows whose keys no longer load (a removed mod), saved back unchanged until the mod returns. */
    private List<Tag> keptRecovery = List.of();
    /** The upgrade cards (M7R item 2); a primary's only, saved with it. */
    private final ControllerCards cards = new ControllerCards(this::cardsChanged);
    /**
     * Where cards that no longer fit drop at the next fill ({@link BlockPos#asLong()}): the member broken last, or
     * {@link #NO_PRIMARY} for this block. Not saved.
     */
    private long cardDrop = NO_PRIMARY;
    /**
     * Set while the block is being broken ({@link #preRemoveSideEffects}): handing over makes the network refresh its
     * controllers before this block is gone, and setting this block's status then would put the block back.
     */
    private boolean breaking;
    /** Game time the block loaded at; the anchor only adds chunks for {@link #ANCHOR_GRACE_TICKS} after it. */
    private long loadedAt = Long.MIN_VALUE / 2;
    /** {@link #GLOW_CENTRE}: set by the primary's fill on every block it takes; 0 on a lone block. Saved. */
    private int glowCentre;

    public ControllerBlockEntity(BlockPos pos, BlockState state) {
        super(ControllerContent.CONTROLLER_BLOCK_ENTITY.get(), pos, state);
    }

    /**
     * The buffer's FE changed: marks the chunk unsaved without {@code setChanged}'s neighbour updates. Every network
     * operation pays FE, and those updates were about an eighth of a port operation's time (M7E item D); the block has
     * no comparator output, so its neighbours have nothing to read from them.
     */
    private void energyChanged() {
        Level current = level;
        if (current != null) {
            current.blockEntityChanged(worldPosition);
        }
    }

    /** The primary is the network's controller; a member is a cluster block like a module. */
    @Override
    public Role role() {
        return isPrimary() ? Role.CONTROLLER : Role.OTHER;
    }

    /** Every controller block links to cables and devices; only active ones carry root links. */
    @Override
    public boolean linksOutside() {
        return true;
    }

    @Override
    public boolean sheddingArmed() {
        return sheddingArmed;
    }

    @Override
    public void armShedding() {
        if (!sheddingArmed) {
            sheddingArmed = true;
            setChanged();
        }
    }

    @Override
    public FeBuffer buffer() {
        return buffer;
    }

    /** The primary's buffer endpoint, which is in the network's energy network while the controller is in charge. */
    @Override
    public EnergyEndpoint energyEndpoint() {
        ControllerBlockEntity p = primary();
        return p != null ? p.buffer.endpoint() : buffer.endpoint();
    }

    @Override
    public long placedAt() {
        return placedAt;
    }

    /** Whether this block is its multiblock's primary, which holds the network's state. */
    public boolean isPrimary() {
        return primaryPos == NO_PRIMARY;
    }

    /** The primary block's position ({@link BlockPos#asLong()}); this block's own when it is the primary. */
    public long primaryPos() {
        return isPrimary() ? worldPosition.asLong() : primaryPos;
    }

    /** Whether this member is over its multiblock's size cap and adds nothing. */
    public boolean isDark() {
        return !isPrimary() && darkPart;
    }

    /**
     * The loaded primary of this block's multiblock: this block when it is the primary; null when the primary's chunk
     * is not loaded or the block there is no primary any more. Server side.
     */
    public @Nullable ControllerBlockEntity primary() {
        if (isPrimary()) {
            return this;
        }
        ControllerBlockEntity cached = primaryCache;
        if (cached != null && !cached.isRemoved() && cached.isPrimary()
                && cached.worldPosition.asLong() == primaryPos) {
            return cached;
        }
        primaryCache = null;
        Level current = level;
        BlockPos at = BlockPos.of(primaryPos);
        // The chunk's own lookup: Level.getBlockEntity would make an empty one under a controller block without one.
        if (current != null && current.isLoaded(at)
                && current.getChunkAt(at).getBlockEntity(at,
                        LevelChunk.EntityCreationType.CHECK) instanceof ControllerBlockEntity p
                && p != this && p.isPrimary() && !p.isRemoved()) {
            primaryCache = p;
            return p;
        }
        return null;
    }

    /** Whether this primary counts the block at {@code pos} as its member, active or dark. */
    boolean claims(long pos) {
        return blocks.contains(pos) || darkBlocks.contains(pos);
    }

    /**
     * FE fed into any block of the multiblock, dark ones included, goes where the network's FE goes
     * ({@link NetworkState#energyStore()}): the primary's buffer first, then whatever stores the network adds behind
     * it, like the input of any other device. A block in no network or a controller on standby fills only its own
     * buffer.
     */
    @Override
    public EnergyHandler energyInput() {
        return input;
    }

    /** The store {@link #energyInput()} hands FE to now. */
    private EnergyHandler inputTarget() {
        if (!isPrimary()) {
            // A dark block adds no capacity or links, but its FE input still feeds the controller.
            ControllerBlockEntity p = primary();
            return p != null ? p.inputTarget() : buffer.inputOnly();
        }
        NetworkState current = network();
        if (!standby && current != null) {
            EnergyHandler store = current.energyStore();
            if (store != null) {
                return store;
            }
        }
        return buffer.inputOnly();
    }

    /**
     * The multiblock's stats as of the last fill, card change or load display update; recomputed when config may have
     * changed. The card kinds count the cards in the usable slots, not attached blocks.
     */
    public ClusterStats stats() {
        ClusterStats current = stats;
        if (current == null) {
            if (isPrimary()) {
                int[] all = counts.clone();
                for (CardKind kind : CardKind.values()) {
                    all[kind.module().index()] = cards.count(kind, -1);
                }
                current = ClusterStats.of(1 + blocks.size(), all, ClusterStats.Numbers.fromConfig());
            } else {
                current = ClusterStats.single(ClusterStats.Numbers.fromConfig());
            }
            stats = current;
        }
        return current;
    }

    /**
     * The upgrade card slots (M7R item 2): the primary's hold the network's cards, a member's stay empty. Server side;
     * change them through a menu or {@link ControllerCards#insert}, which recount the stats.
     */
    public ControllerCards cards() {
        return cards;
    }

    /** Installed cards of {@code kind} in the usable slots; more than the config's limit count only up to it. */
    public int cards(CardKind kind) {
        return cards.count(kind, -1);
    }

    /**
     * A card went in or out: the stats are worked out again, the block is saved, and the network looks again at what
     * the cards change (a surge regulator gone lets held-back automation go). Only on a change, never per tick.
     */
    private void cardsChanged() {
        stats = null;
        if (!(level instanceof ServerLevel) || !isPrimary()) {
            return;
        }
        setChanged();
        NetworkState current = network();
        if (current != null && !current.isStandby(this)) {
            current.clusterChanged();
        }
    }

    /**
     * The card slots the owner's team allows for {@code blocks} active blocks: none without the Upgrade Cards research,
     * else {@code controller.cards.*}.
     */
    private int cardSlots(ServerLevel server, int blocks) {
        return ResearchUnlocks.isUnlocked(server, ownerRecord(), ResearchGates.CONTROLLER_CARDS)
                ? ClusterStats.Cards.fromConfig().slots(blocks)
                : 0;
    }

    /** Drops {@code stack} at the block {@code pos} as an item; gamerules do not apply, so no card is lost. */
    private static void drop(ServerLevel server, long pos, ItemStack stack) {
        BlockPos at = BlockPos.of(pos);
        Containers.dropItemStack(server, at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, stack);
    }

    /**
     * Turns the retired card-kind expansion blocks at {@code positions} (a batch amplifier, efficiency core or surge
     * regulator the fill met, from an old cluster or placed from an old item) into cards: each block goes, and its card
     * goes into a usable slot that takes it, or drops where the block was (M7R item 2, no loss).
     */
    private void convertExpansions(ServerLevel server, LongList positions) {
        if (positions.isEmpty()) {
            return;
        }
        ClusterStats.Cards limits = ClusterStats.Cards.fromConfig();
        for (int i = 0; i < positions.size(); i++) {
            BlockPos at = BlockPos.of(positions.getLong(i));
            if (!(server.getBlockEntity(at) instanceof ExpansionBlockEntity expansion)) {
                continue;
            }
            CardKind kind = CardKind.of(expansion.kind());
            if (kind == null) {
                continue;
            }
            server.removeBlock(at, false);
            ItemStack left = cards.insert(new ItemStack(CardContent.item(kind)), limits);
            if (!left.isEmpty()) {
                drop(server, at.asLong(), left);
            }
        }
    }

    /**
     * Moves what the old ledger and alarm module blocks at {@code positions} hold into this controller's recorders (M7R
     * item 3): the ledger rows into the ledger, each alarm's settings as a rule while there is room. Each block gives
     * them up as it hands them over, so a reload or a second fill moves nothing twice; an alarm that finds no free rule
     * keeps its settings until a later fill finds room. The blocks stay, inert.
     */
    private void absorbRecords(ServerLevel server, LongList positions) {
        for (int i = 0; i < positions.size(); i++) {
            if (!(server.getBlockEntity(BlockPos.of(positions.getLong(i))) instanceof ExpansionBlockEntity expansion)) {
                continue;
            }
            LedgerBook<StoredKey<?>> book = expansion.takeOldLedger();
            if (book != null) {
                recorders.ledger().merge(book);
            }
            // Given up only once a rule took it: at the rule cap the module keeps its settings for a later fill.
            AlarmSettings alarm = expansion.oldAlarm();
            if (alarm != null && recorders.addRule(alarm)) {
                expansion.takeOldAlarm();
            }
            // Inert from now on, like every retired module.
            expansion.leave();
        }
    }

    /** No fixed number: every face of an active block that touches a cable or device is a root link (M7R item 1). */
    @Override
    public int rootLinks() {
        return Integer.MAX_VALUE;
    }

    @Override
    public LongList exitNodes() {
        if (exits.isEmpty()) {
            exits = LongLists.singleton(worldPosition.asLong());
        }
        return exits;
    }

    @Override
    public int batchPercent() {
        return stats().batchPercent();
    }

    @Override
    public int energyPercent() {
        return stats().energyPercent();
    }

    @Override
    public int surgeReservePercent() {
        return stats().surgeReservePercent();
    }

    /** Active controller blocks of the multiblock, the primary included; 1 for a member. */
    public int blockCount() {
        return isPrimary() ? 1 + blocks.size() : 1;
    }

    /** The active member blocks as of the last fill, in fill order ({@link BlockPos#asLong()}); do not change it. */
    public LongList blocks() {
        return LongLists.unmodifiable(blocks);
    }

    /** The dark member blocks (over the size cap) as of the last fill; do not change it. */
    public LongList darkBlocks() {
        return LongLists.unmodifiable(darkBlocks);
    }

    /**
     * Modules of {@code kind} an old save still lists (M7R): nothing attaches any more, so the next fill drops them.
     * For migration tests.
     */
    public int expansions(ModuleKind kind) {
        return kind.index() < counts.length ? counts[kind.index()] : 0;
    }

    /** The size cap the owner's research allowed at the last fill. */
    public int cap() {
        return cap;
    }

    /** Whether the last fill found more controller blocks than the size cap allows (the rest stay dark). */
    public boolean overCapacity() {
        return over;
    }

    /** Whether this block is a member of another block's multiblock, so it runs nothing itself. */
    public boolean isIdle() {
        return !isPrimary();
    }

    /**
     * Whether another controller runs this primary's network, so this one does nothing (M7N item 3), as of the last
     * {@link #refreshStatus()}.
     */
    public boolean isStandby() {
        return standby;
    }

    /** Whether the network says another controller is in charge of it now. */
    private boolean standbyNow() {
        NetworkState current = network();
        return isPrimary() && current != null && current.isStandby(this);
    }

    /** What the block should show for the network it is in now. */
    ControllerStatus desiredStatus() {
        if (!isPrimary()) {
            ControllerBlockEntity p = darkPart ? null : primary();
            return p == null ? ControllerStatus.OFF : p.desiredStatus();
        }
        if (standby) {
            return ControllerStatus.ERROR;
        }
        StorageNetwork current = network();
        if (current == null) {
            return ControllerStatus.OFF;
        }
        return switch (current.status()) {
            case PAUSED -> ControllerStatus.OFF;
            case ONLINE -> current.isPowered() ? ControllerStatus.ONLINE : ControllerStatus.OFF;
        };
    }

    @Override
    public void refreshStatus() {
        Level current = level;
        if (current == null || current.isClientSide() || isRemoved() || breaking || !isPrimary()) {
            return;
        }
        boolean nowStandby = standbyNow();
        if (nowStandby != standby) {
            standby = nowStandby;
            // The modules go dark or light up again on the next tick; the alarms stop or look again.
            requestDetect();
            alarms.networkChanged(network());
            recorders.refresh(network());
        }
        BlockState state = getBlockState();
        ControllerStatus desired = desiredStatus();
        // A device leaving as its chunk unloads lands here while this block's chunk may be unloading too: writing then
        // would load that chunk again at once (and at server stop, never let it finish unloading). The status is
        // worked out again when the chunk loads. No shape updates: the status shapes no neighbour, and a shape update
        // reads the neighbours, loading a neighbouring chunk that is not loaded (beside a chunk loaded on its own).
        if (state.getValue(ControllerBlock.STATUS) != desired && current.isLoaded(worldPosition)) {
            current.setBlock(worldPosition, state.setValue(ControllerBlock.STATUS, desired),
                    Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            showMemberStatus(desired);
        }
        // Joins, leaves and rebuilds all pass here: an anchored network's chunks may have changed.
        if (anchorHeld > 0 || anchored()) {
            markAnchorDirty();
        }
    }

    /** The network this primary runs counts members giving {@code service}; 0 for a member block or without one. */
    public int services(NetworkService service) {
        NetworkState current = network();
        return isPrimary() && current != null ? current.serviceCount(service) : 0;
    }

    /** Whether a network anchor is on this primary's network (M7R item 4), so the anchor keeps its chunks. */
    public boolean anchored() {
        return services(NetworkService.ANCHOR) > 0;
    }

    /** Whether a security module is on this primary's network (M7R item 4), so its access rules apply. */
    public boolean secured() {
        return services(NetworkService.SECURITY) > 0;
    }

    /** Shows {@code status} on every loaded active member and OFF on every dark one; each only when it differs. */
    private void showMemberStatus(ControllerStatus status) {
        if (!(level instanceof ServerLevel server)) {
            return;
        }
        for (int i = 0; i < blocks.size(); i++) {
            showStatus(server, BlockPos.of(blocks.getLong(i)), status);
        }
        for (int i = 0; i < darkBlocks.size(); i++) {
            showStatus(server, BlockPos.of(darkBlocks.getLong(i)), ControllerStatus.OFF);
        }
    }

    private static void showStatus(ServerLevel server, BlockPos pos, ControllerStatus status) {
        if (!server.isLoaded(pos)) {
            return;
        }
        BlockState state = server.getBlockState(pos);
        if (state.getBlock() instanceof ControllerBlock && state.getValue(ControllerBlock.STATUS) != status) {
            server.setBlock(pos, state.setValue(ControllerBlock.STATUS, status),
                    Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
    }

    /** Asks for the anchored chunk set to be worked out again on the next tick; several asks cost one. */
    private void markAnchorDirty() {
        if (!anchorDirty) {
            anchorDirty = true;
            requestDetect();
        }
    }

    /**
     * Makes the anchor hold the chunks it should (PRD 7.2, network anchor): with a network anchor on a working
     * controller's network (M7R item 4), the chunks of its blocks and attached modules, then the chunks on the routes
     * of the network's storage devices, energy cells and anchors ({@link NetworkState#anchorChunks}), up to the owner's
     * team's cap; otherwise none. Right after loading with chunks the loader kept, the anchors may not have joined the
     * network yet, so for {@link #ANCHOR_GRACE_TICKS} nothing is released. Also sets Lib's anchor flag on the primary's
     * node, so a network touching an unloaded chunk in {@code pause} mode keeps running. Called from the block's
     * scheduled tick after a change; nothing runs per tick.
     */
    void updateAnchor(ServerLevel server) {
        if (!anchorDirty) {
            return;
        }
        anchorDirty = false;
        NetworkState current = network();
        if (current == null && !isRemoved()) {
            // Between networks (just loaded, or a rebuild): joining one asks again; dropping chunks now could unload
            // the very drives the network is about to take back.
            return;
        }
        boolean active = isPrimary() && !standby && !isRemoved() && current != null && anchored()
                && ServerConfig.ALLOW_ANCHORS.getAsBoolean() && AnchorChunks.cap() > 0
                && StorageModules.NETWORK_ANCHOR.isEnabled();
        int before = anchorHeld;
        long settled = loadedAt + ANCHOR_GRACE_TICKS - server.getGameTime();
        if (!active && settled > 0 && !isRemoved() && isPrimary()) {
            // Just loaded with chunks the loader kept: the network's anchors may still be joining. Look again later.
            anchorDirty = true;
            server.scheduleTick(worldPosition, getBlockState().getBlock(), (int) settled);
            return;
        }
        if (!active || current == null) {
            AnchorChunks.release(server, worldPosition);
            anchorWanted = 0;
            anchorHeld = 0;
            setGraphAnchored(server, false);
            wakeCappedAnchors(before);
            return;
        }
        LongLinkedOpenHashSet wanted = new LongLinkedOpenHashSet();
        wanted.add(ChunkPos.asLong(worldPosition));
        addChunks(blocks, wanted);
        addChunks(darkBlocks, wanted);
        addChunks(members, wanted);
        current.anchorChunks(wanted);
        anchorWanted = wanted.size();
        // Right after loading, the network is still gathering the chunks the anchor keeps: only add then, and look
        // again once the grace period is over, so a half-built network does not release its own drives.
        boolean addOnly = settled > 0;
        anchorHeld = AnchorChunks.update(server, worldPosition, anchorTeam(server), wanted, addOnly);
        setGraphAnchored(server, anchorHeld > 0);
        wakeCappedAnchors(before);
        if (addOnly) {
            anchorDirty = true;
            server.scheduleTick(worldPosition, getBlockState().getBlock(), (int) settled);
        }
    }

    private static void addChunks(LongList positions, LongLinkedOpenHashSet out) {
        for (int i = 0; i < positions.size(); i++) {
            out.add(ChunkPos.asLong(BlockPos.of(positions.getLong(i))));
        }
    }

    /**
     * When this primary now holds fewer chunks than {@code before}, its team may have room again: every loaded primary
     * whose anchor holds less than it wants looks again. Only on a decrease, so a steady network costs nothing.
     */
    private void wakeCappedAnchors(int before) {
        if (anchorHeld >= before) {
            return;
        }
        ControllerBlockEntity[] cores = LOADED.toArray(new ControllerBlockEntity[0]);
        for (ControllerBlockEntity core : cores) {
            if (core != this && !core.isRemoved() && core.anchorHeld < core.anchorWanted) {
                core.markAnchorDirty();
            }
        }
    }

    /** The team whose chunk cap the anchor counts against: the owner's Lib team; the nil UUID when unowned. */
    private UUID anchorTeam(ServerLevel server) {
        UUID team = TeamCaps.team(server, ownerRecord());
        return team != null ? team : ownerRecord().owner();
    }

    private void setGraphAnchored(ServerLevel server, boolean anchored) {
        NetworkType type = NetworkType.byId(networkId()).orElse(null);
        if (anchored != graphAnchored && type != null) {
            graphAnchored = anchored;
            NetworkManager.get(server).setAnchored(type, worldPosition, anchored);
        }
    }

    /** Chunks the anchor holds now; 0 without an active anchor. */
    public int anchoredChunks() {
        return anchorHeld;
    }

    /** Chunks the anchor would hold without the team's cap; 0 without an active anchor. */
    public int anchorWantedChunks() {
        return anchorWanted;
    }

    /**
     * The access rules a security module on the network applies; the defaults until someone edits them. They stay with
     * the controller (M7R item 4): any security module on the network turns them on and opens them.
     */
    public SecuritySettings security() {
        return security;
    }

    /** Replaces the access rules. Server side; the caller checks {@link SecuritySettings#canEdit}. */
    public void setSecurity(SecuritySettings settings) {
        if (!settings.equals(security)) {
            security = settings;
            setChanged();
            // Rules on other networks that this one's access decides check again (M7L2 row 13).
            NetworkNames.changed();
        }
    }

    @Override
    public String networkName() {
        return networkName;
    }

    /**
     * Renames the network to {@code wanted} (cleaned, {@link NetworkNames#clean}); refused when the name is empty or
     * another controller holds it. Server side; the caller checks the player may configure the controller.
     */
    public NetworkNames.Renamed rename(String wanted) {
        if (!(level instanceof ServerLevel server) || !isPrimary()) {
            return NetworkNames.Renamed.SAME;
        }
        NetworkNames names = NetworkNames.get(server.getServer());
        NetworkNames.Renamed result = names.rename(networkName, wanted, server.dimension(), worldPosition.asLong(),
                ownerUuid());
        if (result == NetworkNames.Renamed.DONE) {
            networkName = NetworkNames.clean(wanted);
            setChanged();
            NetworkNames.changed();
        }
        return result;
    }

    private @Nullable UUID ownerUuid() {
        return ownerRecord().isOwned() ? ownerRecord().owner() : null;
    }

    /** Claims {@code wanted} (or a fresh name) for this primary in {@link NetworkNames}. */
    private String claimName(ServerLevel server, String wanted) {
        return NetworkNames.get(server.getServer()).claim(wanted, server.dimension(), worldPosition.asLong(),
                ownerUuid());
    }

    @Override
    public void networkChanged(@Nullable StorageNetwork network) {
        // A rule on another network that names this one finds its network graph again.
        NetworkNames.changed();
        if (level != null && !level.isClientSide() && isPrimary()) {
            NetworkState state = network instanceof NetworkState joined ? joined : null;
            alarms.networkChanged(state);
            recorders.networkChanged(state);
        }
    }

    /** The built-in telemetry history, ledger and redstone alarm rules (M7R item 3); a member's stay empty. */
    public ControllerRecorders recorders() {
        return recorders;
    }

    /**
     * The recorders' saved state changed (a ledger row, a rule): marks the chunk unsaved without {@code setChanged}'s
     * neighbour updates, since the ledger changes with every recorded move.
     */
    public void recordsChanged() {
        Level current = level;
        if (current != null) {
            current.blockEntityChanged(worldPosition);
        }
    }

    /**
     * Whether the network's redstone alarm rules hold one; the controller's blocks give 15 on every side then (the
     * primary and its active members; a dark block gives none).
     */
    public int signal() {
        if (darkPart && !isPrimary()) {
            return 0;
        }
        ControllerBlockEntity p = primary();
        return p != null && p.recorders.output() ? 15 : 0;
    }

    /** The rules' signal changed: the neighbours of the primary and its loaded active members read it again. */
    public void signalChanged() {
        if (!(level instanceof ServerLevel server) || breaking) {
            return;
        }
        Block block = getBlockState().getBlock();
        tellNeighbours(server, worldPosition, block);
        for (int i = 0; i < blocks.size(); i++) {
            tellNeighbours(server, BlockPos.of(blocks.getLong(i)), block);
        }
    }

    /**
     * A block update around {@code at}, unless a chunk it would reach is not loaded: an alarm rule changing as the
     * network leaves while chunks unload lands here, and the update would load them again.
     */
    private static void tellNeighbours(ServerLevel server, BlockPos at, Block block) {
        if (server.hasChunksAt(at.offset(-2, 0, -2), at.offset(2, 0, 2))) {
            server.updateNeighborsAt(at, block);
        }
    }

    /** The network's alarm panel (M7C item 16). Server side; empty on the client. */
    public AlarmCenter alarms() {
        return alarms;
    }

    /** The network's recovery bin (M7C item 20). Server side; empty on the client. */
    public RecoveryBin recovery() {
        return recovery;
    }

    /**
     * Puts the recovery bin's row {@code id} back into {@code network} for {@code player} (M7C item 20); the caller has
     * checked the player may. Returns what moved.
     */
    public long recover(int id, NetworkState network, Player player) {
        if (!(level instanceof ServerLevel server)) {
            return 0;
        }
        long moved = recovery.recover(id, network, player, server.getGameTime());
        if (moved > 0) {
            setChanged();
        }
        return moved;
    }

    /** Keeps what void overflow or a destroyed cell lost in the recovery bin; marks the block changed once per save. */
    @Override
    public void voided(StoredKey<?> key, long amount) {
        if (level instanceof ServerLevel server && recovery.add(key, amount, server.getGameTime())) {
            setChanged();
        }
    }

    @Override
    public void setOwner(OwnerRecord owner) {
        super.setOwner(owner);
        if (level instanceof ServerLevel server && !networkName.isEmpty() && isPrimary()) {
            networkName = claimName(server, networkName);
            NetworkNames.changed();
        }
    }

    @Override
    public CraftLimits craftLimits() {
        return craftLimits;
    }

    /**
     * Replaces the network's limits for automated crafting jobs; a lower number of CPUs kept free may let a waiting job
     * start at once, and logic reading the free CPUs for automation hears it. Server side; the caller checks the player
     * may configure the controller.
     */
    public void setCraftLimits(CraftLimits limits) {
        if (limits.equals(craftLimits)) {
            return;
        }
        craftLimits = limits;
        setChanged();
        if (level instanceof ServerLevel server) {
            JobQueue.limitsChanged(server);
        }
    }

    @Override
    public @Nullable AccessLevel securityLevel(Player player) {
        if (!isPrimary() || !secured()) {
            return null;
        }
        return security.levelFor(player, ownerRecord());
    }

    /**
     * Every few seconds while the network ticks: picks up config changes and refreshes the recorders.
     */
    @Override
    public void refreshLoad(NetworkState network) {
        stats = null;
        if (!(level instanceof ServerLevel server) || !isPrimary() || isRemoved()) {
            return;
        }
        alarms.loadRefresh(server.getGameTime());
        buffer.refreshCapacity();
        recorders.refresh(network);
    }

    /**
     * Fills the multiblock again and settles it now rather than on the next tick (tests and diagnostics). Server side;
     * does nothing on a client.
     */
    public void detectNow() {
        if (level instanceof ServerLevel server && !isRemoved()) {
            ControllerMultiblock.refill(server, worldPosition);
            ControllerBlockEntity target = isPrimary() ? this : primary();
            (target != null ? target : this).detectCluster(server);
        }
    }

    /**
     * Asks the multiblock's core to settle on its next tick; several asks in one tick cost one. A block whose core is
     * not loaded checks itself on its own next tick. Server side.
     */
    public void requestDetect() {
        if (!(level instanceof ServerLevel) || isRemoved()) {
            return;
        }
        ControllerBlockEntity target = isPrimary() ? this : primary();
        (target != null ? target : this).requestSettle();
    }

    /** Has this block settle on its next tick (a core its multiblock, another block its membership). */
    void requestSettle() {
        if (level instanceof ServerLevel server && !isRemoved()) {
            settlePending = true;
            scheduleOwnTick(server);
        }
    }

    /** Schedules this block's own tick. */
    private void scheduleOwnTick(ServerLevel server) {
        Block block = getBlockState().getBlock();
        if (!server.getBlockTicks().hasScheduledTick(worldPosition, block)) {
            server.scheduleTick(worldPosition, block, 1);
        }
    }

    /**
     * The block's scheduled tick: Lib's waiting fill and connections first, then the settle this block asked for (a
     * block that is no core always checks its membership), then the anchor.
     */
    void blockTick(ServerLevel server) {
        ControllerMultiblock.tick(server, worldPosition);
        if (isRemoved()) {
            return;
        }
        // A block placed a tick ago settles before its onLoad has run, as the network may already count it.
        if (settlePending || !isPrimary() || placedAt == UNPLACED) {
            detectCluster(server);
        }
        updateAnchor(server);
    }

    /**
     * Settles the multiblock this block is the core of after Lib changed it ({@link ControllerMultiblock}): the size
     * cap the owner's research allows (Lib lights or darkens members to it), the active and dark members as Lib keeps
     * them, the retired card and recorder expansion blocks next to any member (M7R items 2 and 3), the card slots, the
     * FE in the members' buffers, the status and the glow. Nothing else attaches: network devices (M7R item 4) are
     * network members, so a settle drops the modules an old save still lists. A block that is no core checks its
     * membership.
     */
    void detectCluster(ServerLevel server) {
        if (isRemoved()) {
            return;
        }
        settlePending = false;
        if (!isPrimary()) {
            checkMembership(server);
            return;
        }
        long self = worldPosition.asLong();
        Multiblock<ControllerMultiblock.State> view = ControllerMultiblock.core(server, self);
        if (view == null) {
            checkMembership(server);
            return;
        }
        redetect = false;
        int newCap = researchCap(server, ClusterStats.Size.fromConfig());
        if (view.state().cap() != newCap) {
            view.state().setCap(newCap);
            ControllerMultiblock.updateLimit(server, worldPosition);
        }
        LongArrayList found = new LongArrayList(view.members().size());
        for (LongIterator it = view.members().iterator(); it.hasNext();) {
            long pos = it.nextLong();
            if (pos != self) {
                found.add(pos);
            }
        }
        LongArrayList foundDark = new LongArrayList(view.darkMembers());
        // Card-kind expansion blocks and old ledger and alarm modules next to any block (M7R items 2 and 3).
        LongArrayList toCards = new LongArrayList();
        LongArrayList toRecords = new LongArrayList();
        LongOpenHashSet seen = new LongOpenHashSet();
        boolean keepModules = !standbyNow();
        scanExpansions(server, self, keepModules, seen, toCards, toRecords);
        for (int i = 0; i < found.size(); i++) {
            scanExpansions(server, found.getLong(i), keepModules, seen, toCards, toRecords);
        }
        for (int i = 0; i < foundDark.size(); i++) {
            scanExpansions(server, foundDark.getLong(i), keepModules, seen, toCards, toRecords);
        }
        apply(server, found, foundDark, view.limit(), !foundDark.isEmpty());
        convertExpansions(server, toCards);
        absorbRecords(server, toRecords);
    }

    /** Adds the retired expansion blocks next to the loaded block at {@code pos} that this controller takes. */
    private void scanExpansions(ServerLevel server, long pos, boolean keepModules, LongOpenHashSet seen,
            LongArrayList toCards, LongArrayList toRecords) {
        if (!server.isLoaded(BlockPos.of(pos))) {
            return;
        }
        for (Direction side : SIDES) {
            long next = BlockPos.offset(pos, side);
            BlockPos at = BlockPos.of(next);
            if (!server.isLoaded(at) || !(server.getBlockEntity(at) instanceof ExpansionBlockEntity expansion)
                    || !seen.add(next)) {
                continue;
            }
            ModuleKind kind = expansion.kind();
            if (kind.card() && !foreign(server, expansion)) {
                toCards.add(next);
            } else if (kind.builtIn() && keepModules && expansion.holdsRecords() && !foreign(server, expansion)) {
                toRecords.add(next);
            }
            // Nothing else attaches (M7R items 1 to 5): retired kinds stay inert.
        }
    }

    /**
     * A block's check of its place, after loading or a change. When Lib knows its multiblock it takes that core, and
     * asks the core to settle when the core does not count it yet. When Lib does not know it, it waits while its core's
     * chunk is not loaded or its core has not loaded yet (that load takes it back), and does nothing meanwhile;
     * otherwise it joins again as if placed: it joins the multiblock it touches, merges several or forms its own. A
     * block over the size maximum waits until a fill has room for it.
     */
    private void checkMembership(ServerLevel server) {
        long self = worldPosition.asLong();
        Multiblock<ControllerMultiblock.State> view = ControllerMultiblock.find(server, self);
        if (view != null) {
            if (view.core() == self) {
                if (!isPrimary()) {
                    becomePrimary(server);
                }
                detectCluster(server);
                return;
            }
            ControllerBlockEntity p = ControllerMultiblock.entity(server, view.core());
            if (p != null && (primaryPos != view.core() || !p.claims(self))) {
                p.requestSettle();
            }
            return;
        }
        if (isLoose()) {
            return;
        }
        if (!isPrimary()) {
            BlockPos at = BlockPos.of(primaryPos);
            if (!server.isLoaded(at)) {
                return;
            }
            if (server.getBlockState(at).getBlock() instanceof ControllerBlock) {
                ControllerBlockEntity core = ControllerMultiblock.entity(server, primaryPos);
                if (core == null || !LOADED.contains(core)) {
                    return;
                }
            }
        }
        // Lib's events make this block a member (its new core settles it) or a controller of its own.
        ControllerMultiblock.onPlace(server, worldPosition);
    }

    /** Whether a working primary sits at {@code pos}; one in an unloaded chunk counts as working. */
    private boolean runsCluster(ServerLevel server, long pos) {
        BlockPos at = BlockPos.of(pos);
        if (!server.isLoaded(at)) {
            return true;
        }
        return server.getBlockEntity(at) instanceof ControllerBlockEntity other && other != this && other.isPrimary()
                && !other.standby;
    }

    /** Whether the retired module {@code expansion} is attached to another working controller. */
    private boolean foreign(ServerLevel server, ExpansionBlockEntity expansion) {
        long owner = expansion.core();
        return owner != ExpansionBlockEntity.NO_CORE && owner != worldPosition.asLong() && runsCluster(server, owner);
    }

    /** The attached modules an old save still lists, in order ({@link BlockPos#asLong()}); do not change it. */
    public LongList members() {
        return LongLists.unmodifiable(members);
    }

    private void apply(ServerLevel server, LongArrayList found, LongArrayList foundDark, int newCap, boolean overCap) {
        long self = worldPosition.asLong();
        int newSlots = cardSlots(server, 1 + found.size());
        // Every loaded member points to this core; a controller among them hands its state in.
        syncMembers(server, found, false, newSlots);
        syncMembers(server, foundDark, true, newSlots);
        spreadGlowCentre(server, found, foundDark);
        // Modules an old save lists: nothing attaches any more, so they all go dark.
        for (int i = 0; i < members.size(); i++) {
            release(server, members.getLong(i), self);
        }
        boolean changed = !blocks.equals(found) || !darkBlocks.equals(foundDark) || !members.isEmpty() || cap != newCap
                || over != overCap || cards.usable() != newSlots;
        blocks.clear();
        blocks.addAll(found);
        darkBlocks.clear();
        darkBlocks.addAll(foundDark);
        members.clear();
        kinds.clear();
        cap = newCap;
        over = overCap;
        cards.setUsable(newSlots);
        long dropAt = cardDrop == NO_PRIMARY ? self : cardDrop;
        cardDrop = NO_PRIMARY;
        // Cards in slots the smaller multiblock no longer has move to free slots or drop where it lost the block.
        cards.rehome(ClusterStats.Cards.fromConfig(), stack -> drop(server, dropAt, stack));
        recount();
        pullEnergy(server);
        moveBankEnergy(server);
        if (changed) {
            setChanged();
            NetworkState current = network();
            // A standby controller gives the network nothing, so it needs no new routes.
            if (current != null && !current.isStandby(this)) {
                current.clusterChanged();
            }
            // Rules on other networks that this one's access decides check again.
            NetworkNames.changed();
        }
        refreshStatus();
        showMemberStatus(desiredStatus());
        if (changed && recorders.output()) {
            // Blocks that joined give the rules' signal too.
            signalChanged();
        }
    }

    /**
     * Makes the loaded blocks at {@code positions} members of this core; a block that still holds a controller's state
     * (placed from an item, or merged before Lib's event reached it) hands it in first, with {@code slots} card slots.
     */
    private void syncMembers(ServerLevel server, LongList positions, boolean dark, int slots) {
        long self = worldPosition.asLong();
        for (int i = 0; i < positions.size(); i++) {
            ControllerBlockEntity block = ControllerMultiblock.entity(server, positions.getLong(i));
            if (block == null || block == this || block.isRemoved()) {
                continue;
            }
            if (block.isPrimary()) {
                block.mergeInto(server, this, dark, slots);
            } else if (block.primaryPos != self || block.darkPart != dark) {
                block.primaryPos = self;
                block.darkPart = dark;
                block.primaryCache = null;
                block.stats = null;
                block.setChanged();
            }
        }
    }

    /** This core's member lists, size cap and whether it is over it, from Lib's view. */
    private void refreshMirror(Multiblock<ControllerMultiblock.State> view) {
        long self = worldPosition.asLong();
        blocks.clear();
        for (LongIterator it = view.members().iterator(); it.hasNext();) {
            long pos = it.nextLong();
            if (pos != self) {
                blocks.add(pos);
            }
        }
        darkBlocks.clear();
        darkBlocks.addAll(view.darkMembers());
        cap = view.limit();
        over = !darkBlocks.isEmpty();
        recount();
    }

    /** Whether this block belongs to no controller: Lib let it go, over the size maximum. */
    private boolean isLoose() {
        return primaryPos == worldPosition.asLong();
    }

    /** Lib let this member go (over the size maximum): it belongs to no controller until a fill has room for it. */
    void leftByLib(ServerLevel server) {
        if (isPrimary() || isLoose()) {
            return;
        }
        primaryPos = worldPosition.asLong();
        darkPart = false;
        primaryCache = null;
        stats = null;
        setChanged();
        showStatus(server, worldPosition, ControllerStatus.OFF);
    }

    /** Lib formed a multiblock with this block as its core (split off, or alone after it joined again). */
    void formedByLib(ServerLevel server) {
        if (!isPrimary()) {
            becomePrimary(server);
        }
        requestSettle();
    }

    /**
     * Lib merged this core's multiblock into {@code survivor}'s, whose core is {@code winner}: its cards, records and
     * recovery rows go there now; its FE stays in its buffer until the winner's settle draws it in. Without the
     * winner's block entity (none yet) it keeps everything, and the winner's settle takes it.
     */
    void mergedByLib(ServerLevel server, @Nullable ControllerBlockEntity winner,
            Multiblock<ControllerMultiblock.State> survivor) {
        if (winner == null || !isPrimary()) {
            return;
        }
        mergeInto(server, winner, survivor.darkMembers().contains(worldPosition.asLong()),
                winner.cardSlots(server, survivor.members().size()));
    }

    /**
     * Tells this primary and every loaded block of its multiblock (active and dark) where the multiblock's centre lies,
     * for the face's glow phase; a block whose offset changed re-sends its data so the client re-meshes it. Runs only
     * with a fill.
     */
    private void spreadGlowCentre(ServerLevel server, LongList active, LongList dark) {
        int count = active.size() + dark.size() + 1;
        long x = worldPosition.getX();
        long y = worldPosition.getY();
        long z = worldPosition.getZ();
        for (int i = 0; i < count - 1; i++) {
            long pos = i < active.size() ? active.getLong(i) : dark.getLong(i - active.size());
            x += BlockPos.getX(pos);
            y += BlockPos.getY(pos);
            z += BlockPos.getZ(pos);
        }
        setGlowCentre(glowCentreOf(x, y, z, count, worldPosition));
        for (int i = 0; i < count - 1; i++) {
            long pos = i < active.size() ? active.getLong(i) : dark.getLong(i - active.size());
            BlockPos at = BlockPos.of(pos);
            if (server.isLoaded(at) && server.getBlockEntity(at) instanceof ControllerBlockEntity block) {
                block.setGlowCentre(glowCentreOf(x, y, z, count, at));
            }
        }
    }

    private static int glowCentreOf(long x, long y, long z, int count, BlockPos at) {
        return ControllerFace.packCentre(halfBlocks(x, count, at.getX()), halfBlocks(y, count, at.getY()),
                halfBlocks(z, count, at.getZ()));
    }

    /** The mean of {@code sum / count} minus {@code own}, in half blocks, rounded. */
    private static int halfBlocks(long sum, int count, int own) {
        return (int) Math.round(2.0 * ((double) sum / count - own));
    }

    private void setGlowCentre(int packed) {
        if (glowCentre != packed) {
            glowCentre = packed;
            setChanged();
            if (level != null) {
                level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
            }
        }
    }

    /** The packed offset to the multiblock's centre ({@link ControllerFace#packCentre}); for the model and tests. */
    public int glowCentre() {
        return glowCentre;
    }

    // PLATFORM-LEAK: NeoForge's IBlockEntityExtension hook, read by the controller's face model on the client.
    @Override
    public ModelData getModelData() {
        return ModelData.of(GLOW_CENTRE, glowCentre);
    }

    /** Clients get only the glow centre; everything else stays on the server. */
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putInt(GLOW_CENTRE_KEY, glowCentre);
        return tag;
    }

    @Override
    public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    // PLATFORM-LEAK: NeoForge's IBlockEntityExtension hooks; the default would run loadSaved on the partial tag.
    @Override
    public void handleUpdateTag(CompoundTag portTag, HolderLookup.Provider portRegistries) {
        ValueInput input = TagValueInput.create(PortSaving.reporter(this), portRegistries, portTag);
        readGlowCentre(input);
    }

    @Override
    public void onDataPacket(Connection connection, ClientboundBlockEntityDataPacket portPacket,
            HolderLookup.Provider portRegistries) {
        ValueInput input = TagValueInput.create(PortSaving.reporter(this), portRegistries, portPacket.getTag());
        readGlowCentre(input);
    }

    private void readGlowCentre(ValueInput input) {
        int packed = Nbt.getIntOr(input, GLOW_CENTRE_KEY, 0);
        if (packed != glowCentre) {
            glowCentre = packed;
            if (level != null && level.isClientSide()) {
                requestModelDataUpdate();
                // The server's block update carries an unchanged state, which re-meshes nothing on its own.
                level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_IMMEDIATE);
            }
        }
    }

    /**
     * This block, which held a controller's state, becomes a member of {@code winner}'s multiblock: its cards take free
     * slots of the merged controller ({@code slots}) within each kind's limit or drop here, its ledger rows, alarm
     * rules and recovery rows go to the winner, and its FE stays in its own buffer until the winner's settle draws it
     * in. Its name, settings, alarms and network boards go, like a broken controller's.
     */
    private void mergeInto(ServerLevel server, ControllerBlockEntity winner, boolean dark, int slots) {
        long self = worldPosition.asLong();
        NetworkState current = network();
        if (current != null) {
            // It joins again as a cluster block at the next rebuild.
            current.roleChanging(this);
        }
        if (cards.installed() > 0) {
            ClusterStats.Cards limits = ClusterStats.Cards.fromConfig();
            winner.cards.setUsable(slots);
            cards.takeAll(stack -> {
                ItemStack left = winner.cards.insert(stack, limits);
                if (!left.isEmpty()) {
                    drop(server, self, left);
                }
            });
        }
        // Its ledger rows and alarm rules go to the winner; its history ends.
        recorders.mergeInto(winner.recorders);
        List<RecoveryBin.Row> rows = recovery.saved();
        if (!rows.isEmpty()) {
            List<RecoveryBin.Row> all = new ArrayList<>(winner.recovery.saved());
            all.addAll(rows);
            all.sort(Comparator.comparingLong(RecoveryBin.Row::created));
            winner.recovery.load(all);
            winner.setChanged();
            recovery.load(List.of());
        }
        if (!keptRecovery.isEmpty()) {
            List<Tag> kept = new ArrayList<>(winner.keptRecovery);
            kept.addAll(keptRecovery);
            winner.keptRecovery = kept;
            winner.setChanged();
            keptRecovery = List.of();
        }
        for (int i = 0; i < members.size(); i++) {
            release(server, members.getLong(i), self);
        }
        dropNetworkState(server);
        primaryPos = winner.worldPosition.asLong();
        darkPart = dark;
        primaryCache = null;
        blocks.clear();
        darkBlocks.clear();
        members.clear();
        kinds.clear();
        over = false;
        recount();
        setChanged();
    }

    /** Releases the name, task boards, anchor and settings this block held as a primary. */
    private void dropNetworkState(ServerLevel server) {
        long self = worldPosition.asLong();
        if (!networkName.isEmpty()) {
            NetworkNames.get(server.getServer()).release(networkName, server.dimension(), self);
            NetworkNames.changed();
        }
        TaskBoards.controllerBroken(server.getServer(), server.dimension().location().toString(), self);
        networkName = "";
        security = SecuritySettings.DEFAULT;
        craftLimits = CraftLimits.DEFAULT;
        alarms.load(List.of());
        int before = anchorHeld;
        AnchorChunks.release(server, worldPosition);
        anchorHeld = 0;
        anchorWanted = 0;
        wakeCappedAnchors(before);
    }

    /**
     * This member becomes a controller of its own, with nothing but its own FE and a fresh name: Lib split it off with
     * the blocks it still reaches, or it joined again alone. Its settle finds what it holds.
     */
    private void becomePrimary(ServerLevel server) {
        if (isPrimary()) {
            return;
        }
        NetworkState current = network();
        if (current != null) {
            // It joins again as a controller at the next rebuild.
            current.roleChanging(this);
        }
        primaryPos = NO_PRIMARY;
        primaryCache = null;
        darkPart = false;
        blocks.clear();
        darkBlocks.clear();
        members.clear();
        kinds.clear();
        over = false;
        networkName = claimName(server, "");
        NetworkNames.changed();
        recorders.clear();
        recount();
        setChanged();
        alarms.start();
        recorders.start();
    }

    /**
     * Moves the FE in the members' own buffers, active or dark (from an item they were placed from, or a merged
     * controller's buffer), into this primary's, as far as it has room; what does not fit stays in the member.
     */
    private void pullEnergy(ServerLevel server) {
        pullEnergy(server, blocks);
        // Dark blocks add no capacity, but the FE they hold is not frozen.
        pullEnergy(server, darkBlocks);
    }

    private void pullEnergy(ServerLevel server, LongList from) {
        for (int i = 0; i < from.size(); i++) {
            BlockPos at = BlockPos.of(from.getLong(i));
            if (!server.isLoaded(at) || !(server.getBlockEntity(at) instanceof ControllerBlockEntity block)) {
                continue;
            }
            long held = block.buffer.stored();
            long room = Math.max(0, buffer.capacity() - buffer.stored());
            long moved = Math.min(held, room);
            if (moved > 0) {
                block.buffer.load(held - moved);
                block.setChanged();
                buffer.load(buffer.stored() + moved);
                setChanged();
            }
        }
    }

    /**
     * Moves the FE this primary holds above its capacity into the energy cells that replaced its capacitor banks (M7R
     * item 5), each up to its room; the rest stays here, above the capacity, and is used first. A position whose chunk
     * is not loaded is tried at the next fill; one that holds no energy cell any more is dropped. Runs once per
     * migrated save, so the FE moves exactly once.
     */
    private void moveBankEnergy(ServerLevel server) {
        if (bankCells.isEmpty()) {
            return;
        }
        for (int i = bankCells.size() - 1; i >= 0; i--) {
            BlockPos at = BlockPos.of(bankCells.getLong(i));
            if (!server.isLoaded(at)) {
                continue;
            }
            if (server.getBlockEntity(at) instanceof EnergyCellBlockEntity cell && !cell.isRemoved()) {
                long over = buffer.stored() - buffer.capacity();
                long moved = over > 0 ? cell.cellStore().receive(over) : 0;
                if (moved > 0) {
                    buffer.load(buffer.stored() - moved);
                }
            }
            bankCells.removeLong(i);
            setChanged();
        }
    }

    /** The module at {@code pos} leaves this controller and goes dark, if it is still this controller's. */
    private static void release(ServerLevel server, long pos, long self) {
        BlockPos at = BlockPos.of(pos);
        if (server.isLoaded(at) && server.getBlockEntity(at) instanceof ExpansionBlockEntity expansion
                && expansion.core() == self) {
            expansion.leave();
        }
    }

    /** Exits and stats from the blocks (and the modules an old save still lists, which add nothing). */
    private void recount() {
        int[] newCounts = new int[ModuleKind.count()];
        LongArrayList newExits = new LongArrayList();
        newExits.add(worldPosition.asLong());
        newExits.addAll(blocks);
        for (int i = 0; i < kinds.size(); i++) {
            ModuleKind kind = ModuleKind.byIndex(kinds.getInt(i));
            if (kind != null) {
                newCounts[kind.index()]++;
            }
        }
        counts = newCounts;
        exits = LongLists.unmodifiable(newExits);
        stats = null;
        buffer.refreshCapacity();
        recorders.refreshTelemetry();
    }

    @Override
    public @Nullable NetworkHistory history() {
        return isPrimary() ? recorders.telemetry() : null;
    }

    /** The built-in telemetry history, or null while none is recorded; for tests and info lines. */
    public @Nullable TelemetryRecorder telemetry() {
        return recorders.telemetry();
    }

    /** The size cap the owner's research allows (unowned: every step, as for research checks). */
    private int researchCap(ServerLevel server, ClusterStats.Size size) {
        return size.cap(ResearchUnlocks.isUnlocked(server, ownerRecord(), ResearchGates.CONTROLLER_SIZE_1),
                ResearchUnlocks.isUnlocked(server, ownerRecord(), ResearchGates.CONTROLLER_SIZE_2),
                ResearchUnlocks.isUnlocked(server, ownerRecord(), ResearchGates.CONTROLLER_SIZE_3));
    }

    /**
     * Has every loaded primary whose anchor holds or wants chunks, and for which {@code test} holds, work its chunks
     * out again on its next tick (a config reload, an owner moving to another team). Server thread.
     */
    static void recheckAnchors(Predicate<ControllerBlockEntity> test) {
        ControllerBlockEntity[] cores = LOADED.toArray(new ControllerBlockEntity[0]);
        for (ControllerBlockEntity core : cores) {
            if (!core.isRemoved() && core.isPrimary() && (core.anchorHeld > 0 || core.anchored()) && test.test(core)) {
                core.markAnchorDirty();
            }
        }
    }

    /** Asks every loaded primary for which {@code test} holds to find its multiblock again (research changed). */
    static void redetectLoaded(Predicate<ControllerBlockEntity> test) {
        ControllerBlockEntity[] cores = LOADED.toArray(new ControllerBlockEntity[0]);
        for (ControllerBlockEntity core : cores) {
            if (!core.isRemoved() && core.isPrimary() && test.test(core)) {
                core.requestDetect();
            }
        }
    }

    // PLATFORM-LEAK: NeoForge's IBlockEntityExtension hook, through the base class.
    @Override
    public void onLoad() {
        if (level instanceof ServerLevel server) {
            buffer.refreshCapacity();
            LOADED.add(this);
            boolean placed = placedAt == UNPLACED;
            if (placed) {
                placedAt = server.getGameTime();
                setChanged();
            }
            // A core puts its saved multiblock back (which may merge it with one that took members meanwhile); a
            // placed block is in Lib's index since its onPlace.
            ControllerMultiblock.load(server, worldPosition, core);
            Multiblock<ControllerMultiblock.State> view = ControllerMultiblock.find(server, worldPosition.asLong());
            if (view != null) {
                adopt(server, view);
            }
            if (isPrimary()) {
                String claimed = claimName(server, networkName);
                if (!claimed.equals(networkName)) {
                    networkName = claimed;
                    setChanged();
                }
                NetworkNames.changed();
                alarms.start();
                recorders.start();
                graphAnchored = false;
                if (!AnchorChunks.held(server, worldPosition).isEmpty()) {
                    // Loaded with chunks the loader kept for its anchor (a restart): hold on to every chunk for a
                    // while, then settle. The anchors join the network only once their chunks load.
                    loadedAt = server.getGameTime();
                    anchorDirty = false;
                    markAnchorDirty();
                }
                if (placed || redetect || view == null) {
                    // Placed, an old save, or a core Lib does not know (its saved multiblock is gone): its tick
                    // settles it or finds it.
                    requestSettle();
                }
            }
            // A member checks once that its core counts it, or waits for its core to load; Lib writes the
            // connections of a block loaded without them (an old save) on this tick too.
            scheduleOwnTick(server);
        }
        super.onLoad();
    }

    /**
     * Takes this block's place from Lib's {@code view} as it loads: a core gets its member lists; a member its core. A
     * block that still holds a controller's state (placed from an item next to a multiblock) hands it to the core.
     */
    private void adopt(ServerLevel server, Multiblock<ControllerMultiblock.State> view) {
        long self = worldPosition.asLong();
        if (view.core() == self) {
            if (!isPrimary()) {
                becomePrimary(server);
            }
            refreshMirror(view);
            return;
        }
        boolean dark = view.darkMembers().contains(self);
        ControllerBlockEntity owner = ControllerMultiblock.entity(server, view.core());
        if (isPrimary() && owner != null) {
            mergeInto(server, owner, dark, owner.cardSlots(server, view.members().size()));
        } else {
            primaryPos = view.core();
            darkPart = dark;
            primaryCache = null;
        }
        stats = null;
    }

    @Override
    public void setRemoved() {
        if (!unloading && !isRemoved() && !PortSaving.skippingSideEffects()) {
            preRemoveSideEffects(worldPosition, getBlockState());
        }
        LOADED.remove(this);
        super.setRemoved();
        if (level instanceof ServerLevel) {
            // Unloaded or broken: rules naming this network see it as unavailable (or gone) from now on.
            NetworkNames.changed();
        }
    }

    private boolean unloading;

    @Override
    public void onChunkUnloaded() {
        unloading = true;
        // A core takes its multiblock out of Lib's index; it is inactive until the chunk loads again.
        core.onChunkUnloaded();
        super.onChunkUnloaded();
    }

    /**
     * The block is being broken (from the block's {@code onRemove}, before Lib hears of it): a member's cards that lose
     * their slot drop where it was.
     */
    void beginBreak() {
        breaking = true;
        if (!isPrimary()) {
            ControllerBlockEntity p = primary();
            if (p != null) {
                p.cardDrop = worldPosition.asLong();
            }
        }
    }

    /**
     * Broken (not unloaded). Lib has already handed a core's state to a loaded member ({@link #handOverByLib}) or let a
     * member go; what is left here: without a hand-over the item keeps the FE, the name and the settings, the cards
     * drop and the old modules go dark. A block entity replaced while the block stays (data put back) changes nothing.
     */
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (!(level instanceof ServerLevel server)) {
            return;
        }
        if (!breaking && server.getBlockState(worldPosition).getBlock() instanceof ControllerBlock) {
            return;
        }
        breaking = true;
        if (!isPrimary()) {
            return;
        }
        long self = worldPosition.asLong();
        for (int i = 0; i < members.size(); i++) {
            release(server, members.getLong(i), self);
        }
        members.clear();
        kinds.clear();
        if (!handedOver) {
            // Broken, not unloaded: the name is free again (the dropped item keeps it for when it is placed again).
            NetworkNames.get(server.getServer()).release(networkName, server.dimension(), self);
            // The network's own task boards go with it (M7C item 15); a controller placed elsewhere starts without.
            TaskBoards.controllerBroken(server.getServer(), server.dimension().location().toString(), self);
            // The last block: its cards drop with it.
            cards.takeAll(stack -> drop(server, self, stack));
            recorders.stop();
        }
        blocks.clear();
        darkBlocks.clear();
        // A broken controller keeps nothing loaded.
        int before = anchorHeld;
        AnchorChunks.release(server, worldPosition);
        anchorHeld = 0;
        wakeCappedAnchors(before);
    }

    /**
     * Whether breaking this block hands the network's state to another block of the multiblock (Lib's core with a
     * loaded member), so its item must carry none of it. Vanilla computes drops before the removal on some paths
     * ({@code Level.destroyBlock}) and after it on others (a player's break, after {@link #handOverByLib}), so the item
     * data asks this instead of relying on the removal having run. Server side.
     */
    public boolean handsOver() {
        if (handedOver || !isPrimary() || !(level instanceof ServerLevel server)) {
            return false;
        }
        long self = worldPosition.asLong();
        Multiblock<ControllerMultiblock.State> view = ControllerMultiblock.core(server, self);
        return view != null && (anyLoaded(server, view.members(), self) || anyLoaded(server, view.darkMembers(), self));
    }

    /** Whether a member of {@code positions} other than {@code self} is loaded: Lib hands the core to the first. */
    private static boolean anyLoaded(ServerLevel server, LongCollection positions, long self) {
        for (LongIterator it = positions.iterator(); it.hasNext();) {
            long pos = it.nextLong();
            if (pos != self && server.isLoaded(BlockPos.of(pos))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Lib handed this broken core to {@code successor}, the first loaded member of {@code view}: its whole state goes
     * there: FE, placement time (so the network keeps its controller), owner, name, settings, alarms, recovery rows,
     * cards and network boards. This block keeps nothing, so its item is a plain one. Every loaded member points to the
     * successor at once; the successor settles after Lib's fill, which splits off what the break cut off.
     */
    void handOverByLib(ServerLevel server, ControllerBlockEntity successor,
            Multiblock<ControllerMultiblock.State> view) {
        long self = worldPosition.asLong();
        long to = successor.worldPosition.asLong();
        for (int i = 0; i < members.size(); i++) {
            release(server, members.getLong(i), self);
        }
        members.clear();
        kinds.clear();
        NetworkState current = successor.network();
        if (current != null) {
            current.roleChanging(successor);
        }
        successor.primaryPos = NO_PRIMARY;
        successor.primaryCache = null;
        successor.darkPart = false;
        successor.buffer.load(successor.buffer.stored() + buffer.stored());
        buffer.load(0);
        successor.sheddingArmed = sheddingArmed;
        successor.placedAt = placedAt;
        successor.setOwner(ownerRecord());
        successor.security = security;
        successor.craftLimits = craftLimits;
        successor.alarms.load(List.copyOf(alarms.alarms()));
        successor.recovery.load(recovery.saved());
        successor.keptRecovery = keptRecovery;
        // The history, the ledger and the alarm rules go on in the successor.
        recorders.handOver(successor.recorders);
        // The cards move with the state, in the same slots while they work; the successor's settle finds slots for
        // the smaller multiblock and drops what does not fit where this block was.
        successor.cards.setUsable(cards.usable());
        for (int i = 0; i < cards.getContainerSize(); i++) {
            successor.cards.getItems().set(i, cards.getItem(i));
            cards.getItems().set(i, ItemStack.EMPTY);
        }
        successor.cardDrop = self;
        successor.refreshMirror(view);
        repoint(server, successor.blocks, self, to);
        repoint(server, successor.darkBlocks, self, to);
        NetworkNames names = NetworkNames.get(server.getServer());
        names.release(networkName, server.dimension(), self);
        successor.networkName = successor.claimName(server, networkName);
        NetworkNames.changed();
        String dimension = server.dimension().location().toString();
        TaskBoards.controllerMoved(server.getServer(), dimension, self, to);
        networkName = "";
        security = SecuritySettings.DEFAULT;
        craftLimits = CraftLimits.DEFAULT;
        recovery.load(List.of());
        keptRecovery = List.of();
        alarms.load(List.of());
        handedOver = true;
        successor.setChanged();
        successor.alarms.start();
        successor.recorders.start();
        successor.requestSettle();
    }

    private static void repoint(ServerLevel server, LongList positions, long from, long to) {
        for (int i = 0; i < positions.size(); i++) {
            ControllerBlockEntity block = ControllerMultiblock.entity(server, positions.getLong(i));
            if (block != null && block.primaryPos == from) {
                block.primaryPos = to;
                block.primaryCache = null;
                block.setChanged();
            }
        }
    }

    /**
     * At a glance: the channels in use against what the root links carry, as a bar; a dark block or a standby
     * controller says so instead. The energy bar is the network's, in MU ("∞" with a creative source); it replaces
     * Lib's bar for the controller's own buffer.
     */
    @Override
    public void addGlance(BlockInfoRequest request, BlockInfoSink sink) {
        if (!isPrimary() && darkPart) {
            ControllerBlockEntity p = primary();
            sink.line(Component.translatable(ControllerContent.DARK_KEY, InfoFormat.number(p == null ? 0 : p.cap)));
            return;
        }
        ControllerBlockEntity p = isPrimary() ? this : primary();
        if (p == null) {
            return;
        }
        if (p.standby) {
            sink.line(Component.translatable(ControllerContent.STANDBY_KEY));
            return;
        }
        NetworkState current = p.network();
        if (current != null) {
            NetworkInfo.channels(current.channelsHeld(), current.rootCapacity(), current.channelsInfinite(), sink);
            EnergyInfo.bar(sink, current.storedEnergy(), current.energyCapacity(), current.powerLimitless());
        }
    }

    /** With details: which block is primary, then the primary's size, modules, anchor, recorders and security. */
    @Override
    public void addDetails(BlockInfoRequest request, BlockInfoSink sink) {
        if (!isPrimary()) {
            ControllerBlockEntity p = primary();
            BlockPos at = BlockPos.of(primaryPos);
            if (!darkPart) {
                sink.line(Component.translatable(ControllerContent.MEMBER_KEY,
                        at.getX() + " " + at.getY() + " " + at.getZ()));
            }
            if (p != null && !darkPart) {
                p.addControllerInfo(request, sink);
            }
        } else if (!standby) {
            addControllerInfo(request, sink);
        }
    }

    /** The network's energy in MU: stored of capacity ("∞" with a creative source), then its flows. */
    private static void addEnergyInfo(NetworkState state, BlockInfoSink sink) {
        if (state.powerLimitless()) {
            Component unlimited = Component.translatable(EnergyInfo.UNLIMITED_KEY);
            sink.line(Component.translatable(EnergyInfo.STORED_KEY, unlimited, unlimited));
        } else {
            sink.line(Component.translatable(EnergyInfo.STORED_KEY, InfoFormat.number(state.storedEnergy()),
                    InfoFormat.number(state.energyCapacity())));
        }
        state.energyNetwork()
                .ifPresent(network -> EnergyInfo.network(network.readout(), BlockInfoRequest.Detail.BRIEF, sink));
    }

    /** The primary's own lines: size, modules, anchor, recorder, wireless range and security. */
    private void addControllerInfo(BlockInfoRequest request, BlockInfoSink sink) {
        sink.line(Component.translatable(ControllerContent.CLUSTER_KEY, InfoFormat.number(blockCount()),
                InfoFormat.number(cap)));
        if (over) {
            sink.line(Component.translatable(ControllerContent.OVER_CAP_KEY));
        }
        NetworkState energy = network();
        if (energy != null && request.detail() == BlockInfoRequest.Detail.FULL) {
            addEnergyInfo(energy, sink);
        }
        if (cards.usable() > 0) {
            sink.line(Component.translatable(CardContent.INFO_KEY, InfoFormat.number(cards.installed()),
                    InfoFormat.number(cards.usable())));
        }
        if (request.detail() == BlockInfoRequest.Detail.FULL) {
            ExpansionContent.addModuleInfo(stats(), sink);
        }
        if (anchored()) {
            sink.line(Component.translatable(
                    anchorHeld < anchorWanted ? ExpansionContent.ANCHOR_CAPPED_KEY : ExpansionContent.ANCHOR_KEY,
                    InfoFormat.number(anchorHeld), InfoFormat.number(anchorWanted),
                    InfoFormat.number(AnchorChunks.cap())));
        }
        TelemetryRecorder recording = recorders.telemetry();
        if (recording != null && request.detail() == BlockInfoRequest.Detail.FULL) {
            sink.line(Component.translatable(ExpansionContent.TELEMETRY_KEY, InfoFormat.number(recording.size()),
                    InfoFormat.number(recording.capacity()), InfoFormat.number(recording.sampleTicks() / 20)));
        }
        if (request.detail() == BlockInfoRequest.Detail.FULL && StorageServerConfig.RECORD_LEDGER.getAsBoolean()) {
            LedgerBook<StoredKey<?>> book = recorders.ledger().book();
            sink.line(Component.translatable(RecordTexts.LEDGER_INFO, InfoFormat.number(book.rows()),
                    InfoFormat.number(StorageServerConfig.LEDGER_MAX_ROWS.getAsInt()), InfoFormat.number(book.days())));
        }
        if (!recorders.rules().isEmpty()) {
            sink.line(Component.translatable(RecordTexts.ALARM_INFO, InfoFormat.number(recorders.rules().size()),
                    InfoFormat.number(recorders.holding())));
        }
        int wireless = WirelessCoverage.range(this);
        if (wireless > 0) {
            sink.line(Component.translatable(SignalContent.WIRELESS_RANGE_KEY, InfoFormat.number(wireless)));
        }
        if (secured()) {
            sink.line(Component.translatable(ExpansionContent.SECURITY_KEY,
                    InfoFormat.number(security.players().size() + security.teams().size())));
        }
    }

    /**
     * The block's item data ({@link dev.silencebound.maxtech.storage.network.StorageDeviceBlock} drops it): the FE in
     * this block's buffer, and the name and settings of a controller's only block. A primary that hands its state to
     * another block of the multiblock gives none of it, whether the drops are worked out before the removal
     * ({@code Level.destroyBlock}, explosions) or after it (a player's break, when {@link #handOverByLib} has run).
     */
    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        if (handsOver()) {
            return;
        }
        if (buffer.stored() > 0) {
            components.set(ModDataComponents.CONTROLLER_ENERGY.get(), buffer.stored());
            components.set(ModDataComponents.ENERGY_IN_MU.get(), true);
        }
        if (!security.equals(SecuritySettings.DEFAULT)) {
            components.set(ModDataComponents.NETWORK_SECURITY.get(), security);
        }
        if (!craftLimits.equals(CraftLimits.DEFAULT)) {
            components.set(ModDataComponents.CRAFT_LIMITS.get(), craftLimits);
        }
        if (!networkName.isEmpty()) {
            components.set(ModDataComponents.NETWORK_NAME.get(), networkName);
        }
        if (!recorders.rules().isEmpty()) {
            components.set(ModDataComponents.ALARM_RULES.get(), recorders.ruleSettings());
        }
    }

    /**
     * Placed from an item: its FE goes into this block's buffer (a member's primary pulls it in at its next fill); the
     * name and settings apply only to a block that is its own primary.
     */
    @Override
    protected void applyImplicitComponents(BlockEntity.DataComponentInput portInput) {
        DataComponentHolder components = ComponentInputs.holder(portInput::get);
        super.applyImplicitComponents(portInput);
        if (components.get(ModDataComponents.CONTROLLER_ENERGY.get()) != null) {
            buffer.load(ItemEnergy.get(components, ModDataComponents.CONTROLLER_ENERGY.get()));
        }
        SecuritySettings rules = components.get(ModDataComponents.NETWORK_SECURITY.get());
        CraftLimits limits = components.get(ModDataComponents.CRAFT_LIMITS.get());
        String name = components.get(ModDataComponents.NETWORK_NAME.get());
        List<AlarmSettings> alarmRules = components.get(ModDataComponents.ALARM_RULES.get());
        if (!isPrimary()) {
            return;
        }
        if (alarmRules != null) {
            recorders.setRules(alarmRules);
        }
        if (rules != null) {
            security = rules;
        }
        if (limits != null) {
            craftLimits = limits;
        }
        if (name != null) {
            networkName = NetworkNames.clean(name);
            if (level instanceof ServerLevel server && !isRemoved()) {
                // Placed from a named item after onLoad claimed a fresh name: take the item's name if it is free.
                networkName = claimName(server, networkName);
                NetworkNames.changed();
            }
        }
    }

    @Override
    protected void saveAdditional(CompoundTag portTag, HolderLookup.Provider portRegistries) {
        ValueOutput output = TagValueOutput.wrap(PortSaving.reporter(this), portRegistries, portTag);
        super.saveAdditional(portTag, portRegistries);
        output.putLong(ENERGY, buffer.stored());
        output.putBoolean(SHEDDING_ARMED, sheddingArmed);
        if (!isPrimary()) {
            output.putLong(PRIMARY, primaryPos);
            output.putBoolean(DARK_PART, darkPart);
        }
        // Lib's record of the multiblock while this block is its core: members, dark members, placed time, the cap.
        core.save(SaveViews.output(output));
        // ValueOutput has no long arrays; the codec writes a long array tag.
        output.store(MEMBERS, Codec.LONG_STREAM, LongStream.of(members.toLongArray()));
        output.putIntArray(KINDS, kinds.toIntArray());
        if (!bankCells.isEmpty()) {
            output.store(StorageSaveFormats.BANK_CELLS, Codec.LONG_STREAM, LongStream.of(bankCells.toLongArray()));
        }
        if (redetect) {
            output.putBoolean(REDETECT, true);
        }
        if (placedAt != UNPLACED) {
            output.putLong(PLACED_AT, placedAt);
        }
        if (!security.equals(SecuritySettings.DEFAULT)) {
            output.store(SECURITY, SecuritySettings.CODEC, security);
        }
        if (!craftLimits.equals(CraftLimits.DEFAULT)) {
            output.store(CRAFT_LIMITS, CraftLimits.CODEC, craftLimits);
        }
        if (!networkName.isEmpty()) {
            output.putString(NETWORK_NAME, networkName);
        }
        if (!alarms.alarms().isEmpty()) {
            output.store(ALARMS, Alarm.CODEC.listOf(), List.copyOf(alarms.alarms()));
        }
        if (!recovery.isEmpty() || !keptRecovery.isEmpty()) {
            output.store(RECOVERY, RECOVERY_CODEC, KeptList.of(recovery.saved(), keptRecovery));
        }
        cards.save(output);
        recorders.save(output);
        if (cards.usable() > 0) {
            output.putInt(CARD_SLOTS, cards.usable());
        }
        if (glowCentre != 0) {
            output.putInt(GLOW_CENTRE_KEY, glowCentre);
        }
    }

    @Override
    protected void loadSaved(ValueInput input) {
        super.loadSaved(input);
        buffer.load(Nbt.getLongOr(input, ENERGY, 0L));
        sheddingArmed = Nbt.getBooleanOr(input, SHEDDING_ARMED, false);
        if (level == null) {
            // Only a chunk load keeps the place in a multiblock and the placement time; block data put on a placed
            // block (an item) does not.
            primaryPos = Nbt.getLongOr(input, PRIMARY, NO_PRIMARY);
            darkPart = Nbt.getBooleanOr(input, DARK_PART, false);
            placedAt = Nbt.getLongOr(input, PLACED_AT, UNPLACED);
            glowCentre = Nbt.getIntOr(input, GLOW_CENTRE_KEY, 0);
            core.load(SaveViews.input(input));
            // Lib restores the multiblock when the block entity is in a level; until then the lists come from the save.
            blocks.clear();
            darkBlocks.clear();
            ControllerMultiblock.Saved saved = input
                    .read(ControllerMultiblock.SAVED_KEY, ControllerMultiblock.Saved.CODEC).orElse(null);
            if (isPrimary() && saved != null && saved.core() == worldPosition.asLong()) {
                for (int i = 0; i < saved.members().size(); i++) {
                    if (saved.members().getLong(i) != saved.core()) {
                        blocks.add(saved.members().getLong(i));
                    }
                }
                darkBlocks.addAll(saved.dark());
                cap = saved.limit();
                over = !darkBlocks.isEmpty();
            }
        }
        members.clear();
        kinds.clear();
        bankCells.clear();
        if (isPrimary()) {
            bankCells.addElements(0, readLongs(input, StorageSaveFormats.BANK_CELLS));
            long[] savedMembers = readLongs(input, MEMBERS);
            int[] savedKinds = Nbt.getIntArray(input, KINDS).orElse(new int[0]);
            for (int i = 0; i < savedMembers.length && i < savedKinds.length; i++) {
                // A deleted kind (the priority router and burst buffer, the status crown and light strip) or one
                // from a later version: drop the module, keep the rest. It held no items, so nothing is lost.
                // Retired kinds stay listed until the next settle lets them go.
                if (ModuleKind.byIndex(savedKinds[i]) == null) {
                    LOGGER.debug("Controller at {} drops a saved module of unknown kind {}", worldPosition,
                            savedKinds[i]);
                    continue;
                }
                members.add(savedMembers[i]);
                kinds.add(savedKinds[i]);
            }
        }
        redetect = Nbt.getBooleanOr(input, REDETECT, false);
        security = input.read(SECURITY, SecuritySettings.CODEC).orElse(SecuritySettings.DEFAULT);
        craftLimits = input.read(CRAFT_LIMITS, CraftLimits.CODEC).orElse(CraftLimits.DEFAULT);
        networkName = NetworkNames.clean(Nbt.getStringOr(input, NETWORK_NAME, ""));
        alarms.load(input.read(ALARMS, Alarm.CODEC.listOf()).orElse(List.of()));
        KeptList<RecoveryBin.Row> rows = input.read(RECOVERY, RECOVERY_CODEC).orElse(KeptList.of(List.of()));
        keptRecovery = rows.kept();
        recovery.load(rows.known());
        cards.load(input);
        cards.setUsable(Nbt.getIntOr(input, CARD_SLOTS, 0));
        recorders.load(input);
        recount();
    }

    private static long[] readLongs(ValueInput input, String key) {
        return input.read(key, Codec.LONG_STREAM).map(LongStream::toArray).orElse(new long[0]);
    }

    /** Takes FE into {@link #inputTarget()}; gives none back. */
    private final class CoreInput implements EnergyHandler {
        @Override
        public long getAmountAsLong() {
            return inputTarget().getAmountAsLong();
        }

        @Override
        public long getCapacityAsLong() {
            return inputTarget().getCapacityAsLong();
        }

        @Override
        public int insert(int amount, TransactionContext transaction) {
            TransferPreconditions.checkNonNegative(amount);
            int inserted = inputTarget().insert(amount, transaction);
            NetworkState network = network();
            if (network != null) {
                // The network's received FE (display panels), whichever store took it.
                network.countReceived(inserted, transaction);
            }
            return inserted;
        }

        @Override
        public int extract(int amount, TransactionContext transaction) {
            TransferPreconditions.checkNonNegative(amount);
            return 0;
        }
    }

    /**
     * The controller's MU store, an endpoint of its network's energy network while the controller is in charge:
     * capacity and per-tick input from the multiblock's stats, the capacity refreshed on load, on each fill and on each
     * insert. The input per tick is shared by what the energy network's pass puts in (generators) and what FE inputs
     * insert: inserts get what the pass's flow leaves of it. The insert allowance counts every insert of the current
     * game tick, committed or not, so a rolled-back insert still uses it up; that only errs towards taking less.
     */
    private static final class TickLimitedBuffer extends EndpointBuffer {
        private final ControllerBlockEntity owner;
        private long tick = Long.MIN_VALUE;
        private long takenThisTick;

        TickLimitedBuffer(ControllerBlockEntity owner) {
            super(0, 0, 0, 0, 0, EnergyPriority.DEFAULT, owner::energyChanged);
            this.owner = owner;
        }

        private long now() {
            Level current = owner.level;
            return current == null ? 0 : current.getGameTime();
        }

        /** Takes the capacity from the stats, which follow config (not loaded at construction) and the multiblock. */
        void refreshCapacity() {
            ClusterStats stats = owner.stats();
            setCapacity(stats.bufferMu());
            setRates(stats.inputPerTick(), 0);
        }

        @Override
        public long getCapacityAsLong() {
            // Room checks (inserts and the owner's own receive) go through here, so a buffer used before onLoad
            // still has its capacity.
            refreshCapacity();
            return super.getCapacityAsLong();
        }

        @Override
        protected long insertLimit() {
            long now = now();
            if (now != tick) {
                tick = now;
                takenThisTick = 0;
            }
            return Math.max(0, owner.stats().inputPerTick() - takenThisTick - endpoint().received());
        }

        @Override
        public int insert(int amount, TransactionContext transaction) {
            int inserted = super.insert(amount, transaction);
            takenThisTick += inserted;
            return inserted;
        }

        @Override
        protected long extractLimit() {
            return 0;
        }
    }
}
