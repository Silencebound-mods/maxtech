package dev.silencebound.maxtech.storage.iface.client;

import dev.silencebound.maxtech.lib.api.client.gui.Accent;
import dev.silencebound.maxtech.lib.api.client.gui.AccentStatus;
import dev.silencebound.maxtech.lib.api.client.gui.StatusLine;
import dev.silencebound.maxtech.lib.api.client.gui.TextScale;
import dev.silencebound.maxtech.lib.client.gui.ScreenComponents;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import dev.silencebound.maxtech.storage.crafting.record.RecordContent;
import dev.silencebound.maxtech.storage.crafting.worker.BlockingMode;
import dev.silencebound.maxtech.storage.crafting.worker.StuckReason;
import dev.silencebound.maxtech.storage.crafting.worker.WorkerContent;
import dev.silencebound.maxtech.storage.devicetab.client.DeviceScreen;
import dev.silencebound.maxtech.storage.iface.FluidAmounts;
import dev.silencebound.maxtech.storage.iface.InterfaceContent;
import dev.silencebound.maxtech.storage.iface.InterfaceMenu;
import dev.silencebound.maxtech.storage.iface.InterfaceWorker;
import dev.silencebound.maxtech.storage.machine.client.AccentFrame;
import dev.silencebound.maxtech.storage.machine.client.MenuClick;
import dev.silencebound.maxtech.storage.palette.StatusPalette;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import org.jspecify.annotations.Nullable;

/**
 * The interface's GUI in the Accent Frame style: the item stock row with the held row under it, the three fluid stock
 * slots with their tank amounts, and a hint over the ghost slots; side tabs for the redstone mode, the crafting card
 * and the label (B09 item 21b), and the mode tab with the craft role's blocking mode (recipe book PR 5). Everything it
 * shows comes from the menu. Client only.
 */
public final class InterfaceScreen extends DeviceScreen<InterfaceMenu> {
    private static final int BAR_HEIGHT = 2;

    /** The line over the inventory: what the craft role's machines do, or why one is stuck. Text rebuilt on change. */
    private final class WorkStatus implements StatusLine.Model {
        private int shownWorking = -1;
        private int shownMachines = -1;
        private @Nullable StuckReason shownStuck;
        private Component text = Component.empty();
        private AccentStatus tone = AccentStatus.OFF;

        private void refresh() {
            int machines = menu.machines();
            int working = menu.working();
            StuckReason stuck = menu.stuck();
            if (machines == shownMachines && working == shownWorking && stuck == shownStuck) {
                return;
            }
            shownMachines = machines;
            shownWorking = working;
            shownStuck = stuck;
            Component count = Component.translatable(
                    machines == 1 ? InterfaceContent.STATUS_MACHINE_KEY : InterfaceContent.STATUS_MACHINES_KEY,
                    machines);
            if (stuck != null) {
                tone = AccentStatus.ERROR;
                text = Component.translatable(InterfaceContent.STATUS_STUCK_KEY,
                        Component.translatable(stuck.translationKey()));
            } else if (machines == 0) {
                tone = AccentStatus.OFF;
                text = Component.empty();
            } else if (working > 0) {
                tone = AccentStatus.OK;
                text = Component.translatable(InterfaceContent.STATUS_WORKING_KEY, working, count);
            } else {
                tone = AccentStatus.OFF;
                text = Component.translatable(InterfaceContent.STATUS_IDLE_KEY, count);
            }
        }

        @Override
        public AccentStatus tone() {
            refresh();
            return tone;
        }

        @Override
        public int colour() {
            refresh();
            return switch (tone) {
                case OK -> StatusPalette.good();
                case ERROR -> StatusPalette.bad();
                case WARN -> StatusPalette.warn();
                case OFF -> StatusPalette.colour(StatusPalette.Tone.DIM);
            };
        }

        @Override
        public Component text() {
            refresh();
            return text;
        }
    }

