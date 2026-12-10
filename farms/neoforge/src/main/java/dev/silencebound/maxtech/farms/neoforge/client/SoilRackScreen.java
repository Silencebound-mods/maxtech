package dev.silencebound.maxtech.farms.neoforge.client;

import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.machine.HologramMode;
import dev.silencebound.maxtech.farms.machine.MachineDisplay;
import dev.silencebound.maxtech.farms.machine.MachineTabs;
import dev.silencebound.maxtech.farms.machine.PanelSide;
import dev.silencebound.maxtech.farms.rack.RackEdit;
import dev.silencebound.maxtech.farms.rack.RackLook;
import dev.silencebound.maxtech.farms.rack.RackZones;
import dev.silencebound.maxtech.farms.rack.SoilRackMenu;
import dev.silencebound.maxtech.lib.api.client.gui.Icon;
import dev.silencebound.maxtech.lib.api.client.gui.tab.SettingsFlyout;
import dev.silencebound.maxtech.lib.api.menu.OnOff;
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
    }

    @Override
    protected int maxZones() {
        return FarmsServerConfig.cropsMaxZonesPerRack();
    }

    @Override
    protected ItemStack plantIcon(int i) {
        return new ItemStack(view.plant(i));
    }

    // ---- the Hologram tab

    /** The panels' settings: shown, when lit, which side the summary stands on; mode and side grey while off. */
    private SettingsFlyout hologramFlyout() {
        SoilRackMenu menu = this.menu;
        return new SettingsFlyout(SettingsFlyout.ROW_WIDTH)
                .header(Component.translatable(MachineTabs.HOLOGRAM_HEADER_KEY))
                .row(Component.translatable(MachineTabs.SHOW_KEY),
                        () -> Component.translatable(OnOff.of(menu.display().hologram()).translationKey()),
                        () -> sendDisplay(menu.display().withHologram(!menu.display().hologram())),
                        () -> sendDisplay(menu.display().withHologram(!menu.display().hologram())),
                        () -> menu.display().hologram() ? 1 : 0,
                        on -> Component.translatable(MachineTabs.SHOW_KEY + ".hint"))
                .row(Component.translatable(MachineTabs.MODE_KEY),
                        () -> Component.translatable(menu.display().mode().translationKey()),
                        () -> sendDisplay(menu.display().withMode(nextMode(menu.display().mode()))),
                        () -> sendDisplay(menu.display().withMode(nextMode(menu.display().mode()))),
                        () -> menu.display().mode().ordinal(),
                        mode -> Component.translatable(HologramMode.values()[mode].translationKey() + ".hint"),
                        () -> menu.display().hologram(), () -> true)
                .row(Component.translatable(MachineTabs.SIDE_KEY),
                        () -> Component.translatable(menu.display().side().translationKey()),
                        () -> sendDisplay(menu.display().withSide(stepSide(menu.display().side(), 1))),
                        () -> sendDisplay(menu.display().withSide(stepSide(menu.display().side(), -1))),
                        () -> menu.display().side().ordinal(),
                        side -> Component.translatable(MachineTabs.SIDE_KEY + ".hint"), () -> menu.display().hologram(),
                        () -> true);
    }

    private static HologramMode nextMode(HologramMode mode) {
        return mode == HologramMode.ALWAYS ? HologramMode.LOOKED_AT : HologramMode.ALWAYS;
    }

    private static PanelSide stepSide(PanelSide side, int direction) {
        PanelSide[] all = PanelSide.values();
        return all[Math.floorMod(side.ordinal() + direction, all.length)];
    }

    private void sendDisplay(MachineDisplay display) {
        send(RackEdit.Op.DISPLAY, RackZones.NONE, SoilRackMenu.packDisplay(display), "", new int[0]);
    }
}
