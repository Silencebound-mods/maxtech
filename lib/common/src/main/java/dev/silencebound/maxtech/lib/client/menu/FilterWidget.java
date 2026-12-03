package dev.silencebound.maxtech.lib.client.menu;

import dev.silencebound.maxtech.lib.api.client.gui.Accent;
import dev.silencebound.maxtech.lib.api.filter.SlotFilter;
import dev.silencebound.maxtech.lib.api.menu.FilterValue;
import dev.silencebound.maxtech.lib.api.menu.Layout;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.style.AccentTheme;
import dev.silencebound.maxtech.lib.menu.DefinedMenu;
import dev.silencebound.maxtech.lib.shim.client.gui.ExtractWidget;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import dev.silencebound.maxtech.lib.shim.client.gui.input.MouseButtonEvent;
import dev.silencebound.maxtech.lib.shim.client.gui.input.MouseButtonInfo;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The cells of a {@link Layout.Filter} node: its ghost slots, then its tag slots, each in a slot frame (the toggles
 * below them are buttons of their own). A ghost slot shows its item, or a {@code ?} for one whose item no longer loads;
 * a tag slot shows the tag's items in turn, a second each, under a {@code #} mark. Clicks send the edit the server
 * checks (see {@code MenuDefinition.Builder.filter}); the tooltip names the item or tag and how to change it. Client
 * thread.
 */
final class FilterWidget extends ExtractWidget {
    /** How long a tag slot shows each of its items. */
    private static final long TAG_ITEM_MILLIS = 1000;
    private static final int HOVER = 0x80FFFFFF;

    private final Layout.Filter node;
    private final FilterValue value;
    private final DefinedMenu<?> menu;
    private final AccentTheme theme;
    /** The items of each tag shown so far; tags do not change while a screen is open. */
    private final Map<ResourceLocation, List<ItemStack>> tagItems = new HashMap<>();

    FilterWidget(int x, int y, Layout.Filter node, DefinedMenu<?> menu, AccentTheme theme) {
        super(x, y, node.width(), node.buttonsY() - Layout.SMALL_GAP, Component.translatable(FilterTexts.NAME_KEY));
        this.node = node;
        this.value = node.value();
        this.menu = menu;
        this.theme = theme;
    }

    /** The filter the widget edits. */
    FilterValue value() {
        return value;
    }

    private SlotFilter<ItemKey> filter() {
        return menu.values().filter(value);
    }

    /** The screen area of ghost slot {@code slot}'s item, for recipe viewers' drags: x, y, width, height. */
    int[] slotArea(int slot) {
        return new int[]{getX() + node.slotX(slot) + 1, getY() + node.slotY(slot) + 1, 16, 16};
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        Font font = Minecraft.getInstance().font;
        SlotFilter<ItemKey> filter = filter();
        Hit hit = hit(mouseX, mouseY);
        for (int s = 0; s < value.slots(); s++) {
            int ix = getX() + node.slotX(s) + 1;
            int iy = getY() + node.slotY(s) + 1;
            Accent.slot(graphics, ix, iy);
            Optional<ItemKey> key = filter.key(s);
            if (key.isPresent()) {
                graphics.fakeItem(key.get().toStack(1), ix, iy);
            } else if (filter.isUnknown(s)) {
                graphics.text(font, "?", ix + 5, iy + 4, Accent.theme(theme).text(), true);
            }
            if (hit != null && !hit.tag() && hit.index() == s) {
                graphics.fill(ix, iy, ix + 16, iy + 16, HOVER);
            }
        }
        for (int t = 0; t < value.tags(); t++) {
            int ix = getX() + node.tagX(t) + 1;
            int iy = getY() + node.tagY(t) + 1;
            Accent.slot(graphics, ix, iy);
            Optional<ResourceLocation> tag = filter.tag(t);
            if (tag.isPresent()) {
                List<ItemStack> items = items(tag.get());
                if (!items.isEmpty()) {
                    graphics.fakeItem(items.get((int) (System.currentTimeMillis() / TAG_ITEM_MILLIS % items.size())),
                            ix, iy);
                }
            }
            graphics.text(font, "#", ix + 1, iy,
                    tag.isPresent() ? Accent.theme(theme).heading() : Accent.palette().label(), true);
            if (hit != null && hit.tag() && hit.index() == t) {
                graphics.fill(ix, iy, ix + 16, iy + 16, HOVER);
            }
        }
        if (hit != null) {
            graphics.setComponentTooltipForNextFrame(font, tooltip(filter, hit), mouseX, mouseY);
        }
    }

