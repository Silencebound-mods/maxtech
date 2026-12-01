package dev.silencebound.maxtech.storage.tool.universal;

import dev.silencebound.maxtech.lib.api.carried.CarriedSlot;
import dev.silencebound.maxtech.storage.controller.ControllerBlockEntity;
import dev.silencebound.maxtech.storage.signal.PocketTerminal;
import dev.silencebound.maxtech.storage.signal.SignalContent;
import dev.silencebound.maxtech.storage.signal.WirelessTerminalItem;
import dev.silencebound.maxtech.storage.tool.tablet.CraftingTabletItem;
import dev.silencebound.maxtech.storage.tool.tablet.PocketCraftingGrid;
import dev.silencebound.maxtech.storage.tool.uplink.PocketUplink;
import dev.silencebound.maxtech.storage.tool.uplink.PocketUplinkItem;
import dev.silencebound.maxtech.storage.tool.uplink.UplinkMenu;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

/**
 * The universal wireless terminal (owner 2026-12-01): the wireless terminal, the crafting tablet and the pocket uplink
 * in one item, crafted from the three ({@link UniversalTerminalRecipe}), which keep their link, charge and settings in
 * it. Use opens the item terminal; its screen switches to the crafting grid and the uplink's settings
 * ({@link UniversalMode}, {@link UniversalSwitch}) and back. Carried anywhere (inventory or an accessory slot) it does
 * the uplink's overflow and magnet work. One link and one charge serve every screen; reach, range, research and energy
 * follow the wireless terminal's rules and config (its capacity and cost per operation, also in the grid). Sneak-use on
 * a storage controller binds it.
 */
public final class UniversalTerminalItem extends Item implements PocketTerminal, PocketCraftingGrid, PocketUplink {
    /** The charge bar's colour, as the wireless terminal's. */
    private static final int BAR_COLOUR = 0x46B2BD;

    public UniversalTerminalItem(Properties properties) {
        super(properties.stacksTo(1));
    }

    /** Whether {@code stack} is a universal terminal. */
    public static boolean is(ItemStack stack) {
        return stack.getItem() instanceof UniversalTerminalItem;
    }

    @Override
    public int gridCapacity() {
        return WirelessTerminalItem.capacity();
    }

    @Override
    public int gridEnergyPerOperation() {
        return WirelessTerminalItem.energyPerOperation();
    }

    /**
     * Opens {@code mode}'s screen for the universal terminal in {@code slot}, or tells the player why it does not open
     * (as each separate item does). Server thread.
     */
    public static void open(ServerPlayer player, CarriedSlot slot, UniversalMode mode) {
        switch (mode) {
            case TERMINAL -> WirelessTerminalItem.open(player, slot);
            case CRAFTING -> CraftingTabletItem.open(player, slot);
            case UPLINK -> UplinkMenu.open(player, slot, slot.get().getHoverName());
        }
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer serverPlayer) {
            open(serverPlayer, CarriedSlot.hand(player, hand), UniversalMode.TERMINAL);
        }
        return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide());
    }

    /** Sneak-use on a storage controller core binds the terminal to it. */
    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null || !player.isSecondaryUseActive()
                || !(context.getLevel().getBlockEntity(context.getClickedPos()) instanceof ControllerBlockEntity)) {
            return InteractionResult.PASS;
        }
        PocketUplinkItem.bind(context);
        return InteractionResult.SUCCESS;
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return true;
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        int capacity = WirelessTerminalItem.capacity();
        return capacity <= 0 ? 0 : Mth.clamp(Math.round(13.0F * WirelessTerminalItem.energy(stack) / capacity), 0, 13);
    }

    @Override
    public int getBarColor(ItemStack stack) {
        return BAR_COLOUR;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> portLines, TooltipFlag flag) {
        Consumer<Component> lines = portLines::add;
        super.appendHoverText(stack, context, portLines, flag);
        PocketUplinkItem.appendLink(stack, lines);
        lines.accept(Component.translatable(SignalContent.WIRELESS_ENERGY_TOOLTIP_KEY,
                WirelessTerminalItem.energy(stack), WirelessTerminalItem.capacity()).withStyle(ChatFormatting.GRAY));
        PocketUplinkItem.appendSettings(stack, lines);
    }
}
