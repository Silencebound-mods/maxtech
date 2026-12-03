package dev.silencebound.maxtech.lib.logic;

import static dev.silencebound.maxtech.lib.logic.PortType.LIST;
import static dev.silencebound.maxtech.lib.logic.PortType.NUMBER;
import static dev.silencebound.maxtech.lib.logic.PortType.YES_NO;

import dev.silencebound.maxtech.lib.api.logic.LogicList;
import dev.silencebound.maxtech.lib.api.logic.NodeBehaviour;
import dev.silencebound.maxtech.lib.api.logic.NodeContext;
import dev.silencebound.maxtech.lib.api.logic.NodeKey;
import dev.silencebound.maxtech.lib.api.logic.NodeSettingsView;
import dev.silencebound.maxtech.lib.api.logic.PortShape;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.material.Fluid;
import org.jspecify.annotations.Nullable;

/**
 * The list nodes (owner 2026-12-03): Make a list builds one from items and amounts, Top of a list keeps the highest or
 * lowest entries, Filter a list keeps or drops a tag's items, List statistics and Check a list turn a list into numbers
 * and a yes/no. A list holds at most {@link LogicList#MAX_SIZE} entries, fewer when the server says so
 * ({@code logic.listMaxItems}); every node works in place on the engine's lists and allocates nothing per run. Bare
 * ids, saved like the other built-in nodes.
 */
public final class ListNodes {
    private static final long MAX = SettingSpec.MAX_NUMBER;
    /** Most entries Make a list takes; each is an item and an amount (two of the 16 inputs a behaviour has). */
    public static final int MAKE_MAX = 8;
    static final String LIST_NAME = "list";
    static final String ENTRIES = "entries";
    static final String HOW_MANY = "how_many";
    static final String ORDER = "order";
    static final String KEEP = "keep";
    static final String LIMIT = "limit";
    private static final String[] ITEMS = new String[MAKE_MAX];
    private static final String[] AMOUNTS = new String[MAKE_MAX];

    static {
        for (int k = 0; k < MAKE_MAX; k++) {
            ITEMS[k] = "item_" + (k + 1);
            AMOUNTS[k] = "amount_" + (k + 1);
        }
    }

    /**
     * A list of up to {@link #MAKE_MAX} items (or tags), each with an amount from its input, or its setting while
     * unwired. Entries without an item are left out.
     */
    public static final NodeType MAKE_LIST = NodeTypes.registerHosted("make_list", "Make a list", NodeCategory.READ,
            amountInputs(), List.of(Port.output(LIST_NAME, LIST, "List")), makeSettings(), 1, 0, 0, false, List.of(),
            new NodeBehaviour() {
                @Override
                public void evaluate(NodeContext context) {
                    make(context);
                }
            }, NodeHints.NONE.fittingBranches(),
            PortShape.leading(ENTRIES, entries -> Math.clamp(entries, 1, MAKE_MAX), entries -> 1));
    /** The entries with the highest (or lowest) amounts, as many as set; equal amounts keep the list's order. */
    public static final NodeType LIST_TOP = NodeTypes.registerHosted("list_top", "Top of a list", NodeCategory.CHECK,
            List.of(Port.required(LIST_NAME, LIST, "List"), Port.optional(HOW_MANY, NUMBER, "How many")),
            List.of(Port.output(LIST_NAME, LIST, "List")),
            List.of(SettingSpec.number(HOW_MANY, 1, LogicList.MAX_SIZE, 5, "How many"),
                    SettingSpec.choice(ORDER, "Which", "highest", "Highest first", "lowest", "Lowest first")),
            4, 0, false, List.of(), new NodeBehaviour() {
                @Override
                public void evaluate(NodeContext context) {
                    top(context);
                }
            }, NodeHints.NONE.fittingBranches());
    /** The entries whose item is in a tag (or, set to drop, those that are not). */
    public static final NodeType LIST_FILTER = NodeTypes.registerHosted("list_filter", "Filter a list",
            NodeCategory.CHECK, List.of(Port.required(LIST_NAME, LIST, "List")),
            List.of(Port.output(LIST_NAME, LIST, "List")),
            List.of(SettingSpec.tag(NodeTypes.TAG, true, "Tag"),
                    SettingSpec.choice(KEEP, "The tag's items", "keep_tag", "Keep them", "drop_tag", "Drop them")),
            2, 0, false, List.of(), new NodeBehaviour() {
                @Override
                public void evaluate(NodeContext context) {
                    filter(context);
                }
            }, NodeHints.NONE.fittingBranches());
    /** How many entries, their total, lowest, highest and average amount; all 0 for an empty list. */
    public static final NodeType LIST_STATS = NodeTypes.registerHosted("list_stats", "List statistics",
            NodeCategory.CHECK, List.of(Port.required(LIST_NAME, LIST, "List")),
            List.of(Port.output(ENTRIES, NUMBER, "Entries"), Port.output("total", NUMBER, "Total"),
                    Port.output("min", NUMBER, "Lowest"), Port.output("max", NUMBER, "Highest"),
                    Port.output("average", NUMBER, "Average")),
            List.of(), 2, 0, false, List.of(), new NodeBehaviour() {
                @Override
                public void evaluate(NodeContext context) {
                    stats(context);
                }
            }, NodeHints.NONE.fittingBranches());
    /**
     * Whether any (or every) entry's amount is above (or below) a limit; "every" is no for an empty list, so an empty
     * list never passes a check.
     */
    public static final NodeType LIST_CHECK = NodeTypes.registerHosted("list_check", "Check a list", NodeCategory.CHECK,
            List.of(Port.required(LIST_NAME, LIST, "List"), Port.optional(LIMIT, NUMBER, "Limit")),
            List.of(Port.output("result", YES_NO, "Result")),
            List.of(SettingSpec.choice(NodeTypes.MODE, "Mode", "any_above", "Any above", "all_above", "All above",
                    "any_below", "Any below", "all_below", "All below"),
                    SettingSpec.number(LIMIT, -MAX, MAX, 0, "Limit")),
            2, 0, false, List.of(), new NodeBehaviour() {
                @Override
                public void evaluate(NodeContext context) {
                    check(context);
                }
            }, NodeHints.NONE.fittingBranches());

