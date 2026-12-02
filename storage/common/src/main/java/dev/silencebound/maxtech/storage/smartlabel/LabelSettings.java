package dev.silencebound.maxtech.storage.smartlabel;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import java.util.Optional;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.Item;

/**
 * A smart label's settings, saved with it and kept in its item ({@code maxtech_storage:smart_label}) when they differ
 * from a new label's. Immutable.
 *
 * @param mode
 *            what it shows
 * @param item
 *            the item whose count {@link LabelMode#ITEM} shows; empty until a player picks one, or while it shows
 *            {@code other}
 * @param other
 *            the resource of another kind than items (a chemical) whose count {@link LabelMode#ITEM} shows instead;
 *            saved as {@code other} with {@link StorageKeys#CODEC}, absent in labels saved before it
 */
public record LabelSettings(LabelMode mode, Optional<Item> item, Optional<StoredKey<?>> other) {
    public static final LabelSettings DEFAULT = new LabelSettings(LabelMode.ITEM, Optional.empty());
    public static final Codec<LabelSettings> CODEC = RecordCodecBuilder.create(instance -> instance
            .group(LabelMode.CODEC.optionalFieldOf("mode", LabelMode.ITEM).forGetter(LabelSettings::mode),
                    BuiltInRegistries.ITEM.byNameCodec().optionalFieldOf("item").forGetter(LabelSettings::item),
                    StorageKeys.CODEC.optionalFieldOf("other").forGetter(LabelSettings::other))
            .apply(instance, LabelSettings::new));
    public static final StreamCodec<RegistryFriendlyByteBuf, LabelSettings> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT.map(LabelMode::byId, LabelMode::id), LabelSettings::mode,
            ByteBufCodecs.optional(ByteBufCodecs.registry(Registries.ITEM)), LabelSettings::item,
            ByteBufCodecs.optional(StoredKey.CLIENTBOUND_STREAM_CODEC), LabelSettings::other, LabelSettings::new);

    public LabelSettings(LabelMode mode, Optional<Item> item) {
        this(mode, item, Optional.empty());
    }

    public LabelSettings withMode(LabelMode mode) {
        return new LabelSettings(mode, item, other);
    }

    /** Shows {@code item}'s count. */
    public LabelSettings withItem(Item item) {
        return new LabelSettings(LabelMode.ITEM, Optional.of(item));
    }

    /** Shows the count of {@code key}, a resource of another kind than items. */
    public LabelSettings withOther(StoredKey<?> key) {
        return new LabelSettings(LabelMode.ITEM, Optional.empty(), Optional.of(key));
    }

    /** Whether a count to show is set: an item or another kind's resource. */
    public boolean counts() {
        return item.isPresent() || other.isPresent();
    }
}
