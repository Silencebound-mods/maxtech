package dev.silencebound.maxtech.farms.animal;

import com.mojang.logging.LogUtils;
import dev.silencebound.maxtech.farms.MaxtechFarms;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * The animal products data map {@code maxtech_farms:animal_products} (entity type to a list of {@link AnimalProduct}),
 * resolved to items and fluids. The data map type itself is NeoForge's, so the loader module registers it and hands its
 * lookup over ({@link #install}); a later pack's list for the same animal is added to the earlier ones, and
 * {@code "replace": true} swaps it. An animal with no entry has no products and gives its loot only. Resolved lists are
 * kept per animal until the data maps reload ({@link #clear}); a product naming an item, card, container or fluid no
 * registry has is skipped with a log line. Server thread.
 */
public final class AnimalProducts {
    /** The data map's id; its files are {@code data/<namespace>/data_maps/entity_type/animal_products.json}. */
    public static final ResourceLocation ID = MaxtechFarms.id("animal_products");

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final DyeColor[] COLOURS = DyeColor.values();

    /** Where the data map's raw values come from. */
    @FunctionalInterface
    public interface Source {
        /** The products {@code type} has in the loaded data map; empty when it has none. */
        List<AnimalProduct> of(EntityType<?> type);
    }

    /**
     * One product resolved against the registries. Immutable; any thread.
     *
     * @param item
     *            the item one product is, unless {@link #item(DyeColor)} gives another by colour
     * @param min
     *            the least count per cycle
     * @param max
     *            the greatest count per cycle
     * @param card
     *            the card the stall row must hold, or null when it needs none
     * @param container
     *            the empty item one product fills, or null when it needs none
     * @param fluid
     *            the fluid it is without a container, or null when it needs the container
     * @param amount
     *            mB of {@code fluid} per product; 0 without a fluid
     * @param byColour
     *            the item for each {@link DyeColor} by id, or empty when the product has no colours
     */
    public record Product(Item item, int min, int max, @Nullable Item card, @Nullable Item container,
            @Nullable Fluid fluid, int amount, List<Item> byColour) {
        public Product {
            byColour = List.copyOf(byColour);
        }

        /** The item for an animal of {@code colour} (null for an animal without one). */
        public Item item(@Nullable DyeColor colour) {
            return colour == null || byColour.isEmpty() ? item : byColour.get(colour.getId());
        }
    }

    private static Source source = type -> List.of();
    private static final Reference2ObjectOpenHashMap<EntityType<?>, List<Product>> RESOLVED = new Reference2ObjectOpenHashMap<>();

    private AnimalProducts() {
    }

    /** Hands the data map's lookup to common code; once, during mod construction. */
    public static void install(Source lookup) {
        source = lookup;
        clear();
    }

    /** Forgets the resolved lists; the data maps or the registries reloaded. */
    public static void clear() {
        RESOLVED.clear();
    }

    /** {@code type}'s products, resolved; empty for an animal with no entry. */
    public static List<Product> of(EntityType<?> type) {
        List<Product> products = RESOLVED.get(type);
        if (products == null) {
            products = resolve(BuiltInRegistries.ENTITY_TYPE.getKey(type), source.of(type));
            RESOLVED.put(type, products);
        }
        return products;
    }

    /** Resolves {@code products} of the animal {@code animal}; each one naming a missing id is logged and left out. */
    public static List<Product> resolve(ResourceLocation animal, List<AnimalProduct> products) {
        if (products.isEmpty()) {
            return List.of();
        }
        List<Product> out = new ArrayList<>(products.size());
        for (AnimalProduct product : products) {
            Product resolved = resolve(animal, product);
            if (resolved != null) {
                out.add(resolved);
            }
        }
        return List.copyOf(out);
    }

    private static @Nullable Product resolve(ResourceLocation animal, AnimalProduct product) {
        Item item = item(product.item());
        if (item == null) {
            return skip(animal, product, "no item " + product.item());
        }
        Item card = null;
        if (product.card() != null) {
            card = item(product.card());
            if (card == null) {
                return skip(animal, product, "no card item " + product.card());
            }
        }
        Item container = null;
        if (product.container() != null) {
            container = item(product.container());
            if (container == null) {
                return skip(animal, product, "no container item " + product.container());
            }
        }
        Fluid fluid = null;
        int amount = 0;
        AnimalProduct.FluidAmount wanted = product.fluid();
        if (wanted != null) {
            fluid = BuiltInRegistries.FLUID.get(wanted.id());
            if (fluid.isSame(Fluids.EMPTY)) {
                return skip(animal, product, "no fluid " + wanted.id());
            }
            amount = wanted.amount();
        }
        List<Item> byColour = List.of();
        if (!product.colours().isEmpty()) {
            Item[] coloured = new Item[COLOURS.length];
            Arrays.fill(coloured, item);
            byColour(animal, product, coloured);
            byColour = Arrays.asList(coloured);
        }
        return new Product(item, product.min(), product.max(), card, container, fluid, amount, byColour);
    }

    private static void byColour(ResourceLocation animal, AnimalProduct product, Item[] coloured) {
        for (Map.Entry<DyeColor, ResourceLocation> colour : product.colours().entrySet()) {
            Item found = item(colour.getValue());
            if (found == null) {
                LOGGER.error("Farms animal product {} of {}: no item {} for {}; it gives {}", product.item(), animal,
                        colour.getValue(), colour.getKey().getSerializedName(), product.item());
            } else {
                coloured[colour.getKey().getId()] = found;
            }
        }
    }

    private static @Nullable Product skip(ResourceLocation animal, AnimalProduct product, String reason) {
        LOGGER.error("Skipping Farms animal product {} of {}: {}", product.item(), animal, reason);
        return null;
    }

    private static @Nullable Item item(ResourceLocation id) {
        Item item = BuiltInRegistries.ITEM.get(id);
        return item.equals(Items.AIR) ? null : item;
    }
}
