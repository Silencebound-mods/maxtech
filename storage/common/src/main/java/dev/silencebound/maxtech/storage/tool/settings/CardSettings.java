package dev.silencebound.maxtech.storage.tool.settings;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;

/**
 * What a settings card holds ({@code maxtech_storage:blueprint}): the kind of device it was copied from and that
 * device's settings as item components.
 */
public record CardSettings(ResourceLocation kind, DataComponentPatch settings) {
    public static final Codec<CardSettings> CODEC = RecordCodecBuilder.create(instance -> instance
            .group(ResourceLocation.CODEC.fieldOf("kind").forGetter(CardSettings::kind), DataComponentPatch.CODEC
                    .optionalFieldOf("settings", DataComponentPatch.EMPTY).forGetter(CardSettings::settings))
            .apply(instance, CardSettings::new));
    public static final StreamCodec<RegistryFriendlyByteBuf, CardSettings> STREAM_CODEC = StreamCodec.composite(
            ResourceLocation.STREAM_CODEC, CardSettings::kind, DataComponentPatch.STREAM_CODEC, CardSettings::settings,
            CardSettings::new);

    /** The settings for {@link DeviceSettings#paste()}. */
    public DataComponentMap components() {
        return settings.split().added();
    }
}
