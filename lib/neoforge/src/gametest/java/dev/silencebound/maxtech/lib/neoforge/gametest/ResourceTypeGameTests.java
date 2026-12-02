package dev.silencebound.maxtech.lib.neoforge.gametest;

import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.api.resource.AmountUnit;
import dev.silencebound.maxtech.lib.api.resource.EnergyKey;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceType;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.lib.platform.RegistryHelper;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.lib.shim.saving.Nbt;
import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/** The built-in resource types with registry access, which the JUnit tests of {@code StoredKey} cannot build. */
@EventBusSubscriber(modid = MaxtechLib.MOD_ID)
public final class ResourceTypeGameTests {
    private static final String ROUND_TRIP = "resource_kinds_round_trip";
    private static final String REGISTRY = "resource_kinds_registry";
    private static final String SAVED_SHAPE = "resource_kinds_saved_shape";
    private static final RegistryHelper.Registrar<Consumer<GameTestHelper>> FUNCTIONS = Platform.get().registry()
            .registrar(MaxtechLib.MOD_ID, GameTestRegistries.TEST_FUNCTION);

    static {
        FUNCTIONS.register(ROUND_TRIP, () -> ResourceTypeGameTests::roundTrip);
        FUNCTIONS.register(REGISTRY, () -> ResourceTypeGameTests::registry);
        FUNCTIONS.register(SAVED_SHAPE, () -> ResourceTypeGameTests::savedShape);
    }

