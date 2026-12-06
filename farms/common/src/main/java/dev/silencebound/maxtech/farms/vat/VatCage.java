package dev.silencebound.maxtech.farms.vat;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.lab.LabTubes;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import dev.silencebound.maxtech.lib.api.multiblock.ConflictRule;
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
import java.util.function.BiConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jetbrains.annotations.VisibleForTesting;
import org.jspecify.annotations.Nullable;

/**
 * The gel vat's multiblock on Lib's {@code lib.api.multiblock}: one {@link VatControllerBlock} with
 * {@link VatCageBlock}s joined face to face (owner 2026-12-06). The controller is the designated core and holds the
 * {@link GelVat}, Lib's state for the multiblock, saved with it; cages that reach no controller belong to no vat, and
 * two controllers reaching the same cages are a conflict in which neither works ({@link ConflictRule#NONE_WORK}). A
 * fill takes at most {@code vat.maxSize} cubed blocks; more belong to no vat. This class's logic keeps the vat's
 * bounds, facing and formed state, and has the lab tubes beside a changed block look again, so a lab finds the vat that
 * now stands there. The blocks' clicks are here too, the same on cage and controller. Server thread.
 */
public final class VatCage {
    /** The vat's multiblock type: designated cores, members and the vat saved, connected textures for the cages. */
    public static final MultiblockType<GelVat> TYPE = FreeForm
            .<GelVat>builder(MaxtechFarms.id("gel_vat"), VatCage::role).core(CoreMode.DESIGNATED)
            .conflict(ConflictRule.NONE_WORK).ceiling(VatCage::ceiling).saveState(GelVat.CODEC).logic(new Logic())
            .connectedTextures().build(GelVat::new);

    /**
     * The preview while a cage block is held: free cells inside the box the specimen needs (any cell for an empty vat),
     * green while the box is not full yet, and the vat's line.
     */
    public static final PreviewSource<GelVat> PREVIEW = FreeFormPreview.<GelVat>builder().cells(VatCage::open)
            .helps((multiblock, held) -> helps(multiblock)).needs((multiblock, out) -> {
                GelVat vat = multiblock.state();
                vat.need().ifPresent(out::need);
            }).build();

    /** Lang key of the line a loose cage block shows when clicked: it belongs to no vat. */
    public static final String NO_CONTROLLER_KEY = "message.maxtech_farms.gel_vat.no_controller";

    /** How {@link #bare} changes a block: clients hear of it, neighbours do not, nothing drops. */
    private static final int BARE_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
    private static final BiConsumer<ServerPlayer, GelVat> OPEN_SCREEN = VatMenu::open;
    private static volatile BiConsumer<ServerPlayer, GelVat> screenOpener = OPEN_SCREEN;
    /** The level Lib's events for this type are about, set around every call into Lib. */
    private static @Nullable ServerLevel acting;

    private VatCage() {
    }

    private static MemberRole role(BlockState state) {
        Block block = state.getBlock();
        if (block instanceof VatControllerBlock) {
            return MemberRole.CORE;
        }
        return block instanceof VatCageBlock ? MemberRole.MEMBER : MemberRole.NONE;
    }

    /** Whether {@code state} is a block of a vat: a cage or a controller. */
    public static boolean isVatBlock(BlockState state) {
        return role(state) != MemberRole.NONE;
    }

    private static int ceiling() {
        int side = FarmsServerConfig.vatMaxSize();
        return side * side * side;
    }

