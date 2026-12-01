package dev.silencebound.maxtech.storage.terminal.client;

import dev.silencebound.maxtech.storage.MaxtechStorage;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * The tabs of the terminal screen (see {@link TerminalTab}). Other areas add theirs here instead of editing the
 * terminal screen. Register during client setup; client only.
 */
public final class TerminalTabs {
    private static final List<TerminalTab> TABS = new CopyOnWriteArrayList<>();
    /** Tabs listed only on terminals they are visible for ({@link #registerOwn}). */
    private static final Set<ResourceLocation> OWN = ConcurrentHashMap.newKeySet();

    /** Storage's own groups: crafting (jobs, orders, patterns), network (log, history), automation (stock, export). */
    public static final ResourceLocation CRAFTING = MaxtechStorage.id("group_crafting");
    public static final ResourceLocation NETWORK = MaxtechStorage.id("group_network");
    public static final ResourceLocation AUTOMATION = MaxtechStorage.id("group_automation");
    /** The groups' lang keys; registered with the other terminal texts in {@code TerminalContent}. */
    public static final String CRAFTING_KEY = "gui." + MaxtechStorage.MOD_ID + ".terminal.rail.group.crafting";
    public static final String NETWORK_KEY = "gui." + MaxtechStorage.MOD_ID + ".terminal.rail.group.network";
    public static final String AUTOMATION_KEY = "gui." + MaxtechStorage.MOD_ID + ".terminal.rail.group.automation";
    private static final List<TerminalTabGroup> GROUPS = List.of(group(CRAFTING, "rail_crafting", CRAFTING_KEY),
            group(NETWORK, "rail_network", NETWORK_KEY), group(AUTOMATION, "rail_automation", AUTOMATION_KEY));

    private TerminalTabs() {
    }

    private static TerminalTabGroup group(ResourceLocation id, String sprite, String key) {
        Component name = Component.translatable(key);
        return new TerminalTabGroup(id, TerminalTab.sprite(sprite), name, name);
    }

    /** The groups the rail knows, in the order of its entries. */
    public static List<TerminalTabGroup> groups() {
        return GROUPS;
    }

    /** Adds {@code tab} after the ones registered before it; a second tab with the same id replaces the first. */
    public static void register(TerminalTab tab) {
        TABS.removeIf(existing -> existing.id().equals(tab.id()));
        TABS.add(tab);
    }

    /**
     * Adds {@code tab} as {@link #register} does, but the rail lists it only on terminals it is visible for, instead of
     * greyed out on every network terminal: a screen only one kind of terminal has.
     */
    public static void registerOwn(TerminalTab tab) {
        register(tab);
        OWN.add(tab.id());
    }

    /** Whether {@code tab} is listed only where it is visible ({@link #registerOwn}). */
    public static boolean ownOnly(TerminalTab tab) {
        return OWN.contains(tab.id());
    }

    /** Every registered tab, in order; read-only. */
    public static List<TerminalTab> all() {
        return List.copyOf(TABS);
    }
}