    static {
        NodeTypes.describeHosted(MAKE_LIST, "A list of items, each with an amount.", "a list of {entries} items");
        NodeTypes.describeHosted(LIST_TOP, "Keeps the entries with the highest or lowest amounts.",
                "the top {how_many} of {list}, {order}");
        NodeTypes.describeHosted(LIST_FILTER, "Keeps or drops the entries whose item is in a tag.",
                "{list} filtered by {tag}");
        NodeTypes.describeHosted(LIST_STATS,
                "How many entries a list has, and their total, lowest, highest and average.", "the numbers of {list}");
        NodeTypes.describeHosted(LIST_CHECK, "Whether any or every entry of a list is above or below a limit.",
                "{list}: {mode} {limit}");
    }

    private ListNodes() {
    }

    static void init() {
    }

    private static List<Port> amountInputs() {
        List<Port> ports = new ArrayList<>(MAKE_MAX);
        for (int k = 0; k < MAKE_MAX; k++) {
            ports.add(Port.optional(AMOUNTS[k], NUMBER, "Amount " + (k + 1)));
        }
        return ports;
    }

    private static List<SettingSpec> makeSettings() {
        List<SettingSpec> settings = new ArrayList<>(1 + 2 * MAKE_MAX);
        settings.add(SettingSpec.number(ENTRIES, 1, MAKE_MAX, 3, "Entries"));
        for (int k = 0; k < MAKE_MAX; k++) {
            settings.add(SettingSpec.item(ITEMS[k], false, "Item " + (k + 1)));
            settings.add(SettingSpec.number(AMOUNTS[k], -MAX, MAX, 1, "Amount " + (k + 1)));
        }
        return settings;
    }

    private static void make(NodeContext context) {
        int entries = (int) Math.clamp(context.number(ENTRIES), 1, MAKE_MAX);
        LogicList.Writer out = context.writeList(0);
        for (int k = 0; k < entries; k++) {
            Optional<NodeKey> key = context.key(ITEMS[k]);
            if (key.isPresent()) {
                out.add(key.get(), context.number(AMOUNTS[k]));
            }
        }
    }

