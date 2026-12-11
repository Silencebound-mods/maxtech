package dev.silencebound.maxtech.farms.neoforge.client;

import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.machine.MachineTabs;
import dev.silencebound.maxtech.farms.rack.RackLook;
import dev.silencebound.maxtech.farms.rack.SoilRackMenu;
import dev.silencebound.maxtech.lib.api.client.gui.Icon;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/**
 * The soil rack's screen (FM5 item 3c) on the shared {@link RackScreen}: plots are crops and saplings, the side tabs
 * hold the rack's rate, the upgrade slots and the Hologram tab's in-world panel settings. Client only.
 */
@SuppressWarnings("EnumOrdinal") // numbers only travel to a server of the same build
public final class SoilRackScreen extends RackScreen<SoilRackMenu> {
    private static final ResourceLocation EYE = ResourceLocation.fromNamespaceAndPath("maxtech_lib", "accent/icon_eye");
    private static final ResourceLocation BOLT = ResourceLocation.fromNamespaceAndPath("maxtech_lib",
            "accent/icon_bolt");
    /** The upgrades tab's place: after the Machine tab, before the guide. */
    private static final int UPGRADES_ORDER = 2;

    public SoilRackScreen(SoilRackMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, SoilRackMenu.SCREEN_KEY);
        tabs().tab(MachineTabs.HOLOGRAM_ORDER, Icon.sprite(EYE, 12, 12),
                Component.translatable(MachineTabs.HOLOGRAM_TAB_KEY), hologramFlyout())
                .changed(() -> !menu.display().equals(RackLook.DEFAULT_DISPLAY));
        tabs().upgrades(UPGRADES_ORDER, Icon.sprite(BOLT, 12, 12),
                Component.translatable("gui.maxtech_lib.tab.upgrades"), menu.upgradeSlots(), menu.upgradesShown(), null,
                () -> 0);
        // Crops have no drops that need a killer: a catalyst here opens nothing.
        boostersTab(() -> -1);
    }

    @Override
    protected int maxZones() {
        return FarmsServerConfig.cropsMaxZonesPerRack();
    }

    @Override
    protected ItemStack plantIcon(int i) {
        return new ItemStack(view.plant(i));
    }
}
