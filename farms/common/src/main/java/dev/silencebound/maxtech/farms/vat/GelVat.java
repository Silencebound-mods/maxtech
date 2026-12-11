package dev.silencebound.maxtech.farms.vat;

import dev.silencebound.maxtech.lib.api.save.SaveViews;
import com.mojang.serialization.Codec;
import dev.silencebound.maxtech.farms.booster.Boosters;
import dev.silencebound.maxtech.farms.booster.CatalystItem;
import dev.silencebound.maxtech.farms.breeding.BreedingParent;
import dev.silencebound.maxtech.farms.breeding.BridgeHold;
import dev.silencebound.maxtech.farms.breeding.GeneBridges;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.lab.LabNetwork;
import dev.silencebound.maxtech.farms.machine.MachineDisplay;
import dev.silencebound.maxtech.farms.lab.LabPass;
import dev.silencebound.maxtech.farms.lab.LabSpecimen;
import dev.silencebound.maxtech.farms.lab.MobRolls;
import dev.silencebound.maxtech.farms.lab.TraitRuns;
import dev.silencebound.maxtech.farms.research.FarmsGate;
import dev.silencebound.maxtech.farms.research.FarmsGates;
import dev.silencebound.maxtech.farms.sampler.SamplerItem;
import dev.silencebound.maxtech.farms.specimen.Animals;
import dev.silencebound.maxtech.farms.specimen.DangerClass;
import dev.silencebound.maxtech.farms.specimen.DangerClasses;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import dev.silencebound.maxtech.farms.specimen.SpecimenKind;
import dev.silencebound.maxtech.lib.api.filter.SlotFilter;
import dev.silencebound.maxtech.lib.api.info.BlockInfoSink;
import dev.silencebound.maxtech.lib.api.machine.MachineLabel;
import dev.silencebound.maxtech.lib.api.machine.RedstoneControl;
import dev.silencebound.maxtech.lib.api.machine.RedstoneMode;
import dev.silencebound.maxtech.lib.api.multiblock.Need;
import it.unimi.dsi.fastutil.longs.LongCollection;
import it.unimi.dsi.fastutil.longs.LongIterator;
import net.minecraft.network.chat.Component;
import dev.silencebound.maxtech.lib.api.inventory.ItemSlots;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.research.Gate;
import dev.silencebound.maxtech.lib.api.research.Waiters;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.api.security.Owned;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import dev.silencebound.maxtech.lib.api.transfer.PortFilter;
import dev.silencebound.maxtech.lib.api.upgrade.UpgradeKind;
import dev.silencebound.maxtech.lib.api.upgrade.UpgradeSlots;
import dev.silencebound.maxtech.lib.shim.saving.Nbt;
import dev.silencebound.maxtech.lib.shim.saving.PortSaving;
import dev.silencebound.maxtech.lib.shim.saving.TagValueInput;
import dev.silencebound.maxtech.lib.shim.saving.TagValueOutput;
import dev.silencebound.maxtech.lib.shim.saving.ValueInput;
import dev.silencebound.maxtech.lib.shim.saving.ValueOutput;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;
import org.jspecify.annotations.Nullable;

/**
 * The gel vat (Farms PRD 5.3): a {@link VatControllerBlock} and a cage of {@link VatCageBlock}s, one multiblock
 * ({@link VatCage}) that holds one mob specimen, four upgrade slots, a drop filter and a rate ({@link RateMode}), with
 * a screen ({@link VatMenu}) that opens from any of its blocks. This object is the multiblock's state: Lib keeps it
 * with the controller, which saves it ({@link #CODEC}); when the controller breaks the specimen and cards drop and the
 * controller's item keeps the filter and rate. The vat forms only with one controller at the lower centre of a side of
 * a filled box (owner 2026-12-06), and says otherwise what it lacks ({@link #need}). It never ticks and does no work
 * itself: with a lab tube beside any of its blocks it joins that lab ({@link LabNetwork}) as a {@link LabSpecimen},
 * whose rolls task rolls ({@link MobRolls}) the specimen's mob loot table once per cycle and puts the drops the filter
 * passes into the lab hub's output; the drops it does not pass are discarded (PRD 9), and the cycle costs the same
 * either way. A vat beside two lab networks belongs to the first that took it. Server thread only.
 * <p>
 * Size (owner 2026-12-05): the vat runs only while its cage is a filled box exactly the specimen's {@link VatSize}
 * ({@link VatSizes}); a mob over {@code vat.maxSize} fits only shrunk, with a shrink card in the vat. Otherwise it
 * idles and says what it needs ({@link #need}); a cycle that was running starts again once it fits.
 * <p>
 * Research (Farms PRD 5.4, 6) is checked for the team of the player who placed the vat ({@link #ownerRecord()}): a
 * specimen whose danger class the team has not researched pauses the vat, which then waits on Lib's {@link Waiters}
 * until the team completes it, and an upgrade card the team has not researched counts nothing. The lab asks once per
 * pass ({@link #refreshResearch}); the answers are kept in {@link FarmsGate.Cache}s, so asking allocates nothing. A vat
 * nobody placed has no team and passes only with research off.
 */
public final class GelVat implements Owned, LabSpecimen, BreedingParent {
    /** The specimen slot. */
    public static final int SPECIMEN = 0;
    /** The first of the upgrade slots. */
    public static final int UPGRADE_FIRST = 1;
    /** Upgrade slots per vat (FM2 decision, 2026-11-29). */
    public static final int UPGRADES = 4;
    /** The catalyst slot, the first booster slot ({@link Boosters}). */
    public static final int CATALYST = UPGRADE_FIRST + UPGRADES;
    /** The climate card slot. */
    public static final int CLIMATE = CATALYST + Boosters.CLIMATE;
    /** All slots. */
    public static final int SIZE = CATALYST + Boosters.COUNT;
    /** Ghost slots of the drop filter. */
    public static final int FILTER_SLOTS = 8;
    /** Tag slots of the drop filter. */
    public static final int FILTER_TAGS = 4;
    /**
     * The slots' shape, from which a client menu builds its empty copy too: one specimen, and upgrade slots that take
     * one gel vat upgrade card each ({@link VatUpgrades#SLOTS}), then the booster slots.
     */
    public static final ItemSlots.Builder SHAPE = Boosters.shape(
            ItemSlots.builder(SIZE).input(SPECIMEN, SPECIMEN + 1, GelVat::accepts).limit(SPECIMEN, SPECIMEN + 1, 1)
                    .input(UPGRADE_FIRST, CATALYST, VatUpgrades.SLOTS::accepts).limit(UPGRADE_FIRST, CATALYST, 1),
            CATALYST);
    /** A new vat's filter: an empty deny list, which passes every drop. */
    public static final SlotFilter<ItemKey> NO_FILTER = SlotFilter.items(FILTER_SLOTS, FILTER_TAGS);

