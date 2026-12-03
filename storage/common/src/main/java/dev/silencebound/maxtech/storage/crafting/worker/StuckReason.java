package dev.silencebound.maxtech.storage.crafting.worker;

import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.registry.ModContent;
import io.netty.buffer.ByteBuf;
import java.util.function.IntFunction;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.ByIdMap;

/**
 * Why a worker holds a craft up (M7C item 9), as the job view names it. A worker finds it out while it works: when its
 * machine refuses a batch, when the network will not take the outputs, or when the network or the machine has no FE.
 */
public enum StuckReason {
    /** The machine would not take the batch's inputs (its input slots are full), or the assembler has no room. */
    MACHINE_FULL("machine_full", "the machine is full"),
    /** The outputs are in the machine but storage will not take them, so they stay and block the machine. */
    OUTPUT_BLOCKED("output_blocked", "its output is blocked: storage takes no more"),
    /** The worker's network has no power, or the machine reports no FE while a batch waits in it. */
    NO_POWER("no_power", "no power"),
    /**
     * A generator (M7C item 11) switched its machine on but nothing arrived within
     * {@code crafting.generatorTimeoutTicks}.
     */
    NOTHING_ARRIVED("nothing_arrived", "nothing arrived from the machine"),
    /**
     * A stonecutting or smithing pattern's recipe no longer gives the pattern's output (B09 item 16: a datapack changed
     * it), so the assembler refuses it instead of making something else.
     */
    RECIPE_CHANGED("recipe_changed", "its recipe no longer makes the pattern's output"),
    /**
     * A machine without transactions (Mekanism's) took less of the last batch than it promised and kept it: the rest of
     * the batch's inputs went back into storage, and the job waits for outputs that will not all come.
     */
    SHORT_BATCH("short_batch", "the machine took only part of a batch; the rest is back in storage"),
    /**
     * A worker lost {@code MachineWorker.MAX_LOST} batches in a row (recipe book: lost-batch retry): its machine broke
     * or gave nothing back. The batches went to other workers; this one takes none until its machine changes.
     */
    MACHINE_LOST("machine_lost", "machine lost"),
    /**
     * A step's inputs are to be taken from storage again (a lost batch's, or outputs someone took out of storage) and
     * storage no longer has them: the job waits for them. Named by the job, not by a worker, so it has no place.
     */
    MISSING_INPUTS("missing_inputs", "missing inputs");

    private static final IntFunction<StuckReason> BY_ID = ByIdMap.continuous(Enum::ordinal, values(),
            ByIdMap.OutOfBoundsStrategy.ZERO);
    public static final StreamCodec<ByteBuf, StuckReason> STREAM_CODEC = ByteBufCodecs.idMapper(BY_ID, Enum::ordinal);

    private final String name;

    StuckReason(String name, String english) {
        this.name = name;
        ModContent.CONTENT.translation(translationKey(), english);
    }

    /** Whether a worker or generator at a position reports it; false for what the job finds itself. */
    public boolean placed() {
        return this != MISSING_INPUTS;
    }

    /** The lang key of the reason's text. */
    public String translationKey() {
        return "gui." + MaxtechStorage.MOD_ID + ".craft.stuck." + name;
    }
}
