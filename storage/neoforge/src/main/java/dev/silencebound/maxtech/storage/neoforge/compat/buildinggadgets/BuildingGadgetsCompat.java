package dev.silencebound.maxtech.storage.neoforge.compat.buildinggadgets;

import dev.silencebound.maxtech.lib.api.carried.CarriedItemMatcher;
import dev.silencebound.maxtech.lib.api.carried.CarriedItems;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.tool.uplink.UplinkContent;
import java.util.List;
import java.util.function.Function;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.jspecify.annotations.Nullable;

/**
 * Building Gadgets 2 takes building items from every item handler it finds on stacks in the player's inventory and
 * Curios slots; with it loaded, the pocket uplink has one ({@link UplinkItemHandler}). Without Building Gadgets the
 * uplink has no item handler, so no other mod reads the network through it. Uses no Building Gadgets class.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class BuildingGadgetsCompat {
    public static final String MOD_ID = "buildinggadgets2";

    /** Takes the very stack in the context, not an equal one. */
    // Identity is the point: the capability's stack is the one the holder carries.
    @SuppressWarnings("ReferenceEquality")
    private static final CarriedItemMatcher<ItemStack> SAME = (player, candidate, uplink) -> candidate == uplink;

    private BuildingGadgetsCompat() {
    }

    @SubscribeEvent
    static void registerCapabilities(RegisterCapabilitiesEvent event) {
        if (ModList.get().isLoaded(MOD_ID)) {
            event.registerItem(Capabilities.ItemHandler.ITEM, (stack, context) -> handler(stack),
                    UplinkContent.POCKET_UPLINK.get());
        }
    }

    /** {@code uplink}'s handler, finding its holder among the server's players. */
    public static IItemHandler handler(ItemStack uplink) {
        return handler(uplink, BuildingGadgetsCompat::holder);
    }

    /** {@code uplink}'s handler with {@code holders} finding its holder; tests pass players not on the player list. */
    public static IItemHandler handler(ItemStack uplink, Function<ItemStack, @Nullable ServerPlayer> holders) {
        return new UplinkItemHandler(uplink, holders);
    }

    /** The online player carrying exactly {@code uplink}; null off the server thread or when nobody does. */
    static @Nullable ServerPlayer holder(ItemStack uplink) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null || !server.isSameThread()) {
            return null;
        }
        List<ServerPlayer> players = server.getPlayerList().getPlayers();
        for (int i = 0; i < players.size(); i++) {
            ServerPlayer player = players.get(i);
            if (!CarriedItems.find(player, SAME, uplink).isEmpty()) {
                return player;
            }
        }
        return null;
    }
}
