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
 * The Gene Bridge's screen, mockup S1 of FM7 in a compact form (it must fit a 427 x 240 window at GUI scale 3): the
 * status line with the run's progress, two parent cards side by side (the specimen, its generation, the three values as
 * pips and its traits), under them the offspring slot with the preview (the generation the lab tier allows, each value
 * with the possible +1 as a dim pip) and the traits' chances, and the gel bar with the canister slot. The preview is
 * worked out here from the parents' specimens and the synced config ({@link BreedingPreview}); the numbers the server
 * alone knows come as the menu's data slots. Names too long for their room end in an ellipsis and show whole in a
 * tooltip. Client only.
 */
public final class GeneBridgeScreen extends ExtractContainerScreen<GeneBridgeMenu> {
    static final int WIDTH = 248;
    static final int HEIGHT = GeneBridgeMenu.HEIGHT;
    private static final int PAD = 8;
    private static final String KEY = "gui.maxtech_farms.gene_bridge.";
    private static final int STATUS_Y = GeneBridgeMenu.STATUS_Y;
    private static final int STATUS_ROOM = WIDTH - 2 * PAD - AccentStatus.SIZE - 3;
    private static final int BAR_X = 126;
    private static final int BAR_Y = 8;
    private static final int BAR_WIDTH = WIDTH - PAD - BAR_X;
    private static final int BAR_HEIGHT = 5;
    private static final int NAME_ROOM = 86;
    private static final int GEN_DY = 10;
    private static final int VALUES_Y = GeneBridgeMenu.VALUES_Y;
    private static final int VALUE_STEP = GeneBridgeMenu.VALUE_STEP;
    private static final int CHIPS_Y = GeneBridgeMenu.CHIPS_Y;
    private static final int RULE_Y = GeneBridgeMenu.RULE_Y;
    private static final int PREVIEW_VALUES_Y = GeneBridgeMenu.PREVIEW_VALUES_Y;
    private static final int COLUMN_GAP = 4;
    private static final int PIP_COUNT = 10;
    private static final int PIP_STEP = 3;
    private static final int PIP_WIDTH = 2;
    private static final int PIP_HEIGHT = 5;
    private static final int PIP_FULL = 0xFF5FD6B0;
    private static final int PIP_MAYBE = 0x805FD6B0;
    private static final int PIP_EMPTY = 0xFF2B3036;
    private static final int GHOST_SHADE = 0x88171A1D;
    private static final int RIGHT_X = 122;
    private static final int CHIP_WIDTH = 44;
    private static final int CHIP_STEP = 11;
    private static final int GEL_LABEL_X = RIGHT_X;
    private static final int GEL_BAR_X = 142;
    private static final int GEL_BAR_WIDTH = 74;
    private static final int GEL_BAR_Y = GeneBridgeMenu.CANISTER_Y + 7;
    private static final int LUCKY = 0xFF55FF55;
    private static final int FRUGAL = 0xFF55FFFF;
    private static final int HARDY = 0xFFFFAA00;

    /** Where a value line's number and pips start: after the widest label, and after the widest number. */
    private int numberOffset;
    private int pipOffset;

