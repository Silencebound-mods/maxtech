package dev.silencebound.maxtech.storage.logic.controller;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.KindKey;
import dev.silencebound.maxtech.lib.api.resource.StackKey;
import dev.silencebound.maxtech.storage.logic.LogicGraph;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.material.Fluid;

/**
 * What an item setting of a logic graph names in game (the rule core's {@code K}): one resource ({@link Stack}), every
 * item in an item tag ({@link Tag}) or every fluid in a fluid tag ({@link FluidTag}). A count of a tag adds up the
 * totals of every item (or fluid) in it, like the condition switch's tag count; a tag cannot be crafted, so a craft
 * request or a job event for one does nothing. Immutable.
 *
 * <p>
 * Saved as the kind key itself (ADR-0017), as {@code {"tag": "c:ingots/iron"}} or as {@code {"fluid_tag": "c:water"}}.
 * Graphs saved before kind keys hold stack keys ({@code {"kind": "item", "id": ...}}); {@link StorageKeys#CODEC} reads
 * them as their kind keys. A key of a kind no loaded mod registers loads as an unknown resource, counts 0, is never
 * moved and saves back unchanged.
 */
public sealed interface LogicKey {
    /**
     * One resource, components included: an item or a fluid, which logic counts and moves; any other kind (energy, an
     * unknown kind) counts 0 and is never moved.
     */
    record Stack(KindKey<?> key) implements LogicKey {
    }

    /** Every item in an item tag. */
    record Tag(TagKey<Item> tag) implements LogicKey {
    }

    /** Every fluid in a fluid tag (M7L2 batch 2: the fluid amount node). */
    record FluidTag(TagKey<Fluid> tag) implements LogicKey {
    }

    Codec<Tag> TAG_CODEC = TagKey.codec(Registries.ITEM).fieldOf("tag").xmap(Tag::new, Tag::tag).codec();
    Codec<FluidTag> FLUID_TAG_CODEC = TagKey.codec(Registries.FLUID).fieldOf("fluid_tag")
            .xmap(FluidTag::new, FluidTag::tag).codec();
    /**
     * Tags first: a kind key's codec needs its {@code kind} field, which a tag does not have, and each tag has its own
     * field name.
     */
    Codec<LogicKey> CODEC = Codec.either(TAG_CODEC, Codec.either(FLUID_TAG_CODEC, StorageKeys.CODEC))
            .xmap(either -> either.map(tag -> (LogicKey) tag,
                    inner -> inner.map(fluidTag -> (LogicKey) fluidTag, Stack::new)), key -> switch (key) {
                        case Tag tag -> Either.left(tag);
                        case FluidTag fluidTag -> Either.right(Either.left(fluidTag));
                        case Stack stack -> Either.right(Either.right(stack.key()));
                    });
    /** The codec of graphs as the controller saves them. */
    Codec<LogicGraph<LogicKey>> GRAPH_CODEC = LogicGraph.codec(CODEC);

    static LogicKey of(KindKey<?> key) {
        return new Stack(key);
    }

    /** An item key as a logic key. Allocates. */
    static LogicKey of(ItemKey key) {
        return new Stack(StorageKeys.of(key));
    }

    /** An item or fluid key as a logic key; for the GameTests until KindKey part e2. Allocates. */
    static LogicKey of(StackKey key) {
        return new Stack(StorageKeys.of(key));
    }

    /** A fluid key as a logic key. Allocates. */
    static LogicKey of(FluidKey key) {
        return new Stack(StorageKeys.of(key));
    }

    static LogicKey tag(TagKey<Item> tag) {
        return new Tag(tag);
    }

    static LogicKey fluidTag(TagKey<Fluid> tag) {
        return new FluidTag(tag);
    }
}
