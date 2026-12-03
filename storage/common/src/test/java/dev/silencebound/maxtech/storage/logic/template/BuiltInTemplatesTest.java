package dev.silencebound.maxtech.storage.logic.template;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import dev.silencebound.maxtech.lib.logic.CompileResult;
import dev.silencebound.maxtech.lib.logic.LogicCompiler;
import dev.silencebound.maxtech.lib.logic.LogicGraph;
import dev.silencebound.maxtech.lib.logic.LogicLang;
import dev.silencebound.maxtech.lib.logic.NodeTypes;
import dev.silencebound.maxtech.lib.logic.Parameters;
import dev.silencebound.maxtech.lib.logic.RuleCard;
import dev.silencebound.maxtech.lib.logic.RuleCards;
import dev.silencebound.maxtech.lib.logic.template.LogicTemplate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.junit.jupiter.api.Test;

/** Storage's shipped rule templates: they load, compile and read on their cards as the showcase expects. */
class BuiltInTemplatesTest {
    private static final Codec<LogicTemplate<String>> CODEC = LogicTemplate.codec(LogicGraph.codec(Codec.STRING));
    private static final Map<String, String> ENGLISH = LogicLang.english();
    private static final RuleCards.Lang LANG = key -> ENGLISH.getOrDefault(key, key);

    private static LogicGraph<String> graph(String path) {
        return Objects.requireNonNull(BuiltInTemplates.all(id -> id).get(path), path).graph();
    }

    /** The card's lines as the screen shows them: keyword, indent, text. */
    private static List<String> text(RuleCard card) {
        List<String> out = new ArrayList<>();
        if (card.custom()) {
            out.add(String.format(ENGLISH.get(RuleCards.CUSTOM), card.nodes()));
        }
        for (int i = 0; i < card.lines().size(); i++) {
            RuleCard.Line line = card.lines().get(i);
            String key = card.keywordKey(i);
            String word = key.isEmpty() ? (line.depth() > 0 ? "·" : "") : ENGLISH.get(key);
            out.add((word + " " + "  ".repeat(line.depth()) + line.text()).strip());
        }
        return out;
    }

    /** Every built-in template survives the file codec, fits the limits and compiles without errors. */
    @Test
    void builtInTemplatesAreValid() {
        Map<String, LogicTemplate<String>> all = BuiltInTemplates.all(item -> item);
        assertTrue(all.size() >= 6, "six to eight templates: " + all.size());
        for (Map.Entry<String, LogicTemplate<String>> entry : all.entrySet()) {
            LogicTemplate<String> template = entry.getValue();
            JsonElement json = CODEC.encodeStart(JsonOps.INSTANCE, template).getOrThrow();
            assertEquals(template, CODEC.parse(JsonOps.INSTANCE, json).getOrThrow(), entry.getKey());
            assertTrue(BuiltInTemplates.CATEGORIES.containsKey(template.category()), entry.getKey());
            assertTrue(template.icon().isPresent(), entry.getKey());
            CompileResult<String> result = LogicCompiler.compile(template.graph(), NodeTypes.all().size());
            assertTrue(result.errors().isEmpty(), entry.getKey() + ": " + result.errors());
        }
    }

    @Test
    void keepItemAboveHasParameters() {
        LogicGraph<String> shipped = graph("keep_item_above");
        assertTrue(Parameters.any(shipped));
        assertEquals(BuiltInTemplates.keepAbove("minecraft:stick"), shipped);
    }

    @Test
    void keepEveryOreStockedReadsAsACard() {
        LogicGraph<String> template = graph("keep_every_ore_stocked");
        RuleCard card = RuleCards.build(template, LANG, item -> item);
        assertFalse(card.custom(), text(card).toString());
        assertEquals(List.of("WHEN every 30 seconds", "FOR EACH item in #c:ores", "IF its count is below 1,000",
                "THEN craft 64 of it"), text(card));
    }

    @Test
    void feedFurnaceArrayReadsAsPoolSends() {
        LogicGraph<String> graph = graph("feed_furnace_array");
        CompileResult<String> result = LogicCompiler.compile(graph, 64);
        assertFalse(result.paused(), result.errors()::toString);
        List<String> lines = text(RuleCards.build(graph, LANG, item -> item));
        assertTrue(lines.stream().anyMatch(line -> line.contains(
                "send 8 minecraft:raw_iron to the idle members of furnaces (first idle), idle while state.lit")),
                lines::toString);
        assertTrue(lines.stream().anyMatch(line -> line.contains("(spread evenly)")), lines::toString);
    }

    @Test
    void batchProcessReadsAsSteps() {
        LogicGraph<String> graph = graph("batch_process");
        assertFalse(LogicCompiler.compile(graph, 64).paused());
        RuleCard card = RuleCards.build(graph, LANG, item -> item);
        assertFalse(card.custom(), text(card).toString());
        assertEquals(List.of("LET \"batch\": the count of minecraft:cobblestone in batch",
                "STEPS Step sequence: 3 steps in turn", "1. fill: go on when \"batch\" is above 63",
                "·   while here: switch inlet on", "2. wait: go on after 30 s",
                "3. empty: go on when \"batch\" is below 1", "·   while here: switch outlet on",
                "·   on entering: notify \"Batch ready, emptying it\""), text(card));
    }
}