    public InterfaceScreen(InterfaceMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, InterfaceMenu.WIDTH, InterfaceMenu.HEIGHT);
        this.inventoryLabelY = InterfaceMenu.INVENTORY_Y - 11;
        this.titleLabelY = -100;
        tabs.redstone(menu::redstone, InterfaceMenu.CYCLE_REDSTONE, InterfaceMenu.REDSTONE_BACK);
        tabs.upgrades(menu.slots.subList(InterfaceMenu.CARD_SLOT, InterfaceMenu.CARD_SLOT + 1), menu.cardShown(), null,
                () -> AccentFrame.label());
        // The craft role (recipe book PR 5): its blocking mode and how many machines it works; the group label is the
        // label tab's.
        tabs.mode().setting(Component.translatable(WorkerContent.BLOCKING_CAPTION_KEY),
                () -> Component.translatable(menu.blocking().translationKey()),
                () -> MenuClick.send(menu, InterfaceMenu.BLOCKING_NEXT),
                () -> MenuClick.send(menu, InterfaceMenu.BLOCKING_BACK), () -> menu.blocking().id(),
                id -> CommonComponents.joinLines(Component.translatable(BlockingMode.byId(id).translationKey()),
                        Component.translatable(BlockingMode.byId(id).hintKey()).withColor(Accent.palette().label())))
                .line(() -> Component.translatable(WorkerContent.MACHINES_KEY, menu.machines()),
                        () -> AccentFrame.label(), () -> true)
                // Record once (batch D): starts or stops the player's recording of the machine.
                .setting(Component.translatable(RecordContent.CAPTION_KEY),
                        () -> Component
                                .translatable(menu.recording() ? RecordContent.STOP_KEY : RecordContent.START_KEY),
                        () -> MenuClick.send(menu, InterfaceMenu.RECORD), null, () -> 0,
                        id -> Component.translatable(RecordContent.HINT_KEY),
                        () -> menu.recording() || menu.machines() > 0, () -> true);
        tabs.modeChanged(() -> menu.blocking() != BlockingMode.OFF);
    }

    @Override
    protected void init() {
        super.init();
        addRenderableWidget(new StatusLine(leftPos + InterfaceMenu.STOCK_X, topPos + InterfaceMenu.STATUS_Y,
                imageWidth - 2 * InterfaceMenu.STOCK_X, new WorkStatus()));
    }

    @Override
    protected void extractPanel(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        AccentFrame.panel(graphics, font, leftPos, topPos, imageWidth, imageHeight, title, mouseX, mouseY);
        for (Slot slot : menu.slots) {
            if (slot.isActive()) {
                AccentFrame.slot(graphics, leftPos + slot.x, topPos + slot.y);
            }
        }
        // A held slot short of what the stock slot above it wants gets a bar of how far it is.
        for (int i = 0; i < InterfaceWorker.ITEM_SLOTS; i++) {
            int wanted = menu.slots.get(i).getItem().getCount();
            int held = menu.slots.get(InterfaceMenu.HELD_START + i).getItem().getCount();
            if (wanted > 0 && held < wanted) {
                AccentFrame.horizontalBar(graphics, leftPos + InterfaceMenu.STOCK_X + i * 18,
                        topPos + InterfaceMenu.HELD_Y + 19, 16, BAR_HEIGHT, (float) held / wanted);
            }
        }
        for (int i = 0; i < InterfaceWorker.FLUID_SLOTS; i++) {
            int target = menu.slots.get(InterfaceWorker.ITEM_SLOTS + i).getItem().getCount()
                    * InterfaceWorker.BUCKET_MB;
            if (target > 0) {
                AccentFrame.horizontalBar(graphics, leftPos + InterfaceMenu.FLUID_X + i * InterfaceMenu.FLUID_SPACING,
                        topPos + InterfaceMenu.FLUID_Y + 19, 16, BAR_HEIGHT,
                        Math.min(1.0F, (float) menu.fluidAmount(i) / target));
            }
        }
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics, int xm, int ym) {
        TextScale.text(graphics, font, Component.translatable(InterfaceContent.STOCK_KEY), InterfaceMenu.STOCK_X,
                InterfaceMenu.STOCK_Y - 11, AccentFrame.label(), false);
        TextScale.text(graphics, font, Component.translatable(InterfaceContent.HELD_KEY), InterfaceMenu.STOCK_X,
                InterfaceMenu.HELD_Y - 10, AccentFrame.label(), false);
        TextScale.text(graphics, font, Component.translatable(InterfaceContent.FLUIDS_KEY), InterfaceMenu.FLUID_X,
                InterfaceMenu.FLUID_Y - 11, AccentFrame.label(), false);
        for (int i = 0; i < InterfaceWorker.FLUID_SLOTS; i++) {
            int buckets = menu.slots.get(InterfaceWorker.ITEM_SLOTS + i).getItem().getCount();
            if (buckets > 0 || menu.fluidAmount(i) > 0) {
                TextScale.text(graphics, font, FluidAmounts.text(menu.fluidAmount(i)),
                        InterfaceMenu.FLUID_X + i * InterfaceMenu.FLUID_SPACING + 19, InterfaceMenu.FLUID_Y + 5,
                        AccentFrame.text(), false);
            }
        }
        TextScale.text(graphics, font, playerInventoryTitle, inventoryLabelX, inventoryLabelY + 1, AccentFrame.label(),
                false);
    }

    /** Over the ghost slots, says how to set them; over a fluid slot, the tank's amount and target. */
    @Override
    protected void renderTooltip(GuiGraphics portGraphics, int mouseX, int mouseY) {
        GuiGraphicsExtractor graphics = GuiGraphicsExtractor.of(portGraphics);
        super.renderTooltip(portGraphics, mouseX, mouseY);
        if (!menu.getCarried().isEmpty()) {
            return;
        }
        for (int i = 0; i < InterfaceWorker.FLUID_SLOTS; i++) {
            int x = leftPos + InterfaceMenu.FLUID_X + i * InterfaceMenu.FLUID_SPACING;
            if (ScreenComponents.isHovering(x, topPos + InterfaceMenu.FLUID_Y, 16, 16, mouseX, mouseY)) {
                int buckets = menu.slots.get(InterfaceWorker.ITEM_SLOTS + i).getItem().getCount();
                ScreenComponents.tooltip(graphics, font,
                        List.of(Component.translatable(InterfaceContent.FLUID_AMOUNT_KEY, menu.fluidAmount(i),
                                buckets * InterfaceWorker.BUCKET_MB),
                                Component.translatable(InterfaceContent.HINT_KEY)),
                        mouseX, mouseY);
                return;
            }
        }
        if (ScreenComponents.isHovering(leftPos + InterfaceMenu.STOCK_X, topPos + InterfaceMenu.STOCK_Y,
                InterfaceWorker.ITEM_SLOTS * 18, 16, mouseX, mouseY) && hoveredSlot != null
                && hoveredSlot.getItem().isEmpty()) {
            ScreenComponents.tooltip(graphics, font, List.of(Component.translatable(InterfaceContent.HINT_KEY)), mouseX,
                    mouseY);
        }
    }
}
