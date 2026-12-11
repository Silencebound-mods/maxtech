package dev.silencebound.maxtech.farms.neoforge.client;

import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.hub.HubMenu;
import dev.silencebound.maxtech.farms.machine.MachineTabs;
import dev.silencebound.maxtech.farms.rack.RackLook;
import dev.silencebound.maxtech.farms.rack.RackMenu;
import dev.silencebound.maxtech.farms.stall.StallRowControllerBlockEntity;
import dev.silencebound.maxtech.farms.stall.StallRowMenu;
import dev.silencebound.maxtech.lib.api.client.gui.Accent;
import dev.silencebound.maxtech.lib.api.client.gui.AccentStatus;
import dev.silencebound.maxtech.lib.api.client.gui.AccentTank;
import dev.silencebound.maxtech.lib.api.client.gui.Icon;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;
import org.jspecify.annotations.Nullable;

/**
 * The stall row's screen (FM6 item 3c) on the shared {@link RackScreen}: stalls are the plots and animals what they
 * grow, and a fourth page, Row, holds the controller's tool card and empty container slots and its two output tanks;
 * the upgrade slots are in the upgrades side tab. Client only.
 */
public final class StallRowScreen extends RackScreen<StallRowMenu> {
    private static final ResourceLocation BOLT = ResourceLocation.fromNamespaceAndPath("maxtech_lib",
            "accent/icon_bolt");
    private static final ResourceLocation EYE = ResourceLocation.fromNamespaceAndPath("maxtech_lib", "accent/icon_eye");
    private static final int UPGRADES_ORDER = 2;
    private static final int PAD = 6;
    private static final int TANK_X = 150;
    private static final int TANK_GAP = 28;
    private static final int TANK_Y = 22;
    private static final int TANK_H = 72;

    public StallRowScreen(StallRowMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, StallRowMenu.SCREEN_KEY);
        tabs().tab(MachineTabs.HOLOGRAM_ORDER, Icon.sprite(EYE, 12, 12),
                Component.translatable(MachineTabs.HOLOGRAM_TAB_KEY), hologramFlyout())
                .changed(() -> !menu.display().equals(RackLook.DEFAULT_DISPLAY));
        tabs().upgrades(UPGRADES_ORDER, Icon.sprite(BOLT, 12, 12),
                Component.translatable("gui.maxtech_lib.tab.upgrades"), menu.upgradeSlots(), menu.upgradesShown(), null,
                () -> 0);
        boostersTab(menu::boosterChance);
    }

    @Override
    protected int maxZones() {
        return FarmsServerConfig.animalsMaxZonesPerRow();
    }

    @Override
    protected ItemStack plantIcon(int i) {
        EntityType<?> type = animal(i);
        if (type == null) {
            return ItemStack.EMPTY;
        }
        SpawnEggItem egg = SpawnEggItem.byId(type);
        Item item = egg == null ? Items.NAME_TAG : egg;
        return new ItemStack(item);
    }

    @Override
    protected Component plantName(int i) {
        EntityType<?> type = animal(i);
        return type == null ? text("plot.no_plant") : type.getDescription();
    }

    private @Nullable EntityType<?> animal(int i) {
        int id = view.plantId(i) - 1;
        return id >= 0 && id < BuiltInRegistries.ENTITY_TYPE.size() ? BuiltInRegistries.ENTITY_TYPE.byId(id) : null;
    }

    // ---- the Row page

    @Override
    protected List<String> extraPages() {
        return List.of("tab.row");
    }

    @Override
    protected void initExtra(List<AbstractWidget> widgets) {
        for (int tank = 0; tank < StallRowControllerBlockEntity.TANKS; tank++) {
            int index = tank;
            widgets.add(addRenderableWidget(new AccentTank(leftPos + TANK_X + tank * TANK_GAP, topPos + TANK_Y,
                    AccentTank.WIDTH, TANK_H, HubMenu.THEME, () -> menu.tankFluid(index), () -> menu.tankAmount(index),
                    menu::tankCapacity)));
        }
    }

    @Override
    protected void pageShown(int shown) {
        menu.rowShown().set(shown >= EXTRA);
    }

    @Override
    protected void drawExtra(GuiGraphicsExtractor graphics, int shown, int mouseX, int mouseY) {
        heading(graphics, text("row.cards"), PAD, StallRowMenu.CARD_Y - 12);
        heading(graphics, text("row.empties"), PAD, StallRowMenu.INPUT_Y - 12);
        heading(graphics, text("row.tanks"), TANK_X, 9);
        label(graphics, text("row.cards.hint"), PAD, StallRowMenu.CARD_Y + 21, Accent.palette().label());
        label(graphics, text("row.empties.hint"), PAD, StallRowMenu.INPUT_Y + 21, Accent.palette().label());
        long waiting = menu.overflowAmount();
        if (waiting > 0) {
            label(graphics, text("row.overflow", waiting), TANK_X - 40, TANK_Y + TANK_H + 4,
                    AccentStatus.WARN.colour());
        }
        int locked = menu.lockedToolCards();
        List<Slot> cards = menu.cardSlots();
        for (int i = 0; i < cards.size(); i++) {
            if ((locked & 1 << i) != 0) {
                Slot slot = cards.get(i);
                graphics.outline(leftPos + slot.x - 1, topPos + slot.y - 1, 18, 18, AccentStatus.ERROR.colour());
            }
        }
    }

    @Override
    protected boolean extraTooltip(GuiGraphicsExtractor graphics, int shown, int mouseX, int mouseY) {
        List<Component> lines = new ArrayList<>();
        List<Slot> cards = menu.cardSlots();
        int locked = menu.lockedToolCards();
        for (int i = 0; i < cards.size(); i++) {
            Slot slot = cards.get(i);
            if ((locked & 1 << i) != 0 && menu.getCarried().isEmpty() && hoveredSlot != null
                    && hoveredSlot.index == slot.index) {
                lines.add(text("row.card.locked"));
            }
        }
        if (lines.isEmpty()) {
            return false;
        }
        graphics.graphics().renderComponentTooltip(font, lines, mouseX, mouseY);
        return true;
    }

    @Override
    protected Component resultText() {
        return Component
                .translatable(StallRowMenu.STATUS_KEY + menu.result().name().toLowerCase(java.util.Locale.ROOT));
    }
}