    public GeneBridgeScreen(GeneBridgeMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, WIDTH, HEIGHT);
        this.titleLabelY = -100;
        this.inventoryLabelY = -100;
    }

    @Override
    protected void init() {
        super.init();
        int label = 0;
        for (String key : new String[]{"growth", "gain", "strength"}) {
            label = Math.max(label, TextScale.width(font, Component.translatable(KEY + key)));
        }
        numberOffset = label + COLUMN_GAP;
        pipOffset = numberOffset + TextScale.width(font, "10-10") + COLUMN_GAP;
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
        BreedingPreview preview = preview(first, second);
        if (preview != null) {
            preview(graphics, preview);
        }
        gel(graphics);
        ghost(graphics);
    }

    /** The status line, ellipsised to the panel, and the run's progress bar beside it while a run goes on. */
    private void status(GuiGraphicsExtractor graphics) {
        BridgeStatus status = menu.status();
        AccentStatus tone = switch (status.tone()) {
            case OK -> AccentStatus.OK;
            case WARN -> AccentStatus.WARN;
            case ERROR -> AccentStatus.ERROR;
            case OFF -> AccentStatus.OFF;
        };
        AccentStatus.dot(graphics, PAD, AccentStatus.dotY(STATUS_Y, TextScale.lineHeight(font)), tone.colour());
        boolean running = status == BridgeStatus.RUNNING;
        int room = running ? BAR_X - PAD - AccentStatus.SIZE - 3 - PAD : STATUS_ROOM;
        TextScale.text(graphics, font, fit(statusText().getString(), room), PAD + AccentStatus.SIZE + 3, STATUS_Y,
                Accent.theme(HubMenu.THEME).text(), false);
        if (running) {
            float done = Math.min(1F, menu.progressTicks() / (float) ticks());
            Accent.horizontalBar(graphics, BAR_X, BAR_Y, BAR_WIDTH, BAR_HEIGHT, done, HubMenu.THEME);
        }
    }

    private Component statusText() {
        BridgeStatus status = menu.status();
        Component text = Component.translatable(status.translationKey());
        return status == BridgeStatus.RUNNING ? Component.translatable(KEY + "status_time", text, secondsLeft()) : text;
    }

    private int secondsLeft() {
        int left = Math.max(0, FarmsServerConfig.breedingTicksPerOffspring() - menu.progressTicks());
        return (left + 19) / 20;
    }

    /** One parent's card: its slot, name and generation, values and traits. */
    private void card(GuiGraphicsExtractor graphics, int index, int x, @Nullable Specimen specimen) {
        int textX = x + 22;
        if (specimen == null) {
            TextScale.text(graphics, font, Component.translatable(KEY + "no_specimen"), textX,
                    GeneBridgeMenu.PARENT_Y + 4, Accent.palette().label(), false);
            return;
        }
        TextScale.text(graphics, font, fit(name(index), NAME_ROOM), textX, GeneBridgeMenu.PARENT_Y,
                Accent.theme(HubMenu.THEME).text(), false);
        Component generation = Component.translatable(menu.running() ? KEY + "generation_paused" : KEY + "generation",
                specimen.stability());
        TextScale.text(graphics, font, generation, textX, GeneBridgeMenu.PARENT_Y + GEN_DY, Accent.palette().label(),
                false);
        value(graphics, x, VALUES_Y, KEY + "growth", specimen.growth(), false, Integer.toString(specimen.growth()));
        value(graphics, x, VALUES_Y + VALUE_STEP, KEY + "gain", specimen.gain(), false,
                Integer.toString(specimen.gain()));
        value(graphics, x, VALUES_Y + 2 * VALUE_STEP, KEY + "strength", specimen.strength(), false,
                Integer.toString(specimen.strength()));
        int tagX = x;
        for (SpecimenTrait trait : SpecimenTrait.values()) {
            if (specimen.traits().contains(trait)) {
                tagX += AccentTag.draw(graphics, font, tagX, CHIPS_Y,
                        Component.translatable(trait.translationKey()).getString(), colour(trait)) + 3;
            }
        }
    }

    private String name(int index) {
        return menu.parentStack(index).getHoverName().getString();
    }

    /** The preview: the offspring slot's text, the values and the trait chances. */
    private void preview(GuiGraphicsExtractor graphics, BreedingPreview preview) {
        int textX = GeneBridgeMenu.OUTPUT_X + 22;
        int room = RIGHT_X - textX - 2;
        TextScale.text(graphics, font,
                fit(Component.translatable(KEY + "offspring", preview.generation()).getString(), room), textX,
                GeneBridgeMenu.OUTPUT_Y, Accent.theme(HubMenu.THEME).text(), false);
        TextScale.text(graphics, font, fit(Component.translatable(KEY + "cap", menu.cap()).getString(), room), textX,
                GeneBridgeMenu.OUTPUT_Y + GEN_DY, Accent.palette().label(), false);
        value(graphics, PAD, PREVIEW_VALUES_Y, KEY + "growth", preview.growth());
        value(graphics, PAD, PREVIEW_VALUES_Y + VALUE_STEP, KEY + "gain", preview.gain());
        value(graphics, PAD, PREVIEW_VALUES_Y + 2 * VALUE_STEP, KEY + "strength", preview.strength());
        int y = GeneBridgeMenu.OUTPUT_Y;
        for (BreedingPreview.TraitChance chance : preview.traits()) {
            AccentTag.draw(graphics, font, RIGHT_X, y, CHIP_WIDTH,
                    Component.translatable(chance.trait().translationKey()).getString(), colour(chance.trait()));
            TextScale.text(graphics, font, percent(chance.tenths()), RIGHT_X + CHIP_WIDTH + 4, y + 2,
                    Accent.theme(HubMenu.THEME).heading(), false);
            TextScale.text(graphics, font,
                    Component.translatable(KEY + "source." + chance.source().name().toLowerCase(Locale.ROOT)),
                    RIGHT_X + CHIP_WIDTH + 34, y + 2, Accent.palette().label(), false);
            y += CHIP_STEP;
        }
        if (preview.traits().isEmpty()) {
            TextScale.text(graphics, font, Component.translatable(KEY + "no_traits"), RIGHT_X, y + 2,
                    Accent.palette().label(), false);
        }
    }

    private void value(GuiGraphicsExtractor graphics, int x, int y, String key, BreedingPreview.Value value) {
        String number = value.maybeUp() ? value.base() + "-" + (value.base() + 1) : Integer.toString(value.base());
        value(graphics, x, y, key, value.base(), value.maybeUp(), number);
    }

    /** A value line: name, number, then ten pips, the possible +1 dim. */
    private void value(GuiGraphicsExtractor graphics, int x, int y, String key, int base, boolean maybeUp,
            String number) {
        TextScale.text(graphics, font, Component.translatable(key), x, y, Accent.palette().label(), false);
        TextScale.text(graphics, font, number, x + numberOffset, y, Accent.theme(HubMenu.THEME).heading(), false);
        int pipX = x + pipOffset;
        for (int i = 0; i < PIP_COUNT; i++) {
            int colour = i < base ? PIP_FULL : i == base && maybeUp ? PIP_MAYBE : PIP_EMPTY;
            int left = pipX + i * PIP_STEP;
            graphics.fill(left, y + 1, left + PIP_WIDTH, y + 1 + PIP_HEIGHT, colour);
        }
    }

    /** The gel bar beside the canister slot. */
    private void gel(GuiGraphicsExtractor graphics) {
        TextScale.text(graphics, font, Component.translatable(KEY + "gel"), GEL_LABEL_X, GEL_BAR_Y - 2,
                Accent.palette().label(), false);
        int capacity = FarmsServerConfig.breedingTankCapacity();
        Accent.horizontalBar(graphics, GEL_BAR_X, GEL_BAR_Y, GEL_BAR_WIDTH, PIP_HEIGHT,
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

    /** {@code text} cut to {@code room} pixels, with an ellipsis when it was longer. */
    private String fit(String text, int room) {
        if (TextScale.width(font, text) <= room) {
            return text;
        }
        String shown = text;
        while (shown.length() > 1 && TextScale.width(font, shown + "…") > room) {
            shown = shown.substring(0, shown.length() - 1);
        }
        return shown + "…";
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
        if (Accent.contains(GEL_BAR_X, GEL_BAR_Y - 2, GEL_BAR_WIDTH, PIP_HEIGHT + 4, x, y)) {
            tooltip(graphics, mouseX, mouseY,
                    List.of(Component.translatable(KEY + "gel_name"),
                            Component.translatable(KEY + "gel_amount", menu.gel(),
                                    FarmsServerConfig.breedingTankCapacity(),
                                    FarmsServerConfig.breedingGelPerOffspring())));
            return;
        }
        if (preview(menu.parent(0), menu.parent(1)) != null
                && Accent.contains(PAD, PREVIEW_VALUES_Y, RIGHT_X - PAD - 2, 3 * VALUE_STEP, x, y)) {
            tooltip(graphics, mouseX, mouseY, List.of(
                    Component.translatable(KEY + "up_tooltip", FarmsServerConfig.breedingChances().valueUpPercent())));
            return;
        }
        Slot canister = menu.getSlot(GeneBridgeMenu.CANISTER_SLOT);
        if (!canister.hasItem() && hovering(canister, mouseX, mouseY)) {
            tooltip(graphics, mouseX, mouseY, List.of(Component.translatable(KEY + "canister")));
            return;
        }
        for (int i = 0; i < 2; i++) {
            int cardX = i == 0 ? GeneBridgeMenu.PARENT_A_X : GeneBridgeMenu.PARENT_B_X;
            if (menu.parent(i) != null
                    && Accent.contains(cardX + 22, GeneBridgeMenu.PARENT_Y, NAME_ROOM, TextScale.lineHeight(font), x, y)
                    && TextScale.width(font, name(i)) > NAME_ROOM) {
                tooltip(graphics, mouseX, mouseY, List.of(Component.literal(name(i))));
                return;
            }
        }
        if (Accent.contains(PAD, STATUS_Y, WIDTH - 2 * PAD, TextScale.lineHeight(font), x, y)
                && TextScale.width(font, statusText()) > STATUS_ROOM) {
            tooltip(graphics, mouseX, mouseY, List.of(statusText()));
        }
    }

    private boolean hovering(Slot slot, int mouseX, int mouseY) {
        return Accent.contains(leftPos + slot.x, topPos + slot.y, 16, 16, mouseX, mouseY);
    }

    private void tooltip(GuiGraphicsExtractor graphics, int mouseX, int mouseY, List<Component> lines) {
        graphics.graphics().renderComponentTooltip(font, lines, mouseX, mouseY);
    }
}
