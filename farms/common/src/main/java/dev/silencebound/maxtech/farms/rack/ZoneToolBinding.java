package dev.silencebound.maxtech.farms.rack;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/**
 * What a zone tool is set to (FM5 item 3d): the rack it paints, by dimension and controller position, and the zone it
 * paints with, {@link RackZones#NONE} for the eraser. The zone's name is a copy for the tooltip and action bar, as the
 * client does not know the rack; the tool refreshes it when it paints. Immutable; any thread.
 *
 * @param dimension
 *            the rack's dimension
 * @param controller
 *            the rack controller's position
 * @param zone
 *            the zone painted, or {@link RackZones#NONE} to take plots out of their zone
 * @param zoneName
 *            the zone's name when it was chosen, empty for none
 */
public record ZoneToolBinding(ResourceKey<Level> dimension, BlockPos controller, int zone, String zoneName) {
    public static final Codec<ZoneToolBinding> CODEC = RecordCodecBuilder.create(instance -> instance
            .group(Level.RESOURCE_KEY_CODEC.fieldOf("dimension").forGetter(ZoneToolBinding::dimension),
                    BlockPos.CODEC.fieldOf("controller").forGetter(ZoneToolBinding::controller),
                    Codec.intRange(0, RackZones.MAX_ZONES).optionalFieldOf("zone", RackZones.NONE)
                            .forGetter(ZoneToolBinding::zone),
                    Codec.STRING.optionalFieldOf("zone_name", "").forGetter(ZoneToolBinding::zoneName))
            .apply(instance, ZoneToolBinding::new));

    public static final StreamCodec<ByteBuf, ZoneToolBinding> STREAM_CODEC = StreamCodec.composite(
            ResourceKey.streamCodec(Registries.DIMENSION), ZoneToolBinding::dimension, BlockPos.STREAM_CODEC,
            ZoneToolBinding::controller, ByteBufCodecs.VAR_INT, ZoneToolBinding::zone,
            ByteBufCodecs.stringUtf8(RackZones.MAX_NAME * 4), ZoneToolBinding::zoneName, ZoneToolBinding::new);

    /** The same rack with zone {@code next}, named {@code name}. */
    public ZoneToolBinding withZone(int next, String name) {
        return new ZoneToolBinding(dimension, controller, next, name);
    }
}
