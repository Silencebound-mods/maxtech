package dev.silencebound.maxtech.lib.api.multiblock;

import com.mojang.serialization.Codec;
import java.util.Objects;
import java.util.Optional;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import java.util.function.ToIntFunction;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.Nullable;

/**
 * A kind of multiblock: which blocks are members, how the core is found, which neighbours join, its shape, how many
 * members may be active and the logic that hears its changes. Make one per kind with {@link FreeForm#builder}, as a
 * constant; types are compared by identity. Immutable; any thread, though the functions it holds run on the server
 * thread.
 *
 * <p>
 * Size: a fill never takes more than {@link #ceiling()} members (a hard bound, from config); of those the first
 * {@link #limit(Multiblock)} in fill order are active and the rest dark (research raising the limit lights them). Both
 * count every member, the core included, and are at least 1. A block that would join a multiblock already at the
 * ceiling belongs to none.
 */
@ApiStatus.Experimental
public final class MultiblockType<S> {
    /** The ceiling of a type that sets none. */
    public static final int DEFAULT_CEILING = 4096;

    private final ResourceLocation id;
    private final MemberRule members;
    private final CoreMode coreMode;
    private final ConflictRule conflictRule;
    private final JoinRule joinRule;
    private final FreeForm shape;
    private final ToIntFunction<Multiblock<S>> limit;
    private final IntSupplier ceiling;
    private final Supplier<S> newState;
    private final @Nullable Codec<S> stateCodec;
    private final MultiblockLogic<S> logic;
    private final boolean connectedTextures;

    private MultiblockType(Builder<S> builder, Supplier<S> newState) {
        this.id = builder.id;
        this.members = builder.members;
        this.coreMode = builder.coreMode;
        this.conflictRule = builder.conflictRule;
        this.joinRule = builder.joinRule;
        this.shape = new FreeForm(builder.saveMembers);
        this.limit = builder.limit;
        this.ceiling = builder.ceiling;
        this.newState = newState;
        this.stateCodec = builder.stateCodec;
        this.logic = builder.logic;
        this.connectedTextures = builder.connectedTextures;
    }

    /** The type's id, for saving and logs. */
    public ResourceLocation id() {
        return id;
    }

    /** Which blocks are members and cores. */
    public MemberRule members() {
        return members;
    }

    /** How the core is found. */
    public CoreMode coreMode() {
        return coreMode;
    }

    /** What two designated cores on the same parts do; unused in {@link CoreMode#ELECTED} mode. */
    public ConflictRule conflictRule() {
        return conflictRule;
    }

    /** Which neighbouring members join. */
    public JoinRule joinRule() {
        return joinRule;
    }

    /** The members' shape. */
    public MultiblockShape shape() {
        return shape;
    }

    /** The most members a fill takes, at least 1; read at every fill, so a config change applies at the next one. */
    public int ceiling() {
        return Math.max(1, ceiling.getAsInt());
    }

    /** How many members of {@code multiblock} may be active: the type's limit for its core, from 1 to the ceiling. */
    public int limit(Multiblock<S> multiblock) {
        return Math.clamp(limit.applyAsInt(multiblock), 1, ceiling());
    }

    /** A new state for a new multiblock's core; never null. */
    public S newState() {
        return Objects.requireNonNull(newState.get(), "newState");
    }

    /** How the core saves its state ({@link Builder#saveState}); empty when the state is not saved. */
    public Optional<Codec<S>> stateCodec() {
        return Optional.ofNullable(stateCodec);
    }

    /** The logic that hears this type's changes. */
    public MultiblockLogic<S> logic() {
        return logic;
    }

    /**
     * Whether Lib keeps the members' connections ({@link MultiblockConnections}) up to date, for a connected-texture
     * model; see {@link Builder#connectedTextures()}.
     */
    public boolean connectedTextures() {
        return connectedTextures;
    }

    @Override
    public String toString() {
        return "MultiblockType[" + id + "]";
    }

