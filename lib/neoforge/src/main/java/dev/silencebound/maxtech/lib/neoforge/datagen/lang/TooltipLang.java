package dev.silencebound.maxtech.lib.neoforge.datagen.lang;

import dev.silencebound.maxtech.lib.api.text.TooltipBuilder;
import dev.silencebound.maxtech.lib.api.text.TooltipDetail;
import dev.silencebound.maxtech.lib.api.text.TooltipSection;
import java.util.function.BiConsumer;

/** The tooltip builder's own words: group headers, stat and tier lines, previews, comparisons, key names and hints. */
final class TooltipLang {
    private TooltipLang() {
    }

    static void addTo(BiConsumer<String, String> lang) {
        lang.accept(TooltipSection.ABOUT.headerKey(), "About");
        lang.accept(TooltipSection.STATS.headerKey(), "Stats");
        lang.accept(TooltipSection.CONTENTS.headerKey(), "Contents");
        lang.accept(TooltipSection.STATE.headerKey(), "State");
        lang.accept(TooltipSection.HINTS.headerKey(), "Tips");
        lang.accept(TooltipBuilder.STAT_KEY, "%s: %s");
        lang.accept(TooltipBuilder.TIER_KEY, "Tier: %s / %s");
        lang.accept(TooltipBuilder.TIER_LABEL_KEY, "Tier");
        lang.accept(TooltipBuilder.PREVIEW_MORE_KEY, "+%s more");
        lang.accept(TooltipBuilder.METER_KEY, "%s: %s / %s");
        lang.accept(TooltipBuilder.DROP_KEY, "%s %s");
        lang.accept(TooltipBuilder.DROP_CHANCE_KEY, "%s %s (%s)");
        lang.accept(TooltipBuilder.RANGE_KEY, "%s–%s");
        lang.accept(TooltipBuilder.PERCENT_KEY, "%s%%");
        lang.accept(TooltipBuilder.COMPARED_KEY, "Compared with held: %s");
        lang.accept(TooltipDetail.SHIFT.keyNameKey(), "Shift");
        lang.accept(TooltipDetail.SHIFT.hintKey(), "Hold %s for details");
        lang.accept(TooltipDetail.CTRL.keyNameKey(), "Ctrl");
        lang.accept(TooltipDetail.CTRL.hintKey(), "Hold %s for technical numbers");
    }
}
