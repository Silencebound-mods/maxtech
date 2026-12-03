package dev.silencebound.maxtech.lib.logic;

import dev.silencebound.maxtech.lib.api.logic.LogicWatchKind;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/** A logic context over maps for the core's nodes: values by watch, and every core action as a line of text. */
class FakeContext implements LogicContext<String> {
    final Map<String, Long> values = new HashMap<>();
    final List<String> actions = new ArrayList<>();
    int reads;

    /** The key a watch reads under: {@code kind/item/label/name}. */
    static String key(LogicWatchKind kind, String item, String label, String name) {
        return kind + "/" + item + "/" + label + "/" + name;
    }

    static String key(Watch<String> watch) {
        return key(watch.kind(), watch.item().orElse(""), watch.label(), watch.name());
    }

    FakeContext set(LogicWatchKind kind, String item, String label, String name, long value) {
        values.put(key(kind, item, label, name), value);
        return this;
    }

    @Override
    public long read(Watch<String> watch) {
        reads++;
        return values.getOrDefault(key(watch), 0L);
    }

    @Override
    public void redstone(String label, int strength) {
        actions.add("redstone " + label + " " + strength);
    }

    @Override
    public void channel(int channel, int strength) {
        actions.add("channel " + channel + " " + strength);
    }

    @Override
    public void pulseChannel(int channel, int strength, boolean on) {
        actions.add("pulse channel " + channel + " " + strength + (on ? "" : " off"));
    }

    @Override
    public void pulse(String label, int strength, boolean on) {
        actions.add("pulse " + label + " " + strength + (on ? "" : " off"));
    }

    @Override
    public void setVariable(String name, long value, boolean yesNo) {
        actions.add("variable " + name + " " + value + (yesNo ? " yes/no" : ""));
    }

    @Override
    public void runRule(String rule) {
        actions.add("run " + rule);
    }

    @Override
    public void runRule(String rule, @Nullable String item, String itemParam, long amount, String amountParam) {
        if (itemParam.isEmpty() && amountParam.isEmpty()) {
            runRule(rule);
        } else {
            actions.add("run " + rule + " " + itemParam + "=" + item + " " + amountParam + "=" + amount);
        }
    }

    // For each (M7L2 row 18): tags and labelled item lists by name, the run's item limit and the team's checks left.
    final Map<String, List<String>> tags = new HashMap<>();
    final Map<String, List<String>> labelled = new HashMap<>();
    int maxEach = 64;
    long checksLeft = Long.MAX_VALUE;
    long actionPointsLeft = Long.MAX_VALUE;

    /** Reads like {@link #read}, under the same keys. */
    @Override
    public long readEach(LogicWatchKind kind, String item, String label, long number) {
        reads++;
        return values.getOrDefault(key(kind, item, label, ""), 0L);
    }

    @Override
    public void eachItem(String key, List<String> out, int max) {
        List<String> items = tags.get(key);
        if (items == null) {
            if (out.size() < max) {
                out.add(key);
            }
            return;
        }
        for (int i = 0; i < items.size() && out.size() < max; i++) {
            out.add(items.get(i));
        }
    }

    @Override
    public void labelItems(String label, List<String> out, int max) {
        for (String item : labelled.getOrDefault(label, List.of())) {
            if (out.size() < max) {
                out.add(item);
            }
        }
    }

    @Override
    public int maxEachItems() {
        return maxEach;
    }

    @Override
    public long checksLeft() {
        return checksLeft;
    }

    @Override
    public long actionPointsLeft() {
        return actionPointsLeft;
    }

    /** The actions so far, then forgets them. */
    List<String> take() {
        List<String> taken = List.copyOf(actions);
        actions.clear();
        return taken;
    }
}
