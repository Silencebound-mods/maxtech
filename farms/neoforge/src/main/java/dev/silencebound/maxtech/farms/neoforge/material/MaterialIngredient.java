package dev.silencebound.maxtech.farms.neoforge.material;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.silencebound.maxtech.farms.material.MaterialMode;
import dev.silencebound.maxtech.farms.material.MaterialSwitch;
import dev.silencebound.maxtech.farms.material.StandIns;
import java.util.Arrays;
import java.util.stream.Stream;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.neoforge.common.crafting.ICustomIngredient;
import net.neoforged.neoforge.common.crafting.IngredientType;
import org.jspecify.annotations.Nullable;

/**
 * The ingredient {@code maxtech_farms:material} ({@code {"neoforge:ingredient_type": "maxtech_farms:material", "tag":
 * "c:ingots/zinc"}}): a Farms material asked for by its tag. It matches the tag in {@code full}, the material's vanilla
 * stand-in in {@code vanilla} ({@link StandIns}) and either in {@code light}, so every recipe that takes a Farms
 * material through it follows the switch. Simple, so clients get the resolved items and need no stand-in data. Any
 * recipe that stays in {@code vanilla} mode and uses a Farms mineral or alloy should ask for it this way.
 */
public final class MaterialIngredient implements ICustomIngredient {
    public static final MapCodec<MaterialIngredient> CODEC = RecordCodecBuilder.mapCodec(
            instance -> instance.group(TagKey.codec(Registries.ITEM).fieldOf("tag").forGetter(MaterialIngredient::tag))
                    .apply(instance, MaterialIngredient::new));

    private final TagKey<Item> tag;
    /** The ingredient for the mode and stand-in load it was resolved for. */
    private volatile @Nullable Resolved resolved;

    public MaterialIngredient(TagKey<Item> tag) {
        this.tag = tag;
    }

    /** A vanilla {@link Ingredient} asking for the Farms material {@code tag}. */
    public static Ingredient of(TagKey<Item> tag) {
        return new MaterialIngredient(tag).toVanilla();
    }

    /** The Farms material's tag. */
    public TagKey<Item> tag() {
        return tag;
    }

    /** What this takes in the mode in effect. */
    public Ingredient resolve() {
        MaterialMode mode = MaterialSwitch.mode();
        int generation = StandIns.generation();
        Resolved current = resolved;
        if (current == null || current.mode() != mode || current.generation() != generation) {
            current = new Resolved(mode, generation, StandIns.ingredient(tag, mode));
            resolved = current;
        }
        return current.ingredient();
    }

    @Override
    public boolean test(ItemStack stack) {
        return resolve().test(stack);
    }

    @Override
    public Stream<ItemStack> getItems() {
        return Arrays.stream(resolve().getItems());
    }

    @Override
    public boolean isSimple() {
        return true;
    }

    @Override
    public IngredientType<?> getType() {
        return MaterialSwitchSetup.INGREDIENT.get();
    }

    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof MaterialIngredient material && material.tag.equals(tag);
    }

    @Override
    public int hashCode() {
        return tag.hashCode();
    }

    @Override
    public String toString() {
        return "MaterialIngredient[" + tag.location() + "]";
    }

    private record Resolved(MaterialMode mode, int generation, Ingredient ingredient) {
    }
}
