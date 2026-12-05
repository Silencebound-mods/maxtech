package dev.silencebound.maxtech.farms.vat;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.lab.LabTubes;
import dev.silencebound.maxtech.lib.api.multiblock.CoreMode;
import dev.silencebound.maxtech.lib.api.multiblock.FreeForm;
import dev.silencebound.maxtech.lib.api.multiblock.FreeFormPreview;
import dev.silencebound.maxtech.lib.api.multiblock.MemberRole;
import dev.silencebound.maxtech.lib.api.multiblock.Multiblock;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockCore;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockLogic;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockType;
import dev.silencebound.maxtech.lib.api.multiblock.Multiblocks;
import dev.silencebound.maxtech.lib.api.multiblock.PreviewSource;
import it.unimi.dsi.fastutil.longs.LongCollection;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jspecify.annotations.Nullable;

/**
 * The gel vat's multiblock (FM3 item 7a) on Lib's {@code lib.api.multiblock}: {@link VatCageBlock}s joined face to
 * face, the core elected (any block can hold the vat; two cages that touch merge into the one placed first; a broken
 * core hands over to another block). The {@link GelVat} is the multiblock's state, saved with the core. A fill takes at
 * most {@code vat.maxSize} cubed blocks; more belong to no vat. This class's logic keeps the vat's bounds, moves or
 * drops what a vat held when it merges into another, drops it when its last block breaks (that block's item keeps the
 * vat's settings, {@link VatSettings}), and has the lab tubes beside a changed cage look again, so a lab finds the vat
 * that now stands there. Server thread.
 */
public final class VatCage {
    /** The vat's multiblock type: elected cores, members and the vat saved, connected textures. */
    public static final MultiblockType<GelVat> TYPE = FreeForm
            .<GelVat>builder(MaxtechFarms.id("gel_vat"), VatCage::role).core(CoreMode.ELECTED).ceiling(VatCage::ceiling)
            .saveState(GelVat.CODEC).logic(new Logic()).connectedTextures().build(GelVat::new);

    /**
     * The preview while a cage block is held: free cells inside the box the specimen needs (any cell for an empty vat),
     * green while the box is not full yet, and the vat's line.
     */
    public static final PreviewSource<GelVat> PREVIEW = FreeFormPreview.<GelVat>builder().cells(VatCage::open)
            .helps((multiblock, held) -> helps(multiblock)).needs((multiblock, out) -> {
                GelVat vat = multiblock.state();
                vat.need().ifPresent(out::need);
            }).build();

    /** The level Lib's events for this type are about, set around every call into Lib. */
    private static @Nullable ServerLevel acting;

    private VatCage() {
    }

    private static MemberRole role(BlockState state) {
        return state.getBlock() instanceof VatCageBlock ? MemberRole.MEMBER : MemberRole.NONE;
    }

    private static int ceiling() {
        int side = FarmsServerConfig.vatMaxSize();
        return side * side * side;
    }

    /** The live vat the block at {@code pos} belongs to; empty when none, on a client, or while its core is away. */
    public static Optional<GelVat> vatAt(Level level, BlockPos pos) {
        if (level.isClientSide()) {
            return Optional.empty();
        }
        return Multiblocks.find(TYPE, level, pos).map(Multiblock::state).filter(GelVat::isAlive);
    }

    /** {@link Multiblocks#onPlace}, with the events about {@code level}. */
    static void onPlace(ServerLevel level, BlockPos pos) {
        ServerLevel previous = enter(level);
        try {
            Multiblocks.onPlace(TYPE, level, pos);
        } finally {
            acting = previous;
        }
    }

    /** {@link Multiblocks#onRemove}, with the events about {@code level}. */
    static void onRemove(ServerLevel level, BlockPos pos) {
        ServerLevel previous = enter(level);
        try {
            Multiblocks.onRemove(TYPE, level, pos);
        } finally {
            acting = previous;
        }
    }

    /** {@link Multiblocks#tick}: the waiting fill, if any, and the connections. */
    static void tick(ServerLevel level, BlockPos pos) {
        ServerLevel previous = enter(level);
        try {
            Multiblocks.tick(TYPE, level, pos);
        } finally {
            acting = previous;
        }
    }

