package dev.silencebound.maxtech.lib.logic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.lib.api.logic.LogicNodeType;
import dev.silencebound.maxtech.lib.api.logic.LogicRegistry;
import dev.silencebound.maxtech.lib.api.logic.NodeContext;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * A node sees only the host's read services ({@link LogicContext#readService}) while the rule evaluates; the host's
 * acting services ({@link LogicContext#service}) reach only the actions it carries out after the run, so a node never
 * acts past {@link NodeContext#act} and the host's checks.
 */
class NodeServicesTest {
    /** A service that changes things, offered only to actions. */
    static final class Acting {
    }

    /** A lookup that changes nothing, offered to nodes too. */
    static final class Lookup {
    }

    /** What the node and its action last found. */
    private static boolean nodeSawActing;
    private static boolean nodeSawLookup;
    private static boolean actionSawActing;
    private static int actionRuns;

    private static final NodeType ASKING = register();

    private static NodeType register() {
        NodeTypes.init();
        String id = "testmod:asking";
        if (LogicRegistry.node(id).isEmpty()) {
            LogicRegistry.register(LogicNodeType.builder("testmod", id).actionPoints(1).behaviour(context -> {
                nodeSawActing = context.service(Acting.class).isPresent();
                nodeSawLookup = context.service(Lookup.class).isPresent();
                context.act(host -> {
                    actionSawActing = host.service(Acting.class).isPresent();
                    actionRuns++;
                });
            }).build());
        }
        return NodeTypes.byId(id).orElseThrow();
    }

    /** Offers both services to actions and only the lookup to nodes, as a host should. */
    private static final class Host extends FakeContext {
        private final Optional<Acting> acting = Optional.of(new Acting());
        private final Optional<Lookup> lookup = Optional.of(new Lookup());

        @Override
        @SuppressWarnings("unchecked") // each Optional holds an instance of the type it is handed out for
        public <T> Optional<T> service(Class<T> type) {
            if (type == Acting.class) {
                return (Optional<T>) acting;
            }
            return type == Lookup.class ? (Optional<T>) lookup : Optional.empty();
        }

        @Override
        @SuppressWarnings("unchecked") // the Optional holds a Lookup, the type asked
        public <T> Optional<T> readService(Class<T> type) {
            return type == Lookup.class ? (Optional<T>) lookup : Optional.empty();
        }
    }

    @Test
    void aNodeGetsOnlyReadServicesAndItsActionTheActingOnes() {
        CompiledGraph<String> graph = new TestGraph().node(1, ASKING).compiled();
        nodeSawActing = true;
        nodeSawLookup = false;
        actionSawActing = false;
        actionRuns = 0;
        new LogicEvaluator<>(graph).run(new Host(), 0);
        assertFalse(nodeSawActing, "a node never gets an acting service");
        assertTrue(nodeSawLookup, "a node gets the host's read services");
        assertEquals(1, actionRuns, "the action ran after the run");
        assertTrue(actionSawActing, "the action gets the host's acting services");
    }
}