    private static final Codec<SlotFilter<ItemKey>> FILTER_CODEC = SlotFilter.codec(ResourceTypes.ITEM, FILTER_SLOTS,
            FILTER_TAGS);
    private static final String ITEMS = "items";
    private static final String FILTER = "filter";
    private static final String NEXT_ROLL = "next_roll";
    private static final String RATE_MODE = "rate_mode";
    private static final String BOOSTING = "boosting";
    private static final String PLACED_AT = "placed_at";
    /** How far the mob was built, in thousandths, so a stopped vat shows the same frozen point after a reload. */
    private static final String BUILD = "build";
    /** The placing player's UUID; the same key and form as the owner FM2's first builds saved. */
    private static final String OWNER = "owner";
    private static final String DISPLAY = "display";
    private static final String REDSTONE = "redstone";
    private static final String LABEL = "label";

    /** Lang key of the line for a cage of the wrong size; args: the mob, the size it needs. */
    public static final String NEEDS_SIZE_KEY = "gui.maxtech_farms.gel_vat.need.size";
    /** Lang key of the line for a mob over the size cap without a shrink card; args: the mob, the cap. */
    public static final String NEEDS_SHRINK_KEY = "gui.maxtech_farms.gel_vat.need.shrink";
    /** Lang key of the line for a cage that two or more controllers reach. */
    public static final String NEEDS_ONE_CONTROLLER_KEY = "gui.maxtech_farms.gel_vat.need.one_controller";
    /** Lang key of the line for a controller off the lower centre of the side it faces out of. */
    public static final String NEEDS_CONTROLLER_PLACE_KEY = "gui.maxtech_farms.gel_vat.need.controller_place";
    /**
     * How Lib saves the vat with its core: the vat's own tag. A loaded vat keeps the tag until it knows its level
     * ({@link #attach}), since items need the level's registries.
     */
    public static final Codec<GelVat> CODEC = CompoundTag.CODEC.xmap(GelVat::loaded, GelVat::saved);

    private final ItemSlots slots = SHAPE.build(this::slotChanged);
    /** The upgrade slots' totals, summed again after a slot change, a load or a config reload. */
    private final UpgradeSlots upgrades = VatUpgrades.SLOTS.over(slots, UPGRADE_FIRST);
    private SlotFilter<ItemKey> filter = NO_FILTER;
    private @Nullable LabNetwork lab;
    /**
     * The never-spawned mob the vat rolls loot as (the loot context's killed entity), made on the first roll and
     * dropped when the specimen changes; null before that.
     */
    private @Nullable Entity rollEntity;
    /**
     * Whether {@link #rollEntity} was looked up for the current specimen, so a mob that cannot be made is not retried.
     */
    private boolean rollEntityKnown;
    /**
     * Game time of the specimen's next roll, or -1 before its first cycle starts. Saved with the vat so a reload goes
     * on mid-cycle, but never put on the vat's dropped item: a placed vat starts a fresh cycle.
     */
    private long nextRoll = -1;
    /** The rate the player chose; {@link #rateMode()} is the one the vat runs at. */
    private RateMode chosenRate = RateMode.NORMAL;
    /** How the vat shows in the world: its hologram panel and inside view. */
    private MachineDisplay display = MachineDisplay.DEFAULT;
    /** The player's label for the vat. */
    private MachineLabel label = MachineLabel.NONE;
    /** The redstone mode and the signal at the controller, read there (owner 2026-12-08). */
    private final RedstoneControl redstone = new RedstoneControl(this::markChanged, this::redstoneChanged, true);
    /**
     * Whether the vat's current cycle runs boosted, as the lab decided when it started; saved with the cycle (and, like
     * it, not put on the dropped item), so a reload pays the rate the cycle ran at.
     */
    private boolean boosting;
    /** Game time the vat was first loaded, saved, so a lab's vats keep their order; -1 until then. */
    private long placedAt = -1;
    /**
     * Whether {@link #growth} and {@link #strength} were read from the specimen since it last changed; the lab reads
     * them every pass, so they are kept.
     */
    private boolean numbersKnown;
    private int growth = Specimen.MIN_VALUE;
    private int strength = Specimen.MIN_VALUE;
    private int gain = Specimen.MIN_VALUE;
    /** The specimen's traits as a mask of their bits. */
    private int traits;
    private final TraitRuns traitRuns = new TraitRuns(this::markChanged);
    /**
     * Who placed the vat. {@code setPlacedBy} takes any player, so a FakePlayer or block placer owns the vat it places;
     * a vat placed by a dispenser or {@code /setblock} has no owner and stays locked while research is on.
     */
    private OwnerRecord owner = OwnerRecord.UNOWNED;
    /** Whether the fields below were set since the slots, the owner or the vat's level last changed. */
    private boolean researchKnown;
    /** The gate of the specimen's danger class; null when the class needs no research or there is no specimen. */
    private FarmsGate.@Nullable Cache classGate;
    /** The gate of the card in each upgrade slot; null for a slot without a card that needs research. */
    private final FarmsGate.@Nullable Cache[] cardGates = new FarmsGate.Cache[UPGRADES];
    private boolean classLocked;
    /** The gate of the rate the vat is set to (the pack's locked one, else the player's); null for Normal. */
    private FarmsGate.@Nullable Cache rateGate;
    /** Whether the owner's team has not researched the rate the vat is set to: it runs Normal then. */
    private boolean rateLocked;
    /** Whether the owner's team has not researched the experience store: the vat's kills store none. */
    private boolean xpLocked;
    private final FarmsGate.Cache xpGate = FarmsGates.XP_STORE.cache();
    /** The config generation the rate gate was resolved for, since a pack may lock another rate. */
    private int rateGeneration;
    /** One bit per upgrade slot whose card the owner's team has not researched. */
    private int lockedCards;
    /** The totals of the cards that are not locked, summed while {@link #lockedCards} is not 0. */
    private boolean gatedTotalsKnown;
    private int gatedGeneration;
    private int gatedSpeed;
    private int gatedKills;
    private int gatedPlayerKill;
    /**
     * The gates the vat waits on with {@link Waiters}: the class's, one per locked card, the rate's and the experience
     * store's; null where none.
     */
    private final @Nullable Gate[] waitingOn = new Gate[UPGRADES + 3];
    private final @Nullable Gate[] wanted = new Gate[UPGRADES + 3];
    private final Runnable researchWake = this::researchMayHaveChanged;
    /** The level, from the first event or load that names it; null before. */
    private @Nullable ServerLevel level;
    /** The core's position ({@code BlockPos.asLong()}), as Lib last said; meaningless while {@link #level} is null. */
    private long core;
    /** False once the vat's last block broke or it merged into another vat. */
    private boolean alive = true;
    /** The Gene Bridge that breeds from this vat now, if any; the vat pauses meanwhile. */
    private final BridgeHold bridgeHold = new BridgeHold();
    /** The saved tag, read when the level is known; null once read or for a new vat. */
    private @Nullable CompoundTag pending;
    /** The cage's bounds as of the last change: lowest corner and size in blocks. */
    private int minX;
    private int minY;
    private int minZ;
    private int sizeX = 1;
    /** Whether the bounds came from the cage yet. */
    private boolean boundsKnown;
    private int sizeY = 1;
    private int sizeZ = 1;
    /** Whether the cage's blocks fill its bounds. */
    private boolean box = true;
    /** The way the controller faces, as of the last change. */
    private Direction facing = Direction.NORTH;
    /** Whether Lib lets the vat work: false while another controller reaches its cages. */
    private boolean formed = true;
    /** Whether the controller sits at the lower centre of the side it faces out of. */
    private boolean controllerPlaced = true;
    /** Whether {@link #fits}, {@link #needed} and {@link #oversized} were worked out since the last change. */
    private boolean sizeKnown;
    private int sizeGeneration;
    private int tagGeneration;
    private int sizeCap;
    /** The size the specimen needs; null without a specimen that can be rolled. */
    private @Nullable VatSize needed;
    /** Whether the specimen is over the cap and no shrink card is in the vat. */
    private boolean oversized;
    private boolean fits;
    /** What the cage last showed ({@link VatLook}); -1 before. */
    private int shownLook = -1;
    /** What the vat's hologram panel shows, as last sent with the look. */
    private final VatPanel panel = new VatPanel();

