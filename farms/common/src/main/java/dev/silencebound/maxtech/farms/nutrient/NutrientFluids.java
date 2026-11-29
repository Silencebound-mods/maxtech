package dev.silencebound.maxtech.farms.nutrient;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.lib.api.registry.Registrar;
import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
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
 * The basic nutrient medium: its fluid type, still and flowing fluid, liquid block and bucket. Later medium tiers join
 * {@link NutrientTags#MEDIA}.
 */
public final class NutrientFluids {
    /** The registry of NeoForge's fluid types; built by key since common does not import NeoForge's registries. */
    private static final ResourceKey<net.minecraft.core.Registry<FluidType>> TYPE_REGISTRY = ResourceKey
            .createRegistryKey(Identifier.fromNamespaceAndPath("neoforge", "fluid_type"));

    private static final Registrar<FluidType> TYPES = Registrars.create(MaxtechFarms.MOD_ID, TYPE_REGISTRY);
    private static final Registrar<Fluid> FLUIDS = Registrars.create(MaxtechFarms.MOD_ID, Registries.FLUID);
    private static final Registrar<Block> BLOCKS = Registrars.create(MaxtechFarms.MOD_ID, Registries.BLOCK);
    private static final Registrar<Item> ITEMS = Registrars.create(MaxtechFarms.MOD_ID, Registries.ITEM);

    /** The pale green tint of the basic medium (ARGB), until the textures pass. */
    public static final int BASIC_TINT = 0xFFC4F0C8;

    public static final RegistryEntry<FluidType, FluidType> BASIC_TYPE = TYPES.register("basic_medium",
            () -> new FluidType(FluidType.Properties.create().density(1100).viscosity(1200)));
    public static final RegistryEntry<Fluid, BaseFlowingFluid.Source> BASIC_SOURCE = FLUIDS.register("basic_medium",
            () -> new BaseFlowingFluid.Source(properties()));
    public static final RegistryEntry<Fluid, BaseFlowingFluid.Flowing> BASIC_FLOWING = FLUIDS
            .register("flowing_basic_medium", () -> new BaseFlowingFluid.Flowing(properties()));
    public static final RegistryEntry<Block, LiquidBlock> BASIC_BLOCK = BLOCKS.register("basic_medium",
            (Identifier id) -> new LiquidBlock(BASIC_SOURCE.get(),
                    BlockBehaviour.Properties.of().setId(ResourceKey.create(Registries.BLOCK, id))
                            .mapColor(MapColor.COLOR_LIGHT_GREEN).replaceable().noCollision().strength(100.0F)
                            .pushReaction(PushReaction.DESTROY).noLootTable().liquid().sound(SoundType.EMPTY)));
    public static final RegistryEntry<Item, BucketItem> BASIC_BUCKET = ITEMS.register("basic_medium_bucket",
            (Identifier id) -> new BucketItem(BASIC_SOURCE.get(), new Item.Properties()
                    .setId(ResourceKey.create(Registries.ITEM, id)).craftRemainder(Items.BUCKET).stacksTo(1)));

    private NutrientFluids() {
    }

    /** Loads the class so the registrars exist before registration; called from {@link MaxtechFarms#init()}. */
    public static void init() {
    }

    private static BaseFlowingFluid.Properties properties() {
        // Read lazily: the type registers after the fluids and the bucket after both.
        return new BaseFlowingFluid.Properties(BASIC_TYPE, BASIC_SOURCE, BASIC_FLOWING).bucket(BASIC_BUCKET)
                .block(BASIC_BLOCK);
    }
}
