package dev.silencebound.maxtech.lib.api.logic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/**
 * The pieces a host builds on ({@link LogicServiceMap}, {@link ActionBatch}) and a behaviour that reads keys, labels
 * and wiring and asks for an action through a host's {@link NodeContext}.
 */
class LogicHostPartsTest {
    /** A service a test host offers: where sent items land. */
    static final class Mailbox {
        final List<String> sent = new ArrayList<>();
    }

    /** An action a behaviour asks for. */
    record Send(ResourceLocation item, String to) implements NodeAction {
        @Override
        public void perform(LogicServices host) {
            host.service(Mailbox.class).ifPresent(box -> box.sent.add(item + " to " + to));
        }
    }

    record Key(Kind kind, ResourceLocation id) implements NodeKey {
    }

    @Test
    void serviceHitsAreTheSameOptional() {
        Mailbox box = new Mailbox();
        LogicServiceMap services = new LogicServiceMap().put(Mailbox.class, box);
        Optional<Mailbox> first = services.service(Mailbox.class);
        assertSame(box, first.orElseThrow());
        assertSame(first, services.service(Mailbox.class));
        assertTrue(services.service(String.class).isEmpty());
        assertSame(Optional.empty(), services.service(String.class));
    }

    @Test
    void aBatchKeepsEqualActionsOnceInOrder() {
        ActionBatch batch = new ActionBatch();
        ResourceLocation stone = ResourceLocation.withDefaultNamespace("stone");
        assertTrue(batch.add(new Send(stone, "a")));
        assertTrue(batch.add(new Send(stone, "b")));
        assertFalse(batch.add(new Send(stone, "a")), "asked twice, done once");
        assertEquals(2, batch.size());
        Mailbox box = new Mailbox();
        List<NodeAction> failed = new ArrayList<>();
        batch.add(host -> {
            throw new IllegalStateException("broken");
        });
        batch.add(new Send(stone, "c"));
        batch.performAll(new LogicServiceMap().put(Mailbox.class, box), (action, e) -> failed.add(action));
        assertEquals(List.of("minecraft:stone to a", "minecraft:stone to b", "minecraft:stone to c"), box.sent);
        assertEquals(1, failed.size(), "a failing action stops only itself");
        assertEquals(0, batch.size(), "performing empties the batch");
        batch.add(new Send(stone, "d"));
        batch.clear();
        batch.performAll(new LogicServiceMap().put(Mailbox.class, box), (action, e) -> failed.add(action));
        assertEquals(3, box.sent.size(), "a cleared batch does nothing");
    }

    @Test
    void aBehaviourReadsKeysLabelsAndWiringAndAsksForActions() {
        LogicNodeType type = LogicNodeType.builder("mymod", "mymod:send").requiredInput("do", LogicPortType.EVENT)
                .input("item", LogicPortType.ITEM).input("to", LogicPortType.LABEL).output("sent", LogicPortType.EVENT)
                .actionPoints(1).behaviour(context -> {
                    if (!context.fired("do") || !context.isWired("item")) {
                        return;
                    }
                    Optional<NodeKey> key = context.key("item");
                    if (key.isPresent() && key.get().kind() == NodeKey.Kind.ITEM
                            && context.act(new Send(key.get().id(), context.label("to")))) {
                        context.fire("sent");
                    }
                }).build();
        Key stone = new Key(NodeKey.Kind.ITEM, ResourceLocation.withDefaultNamespace("stone"));
        TestContext context = new TestContext(type, Map.of("do", 1L), Map.of("item", Optional.of(stone)),
                Map.of("to", "furnaces"));
        type.behaviour().orElseThrow().evaluate(context);
        assertEquals(List.of("sent"), context.fired);
        assertEquals(1, context.batch.size());
        Mailbox box = new Mailbox();
        context.batch.performAll(new LogicServiceMap().put(Mailbox.class, box), (action, e) -> {
        });
        assertEquals(List.of("minecraft:stone to furnaces"), box.sent);

        TestContext unwired = new TestContext(type, Map.of("do", 1L), Map.of(), Map.of());
        type.behaviour().orElseThrow().evaluate(unwired);
        assertEquals(0, unwired.batch.size(), "nothing asked without a wired item");

        LogicNodeType silent = LogicNodeType.builder("mymod", "mymod:silent").behaviour(c -> c.act(host -> {
        })).build();
        assertThrows(IllegalArgumentException.class,
                () -> silent.behaviour().orElseThrow().evaluate(new TestContext(silent, Map.of(), Map.of(), Map.of())));
    }

