package dev.silencebound.maxtech.lib.showcase;

import dev.silencebound.maxtech.lib.MaxtechLib;
import java.util.Optional;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Client to server: one showcase action from the menu, the checklist or screenshot mode. Untrusted: the server checks
 * the player's permission, the action, the station and the argument's range on every request
 * ({@link ShowcaseServer#receive}).
 *
 * @param action
 *            one of the action constants
 * @param station
 *            the station the action is about, if any
 * @param arg
 *            the action's number: a step for {@link #TICK} (negative unticks), a camera spot for {@link #CAMERA}, flags
 *            for {@link #TEST}, 1 or 0 for {@link #SCREENSHOT}
 */
public record ShowcaseRequest(int action, Optional<ResourceLocation> station, int arg) implements CustomPacketPayload {
    public static final int OPEN = 0;
    public static final int REFRESH = 1;
    public static final int BUILD = 2;
    public static final int GOTO = 3;
    public static final int RESET = 4;
    public static final int GIVE = 5;
    public static final int TICK = 6;
    public static final int TEST = 7;
    public static final int LEAVE = 8;
    public static final int NEXT = 9;
    public static final int CAMERA = 10;
    public static final int SCREENSHOT = 11;
    public static final int RESET_STEPS = 12;
    public static final int CHECKLIST = 13;
    /** {@link #TEST} flag: the player confirmed running with others in the hall. */
    public static final int CONFIRMED = 1;
    /** {@link #TEST} flag: only stations whose last result was a failure. */
    public static final int FAILED_ONLY = 2;

    public static final Type<ShowcaseRequest> TYPE = new Type<>(MaxtechLib.id("showcase_request"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ShowcaseRequest> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, ShowcaseRequest::action, ByteBufCodecs.optional(ResourceLocation.STREAM_CODEC),
            ShowcaseRequest::station, ByteBufCodecs.VAR_INT, ShowcaseRequest::arg, ShowcaseRequest::new);

    public static ShowcaseRequest of(int action) {
        return new ShowcaseRequest(action, Optional.empty(), 0);
    }

    public static ShowcaseRequest of(int action, ResourceLocation station, int arg) {
        return new ShowcaseRequest(action, Optional.of(station), arg);
    }

    @Override
    public Type<ShowcaseRequest> type() {
        return TYPE;
    }
}
