package dev.silencebound.maxtech.storage.port;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import java.util.List;

/**
 * What rolled-back storage bus moves left to settle with the network ({@link BusMoves}), as a port saves it: more than
 * 0 for the network to get, less than 0 for it to give up. Keys of a kind that is gone load as unknown resources and
 * stay saved until it is back.
 */
record BusStranded(StoredKey<?> key, long amount) {
    static final Codec<BusStranded> CODEC = RecordCodecBuilder
            .create(instance -> instance
                    .group(StorageKeys.CODEC.fieldOf("key").forGetter(BusStranded::key),
                            Codec.LONG.fieldOf("amount").forGetter(BusStranded::amount))
                    .apply(instance, BusStranded::new));
    static final Codec<List<BusStranded>> LIST_CODEC = CODEC.listOf();
}