    /** The smallest host context: wired inputs are those given values; actions go into a batch. */
    private static final class TestContext implements NodeContext {
        private final LogicNodeType type;
        private final Map<String, Long> wired;
        private final Map<String, Optional<NodeKey>> keys;
        private final Map<String, String> labels;
        final ActionBatch batch = new ActionBatch();
        final List<String> fired = new ArrayList<>();

        TestContext(LogicNodeType type, Map<String, Long> wired, Map<String, Optional<NodeKey>> keys,
                Map<String, String> labels) {
            this.type = type;
            this.wired = wired;
            this.keys = keys;
            this.labels = labels;
        }

        @Override
        public <T> Optional<T> service(Class<T> serviceType) {
            return Optional.empty();
        }

        @Override
        public LogicNodeType type() {
            return type;
        }

        @Override
        public long gameTime() {
            return 0;
        }

        @Override
        public boolean isWired(String name) {
            return wired.containsKey(name) || keys.containsKey(name) || labels.containsKey(name);
        }

        @Override
        public long number(String name) {
            return wired.getOrDefault(name, 0L);
        }

        @Override
        public boolean yes(String name) {
            return number(name) != 0;
        }

        @Override
        public boolean fired(String name) {
            return number(name) != 0;
        }

        @Override
        public String text(String name) {
            return "";
        }

        @Override
        public LogicList list(String name) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void setText(String name, CharSequence text) {
        }

        @Override
        public void setText(int output, CharSequence text) {
        }

        @Override
        public LogicList.Writer writeList(String name) {
            throw new UnsupportedOperationException();
        }

        @Override
        public LogicList.Writer writeList(int output) {
            throw new UnsupportedOperationException();
        }

        @Override
        public int listLimit() {
            return LogicList.MAX_SIZE;
        }

        @Override
        public Optional<NodeKey> key(String name) {
            return keys.getOrDefault(name, Optional.empty());
        }

        @Override
        public String label(String name) {
            return labels.getOrDefault(name, "");
        }

        @Override
        public void setNumber(String name, long value) {
        }

        @Override
        public void setYes(String name, boolean value) {
        }

        @Override
        public void fire(String name) {
            fired.add(name);
        }

        @Override
        public long memory(int slot) {
            return 0;
        }

        @Override
        public void setMemory(int slot, long value) {
        }

        @Override
        public boolean isSet(String name) {
            return false;
        }

        @Override
        public Object prepared() {
            return NodeBehaviour.NOTHING_PREPARED;
        }

        @Override
        public boolean isUsed(String name) {
            return true;
        }

        @Override
        public void setNumber(int output, long value) {
        }

        @Override
        public void setYes(int output, boolean value) {
        }

        @Override
        public void fire(int output) {
            fire(type.outputs().get(output).name());
        }

        @Override
        public boolean isUsed(int output) {
            return true;
        }

        @Override
        public long watched(int watch) {
            return 0;
        }

        @Override
        public boolean signalled(int watch) {
            return false;
        }

        @Override
        public long signalAmount(int watch) {
            return 0;
        }

        @Override
        public String signalText(int watch) {
            return "";
        }

        @Override
        public boolean passSignalItem(int watch, String output) {
            return false;
        }

        @Override
        public void explain(String reasonKey, long a, long b, String text) {
        }

        @Override
        public boolean act(NodeAction action) {
            if (type.actionPoints() == 0) {
                throw new IllegalArgumentException(type.id() + " does not act");
            }
            batch.add(action);
            return true;
        }
    }
}
