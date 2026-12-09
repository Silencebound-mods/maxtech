package dev.silencebound.maxtech.farms.harvest;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkSource;
import net.minecraft.world.level.chunk.LightChunk;
import net.minecraft.world.level.chunk.LightChunkGetter;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.ticks.BlackholeTickAccess;
import net.minecraft.world.ticks.LevelTickAccess;
import org.jspecify.annotations.Nullable;

/**
 * A level that exists only in memory, for growing one tree ({@link TreeGrowth}): a flat ground of one block below
 * {@link #ORIGIN_Y} inside a box of {@link #RADIUS} blocks around the origin, air above it and nothing outside it. A
 * feature placed into it writes into a map; writes outside the box are dropped and counted ({@link #spilled}), so a
 * feature that reaches far cannot grow past it. It holds no level, chunk, chunk source or saved data of the server:
 * {@link #getLevel}, {@link #getChunkSource} and a {@link #getChunk} that must return a chunk throw, so a feature that
 * needs the real world fails the growth instead of touching it. Registries and the dimension type are the server's,
 * read only. More than {@link #MAX_STEPS} block reads and writes throw {@link Exhausted}, so a looping feature ends. No
 * ticks, entities, block entities, light, sounds or particles. Server thread only, one growth at a time.
 */
final class ScratchLevel implements WorldGenLevel {
    /** The y the tree grows from; the ground is below it. */
    static final int ORIGIN_Y = 64;
    /** Blocks the box reaches from the origin in x and z; past it the level is empty and drops writes. */
    static final int RADIUS = 48;
    /** Lowest y of the level; the ground goes down to it. */
    private static final int MIN_Y = 0;
    /** Height of the level; a tree taller than {@code HEIGHT - ORIGIN_Y} is cut, as the build limit cuts it. */
    private static final int HEIGHT = 384;
    /** Most blocks the level keeps; a feature that writes more fails the growth ({@link #overflowed}). */
    static final int MAX_BLOCKS = 65_536;
    /**
     * Most block reads and writes one growth may make; past it the level throws {@link Exhausted}, so a feature that
     * loops cannot hold the server thread. A vanilla tree makes a few thousand.
     */
    static final int MAX_STEPS = 4_000_000;

    private final RegistryAccess registries;
    private final DimensionType dimension;
    private final Holder<Biome> biome;
    private final long seed;
    private final RandomSource random;
    private final BlockState ground;
    private final Long2ObjectOpenHashMap<BlockState> placed = new Long2ObjectOpenHashMap<>();
    private final WorldBorder border = new WorldBorder();
    private final BiomeManager biomes;
    private final LevelLightEngine light;
    private final LevelData data = new Data();
    private int spilled;
    private int steps;
    private boolean overflowed;

    ScratchLevel(RegistryAccess registries, DimensionType dimension, Holder<Biome> biome, long seed,
            RandomSource random, BlockState ground) {
        this.registries = registries;
        this.dimension = dimension;
        this.biome = biome;
        this.seed = seed;
        this.random = random;
        this.ground = ground;
        this.biomes = new BiomeManager(this, seed);
        this.light = new LevelLightEngine(new LightChunkGetter() {
            @Override
            public @Nullable LightChunk getChunkForLighting(int x, int z) {
                return null;
            }

            @Override
            public ScratchLevel getLevel() {
                return ScratchLevel.this;
            }
        }, false, false);
    }

    /** The origin the tree grows from. */
    static BlockPos origin() {
        return new BlockPos(0, ORIGIN_Y, 0);
    }

    /** Whether {@code pos} lies inside the box. */
    static boolean inside(BlockPos pos) {
        return Math.abs(pos.getX()) <= RADIUS && Math.abs(pos.getZ()) <= RADIUS && pos.getY() >= MIN_Y
                && pos.getY() < MIN_Y + HEIGHT;
    }

    /** Every block written so far, by {@code BlockPos.asLong()}; air where a write cleared one. */
    Long2ObjectMap<BlockState> placed() {
        return placed;
    }

    /** Writes that fell outside the box and were dropped. */
    int spilled() {
        return spilled;
    }

    /** Whether a feature wrote more than {@link #MAX_BLOCKS} blocks. */
    boolean overflowed() {
        return overflowed;
    }