    /**
     * {@link MultiblockCore#onLoad}: a loaded core puts its saved vat back, which may merge; then the vat learns where
     * it is and reads its bounds.
     */
    static void load(ServerLevel level, BlockPos pos, MultiblockCore<GelVat> core) {
        ServerLevel previous = enter(level);
        try {
            core.onLoad(level, pos);
            Multiblock<GelVat> multiblock = core.multiblock().orElse(null);
            if (multiblock != null) {
                place(level, multiblock);
                // The vat is a new object after a load: a lab beside it takes this one.
                tubesBeside(level, multiblock.members());
            }
        } finally {
            acting = previous;
        }
    }

    private static @Nullable ServerLevel enter(ServerLevel level) {
        ServerLevel previous = acting;
        acting = level;
        return previous;
    }

    /** Tells {@code multiblock}'s vat its level, core and bounds. */
    private static GelVat place(ServerLevel level, Multiblock<GelVat> multiblock) {
        GelVat vat = multiblock.state();
        vat.attach(level, multiblock.core());
        vat.reshaped(multiblock.members());
        return vat;
    }

    /**
     * Sends {@code vat}'s look ({@link VatLook}) and, when {@code panelChanged}, its panel ({@link VatPanel}) with its
     * core block; the core's block entity may not exist yet (a block placed right now), and then its load sends it.
     */
    static void showLook(ServerLevel level, GelVat vat, boolean panelChanged) {
        VatCageBlockEntity cage = entity(level, vat.core());
        if (cage != null) {
            cage.showLook(vat, panelChanged);
        }
    }

    /** Has the lab tubes beside every block of the vat whose core is at {@code core} look again. */
    static void tubesLookAgain(ServerLevel level, long core) {
        Multiblocks.core(TYPE, level, BlockPos.of(core))
                .ifPresent(multiblock -> tubesBeside(level, multiblock.members()));
    }

    /**
     * A vat nobody owns goes to the first player kept as placer by the blocks at {@code positions}. A new vat
     * ({@code formed}) takes the settings the first of those blocks' items carried; a vat that stood before keeps its
     * own, and the blocks forget theirs.
     */
    private static void claimPlacers(ServerLevel level, GelVat vat, LongCollection positions, boolean formed) {
        boolean settled = !formed;
        for (LongIterator it = positions.iterator(); it.hasNext();) {
            VatCageBlockEntity cage = entity(level, it.nextLong());
            if (cage == null) {
                continue;
            }
            UUID placer = cage.takePlacer();
            if (placer != null && !vat.ownerRecord().isOwned()) {
                vat.setOwner(GelVat.ownedBy(placer));
            }
            VatSettings settings = cage.takePlacedSettings();
            if (settings != null && !settled) {
                vat.applySettings(settings);
                settled = true;
            }
        }
    }

    /**
     * A block placed with settings into a vat that formed before {@code setPlacedBy} (a placement without NeoForge's
     * block snapshots): a vat of only that block takes them, a larger one keeps its own. Without a vat yet (a player's
     * placement) the block keeps them until its vat forms.
     */
    static void placedWith(ServerLevel level, BlockPos pos, VatCageBlockEntity cage) {
        Multiblock<GelVat> multiblock = Multiblocks.find(TYPE, level, pos).orElse(null);
        VatSettings settings = multiblock == null ? null : cage.takePlacedSettings();
        if (multiblock != null && settings != null && multiblock.size() == 1) {
            multiblock.state().applySettings(settings);
        }
    }

    private static void tubesBeside(ServerLevel level, LongCollection positions) {
        for (LongIterator it = positions.iterator(); it.hasNext();) {
            LabTubes.neighbourChanged(level, BlockPos.of(it.nextLong()));
        }
    }

    /**
     * The cage block entity at {@code pos} if its chunk is loaded and it exists; never makes one (a block placed right
     * now gets its block entity only after its {@code onPlace}).
     */
    static @Nullable VatCageBlockEntity entity(ServerLevel level, long pos) {
        BlockPos at = BlockPos.of(pos);
        if (!level.isLoaded(at)) {
            return null;
        }
        return level.getChunkAt(at).getBlockEntity(at,
                LevelChunk.EntityCreationType.CHECK) instanceof VatCageBlockEntity cage ? cage : null;
    }

