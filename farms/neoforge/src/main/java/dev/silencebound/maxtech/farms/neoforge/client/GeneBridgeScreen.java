package dev.silencebound.maxtech.farms.neoforge.client;

import dev.silencebound.maxtech.farms.breeding.BreedingPreview;
import dev.silencebound.maxtech.farms.breeding.BridgeStatus;
import dev.silencebound.maxtech.farms.breeding.GeneBridgeMenu;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.hub.HubMenu;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenTrait;
import dev.silencebound.maxtech.lib.api.client.gui.Accent;
import dev.silencebound.maxtech.lib.api.client.gui.AccentStatus;
import dev.silencebound.maxtech.lib.api.client.gui.AccentTag;
import dev.silencebound.maxtech.lib.api.client.gui.TextScale;
import dev.silencebound.maxtech.lib.shim.client.gui.ExtractContainerScreen;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import java.util.List;
import java.util.Locale;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The Gene Bridge's screen, mockup S1 of FM7: two parent cards side by side (the specimen, its generation, the three
 * values as pips and its traits), the offspring preview under them (the generation the lab tier allows, each value with
 * the possible +1 as a dim pip, each trait's chance), progress, the gel tank, and the canister and offspring slots. The
 * preview is worked out here from the parents' specimens and the synced config ({@link BreedingPreview}); the numbers
 * the server alone knows come as the menu's data slots. Client only.
 */
public final class GeneBridgeScreen extends ExtractContainerScreen<GeneBridgeMenu> {
    static final int WIDTH = 248;
    static final int HEIGHT = GeneBridgeMenu.INVENTORY_Y + 3 * 18 + 4 + 18 + 8;
    private static final int PAD = 8;
    private static final String KEY = "gui.maxtech_farms.gene_bridge.";
    private static final int CARD_WIDTH = 110;
    private static final int STATUS_Y = 18;
    private static final int RULE_Y = 116;
    private static final int PIP_COUNT = 10;
    private static final int PIP_STEP = 4;
    private static final int PIP_WIDTH = 3;
    private static final int PIP_HEIGHT = 5;
    private static final int PIP_FULL = 0xFF5FD6B0;
    private static final int PIP_MAYBE = 0x805FD6B0;
    private static final int PIP_EMPTY = 0xFF2B3036;
    private static final int GHOST_SHADE = 0x88171A1D;
    private static final int BAR_Y = 211;
    private static final int GEL_X = 142;
    private static final int GEL_BAR_X = 164;
    private static final int GEL_BAR_WIDTH = 76;
    private static final int PROGRESS_BAR_X = 62;
    private static final int PROGRESS_BAR_WIDTH = 64;
    private static final int TRAIT_X = 142;
    private static final int TRAIT_Y = 143;
    private static final int TRAIT_STEP = 12;
    private static final int LUCKY = 0xFF55FF55;
    private static final int FRUGAL = 0xFF55FFFF;
    private static final int HARDY = 0xFFFFAA00;

    public GeneBridgeScreen(GeneBridgeMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, WIDTH, HEIGHT);
        this.titleLabelY = -100;
        this.inventoryLabelX = GeneBridgeMenu.INVENTORY_X;
        this.inventoryLabelY = GeneBridgeMenu.INVENTORY_Y - 11;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        super.extractBackground(graphics, mouseX, mouseY, a);
        Accent.panel(graphics, font, leftPos, topPos, imageWidth, imageHeight, title, mouseX, mouseY, HubMenu.THEME);
        for (Slot slot : menu.slots) {
            if (slot.isActive()) {
                Accent.slot(graphics, leftPos + slot.x, topPos + slot.y);
            }
        }
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        status(graphics);
        Specimen first = menu.parent(0);
        Specimen second = menu.parent(1);
        card(graphics, 0, GeneBridgeMenu.PARENT_A_X, first);
        card(graphics, 1, GeneBridgeMenu.PARENT_B_X, second);
        graphics.fill(PAD, RULE_Y, WIDTH - PAD, RULE_Y + 1, Accent.palette().label() & 0x55FFFFFF);
        label(graphics, Component.translatable(KEY + "preview"), PAD, RULE_Y + 6);
        BreedingPreview preview = preview(first, second);
        if (preview != null) {
            preview(graphics, preview);
        }
        progress(graphics);
        ghost(graphics);
        label(graphics, Component.translatable(KEY + "canister"), GeneBridgeMenu.CANISTER_X - 52,
                GeneBridgeMenu.CANISTER_Y + 5);
        TextScale.text(graphics, font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, Accent.palette().label(),
                false);
    }

    /** The status line: the status, and the time left of a run. */
    private void status(GuiGraphicsExtractor graphics) {
        BridgeStatus status = menu.status();
        AccentStatus tone = switch (status.tone()) {
            case OK -> AccentStatus.OK;
            case WARN -> AccentStatus.WARN;
            case ERROR -> AccentStatus.ERROR;
            case OFF -> AccentStatus.OFF;
        };
        AccentStatus.dot(graphics, PAD, AccentStatus.dotY(STATUS_Y, TextScale.lineHeight(font)), tone.colour());
        Component text = Component.translatable(status.translationKey());
        if (status == BridgeStatus.RUNNING) {
            text = Component.translatable(KEY + "status_time", text, secondsLeft());
        }
        TextScale.text(graphics, font, text, PAD + AccentStatus.SIZE + 3, STATUS_Y, Accent.theme(HubMenu.THEME).text(),
                false);
    }

    private int secondsLeft() {
        int left = Math.max(0, FarmsServerConfig.breedingTicksPerOffspring() - menu.progressTicks());
        return (left + 19) / 20;
    }

    /** One parent's card: its slot, name and generation, values and traits. */
    private void card(GuiGraphicsExtractor graphics, int index, int x, @Nullable Specimen specimen) {
        label(graphics, Component.translatable(KEY + (index == 0 ? "parent_a" : "parent_b")), x,
                GeneBridgeMenu.PARENT_Y - 9);
        int textX = x + 22;
        if (specimen == null) {
            TextScale.text(graphics, font, Component.translatable(KEY + "no_specimen"), textX,
                    GeneBridgeMenu.PARENT_Y + 5, Accent.palette().label(), false);
            return;
        }
        int room = CARD_WIDTH - 22;
        TextScale.text(graphics, font, fit(menu.parentStack(index).getHoverName().getString(), room), textX,
                GeneBridgeMenu.PARENT_Y + 2, Accent.theme(HubMenu.THEME).text(), false);
        Component generation = Component.translatable(menu.running() ? KEY + "generation_paused" : KEY + "generation",
                specimen.stability());
        TextScale.text(graphics, font, generation, textX, GeneBridgeMenu.PARENT_Y + 11, Accent.palette().label(),
                false);
        value(graphics, x, 70, KEY + "growth", specimen.growth(), false, Integer.toString(specimen.growth()));
        value(graphics, x, 80, KEY + "gain", specimen.gain(), false, Integer.toString(specimen.gain()));
        value(graphics, x, 90, KEY + "strength", specimen.strength(), false, Integer.toString(specimen.strength()));
        int tagX = x;
        for (SpecimenTrait trait : SpecimenTrait.values()) {
            if (specimen.traits().contains(trait)) {
                tagX += AccentTag.draw(graphics, font, tagX, 101,
                        Component.translatable(trait.translationKey()).getString(), colour(trait)) + 3;
            }
        }
    }

    /** The preview: the offspring slot's text, the values, the trait chances and the +1 note. */
    private void preview(GuiGraphicsExtractor graphics, BreedingPreview preview) {
        int textX = GeneBridgeMenu.OUTPUT_X + 30;
        TextScale.text(graphics, font, Component.translatable(KEY + "offspring", preview.generation()), textX,
                GeneBridgeMenu.OUTPUT_Y + 3, Accent.theme(HubMenu.THEME).text(), false);
        TextScale.text(graphics, font, Component.translatable(KEY + "cap", menu.cap()), textX,
                GeneBridgeMenu.OUTPUT_Y + 13, Accent.palette().label(), false);
        value(graphics, PAD, 164, KEY + "growth", preview.growth());
        value(graphics, PAD, 174, KEY + "gain", preview.gain());
        value(graphics, PAD, 184, KEY + "strength", preview.strength());
        label(graphics, Component.translatable(KEY + "traits", Specimen.MAX_TRAITS), TRAIT_X, GeneBridgeMenu.OUTPUT_Y);
        int y = TRAIT_Y;
        for (BreedingPreview.TraitChance chance : preview.traits()) {
            AccentTag.draw(graphics, font, TRAIT_X, y, 46,
                    Component.translatable(chance.trait().translationKey()).getString(), colour(chance.trait()));
            TextScale.text(graphics, font, percent(chance.tenths()), TRAIT_X + 50, y + 2,
                    Accent.theme(HubMenu.THEME).heading(), false);
            TextScale.text(graphics, font,
                    Component.translatable(KEY + "source." + chance.source().name().toLowerCase(Locale.ROOT)),
                    TRAIT_X + 74, y + 2, Accent.palette().label(), false);
            y += TRAIT_STEP;
        }
        if (preview.traits().isEmpty()) {
            TextScale.text(graphics, font, Component.translatable(KEY + "no_traits"), TRAIT_X, y,
                    Accent.palette().label(), false);
        }
        TextScale.text(graphics, font,
                Component.translatable(KEY + "up_chance", FarmsServerConfig.breedingChances().valueUpPercent()), PAD,
                198, Accent.palette().label(), false);
    }

    private void value(GuiGraphicsExtractor graphics, int x, int y, String key, BreedingPreview.Value value) {
        String number = value.maybeUp() ? value.base() + "-" + (value.base() + 1) : Integer.toString(value.base());
        value(graphics, x, y, key, value.base(), value.maybeUp(), number);
    }

    /** A value line: name, number, then ten pips, the possible +1 dim. */
    private void value(GuiGraphicsExtractor graphics, int x, int y, String key, int base, boolean maybeUp,
            String number) {
        TextScale.text(graphics, font, Component.translatable(key), x, y, Accent.palette().label(), false);
        TextScale.text(graphics, font, number, x + 50, y, Accent.theme(HubMenu.THEME).heading(), false);
        int pipX = x + 73;
        for (int i = 0; i < PIP_COUNT; i++) {
            int colour = i < base ? PIP_FULL : i == base && maybeUp ? PIP_MAYBE : PIP_EMPTY;
            int left = pipX + i * PIP_STEP;
            graphics.fill(left, y + 1, left + PIP_WIDTH, y + 1 + PIP_HEIGHT, colour);
        }
    }

    /** Progress of the run and the gel tank, bars with tooltips. */
    private void progress(GuiGraphicsExtractor graphics) {
        label(graphics, Component.translatable(KEY + "progress"), PAD, 210);
        float done = menu.running() ? Math.min(1F, menu.progressTicks() / (float) ticks()) : 0F;
        Accent.horizontalBar(graphics, PROGRESS_BAR_X, BAR_Y, PROGRESS_BAR_WIDTH, PIP_HEIGHT, done, HubMenu.THEME);
        label(graphics, Component.translatable(KEY + "gel"), GEL_X, 210);
        int capacity = FarmsServerConfig.breedingTankCapacity();
        Accent.horizontalBar(graphics, GEL_BAR_X, BAR_Y, GEL_BAR_WIDTH, PIP_HEIGHT,
                capacity <= 0 ? 0F : Math.min(1F, menu.gel() / (float) capacity), HubMenu.THEME);
    }

    /** The offspring slot, empty while a run goes on: the first parent's specimen drawn faintly as the coming one. */
    private void ghost(GuiGraphicsExtractor graphics) {
        Slot slot = menu.getSlot(GeneBridgeMenu.OUTPUT_SLOT);
        ItemStack parent = menu.parentStack(0);
        if (!slot.hasItem() && menu.running() && !parent.isEmpty()) {
            graphics.fakeItem(parent, slot.x, slot.y);
            graphics.fill(slot.x, slot.y, slot.x + 16, slot.y + 16, GHOST_SHADE);
        }
    }

    private static int ticks() {
        return Math.max(1, FarmsServerConfig.breedingTicksPerOffspring());
    }

    private void label(GuiGraphicsExtractor graphics, Component text, int x, int y) {
        TextScale.text(graphics, font, text, x, y, Accent.palette().label(), false);
    }

    private String fit(String text, int room) {
        String shown = text;
        while (shown.length() > 1 && TextScale.width(font, shown) > room) {
            shown = shown.substring(0, shown.length() - 1);
        }
        return shown;
    }

    private static String percent(int tenths) {
        return tenths % 10 == 0 ? tenths / 10 + " %" : String.format(Locale.ROOT, "%.1f %%", tenths / 10.0);
    }

    private static int colour(SpecimenTrait trait) {
        return switch (trait) {
            case LUCKY -> LUCKY;
            case FRUGAL -> FRUGAL;
            case HARDY -> HARDY;
        };
    }

    /** The preview of the two parents, or null while either is missing or they cannot breed. */
    private @Nullable BreedingPreview preview(@Nullable Specimen first, @Nullable Specimen second) {
        if (first == null || second == null || !first.kind().equals(second.kind())
                || !first.target().equals(second.target())) {
            return null;
        }
        int cap = menu.cap() > 0 ? menu.cap() : Specimen.MAX_STABILITY;
        return BreedingPreview.of(first, second, cap, FarmsServerConfig.breedingChances());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        super.extractRenderState(graphics, mouseX, mouseY, a);
        if (!menu.getCarried().isEmpty()) {
            return;
        }
        int x = mouseX - leftPos;
        int y = mouseY - topPos;
        if (Accent.contains(GEL_BAR_X, BAR_Y - 2, GEL_BAR_WIDTH, PIP_HEIGHT + 4, x, y)) {
            List<Component> lines = List.of(Component.translatable(KEY + "gel_name"),
                    Component.translatable(KEY + "gel_amount", menu.gel(), FarmsServerConfig.breedingTankCapacity(),
                            FarmsServerConfig.breedingGelPerOffspring()));
            graphics.graphics().renderComponentTooltip(font, lines, mouseX, mouseY);
        }
    }
}
