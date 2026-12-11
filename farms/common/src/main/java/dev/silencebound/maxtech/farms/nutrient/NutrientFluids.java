package dev.silencebound.maxtech.farms.nutrient;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.lib.api.registry.Registrar;
import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import java.util.function.Supplier;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
// PLATFORM-LEAK: NeoForge's fluid types and flowing fluids; a mod's fluid is a Fluid plus a FluidType.
import net.neoforged.neoforge.fluids.BaseFlowingFluid;
// PLATFORM-LEAK: see above.
import net.neoforged.neoforge.fluids.FluidType;

/**
 * The nutrient media of every {@link MediumTier}: each one's fluid type, still and flowing fluid, liquid block and
 * bucket; the still fluids are in {@link NutrientTags#MEDIA}. Also nucleotide gel, built the same way (its still fluid
 * in {@link NutrientTags#GEL}), and the nucleotide mix the mixer turns into gel.
 */
public final class NutrientFluids {
    /** The registry of NeoForge's fluid types; built by key since common does not import NeoForge's registries. */
    private static final ResourceKey<Registry<FluidType>> TYPE_REGISTRY = ResourceKey
            .createRegistryKey(ResourceLocation.fromNamespaceAndPath("neoforge", "fluid_type"));

    private static final Registrar<FluidType> TYPES = Registrars.create(MaxtechFarms.MOD_ID, TYPE_REGISTRY);
    private static final Registrar<Fluid> FLUIDS = Registrars.create(MaxtechFarms.MOD_ID, Registries.FLUID);
    private static final Registrar<Block> BLOCKS = Registrars.create(MaxtechFarms.MOD_ID, Registries.BLOCK);
    private static final Registrar<Item> ITEMS = Registrars.create(MaxtechFarms.MOD_ID, Registries.ITEM);

    /** The pale green tint of the basic medium (ARGB), until the textures pass. */
    public static final int BASIC_TINT = 0xFFC4F0C8;
    /** The warm orange tint of the enriched medium (ARGB), until the textures pass. */
    public static final int ENRICHED_TINT = 0xFFF0B070;
    /** The violet tint of the advanced medium (ARGB), until the textures pass. */
    public static final int ADVANCED_TINT = 0xFFC8A0F0;
    /** The deep violet tint of nucleotide gel (ARGB), darker than the advanced medium's, until the textures pass. */
    public static final int GEL_TINT = 0xFF8C50C8;

    /**
     * One medium's registered pieces.
     *
     * @param type
     *            its fluid type
     * @param source
     *            the still fluid
     * @param flowing
     *            the flowing fluid
     * @param block
     *            the liquid block
     * @param bucket
     *            the bucket
     */
    public record Medium(RegistryEntry<FluidType, FluidType> type, RegistryEntry<Fluid, BaseFlowingFluid.Source> source,
            RegistryEntry<Fluid, BaseFlowingFluid.Flowing> flowing, RegistryEntry<Block, LiquidBlock> block,
            RegistryEntry<Item, BucketItem> bucket) {
    }

    private static final Medium BASIC = medium("basic_medium", MapColor.COLOR_LIGHT_GREEN);
    private static final Medium ENRICHED = medium("enriched_medium", MapColor.COLOR_ORANGE);
    private static final Medium ADVANCED = medium("advanced_medium", MapColor.COLOR_PURPLE);
    /** Nucleotide gel: no medium tier, but a fluid with the same pieces. */
    public static final Medium GEL = medium("nucleotide_gel", MapColor.COLOR_PURPLE);

    public static final RegistryEntry<FluidType, FluidType> BASIC_TYPE = BASIC.type();
    public static final RegistryEntry<Fluid, BaseFlowingFluid.Source> BASIC_SOURCE = BASIC.source();
    public static final RegistryEntry<Fluid, BaseFlowingFluid.Flowing> BASIC_FLOWING = BASIC.flowing();
    public static final RegistryEntry<Block, LiquidBlock> BASIC_BLOCK = BASIC.block();
    public static final RegistryEntry<Item, BucketItem> BASIC_BUCKET = BASIC.bucket();