    /** Builds a {@link MultiblockType}; not thread-safe, use once. */
    @ApiStatus.Experimental
    public static final class Builder<S> {
        private final ResourceLocation id;
        private final MemberRule members;
        private CoreMode coreMode = CoreMode.ELECTED;
        private ConflictRule conflictRule = ConflictRule.NONE_WORK;
        private JoinRule joinRule = JoinRule.FACES;
        private boolean saveMembers = true;
        private ToIntFunction<Multiblock<S>> limit = multiblock -> Integer.MAX_VALUE;
        private IntSupplier ceiling = () -> DEFAULT_CEILING;
        private @Nullable Codec<S> stateCodec;
        private MultiblockLogic<S> logic = new MultiblockLogic<>() {
        };
        private boolean connectedTextures;

        Builder(ResourceLocation id, MemberRule members) {
            this.id = Objects.requireNonNull(id, "id");
            this.members = Objects.requireNonNull(members, "members");
        }

        /** How the core is found; {@link CoreMode#ELECTED} by default. */
        public Builder<S> core(CoreMode mode) {
            this.coreMode = Objects.requireNonNull(mode, "mode");
            return this;
        }

        /** What designated cores on the same parts do; {@link ConflictRule#NONE_WORK} by default. */
        public Builder<S> conflict(ConflictRule rule) {
            this.conflictRule = Objects.requireNonNull(rule, "rule");
            return this;
        }

        /** Which neighbouring members join; {@link JoinRule#FACES} by default. */
        public Builder<S> join(JoinRule rule) {
            this.joinRule = Objects.requireNonNull(rule, "rule");
            return this;
        }

        /**
         * How many members of a multiblock may be active (research, upgrades); the rest are dark. Called on the server
         * thread at every fill and limit check, with the multiblock's core and state; no limit below the ceiling by
         * default.
         */
        public Builder<S> limit(ToIntFunction<Multiblock<S>> limit) {
            this.limit = Objects.requireNonNull(limit, "limit");
            return this;
        }

        /** The most members a fill takes, usually a config value; {@link MultiblockType#DEFAULT_CEILING} by default. */
        public Builder<S> ceiling(IntSupplier ceiling) {
            this.ceiling = Objects.requireNonNull(ceiling, "ceiling");
            return this;
        }

        /** Whether the core saves its member list ({@link FreeForm#saveMembers()}); true by default. */
        public Builder<S> saveMembers(boolean save) {
            this.saveMembers = save;
            return this;
        }

        /**
         * Saves the core's state with {@code codec}, next to the member list ({@link MultiblockCore}); without it a
         * loaded core starts with a new state from the type. Encoded and decoded on the server thread when the core's
         * chunk saves and loads.
         */
        public Builder<S> saveState(Codec<S> codec) {
            this.stateCodec = Objects.requireNonNull(codec, "codec");
            return this;
        }

        /** The logic that hears the type's changes; one that does nothing by default. */
        public Builder<S> logic(MultiblockLogic<S> logic) {
            this.logic = Objects.requireNonNull(logic, "logic");
            return this;
        }

        /**
         * Keeps the members' connections up to date for Lib's connected-texture model: after every change Lib writes,
         * for the members it touched and their neighbours, which sides join a member of the same formed multiblock,
         * into the block state ({@link MultiblockConnections#properties()}, and {@link MultiblockConnections#formed()}
         * when the block has it) or into a block entity that is a {@link MultiblockConnections.Holder}. A placed block
         * gets its own connections on a block tick it schedules, since a block must not change its own state while it
         * is placed. Off by default: a type without the model pays nothing.
         */
        public Builder<S> connectedTextures() {
            this.connectedTextures = true;
            return this;
        }

        /** The type, whose cores start with states from {@code newState}. */
        public MultiblockType<S> build(Supplier<S> newState) {
            return new MultiblockType<>(this, Objects.requireNonNull(newState, "newState"));
        }
    }
}