    /** A new, empty vat; Lib makes one for every new cage. */
    public GelVat() {
    }

    private static GelVat loaded(CompoundTag tag) {
        GelVat vat = new GelVat();
        vat.pending = tag.copy();
        return vat;
    }

    private CompoundTag saved() {
        CompoundTag tag = pending;
        if (tag != null) {
            return tag.copy();
        }
        ServerLevel current = level;
        return current == null ? new CompoundTag() : save(current.registryAccess());
    }

    /**
     * Lib's event or the core's load says where the vat is: its level and core. Reads a loaded vat's tag the first
     * time. Called by {@link VatCage} only.
     */
    void attach(ServerLevel at, long corePos) {
        level = at;
        core = corePos;
        CompoundTag tag = pending;
        if (tag != null) {
            pending = null;
            load(tag, at.registryAccess());
        }
        if (placedAt < 0) {
            placedAt = at.getGameTime();
        }
    }

    /** The core's position; the vat's own position for ordering and its mob. */
    public BlockPos corePos() {
        return BlockPos.of(core);
    }

    /** The core's position as a {@code BlockPos.asLong()} value. */
    public long core() {
        return core;
    }

    @Override
    public long anchorPos() {
        return core;
    }

    /** Rolls only while the redstone mode lets it run, and while {@link MobRolls#readyToRoll} says so. */
    @Override
    public boolean readyToRoll(LabPass pass) {
        return !bridgeHold.held() && MobRolls.readyToRoll(this, pass)
                && (redstone.pulseRunning() || redstone.tryStartRun());
    }

    @Override
    public BridgeHold bridgeHold() {
        return bridgeHold;
    }

    @Override
    public void bridgeHoldChanged() {
        changed();
        wakeBridges();
    }

    /** Wakes the Gene Bridges on the cage's faces: one may wait for this vat's specimen, hold or forming. */
    private void wakeBridges() {
        ServerLevel at = level;
        if (at != null && boundsKnown) {
            GeneBridges.parentChanged(at, minX, minY, minZ, minX + sizeX - 1, minY + sizeY - 1, minZ + sizeZ - 1);
        }
    }

    /** In Pulse a cycle ends its run, and a waiting pulse starts the next one. */
    @Override
    public boolean continueCycle() {
        if (redstone.mode() != RedstoneMode.PULSE) {
            return true;
        }
        redstone.runEnded();
        return redstone.tryStartRun();
    }

    @Override
    public int cycleTicks(LabPass pass) {
        return MobRolls.cycleTicks(this, pass);
    }

    @Override
    public boolean quote(LabPass pass) {
        return MobRolls.quote(this, pass);
    }

    @Override
    public int successChance(LabPass pass) {
        return MobRolls.successChance(this, pass);
    }

    @Override
    public void succeed(LabPass pass) {
        MobRolls.succeed(this, pass);
    }

    /** The level the vat is in, once known. */
    public Optional<ServerLevel> level() {
        return Optional.ofNullable(level);
    }

    /** Whether the vat still exists: false once its last block broke or it merged into another vat. */
    @Override
    public boolean isAlive() {
        return alive;
    }

    /**
     * The cage changed: its bounds, read from {@code members} ({@code BlockPos.asLong()} values), the way its
     * controller faces and whether Lib lets it work ({@code formed}: false while another controller reaches its cages).
     * Asks the size again and tells the lab. Called by {@link VatCage} only.
     */
    void reshaped(LongCollection members, Direction controllerFacing, boolean formedNow) {
        facing = controllerFacing;
        formed = formedNow;
        int x0 = Integer.MAX_VALUE;
        int y0 = Integer.MAX_VALUE;
        int z0 = Integer.MAX_VALUE;
        int x1 = Integer.MIN_VALUE;
        int y1 = Integer.MIN_VALUE;
        int z1 = Integer.MIN_VALUE;
        int count = 0;
        for (LongIterator it = members.iterator(); it.hasNext();) {
            long pos = it.nextLong();
            int x = BlockPos.getX(pos);
            int y = BlockPos.getY(pos);
            int z = BlockPos.getZ(pos);
            x0 = Math.min(x0, x);
            y0 = Math.min(y0, y);
            z0 = Math.min(z0, z);
            x1 = Math.max(x1, x);
            y1 = Math.max(y1, y);
            z1 = Math.max(z1, z);
            count++;
        }
        if (count == 0) {
            return;
        }
        boundsKnown = true;
        minX = x0;
        minY = y0;
        minZ = z0;
        sizeX = x1 - x0 + 1;
        sizeY = y1 - y0 + 1;
        sizeZ = z1 - z0 + 1;
        box = (long) sizeX * sizeY * sizeZ == count;
        controllerPlaced = isLowerCentre(BlockPos.getX(core), BlockPos.getY(core), BlockPos.getZ(core), facing);
        sizeKnown = false;
        // The bounds travel with the look, and the core may have moved: send it again.
        shownLook = -1;
        markChanged();
        changed();
        wakeBridges();
    }

