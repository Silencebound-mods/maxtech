package dev.silencebound.maxtech.storage.neoforge.compat.buildinggadgets;

import dev.silencebound.maxtech.lib.api.carried.CarriedItemMatcher;
import dev.silencebound.maxtech.lib.api.carried.CarriedItems;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.tool.universal.UniversalContent;
import dev.silencebound.maxtech.storage.tool.uplink.UplinkContent;
import java.lang.ref.WeakReference;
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
 * Curios slots; with it loaded, the pocket uplink has one ({@link UplinkItemHandler}), but only for a lookup called
 * from Building Gadgets' own code (owner 2026-11-30): any other caller, and every caller without Building Gadgets, gets
 * none, so no other mod takes from the network through the uplink. Building Gadgets has no item source api, so the
 * caller is told by the stack's class names. Uses no Building Gadgets class.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class BuildingGadgetsCompat {
    public static final String MOD_ID = "buildinggadgets2";
    /** The package of Building Gadgets' code that looks up item handlers. */
    public static final String GADGET_PACKAGE = "com.direwolf20.buildinggadgets2.";
    /** Frames looked at for the caller: the lookup is a few frames below the code that asked. */
    private static final int CALLER_DEPTH = 12;
    private static final StackWalker WALKER = StackWalker.getInstance();

    /** The holder found last: the uplink by identity, the server tick and the player. Server thread only. */
    private static WeakReference<@Nullable ItemStack> heldUplink = new WeakReference<>(null);
    private static int heldTick = -1;
    private static WeakReference<@Nullable ServerPlayer> heldBy = new WeakReference<>(null);

    /** Takes the very stack in the context, not an equal one. */
    // Identity is the point: the capability's stack is the one the holder carries.
    @SuppressWarnings("ReferenceEquality")
    private static final CarriedItemMatcher<ItemStack> SAME = (player, candidate, uplink) -> candidate == uplink;

    private BuildingGadgetsCompat() {
    }

    @SubscribeEvent
    static void registerCapabilities(RegisterCapabilitiesEvent event) {
        if (ModList.get().isLoaded(MOD_ID)) {
            event.registerItem(Capabilities.ItemHandler.ITEM,
                    (stack, context) -> calledFrom(GADGET_PACKAGE) ? handler(stack) : null,
                    UplinkContent.POCKET_UPLINK.get(), UniversalContent.UNIVERSAL_TERMINAL.get());
        }
    }

    /** Whether a class in {@code prefix} (a package name with its dot) is among the callers close above this call. */
    public static boolean calledFrom(String prefix) {
        return WALKER.walk(frames -> frames.limit(CALLER_DEPTH).anyMatch(f -> f.getClassName().startsWith(prefix)));
    }

    /** {@code uplink}'s handler, finding its holder among the server's players. */
    public static IItemHandler handler(ItemStack uplink) {
        return handler(uplink, BuildingGadgetsCompat::holder);
    }

    /** {@code uplink}'s handler with {@code holders} finding its holder; tests pass players not on the player list. */
    public static IItemHandler handler(ItemStack uplink, Function<ItemStack, @Nullable ServerPlayer> holders) {
        return new UplinkItemHandler(uplink, holders);
    }

    /**
     * The online player carrying exactly {@code uplink}; null off the server thread or when nobody does. The gadget
     * asks several times per placed block, so a holder found is kept for the rest of the tick.
     */
    // Uplinks are compared by identity.
    @SuppressWarnings("ReferenceEquality")
    static @Nullable ServerPlayer holder(ItemStack uplink) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null || !server.isSameThread()) {
            return null;
        }
        int tick = server.getTickCount();
        ServerPlayer kept = heldBy.get();
        if (kept != null && heldTick == tick && heldUplink.get() == uplink) {
            return kept;
        }
        List<ServerPlayer> players = server.getPlayerList().getPlayers();
        for (int i = 0; i < players.size(); i++) {
            ServerPlayer player = players.get(i);
            if (!CarriedItems.find(player, SAME, uplink).isEmpty()) {
                heldUplink = new WeakReference<>(uplink);
                heldTick = tick;
                heldBy = new WeakReference<>(player);
                return player;
            }
        }
        return null;
    }
}