    private ResourceTypeGameTests() {
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechLib.id("resource_kinds"));
        for (String name : List.of(ROUND_TRIP, REGISTRY, SAVED_SHAPE)) {
            ResourceLocation id = MaxtechLib.id(name);
            event.registerTest(id,
                    new FunctionGameTestInstance(ResourceKey.create(GameTestRegistries.TEST_FUNCTION, id),
                            new TestData<>(environment, LibGameTests.EMPTY_STRUCTURE, 20, 0, true)));
        }
    }

    /**
     * An enchanted, named sword, water with a component and energy save as {@code kind} plus the key's own fields and
     * stream unchanged; draw bases drop the components; units format grouped.
     */
    private static void roundTrip(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
        sword.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SHARPNESS),
                3);
        sword.set(DataComponents.CUSTOM_NAME, Component.literal("Edge"));
        StoredKey<ItemKey> item = new StoredKey<>(ResourceTypes.ITEM, ItemKey.of(sword));
        StoredKey<FluidKey> fluid = new StoredKey<>(ResourceTypes.FLUID, FluidKey.of(Fluids.WATER,
                DataComponentPatch.builder().set(DataComponents.CUSTOM_NAME, Component.literal("Holy")).build()));
        StoredKey<EnergyKey> energy = new StoredKey<>(ResourceTypes.ENERGY, EnergyKey.INSTANCE);

        RegistryOps<Tag> ops = level.registryAccess().createSerializationContext(NbtOps.INSTANCE);
        for (StoredKey<?> key : List.of(item, fluid, energy)) {
            Tag saved = StoredKey.CODEC.encodeStart(ops, key).getOrThrow();
            helper.assertTrue(
                    saved instanceof CompoundTag compound
                            && Nbt.getStringOr(compound, StoredKey.TYPE_FIELD, "").equals(key.type().id().toString()),
                    "saved kind of " + key);
            helper.assertValueEqual(StoredKey.CODEC.parse(ops, saved).getOrThrow(), key, "loaded " + key.type());
        }
        CompoundTag savedItem = (CompoundTag) StoredKey.CODEC.encodeStart(ops, item).getOrThrow();
        helper.assertValueEqual(Nbt.getStringOr(savedItem, "id", ""), "minecraft:diamond_sword", "item id field");
        helper.assertTrue(savedItem.contains("components"), "item components field");
        CompoundTag savedEnergy = (CompoundTag) StoredKey.CODEC.encodeStart(ops, energy).getOrThrow();
        helper.assertValueEqual(savedEnergy.size(), 1, "energy saves only its kind");

        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
        StoredKey.CLIENTBOUND_STREAM_CODEC.encode(buffer, item);
        StoredKey.CLIENTBOUND_STREAM_CODEC.encode(buffer, fluid);
        StoredKey.CLIENTBOUND_STREAM_CODEC.encode(buffer, energy);
        helper.assertValueEqual(StoredKey.CLIENTBOUND_STREAM_CODEC.decode(buffer), item, "streamed item");
        helper.assertValueEqual(StoredKey.CLIENTBOUND_STREAM_CODEC.decode(buffer), fluid, "streamed fluid");
        helper.assertValueEqual(StoredKey.CLIENTBOUND_STREAM_CODEC.decode(buffer), energy, "streamed energy");
        helper.assertValueEqual(buffer.readableBytes(), 0, "bytes left");

        helper.assertValueEqual(item.drawBase(), new StoredKey<>(ResourceTypes.ITEM, ItemKey.of(Items.DIAMOND_SWORD)),
                "item draw base");
        helper.assertValueEqual(fluid.drawBase(), new StoredKey<>(ResourceTypes.FLUID, FluidKey.of(Fluids.WATER)),
                "fluid draw base");
        helper.assertValueEqual(energy.drawBase(), energy, "energy draw base");
        helper.assertValueEqual(ResourceTypes.FLUID.unit().format(1250).getString(), "1,250 mB", "fluid amount");
        helper.assertValueEqual(ResourceTypes.ENERGY.unit().format(12).getString(), "12 MU", "energy amount");
        helper.assertValueEqual(ResourceTypes.FLUID.unit().perBucket(), 1000L, "mB per bucket");
        helper.succeed();
    }

    /**
     * The built-in kinds save exactly as these literal tags, which worlds already hold: {@code kind} plus the key's own
     * fields, no {@code value}. Needs registries, so not a JUnit test.
     */
    private static void savedShape(GameTestHelper helper) {
        RegistryOps<Tag> ops = helper.getLevel().registryAccess().createSerializationContext(NbtOps.INSTANCE);
        DataComponentPatch small = DataComponentPatch.builder().set(DataComponents.MAX_STACK_SIZE, 16).build();
        CompoundTag components = new CompoundTag();
        components.putInt("minecraft:max_stack_size", 16);

        CompoundTag item = new CompoundTag();
        item.putString("kind", "maxtech_lib:item");
        item.putString("id", "minecraft:diamond_sword");
        assertSaved(helper, ops, new StoredKey<>(ResourceTypes.ITEM, ItemKey.of(Items.DIAMOND_SWORD)), item);
        CompoundTag itemWithComponents = item.copy();
        itemWithComponents.put("components", components.copy());
        assertSaved(helper, ops, new StoredKey<>(ResourceTypes.ITEM, ItemKey.of(Items.DIAMOND_SWORD, small)),
                itemWithComponents);

        CompoundTag fluid = new CompoundTag();
        fluid.putString("kind", "maxtech_lib:fluid");
        fluid.putString("id", "minecraft:water");
        assertSaved(helper, ops, new StoredKey<>(ResourceTypes.FLUID, FluidKey.of(Fluids.WATER)), fluid);
        CompoundTag fluidWithComponents = fluid.copy();
        fluidWithComponents.put("components", components.copy());
        assertSaved(helper, ops, new StoredKey<>(ResourceTypes.FLUID, FluidKey.of(Fluids.WATER, small)),
                fluidWithComponents);

        CompoundTag energy = new CompoundTag();
        energy.putString("kind", "maxtech_lib:energy");
        assertSaved(helper, ops, new StoredKey<>(ResourceTypes.ENERGY, EnergyKey.INSTANCE), energy);
        helper.succeed();
    }

    private static void assertSaved(GameTestHelper helper, RegistryOps<Tag> ops, StoredKey<?> key,
            CompoundTag expected) {
        helper.assertValueEqual(StoredKey.CODEC.encodeStart(ops, key).getOrThrow(), expected, "saved " + key);
        helper.assertValueEqual(StoredKey.CODEC.parse(ops, expected).getOrThrow(), key, "loaded " + expected);
    }

    /** The registry is frozen once the game runs; the built-ins come first and map back by id and index. */
    private static void registry(GameTestHelper helper) {
        helper.assertTrue(ResourceTypes.isFrozen(), "the registry is not frozen after common setup");
        boolean refused = false;
        try {
            ResourceTypes.register(MaxtechLib.id("too_late"), ItemKey.MAP_CODEC, ItemKey.STREAM_CODEC, key -> key,
                    AmountUnit.ITEMS);
        } catch (IllegalStateException expected) {
            refused = true;
        }
        helper.assertTrue(refused, "a kind registered after common setup");
        List<ResourceType<?>> builtIn = List.of(ResourceTypes.ITEM, ResourceTypes.FLUID, ResourceTypes.ENERGY);
        for (int i = 0; i < builtIn.size(); i++) {
            ResourceType<?> kind = builtIn.get(i);
            helper.assertValueEqual(kind.index(), i, "index of " + kind);
            helper.assertTrue(ResourceTypes.byIndex(i) == kind, "byIndex(" + i + ")");
            helper.assertValueEqual(ResourceTypes.byId(kind.id()), Optional.<ResourceType<?>>of(kind), "byId");
        }
        helper.assertValueEqual(ResourceTypes.ITEM.id(), MaxtechLib.id("item"), "item kind id");
        helper.assertValueEqual(ResourceTypes.FLUID.id(), MaxtechLib.id("fluid"), "fluid kind id");
        helper.assertValueEqual(ResourceTypes.ENERGY.id(), MaxtechLib.id("energy"), "energy kind id");
        helper.assertTrue(ResourceTypes.count() >= builtIn.size(), "kind count");
        helper.succeed();
    }
}
