package dev.silencebound.maxtech.lib.shim.gametest;

import com.mojang.logging.LogUtils;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.GameTestRegistry;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModLoader;
import net.neoforged.fml.common.EventBusSubscriber;
import org.slf4j.Logger;

/**
 * Port only (1.21.1): runs Lib's 26.1-style GameTests on 1.21.1's framework. On NeoForge 21.1's
 * {@code RegisterGameTestsEvent} it posts 26.1's event ({@link RegisterGameTestsEvent}) and registers
 * {@link #testFunctions()}, which turns every registered test into a {@link TestFunction} whose batch is its
 * environment's id, as in 26.1, where each environment is its own batch. The environment is set up before and torn down
 * after each batch, through 1.21.1's per-batch hooks; those are only filled from
 * {@code @BeforeBatch}/{@code @AfterBatch} annotations, so this class adds to them by reflection.
 * <p>
 * 26.1's GameTest server picks tests with {@code --tests <selector>}; 1.21.1's runs every test of the enabled
 * namespaces. The {@value #SELECTOR} system property (build-logic sets it from {@code -Pgametest}) stands in for
 * {@code --tests}: a comma list of {@code <namespace>[:<glob>]}, where {@code *} matches any run of characters and
 * {@code ?} one; a bare namespace selects all its tests. Nothing else is a wildcard ({@code [} and {@code ]} are
 * literal, as in flaky-tests.py). An entry that matches no test fails the run, so a typo anywhere in the list cannot
 * pass with fewer tests run.
 */
@EventBusSubscriber(modid = "maxtech_lib")
public final class PortGameTests {
    private static final Map<Holder<TestEnvironmentDefinition<?>>, ResourceLocation> ENVIRONMENTS = new IdentityHashMap<>();
    private static final Map<ResourceLocation, Holder<TestEnvironmentDefinition<?>>> ENVIRONMENT_IDS = new HashMap<>();
    private static final Map<ResourceLocation, FunctionGameTestInstance> TESTS = new LinkedHashMap<>();
    private static final Map<String, TestEnvironmentDefinition.Activation<?>> ACTIVE = new HashMap<>();
    /** The system property that selects tests by id, like 26.1's {@code --tests}. */
    static final String SELECTOR = "maxtech_lib.gametestSelector";
    private static final Logger LOGGER = LogUtils.getLogger();
    private static boolean posted;

    private PortGameTests() {
    }

    static Holder<TestEnvironmentDefinition<?>> registerEnvironment(ResourceLocation name,
            TestEnvironmentDefinition<?> definition) {
        if (ENVIRONMENT_IDS.containsKey(name)) {
            throw new IllegalStateException("Duplicate test environment " + name);
        }
        Holder<TestEnvironmentDefinition<?>> holder = Holder.direct(definition);
        ENVIRONMENTS.put(holder, name);
        ENVIRONMENT_IDS.put(name, holder);
        return holder;
    }

    static void registerTest(ResourceLocation name, FunctionGameTestInstance test) {
        if (TESTS.putIfAbsent(name, test) != null) {
            throw new IllegalStateException("Duplicate test " + name);
        }
    }