    /**
     * Whether a block at ({@code x}, {@code y}, {@code z}) facing {@code side} sits at the lower centre of the bounds'
     * side it faces out of: the bottom layer, that side's outer row, the middle across it. For a box one block wide
     * every side's centre is that block.
     */
    private boolean isLowerCentre(int x, int y, int z, Direction side) {
        if (y != minY) {
            return false;
        }
        return switch (side) {
            case NORTH -> z == minZ && 2 * x == 2 * minX + sizeX - 1;
            case SOUTH -> z == minZ + sizeZ - 1 && 2 * x == 2 * minX + sizeX - 1;
            case WEST -> x == minX && 2 * z == 2 * minZ + sizeZ - 1;
            case EAST -> x == minX + sizeX - 1 && 2 * z == 2 * minZ + sizeZ - 1;
            default -> false;
        };
    }

    /** Whether the cage's blocks fill their bounds. */
    public boolean isBox() {
        return box;
    }

    /** The way the vat faces: out of the side its controller sits in, the way the controller's screen faces. */
    public Direction facing() {
        return facing;
    }

    /** Whether the vat's controller is its only one: false while another controller reaches its cages. */
    public boolean hasOneController() {
        return formed;
    }

    /** Whether the controller sits at the lower centre of the side it faces out of. */
    public boolean isControllerPlaced() {
        return controllerPlaced;
    }

    /** Whether the vat is formed: one controller, at the lower centre of a side, in a filled box. */
    public boolean isFormedBox() {
        return formed && controllerPlaced && box;
    }

    /** The cage's size across x, in blocks. */
    public int sizeX() {
        return sizeX;
    }

    /** The cage's height, in blocks. */
    public int sizeY() {
        return sizeY;
    }

    /** The cage's size across z, in blocks. */
    public int sizeZ() {
        return sizeZ;
    }

    /** The cage's lowest corner. */
    public BlockPos minCorner() {
        return new BlockPos(minX, minY, minZ);
    }

    /**
     * Whether the cage is the box its specimen needs, so the lab may roll it; false without a specimen. Worked out
     * again after a change of the slots, the cage, the config or the tags; otherwise a few comparisons.
     */
    public boolean fits() {
        checkSize();
        return fits;
    }

    /** The size the specimen needs, shrunk with a card; empty without a specimen that can be rolled. */
    public Optional<VatSize> neededSize() {
        checkSize();
        return Optional.ofNullable(needed);
    }

    /** Whether the specimen is over {@code vat.maxSize} and the vat holds no shrink card. */
    public boolean isOversized() {
        checkSize();
        return oversized;
    }

    private void checkSize() {
        int generation = FarmsServerConfig.generation();
        int tags = VatSizes.generation();
        if (sizeKnown && sizeGeneration == generation && tagGeneration == tags) {
            return;
        }
        sizeKnown = true;
        sizeGeneration = generation;
        tagGeneration = tags;
        sizeCap = FarmsServerConfig.vatMaxSize();
        boolean before = fits;
        EntityType<?> type = mobType(specimen()).orElse(null);
        Specimen data = SpecimenItem.data(specimen());
        VatSize size = null;
        boolean over = false;
        if (type != null && data != null) {
            float[] hitbox = VatSizes.hitbox(data, type);
            size = VatSize.of(hitbox[0], hitbox[1]);
            if (!size.fits(sizeCap)) {
                size = VatSize.shrunk(hitbox[0], hitbox[1], sizeCap);
                over = upgrades.total(VatUpgrades.SHRINK) <= 0;
            }
        }
        needed = size;
        oversized = over;
        fits = size != null && !over && isFormedBox() && size.matches(sizeX, sizeY, sizeZ);
        if (before && !fits) {
            // A box broken mid-cycle: the specimen starts a fresh cycle once the vat fits again.
            setNextRoll(-1);
        }
    }

    /**
     * What the vat lacks for its specimen, as a line of Lib's multiblock preview ("Enderman needs 1x1x3", "Giant needs
     * a shrink card"); empty when it fits or holds no specimen.
     */
    public Optional<Need> need() {
        if (!formed) {
            return Optional.of(Need.of(NEEDS_ONE_CONTROLLER_KEY, BlockInfoSink.Tone.BAD));
        }
        if (!controllerPlaced) {
            return Optional.of(Need.of(NEEDS_CONTROLLER_PLACE_KEY, BlockInfoSink.Tone.WARN));
        }
        checkSize();
        VatSize size = needed;
        if (size == null || fits) {
            return Optional.empty();
        }
        Component mob = mobType(specimen()).map(EntityType::getDescription).orElse(Component.empty());
        if (oversized) {
            return Optional.of(Need.of(NEEDS_SHRINK_KEY, BlockInfoSink.Tone.WARN, mob, sizeCap));
        }
        return Optional.of(Need.of(NEEDS_SIZE_KEY, BlockInfoSink.Tone.WARN, mob, size.text()));
    }

    /** Something the lab or the cage's look depends on changed: the lab looks again and the cage shows it. */
    private void changed() {
        LabNetwork current = lab;
        if (current != null && current.isAlive()) {
            current.vatChanged();
        }
        refreshLook();
    }

    /**
     * Shows the vat's state on its cage, the collar's tone and whether gel fills it, and the values of its hologram
     * panel ({@link VatPanel}), sent with the core block when either changed. Called after every change of the vat,
     * when the lab's state may have changed and when the lab sets a cycle's time.
     */
    @Override
    public void refreshLook() {
        ServerLevel current = level;
        if (current == null || !alive || pending != null) {
            return;
        }
        VatStatus status = VatStatus.of(this);
        int look = VatLook.of(this, status);
        int buildBefore = panel.build();
        boolean panelChanged = panel.update(this, status, current.getGameTime());
        if (panel.build() != buildBefore) {
            markChanged();
        }
        if (look != shownLook || panelChanged) {
            shownLook = look;
            VatCage.showLook(current, this, panelChanged);
        }
    }

