package dev.silencebound.maxtech.lib.neoforge.client;

import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.api.style.AccentTheme;
import dev.silencebound.maxtech.lib.api.text.TooltipDetail;
import dev.silencebound.maxtech.lib.client.tooltip.AccentTooltipFrame;
import dev.silencebound.maxtech.lib.client.tooltip.ClientRowTooltip;
import dev.silencebound.maxtech.lib.client.tooltip.HeldComparison;
import dev.silencebound.maxtech.lib.client.tooltip.RichTooltips;
import dev.silencebound.maxtech.lib.config.ClientConfig;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientTooltipComponentFactoriesEvent;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;

/**
 * Draws {@code Tooltips} builders' lines richer: gathering swaps their text for rows at the held detail level, and a
 * tooltip that asks for the accent frame gets its transparent style with the frame drawn under it. The item compared
 * with is the cursor stack in a container screen, else the main hand's.
 */
@EventBusSubscriber(modid = MaxtechLib.MOD_ID, value = Dist.CLIENT)
final class TooltipClient {
    private static final HeldComparison HELD = new HeldComparison(TooltipClient::linesOf);

    private TooltipClient() {
    }

    @SubscribeEvent
    static void registerFactories(RegisterClientTooltipComponentFactoriesEvent event) {
        event.register(RichTooltips.RowTooltip.class, ClientRowTooltip::new);
        event.register(RichTooltips.FrameTooltip.class, AccentTooltipFrame.Marker::new);
    }

    @SubscribeEvent
    static void gather(RenderTooltipEvent.GatherComponents event) {
        Minecraft minecraft = Minecraft.getInstance();
        int level = TooltipDetail.levelFor(minecraft.hasShiftDown(), minecraft.hasControlDown());
        HELD.set(event.getItemStack(), held(minecraft));
        RichTooltips.gather(event.getTooltipElements(), level, ClientConfig.tooltipAccentFrame(), HELD);
    }

    /** The cursor stack in a container screen; with nothing on the cursor, or outside one, the main hand's. */
    private static ItemStack held(Minecraft minecraft) {
        if (minecraft.screen instanceof AbstractContainerScreen<?> screen) {
            ItemStack carried = screen.getMenu().getCarried();
            if (!carried.isEmpty()) {
                return carried;
            }
        }
        LocalPlayer player = minecraft.player;
        return player == null ? ItemStack.EMPTY : player.getMainHandItem();
    }

    private static List<Component> linesOf(ItemStack stack) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        return stack.getTooltipLines(Item.TooltipContext.of(minecraft.level, player), player, TooltipFlag.NORMAL);
    }

    @SubscribeEvent
    static void texture(RenderTooltipEvent.Texture event) {
        AccentTheme theme = AccentTooltipFrame.themeOf(event.getComponents());
        if (theme != null) {
            AccentTooltipFrame.draw(event.getGraphics(), event.getFont(), event.getX(), event.getY(),
                    event.getComponents(), theme);
            event.setTexture(AccentTooltipFrame.STYLE);
        }
    }
}
