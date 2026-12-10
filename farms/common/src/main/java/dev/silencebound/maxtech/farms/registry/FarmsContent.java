package dev.silencebound.maxtech.farms.registry;

import dev.silencebound.maxtech.farms.bench.ExperimentBenchBlock;
import dev.silencebound.maxtech.farms.bench.ExperimentBenchBlockEntity;
import dev.silencebound.maxtech.farms.bench.ExperimentBenchMenu;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.hub.LabHubBlock;
import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.lab.FluidPortBlock;
import dev.silencebound.maxtech.farms.lab.FluidPortBlockEntity;
import dev.silencebound.maxtech.farms.mixer.MixerBlock;
import dev.silencebound.maxtech.farms.mixer.MixerBlockEntity;
import dev.silencebound.maxtech.farms.nutrient.CanisterItem;
import dev.silencebound.maxtech.farms.nutrient.CanisterTier;
import dev.silencebound.maxtech.farms.sampler.SamplerItem;
import dev.silencebound.maxtech.farms.sampler.SamplerUpgradeRecipe;
import dev.silencebound.maxtech.farms.sampler.VialRecipe;
import dev.silencebound.maxtech.farms.sampler.SamplerUpgrades;
import dev.silencebound.maxtech.farms.sampler.UpgradeItem;
import dev.silencebound.maxtech.farms.sampler.VialItem;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import dev.silencebound.maxtech.farms.vat.VatCageBlock;
import dev.silencebound.maxtech.farms.vat.VatControllerBlock;
import dev.silencebound.maxtech.farms.vat.VatControllerBlockEntity;
import dev.silencebound.maxtech.farms.vat.VatSettings;
import dev.silencebound.maxtech.farms.vat.VatUpgradeItem;
import dev.silencebound.maxtech.lib.api.registry.Registrar;
import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.resources.ResourceKey;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import com.mojang.serialization.Codec;
// PLATFORM-LEAK: NeoForge's fluid content component, the canister's contents.
import net.neoforged.neoforge.fluids.SimpleFluidContent;

/** Farms' blocks, items, block entities and data components. */
public final class FarmsContent {
    private static final Registrar<DataComponentType<?>> COMPONENTS = Registrars.create(MaxtechFarms.MOD_ID,
            Registries.DATA_COMPONENT_TYPE);
    private static final Registrar<RecipeSerializer<?>> RECIPE_SERIALIZERS = Registrars.create(MaxtechFarms.MOD_ID,
            Registries.RECIPE_SERIALIZER);
    private static final Registrar<Item> ITEMS = Registrars.create(MaxtechFarms.MOD_ID, Registries.ITEM);
    private static final Registrar<Block> BLOCKS = Registrars.create(MaxtechFarms.MOD_ID, Registries.BLOCK);
    private static final Registrar<BlockEntityType<?>> BLOCK_ENTITIES = Registrars.create(MaxtechFarms.MOD_ID,
            Registries.BLOCK_ENTITY_TYPE);
    private static final Registrar<MenuType<?>> MENUS = Registrars.create(MaxtechFarms.MOD_ID, Registries.MENU);

    /** A specimen item's data. */
    public static final RegistryEntry<DataComponentType<?>, DataComponentType<Specimen>> SPECIMEN_DATA = COMPONENTS
            .register("specimen", () -> DataComponentType.<Specimen>builder().persistent(Specimen.CODEC)
                    .networkSynchronized(Specimen.STREAM_CODEC).build());

    /**
     * MU in a sampler. A sampler without it is fully charged, so a crafted one starts full; charging in the hand does
     * not replay the equip animation.
     */
    public static final RegistryEntry<DataComponentType<?>, DataComponentType<Long>> SAMPLER_CHARGE = COMPONENTS
            .register("sampler_charge", () -> DataComponentType.<Long>builder().persistent(Codec.LONG)
                    .networkSynchronized(ByteBufCodecs.VAR_LONG).build());

    /** The sampler's range upgrade tier, 1 to 3; absent when not upgraded. */
    public static final RegistryEntry<DataComponentType<?>, DataComponentType<Integer>> SAMPLER_RANGE_TIER = COMPONENTS
            .register("sampler_range_tier",
                    () -> DataComponentType.<Integer>builder().persistent(Codec.intRange(1, SamplerUpgrades.MAX_TIER))
                            .networkSynchronized(ByteBufCodecs.VAR_INT).build());

