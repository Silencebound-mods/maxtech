package dev.silencebound.maxtech.lib.neoforge.client;

import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.api.style.AccentTheme;
import dev.silencebound.maxtech.lib.api.text.TooltipDetail;
import dev.silencebound.maxtech.lib.client.tooltip.AccentTooltipFrame;
import dev.silencebound.maxtech.lib.client.tooltip.ClientCardTooltip;
import dev.silencebound.maxtech.lib.client.tooltip.ClientRowTooltip;
import dev.silencebound.maxtech.lib.client.tooltip.HeldComparison;
import dev.silencebound.maxtech.lib.client.tooltip.PortraitRenderer;
import dev.silencebound.maxtech.lib.client.tooltip.RichTooltips;
import dev.silencebound.maxtech.lib.config.ClientConfig;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import dev.silencebound.maxtech.lib.shim.client.gui.TooltipWidths;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterClientTooltipComponentFactoriesEvent;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;

/**
 * Draws {@code Tooltips} builders' lines richer: gathering swaps their text for rows at the held detail level, and a
 * tooltip that asks for the accent frame gets its transparent style with the frame drawn under it. The item compared
 * with is the cursor stack in a container screen, else the main hand's.
 * <p>
 * {@code RenderTooltipEvent.Color} fires at the tooltip's final place right before vanilla draws the background, so a
 * themed tooltip gets transparent colours there and the frame is drawn at the tooltip's depth. The same event hands the
 * rows the tooltip's width ({@link TooltipWidths}), which {@code renderImage} does not get.
 */
@EventBusSubscriber(modid = MaxtechLib.MOD_ID, value = Dist.CLIENT)
final class TooltipClient {
    /** Vanilla's tooltip depth ({@code GuiGraphics.renderTooltipInternal}). */
    private static final float DEPTH = 400.0F;
    private static final HeldComparison HELD = new HeldComparison(TooltipClient::linesOf);

    private TooltipClient() {
    }

    @SubscribeEvent
    static void registerFactories(RegisterClientTooltipComponentFactoriesEvent event) {
        event.register(RichTooltips.RowTooltip.class, ClientRowTooltip::new);
        event.register(RichTooltips.FrameTooltip.class, AccentTooltipFrame.Marker::new);
        event.register(RichTooltips.CardTooltip.class, ClientCardTooltip::new);
    }

    @SubscribeEvent
    static void gather(RenderTooltipEvent.GatherComponents event) {
        Minecraft minecraft = Minecraft.getInstance();
        int level = TooltipDetail.levelFor(Screen.hasShiftDown(), Screen.hasControlDown());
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
        return stack.getTooltipLines(Item.TooltipContext.of(minecraft.level), player, TooltipFlag.NORMAL);
    }

    /** Portrait mobs point at the client level; drop them with it. */
    @SubscribeEvent
    static void loggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        PortraitRenderer.forgetMobs();
    }

    @SubscribeEvent
    static void colour(RenderTooltipEvent.Color event) {
        int width = 0;
        for (ClientTooltipComponent component : event.getComponents()) {
            width = Math.max(width, component.getWidth(event.getFont()));
        }
        TooltipWidths.set(width);
        AccentTheme theme = AccentTooltipFrame.themeOf(event.getComponents());
        if (theme != null) {
            event.setBackground(0);
            event.setBorderStart(0);
            event.setBorderEnd(0);
            var pose = event.getGraphics().pose();
            pose.pushPose();
            pose.translate(0.0F, 0.0F, DEPTH);
            AccentTooltipFrame.draw(GuiGraphicsExtractor.of(event.getGraphics()), event.getFont(), event.getX(),
                    event.getY(), event.getComponents(), theme);
            pose.popPose();
        }
    }
}
