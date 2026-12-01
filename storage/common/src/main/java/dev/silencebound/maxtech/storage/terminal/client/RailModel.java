package dev.silencebound.maxtech.storage.terminal.client;

import dev.silencebound.maxtech.storage.terminal.TerminalStatus;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;

/**
 * Which entries the terminal's rail lists and which of them work, by the terminal's status (owner 2026-12-01): the
 * entries of a terminal type never come and go with the network's state, they are greyed out and say why instead. Only
 * a storage chest, which has no network at all, has no Screens group. Tabs of a {@link TerminalTabGroup} share one
 * entry. Pure, so it can be tested.
 */
final class RailModel {
    private RailModel() {
    }

    /** One entry of the Screens group: a group of tabs, or a tab of its own ({@code group} null, one tab). */
    record Entry(@Nullable TerminalTabGroup group, List<TerminalTab> tabs) {
        ResourceLocation id() {
            TerminalTabGroup own = group;
            return own != null ? own.id() : tabs.getFirst().id();
        }

        boolean contains(@Nullable ResourceLocation tab) {
            for (TerminalTab member : tabs) {
                if (member.id().equals(tab)) {
                    return true;
                }
            }
            return false;
        }
    }

    /** Whether the rail has the Screens group: every terminal with a network concept. */
    static boolean listsScreens(TerminalStatus status) {
        return status != TerminalStatus.LOCAL;
    }

    /** Whether the screens and the craftable filter can be used now: only on a network that is online. */
    static boolean screensEnabled(TerminalStatus status) {
        return status == TerminalStatus.ONLINE;
    }

    /**
     * The registered tabs the rail lists: all of them where the terminal lists screens, else only those {@code visible}
     * for it.
     */
    static List<TerminalTab> listed(List<TerminalTab> all, boolean listsScreens, Predicate<TerminalTab> visible) {
        return listed(all, listsScreens, visible, tab -> false);
    }

    /**
     * As {@link #listed(List, boolean, Predicate)}, but a tab {@code ownOnly} takes is listed only where it is
     * {@code visible}: a screen of one kind of terminal (the universal terminal's), never greyed out on the others.
     */
    static List<TerminalTab> listed(List<TerminalTab> all, boolean listsScreens, Predicate<TerminalTab> visible,
            Predicate<TerminalTab> ownOnly) {
        List<TerminalTab> out = new ArrayList<>(all.size());
        for (TerminalTab tab : all) {
            if (visible.test(tab) || (listsScreens && !ownOnly.test(tab))) {
                out.add(tab);
            }
        }
        return out;
    }

    /** The entries: one per group that has a listed tab, in the groups' order, then each tab without a group. */
    static List<Entry> entries(List<TerminalTab> listed, List<TerminalTabGroup> groups) {
        List<Entry> out = new ArrayList<>();
        List<TerminalTab> alone = new ArrayList<>(listed);
        for (TerminalTabGroup group : groups) {
            List<TerminalTab> members = new ArrayList<>();
            for (TerminalTab tab : listed) {
                if (group.id().equals(tab.group())) {
                    members.add(tab);
                }
            }
            if (!members.isEmpty()) {
                members.sort(Comparator.comparingInt(TerminalTab::order));
                alone.removeAll(members);
                out.add(new Entry(group, List.copyOf(members)));
            }
        }
        for (TerminalTab tab : alone) {
            out.add(new Entry(null, List.of(tab)));
        }
        return out;
    }

    /**
     * The tab a click on {@code entry} opens: the one the player used last in the group when it works now, else the
     * first that works; null when none does.
     */
    static @Nullable TerminalTab target(Entry entry, @Nullable String lastTab, Predicate<TerminalTab> enabled) {
        TerminalTab first = null;
        for (TerminalTab tab : entry.tabs()) {
            if (!enabled.test(tab)) {
                continue;
            }
            if (tab.id().toString().equals(lastTab)) {
                return tab;
            }
            if (first == null) {
                first = tab;
            }
        }
        return first;
    }
}