    /** The sampler's scan speed upgrade tier, 1 to 3; absent when not upgraded. */
    public static final RegistryEntry<DataComponentType<?>, DataComponentType<Integer>> SAMPLER_SPEED_TIER = COMPONENTS
            .register("sampler_speed_tier",
                    () -> DataComponentType.<Integer>builder().persistent(Codec.intRange(1, SamplerUpgrades.MAX_TIER))
                            .networkSynchronized(ByteBufCodecs.VAR_INT).build());

    /** The sampler's mineral upgrade tier, 1; absent when not upgraded. */
    public static final RegistryEntry<DataComponentType<?>, DataComponentType<Integer>> SAMPLER_MINERAL_TIER = COMPONENTS
            .register("sampler_mineral_tier",
                    () -> DataComponentType.<Integer>builder()
                            .persistent(Codec.intRange(1, SamplerUpgrades.Kind.MINERAL.maxTier()))
                            .networkSynchronized(ByteBufCodecs.VAR_INT).build());

    /** The sampler's botany upgrade tier, 1; absent when not upgraded. */
    public static final RegistryEntry<DataComponentType<?>, DataComponentType<Integer>> SAMPLER_BOTANY_TIER = COMPONENTS
            .register("sampler_botany_tier",
                    () -> DataComponentType.<Integer>builder()
                            .persistent(Codec.intRange(1, SamplerUpgrades.Kind.BOTANY.maxTier()))
                            .networkSynchronized(ByteBufCodecs.VAR_INT).build());

    /** The sampler's husbandry upgrade tier, 1; absent when not upgraded. */
    public static final RegistryEntry<DataComponentType<?>, DataComponentType<Integer>> SAMPLER_HUSBANDRY_TIER = COMPONENTS
            .register("sampler_husbandry_tier",
                    () -> DataComponentType.<Integer>builder()
                            .persistent(Codec.intRange(1, SamplerUpgrades.Kind.HUSBANDRY.maxTier()))
                            .networkSynchronized(ByteBufCodecs.VAR_INT).build());

    /** The medium a canister holds; absent on an empty one. */
    public static final RegistryEntry<DataComponentType<?>, DataComponentType<SimpleFluidContent>> CANISTER_FLUID = COMPONENTS
            .register("canister_fluid", () -> DataComponentType.<SimpleFluidContent>builder()
                    .persistent(SimpleFluidContent.CODEC).networkSynchronized(SimpleFluidContent.STREAM_CODEC).build());

    /** A gel vat's filter and rate on a controller item, from the vat whose controller it was; absent for defaults. */
    public static final RegistryEntry<DataComponentType<?>, DataComponentType<VatSettings>> VAT_SETTINGS = COMPONENTS
            .register("vat_settings", () -> DataComponentType.<VatSettings>builder().persistent(VatSettings.CODEC)
                    .networkSynchronized(VatSettings.STREAM_CODEC).build());

    public static final RegistryEntry<Item, SpecimenItem> SPECIMEN = ITEMS.register("specimen",
            (ResourceLocation id) -> new SpecimenItem(new Item.Properties().stacksTo(SpecimenItem.MAX_STACK)));
    public static final RegistryEntry<Item, SamplerItem> SAMPLER = ITEMS.register("sampler",
            (ResourceLocation id) -> new SamplerItem(new Item.Properties().stacksTo(1)));

