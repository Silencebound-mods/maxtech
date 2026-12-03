package dev.silencebound.maxtech.lib.showcase;

import dev.silencebound.maxtech.lib.MaxtechLib;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

/**
 * Server to client: one player's view of the showcase (each station's built version, new mark, ticks, last smoke-test
 * result and pad), the hall's dimension, how many others are in it, the smoke test's progress, whether this is a dev
 * build, and what to open ({@link #NONE}, {@link #MENU}, {@link #CHECKLIST}, {@link #CONFIRM}, {@link #RESULTS}).
 * Station definitions are not sent: both sides have the same mods, so the client reads them from its own registry.
 *
 * @param open
 *            what the client should open
 * @param focus
 *            the station the menu or checklist is about, if any
 * @param dev
 *            whether the server is a dev build
 * @param hall
 *            the hall's dimension, or empty without a showroom
 * @param others
 *            players in the hall other than the receiver
 * @param testDone
 *            stations the running smoke test finished, or -1 without one
 * @param testTotal
 *            stations in the running smoke test
 * @param lastRunAgo
 *            ticks since the last smoke test ended, or -1 for none
 * @param entries
 *            one per assigned station
 */
public record ShowcaseState(int open, Optional<ResourceLocation> focus, boolean dev, Optional<ResourceKey<Level>> hall,
        int others, int testDone, int testTotal, long lastRunAgo, List<Entry> entries) implements CustomPacketPayload {
    public static final int NONE = 0;
    public static final int MENU = 1;
    public static final int CHECKLIST = 2;
    public static final int CONFIRM = 3;
    public static final int RESULTS = 4;
    /** More entries than any hall has; a longer list is refused. */
    private static final int MAX_ENTRIES = 4096;

    public static final Type<ShowcaseState> TYPE = new Type<>(MaxtechLib.id("showcase_state"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ShowcaseState> CODEC = StreamCodec
            .of((buf, state) -> state.write(buf), ShowcaseState::read);

    /**
     * One station as the receiver sees it.
     *
     * @param id
     *            the station
     * @param built
     *            the version built on its pad, 0 for none
     * @param isNew
     *            whether the receiver has not visited this version
     * @param ticks
     *            the receiver's ticked steps of this version, one bit per step
     * @param status
     *            the last smoke test's result: 0 none, then {@code HallData.Result}'s pass, fail, not run
     * @param failStep
     *            the failing step (from 1), 0 for none or the build
     * @param message
     *            why it failed, or which mods were missing
     * @param pad
     *            the pad's north-west corner on top of the floor
     * @param hidden
     *            whether its sign and markers are hidden for screenshots
     */
    public record Entry(ResourceLocation id, int built, boolean isNew, int ticks, int status, int failStep,
            Component message, BlockPos pad, boolean hidden) {
    }

    @Override
    public Type<ShowcaseState> type() {
        return TYPE;
    }

    /** The entry of {@code id}, or empty. */
    public Optional<Entry> entry(ResourceLocation id) {
        for (Entry entry : entries) {
            if (entry.id().equals(id)) {
                return Optional.of(entry);
            }
        }
        return Optional.empty();
    }

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeVarInt(open);
        buf.writeOptional(focus, (b, id) -> b.writeResourceLocation(id));
        buf.writeBoolean(dev);
        buf.writeOptional(hall, (b, key) -> b.writeResourceLocation(key.location()));
        buf.writeVarInt(others);
        buf.writeVarInt(testDone);
        buf.writeVarInt(testTotal);
        buf.writeVarLong(lastRunAgo + 1);
        buf.writeVarInt(entries.size());
        for (Entry entry : entries) {
            buf.writeResourceLocation(entry.id());
            buf.writeVarInt(entry.built());
            buf.writeBoolean(entry.isNew());
            buf.writeVarInt(entry.ticks());
            buf.writeVarInt(entry.status());
            buf.writeVarInt(entry.failStep());
            ComponentSerialization.STREAM_CODEC.encode(buf, entry.message());
            buf.writeBlockPos(entry.pad());
            buf.writeBoolean(entry.hidden());
        }
    }

    private static ShowcaseState read(RegistryFriendlyByteBuf buf) {
        int open = buf.readVarInt();
        Optional<ResourceLocation> focus = buf.readOptional(b -> b.readResourceLocation());
        boolean dev = buf.readBoolean();
        Optional<ResourceKey<Level>> hall = buf
                .readOptional(b -> ResourceKey.create(Registries.DIMENSION, b.readResourceLocation()));
        int others = buf.readVarInt();
        int testDone = buf.readVarInt();
        int testTotal = buf.readVarInt();
        long lastRunAgo = buf.readVarLong() - 1;
        int size = buf.readVarInt();
        if (size < 0 || size > MAX_ENTRIES) {
            throw new IllegalArgumentException("Showcase state with " + size + " entries");
        }
        List<Entry> entries = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            entries.add(new Entry(buf.readResourceLocation(), buf.readVarInt(), buf.readBoolean(), buf.readVarInt(),
                    buf.readVarInt(), buf.readVarInt(), ComponentSerialization.STREAM_CODEC.decode(buf),
                    buf.readBlockPos(), buf.readBoolean()));
        }
        return new ShowcaseState(open, focus, dev, hall, others, testDone, testTotal, lastRunAgo, entries);
    }
}
