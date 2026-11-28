package dev.silencebound.maxtech.lib.shim.saving;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.slf4j.Logger;

/**
 * Port only (1.21.1): the problem reporter of a block entity's rewritten {@code saveAdditional}/{@code loadAdditional}
 * (port/rules/saving.py). 26.1's BlockEntity collects the problems of one save or load and logs them as a tree; here
 * each problem is logged as it happens, with its path, at the same level.
 */
public final class PortSaving {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** 26.1's {@code ExtraCodecs.NBT}: any tag, passed through as is with NbtOps and converted with other ops. */
    public static final Codec<Tag> NBT = Codec.PASSTHROUGH.xmap(d -> d.convert(NbtOps.INSTANCE).getValue(),
            tag -> new Dynamic<>(NbtOps.INSTANCE, tag));

    private static final ThreadLocal<Boolean> SKIP_SIDE_EFFECTS = ThreadLocal.withInitial(() -> false);

    private PortSaving() {
    }

    /**
     * Runs {@code change} (a block change) without the block entities' {@code preRemoveSideEffects}, as 26.1's
     * {@code Block.UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS} flag does; 1.21.1 has no such flag.
     */
    public static void withoutSideEffects(Runnable change) {
        boolean before = SKIP_SIDE_EFFECTS.get();
        SKIP_SIDE_EFFECTS.set(true);
        try {
            change.run();
        } finally {
            SKIP_SIDE_EFFECTS.set(before);
        }
    }

    /** Whether the current block change skips the block entities' {@code preRemoveSideEffects}. */
    public static boolean skippingSideEffects() {
        return SKIP_SIDE_EFFECTS.get();
    }

    /** A reporter that logs each problem with the field path below {@code owner} (a block entity's {@link #problemPath}). */
    public static ProblemReporter reporter(Object owner) {
        return new Logging(owner instanceof BlockEntity be ? problemPath(be).get() : owner.getClass().getSimpleName(),
                "");
    }

    /** 26.1's {@code BlockEntity.problemPath()}: the block entity's type and position. */
    public static ProblemReporter.PathElement problemPath(BlockEntity be) {
        return () -> {
            ResourceLocation type = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(be.getType());
            return (type != null ? type.toString() : be.getClass().getName()) + "@" + be.getBlockPos();
        };
    }

    private record Logging(String owner, String path) implements ProblemReporter {
        @Override
        public ProblemReporter forChild(PathElement element) {
            return new Logging(owner, path + element.get());
        }

        @Override
        public void report(Problem problem) {
            LOGGER.warn("[{}] Serialization error at {}: {}", owner, path.isEmpty() ? "root" : path,
                    problem.description());
        }
    }

    /** 26.1's {@code ItemStackWithSlot}: one stack of a container and its slot (0 to 255). */
    private record SlotStack(int slot, ItemStack stack) {
        static final Codec<SlotStack> CODEC = RecordCodecBuilder.create(i -> i
                .group(Codec.BYTE.xmap(b -> b & 255, s -> (byte) s.intValue()).fieldOf("Slot").orElse(0)
                        .forGetter(SlotStack::slot),
                        MapCodec.assumeMapUnsafe(ItemStack.CODEC).forGetter(SlotStack::stack))
                .apply(i, SlotStack::new));
    }

    /**
     * 26.1's {@code ContainerHelper.saveAllItems(ValueOutput, NonNullList)}: the non-empty stacks under {@code Items},
     * each with its {@code Slot}, the format 1.21.1's tag version writes.
     */
    public static void saveAllItems(ValueOutput output, NonNullList<ItemStack> items) {
        saveAllItems(output, items, true);
    }

    /** 26.1's {@code saveAllItems(output, items, alsoWhenEmpty)}: without stacks, no {@code Items} unless asked. */
    public static void saveAllItems(ValueOutput output, NonNullList<ItemStack> items, boolean alsoWhenEmpty) {
        ValueOutput.TypedOutputList<SlotStack> list = output.list("Items", SlotStack.CODEC);
        for (int i = 0; i < items.size(); i++) {
            ItemStack stack = items.get(i);
            if (!stack.isEmpty()) {
                list.add(new SlotStack(i, stack));
            }
        }
        if (list.isEmpty() && !alsoWhenEmpty) {
            output.discard("Items");
        }
    }

    /** 26.1's {@code ContainerHelper.loadAllItems(ValueInput, NonNullList)}; stacks of slots past the list stay out. */
    public static void loadAllItems(ValueInput input, NonNullList<ItemStack> items) {
        for (SlotStack saved : input.listOrEmpty("Items", SlotStack.CODEC)) {
            if (saved.slot() < items.size()) {
                items.set(saved.slot(), saved.stack());
            }
        }
    }
}
