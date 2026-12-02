package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.resource.EnergyKey;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.api.resource.StackKey;
import dev.silencebound.maxtech.lib.api.resource.UnknownResource;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.board.BoardMenu;
import dev.silencebound.maxtech.storage.cell.CellContents;
import dev.silencebound.maxtech.storage.crafting.generator.GeneratorSettings;
import dev.silencebound.maxtech.storage.crafting.order.OrderList;
import dev.silencebound.maxtech.storage.crafting.overview.CrafterManager;
import dev.silencebound.maxtech.storage.crafting.plan.CraftingPlanner;
import dev.silencebound.maxtech.storage.crafting.stock.StockPayloads;
import dev.silencebound.maxtech.storage.crafting.stock.StockRule;
import dev.silencebound.maxtech.storage.crafting.terminal.PatternDraft;
import dev.silencebound.maxtech.storage.crafting.terminal.PatternPanel;
import dev.silencebound.maxtech.storage.crafting.terminal.PatternTransfer;
import dev.silencebound.maxtech.storage.network.DeviceLabel;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * The saves, item components and payloads that kept the stack key format when Storage moved to stored keys (StoredKey
 * part e): generator outputs, pattern terminal drafts, cell summaries and the payloads on
 * {@link StorageKeys#STACK_STREAM_FORMAT} write exactly what {@code StackKey}'s codecs wrote, and read it back. The
 * payloads a client sends in that format carry only item and fluid keys.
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
        ResourceTestContent.init();
        register("kindkey_stack_format_saves", StackFormatGameTests::saves);
        register("kindkey_stack_format_stream", StackFormatGameTests::stream);
        register("kindkey_stack_format_stock_rules", StackFormatGameTests::stockRules);
        register("kindkey_stack_format_provider_outputs", StackFormatGameTests::providerOutputs);
        register("kindkey_stack_format_client_payloads", StackFormatGameTests::clientPayloads);
        register("kindkey_stack_or_kind_same_bytes", StackFormatGameTests::stackOrKind);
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
            StoredKey<?> storedKey = StorageKeys.wrap(key);
            helper.assertValueEqual(StorageKeys.STACK_FORMAT.encodeStart(ops, storedKey).getOrThrow(),
                    stackTag(ops, key), "the stack key format of " + key);
            helper.assertValueEqual(StorageKeys.STACK_FORMAT.parse(ops, stackTag(ops, key)).getOrThrow(), storedKey,
                    "an old tag of " + key + " reads back");

            GeneratorSettings settings = GeneratorSettings.DEFAULT.withOutput(Optional.of(storedKey));
            CompoundTag generator = (CompoundTag) GeneratorSettings.CODEC.encodeStart(ops, settings).getOrThrow();
            helper.assertValueEqual(generator.get("output"), stackTag(ops, key), "generator output of " + key);
            helper.assertValueEqual(GeneratorSettings.CODEC.parse(ops, generator).getOrThrow(), settings,
                    "generator settings of " + key + " round trip");

            PatternDraft.Input input = PatternDraft.Input.of(storedKey, 3);
            CompoundTag draft = (CompoundTag) PatternDraft.Input.CODEC.encodeStart(ops, input).getOrThrow();
            helper.assertValueEqual(draft.get("key"), stackTag(ops, key), "draft input of " + key);
            helper.assertValueEqual(PatternDraft.Input.CODEC.parse(ops, draft).getOrThrow(), input,
                    "draft input of " + key + " round trip");

            CellContents contents = new CellContents(List.of(new CellContents.Entry(storedKey, 7)), 1);
            CompoundTag summary = (CompoundTag) CellContents.CODEC.encodeStart(ops, contents).getOrThrow();
            Tag entry = summary.getList("top", Tag.TAG_COMPOUND).get(0);
            helper.assertValueEqual(((CompoundTag) entry).get("key"), stackTag(ops, key), "cell summary of " + key);
            helper.assertValueEqual(CellContents.CODEC.parse(ops, summary).getOrThrow(), contents,
                    "cell summary of " + key + " round trip");
        }
        StoredKey<?> energy = new StoredKey<>(ResourceTypes.ENERGY, EnergyKey.INSTANCE);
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
        StoredKey<?> energy = new StoredKey<>(ResourceTypes.ENERGY, EnergyKey.INSTANCE);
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

    private static RegistryFriendlyByteBuf buffer(GameTestHelper helper) {
        return new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
    }

    private static void writeRule(RegistryFriendlyByteBuf buffer, Optional<StackKey> key, StockRule rule) {
        ByteBufCodecs.optional(StackKey.STREAM_CODEC).encode(buffer, key);
        ByteBufCodecs.VAR_LONG.encode(buffer, rule.keep());
        ByteBufCodecs.VAR_LONG.encode(buffer, rule.restart());
        ByteBufCodecs.VAR_LONG.encode(buffer, rule.batch());
        ByteBufCodecs.VAR_INT.encode(buffer, rule.priority());
        ByteBufCodecs.VAR_INT.encode(buffer, rule.cpuTier());
        ByteBufCodecs.VAR_INT.encode(buffer, rule.redstone().id());
        ByteBufCodecs.BOOL.encode(buffer, rule.switchedOff());
    }

    /**
     * The stock tab's rules (both ways) send the optional key in {@code StackKey.STREAM_CODEC}'s format as before, and
     * a rule of another kind goes as a rule without a key.
     */
    private static void stockRules(GameTestHelper helper) {
        StockRule base = new StockRule(Optional.empty(), 64, 16, 8, 2, 1, StockRule.Redstone.HIGH, true);
        List<Optional<StoredKey<?>>> keys = List.of(Optional.of(StorageKeys.of(NAMED)),
                Optional.of(StorageKeys.of(WATER)), Optional.empty(),
                Optional.of(new StoredKey<>(ResourceTypes.ENERGY, EnergyKey.INSTANCE)));
        List<Optional<StackKey>> wire = List.of(Optional.of(NAMED), Optional.of(WATER), Optional.empty(),
                Optional.empty());
        for (int i = 0; i < keys.size(); i++) {
            StockRule rule = base.withKey(keys.get(i));
            RegistryFriendlyByteBuf old = buffer(helper);
            ByteBufCodecs.VAR_INT.encode(old, 3);
            ByteBufCodecs.VAR_LONG.encode(old, 42L);
            ByteBufCodecs.VAR_INT.encode(old, 5);
            writeRule(old, wire.get(i), rule);
            RegistryFriendlyByteBuf now = buffer(helper);
            StockPayloads.Edit.CODEC.encode(now, new StockPayloads.Edit(3, 42L, 5, rule));
            helper.assertTrue(old.equals(now), "the same bytes for a rule of " + keys.get(i));
            StockRule read = StockPayloads.Edit.CODEC.decode(old).rule();
            helper.assertValueEqual(read, base.withKey(wire.get(i).map(StorageKeys::wrap)),
                    "old bytes of a rule of " + keys.get(i) + " read back");
        }
        helper.succeed();
    }

    /** The crafter manager's rows send their outputs as a list in {@code StackKey.STREAM_CODEC}'s format as before. */
    private static void providerOutputs(GameTestHelper helper) {
        BlockPos pos = new BlockPos(1, 2, 3);
        CrafterManager.Provider provider = new CrafterManager.Provider(pos, Direction.EAST, true, DeviceLabel.NONE, 9,
                false, List.of(StorageKeys.of(NAMED), StorageKeys.of(WATER)));
        RegistryFriendlyByteBuf old = buffer(helper);
        ByteBufCodecs.VAR_INT.encode(old, 7);
        ByteBufCodecs.VAR_INT.encode(old, 1);
        BlockPos.STREAM_CODEC.encode(old, pos);
        Direction.STREAM_CODEC.encode(old, Direction.EAST);
        ByteBufCodecs.BOOL.encode(old, true);
        DeviceLabel.STREAM_CODEC.encode(old, DeviceLabel.NONE);
        ByteBufCodecs.VAR_INT.encode(old, 9);
        ByteBufCodecs.BOOL.encode(old, false);
        StackKey.STREAM_CODEC.apply(ByteBufCodecs.list(CrafterManager.MAX_OUTPUTS)).encode(old,
                List.<StackKey>of(NAMED, WATER));
        ByteBufCodecs.VAR_INT.encode(old, 0);
        ByteBufCodecs.VAR_INT.encode(old, 2);
        RegistryFriendlyByteBuf now = buffer(helper);
        CrafterManager.Providers.CODEC.encode(now, new CrafterManager.Providers(7, List.of(provider), 0, 2));
        helper.assertTrue(old.equals(now), "the same bytes for a provider row");
        helper.assertValueEqual(CrafterManager.Providers.CODEC.decode(old).providers(), List.of(provider),
                "old bytes of a provider row read back");
        helper.succeed();
    }

    /**
     * The formats that carry any stored key keep items and fluids byte for byte:
     * {@link StorageKeys#STACK_OR_KIND_FORMAT} saves them as {@code StackKey.CODEC} did and reads those saves back, and
     * both {@link StorageKeys#STACK_OR_KIND_TO_CLIENT} and {@link StorageKeys#STACK_OR_KIND_TO_SERVER} write
     * {@code StackKey.STREAM_CODEC}'s bytes (leading byte 0 for an item, 1 for a fluid) and read them back. A key of
     * another kind leads with byte 2 and saves as {@code StoredKey.CODEC} does.
     */
    private static void stackOrKind(GameTestHelper helper) {
        RegistryOps<Tag> ops = RegistryOps.create(NbtOps.INSTANCE, helper.getLevel().registryAccess());
        List<StreamCodec<RegistryFriendlyByteBuf, StoredKey<?>>> streams = List.of(StorageKeys.STACK_OR_KIND_TO_CLIENT,
                StorageKeys.STACK_OR_KIND_TO_SERVER);
        for (StackKey key : List.<StackKey>of(NAMED, WATER)) {
            StoredKey<?> storedKey = StorageKeys.wrap(key);
            helper.assertValueEqual(StorageKeys.STACK_OR_KIND_FORMAT.encodeStart(ops, storedKey).getOrThrow(),
                    stackTag(ops, key), "the save of " + key);
            helper.assertValueEqual(StorageKeys.STACK_OR_KIND_FORMAT.parse(ops, stackTag(ops, key)).getOrThrow(),
                    storedKey, "an old save of " + key + " reads back");
            for (StreamCodec<RegistryFriendlyByteBuf, StoredKey<?>> stream : streams) {
                RegistryFriendlyByteBuf old = buffer(helper);
                StackKey.STREAM_CODEC.encode(old, key);
                RegistryFriendlyByteBuf now = buffer(helper);
                stream.encode(now, storedKey);
                helper.assertTrue(old.equals(now), "the same bytes for " + key);
                helper.assertValueEqual((int) now.getByte(0), key instanceof FluidKey ? 1 : 0, "the leading byte");
                helper.assertValueEqual(stream.decode(old), storedKey, "old bytes of " + key + " read back");
                helper.assertValueEqual(old.readableBytes(), 0, "every byte read");
            }
        }
        StoredKey<Integer> other = new StoredKey<>(ResourceTestContent.SIMULATING, 7);
        helper.assertValueEqual(StorageKeys.STACK_OR_KIND_FORMAT.encodeStart(ops, other).getOrThrow(),
                StoredKey.CODEC.encodeStart(ops, other).getOrThrow(), "another kind saves as a stored key");
        for (StreamCodec<RegistryFriendlyByteBuf, StoredKey<?>> stream : streams) {
            RegistryFriendlyByteBuf buffer = buffer(helper);
            stream.encode(buffer, other);
            helper.assertValueEqual((int) buffer.getByte(0), 2, "another kind leads with byte 2");
            helper.assertValueEqual(stream.decode(buffer), other, "another kind reads back");
        }
        helper.succeed();
    }

    /** Whether {@code key} is an item or a fluid key, the only kinds the stack key format holds. */
    private static boolean itemOrFluid(StoredKey<?> key) {
        return (key.type() == ResourceTypes.ITEM && key.key() instanceof ItemKey)
                || (key.type() == ResourceTypes.FLUID && key.key() instanceof FluidKey);
    }

    /**
     * The payloads a client sends in the stack key format (pattern terminal ghosts and recipe transfers, board posts,
     * order lists) carry items and fluids and decode to item and fluid keys only; a key of any other kind cannot be
     * encoded, so a client can never send one.
     */
    private static void clientPayloads(GameTestHelper helper) {
        List<StoredKey<?>> others = List.of(new StoredKey<>(ResourceTypes.ENERGY, EnergyKey.INSTANCE), unknown());
        for (StoredKey<?> key : List.<StoredKey<?>>of(StorageKeys.of(NAMED), StorageKeys.of(WATER))) {
            List<StoredKey<?>> read = new ArrayList<>();
            read.add(roundTrip(helper, PatternPanel.Ghost.CODEC, new PatternPanel.Ghost(1, 2, key)).key());
            read.add(roundTrip(helper, BoardMenu.Post.CODEC, new BoardMenu.Post(1, key, 2)).item());
            read.add(roundTrip(helper, OrderList.Plan.CODEC,
                    new OrderList.Plan(1, 2, List.of(new CraftingPlanner.Root(key, 3)))).roots().getFirst().key());
            PatternTransfer.Entry entry = new PatternTransfer.Entry(key, 3, Optional.empty(), 1f);
            PatternTransfer transfer = roundTrip(helper, PatternTransfer.CODEC,
                    new PatternTransfer(1, Optional.empty(), Optional.empty(), List.of(entry), List.of(entry)));
            read.add(transfer.inputs().getFirst().key());
            read.add(transfer.outputs().getFirst().key());
            for (StoredKey<?> got : read) {
                helper.assertValueEqual(got, key, "a client payload's key");
                helper.assertTrue(itemOrFluid(got), "an item or fluid key: " + got);
            }
        }
        for (StoredKey<?> other : others) {
            refused(helper, PatternPanel.Ghost.CODEC, new PatternPanel.Ghost(1, 2, other), "a ghost of " + other);
            refused(helper, BoardMenu.Post.CODEC, new BoardMenu.Post(1, other, 2), "a post of " + other);
            refused(helper, OrderList.Plan.CODEC, new OrderList.Plan(1, 2, List.of(new CraftingPlanner.Root(other, 3))),
                    "an order of " + other);
            PatternTransfer.Entry entry = new PatternTransfer.Entry(other, 3, Optional.empty(), 1f);
            refused(helper, PatternTransfer.CODEC,
                    new PatternTransfer(1, Optional.empty(), Optional.empty(), List.of(entry), List.of()),
                    "a transfer of " + other);
        }
        helper.succeed();
    }

    /** An unknown resource of a kind no loaded mod registers. */
    private static StoredKey<?> unknown() {
        ResourceLocation kind = ResourceLocation.fromNamespaceAndPath("maxtech_missing", "essence");
        CompoundTag raw = new CompoundTag();
        raw.putString(StoredKey.TYPE_FIELD, kind.toString());
        return UnknownResource.key(kind, raw);
    }

    private static <T> T roundTrip(GameTestHelper helper, StreamCodec<RegistryFriendlyByteBuf, T> codec, T value) {
        RegistryFriendlyByteBuf buffer = buffer(helper);
        codec.encode(buffer, value);
        T read = codec.decode(buffer);
        helper.assertValueEqual(buffer.readableBytes(), 0, "every byte read");
        return read;
    }

    private static <T> void refused(GameTestHelper helper, StreamCodec<RegistryFriendlyByteBuf, T> codec, T value,
            String what) {
        boolean refused = false;
        try {
            codec.encode(buffer(helper), value);
        } catch (IllegalArgumentException e) {
            refused = true;
        }
        helper.assertTrue(refused, what + " cannot be sent");
    }
}
