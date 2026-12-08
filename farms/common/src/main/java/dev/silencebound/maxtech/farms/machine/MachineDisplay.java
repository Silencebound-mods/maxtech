package dev.silencebound.maxtech.farms.machine;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * How a machine shows itself in the world, set in its screen's Hologram and Machine tabs (owner 2026-12-08): whether
 * its hologram panel is on (off by default), when it lights ({@link HologramMode}), which side it stands on
 * ({@link PanelSide}), and whether the machine draws what grows inside it (the mob or crystal; off saves frame time in
 * big farms). Saved in the block, kept on its item when it breaks and sent to clients. Immutable; any thread.
 *
 * @param hologram
 *            whether the panel shows at all
 * @param mode
 *            when it lights
 * @param side
 *            where it stands, relative to the machine's front
 * @param insideView
 *            whether the mob or crystal inside is drawn
 */
public record MachineDisplay(boolean hologram, HologramMode mode, PanelSide side, boolean insideView) {
    /** A new machine's: panel off, when looked at, front, inside view on. */
    public static final MachineDisplay DEFAULT = new MachineDisplay(false, HologramMode.LOOKED_AT, PanelSide.FRONT,
            true);

    private static final String HOLOGRAM = "hologram";
    private static final String MODE = "mode";
    private static final String SIDE = "side";
    private static final String INSIDE = "inside_view";

    /** Saved form; every field optional, defaults left out. */
    public static final Codec<MachineDisplay> CODEC = RecordCodecBuilder.create(instance -> instance
            .group(Codec.BOOL.optionalFieldOf(HOLOGRAM, false).forGetter(MachineDisplay::hologram),
                    Codec.STRING.xmap(HologramMode::byName, HologramMode::serializedName)
                            .optionalFieldOf(MODE, HologramMode.LOOKED_AT).forGetter(MachineDisplay::mode),
                    Codec.STRING.xmap(PanelSide::byName, PanelSide::serializedName)
                            .optionalFieldOf(SIDE, PanelSide.FRONT).forGetter(MachineDisplay::side),
                    Codec.BOOL.optionalFieldOf(INSIDE, true).forGetter(MachineDisplay::insideView))
            .apply(instance, MachineDisplay::new));

    /** Network form. */
    public static final StreamCodec<ByteBuf, MachineDisplay> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.BOOL,
            MachineDisplay::hologram, ByteBufCodecs.STRING_UTF8.map(HologramMode::byName, HologramMode::serializedName),
            MachineDisplay::mode, ByteBufCodecs.STRING_UTF8.map(PanelSide::byName, PanelSide::serializedName),
            MachineDisplay::side, ByteBufCodecs.BOOL, MachineDisplay::insideView, MachineDisplay::new);

    /** Whether these are a new machine's settings. */
    public boolean isDefault() {
        return equals(DEFAULT);
    }

    /**
     * Whether the machine draws what grows inside it: its mob, scan line and sparks, or its ore, specimen or crystal.
     * The renderers ask this before building any of it.
     */
    public boolean drawsInside() {
        return insideView;
    }

    public MachineDisplay withHologram(boolean on) {
        return new MachineDisplay(on, mode, side, insideView);
    }

    public MachineDisplay withMode(HologramMode next) {
        return new MachineDisplay(hologram, next, side, insideView);
    }

    public MachineDisplay withSide(PanelSide next) {
        return new MachineDisplay(hologram, mode, next, insideView);
    }

    public MachineDisplay withInsideView(boolean on) {
        return new MachineDisplay(hologram, mode, side, on);
    }

    /** Writes these into {@code tag} for a block update, leaving out defaults. */
    public void write(CompoundTag tag) {
        if (hologram) {
            tag.putBoolean(HOLOGRAM, true);
        }
        if (mode != HologramMode.LOOKED_AT) {
            tag.putString(MODE, mode.serializedName());
        }
        if (side != PanelSide.FRONT) {
            tag.putString(SIDE, side.serializedName());
        }
        if (!insideView) {
            tag.putBoolean(INSIDE, false);
        }
    }

    /** Reads what {@link #write} wrote; missing keys are defaults. */
    public static MachineDisplay read(CompoundTag tag) {
        MachineDisplay read = new MachineDisplay(tag.getBoolean(HOLOGRAM), HologramMode.byName(tag.getString(MODE)),
                PanelSide.byName(tag.getString(SIDE)), !tag.contains(INSIDE) || tag.getBoolean(INSIDE));
        return read.isDefault() ? DEFAULT : read;
    }
}
