package dev.silencebound.maxtech.storage.display.template;

import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.network.ResourcePicks;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.text.RichText;
import dev.silencebound.maxtech.storage.config.StorageServerConfig;
import dev.silencebound.maxtech.storage.display.DisplayMode;
import dev.silencebound.maxtech.storage.display.DisplaySettings;
import dev.silencebound.maxtech.storage.display.DisplaySourceKind;
import dev.silencebound.maxtech.storage.display.DisplayText;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * Storage's use of {@link DisplayTemplate}: parsing with the configured limits and the item registry (the same on the
 * server, which refuses a bad save, and in the editor, which shows why), and the template equivalent to what a preset's
 * settings show, which "Edit as text" starts from.
 */
public final class Templates {
    /** The item a generated template counts when the settings name none. */
    private static final String EXAMPLE_ITEM = "minecraft:iron_ingot";

    /** The words a generated template uses, in the player's language (the client's lang). */
    public interface Words {
        /** The text of lang key {@code key}. */
        String text(String key);

        /** The name of the item with id {@code id}. */
        String item(String id);
    }

    private Templates() {
    }

    /** {@code text} parsed with the config's limits and the item registry. */
    public static DisplayTemplate parse(String text) {
        return DisplayTemplate.parse(text, StorageServerConfig.DISPLAY_TEMPLATE_LINES.getAsInt(),
                StorageServerConfig.DISPLAY_TEMPLATE_PLACEHOLDERS.getAsInt(), Templates::isKnown);
    }

    /** {@code text} parsed as a layout script ({@link LayoutScript}) with the config's limits and the item registry. */
    public static LayoutScript parseScript(String text) {
        return LayoutScript.parse(text, StorageServerConfig.DISPLAY_TEMPLATE_LINES.getAsInt(),
                StorageServerConfig.DISPLAY_TEMPLATE_PLACEHOLDERS.getAsInt(), Templates::isKnown);
    }

    /** The placeholders {@code text} reads, as a template or as a script, in slot order. */
    public static List<DisplayTemplate.Slot> slots(String text) {
        return LayoutScript.isScript(text) ? parseScript(text).slots() : parse(text).slots();
    }

    /** The first problem of {@code text} as a template or script, or null when it may be saved. */
    public static DisplayTemplate.@Nullable Problem firstProblem(String text) {
        List<DisplayTemplate.Problem> problems = LayoutScript.isScript(text)
                ? parseScript(text).problems()
                : parse(text).problems();
        return problems.isEmpty() ? null : problems.getFirst();
    }

    /** Whether {@code id} is an item other than air. */
    public static boolean isItem(String id) {
        return item(id) != null;
    }

    /**
     * Whether {@code id} names something a template may count or show: an item, or a resource of another stored kind
     * ({@code mekanism:hydrogen}). Allocates; for parsing only.
     */
    public static boolean isKnown(String id) {
        return key(id) != null;
    }

    /** The item with id {@code id}, or null for none (or air). */
    public static @Nullable Item item(String id) {
        ResourceLocation parsed = ResourceLocation.tryParse(id);
        if (parsed == null || !BuiltInRegistries.ITEM.containsKey(parsed)) {
            return null;
        }
        Item item = BuiltInRegistries.ITEM.get(parsed);
        return Items.AIR.equals(item) ? null : item;
    }

    /**
     * The key named by {@code id}: an item's, else the resource of another kind with that id
     * ({@code mekanism:hydrogen}); null when nothing has it. Allocates; for parsing, never per frame or tick.
     */
    public static @Nullable StoredKey<?> key(String id) {
        Item item = item(id);
        if (item != null) {
            return StorageKeys.of(ItemKey.of(item));
        }
        ResourceLocation parsed = ResourceLocation.tryParse(id);
        return parsed == null ? null : ResourcePicks.otherById(parsed).orElse(null);
    }

