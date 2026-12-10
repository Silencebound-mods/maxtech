package dev.silencebound.maxtech.farms.neoforge.datagen;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.animal.AnimalContent;
import dev.silencebound.maxtech.farms.animal.AnimalProduct;
import dev.silencebound.maxtech.farms.animal.ToolCardItem;
import dev.silencebound.maxtech.farms.neoforge.animal.AnimalSetup;
import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import net.minecraft.advancements.critereon.InventoryChangeTrigger;
import net.minecraft.advancements.critereon.ItemPredicate;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.PackOutput;
import net.minecraft.data.recipes.RecipeCategory;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.data.recipes.ShapedRecipeBuilder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.client.model.generators.ItemModelProvider;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.common.data.DataMapProvider;

/**
 * Datagen for animal yields (FM6 item 2): the shipped vanilla products, the tool cards' models, names and recipes, and
 * the honey fluid's name.
 */
final class AnimalData {
    private AnimalData() {
    }

    static void translations(BiConsumer<String, String> add) {
        add.accept(AnimalContent.card(ToolCardItem.Kind.SHEARS).get().getDescriptionId(), "Shears Card");
        add.accept(AnimalContent.card(ToolCardItem.Kind.BUCKET).get().getDescriptionId(), "Bucket Card");
        add.accept(AnimalContent.card(ToolCardItem.Kind.BOTTLE).get().getDescriptionId(), "Bottle Card");
        add.accept(AnimalContent.card(ToolCardItem.Kind.BOWL).get().getDescriptionId(), "Bowl Card");
        add.accept(AnimalContent.card(ToolCardItem.Kind.BRUSH).get().getDescriptionId(), "Brush Card");
        add.accept(ToolCardItem.tooltipKey(ToolCardItem.Kind.SHEARS), "Stall rows shear their animals: wool, comb");
        add.accept(ToolCardItem.tooltipKey(ToolCardItem.Kind.BUCKET), "Stall rows milk their animals");
        add.accept(ToolCardItem.tooltipKey(ToolCardItem.Kind.BOTTLE), "Stall rows collect honey");
        add.accept(ToolCardItem.tooltipKey(ToolCardItem.Kind.BOWL), "Stall rows collect stew, one bowl each");
        add.accept(ToolCardItem.tooltipKey(ToolCardItem.Kind.BRUSH), "Stall rows brush their animals: scutes");
        add.accept("fluid_type.maxtech_farms.honey", "Honey");
    }

    static void itemModels(ItemModelProvider items) {
        for (RegistryEntry<Item, ToolCardItem> card : AnimalContent.cards()) {
            items.basicItem(card.get());
        }
    }

    /** Placeholders until the balance pass: the tool between paper and copper, in the vat cards' pattern. */
    static void recipes(RecipeOutput output) {
        card(output, ToolCardItem.Kind.SHEARS, Items.SHEARS);
        card(output, ToolCardItem.Kind.BUCKET, Items.BUCKET);
        card(output, ToolCardItem.Kind.BOTTLE, Items.GLASS_BOTTLE);
        card(output, ToolCardItem.Kind.BOWL, Items.BOWL);
        card(output, ToolCardItem.Kind.BRUSH, Items.BRUSH);
    }

    private static void card(RecipeOutput output, ToolCardItem.Kind kind, Item tool) {
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, AnimalContent.card(kind).get()).pattern("XMX").pattern("MCM")
                .pattern("XMX").define('X', Tags.Items.INGOTS_COPPER).define('M', Items.PAPER).define('C', tool)
                .unlockedBy("has_tool",
                        InventoryChangeTrigger.TriggerInstance.hasItems(ItemPredicate.Builder.item().of(tool)))
                .save(output, MaxtechFarms.id(kind.id() + "_card"));
    }

    /**
     * The vanilla products (owner 2026-12-10): wool by colour with shears, milk with a bucket (as fluid without one),
     * mushroom stew with a bowl (one empty bowl each), honey with a bottle (as fluid without one) and comb with shears,
     * scutes from armadillos with a brush. Eggs and turtle scutes need no card, as the animals drop them by themselves.
     * Counts are vanilla's per use; the cycle time sets the rate.
     */
    static final class ProductProvider extends DataMapProvider {
        ProductProvider(PackOutput output, CompletableFuture<HolderLookup.Provider> registries) {
            super(output, registries);
        }

        @Override
        protected void gather(HolderLookup.Provider registries) {
            Builder<List<AnimalProduct>, EntityType<?>> map = builder(AnimalSetup.PRODUCTS);
            ResourceLocation shears = card(ToolCardItem.Kind.SHEARS);
            ResourceLocation bucket = card(ToolCardItem.Kind.BUCKET);
            Map<DyeColor, ResourceLocation> wool = new EnumMap<>(DyeColor.class);
            for (DyeColor colour : DyeColor.values()) {
                wool.put(colour, ResourceLocation.withDefaultNamespace(colour.getSerializedName() + "_wool"));
            }
            AnimalProduct milk = new AnimalProduct(id(Items.MILK_BUCKET), 1, 1, bucket, id(Items.BUCKET),
                    new AnimalProduct.FluidAmount(AnimalContent.MILK, AnimalContent.MILK_PER_BUCKET), Map.of());
            add(map, EntityType.SHEEP, new AnimalProduct(id(Items.WHITE_WOOL), 1, 3, shears, null, null, wool));
            add(map, EntityType.COW, milk);
            add(map, EntityType.GOAT, milk);
            add(map, EntityType.MOOSHROOM, milk, new AnimalProduct(id(Items.MUSHROOM_STEW), 1, 1,
                    card(ToolCardItem.Kind.BOWL), id(Items.BOWL), null, Map.of()));
            add(map, EntityType.CHICKEN, AnimalProduct.of(id(Items.EGG), 1, 1));
            add(map, EntityType.TURTLE, AnimalProduct.of(id(Items.TURTLE_SCUTE), 1, 1));
            add(map, EntityType.ARMADILLO, new AnimalProduct(id(Items.ARMADILLO_SCUTE), 1, 1,
                    card(ToolCardItem.Kind.BRUSH), null, null, Map.of()));
            add(map, EntityType.BEE,
                    new AnimalProduct(id(Items.HONEY_BOTTLE), 1, 1, card(ToolCardItem.Kind.BOTTLE),
                            id(Items.GLASS_BOTTLE),
                            new AnimalProduct.FluidAmount(id(AnimalContent.HONEY.get()),
                                    AnimalContent.HONEY_PER_BOTTLE),
                            Map.of()),
                    new AnimalProduct(id(Items.HONEYCOMB), 3, 3, shears, null, null, Map.of()));
        }

        private static void add(Builder<List<AnimalProduct>, EntityType<?>> map, EntityType<?> animal,
                AnimalProduct... products) {
            map.add(BuiltInRegistries.ENTITY_TYPE.getKey(animal), List.of(products), false);
        }

        private static ResourceLocation card(ToolCardItem.Kind kind) {
            return AnimalContent.card(kind).id();
        }

        private static ResourceLocation id(Item item) {
            return BuiltInRegistries.ITEM.getKey(item);
        }

        private static ResourceLocation id(Fluid fluid) {
            return BuiltInRegistries.FLUID.getKey(fluid);
        }
    }
}
