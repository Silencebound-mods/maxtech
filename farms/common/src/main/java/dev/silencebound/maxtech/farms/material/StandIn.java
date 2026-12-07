package dev.silencebound.maxtech.farms.material;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.Ingredient;

/**
 * One vanilla stand-in for a Farms material in {@code vanilla} mode, read from
 * {@code data/<namespace>/maxtech_farms/stand_ins/<name>.json}:
 * {@code {"replaces": "c:ingots/zinc", "stand_in": "#c:ingots/copper"}}. {@code replaces} is the item tag a recipe asks
 * for; {@code stand_in} is an item id, or a tag id after {@code #}.
 *
 * @param replaces
 *            the Farms material's item tag
 * @param standIn
 *            the item or tag id taken instead
 * @param tag
 *            whether {@code standIn} names a tag
 */
public record StandIn(TagKey<Item> replaces, ResourceLocation standIn, boolean tag) {
    private static final Codec<Target> TARGET = Codec.STRING.comapFlatMap(StandIn::parseTarget, Target::text);

    public static final Codec<StandIn> CODEC = RecordCodecBuilder
            .create(instance -> instance
                    .group(TagKey.codec(Registries.ITEM).fieldOf("replaces").forGetter(StandIn::replaces),
                            TARGET.fieldOf("stand_in")
                                    .forGetter(standIn -> new Target(standIn.standIn(), standIn.tag())))
                    .apply(instance, (replaces, target) -> new StandIn(replaces, target.id(), target.tag())));

    /** {@code replaces} taken as the item {@code item}. */
    public static StandIn item(TagKey<Item> replaces, ResourceLocation item) {
        return new StandIn(replaces, item, false);
    }

    /** {@code replaces} taken as any item of {@code tag}. */
    public static StandIn tag(TagKey<Item> replaces, TagKey<Item> tag) {
        return new StandIn(replaces, tag.location(), true);
    }

    /**
     * The ingredient taken instead: the tag, or the item; empty when the item is not registered (a pack naming another
     * mod's item that is not installed).
     */
    public Optional<Ingredient> ingredient() {
        if (tag) {
            return Optional.of(Ingredient.of(TagKey.create(Registries.ITEM, standIn)));
        }
        return BuiltInRegistries.ITEM.getOptional(standIn).map(Ingredient::of);
    }

    private static DataResult<Target> parseTarget(String text) {
        boolean tag = text.startsWith("#");
        return ResourceLocation.read(tag ? text.substring(1) : text).map(id -> new Target(id, tag));
    }

    private record Target(ResourceLocation id, boolean tag) {
        String text() {
            return tag ? "#" + id : id.toString();
        }
    }
}
