package dev.silencebound.maxtech.lib.api.resource;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import java.util.function.UnaryOperator;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.ApiStatus;

/**
 * A type of resource that tanks, gauges, menu values and conduit contents can carry: items, fluids and energy are built
 * in ({@link ResourceTypes}), other mods' resources (chemicals, magic sources) come from Lib's compat modules.
 * {@code K} is the type's key type, a resource without an amount; amounts go next to it as a {@code long} in
 * {@link #unit()}. Created only by {@link ResourceTypes#register}; compared by identity. Immutable; any thread.
 *
 * @param <K>
 *            the key type, immutable with value equality
 */
@ApiStatus.Experimental
public final class ResourceType<K> {
    private final ResourceLocation id;
    private final Codec<K> codec;
    private final MapCodec<K> fields;
    private final StreamCodec<RegistryFriendlyByteBuf, K> streamCodec;
    private final UnaryOperator<K> drawBase;
    private final AmountUnit unit;
    private final int index;

    ResourceType(ResourceLocation id, Codec<K> codec, MapCodec<K> fields,
            StreamCodec<RegistryFriendlyByteBuf, K> streamCodec, UnaryOperator<K> drawBase, AmountUnit unit,
            int index) {
        this.id = id;
        this.codec = codec;
        this.fields = fields;
        this.streamCodec = streamCodec;
        this.drawBase = drawBase;
        this.unit = unit;
        this.index = index;
    }

    /**
     * The type's id, which is what saves and the network name it by ({@code maxtech_lib:item}); types for other mods'
     * resources are in Lib's namespace too ({@code maxtech_lib:mekanism_chemical}).
     */
    public ResourceLocation id() {
        return id;
    }

    /**
     * Saves a key on its own, without its type. {@link StoredKey#CODEC} saves it next to {@code kind}: as its fields
     * for a type registered with a {@code MapCodec}, under {@code value} for one registered with a {@code Codec}.
     */
    public Codec<K> codec() {
        return codec;
    }

    /** The fields {@link StoredKey#CODEC} saves next to {@code kind}: the registered map codec, or {@code value}. */
    MapCodec<K> fields() {
        return fields;
    }

    /**
     * Sends a key on its own, without its type. {@link StoredKey#CLIENTBOUND_STREAM_CODEC} (server to client) and
     * {@link StoredKey#SERVERBOUND_STREAM_CODEC} (client to server) send it after the type id, framed with its length
     * so a receiver without this type can skip it.
     */
    public StreamCodec<RegistryFriendlyByteBuf, K> streamCodec() {
        return streamCodec;
    }

    /**
     * {@code key} without what only tells variants apart (an item's or fluid's components), for drawing: a gauge or
     * tube draws every variant of one base the same. Returns {@code key} itself when it has nothing to strip.
     */
    public K drawBase(K key) {
        return drawBase.apply(key);
    }

    /** How amounts of this type are counted and shown. */
    public AmountUnit unit() {
        return unit;
    }

    /**
     * The type's index in this game session, from 0 in registration order (the built-in types are 0, 1 and 2), for
     * per-type arrays; {@link ResourceTypes#byIndex} maps it back. Never save or send it: another session or the other
     * side may number types differently. {@link UnknownResource#TYPE} is not registered and has index -1.
     */
    public int index() {
        return index;
    }

    @Override
    public String toString() {
        return "ResourceType[" + id + "]";
    }
}