    private static boolean open(ServerLevel level, Multiblock<GelVat> multiblock, long cell) {
        GelVat vat = multiblock.state();
        VatSize size = vat.neededSize().orElse(null);
        int x = BlockPos.getX(cell);
        int y = BlockPos.getY(cell);
        int z = BlockPos.getZ(cell);
        BlockPos min = vat.minCorner();
        if (size == null) {
            int cap = FarmsServerConfig.vatMaxSize();
            return Math.max(x, min.getX() + vat.sizeX() - 1) - Math.min(x, min.getX()) < cap
                    && Math.max(y, min.getY() + vat.sizeY() - 1) - Math.min(y, min.getY()) < cap
                    && Math.max(z, min.getZ() + vat.sizeZ() - 1) - Math.min(z, min.getZ()) < cap;
        }
        return x >= min.getX() && x < min.getX() + size.width() && z >= min.getZ() && z < min.getZ() + size.width()
                && y >= min.getY() && y < min.getY() + size.height();
    }

    private static boolean helps(Multiblock<GelVat> multiblock) {
        GelVat vat = multiblock.state();
        VatSize size = vat.neededSize().orElse(null);
        return size != null && !vat.fits() && multiblock.size() < size.width() * size.width() * size.height();
    }

    /**
     * Farms' side of Lib's events: every change reads the vat's bounds again and has the tubes beside it look again; a
     * vat that merges into another moves what it held into the survivor when that holds nothing and drops it at its
     * core otherwise; one whose last block breaks drops what it held, and the block's item keeps its settings; a cage
     * split off is a new, empty vat of the same owner.
     */
    private static final class Logic implements MultiblockLogic<GelVat> {
        @Override
        public void formed(Multiblock<GelVat> multiblock) {
            ServerLevel level = acting;
            if (level != null) {
                claimPlacers(level, place(level, multiblock), multiblock.members(), true);
                tubesBeside(level, multiblock.members());
            }
        }

        @Override
        public void changed(Multiblock<GelVat> multiblock, LongList added, LongList removed) {
            ServerLevel level = acting;
            if (level != null) {
                claimPlacers(level, place(level, multiblock), added, false);
                tubesBeside(level, added);
                tubesBeside(level, removed);
            }
        }

        @Override
        public void merged(Multiblock<GelVat> survivor, Multiblock<GelVat> absorbed) {
            ServerLevel level = acting;
            if (level == null) {
                return;
            }
            GelVat gone = absorbed.state();
            if (gone != survivor.state()) {
                gone.attach(level, absorbed.core());
                gone.moveContentsInto(survivor.state());
                gone.dropContents(level, BlockPos.of(absorbed.core()));
                gone.kill();
                VatCageBlockEntity cage = entity(level, absorbed.core());
                if (cage != null) {
                    cage.showLook(null);
                }
            }
            claimPlacers(level, place(level, survivor), survivor.members(), false);
            tubesBeside(level, survivor.members());
        }

        @Override
        public void split(Multiblock<GelVat> original, List<Multiblock<GelVat>> parts) {
            ServerLevel level = acting;
            GelVat vat = original.state();
            for (int i = 0; i < parts.size(); i++) {
                GelVat part = parts.get(i).state();
                if (part != vat) {
                    part.inherit(vat);
                }
            }
            if (level != null) {
                place(level, original);
                tubesBeside(level, original.members());
            }
        }

        @Override
        public void unformed(Multiblock<GelVat> multiblock) {
            ServerLevel level = acting;
            GelVat vat = multiblock.state();
            if (level != null) {
                vat.attach(level, multiblock.core());
                vat.dropContents(level, BlockPos.of(multiblock.core()));
                VatCageBlockEntity cage = entity(level, multiblock.core());
                if (cage != null) {
                    cage.keepSettings(vat);
                }
            }
            vat.kill();
        }

        @Override
        public void coreMoved(Multiblock<GelVat> multiblock, long oldCore) {
            ServerLevel level = acting;
            if (level != null) {
                place(level, multiblock);
            }
        }
    }
}