    /** What the vat's hologram panel shows, as of the last {@link #refreshLook}. */
    public VatPanel panel() {
        return panel;
    }

    /** The look as last shown ({@link VatLook}); 0 before. */
    int shownLook() {
        return Math.max(0, shownLook);
    }

    private void markChanged() {
        ServerLevel current = level;
        BlockPos at = BlockPos.of(core);
        if (current != null && current.isLoaded(at)) {
            current.blockEntityChanged(at);
        }
    }

    /** The biome tag the vat's climate card records, null without one ({@link Boosters#climate}). */
    public @Nullable TagKey<Biome> climate() {
        return Boosters.climate(slots, CLIMATE);
    }

    /** The tier of the catalyst in the vat's catalyst slot, 0 for none. */
    public int catalystTier() {
        return CatalystItem.tierOf(slots.stack(CATALYST));
    }

    /** Whether the vat's catalyst opens drops in its mob's loot: it holds one, and the loot has conditional drops. */
    public boolean catalystOpens() {
        ServerLevel server = level;
        return server != null && catalystTier() > 0 && MobRolls.opensWithCatalyst(this, server);
    }

    /** The vat's slots: the specimen ({@link #SPECIMEN}), the upgrades and the boosters. */
    public ItemSlots slots() {
        return slots;
    }

    /** The specimen in the vat, possibly empty; live, read only. */
    @Override
    public ItemStack specimen() {
        return slots.stack(SPECIMEN);
    }

    /**
     * Whether {@code stack} can go into a vat: a specimen item of a mob that exists, is not a boss ({@code c:bosses})
     * and is not an animal ({@link Animals}; animals belong in stalls, owner 2026-12-10). An animal's mob specimen
     * sampled before stalls came keeps running in the vat it is in; only putting one in is refused.
     */
    public static boolean accepts(ItemStack stack) {
        EntityType<?> type = mobType(stack).orElse(null);
        return type != null && !Animals.isAnimal(type);
    }

    /** Puts one of {@code stack} in when the vat is empty and takes it; returns whether it went in. */
    public boolean insert(ItemStack stack) {
        if (!specimen().isEmpty() || slots.unknown(SPECIMEN) || !accepts(stack)) {
            return false;
        }
        setSpecimen(stack.copyWithCount(1));
        return true;
    }

    /** Takes the specimen out; empty when there is none. */
    public ItemStack take() {
        ItemStack taken = specimen().copy();
        if (!taken.isEmpty()) {
            setSpecimen(ItemStack.EMPTY);
        }
        return taken;
    }

    /** Replaces the specimen (one item or empty) and tells the lab; for the block, loading and GameTests. */
    public void setSpecimen(ItemStack stack) {
        if (slots.unknown(SPECIMEN)) {
            slots.discardUnknown(SPECIMEN);
        }
        slots.set(SPECIMEN, stack.isEmpty() ? ItemStack.EMPTY : stack.copyWithCount(1));
    }

    private void slotChanged(int slot) {
        markChanged();
        if (slot >= CATALYST) {
            // A booster changes the loot only, which each success reads from the slot: nothing else looks again, so a
            // catalyst's wear per cycle costs no more than the save.
            return;
        }
        numbersKnown = false;
        upgrades.invalidate();
        gatedTotalsKnown = false;
        researchKnown = false;
        sizeKnown = false;
        if (slot != SPECIMEN) {
            // An upgrade changed: the lab looks again, so a shorter cycle starts now; the running cycle is kept
            // otherwise and pays the upgrades in the vat when it ends.
            changed();
            return;
        }
        rollEntity = null;
        rollEntityKnown = false;
        nextRoll = -1;
        traitRuns.reset();
        changed();
        wakeBridges();
    }

    /** Game time the vat was first loaded; -1 before. Orders a lab's vats. */
    @Override
    public long placedAt() {
        return placedAt;
    }

    /** The drop filter: drops it does not pass are discarded. */
    public SlotFilter<ItemKey> filter() {
        return filter;
    }

    /** Replaces the drop filter (one of {@link #FILTER_SLOTS} and {@link #FILTER_TAGS}); the screen's edits. */
    public void setFilter(SlotFilter<ItemKey> value) {
        if (!value.hasShape(FILTER_SLOTS, FILTER_TAGS)) {
            throw new IllegalArgumentException(
                    "A gel vat filter has " + FILTER_SLOTS + " slots and " + FILTER_TAGS + " tags, got " + value);
        }
        if (!value.equals(filter)) {
            filter = value;
            markChanged();
        }
    }

    /** Whether the filter passes every drop (an empty deny list), so the lab need not test drops at all. */
    public boolean keepsEveryDrop() {
        return filter.mode() == PortFilter.Mode.DENY && filter.isBlank();
    }

    /**
     * The mob whose loot the vat rolls, made once per specimen and never added to the level, at the vat's position;
     * null when the vat is empty or the specimen's mob cannot be made (removed mod, disabled feature).
     */
    public @Nullable Entity rollEntity(ServerLevel level) {
        if (rollEntityKnown) {
            return rollEntity;
        }
        rollEntityKnown = true;
        EntityType<?> type = mobType(specimen()).orElse(null);
        Entity made = type == null ? null : type.create(level);
        if (made != null) {
            made.setPos(minX + sizeX / 2.0, minY, minZ + sizeZ / 2.0);
        }
        rollEntity = made;
        return made;
    }

    /** The danger class of the specimen's mob; null for an empty vat or a mob that cannot be rolled. */
    public @Nullable DangerClass dangerClass() {
        ServerLevel server = level;
        if (server == null) {
            return null;
        }
        Entity mob = rollEntity(server);
        return mob == null ? null : DangerClasses.classOf(mob.getType());
    }

    /** The specimen's stability, 0 for an empty vat. */
    public int stability() {
        Specimen data = SpecimenItem.data(specimen());
        return data == null ? 0 : data.stability();
    }

    /** The vat's upgrade slots on Lib's upgrade api, with their cached totals. */
    public UpgradeSlots upgrades() {
        return upgrades;
    }

    /**
     * Cycle speed in percent of the speed upgrades in the vat's slots, stacked by bonus; 100 for none. Like the kills
     * and the player-kill chance, without the cards the owner's team has not researched.
     */
    public int speedPercent() {
        return gatedTotals() ? gatedSpeed : (int) upgrades.total(VatUpgrades.SPEED);
    }

    /** Kills per cycle of the batch upgrades in the vat's slots, added up; 1 for none. */
    public int kills() {
        return gatedTotals() ? gatedKills : (int) upgrades.total(VatUpgrades.BATCH);
    }

