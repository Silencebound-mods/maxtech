package dev.silencebound.maxtech.storage.crafting.share;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * What a Recipe Data item carries (component {@code recipe_data}): the id of its entry in the world's
 * {@link RecipeDataStore} and a summary for the tooltip, so the item stays small however many recipes it stands for.
 * The recipes themselves are only in the entry; an item whose entry is missing (another world, or dropped as one of the
 * oldest) holds nothing.
 *
 * @param id
 *            the entry's id
 * @param count
 *            how many recipes the entry held when copied
 * @param preview
 *            the main output names of the first few recipes, at most {@link #PREVIEW}
 */
public record RecipeDataRef(UUID id, int count, List<Component> preview) {
    /** How many output names the summary keeps. */
    public static final int PREVIEW = 3;

    public static final Codec<RecipeDataRef> CODEC = RecordCodecBuilder
            .create(instance -> instance.group(UUIDUtil.CODEC.fieldOf("id").forGetter(RecipeDataRef::id),
                    Codec.intRange(0, RecipeData.MAX_RECIPES).fieldOf("count").forGetter(RecipeDataRef::count),
                    ComponentSerialization.CODEC.listOf(0, PREVIEW).optionalFieldOf("preview", List.of())
                            .forGetter(RecipeDataRef::preview))
                    .apply(instance, RecipeDataRef::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, RecipeDataRef> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, RecipeDataRef::id, ByteBufCodecs.VAR_INT, RecipeDataRef::count,
            ComponentSerialization.STREAM_CODEC.apply(ByteBufCodecs.list(PREVIEW)), RecipeDataRef::preview,
            RecipeDataRef::new);

    public RecipeDataRef {
        preview = List.copyOf(preview.size() > PREVIEW ? preview.subList(0, PREVIEW) : preview);
    }
}
