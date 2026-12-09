package dev.silencebound.maxtech.farms.rack;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.vat.RateMode;
import io.netty.handler.codec.DecoderException;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * What an open soil rack screen gets from the server ({@link SoilRackMenu}): only what changed since the last one. A
 * {@link Shape} (each plot's offset from the controller) comes when the screen opens and when the rack's plots change,
 * with every plot's state; the zones come when they changed; otherwise only the plots whose state changed, as index,
 * state and plant. A plot's state is one packed int ({@link PlotState}); its plant is the item id of what it grows (0
 * for none), as the client's synced registry has it. 180 plots are about 1.3 KB on open and a few bytes per changed
 * plot after; nothing is sent while nothing changes. Immutable; any thread.
 *
 * @param containerId
 *            the menu it is for
 * @param shape
 *            the rack's plots, or null when they did not change; with a shape, {@code indices} is empty and
 *            {@code states} and {@code plants} hold every plot
 * @param zones
 *            every zone, or null when they did not change
 * @param indices
 *            the plots whose state or plant changed, without a shape
 * @param states
 *            the plots' {@link PlotState}s, as {@code indices} or every plot
 * @param plants
 *            the plots' plant item ids, as {@code states}
 */
// Wire data: the arrays are never compared, and ordinals only travel to a client of the same build.
@SuppressWarnings({"ArrayRecordComponent", "EnumOrdinal"})
public record RackSync(int containerId, @Nullable Shape shape, @Nullable List<ZoneLine> zones, int[] indices,
        int[] states, int[] plants) implements CustomPacketPayload {
    /** Most plots one sync takes; more than any rack's cap allows. */
    public static final int MAX_PLOTS = 4096;
    public static final Type<RackSync> TYPE = new Type<>(MaxtechFarms.id("soil_rack_sync"));
    public static final StreamCodec<RegistryFriendlyByteBuf, RackSync> STREAM_CODEC = StreamCodec.of(RackSync::write,
            RackSync::read);

    /**
     * The rack's plots in the controller's order.
     *
     * @param revision
     *            the controller's {@link SoilRackControllerBlockEntity#shapeRevision()}; edits name it
     * @param focus
     *            the plot the screen opened on, or -1 for the overview
     * @param offsets
     *            three ints per plot: its x, y and z offset from the controller
     */
    public record Shape(int revision, int focus, int[] offsets) {
        /** How many plots the rack has. */
        public int size() {
            return offsets.length / 3;
        }
    }

    /** One zone as the screen shows it. */
    public record ZoneLine(int id, String name, RateMode rate, ItemStack specimen) {
    }

    @Override
    public Type<RackSync> type() {
        return TYPE;
    }

    private static void write(RegistryFriendlyByteBuf buf, RackSync sync) {
        buf.writeVarInt(sync.containerId);
        Shape shape = sync.shape;
        int flags = (shape != null ? 1 : 0) | (sync.zones != null ? 2 : 0);
        buf.writeByte(flags);
        if (shape != null) {
            buf.writeVarInt(shape.revision);
            buf.writeVarInt(shape.focus + 1);
            buf.writeVarInt(shape.size());
            for (int value : shape.offsets) {
                buf.writeVarInt(zigzag(value));
            }
        }
        List<ZoneLine> zones = sync.zones;
        if (zones != null) {
            buf.writeVarInt(zones.size());
            for (ZoneLine zone : zones) {
                buf.writeVarInt(zone.id);
                buf.writeUtf(zone.name, RackZones.MAX_NAME * 4);
                buf.writeByte(zone.rate.ordinal());
                ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, zone.specimen);
            }
        }
        if (shape == null) {
            buf.writeVarInt(sync.indices.length);
        }
        for (int i = 0; i < sync.states.length; i++) {
            if (shape == null) {
                buf.writeVarInt(sync.indices[i]);
            }
            buf.writeVarInt(sync.states[i]);
            buf.writeVarInt(sync.plants[i]);
        }
    }

    private static RackSync read(RegistryFriendlyByteBuf buf) {
        int containerId = buf.readVarInt();
        int flags = buf.readByte();
        Shape shape = null;
        if ((flags & 1) != 0) {
            int revision = buf.readVarInt();
            int focus = buf.readVarInt() - 1;
            int size = bounded(buf.readVarInt(), MAX_PLOTS);
            int[] offsets = new int[size * 3];
            for (int i = 0; i < offsets.length; i++) {
                offsets[i] = unzigzag(buf.readVarInt());
            }
            shape = new Shape(revision, focus, offsets);
        }
        List<ZoneLine> zones = null;
        if ((flags & 2) != 0) {
            int count = bounded(buf.readVarInt(), RackZones.MAX_ZONES);
            zones = new ArrayList<>(count);
            RateMode[] rates = RateMode.values();
            for (int i = 0; i < count; i++) {
                int id = buf.readVarInt();
                String name = buf.readUtf(RackZones.MAX_NAME * 4);
                int rate = buf.readByte();
                ItemStack specimen = ItemStack.OPTIONAL_STREAM_CODEC.decode(buf);
                zones.add(new ZoneLine(id, name, rate >= 0 && rate < rates.length ? rates[rate] : RateMode.NORMAL,
                        specimen));
            }
        }
        int count = shape != null ? shape.size() : bounded(buf.readVarInt(), MAX_PLOTS);
        int[] indices = new int[shape != null ? 0 : count];
        int[] states = new int[count];
        int[] plants = new int[count];
        for (int i = 0; i < count; i++) {
            if (shape == null) {
                indices[i] = buf.readVarInt();
            }
            states[i] = buf.readVarInt();
            plants[i] = buf.readVarInt();
        }
        return new RackSync(containerId, shape, zones, indices, states, plants);
    }

    private static int bounded(int value, int most) {
        if (value < 0 || value > most) {
            throw new DecoderException("soil rack sync: " + value + " over " + most);
        }
        return value;
    }

    private static int zigzag(int value) {
        return (value << 1) ^ (value >> 31);
    }

    private static int unzigzag(int value) {
        return (value >>> 1) ^ -(value & 1);
    }
}
