package dev.silencebound.maxtech.storage.tool.uplink;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * A pocket uplink's settings: whether overflow is on (items the full inventory cannot take), whether the pickup magnet
 * is on (items go to the network first, whatever the inventory has room for), and the list both follow. The list is an
 * allow list (only the listed items) or, with {@code deny}, a deny list (every item but the listed); an empty list
 * takes every item in either mode, as the filter always did. It matches the item only, whatever its components, so
 * damaged tools and named items still match.
 *
 * @param active
 *            whether items the inventory has no room for overflow to the network
 * @param magnet
 *            whether picked-up items go to the network before the inventory
 * @param deny
 *            whether the list is a deny list instead of an allow list
 * @param filter
 *            the listed items; empty for every item
 */
public record UplinkSettings(boolean active, boolean magnet, boolean deny, List<Item> filter) {
    /** Most filter entries any config allows; the codecs refuse longer lists. */
    public static final int MAX_FILTER = 64;
    /** Entries the uplink's screen shows and edits. */
    public static final int SLOTS = 9;
    public static final UplinkSettings DEFAULT = new UplinkSettings(true, false, false, List.of());

    public static final Codec<UplinkSettings> CODEC = RecordCodecBuilder.create(instance -> instance
            .group(Codec.BOOL.optionalFieldOf("active", true).forGetter(UplinkSettings::active),
                    Codec.BOOL.optionalFieldOf("magnet", false).forGetter(UplinkSettings::magnet),
                    Codec.BOOL.optionalFieldOf("deny", false).forGetter(UplinkSettings::deny),
                    BuiltInRegistries.ITEM.byNameCodec().sizeLimitedListOf(MAX_FILTER)
                            .optionalFieldOf("filter", List.of()).forGetter(UplinkSettings::filter))
            .apply(instance, UplinkSettings::new));
    public static final StreamCodec<RegistryFriendlyByteBuf, UplinkSettings> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, UplinkSettings::active, ByteBufCodecs.BOOL, UplinkSettings::magnet, ByteBufCodecs.BOOL,
            UplinkSettings::deny, ByteBufCodecs.registry(Registries.ITEM).apply(ByteBufCodecs.list(MAX_FILTER)),
            UplinkSettings::filter, UplinkSettings::new);

    public UplinkSettings {
        filter = List.copyOf(filter);
    }

    /**
     * Whether the list takes {@code stack}: any item for an empty list, else on the list for allow, off it for deny.
     */
    public boolean listed(ItemStack stack) {
        if (filter.isEmpty()) {
            return true;
        }
        Item item = stack.getItem();
        boolean found = false;
        for (int i = 0; i < filter.size() && !found; i++) {
            found = filter.get(i).equals(item);
        }
        return found != deny;
    }

    /** Whether {@code stack} overflows when the inventory is full. Allocates nothing. */
    public boolean overflows(ItemStack stack) {
        return active && listed(stack);
    }

    /** Whether the magnet sends {@code stack} to the network first. Allocates nothing. */
    public boolean magnets(ItemStack stack) {
        return magnet && listed(stack);
    }

    public UplinkSettings withActive(boolean value) {
        return new UplinkSettings(value, magnet, deny, filter);
    }

    public UplinkSettings withMagnet(boolean value) {
        return new UplinkSettings(active, value, deny, filter);
    }

    public UplinkSettings withDeny(boolean value) {
        return new UplinkSettings(active, magnet, value, filter);
    }

    /**
     * {@code item} added to the filter, or taken off when it is on it already; unchanged when the filter already holds
     * {@code max} items.
     */
    public UplinkSettings toggled(Item item, int max) {
        List<Item> changed = new ArrayList<>(filter);
        if (!changed.remove(item)) {
            if (changed.size() >= Math.min(max, MAX_FILTER)) {
                return this;
            }
            changed.add(item);
        }
        return new UplinkSettings(active, magnet, deny, changed);
    }

    /**
     * {@code item} in list slot {@code slot} (the next free slot when {@code slot} is past the end); unchanged when the
     * item is listed in another slot, the slot is past {@code max} or {@code slot} is negative.
     */
    public UplinkSettings withSlot(int slot, Item item, int max) {
        int limit = Math.min(max, MAX_FILTER);
        if (slot < 0 || slot >= limit
                || (filter.contains(item) && !(slot < filter.size() && filter.get(slot).equals(item)))) {
            return this;
        }
        List<Item> changed = new ArrayList<>(filter);
        if (slot < changed.size()) {
            changed.set(slot, item);
        } else {
            changed.add(item);
        }
        return new UplinkSettings(active, magnet, deny, changed);
    }

    /** The list without slot {@code slot}; unchanged when that slot is empty. */
    public UplinkSettings withoutSlot(int slot) {
        if (slot < 0 || slot >= filter.size()) {
            return this;
        }
        List<Item> changed = new ArrayList<>(filter);
        changed.remove(slot);
        return new UplinkSettings(active, magnet, deny, changed);
    }

    public UplinkSettings cleared() {
        return new UplinkSettings(active, magnet, deny, List.of());
    }
}
