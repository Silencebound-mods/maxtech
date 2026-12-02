package dev.silencebound.maxtech.storage.neoforge.gametest;

import com.mojang.serialization.MapCodec;
import dev.silencebound.maxtech.lib.api.registry.Registrar;
import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.api.crafting.CraftingPattern;
import dev.silencebound.maxtech.storage.api.crafting.PatternIngredient;
import dev.silencebound.maxtech.storage.api.crafting.PatternInput;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.api.crafting.Worker;
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import dev.silencebound.maxtech.storage.crafting.library.LibraryContent;
import dev.silencebound.maxtech.storage.crafting.library.LibraryCoreBlockEntity;
import dev.silencebound.maxtech.storage.crafting.library.LibraryShelfBlockEntity;
import dev.silencebound.maxtech.storage.crafting.library.RecipeBook;
import dev.silencebound.maxtech.storage.crafting.library.RecipeLibraries;
import dev.silencebound.maxtech.storage.crafting.worker.WorkerHost;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageDeviceBlock;
import dev.silencebound.maxtech.storage.network.StorageDeviceBlockEntity;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * GameTest-only content for the crafting tests: a worker device that runs whatever recipes the test gives it and
 * accepts every push. The tests written for pattern providers hand it patterns ({@link Host#setPatterns}); it turns
 * each into a Recipe Book recipe for its own worker type and writes it into the book of a library it builds above
 * itself (a core and a shelf with recipe memory) and, once on a network, into the book of the library serving it. Its
 * {@code network()} stays null until the network plans with its recipes, so a test that waits for the network waits for
 * that too. It ticks; only test content does.
 */
final class CraftingTestContent {
    private static final Registrar<Block> BLOCKS = Registrars.create(MaxtechStorage.MOD_ID, Registries.BLOCK);
    private static final Registrar<BlockEntityType<?>> BLOCK_ENTITIES = Registrars.create(MaxtechStorage.MOD_ID,
            Registries.BLOCK_ENTITY_TYPE);

    static final RegistryEntry<Block, HostBlock> HOST = BLOCKS.register("test_pattern_host",
            id -> new HostBlock(BlockBehaviour.Properties.of()));
    static final RegistryEntry<BlockEntityType<?>, BlockEntityType<Host>> HOST_TYPE = BLOCK_ENTITIES
            .register("test_pattern_host", () -> new BlockEntityType<>(Host::new, Set.of(HOST.get()), null));

    /** The label of the host's worker types; no real Crafter or interface in the tests carries it. */
    static final String LABEL = "test pattern host";
    /** What a host runs: processing recipes of its group. */
    static final WorkerType MACHINE = new WorkerType.Machine(new WorkerType.Target.Group(LABEL));
    /** What a host runs: crafting-table recipes for Crafters with its label. */
    static final WorkerType TABLE = new WorkerType.Crafter(Optional.of(LABEL));

    private CraftingTestContent() {
    }

    /** Loads the class during mod construction so everything above is queued in time. */
    static void init() {
    }

    /**
     * The book recipe {@code pattern} becomes for {@code worker}: a crafting-table pattern a table recipe, any other a
     * processing one; the picked key of a tag input is the tag's first entry, and the slot is open to its tag. The id
     * depends on the pattern and worker only.
     */
    static Recipe recipe(CraftingPattern pattern, WorkerType processing, WorkerType table) {
        boolean crafting = pattern.kind() == CraftingPattern.Kind.CRAFTING;
        String type = pattern.recipeType().map(id -> id.getPath()).orElse("crafting");
        Recipe.Mode mode = !crafting ? Recipe.Mode.PROCESSING : switch (type) {
            case "stonecutting" -> Recipe.Mode.STONECUTTING;
            case "smithing" -> Recipe.Mode.SMITHING;
            default -> Recipe.Mode.CRAFTING;
        };
        WorkerType worker = crafting ? table : processing;
        List<StoredKey<?>> picked = new ArrayList<>();
        // A tag input takes any stored key of its tag, as a pattern's tag input did.
        Map<Integer, Recipe.SlotOverride> open = new HashMap<>();
        for (int i = 0; i < pattern.inputs().size(); i++) {
            switch (pattern.inputs().get(i).ingredient()) {
                case PatternIngredient.ItemTag tag -> open.put(i, new Recipe.SlotOverride.OpenTag(tag.tag()));
                case PatternIngredient.FluidTag tag -> open.put(i, new Recipe.SlotOverride.OpenTag(tag.tag()));
                default -> {
                }
            }
        }
        for (PatternInput input : pattern.inputs()) {
            picked.add(switch (input.ingredient()) {
                case PatternIngredient.Exact exact -> exact.key();
                case PatternIngredient.ItemTag tag -> StorageKeys
                        .of(ItemKey.of(BuiltInRegistries.ITEM.getTagOrEmpty(tag.tag()).iterator().next().value()));
                case PatternIngredient.FluidTag tag -> StorageKeys
                        .of(FluidKey.of(BuiltInRegistries.FLUID.getTagOrEmpty(tag.tag()).iterator().next().value()));
            });
        }
        return new Recipe(UUID.nameUUIDFromBytes((pattern + " " + worker).getBytes(StandardCharsets.UTF_8)), mode,
                pattern.inputs(), picked, pattern.outputs(), pattern.recipeType(), pattern.recipe(), worker, 0, true,
                Recipe.Source.MANUAL, Recipe.Substitutes.NONE, open);
    }

    static final class HostBlock extends StorageDeviceBlock {
        HostBlock(Properties properties) {
            super(properties);
        }

        @Override
        protected MapCodec<? extends Block> codec() {
            return simpleCodec(HostBlock::new);
        }

        @Override
        public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return new Host(pos, state);
        }

        @Override
        public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(Level level, BlockState state,
                BlockEntityType<T> type) {
            return level.isClientSide() ? null : (l, pos, s, entity) -> {
                if (entity instanceof Host host) {
                    host.tick();
                }
            };
        }
    }

    /** A worker running the recipes made from the patterns a test sets with {@link #setPatterns}. */
    static final class Host extends StorageDeviceBlockEntity implements WorkerHost, Worker {
        private List<CraftingPattern> patterns = List.of();
        private List<Recipe> recipes = List.of();
        /** Every recipe id this host wrote into a book, to take out when its patterns change. */
        private final Set<UUID> written = new HashSet<>();
        private boolean synced = true;
        /** The library this host built beside itself, null before it built one. */
        private @Nullable BlockPos ownLibrary;
        /** Crafts pushed so far. */
        int pushed;
        /** Inputs handed over so far, per key; only while {@link #countInputs} is set. */
        final Object2LongOpenHashMap<StoredKey<?>> inputs = new Object2LongOpenHashMap<>();
        /** Whether pushes add their inputs to {@link #inputs}. */
        boolean countInputs;

        Host(BlockPos pos, BlockState state) {
            super(HOST_TYPE.get(), pos, state);
        }

        void setPatterns(List<CraftingPattern> value) {
            patterns = List.copyOf(value);
            List<Recipe> made = new ArrayList<>(patterns.size());
            for (CraftingPattern pattern : patterns) {
                made.add(recipe(pattern, MACHINE, TABLE));
            }
            recipes = List.copyOf(made);
            synced = false;
            tick();
        }

        /** The patterns last set. */
        List<CraftingPattern> patterns() {
            return patterns;
        }

        /** The book recipes made from {@link #patterns()}, at the same index. */
        List<Recipe> recipes() {
            return recipes;
        }

        /**
         * Puts the recipes into a book at once: the host's own library above it (placed when the spot is free), so they
         * plan as soon as the network forms, and once on a network also the book of the library serving it, if that is
         * another. The test writes past the library's capacity (the shelf's memory counts only once it formed).
         */
        void tick() {
            if (synced || !(level instanceof ServerLevel server)) {
                return;
            }
            BlockPos at = ownLibrary;
            if (at == null) {
                at = BookFeeds.library(server, worldPosition);
                ownLibrary = at;
            }
            if (at != null && server.getBlockEntity(at) instanceof LibraryCoreBlockEntity own) {
                write(own.book());
            }
            NetworkState network = super.network();
            LibraryCoreBlockEntity serving = network == null ? null : RecipeLibraries.inCharge(network);
            if (serving != null) {
                write(serving.book());
                synced = true;
            }
        }

        /** Replaces the recipes this host wrote into {@code book} before by its current ones. */
        private void write(RecipeBook book) {
            try {
                Method remove = RecipeBook.class.getDeclaredMethod("remove", UUID.class);
                Method add = RecipeBook.class.getDeclaredMethod("add", Recipe.class, int.class);
                remove.setAccessible(true);
                add.setAccessible(true);
                for (UUID old : written) {
                    remove.invoke(book, old);
                }
                for (Recipe recipe : recipes) {
                    written.add(recipe.id());
                    remove.invoke(book, recipe.id());
                    add.invoke(book, recipe, Integer.MAX_VALUE);
                }
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("the test host cannot write the book", e);
            }
        }

        /** Null until the network plans with this host's recipes; see the class comment. */
        @Override
        public @Nullable NetworkState network() {
            NetworkState network = super.network();
            if (network == null || !network.recipes().workers().contains(this)) {
                return null;
            }
            for (Recipe recipe : recipes) {
                if (!network.recipes().snapshot().recipesFor(recipe.mainOutput().key()).contains(recipe)) {
                    return null;
                }
            }
            return network;
        }

        @Override
        public Role role() {
            return Role.OTHER;
        }

        @Override
        public List<? extends Worker> workers() {
            return List.of(this);
        }

        @Override
        public boolean runs(WorkerType type) {
            return MACHINE.equals(type) || TABLE.equals(type);
        }

        @Override
        public Status status() {
            return Status.IDLE;
        }

        @Override
        public int parallel() {
            return 1;
        }

        @Override
        public int inFlight() {
            return 0;
        }

        @Override
        public boolean canAccept(Recipe recipe) {
            return recipes.contains(recipe);
        }

        @Override
        public boolean push(Recipe recipe, int crafts, Object2LongMap<StoredKey<?>> handed) {
            if (!recipes.contains(recipe)) {
                return false;
            }
            pushed += crafts;
            if (countInputs) {
                for (Object2LongMap.Entry<StoredKey<?>> entry : handed.object2LongEntrySet()) {
                    inputs.addTo(entry.getKey(), entry.getLongValue());
                }
            }
            return true;
        }
    }
}
