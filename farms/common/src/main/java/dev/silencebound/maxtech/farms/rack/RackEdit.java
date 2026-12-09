package dev.silencebound.maxtech.farms.rack;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * An edit the rack screen sends ({@link SoilRackMenu#edit}): one {@link Op} on a zone or on a set of plots, the plots
 * named by their index in the shape the screen has ({@code shapeRevision}); the server refuses an edit made against an
 * older shape, and checks everything else it reads as untrusted. Immutable; any thread.
 *
 * @param containerId
 *            the menu it is for
 * @param shapeRevision
 *            the {@link RackView#shapeRevision()} the plot indices refer to
 * @param op
 *            what to do
 * @param zone
 *            the zone it concerns, {@link RackZones#NONE} for none
 * @param value
 *            a rate's ordinal, or -1 for none (the plot's own rate cleared)
 * @param text
 *            a zone name, empty for none
 * @param plots
 *            the plots it concerns, by index
 */
// Wire data: the arrays are never compared, and ordinals only travel to a client of the same build.
@SuppressWarnings({"ArrayRecordComponent", "EnumOrdinal"})
public record RackEdit(int containerId, int shapeRevision, Op op, int zone, int value, String text,
        int[] plots) implements CustomPacketPayload {
    public static final Type<RackEdit> TYPE = new Type<>(MaxtechFarms.id("soil_rack_edit"));
    public static final StreamCodec<RegistryFriendlyByteBuf, RackEdit> STREAM_CODEC = StreamCodec.of(RackEdit::write,
            RackEdit::read);

    /** What an edit does. */
    public enum Op {
        /** Makes a zone named {@code text} and puts {@code plots} in it. */
        CREATE_ZONE,
        /** Removes {@code zone}; its specimen goes to the player. */
        REMOVE_ZONE,
        /** Renames {@code zone} to {@code text}. */
        RENAME_ZONE,
        /** Sets {@code zone}'s rate to {@code value}. */
        ZONE_RATE,
        /** Swaps {@code zone}'s specimen with the player's carried stack (puts one in, takes it out, or both). */
        ZONE_SPECIMEN,
        /** Puts {@code plots} into {@code zone}, or out of any for {@link RackZones#NONE} (painting, fill, erase). */
        ASSIGN,
        /** Sets {@code plots}' own rate to {@code value}, or clears it for -1. */
        PLOT_RATE,
        /** Swaps the first of {@code plots}' own specimen with the player's carried stack. */
        PLOT_SPECIMEN,
        /** Clears {@code plots}' exceptions: their own rates, and their own specimens go to the player. */
        CLEAR,
        /** Sets the hologram settings to {@code value}, packed by {@link SoilRackMenu#packDisplay}. */
        DISPLAY,
        /** Sets the rack's rate, for plots in no zone, to {@code value}. */
        RACK_RATE
    }

    @Override
    public Type<RackEdit> type() {
        return TYPE;
    }

    private static void write(RegistryFriendlyByteBuf buf, RackEdit edit) {
        buf.writeVarInt(edit.containerId);
        buf.writeVarInt(edit.shapeRevision);
        buf.writeByte(edit.op.ordinal());
        buf.writeVarInt(edit.zone);
        buf.writeVarInt(edit.value + 1);
        buf.writeUtf(edit.text, RackZones.MAX_NAME * 4);
        buf.writeVarInt(edit.plots.length);
        for (int plot : edit.plots) {
            buf.writeVarInt(plot);
        }
    }

    private static RackEdit read(RegistryFriendlyByteBuf buf) {
        int containerId = buf.readVarInt();
        int revision = buf.readVarInt();
        int op = buf.readByte();
        Op[] ops = Op.values();
        if (op < 0 || op >= ops.length) {
            throw new DecoderException("soil rack edit: op " + op);
        }
        int zone = buf.readVarInt();
        int value = buf.readVarInt() - 1;
        String text = buf.readUtf(RackZones.MAX_NAME * 4);
        int count = buf.readVarInt();
        if (count < 0 || count > RackSync.MAX_PLOTS) {
            throw new DecoderException("soil rack edit: " + count + " plots");
        }
        int[] plots = new int[count];
        for (int i = 0; i < count; i++) {
            plots[i] = buf.readVarInt();
        }
        return new RackEdit(containerId, revision, ops[op], zone, value, text, plots);
    }
}
