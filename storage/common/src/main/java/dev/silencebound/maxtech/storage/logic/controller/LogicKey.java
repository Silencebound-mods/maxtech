package dev.silencebound.maxtech.storage.logic.controller;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.UnknownResource;
import dev.silencebound.maxtech.lib.api.logic.NodeKey;
import dev.silencebound.maxtech.lib.logic.LogicGraph;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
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
 * Saved as the stored key itself (ADR-0017), as {@code {"tag": "c:ingots/iron"}} or as
 * {@code {"fluid_tag": "c:water"}}. Graphs saved before stored keys hold stack keys
 * ({@code {"kind": "item", "id": ...}}); {@link StorageKeys#CODEC} reads them as their stored keys. A key of a kind no
 * loaded mod registers loads as an unknown resource, counts 0, is never moved and saves back unchanged.
 */
public sealed interface LogicKey extends NodeKey {
    /**
     * One resource, components included: an item, a fluid or a resource of another stored kind (a Mekanism chemical),
     * which logic counts and moves through ports; energy and unknown kinds count 0 and are never moved. As a
     * {@link NodeKey}, an item or fluid by its registry id; another kind by its type's id.
     */
    record Stack(StoredKey<?> key) implements LogicKey {
        @Override
        public Kind kind() {
            return key.key() instanceof ItemKey ? Kind.ITEM : key.key() instanceof FluidKey ? Kind.FLUID : Kind.OTHER;
        }

        @Override
        public ResourceLocation id() {
            return switch (key.key()) {
                case ItemKey item -> BuiltInRegistries.ITEM.getKey(item.item());
                case FluidKey fluid -> BuiltInRegistries.FLUID.getKey(fluid.fluid());
                default -> key.typeId();
            };
        }
    }

    /** Every item in an item tag. */
    record Tag(TagKey<Item> tag) implements LogicKey {
        @Override
        public Kind kind() {
            return Kind.ITEM_TAG;
        }

        @Override
        public ResourceLocation id() {
            return tag.location();
        }
    }

    /** Every fluid in a fluid tag (M7L2 batch 2: the fluid amount node). */
    record FluidTag(TagKey<Fluid> tag) implements LogicKey {
        @Override
        public Kind kind() {
            return Kind.FLUID_TAG;
        }

        @Override
        public ResourceLocation id() {
            return tag.location();
        }
    }

    Codec<Tag> TAG_CODEC = TagKey.codec(Registries.ITEM).fieldOf("tag").xmap(Tag::new, Tag::tag).codec();
    Codec<FluidTag> FLUID_TAG_CODEC = TagKey.codec(Registries.FLUID).fieldOf("fluid_tag")
            .xmap(FluidTag::new, FluidTag::tag).codec();
    /**
     * Tags first: a stored key's codec needs its {@code kind} field, which a tag does not have, and each tag has its
     * own field name.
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

    static LogicKey of(StoredKey<?> key) {
        return new Stack(key);
    }

    /** An item key as a logic key. Allocates. */
    static LogicKey of(ItemKey key) {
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

    /**
     * This key as the controller's saved remote values name it: the record text from before Lib 0.36.0 renamed kind
     * keys to stored keys, kept so values saved before still match. Allocates; for saving and loading only.
     */
    static String savedText(LogicKey key) {
        if (key instanceof Stack(StoredKey<?> stored)) {
            Object inner = stored.key() instanceof UnknownResource unknown
                    ? "UnknownResource[kind=" + unknown.typeId() + ", raw=" + unknown.raw() + "]"
                    : stored.key();
            return "Stack[key=KindKey[kind=ResourceKind[" + stored.type().id() + "], key=" + inner + "]]";
        }
        return key.toString();
    }
}
