package dev.silencebound.maxtech.lib.api.client.gui.tab;

import com.mojang.blaze3d.platform.InputConstants;
import dev.silencebound.maxtech.lib.api.client.gui.Accent;
import dev.silencebound.maxtech.lib.api.client.gui.AccentButton;
import dev.silencebound.maxtech.lib.api.client.gui.Icon;
import dev.silencebound.maxtech.lib.api.client.gui.IconButton;
import dev.silencebound.maxtech.lib.api.client.gui.TextScale;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.DyeColor;
import org.jspecify.annotations.Nullable;

/**
 * A label tab's flyout: a text field, the sixteen dye colours as swatches, a None button and an optional second button
 * beside it (such as a copy action). It starts from {@link Binding#start()} each time it opens and hands the label to
 * {@link Binding#change} once per edit, not per keystroke: on Enter in the text field, on a colour pick, before the
 * second button's action and when the flyout closes (Escape, a click outside, the screen closing), each time only if it
 * differs from the label handed last. The mod sends it to the server, which saves the label in the block (and keeps it
 * when the block is broken, if the mod does that). When the server closes the menu (the block broken, the player out of
 * reach), the edit handed over as the screen closes arrives after the menu is gone, and a server that checks the menu
 * drops it: that last edit is lost. Texts default to Lib's; a mod may set its own. Built and used on the client thread.
 */
public final class LabelFlyout implements SideTabs.Flyout {
    /** The text field's narration: "Label". */
    public static final String NAME_KEY = "gui.maxtech_lib.label.name";
    /** The empty text field's hint. */
    public static final String HINT_KEY = "gui.maxtech_lib.label.hint";
    /** The caption above the swatches. */
    public static final String COLOUR_KEY = "gui.maxtech_lib.label.colour";
    /** The button that clears the colour. */
    public static final String NO_COLOUR_KEY = "gui.maxtech_lib.label.no_colour";
    /** The most characters a label may have. */
    public static final int MAX_LENGTH = 32;
    /** The content width. */
    public static final int WIDTH = 112;
    private static final int SWATCH = 12;
    private static final int SWATCH_STEP = 14;
    private static final int PER_ROW = 8;
    private static final int GAP = 4;
    private static final DyeColor[] DYES = DyeColor.values();

    /**
     * A label as the flyout edits it. Immutable.
     *
     * @param text
     *            the text as typed, untrimmed; empty for none
     * @param colour
     *            the colour, null for none
     */
    public record Label(String text, @Nullable DyeColor colour) {
        /** No text, no colour. */
        public static final Label NONE = new Label("", null);
    }

    /** Where the flyout's label comes from and goes to. Called on the client thread. */
    public interface Binding {
        /** The label to show when the flyout opens: the one the server last sent; {@link Label#NONE} for none. */
        Label start();

        /**
         * The player finished an edit of the text or changed the colour; usually sent to the server, which trims and
         * saves it.
         */
        void change(Label label);
    }

    private final Binding binding;
    private Component name = Component.translatable(NAME_KEY);
    private Component hint = Component.translatable(HINT_KEY);
    private @Nullable Component help;
    private int maxLength = MAX_LENGTH;
    private @Nullable Component extraLabel;
    private @Nullable Component extraTooltip;
    private BooleanSupplier extraActive = () -> true;
    private Runnable extraPress = () -> {
    };
    private String text = "";
    private @Nullable DyeColor colour;
    /** The label handed to the binding last, or the one the flyout opened with. */
    private Label committed = Label.NONE;
    /** Whether the flyout is open: a second {@code init} while open (the screen laid out again) keeps the edit. */
    private boolean open;

    /** A label flyout over {@code binding}. */
    public LabelFlyout(Binding binding) {
        this.binding = binding;
    }

    /** The text field's narration, its hint while empty and its tooltip (null for none). */
    public LabelFlyout texts(Component name, Component hint, @Nullable Component help) {
        this.name = name;
        this.hint = hint;
        this.help = help;
        return this;
    }

    /** The most characters the field takes; {@link #MAX_LENGTH} by default. */
    public LabelFlyout maxLength(int maxLength) {
        this.maxLength = maxLength;
        return this;
    }