    public static final RegistryEntry<Item, VialItem> VIAL = ITEMS.register("vial",
            (ResourceLocation id) -> new VialItem(new Item.Properties()));
    private static final Map<SamplerUpgrades.Kind, List<RegistryEntry<Item, UpgradeItem>>> UPGRADES = new EnumMap<>(
            SamplerUpgrades.Kind.class);
    static {
        for (SamplerUpgrades.Kind kind : SamplerUpgrades.Kind.values()) {
            List<RegistryEntry<Item, UpgradeItem>> tiers = new ArrayList<>();
            UPGRADES.put(kind, tiers);
            for (int tier = 1; tier <= kind.maxTier(); tier++) {
                int fixedTier = tier;
                tiers.add(ITEMS.register("sampler_" + kind.id() + "_upgrade_" + tier,
                        (ResourceLocation id) -> new UpgradeItem(new Item.Properties().stacksTo(16), kind, fixedTier)));
            }
        }
    }
    private static final Map<VatUpgradeItem.Kind, List<RegistryEntry<Item, VatUpgradeItem>>> VAT_UPGRADES = new EnumMap<>(
            VatUpgradeItem.Kind.class);
    static {
        for (VatUpgradeItem.Kind kind : VatUpgradeItem.Kind.values()) {
            List<RegistryEntry<Item, VatUpgradeItem>> tiers = new ArrayList<>();
            VAT_UPGRADES.put(kind, tiers);
            for (int tier = 1; tier <= kind.maxTier(); tier++) {
                int fixedTier = tier;
                tiers.add(ITEMS.register("vat_" + kind.id() + "_upgrade_" + tier,
                        (ResourceLocation id) -> new VatUpgradeItem(new Item.Properties().stacksTo(16), kind,
                                fixedTier)));
            }
        }
    }
    /** Applies an upgrade item to a sampler by crafting; see {@link SamplerUpgradeRecipe}. */
    public static final RegistryEntry<RecipeSerializer<?>, RecipeSerializer<SamplerUpgradeRecipe>> SAMPLER_UPGRADE_RECIPE = RECIPE_SERIALIZERS
            .register("sampler_upgrade", () -> SamplerUpgradeRecipe.SERIALIZER);
    /** Vial recipes, whose result count is the config's; see {@link VialRecipe}. */
    public static final RegistryEntry<RecipeSerializer<?>, RecipeSerializer<VialRecipe>> VIAL_RECIPE = RECIPE_SERIALIZERS
            .register("vial", () -> VialRecipe.SERIALIZER);