    public static final RegistryEntry<Fluid, BaseFlowingFluid.Source> ENRICHED_SOURCE = ENRICHED.source();
    public static final RegistryEntry<Fluid, BaseFlowingFluid.Flowing> ENRICHED_FLOWING = ENRICHED.flowing();
    public static final RegistryEntry<Block, LiquidBlock> ENRICHED_BLOCK = ENRICHED.block();
    public static final RegistryEntry<Item, BucketItem> ENRICHED_BUCKET = ENRICHED.bucket();

    public static final RegistryEntry<Fluid, BaseFlowingFluid.Source> ADVANCED_SOURCE = ADVANCED.source();
    public static final RegistryEntry<Fluid, BaseFlowingFluid.Flowing> ADVANCED_FLOWING = ADVANCED.flowing();
    public static final RegistryEntry<Block, LiquidBlock> ADVANCED_BLOCK = ADVANCED.block();
    public static final RegistryEntry<Item, BucketItem> ADVANCED_BUCKET = ADVANCED.bucket();

    public static final RegistryEntry<Fluid, BaseFlowingFluid.Source> GEL_SOURCE = GEL.source();
    public static final RegistryEntry<Item, BucketItem> GEL_BUCKET = GEL.bucket();

    /** Crafted from biomass and phosphorite; the mixer turns it and water into nucleotide gel. */
    public static final RegistryEntry<Item, Item> NUCLEOTIDE_MIX = ITEMS.register("nucleotide_mix",
            (ResourceLocation id) -> new Item(new Item.Properties()));

    private NutrientFluids() {
    }

    /** Loads the class so the registrars exist before registration; called from {@link MaxtechFarms#init()}. */
    public static void init() {
    }

    /** The pieces of {@code tier}'s medium. */
    public static Medium of(MediumTier tier) {
        return switch (tier) {
            case BASIC -> BASIC;
            case ENRICHED -> ENRICHED;
            case ADVANCED -> ADVANCED;
        };
    }

    private static Medium medium(String name, MapColor color) {
        // Each registration reads the finished holder lazily: the type registers after the fluids and the bucket after
        // both.
        Medium[] self = new Medium[1];
        Supplier<BaseFlowingFluid.Properties> properties = () -> new BaseFlowingFluid.Properties(self[0].type(),
                self[0].source(), self[0].flowing()).bucket(self[0].bucket()).block(self[0].block());
        RegistryEntry<FluidType, FluidType> type = TYPES.register(name,
                () -> new FluidType(FluidType.Properties.create().density(1100).viscosity(1200)));
        RegistryEntry<Fluid, BaseFlowingFluid.Source> source = FLUIDS.register(name,
                () -> new BaseFlowingFluid.Source(properties.get()));
        RegistryEntry<Fluid, BaseFlowingFluid.Flowing> flowing = FLUIDS.register("flowing_" + name,
                () -> new BaseFlowingFluid.Flowing(properties.get()));
        RegistryEntry<Block, LiquidBlock> block = BLOCKS.register(name,
                (ResourceLocation id) -> new LiquidBlock(source.get(),
                        BlockBehaviour.Properties.of().mapColor(color).replaceable().noCollission().strength(100.0F)
                                .pushReaction(PushReaction.DESTROY).noLootTable().liquid().sound(SoundType.EMPTY)));
        RegistryEntry<Item, BucketItem> bucket = ITEMS.register(name + "_bucket",
                (ResourceLocation id) -> new BucketItem(source.get(),
                        new Item.Properties().craftRemainder(Items.BUCKET).stacksTo(1)));
        self[0] = new Medium(type, source, flowing, block, bucket);
        return self[0];
    }
}