    /**
     * A second button right of None, showing {@code label} with {@code tooltip} (null for none), clickable while
     * {@code active}, running {@code press}. Without it None spans the row.
     */
    public LabelFlyout button(Component label, @Nullable Component tooltip, BooleanSupplier active, Runnable press) {
        this.extraLabel = label;
        this.extraTooltip = tooltip;
        this.extraActive = active;
        this.extraPress = press;
        return this;
    }

    @Override
    public int width() {
        return WIDTH;
    }

    @Override
    public int height() {
        return AccentButton.COMPACT_HEIGHT + GAP + captionHeight() + 2 * SWATCH_STEP + GAP + AccentButton.HEIGHT;
    }

    private static int captionHeight() {
        return TextScale.lineHeight(Minecraft.getInstance().font) + 1;
    }

    @Override
    public void init(SideTabs.Rect content, Consumer<AbstractWidget> add) {
        if (!open) {
            Label label = binding.start();
            text = label.text();
            colour = label.colour();
            committed = label;
            open = true;
        }
        Font font = Minecraft.getInstance().font;
        EditBox box = new EditBox(font, content.x(), content.y(), content.width(), AccentButton.COMPACT_HEIGHT, name) {
            @Override
            public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
                if (isFocused()
                        && (keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER)) {
                    commit();
                    return true;
                }
                return super.keyPressed(keyCode, scanCode, modifiers);
            }
        };
        box.setMaxLength(maxLength);
        box.setValue(text);
        box.setHint(hint);
        Component tip = help;
        if (tip != null) {
            box.setTooltip(Tooltip.create(tip));
        }
        box.setResponder(this::typed);
        box.setTextColor(Accent.theme().text());
        add.accept(box);
        int swatchY = content.y() + AccentButton.COMPACT_HEIGHT + GAP + captionHeight();
        for (int i = 0; i < DYES.length; i++) {
            DyeColor dye = DYES[i];
            int x = content.x() + (i % PER_ROW) * SWATCH_STEP;
            int y = swatchY + (i / PER_ROW) * SWATCH_STEP;
            add.accept(
                    IconButton
                            .toggle(x, y, Icon.swatch(dye.getTextureDiffuseColor(), SWATCH - 4, SWATCH - 4),
                                    () -> colour == dye,
                                    () -> Component.translatable("color.minecraft." + dye.getName()), () -> pick(dye))
                            .size(SWATCH));
        }
        int buttonsY = swatchY + 2 * SWATCH_STEP + GAP;
        Component extra = extraLabel;
        int half = extra == null ? content.width() : (content.width() - GAP) / 2;
        add.accept(new AccentButton(content.x(), buttonsY, half, AccentButton.HEIGHT,
                Component.translatable(NO_COLOUR_KEY), () -> colour != null, () -> pick(null)));
        if (extra != null) {
            AccentButton button = new AccentButton(content.x() + half + GAP, buttonsY, content.width() - half - GAP,
                    AccentButton.HEIGHT, extra, extraActive, () -> {
                        commit();
                        extraPress.run();
                    });
            Component extraTip = extraTooltip;
            if (extraTip != null) {
                button.setTooltip(Tooltip.create(extraTip));
            }
            add.accept(button);
        }
    }

    @Override
    public void extract(GuiGraphicsExtractor graphics, Font font, SideTabs.Rect content, int mouseX, int mouseY) {
        TextScale.text(graphics, font, Component.translatable(COLOUR_KEY), content.x(),
                content.y() + AccentButton.COMPACT_HEIGHT + GAP, Accent.palette().label(), false);
    }

    @Override
    public void closed() {
        commit();
        open = false;
    }

    private void typed(String value) {
        text = value;
    }

    private void pick(@Nullable DyeColor dye) {
        colour = dye;
        commit();
    }

    /** Hands the label to the binding unless it is the one handed last. */
    private void commit() {
        Label label = new Label(text, colour);
        if (!label.equals(committed)) {
            committed = label;
            binding.change(label);
        }
    }
}