    /**
     * Chance in percent per kill of each player-kill drop, from the player-kill upgrades in the vat's slots; 0 for
     * none.
     */
    public int playerKillPercent() {
        return gatedTotals() ? gatedPlayerKill : (int) upgrades.total(VatUpgrades.PLAYER_KILL);
    }

    @Override
    public OwnerRecord ownerRecord() {
        return owner;
    }

    /** Sets who owns the vat, the player who placed it; research is checked for that player's team. */
    public void setOwner(OwnerRecord value) {
        if (!value.equals(owner)) {
            owner = value;
            researchKnown = false;
            stopWaiting();
            markChanged();
            changed();
        }
    }

    /**
     * Asks research again for the specimen's danger class and the cards in the upgrade slots, for the lab's pass and
     * the screen; a pass that changes nothing compares a few fields per gated card and allocates nothing. A vat whose
     * class or card is locked waits on {@link Waiters} and has its lab look again when the team may have the unlock.
     * Returns whether the specimen's class is researched (true without a specimen).
     */
    public boolean refreshResearch(ServerLevel level) {
        int generation = FarmsServerConfig.generation();
        if (!researchKnown || rateGeneration != generation) {
            researchKnown = true;
            rateGeneration = generation;
            resolveGates();
        }
        FarmsGate.Cache danger = classGate;
        boolean locked = danger != null && !danger.test(level, owner);
        int cards = 0;
        wanted[0] = locked && danger != null ? danger.gate().deciding(level.getServer()) : null;
        for (int i = 0; i < UPGRADES; i++) {
            FarmsGate.Cache card = cardGates[i];
            if (card != null && !card.test(level, owner)) {
                cards |= 1 << i;
                wanted[i + 1] = card.gate().deciding(level.getServer());
            } else {
                wanted[i + 1] = null;
            }
        }
        FarmsGate.Cache rate = rateGate;
        boolean rateOff = rate != null && !rate.test(level, owner);
        wanted[UPGRADES + 1] = rateOff && rate != null ? rate.gate().deciding(level.getServer()) : null;
        boolean noXp = !xpGate.test(level, owner);
        wanted[UPGRADES + 2] = noXp ? xpGate.gate().deciding(level.getServer()) : null;
        xpLocked = noXp;
        if (rateOff != rateLocked) {
            rateLocked = rateOff;
            // The running cycle was timed at the other rate: the next pass starts a fresh one.
            setNextRoll(-1);
        }
        if (locked && !classLocked) {
            // A cycle that was running is dropped: once researched, the specimen starts a fresh one.
            setNextRoll(-1);
        }
        classLocked = locked;
        if (cards != lockedCards) {
            lockedCards = cards;
            gatedTotalsKnown = false;
        }
        waitOn();
        return !locked;
    }

    /** Whether the owner's team has not researched the specimen's danger class, as last asked. */
    public boolean isClassLocked() {
        ensureResearch();
        return classLocked;
    }

    /**
     * One bit per upgrade slot (bit 0 is the first) whose card the owner's team has not researched, as last asked; such
     * a card counts nothing.
     */
    public int lockedCards() {
        ensureResearch();
        return lockedCards;
    }

    /** Asks research when the slots or the owner changed since the last time; between passes nothing else does. */
    private void ensureResearch() {
        ServerLevel server = level;
        if (!researchKnown && server != null) {
            refreshResearch(server);
        }
    }

    /** Picks the gates of the specimen's class and of each slot's card. */
    // Gates are one object per unlock id.
    @SuppressWarnings("ReferenceEquality")
    private void resolveGates() {
        DangerClass danger = dangerClass();
        FarmsGate ofClass = danger == null ? null : FarmsGates.ofClass(danger);
        FarmsGate.Cache current = classGate;
        if (ofClass == null) {
            classGate = null;
        } else if (current == null || current.gate() != ofClass) {
            classGate = ofClass.cache();
        }
        FarmsGate ofRate = FarmsGates.ofRate(setRate());
        FarmsGate.Cache rate = rateGate;
        if (ofRate == null) {
            rateGate = null;
        } else if (rate == null || rate.gate() != ofRate) {
            rateGate = ofRate.cache();
        }
        for (int i = 0; i < UPGRADES; i++) {
            FarmsGate ofCard = slots.stack(UPGRADE_FIRST + i).getItem() instanceof VatUpgradeItem card
                    ? FarmsGates.ofCard(card.kind(), card.tier())
                    : null;
            FarmsGate.Cache cache = cardGates[i];
            if (ofCard == null) {
                cardGates[i] = null;
            } else if (cache == null || cache.gate() != ofCard) {
                cardGates[i] = ofCard.cache();
            }
        }
    }

    /**
     * Whether a card is locked, so the totals are the vat's own sums over the other cards instead of the upgrade
     * slots'; sums them again after a change of the locked cards or the config.
     */
    private boolean gatedTotals() {
        ensureResearch();
        if (lockedCards == 0) {
            return false;
        }
        int generation = FarmsServerConfig.generation();
        if (!gatedTotalsKnown || gatedGeneration != generation) {
            gatedTotalsKnown = true;
            gatedGeneration = generation;
            gatedSpeed = (int) gatedTotal(VatUpgrades.SPEED);
            gatedKills = (int) gatedTotal(VatUpgrades.BATCH);
            gatedPlayerKill = (int) gatedTotal(VatUpgrades.PLAYER_KILL);
        }
        return true;
    }

    /** {@code kind}'s total over the cards that are not locked, as Lib's upgrade slots sum it. */
    // Kinds are one object each.
    @SuppressWarnings("ReferenceEquality")
    private long gatedTotal(UpgradeKind kind) {
        long sum = 0;
        int cards = 0;
        for (int i = 0; i < UPGRADES; i++) {
            ItemStack stack = slots.stack(UPGRADE_FIRST + i);
            if ((lockedCards & 1 << i) == 0 && VatUpgrades.SLOTS.accepts(stack)
                    && stack.getItem() instanceof VatUpgradeItem card && card.upgradeKind() == kind) {
                sum += kind.contribution(card.upgradeValue(), 1);
                cards++;
            }
        }
        return kind.total(sum, cards);
    }

