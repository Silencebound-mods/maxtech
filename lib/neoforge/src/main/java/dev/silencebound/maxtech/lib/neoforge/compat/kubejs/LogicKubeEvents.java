package dev.silencebound.maxtech.lib.neoforge.compat.kubejs;

import dev.latvian.mods.kubejs.event.EventGroup;
import dev.latvian.mods.kubejs.event.EventHandler;
import dev.latvian.mods.kubejs.event.KubeStartupEvent;
import dev.latvian.mods.kubejs.script.ScriptType;
import dev.silencebound.maxtech.lib.logic.ScriptNodeSpec;
import dev.silencebound.maxtech.lib.logic.ScriptNodes;
import java.util.ArrayList;
import java.util.List;

/**
 * The {@code MaxtechLogicEvents} KubeJS event group, owned by Lib because the logic engine and its script node types
 * are Lib's: every logic host (Storage's Logic Controller, or another mod's) runs the node types scripts register here.
 * Lib's group holds {@code registerNodeTypes} (startup): {@code event.create(id)} describes a script node type
 * ({@link ScriptNodeSpec}); each is registered with {@link ScriptNodes}, which puts it into
 * {@link dev.silencebound.maxtech.lib.api.logic.LogicRegistry} with every other node id, after the startup scripts ran.
 * A host adds its own events to {@link #GROUP} (Storage: {@code notice} and {@code ruleRan}), so scripts keep one group
 * name whichever mods are installed.
 */
public final class LogicKubeEvents {
    /** The group; a host adds its handlers to it before KubeJS asks the plugins for their groups. */
    public static final EventGroup GROUP = EventGroup.of("MaxtechLogicEvents");
    static final EventHandler REGISTER_NODE_TYPES = GROUP.startup("registerNodeTypes",
            () -> RegisterNodeTypesEvent.class);
    private static boolean registered;

    private LogicKubeEvents() {
    }

    /**
     * Posts {@code registerNodeTypes} once and registers what the scripts described; a type the registry refuses is
     * reported in the startup log and left out. Later reloads of the startup scripts change nothing (saved graphs name
     * these types). Lib's common setup closes {@link ScriptNodes}, not this: KubeJS runs the startup scripts in its own
     * mod constructor, and mods constructed after it may still register script node types.
     */
    static void registerNodeTypes() {
        if (registered) {
            ScriptType.STARTUP.console
                    .warn("Logic script node types are registered once; restart the game to change them");
            return;
        }
        registered = true;
        RegisterNodeTypesEvent event = new RegisterNodeTypesEvent();
        if (REGISTER_NODE_TYPES.hasListeners()) {
            REGISTER_NODE_TYPES.post(ScriptType.STARTUP, event);
        }
        for (String problem : event.registerAll()) {
            ScriptType.STARTUP.console.error(problem);
        }
    }

    /** {@code MaxtechLogicEvents.registerNodeTypes}: {@code event.create('mypack:my_node')} returns a spec to fill. */
    public static final class RegisterNodeTypesEvent implements KubeStartupEvent {
        private final List<ScriptNodeSpec> specs = new ArrayList<>();

        /** A new script node type {@code id} ({@code namespace:path}); chain its methods to describe it. */
        public ScriptNodeSpec create(String id) {
            ScriptNodeSpec spec = ScriptNodeSpec.of(id);
            specs.add(spec);
            return spec;
        }

        /** Registers every spec; returns a message per spec the registry refused. */
        List<String> registerAll() {
            List<String> problems = new ArrayList<>();
            for (ScriptNodeSpec spec : specs) {
                try {
                    ScriptNodes.register(spec);
                } catch (IllegalArgumentException | IllegalStateException e) {
                    problems.add("Logic script node type not registered: " + e.getMessage());
                }
            }
            return problems;
        }
    }
}