    /**
     * The live vat the block at {@code pos} belongs to: a controller's own, else the vat of the oldest controller its
     * cage reaches; empty when none, on a client, or while its controller is away.
     */
    public static Optional<GelVat> vatAt(Level level, BlockPos pos) {
        if (level.isClientSide()) {
            return Optional.empty();
        }
        Optional<Multiblock<GelVat>> own = Multiblocks.core(TYPE, level, pos);
        return (own.isPresent() ? own : Multiblocks.find(TYPE, level, pos)).map(Multiblock::state)
                .filter(GelVat::isAlive);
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

    /**
     * A controller was placed: Lib has it now. A controller placed into a box another controller holds hears no event
     * (it starts in a conflict), so it learns its place here; a block entity that exists by now hands over what the
     * placement brought.
     */
    static void controllerPlaced(ServerLevel level, BlockPos pos) {
        onPlace(level, pos);
        Multiblock<GelVat> multiblock = Multiblocks.core(TYPE, level, pos).orElse(null);
        if (multiblock == null) {
            return;
        }
        GelVat vat = place(level, multiblock);
        VatControllerBlockEntity controller = entity(level, multiblock.core());
        if (controller != null) {
            controller.claim(vat);
        }
    }

    /**
     * The controller at {@code pos} turned without being replaced (a wrench, a rotated structure): its vat reads its
     * facing and whether the controller sits right again.
     */
    static void controllerTurned(ServerLevel level, BlockPos pos) {
        Multiblock<GelVat> multiblock = Multiblocks.core(TYPE, level, pos).orElse(null);
        if (multiblock != null && multiblock.state().isAlive()) {
            place(level, multiblock);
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
     * {@link MultiblockCore#onLoad}: a loaded controller puts its saved vat back; then the vat learns where it is and
     * reads its bounds.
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

    /**
     * Tells {@code multiblock}'s vat its level, controller, facing, bounds and whether it works, and has its cage
     * blocks drop their painted frame while it is formed ({@link VatCageBlock#BARE}).
     */
    private static GelVat place(ServerLevel level, Multiblock<GelVat> multiblock) {
        GelVat vat = multiblock.state();
        vat.attach(level, multiblock.core());
        vat.reshaped(multiblock.members(), facing(level, multiblock.core()), multiblock.formed());
        bare(level, multiblock.members(), vat.isFormedBox());
        return vat;
    }

    /**
     * Sets {@link VatCageBlock#BARE} on the loaded cage blocks at {@code positions} ({@code BlockPos.asLong()} values);
     * the controller and other blocks are skipped. Changes only that property, so Lib hears nothing.
     */
    static void bare(ServerLevel level, LongCollection positions, boolean bare) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (LongIterator it = positions.iterator(); it.hasNext();) {
            at.set(it.nextLong());
            if (!level.isLoaded(at)) {
                continue;
            }
            BlockState state = level.getBlockState(at);
            if (state.getBlock() instanceof VatCageBlock && state.getValue(VatCageBlock.BARE) != bare) {
                level.setBlock(at.immutable(), state.setValue(VatCageBlock.BARE, bare), BARE_FLAGS);
            }
        }
    }

    /** The controller at {@code pos} is going: its cage blocks show their frame again. */
    static void controllerRemoved(ServerLevel level, BlockPos pos) {
        Multiblocks.core(TYPE, level, pos).ifPresent(multiblock -> bare(level, multiblock.members(), false));
    }

    /** The way the controller at {@code core} faces; north when its chunk is away or the block is gone. */
    private static Direction facing(ServerLevel level, long core) {
        BlockPos at = BlockPos.of(core);
        if (!level.isLoaded(at)) {
            return Direction.NORTH;
        }
        BlockState state = level.getBlockState(at);
        return state.getBlock() instanceof VatControllerBlock
                ? state.getValue(VatControllerBlock.FACING)
                : Direction.NORTH;
    }

    /**
     * Sends {@code vat}'s look ({@link VatLook}) and, when {@code panelChanged}, its panel ({@link VatPanel}) with its
     * controller; the controller's block entity may not exist yet (a block placed right now), and then its load sends
     * it.
     */
    static void showLook(ServerLevel level, GelVat vat, boolean panelChanged) {
        VatControllerBlockEntity controller = entity(level, vat.core());
        if (controller != null) {
            controller.showLook(vat, panelChanged);
        }
    }

    /** Has the lab tubes beside every block of the vat whose controller is at {@code core} look again. */
    static void tubesLookAgain(ServerLevel level, long core) {
        Multiblocks.core(TYPE, level, BlockPos.of(core))
                .ifPresent(multiblock -> tubesBeside(level, multiblock.members()));
    }

    private static void tubesBeside(ServerLevel level, LongCollection positions) {
        for (LongIterator it = positions.iterator(); it.hasNext();) {
            LabTubes.neighbourChanged(level, BlockPos.of(it.nextLong()));
        }
    }

    /**
     * The controller block entity at {@code pos} if its chunk is loaded and it exists; never makes one (a block placed
     * right now gets its block entity only after its {@code onPlace}).
     */
    static @Nullable VatControllerBlockEntity entity(ServerLevel level, long pos) {
        BlockPos at = BlockPos.of(pos);
        if (!level.isLoaded(at)) {
            return null;
        }
        return level.getChunkAt(at).getBlockEntity(at,
                LevelChunk.EntityCreationType.CHECK) instanceof VatControllerBlockEntity controller ? controller : null;
    }

    /**
     * Replaces what a use that opens the vat's screen does, or restores it with null: GameTests record the opening
     * instead, since Lib refuses to send a menu's values to a mock player. Server thread.
     */
    @VisibleForTesting
    public static void openScreenWith(@Nullable BiConsumer<ServerPlayer, GelVat> opener) {
        screenOpener = opener == null ? OPEN_SCREEN : opener;
    }

    /** A click with {@code stack} on a vat block: a specimen goes into an empty vat. */
    static ItemInteractionResult useItemOn(ItemStack stack, Level level, BlockPos pos, Player player) {
        if (!(stack.getItem() instanceof SpecimenItem)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (level.isClientSide()) {
            return ItemInteractionResult.SUCCESS;
        }
        GelVat vat = vatAt(level, pos).orElse(null);
        if (vat == null) {
            player.displayClientMessage(Component.translatable(NO_CONTROLLER_KEY), true);
            return ItemInteractionResult.SUCCESS;
        }
        if (!vat.specimen().isEmpty()) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!GelVat.accepts(stack)) {
            player.displayClientMessage(Component.translatable("message.maxtech_farms.gel_vat.refused"), true);
            return ItemInteractionResult.SUCCESS;
        }
        // The specimen moves into the vat, in creative too: it is a culture, not a material.
        vat.insert(stack);
        stack.shrink(1);
        // Says at once when the cage is not the vat the specimen needs.
        vat.need().ifPresent(need -> player.displayClientMessage(need.text(), true));
        return ItemInteractionResult.SUCCESS;
    }

    /**
     * A click with an empty hand on a vat block: sneaking takes the specimen out, otherwise the vat's screen opens; a
     * cage of no vat says it needs a controller.
     */
    static InteractionResult useWithoutItem(Level level, BlockPos pos, Player player) {
        if (!player.getMainHandItem().isEmpty()) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        GelVat vat = vatAt(level, pos).orElse(null);
        if (vat == null) {
            player.displayClientMessage(Component.translatable(NO_CONTROLLER_KEY), true);
            return InteractionResult.SUCCESS;
        }
        if (player.isSecondaryUseActive() && !vat.specimen().isEmpty()) {
            player.setItemInHand(InteractionHand.MAIN_HAND, vat.take());
            return InteractionResult.SUCCESS;
        }
        if (player instanceof ServerPlayer server) {
            screenOpener.accept(server, vat);
        }
        return InteractionResult.SUCCESS;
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
     * Farms' side of Lib's events: every change reads the vat's bounds, facing and formed state again and has the tubes
     * beside it look again; a vat that forms takes what its controller's placement brought. A broken controller has
     * dropped its vat's contents before Lib hears of it ({@link VatControllerBlock}), so a dead vat is skipped.
     */
    private static final class Logic implements MultiblockLogic<GelVat> {
        @Override
        public void formed(Multiblock<GelVat> multiblock) {
            ServerLevel level = acting;
            if (level == null || !multiblock.state().isAlive()) {
                return;
            }
            GelVat vat = place(level, multiblock);
            VatControllerBlockEntity controller = entity(level, multiblock.core());
            if (controller != null) {
                controller.claim(vat);
            }
            tubesBeside(level, multiblock.members());
        }

        @Override
        public void changed(Multiblock<GelVat> multiblock, LongList added, LongList removed) {
            ServerLevel level = acting;
            if (level != null) {
                // Cages that left show their frame; those still in a formed vat get the vat's look back below.
                bare(level, removed, false);
                if (multiblock.state().isAlive()) {
                    place(level, multiblock);
                }
                tubesBeside(level, added);
                tubesBeside(level, removed);
            }
        }

        @Override
        public void split(Multiblock<GelVat> original, List<Multiblock<GelVat>> parts) {
            ServerLevel level = acting;
            if (level == null) {
                return;
            }
            for (Multiblock<GelVat> part : parts) {
                bare(level, part.members(), false);
            }
            if (original.state().isAlive()) {
                place(level, original);
                tubesBeside(level, original.members());
            }
        }

        /** A conflict: the vat stops and says why; its contents stay with its controller. */
        @Override
        public void unformed(Multiblock<GelVat> multiblock) {
            ServerLevel level = acting;
            if (level != null && multiblock.state().isAlive()) {
                place(level, multiblock);
            }
        }
    }
}
