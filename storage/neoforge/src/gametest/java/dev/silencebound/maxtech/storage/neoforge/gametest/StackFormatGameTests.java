package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.resource.EnergyKey;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.KindKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceKinds;
import dev.silencebound.maxtech.lib.api.resource.StackKey;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.cell.CellContents;
import dev.silencebound.maxtech.storage.crafting.generator.GeneratorSettings;
import dev.silencebound.maxtech.storage.crafting.terminal.PatternDraft;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * The saves, item components and payloads that kept the stack key format when Storage moved to kind keys (KindKey part
 * e): generator outputs, pattern terminal drafts, cell summaries and the payloads on
 * {@link StorageKeys#STACK_STREAM_FORMAT} write exactly what {@code StackKey}'s codecs wrote, and read it back.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class StackFormatGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechStorage.id("empty_16x12x16");
    private static final List<String> NAMES = new ArrayList<>();
    private static final ItemKey NAMED = ItemKey.of(Items.DIAMOND_SWORD,
            DataComponentPatch.builder().set(DataComponents.CUSTOM_NAME, Component.literal("Edge")).build());
    private static final FluidKey WATER = FluidKey.of(Fluids.WATER);

    static {
        StorageTestEnvironment.init();
        register("kindkey_stack_format_saves", StackFormatGameTests::saves);
        register("kindkey_stack_format_stream", StackFormatGameTests::stream);
    }

    private StackFormatGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        NAMES.add(name);
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("stack_format"),
                StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, STRUCTURE, 100);
        }
    }

    /** What {@code StackKey.CODEC} writes for {@code key}. */
    private static Tag stackTag(RegistryOps<Tag> ops, StackKey key) {
        return StackKey.CODEC.encodeStart(ops, key).getOrThrow();
    }

    private static void saves(GameTestHelper helper) {
        RegistryOps<Tag> ops = RegistryOps.create(NbtOps.INSTANCE, helper.getLevel().registryAccess());
        for (StackKey key : List.<StackKey>of(NAMED, WATER)) {
            KindKey<?> kindKey = StorageKeys.wrap(key);
            helper.assertValueEqual(StorageKeys.STACK_FORMAT.encodeStart(ops, kindKey).getOrThrow(), stackTag(ops, key),
                    "the stack key format of " + key);
            helper.assertValueEqual(StorageKeys.STACK_FORMAT.parse(ops, stackTag(ops, key)).getOrThrow(), kindKey,
                    "an old tag of " + key + " reads back");

            GeneratorSettings settings = GeneratorSettings.DEFAULT.withOutput(Optional.of(kindKey));
            CompoundTag generator = (CompoundTag) GeneratorSettings.CODEC.encodeStart(ops, settings).getOrThrow();
            helper.assertValueEqual(generator.get("output"), stackTag(ops, key), "generator output of " + key);
            helper.assertValueEqual(GeneratorSettings.CODEC.parse(ops, generator).getOrThrow(), settings,
                    "generator settings of " + key + " round trip");

            PatternDraft.Input input = PatternDraft.Input.of(kindKey, 3);
            CompoundTag draft = (CompoundTag) PatternDraft.Input.CODEC.encodeStart(ops, input).getOrThrow();
            helper.assertValueEqual(draft.get("key"), stackTag(ops, key), "draft input of " + key);
            helper.assertValueEqual(PatternDraft.Input.CODEC.parse(ops, draft).getOrThrow(), input,
                    "draft input of " + key + " round trip");

            CellContents contents = new CellContents(List.of(new CellContents.Entry(kindKey, 7)), 1);
            CompoundTag summary = (CompoundTag) CellContents.CODEC.encodeStart(ops, contents).getOrThrow();
            Tag entry = summary.getList("top", Tag.TAG_COMPOUND).get(0);
            helper.assertValueEqual(((CompoundTag) entry).get("key"), stackTag(ops, key), "cell summary of " + key);
            helper.assertValueEqual(CellContents.CODEC.parse(ops, summary).getOrThrow(), contents,
                    "cell summary of " + key + " round trip");
        }
        KindKey<?> energy = new KindKey<>(ResourceKinds.ENERGY, EnergyKey.INSTANCE);
        helper.assertTrue(StorageKeys.STACK_FORMAT.encodeStart(ops, energy).isError(),
                "energy has no stack key format");
        helper.succeed();
    }

    private static void stream(GameTestHelper helper) {
        for (StackKey key : List.<StackKey>of(NAMED, WATER)) {
            RegistryFriendlyByteBuf old = new RegistryFriendlyByteBuf(Unpooled.buffer(),
                    helper.getLevel().registryAccess());
            StackKey.STREAM_CODEC.encode(old, key);
            RegistryFriendlyByteBuf now = new RegistryFriendlyByteBuf(Unpooled.buffer(),
                    helper.getLevel().registryAccess());
            StorageKeys.STACK_STREAM_FORMAT.encode(now, StorageKeys.wrap(key));
            helper.assertTrue(old.equals(now), "the same bytes for " + key);
            helper.assertValueEqual(StorageKeys.STACK_STREAM_FORMAT.decode(old), StorageKeys.wrap(key),
                    "old bytes of " + key + " read back");
        }
        KindKey<?> energy = new KindKey<>(ResourceKinds.ENERGY, EnergyKey.INSTANCE);
        boolean refused = false;
        try {
            StorageKeys.STACK_STREAM_FORMAT
                    .encode(new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess()), energy);
        } catch (IllegalArgumentException e) {
            refused = true;
        }
        helper.assertTrue(refused, "energy is not sent in the stack key format");
        helper.succeed();
    }
}
