package dev.silencebound.maxtech.farms.animal;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.lib.api.registry.Registrar;
import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.material.Fluid;
// PLATFORM-LEAK: NeoForge's fluid types and flowing fluids; a mod's fluid is a Fluid plus a FluidType.
import net.neoforged.neoforge.fluids.BaseFlowingFluid;
// PLATFORM-LEAK: see above.
import net.neoforged.neoforge.fluids.FluidType;

/**
 * The animal products' content (FM6 item 2): the tool cards, and the honey fluid bees' honey comes out as when the
 * stall row has no empty bottles. Honey has no block or bucket: it only lives in tanks. Milk is NeoForge's milk fluid,
 * which the loader module turns on.
 */
public final class AnimalContent {
    /** The registry of NeoForge's fluid types; built by key since common does not import NeoForge's registries. */
    private static final ResourceKey<Registry<FluidType>> TYPE_REGISTRY = ResourceKey
            .createRegistryKey(ResourceLocation.fromNamespaceAndPath("neoforge", "fluid_type"));

    private static final Registrar<Item> ITEMS = Registrars.create(MaxtechFarms.MOD_ID, Registries.ITEM);
    private static final Registrar<FluidType> TYPES = Registrars.create(MaxtechFarms.MOD_ID, TYPE_REGISTRY);
    private static final Registrar<Fluid> FLUIDS = Registrars.create(MaxtechFarms.MOD_ID, Registries.FLUID);

    /** mB of honey in one honey bottle. */
    public static final int HONEY_PER_BOTTLE = 250;
    /** mB of milk in one milk bucket. */
    public static final int MILK_PER_BUCKET = 1000;
    /** NeoForge's milk fluid's id. */
    public static final ResourceLocation MILK = ResourceLocation.withDefaultNamespace("milk");
    /** The amber tint of honey (ARGB), until the textures pass. */
    public static final int HONEY_TINT = 0xFFF2A81E;

    private static final Map<ToolCardItem.Kind, RegistryEntry<Item, ToolCardItem>> CARDS = new EnumMap<>(
            ToolCardItem.Kind.class);
    static {
        for (ToolCardItem.Kind kind : ToolCardItem.Kind.values()) {
            CARDS.put(kind, ITEMS.register(kind.id() + "_card",
                    (ResourceLocation id) -> new ToolCardItem(new Item.Properties().stacksTo(16), kind)));
        }
    }

    public static final RegistryEntry<FluidType, FluidType> HONEY_TYPE = TYPES.register("honey",
            () -> new FluidType(FluidType.Properties.create().density(1400).viscosity(6000)));
    public static final RegistryEntry<Fluid, BaseFlowingFluid.Source> HONEY = FLUIDS.register("honey",
            () -> new BaseFlowingFluid.Source(honeyProperties()));
    public static final RegistryEntry<Fluid, BaseFlowingFluid.Flowing> FLOWING_HONEY = FLUIDS.register("flowing_honey",
            () -> new BaseFlowingFluid.Flowing(honeyProperties()));

    private AnimalContent() {
    }

    /** Loads the class so its entries are queued before registration; called from {@link MaxtechFarms#init()}. */
    public static void init() {
    }

    /** The tool card of {@code kind}. */
    public static RegistryEntry<Item, ToolCardItem> card(ToolCardItem.Kind kind) {
        return Objects.requireNonNull(CARDS.get(kind));
    }

    private static BaseFlowingFluid.Properties honeyProperties() {
        return new BaseFlowingFluid.Properties(HONEY_TYPE, HONEY, FLOWING_HONEY);
    }

    /** Every tool card, in {@link ToolCardItem.Kind} order. */
    public static List<RegistryEntry<Item, ToolCardItem>> cards() {
        List<RegistryEntry<Item, ToolCardItem>> out = new ArrayList<>();
        for (ToolCardItem.Kind kind : ToolCardItem.Kind.values()) {
            out.add(card(kind));
        }
        return out;
    }
}
