package dev.silencebound.maxtech.storage.neoforge.compat.curios;

import dev.silencebound.maxtech.storage.tool.goggles.NetworkGogglesItem;
import net.minecraft.core.NonNullList;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import top.theillusivec4.curios.api.type.capability.ICuriosItemHandler;
import top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler;
import top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler;

/**
 * Network goggles in a Curios head slot show as worn ones do. On each player's goggles cadence
 * ({@link NetworkGogglesItem#due}, once a second per player) and only while the player wears or holds no goggles of
 * their own, the first goggles in an active {@code head} slot get the readout. The tick check before that is one
 * modulo, so other ticks cost nothing. Installed once during mod construction, only with Curios loaded. Server thread.
 */
public final class CuriosGoggles {
    private CuriosGoggles() {
    }

    /** Listens for player ticks. */
    public static void install() {
        NeoForge.EVENT_BUS.addListener(CuriosGoggles::tick);
    }

    private static void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !(player.level() instanceof ServerLevel level)
                || !NetworkGogglesItem.due(level, player) || !NetworkGogglesItem.active(player).isEmpty()) {
            return;
        }
        ItemStack goggles = find(player);
        if (!goggles.isEmpty()) {
            NetworkGogglesItem.show(goggles, level, player);
        }
    }

    /** The first goggles in {@code player}'s active Curios head slots, or empty. */
    static ItemStack find(ServerPlayer player) {
        ICuriosItemHandler handler = CuriosCarriedSource.handler(player);
        ICurioStacksHandler type = handler == null ? null : handler.getCurios().get(CuriosSlots.HEAD);
        if (type == null) {
            return ItemStack.EMPTY;
        }
        IDynamicStackHandler stacks = type.getStacks();
        NonNullList<Boolean> active = type.getActiveStates();
        for (int i = 0; i < stacks.getSlots(); i++) {
            if (i < active.size() && !active.get(i)) {
                continue;
            }
            ItemStack stack = stacks.getStackInSlot(i);
            if (stack.getItem() instanceof NetworkGogglesItem) {
                return stack;
            }
        }
        return ItemStack.EMPTY;
    }
}