    private void step() {
        if (++steps > MAX_STEPS) {
            throw new Exhausted();
        }
    }

    /** A growth read or wrote more than {@link #MAX_STEPS} times. */
    static final class Exhausted extends RuntimeException {
        private static final long serialVersionUID = 1L;

        Exhausted() {
            super("a scratch level allows " + MAX_STEPS + " block reads and writes", null, false, false);
        }
    }

    /** Sets {@code state} at {@code pos} without any update, as the ground or a sapling before a growth. */
    void put(BlockPos pos, BlockState state) {
        setBlock(pos, state, Block.UPDATE_NONE, 0);
    }

    @Override
    public BlockState getBlockState(BlockPos pos) {
        step();
        if (!inside(pos)) {
            return Blocks.VOID_AIR.defaultBlockState();
        }
        BlockState state = placed.get(pos.asLong());
        if (state != null) {
            return state;
        }
        return pos.getY() < ORIGIN_Y ? ground : Blocks.AIR.defaultBlockState();
    }

    @Override
    public FluidState getFluidState(BlockPos pos) {
        return inside(pos) ? getBlockState(pos).getFluidState() : Fluids.EMPTY.defaultFluidState();
    }

    @Override
    public boolean isStateAtPosition(BlockPos pos, Predicate<BlockState> test) {
        return test.test(getBlockState(pos));
    }

    @Override
    public boolean isFluidAtPosition(BlockPos pos, Predicate<FluidState> test) {
        return test.test(getFluidState(pos));
    }

    @Override
    public boolean setBlock(BlockPos pos, BlockState state, int flags, int recursionLeft) {
        step();
        if (!inside(pos)) {
            spilled++;
            return false;
        }
        if (placed.size() >= MAX_BLOCKS && !placed.containsKey(pos.asLong())) {
            overflowed = true;
            return false;
        }
        placed.put(pos.asLong(), state);
        return true;
    }

    @Override
    public boolean removeBlock(BlockPos pos, boolean isMoving) {
        return setBlock(pos, getFluidState(pos).createLegacyBlock(), Block.UPDATE_ALL, 512);
    }

    @Override
    public boolean destroyBlock(BlockPos pos, boolean dropBlock, @Nullable Entity entity, int recursionLeft) {
        return setBlock(pos, getFluidState(pos).createLegacyBlock(), Block.UPDATE_ALL, recursionLeft);
    }

    @Override
    public @Nullable BlockEntity getBlockEntity(BlockPos pos) {
        return null;
    }

    @Override
    public int getHeight(Heightmap.Types type, int x, int z) {
        if (Math.abs(x) > RADIUS || Math.abs(z) > RADIUS) {
            return MIN_Y;
        }
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(x, MIN_Y + HEIGHT - 1, z);
        Predicate<BlockState> counts = type.isOpaque();
        while (pos.getY() >= MIN_Y) {
            if (counts.test(getBlockState(pos))) {
                return pos.getY() + 1;
            }
            pos.move(Direction.DOWN);
        }
        return MIN_Y;
    }

    @Override
    public BlockPos getHeightmapPos(Heightmap.Types type, BlockPos pos) {
        return new BlockPos(pos.getX(), getHeight(type, pos.getX(), pos.getZ()), pos.getZ());
    }

    @Override
    public int getMinBuildHeight() {
        return MIN_Y;
    }

    @Override
    public int getHeight() {
        return HEIGHT;
    }

    @Override
    public long getSeed() {
        return seed;
    }

    /** Never the server's level: a feature that asks for it fails the growth. */
    @Override
    public ServerLevel getLevel() {
        throw new UnsupportedOperationException("a scratch level has no server level");
    }

    @Override
    public LevelTickAccess<Block> getBlockTicks() {
        return BlackholeTickAccess.emptyLevelList();
    }

    @Override
    public LevelTickAccess<net.minecraft.world.level.material.Fluid> getFluidTicks() {
        return BlackholeTickAccess.emptyLevelList();
    }

    @Override
    public long nextSubTickCount() {
        return 0;
    }

    @Override
    public LevelData getLevelData() {
        return data;
    }