    @SubscribeEvent
    static void register(net.neoforged.neoforge.event.RegisterGameTestsEvent event) {
        if (!posted) {
            posted = true;
            ModLoader.postEvent(new RegisterGameTestsEvent());
        }
        try {
            event.register(PortGameTests.class.getDeclaredMethod("testFunctions"));
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Called once by 1.21.1's GameTestRegistry. */
    @GameTestGenerator
    public static Collection<TestFunction> testFunctions() {
        List<TestFunction> functions = new ArrayList<>(TESTS.size());
        Map<String, TestEnvironmentDefinition<?>> batches = new LinkedHashMap<>();
        String selector = System.getProperty(SELECTOR, "");
        List<Pattern> selected = selector.isBlank() ? List.of() : patterns(selector);
        TESTS.forEach((id, test) -> {
            if (!selected.isEmpty() && !matches(selected, id.toString())) {
                return;
            }
            TestData<Holder<TestEnvironmentDefinition<?>>> data = test.info();
            ResourceLocation environment = ENVIRONMENTS.get(data.environment());
            String batch = environment != null ? environment.toString() : id.toString();
            batches.putIfAbsent(batch, data.environment().value());
            functions.add(new TestFunction(batch, id.toString(), data.structure().toString(), data.rotation(),
                    data.maxTicks(), data.setupTicks(), data.required(), data.manualOnly(), data.maxAttempts(),
                    data.requiredSuccesses(), data.skyAccess(), test::run));
        });
        Map<String, Consumer<ServerLevel>> before = batchFunctions("BEFORE_BATCH_FUNCTIONS");
        Map<String, Consumer<ServerLevel>> after = batchFunctions("AFTER_BATCH_FUNCTIONS");
        batches.forEach((batch, environment) -> {
            if (before.putIfAbsent(batch, level -> setUp(batch, environment, level)) != null
                    | after.putIfAbsent(batch, level -> tearDown(batch)) != null) {
                throw new IllegalStateException("Batch " + batch + " already has before or after functions");
            }
        });
        if (!selected.isEmpty()) {
            List<String> ids = new ArrayList<>(TESTS.size());
            TESTS.keySet().forEach(id -> ids.add(id.toString()));
            List<String> unmatched = unmatched(selector, ids);
            if (!unmatched.isEmpty()) {
                throw new IllegalStateException("GameTest selector entry '" + unmatched.get(0) + "' of '" + selector
                        + "' matches none of the " + TESTS.size() + " registered tests");
            }
            LOGGER.info("GameTest selector '{}' picked {} of {} tests", selector, functions.size(), TESTS.size());
        }
        return functions;
    }

    /** The comma-separated entries, trimmed, blanks dropped; an entry without a colon is a whole namespace. */
    static List<String> entries(String selector) {
        List<String> entries = new ArrayList<>();
        for (String entry : selector.split(",")) {
            String glob = entry.trim();
            if (!glob.isEmpty()) {
                entries.add(glob.indexOf(':') < 0 ? glob + ":*" : glob);
            }
        }
        return entries;
    }

    /**
     * One pattern per entry. Only {@code *} and {@code ?} are wildcards; every other character, {@code [} and {@code ]}
     * included, matches itself (flaky-tests.py reads the selector the same way).
     */
    static List<Pattern> patterns(String selector) {
        List<Pattern> patterns = new ArrayList<>();
        for (String glob : entries(selector)) {
            StringBuilder regex = new StringBuilder();
            int literal = 0;
            for (int i = 0; i < glob.length(); i++) {
                char c = glob.charAt(i);
                if (c == '*' || c == '?') {
                    regex.append(Pattern.quote(glob.substring(literal, i))).append(c == '*' ? ".*" : ".");
                    literal = i + 1;
                }
            }
            regex.append(Pattern.quote(glob.substring(literal)));
            patterns.add(Pattern.compile(regex.toString()));
        }
        return patterns;
    }

    /** The entries of the selector (a bare namespace as {@code ns:*}) that match none of the ids. */
    static List<String> unmatched(String selector, Collection<String> ids) {
        List<String> unmatched = new ArrayList<>();
        List<Pattern> patterns = patterns(selector);
        List<String> entries = entries(selector);
        for (int i = 0; i < patterns.size(); i++) {
            boolean found = false;
            for (String id : ids) {
                if (patterns.get(i).matcher(id).matches()) {
                    found = true;
                    break;
                }
            }
            if (!found) {
                unmatched.add(entries.get(i));
            }
        }
        return unmatched;
    }

    static boolean matches(List<Pattern> patterns, String id) {
        for (Pattern pattern : patterns) {
            if (pattern.matcher(id).matches()) {
                return true;
            }
        }
        return false;
    }

    private static void setUp(String batch, TestEnvironmentDefinition<?> environment, ServerLevel level) {
        TestEnvironmentDefinition.Activation<?> previous = ACTIVE.put(batch,
                TestEnvironmentDefinition.activate(environment, level));
        if (previous != null) {
            previous.teardown();
        }
    }

    private static void tearDown(String batch) {
        TestEnvironmentDefinition.Activation<?> activation = ACTIVE.remove(batch);
        if (activation != null) {
            activation.teardown();
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Consumer<ServerLevel>> batchFunctions(String field) {
        try {
            Field f = GameTestRegistry.class.getDeclaredField(field);
            f.setAccessible(true);
            return (Map<String, Consumer<ServerLevel>>) f.get(null);
        } catch (ReflectiveOperationException | RuntimeException e) {
            throw new IllegalStateException("Can't reach GameTestRegistry." + field + " for test environments", e);
        }
    }
}