    /** Waits on every gate in {@link #wanted} and on no other; unchanged gates cost a few comparisons. */
    // Gates are one object per unlock id.
    @SuppressWarnings("ReferenceEquality")
    private void waitOn() {
        boolean same = true;
        for (int i = 0; i < waitingOn.length; i++) {
            if (waitingOn[i] != wanted[i]) {
                same = false;
                break;
            }
        }
        if (same) {
            return;
        }
        // Lib keys a wait by gate and device, so two slots with the same gate share one entry: redo them all.
        stopWaiting();
        for (int i = 0; i < wanted.length; i++) {
            Gate gate = wanted[i];
            if (gate != null) {
                Waiters.add(gate, this, researchWake);
            }
            waitingOn[i] = gate;
        }
    }

    private void stopWaiting() {
        Waiters.removeAll(this);
        Arrays.fill(waitingOn, null);
    }

    /** Lib woke the vat: its team may have the unlock now, so the lab looks again. */
    private void researchMayHaveChanged() {
        stopWaiting();
        changed();
    }

    /** The specimen's Growth, {@link Specimen#MIN_VALUE} for an empty vat. */
    public int growth() {
        readNumbers();
        return growth;
    }

    /** The specimen's Strength, {@link Specimen#MIN_VALUE} for an empty vat. */
    public int strength() {
        readNumbers();
        return strength;
    }

    /** The specimen's Gain, {@link Specimen#MIN_VALUE} without one. */
    public int gain() {
        readNumbers();
        return gain;
    }

    @Override
    public int traits() {
        readNumbers();
        return traits;
    }

    @Override
    public TraitRuns traitRuns() {
        return traitRuns;
    }

    /** Reads the specimen's values, once after each slot change. */
    private void readNumbers() {
        if (numbersKnown) {
            return;
        }
        numbersKnown = true;
        Specimen data = SpecimenItem.data(specimen());
        growth = data == null ? Specimen.MIN_VALUE : data.growth();
        strength = data == null ? Specimen.MIN_VALUE : data.strength();
        gain = data == null ? Specimen.MIN_VALUE : data.gain();
        traits = data == null ? 0 : data.traitMask();
    }

    /** The saved rate {@code name}; Normal for none or an unknown name. */
    private static RateMode parseRate(String name) {
        for (RateMode mode : RateMode.values()) {
            if (mode.name().equalsIgnoreCase(name)) {
                return mode;
            }
        }
        return RateMode.NORMAL;
    }

    private static Optional<EntityType<?>> mobType(ItemStack stack) {
        if (!(stack.getItem() instanceof SpecimenItem)) {
            return Optional.empty();
        }
        Specimen data = SpecimenItem.data(stack);
        if (data == null || data.kind() != SpecimenKind.MOB) {
            return Optional.empty();
        }
        return BuiltInRegistries.ENTITY_TYPE.getOptional(data.target())
                .filter(type -> !type.builtInRegistryHolder().is(SamplerItem.BOSSES));
    }

    /**
     * The rate the vat runs at: the pack's locked rate ({@code rates.lockedMode}) if one is set, else the player's
     * choice.
     */
    public RateMode rateMode() {
        RateMode base = setRate();
        if (base == RateMode.NORMAL) {
            return base;
        }
        ensureResearch();
        return rateLocked ? RateMode.NORMAL : base;
    }

    /** The rate the vat is set to, the pack's locked one if any, else the player's choice; before research. */
    public RateMode setRate() {
        RateMode locked = FarmsServerConfig.ratesLockedMode().mode();
        return locked != null ? locked : chosenRate;
    }

    /**
     * Whether the vat runs Normal although it is set to another rate, because the owner's team has not researched it;
     * as last asked.
     */
    public boolean isRateLocked() {
        if (setRate() == RateMode.NORMAL) {
            return false;
        }
        ensureResearch();
        return rateLocked;
    }

    /**
     * Whether the vat's kills store experience in the hub: the owner's team has researched the store; as last asked.
     */
    public boolean storesXp() {
        ensureResearch();
        return !xpLocked;
    }

    /** The rate the player chose, which a locked rate overrides. */
    public RateMode chosenRate() {
        return chosenRate;
    }

    /**
     * Sets the player's rate, from the screen's switch; the lab takes it at its next pass. Ignored while a pack locks
     * the rate (the switch is hidden then), and for a rate the owner's team has not researched.
     */
    public void setRateMode(RateMode mode) {
        FarmsGate gate = FarmsGates.ofRate(mode);
        ServerLevel server = level;
        if (mode != chosenRate && gate != null && server != null && !gate.test(server, owner)) {
            return;
        }
        setChosenRate(mode);
    }

    /**
     * Sets the saved rate without asking research, for the dev showcase and tests; the vat runs it only once the
     * owner's team has researched it ({@link #rateMode()}).
     */
    public void setChosenRate(RateMode mode) {
        if (mode == chosenRate || FarmsServerConfig.ratesLockedMode() != RateLock.OFF) {
            return;
        }
        chosenRate = mode;
        researchKnown = false;
        markChanged();
        changed();
    }

    /** Whether the vat's cycles run boosted, as the lab's last pass decided. */
    public boolean isBoosting() {
        return boosting;
    }

    /**
     * Decides whether the next cycle runs boosted, from {@link #rateMode()} and the hub tank's fill in percent (Auto
     * keeps its last rate between the thresholds); called by the lab's pass only, so the rate never changes between
     * passes. Returns the decision.
     */
    @Override
    public boolean updateBoost(int fillPercent, int boostAbove, int normalBelow) {
        boosting = rateMode().boosts(boosting, fillPercent, boostAbove, normalBelow);
        return boosting;
    }

    /** Game time of the specimen's next roll, or -1 before its first cycle; for the lab's rolls. */
    @Override
    public long nextRoll() {
        return nextRoll;
    }

    /** Sets the next roll's game time (-1: no cycle yet); called by the lab's rolls and GameTests only. */
    @Override
    public void setNextRoll(long gameTime) {
        long value = Math.max(-1, gameTime);
        if (value != nextRoll) {
            nextRoll = value;
            markChanged();
        }
    }

    /** The lab network the vat belongs to, or empty while none took it. */
    public Optional<LabNetwork> lab() {
        LabNetwork current = lab;
        return current == null || !current.isAlive() ? Optional.empty() : Optional.of(current);
    }

    /** Whether {@code network} may take the vat: it belongs to no other live lab. */
    @Override
    public boolean isFreeFor(LabNetwork network) {
        LabNetwork current = lab;
        return current == null || current == network || !current.isAlive();
    }

    /**
     * {@code network} found the vat beside its tubes ({@code joined}) or no longer does; a vat let go of has the tubes
     * beside it look again, so another lab beside it may take it. Called by the lab only.
     */
    @Override
    public void setLab(LabNetwork network, boolean joined) {
        if (joined) {
            if (lab != network) {
                lab = network;
                refreshLook();
            }
        } else if (lab == network) {
            lab = null;
            ServerLevel current = level;
            if (current != null && alive) {
                VatCage.tubesLookAgain(current, core);
                refreshLook();
            }
        }
    }