    @Override
    public DifficultyInstance getCurrentDifficultyAt(BlockPos pos) {
        return new DifficultyInstance(Difficulty.NORMAL, 0, 0, 0);
    }

    @Override
    public @Nullable MinecraftServer getServer() {
        return null;
    }

    /** No chunk source: a feature that asks fails the growth. */
    @Override
    public ChunkSource getChunkSource() {
        throw new UnsupportedOperationException("a scratch level has no chunks");
    }

    @Override
    public RandomSource getRandom() {
        return random;
    }

    @Override
    public void playSound(@Nullable Player player, BlockPos pos, SoundEvent sound, SoundSource source, float volume,
            float pitch) {
    }

    @Override
    public void addParticle(ParticleOptions particle, double x, double y, double z, double dx, double dy, double dz) {
    }

    @Override
    public void levelEvent(@Nullable Player player, int type, BlockPos pos, int data) {
    }

    @Override
    public void gameEvent(Holder<GameEvent> event, Vec3 pos, GameEvent.Context context) {
    }

    @Override
    public List<Entity> getEntities(@Nullable Entity except, AABB box, Predicate<? super Entity> test) {
        return List.of();
    }

    @Override
    public <T extends Entity> List<T> getEntities(EntityTypeTest<Entity, T> type, AABB box, Predicate<? super T> test) {
        return List.of();
    }

    @Override
    public List<? extends Player> players() {
        return List.of();
    }

    /** No chunks: null where the caller allows it, and a failed growth where it needs one. */
    @Override
    public @Nullable ChunkAccess getChunk(int x, int z, ChunkStatus status, boolean required) {
        if (required) {
            throw new UnsupportedOperationException("a scratch level has no chunks");
        }
        return null;
    }

    @Override
    @Deprecated
    @SuppressWarnings("InlineMeSuggester") // an override of vanilla's deprecated method, not an api of ours
    public boolean hasChunk(int x, int z) {
        return false;
    }

    @Override
    public int getSkyDarken() {
        return 0;
    }

    @Override
    public BiomeManager getBiomeManager() {
        return biomes;
    }

    @Override
    public Holder<Biome> getUncachedNoiseBiome(int x, int y, int z) {
        return biome;
    }

    @Override
    public boolean isClientSide() {
        return false;
    }

    @Override
    @Deprecated
    @SuppressWarnings("InlineMeSuggester") // an override of vanilla's deprecated method, not an api of ours
    public int getSeaLevel() {
        return ORIGIN_Y - 1;
    }

    @Override
    public DimensionType dimensionType() {
        return dimension;
    }

    @Override
    public RegistryAccess registryAccess() {
        return registries;
    }

    @Override
    public FeatureFlagSet enabledFeatures() {
        return net.minecraft.world.flag.FeatureFlags.DEFAULT_FLAGS;
    }

    @Override
    public float getShade(Direction direction, boolean shade) {
        return 1.0F;
    }

    @Override
    public LevelLightEngine getLightEngine() {
        return light;
    }

    @Override
    public int getBlockTint(BlockPos pos, ColorResolver resolver) {
        return resolver.getColor(biome.value(), pos.getX(), pos.getZ());
    }

    @Override
    public WorldBorder getWorldBorder() {
        return border;
    }

    /** Level data of a level that never runs: time zero, clear weather, default rules. */
    private static final class Data implements LevelData {
        private final GameRules rules = new GameRules();

        @Override
        public BlockPos getSpawnPos() {
            return origin();
        }

        @Override
        public float getSpawnAngle() {
            return 0;
        }

        @Override
        public long getGameTime() {
            return 0;
        }

        @Override
        public long getDayTime() {
            return 0;
        }

        @Override
        public boolean isThundering() {
            return false;
        }

        @Override
        public boolean isRaining() {
            return false;
        }

        @Override
        public void setRaining(boolean raining) {
        }

        @Override
        public boolean isHardcore() {
            return false;
        }

        @Override
        public GameRules getGameRules() {
            return rules;
        }

        @Override
        public Difficulty getDifficulty() {
            return Difficulty.NORMAL;
        }

        @Override
        public boolean isDifficultyLocked() {
            return false;
        }
    }
}
