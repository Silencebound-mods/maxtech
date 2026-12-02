package dev.silencebound.maxtech.storage.research;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.silencebound.maxtech.lib.api.research.ResearchOption;
import dev.silencebound.maxtech.lib.api.research.ResearchOptionType;
import dev.silencebound.maxtech.storage.config.StorageServerConfig;
import dev.silencebound.maxtech.storage.research.puzzle.PuzzleType;
import dev.silencebound.maxtech.storage.research.puzzle.PuzzleTypes;
import net.minecraft.resources.ResourceLocation;

/**
 * Solve one of area D's puzzles at {@code difficulty} (0 to 2), a research option of type {@code puzzle}:
 * {@code {"type": "puzzle", "puzzle": "maxtech_storage:byte_packing", "difficulty": 1}}. Immutable.
 */
public record PuzzleOption(ResourceLocation puzzle, int difficulty) implements ResearchOption {
    static final MapCodec<PuzzleOption> CODEC = RecordCodecBuilder.mapCodec(instance -> instance
            .group(ResourceLocation.CODEC.fieldOf("puzzle").forGetter(PuzzleOption::puzzle),
                    Codec.intRange(0, 2).optionalFieldOf("difficulty", 0).forGetter(PuzzleOption::difficulty))
            .apply(instance, PuzzleOption::new));
    /** The option type, {@code puzzle}. */
    public static final ResearchOptionType<PuzzleOption> TYPE = new ResearchOptionType<>("puzzle", CODEC);

    @Override
    public ResearchOptionType<?> type() {
        return TYPE;
    }

    /**
     * Whether the puzzle is registered and enabled in the server config; one that is not cannot be started.
     */
    @Override
    public boolean offered() {
        return PuzzleTypes.get(puzzle).isPresent() && StorageServerConfig.puzzleEnabled(puzzle);
    }

    /** The difficulty it is played at: its own plus the puzzle's configured offset, clamped. */
    public int playedDifficulty() {
        return PuzzleType.clampDifficulty(difficulty + StorageServerConfig.puzzleDifficultyOffset(puzzle));
    }
}