    /**
     * Drops what the vat holds (the specimen, the upgrade cards, the boosters and anything waiting to go back in) at
     * {@code pos}, and empties it; its settings stay. For a vat whose last block broke or which merged into another.
     */
    void dropContents(ServerLevel at, BlockPos pos) {
        slots.dropContents(at, pos);
    }

    /** The vat is gone (its last block broke, or it merged into another vat): it stops waiting and leaves its lab. */
    void kill() {
        alive = false;
        stopWaiting();
        researchKnown = false;
        LabNetwork current = lab;
        // The lab finds the vat gone when its tubes look again; its rolls skip a dead vat until then.
        lab = null;
        if (current != null && current.isAlive()) {
            current.vatChanged();
        }
    }

    /**
     * The filter, rate, display, redstone mode and label the controller's item keeps for this vat; empty when they are
     * a new vat's.
     */
    public Optional<VatSettings> settings() {
        VatSettings settings = new VatSettings(filter, chosenRate, display, redstone.mode(), redstone.overflow(),
                label);
        return settings.isDefault() ? Optional.empty() : Optional.of(settings);
    }

    /** Takes the settings a controller's item kept, for the vat of the placed controller. */
    void applySettings(VatSettings settings) {
        setFilter(settings.filter());
        setChosenRate(settings.rate());
        setDisplay(settings.display());
        redstone.setMode(settings.redstone());
        redstone.setOverflow(settings.overflow());
        setLabel(settings.label());
    }

    /** How the vat shows in the world: its hologram panel and inside view. */
    public MachineDisplay display() {
        return display;
    }

    /** Sets how the vat shows in the world, from its screen; saves and sends it to clients. Server thread. */
    public void setDisplay(MachineDisplay value) {
        if (value.equals(display)) {
            return;
        }
        display = value;
        markChanged();
        ServerLevel current = level;
        if (current != null && alive && pending == null) {
            VatCage.showLook(current, this, true);
        }
    }

    /** The player's label for the vat; {@link MachineLabel#NONE} for none. */
    public MachineLabel label() {
        return label;
    }

    /** Sets the label, from the screen's Label tab; saves. Server thread. */
    public void setLabel(MachineLabel value) {
        if (!value.equals(label)) {
            label = value;
            markChanged();
        }
    }

    /** The vat's redstone mode and the signal at its controller. Server thread. */
    public RedstoneControl redstone() {
        return redstone;
    }

    /**
     * The redstone mode or signal changed whether the vat may run: a vat that stops drops its cycle, so it starts a
     * fresh one when it may run again, and the lab and the cage look again.
     */
    private void redstoneChanged() {
        // In Pulse a run that started keeps its cycle whatever the signal does.
        if (redstone.mode() == RedstoneMode.PULSE ? !redstone.pulseRunning() : !redstone.allowsRun()) {
            setNextRoll(-1);
        }
        changed();
    }

    /** The vat's tag: slots, filter, cycle, rate, owner, place in a lab's order. */
    CompoundTag save(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        ValueOutput out = TagValueOutput.wrap(PortSaving.reporter(this), registries, tag);
        slots.save(SaveViews.output(out.child(ITEMS)));
        if (!filter.equals(NO_FILTER)) {
            out.store(FILTER, FILTER_CODEC, filter);
        }
        if (nextRoll >= 0) {
            out.putLong(NEXT_ROLL, nextRoll);
        }
        traitRuns.save(tag);
        if (boosting) {
            out.putBoolean(BOOSTING, true);
        }
        if (placedAt >= 0) {
            out.putLong(PLACED_AT, placedAt);
        }
        if (owner.isOwned()) {
            out.store(OWNER, UUIDUtil.CODEC, owner.owner());
        }
        if (chosenRate != RateMode.NORMAL) {
            out.putString(RATE_MODE, chosenRate.name().toLowerCase(Locale.ROOT));
        }
        if (!display.isDefault()) {
            out.store(DISPLAY, MachineDisplay.CODEC, display);
        }
        redstone.save(SaveViews.output(out.child(REDSTONE)));
        if (!label.isEmpty()) {
            out.store(LABEL, MachineLabel.CODEC, label);
        }
        ServerLevel current = level;
        int build = current == null || panel.mob() == null ? VatPanel.WHOLE : panel.frozenBuild(current.getGameTime());
        if (build != VatPanel.WHOLE) {
            out.putInt(BUILD, build);
        }
        return tag;
    }

    private void load(CompoundTag tag, HolderLookup.Provider registries) {
        ValueInput in = TagValueInput.create(PortSaving.reporter(this), registries, tag);
        in.child(ITEMS).map(SaveViews::input).ifPresent(slots::load);
        filter = in.read(FILTER, FILTER_CODEC).orElse(NO_FILTER);
        nextRoll = Nbt.getLongOr(in, NEXT_ROLL, -1);
        traitRuns.load(tag);
        chosenRate = parseRate(Nbt.getStringOr(in, RATE_MODE, ""));
        display = in.read(DISPLAY, MachineDisplay.CODEC).orElse(MachineDisplay.DEFAULT);
        in.child(REDSTONE).map(SaveViews::input).ifPresent(redstone::load);
        label = in.read(LABEL, MachineLabel.CODEC).orElse(MachineLabel.NONE);
        boosting = Nbt.getBooleanOr(in, BOOSTING, false);
        long savedAt = Nbt.getLongOr(in, PLACED_AT, -1);
        if (savedAt >= 0) {
            placedAt = savedAt;
        }
        owner = in.read(OWNER, UUIDUtil.CODEC).map(GelVat::ownedBy).orElse(OwnerRecord.UNOWNED);
        Specimen data = SpecimenItem.data(specimen());
        int build = Nbt.getIntOr(in, BUILD, VatPanel.WHOLE);
        if (data != null && build != VatPanel.WHOLE) {
            panel.restore(data.target(), build);
        }
        rollEntity = null;
        rollEntityKnown = false;
        numbersKnown = false;
        upgrades.invalidate();
        gatedTotalsKnown = false;
        researchKnown = false;
        sizeKnown = false;
    }

    /** The record of a vat placed by {@code player}; only the UUID is saved, since research asks for nothing else. */
    public static OwnerRecord ownedBy(UUID player) {
        return new OwnerRecord(player, "", List.of(), true);
    }
}