    private List<ItemStack> items(ResourceLocation tag) {
        return tagItems.computeIfAbsent(tag, id -> {
            List<ItemStack> out = new ArrayList<>();
            for (Holder<Item> item : BuiltInRegistries.ITEM.getTagOrEmpty(TagKey.create(Registries.ITEM, id))) {
                out.add(new ItemStack(item));
            }
            return List.copyOf(out);
        });
    }

    private List<Component> tooltip(SlotFilter<ItemKey> filter, Hit hit) {
        List<Component> lines = new ArrayList<>();
        if (hit.tag()) {
            Optional<ResourceLocation> tag = filter.tag(hit.index());
            lines.add(tag.<Component>map(id -> Component.translatable(FilterTexts.TAG_NAME_KEY, id.toString()))
                    .orElseGet(() -> Component.translatable(FilterTexts.TAG_KEY)));
            lines.add(Component.translatable(FilterTexts.TAG_HINT_KEY));
            return lines;
        }
        Optional<ItemKey> key = filter.key(hit.index());
        if (key.isPresent()) {
            lines.addAll(Screen.getTooltipFromItem(Minecraft.getInstance(), key.get().toStack(1)));
        } else {
            lines.add(Component
                    .translatable(filter.isUnknown(hit.index()) ? FilterTexts.UNKNOWN_KEY : FilterTexts.SLOT_KEY));
        }
        lines.add(Component.translatable(FilterTexts.SLOT_HINT_KEY));
        return lines;
    }

    /** The cell under the mouse: a ghost slot or a tag slot by index; null for none. */
    private @Nullable Hit hit(double mouseX, double mouseY) {
        double rx = mouseX - getX();
        double ry = mouseY - getY();
        if (rx < 0 || ry < 0) {
            return null;
        }
        for (int s = 0; s < value.slots(); s++) {
            if (inCell(rx, ry, node.slotX(s), node.slotY(s))) {
                return new Hit(false, s);
            }
        }
        for (int t = 0; t < value.tags(); t++) {
            if (inCell(rx, ry, node.tagX(t), node.tagY(t))) {
                return new Hit(true, t);
            }
        }
        return null;
    }

    private static boolean inCell(double rx, double ry, int cellX, int cellY) {
        return rx >= cellX && rx < cellX + Layout.SLOT && ry >= cellY && ry < cellY + Layout.SLOT;
    }

    @Override
    protected boolean isValidClickButton(MouseButtonInfo info) {
        return info.button() == 0 || info.button() == 1;
    }

    @Override
    public void playDownSound(SoundManager sounds) {
        // Played when a click sends an edit; a click between cells makes no sound.
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean doubleClick) {
        Minecraft minecraft = Minecraft.getInstance();
        Hit hit = hit(event.x(), event.y());
        if (hit == null || minecraft.gameMode == null) {
            return;
        }
        boolean right = event.button() == 1;
        ItemStack carried = menu.getCarried();
        int id = hit.tag()
                ? menu.filterTagClick(value, hit.index(), right, carried)
                : menu.filterSlotClick(value, hit.index(), right, carried);
        if (id >= 0) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
            playButtonClickSound(minecraft.getSoundManager());
        }
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, getMessage());
    }

    /** A cell: a tag slot or a ghost slot, by index. */
    private record Hit(boolean tag, int index) {
    }
}
