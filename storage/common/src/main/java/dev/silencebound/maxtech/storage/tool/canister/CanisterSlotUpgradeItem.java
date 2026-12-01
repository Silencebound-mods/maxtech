package dev.silencebound.maxtech.storage.tool.canister;

import dev.silencebound.maxtech.storage.tool.uplink.PocketUplinkItem;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

/**
 * The canister slot upgrade: used with a network canister in the other hand, it doubles the canister's slots (1 to 2, 2
 * to 4) and is used up. A canister with four slots takes no more.
 */
public final class CanisterSlotUpgradeItem extends Item {
    public CanisterSlotUpgradeItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack upgrade = player.getItemInHand(hand);
        ItemStack canister = player.getItemInHand(
                hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
        if (!(canister.getItem() instanceof NetworkCanisterItem)) {
            return InteractionResultHolder.pass(upgrade);
        }
        if (player instanceof ServerPlayer server) {
            apply(server, upgrade, canister);
        }
        return InteractionResultHolder.sidedSuccess(upgrade, level.isClientSide());
    }

    /** Applies one {@code upgrade} to {@code canister}; whether it did (false at the most slots). */
    public static boolean apply(ServerPlayer player, ItemStack upgrade, ItemStack canister) {
        CanisterContents contents = NetworkCanisterItem.contents(canister);
        if (upgrade.isEmpty() || contents.upgrades() >= CanisterContents.MAX_UPGRADES) {
            PocketUplinkItem.tell(player, Component.translatable(CanisterContent.UPGRADE_FULL_KEY));
            return false;
        }
        CanisterContents upgraded = contents.upgraded();
        canister.set(CanisterContent.CONTENTS.get(), upgraded);
        upgrade.consume(1, player);
        PocketUplinkItem.tell(player, Component.translatable(CanisterContent.UPGRADED_KEY, upgraded.slots().size()));
        return true;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        super.appendHoverText(stack, context, lines, flag);
        lines.add(Component.translatable(CanisterContent.UPGRADE_HINT_KEY).withStyle(ChatFormatting.GRAY));
    }
}