    public static final RegistryEntry<Block, LabHubBlock> LAB_HUB = BLOCKS.register("lab_hub",
            (ResourceLocation id) -> new LabHubBlock(
                    BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3.5F).sound(SoundType.METAL)));
    public static final RegistryEntry<Item, BlockItem> LAB_HUB_ITEM = ITEMS.register("lab_hub",
            (ResourceLocation id) -> new BlockItem(LAB_HUB.get(), new Item.Properties()));
    public static final RegistryEntry<BlockEntityType<?>, BlockEntityType<LabHubBlockEntity>> LAB_HUB_ENTITY = BLOCK_ENTITIES
            .register("lab_hub", () -> new BlockEntityType<>(LabHubBlockEntity::new, Set.of(LAB_HUB.get()), null));

    public static final RegistryEntry<Block, FluidPortBlock> FLUID_PORT = BLOCKS.register("fluid_port",
            (ResourceLocation id) -> new FluidPortBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL)
                    .strength(3.5F).sound(SoundType.METAL).requiresCorrectToolForDrops()));
    public static final RegistryEntry<Item, BlockItem> FLUID_PORT_ITEM = ITEMS.register("fluid_port",
            (ResourceLocation id) -> new BlockItem(FLUID_PORT.get(), new Item.Properties()));
    public static final RegistryEntry<BlockEntityType<?>, BlockEntityType<FluidPortBlockEntity>> FLUID_PORT_ENTITY = BLOCK_ENTITIES
            .register("fluid_port",
                    () -> new BlockEntityType<>(FluidPortBlockEntity::new, Set.of(FLUID_PORT.get()), null));

    public static final RegistryEntry<Item, CanisterItem> CANISTER_SMALL = canister(CanisterTier.SMALL);
    public static final RegistryEntry<Item, CanisterItem> CANISTER_MEDIUM = canister(CanisterTier.MEDIUM);
    public static final RegistryEntry<Item, CanisterItem> CANISTER_LARGE = canister(CanisterTier.LARGE);

    public static final RegistryEntry<Block, MixerBlock> MIXER = BLOCKS.register("mixer",
            (ResourceLocation id) -> new MixerBlock(
                    BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3.5F).sound(SoundType.METAL)));
    public static final RegistryEntry<Item, BlockItem> MIXER_ITEM = ITEMS.register("mixer",
            (ResourceLocation id) -> new BlockItem(MIXER.get(), new Item.Properties()));
    public static final RegistryEntry<BlockEntityType<?>, BlockEntityType<MixerBlockEntity>> MIXER_ENTITY = BLOCK_ENTITIES
            .register("mixer", () -> new BlockEntityType<>(MixerBlockEntity::new, Set.of(MIXER.get()), null));

    /** The experiment bench (FM3 item 3): runs bench cells on the lab network; a concept placeholder look. */
    public static final RegistryEntry<Block, ExperimentBenchBlock> EXPERIMENT_BENCH = BLOCKS
            .register("experiment_bench", (ResourceLocation id) -> new ExperimentBenchBlock(
                    BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3.5F).sound(SoundType.METAL)));
    public static final RegistryEntry<Item, BlockItem> EXPERIMENT_BENCH_ITEM = ITEMS.register("experiment_bench",
            (ResourceLocation id) -> new BlockItem(EXPERIMENT_BENCH.get(), new Item.Properties()));
    public static final RegistryEntry<BlockEntityType<?>, BlockEntityType<ExperimentBenchBlockEntity>> EXPERIMENT_BENCH_ENTITY = BLOCK_ENTITIES
            .register("experiment_bench",
                    () -> new BlockEntityType<>(ExperimentBenchBlockEntity::new, Set.of(EXPERIMENT_BENCH.get()), null));
    public static final RegistryEntry<MenuType<?>, MenuType<ExperimentBenchMenu>> EXPERIMENT_BENCH_MENU = MENUS
            .register("experiment_bench", () -> new MenuType<>(ExperimentBenchMenu::new, FeatureFlags.VANILLA_SET));

    /**
     * The gel vat's cage block: touching ones form one vat with the controller among them (FM3 item 7a); cheap, like
     * iron bars and glass. Plain: no block entity.
     */
    public static final RegistryEntry<Block, VatCageBlock> VAT_CAGE = BLOCKS.register("vat_cage",
            (ResourceLocation id) -> new VatCageBlock(BlockBehaviour.Properties.of().mapColor(MapColor.NONE)
                    .strength(1.5F).sound(SoundType.GLASS).noOcclusion()
                    .isValidSpawn((state, level, pos, type) -> false).isRedstoneConductor((state, level, pos) -> false)
                    .isSuffocating((state, level, pos) -> false).isViewBlocking((state, level, pos) -> false)));
    public static final RegistryEntry<Item, BlockItem> VAT_CAGE_ITEM = ITEMS.register("vat_cage",
            (ResourceLocation id) -> new BlockItem(VAT_CAGE.get(), new Item.Properties()));
    /** The gel vat's controller: the vat's core, a flush screen at the lower centre of one face (owner 2026-12-06). */
    public static final RegistryEntry<Block, VatControllerBlock> VAT_CONTROLLER = BLOCKS.register("vat_controller",
            (ResourceLocation id) -> new VatControllerBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL)
                    .strength(1.5F).sound(SoundType.METAL).noOcclusion().pushReaction(PushReaction.BLOCK)
                    .isValidSpawn((state, level, pos, type) -> false).isRedstoneConductor((state, level, pos) -> false)
                    .isSuffocating((state, level, pos) -> false).isViewBlocking((state, level, pos) -> false)));
    public static final RegistryEntry<Item, BlockItem> VAT_CONTROLLER_ITEM = ITEMS.register("vat_controller",
            (ResourceLocation id) -> new BlockItem(VAT_CONTROLLER.get(), new Item.Properties()));
    public static final RegistryEntry<BlockEntityType<?>, BlockEntityType<VatControllerBlockEntity>> VAT_CONTROLLER_ENTITY = BLOCK_ENTITIES
            .register("vat_controller",
                    () -> new BlockEntityType<>(VatControllerBlockEntity::new, Set.of(VAT_CONTROLLER.get()), null));

    /** The gel vat upgrade item for {@code kind} at {@code tier} (1 to {@link VatUpgradeItem.Kind#maxTier()}). */
    public static RegistryEntry<Item, VatUpgradeItem> vatUpgrade(VatUpgradeItem.Kind kind, int tier) {
        return Objects.requireNonNull(VAT_UPGRADES.get(kind)).get(tier - 1);
    }

    /** The upgrade item for {@code kind} at {@code tier} (1 to {@link SamplerUpgrades.Kind#maxTier()}). */
    public static RegistryEntry<Item, UpgradeItem> upgrade(SamplerUpgrades.Kind kind, int tier) {
        return Objects.requireNonNull(UPGRADES.get(kind)).get(tier - 1);
    }

    private FarmsContent() {
    }

    /** Loads the class so the registrars exist before registration; called from {@link MaxtechFarms#init()}. */
    public static void init() {
    }

    private static RegistryEntry<Item, CanisterItem> canister(CanisterTier tier) {
        return ITEMS.register(tier.id(),
                (ResourceLocation id) -> new CanisterItem(new Item.Properties().stacksTo(CanisterItem.EMPTY_STACK),
                        tier));
    }
}
