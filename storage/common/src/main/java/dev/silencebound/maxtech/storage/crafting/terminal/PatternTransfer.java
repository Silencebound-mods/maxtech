package dev.silencebound.maxtech.storage.crafting.terminal;

import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.storage.crafting.pattern.PatternCodecs;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import java.util.Optional;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;

/**
 * A recipe viewer's recipe as the Recipe Book editor takes it: its inputs and outputs as {@link Entry}s. Lists are
 * capped at {@link #MAX_INPUTS} and {@link #MAX_ENTRIES}, amounts and chances clamped, since a client sends them.
 */
public final class PatternTransfer {
    /** Most inputs: as many as any recipe holds. */
    public static final int MAX_INPUTS = PatternCodecs.MAX_INPUTS;
    /** Most outputs a recipe viewer sends. */
    public static final int MAX_ENTRIES = 16;

    private PatternTransfer() {
    }

    /** One input or output: its key, amount (mB for fluids), the tag it came from if any, and its chance. */
    public record Entry(StoredKey<?> key, long amount, Optional<ResourceLocation> tag, float chance) {
        public static final StreamCodec<RegistryFriendlyByteBuf, Entry> CODEC = StreamCodec.composite(
                StorageKeys.STACK_STREAM_FORMAT, Entry::key, ByteBufCodecs.VAR_LONG, Entry::amount,
                ByteBufCodecs.optional(ResourceLocation.STREAM_CODEC), Entry::tag, ByteBufCodecs.FLOAT, Entry::chance,
                Entry::new);

        public Entry {
            amount = Math.clamp(amount, 1, PatternCodecs.MAX_AMOUNT);
            chance = chance > 0f && chance <= 1f ? chance : 1f;
        }
    }
}
