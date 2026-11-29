package dev.silencebound.maxtech.lib.neoforge.client;

import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.api.style.AccentTheme;
import dev.silencebound.maxtech.lib.api.text.TooltipDetail;
import dev.silencebound.maxtech.lib.client.tooltip.AccentTooltipFrame;
import dev.silencebound.maxtech.lib.client.tooltip.ClientRowTooltip;
import dev.silencebound.maxtech.lib.client.tooltip.RichTooltips;
import dev.silencebound.maxtech.lib.config.ClientConfig;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientTooltipComponentFactoriesEvent;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;

/**
 * Draws {@code Tooltips} builders' lines richer: gathering swaps their text for rows at the held detail level, and a
 * tooltip that asks for the accent frame gets its transparent style with the frame drawn under it.
 */
@EventBusSubscriber(modid = MaxtechLib.MOD_ID, value = Dist.CLIENT)
final class TooltipClient {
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
        RichTooltips.gather(event.getTooltipElements(), level, ClientConfig.tooltipAccentFrame());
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