    /**
     * The template that shows what {@code settings} show, as near as placeholders get: a title and the values of the
     * source; a source without placeholders gets its title only. {@code sourceName} is the source's name.
     */
    public static String of(DisplaySettings settings, String sourceName, Words words) {
        String title = "{cyan}{bold}" + DisplayTemplate.escape(sourceName) + "{/}{/}";
        return switch (settings.source()) {
            case ITEM_COUNT, TAG_COUNT -> count(settings, words);
            case POWER_STORED, POWER_IN,
                    POWER_OUT ->
                title + "\n" + words.text(TemplateTexts.STORED) + "{right}{power stored} MU\n"
                        + words.text(TemplateTexts.IN) + "{right}{power in} MU/t\n" + words.text(TemplateTexts.OUT)
                        + "{right}{power out} MU/t";
            case BYTES_USED, BYTES_FREE,
                    STORAGE_KINDS ->
                title + "\n" + words.text(TemplateTexts.USED) + "{right}{bytes used} B\n"
                        + words.text(TemplateTexts.FREE) + "{right}{bytes free} B\n{dim}"
                        + words.text(TemplateTexts.FULL) + "{right}{bytes percent}%{/}";
            case ALARMS -> title + "{right}{alarms count}";
            case CRAFTING_STATUS -> title + "\n" + words.text(TemplateTexts.RUNNING) + "{right}{jobs running}";
            case TOP_ITEMS -> {
                StringBuilder out = new StringBuilder(title);
                for (int rank = 1; rank <= 5; rank++) {
                    out.append("\n{dim}").append(rank).append(".{/} {top ").append(rank).append('}');
                }
                yield out.toString();
            }
            case TEXT -> settings.text().isBlank() ? title : fromText(settings.text());
            default -> title;
        };
    }

    private static String count(DisplaySettings settings, Words words) {
        String target;
        String name;
        Optional<StoredKey<?>> key = settings.item();
        if (settings.source() == DisplaySourceKind.TAG_COUNT && settings.tag().isPresent()) {
            target = "#" + settings.tag().get().location();
            name = target;
        } else if (key.isPresent() && key.get().key() instanceof ItemKey item) {
            target = BuiltInRegistries.ITEM.getKey(item.item()).toString();
            name = words.item(target);
        } else {
            target = EXAMPLE_ITEM;
            name = words.item(target);
        }
        String window = Math.max(10, settings.windowSeconds()) + "s";
        StringBuilder out = new StringBuilder("{cyan}{bold}").append(DisplayTemplate.escape(name)).append("{/}{/}\n");
        out.append("{count ").append(target).append('}');
        long goal = settings.style().target();
        if (goal > 0 && settings.mode().usesTarget() && settings.mode() != DisplayMode.ETA) {
            out.append(" / ").append(goal);
        }
        out.append("\n{dim}{rate ").append(target).append(' ').append(window).append("}/min{/}");
        return out.toString();
    }

    /**
     * A text sign's markup as a template: its words, line by line, with right-aligned lines after {@code {right}} and
     * its counts as count placeholders; colours, icons and sensor values have no template form yet and are left out.
     */
    static String fromText(String markup) {
        StringBuilder out = new StringBuilder();
        List<RichText.Line> lines = DisplayText.parse(markup).lines();
        for (int l = 0; l < lines.size(); l++) {
            RichText.Line line = lines.get(l);
            if (l > 0) {
                out.append('\n');
            }
            if (line.align() == RichText.Align.RIGHT) {
                out.append("{right}");
            }
            for (RichText.Run run : line.runs()) {
                if (run instanceof RichText.Text text) {
                    out.append(DisplayTemplate.escape(text.text()));
                } else if (run instanceof RichText.Value value && value.name().equals(DisplayText.COUNT)) {
                    out.append("{count ").append(value.argument().trim()).append('}');
                }
            }
        }
        return out.toString();
    }
}