    private static void top(NodeContext context) {
        LogicList in = context.list(LIST_NAME);
        int size = in.size();
        int wanted = (int) Math.clamp(context.number(HOW_MANY), 1, LogicList.MAX_SIZE);
        boolean lowest = "lowest".equals(context.text(ORDER));
        LogicList.Writer out = context.writeList(0);
        // A list has at most 64 entries, so one long marks the ones taken; picking the best each time keeps the
        // list's order among equal amounts.
        long taken = 0;
        for (int r = 0; r < wanted && r < size; r++) {
            int best = -1;
            for (int i = 0; i < size; i++) {
                if ((taken >>> i & 1L) != 0) {
                    continue;
                }
                if (best < 0 || (lowest ? in.amount(i) < in.amount(best) : in.amount(i) > in.amount(best))) {
                    best = i;
                }
            }
            taken |= 1L << best;
            if (!out.add(in.key(best), in.amount(best))) {
                return;
            }
        }
    }

    private static void filter(NodeContext context) {
        LogicList in = context.list(LIST_NAME);
        boolean keep = !"drop_tag".equals(context.text(KEEP));
        LogicList.Writer out = context.writeList(0);
        Optional<NodeKey> tag = context.key(NodeTypes.TAG);
        TagCache tags = tagCache(context, tag.isPresent() ? tag.get().id() : null);
        for (int i = 0; i < in.size(); i++) {
            NodeKey key = in.key(i);
            if (tags.contains(key) == keep && !out.add(key, in.amount(i))) {
                return;
            }
        }
    }

    /** The node's tag keys, made once and again only when its tag changes (they are interned, but made per call). */
    private static TagCache tagCache(NodeContext context, @Nullable ResourceLocation id) {
        HostedNode hosted = (HostedNode) context;
        if (hosted.kept() instanceof TagCache cache && cache.matches(id)) {
            return cache;
        }
        TagCache cache = new TagCache(id);
        hosted.keep(cache);
        return cache;
    }

    private static void stats(NodeContext context) {
        LogicList in = context.list(LIST_NAME);
        int size = in.size();
        long total = 0;
        long min = 0;
        long max = 0;
        for (int i = 0; i < size; i++) {
            long amount = in.amount(i);
            // Amounts stay within the logic number range, so 64 of them never overflow a long.
            total += amount;
            min = i == 0 ? amount : Math.min(min, amount);
            max = i == 0 ? amount : Math.max(max, amount);
        }
        context.setNumber(0, size);
        context.setNumber(1, total);
        context.setNumber(2, min);
        context.setNumber(3, max);
        context.setNumber(4, size == 0 ? 0 : total / size);
    }

    private static void check(NodeContext context) {
        LogicList in = context.list(LIST_NAME);
        long limit = context.number(LIMIT);
        String mode = context.text(NodeTypes.MODE);
        boolean every = mode.startsWith("all");
        boolean below = mode.endsWith("below");
        int size = in.size();
        boolean result = every && size > 0;
        for (int i = 0; i < size; i++) {
            long amount = in.amount(i);
            boolean passes = below ? amount < limit : amount > limit;
            if (every && !passes) {
                result = false;
                break;
            }
            if (!every && passes) {
                result = true;
                break;
            }
        }
        context.setYes(0, result);
    }

    /** An item tag and a fluid tag of one id, and whether a list entry is in them. */
    private static final class TagCache {
        private final @Nullable ResourceLocation id;
        private final @Nullable TagKey<Item> items;
        private final @Nullable TagKey<Fluid> fluids;

        TagCache(@Nullable ResourceLocation id) {
            this.id = id;
            this.items = id == null ? null : TagKey.create(Registries.ITEM, id);
            this.fluids = id == null ? null : TagKey.create(Registries.FLUID, id);
        }

        boolean matches(@Nullable ResourceLocation other) {
            return id == null ? other == null : id.equals(other);
        }

        /** Whether {@code key} is in the tag: an item or fluid by its registry entry, a tag when it is the tag. */
        @SuppressWarnings("deprecation") // builtInRegistryHolder: the item's own holder, no lookup or allocation
        boolean contains(NodeKey key) {
            if (id == null || items == null || fluids == null) {
                return false;
            }
            return switch (key.kind()) {
                case ITEM -> BuiltInRegistries.ITEM.get(key.id()).builtInRegistryHolder().is(items);
                case FLUID -> BuiltInRegistries.FLUID.get(key.id()).builtInRegistryHolder().is(fluids);
                case ITEM_TAG, FLUID_TAG -> id.equals(key.id());
                case OTHER -> false;
            };
        }
    }
}
