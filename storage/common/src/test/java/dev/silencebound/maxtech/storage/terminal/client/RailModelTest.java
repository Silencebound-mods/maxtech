package dev.silencebound.maxtech.storage.terminal.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.terminal.TerminalStatus;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/** The rail lists the same entries whatever the network's state; the screens just grey out. */
class RailModelTest {
    private static TerminalTab tab(String path, @Nullable ResourceLocation group, int order) {
        TerminalTab tab = new TerminalTab(MaxtechStorage.id(path), TerminalTab.sprite("tab_grid"),
                Component.literal(path), menu -> true, (parent, menu) -> {
                    throw new IllegalStateException("not opened in a unit test");
                });
        return group == null ? tab : tab.inGroup(group, order);
    }

    /** Storage's seven tabs, registered in the order the code registers them, plus one without a group. */
    private static List<TerminalTab> storageTabs() {
        List<TerminalTab> tabs = new ArrayList<>();
        tabs.add(tab("export", TerminalTabs.AUTOMATION, 1));
        tabs.add(tab("network_log", TerminalTabs.NETWORK, 0));
        tabs.add(tab("network_history", TerminalTabs.NETWORK, 1));
        tabs.add(tab("order_list", TerminalTabs.CRAFTING, 1));
        tabs.add(tab("stock_keepers", TerminalTabs.AUTOMATION, 0));
        tabs.add(tab("crafting_jobs", TerminalTabs.CRAFTING, 0));
        tabs.add(tab("pattern_overview", TerminalTabs.CRAFTING, 2));
        return tabs;
    }

    private static String path(@Nullable TerminalTab tab) {
        assertNotNull(tab);
        return tab.id().getPath();
    }

    private static List<String> ids(List<TerminalTab> tabs) {
        return tabs.stream().map(tab -> tab.id().getPath()).toList();
    }

    @Test
    void screensStayListedWithoutNetworkOrPowerAndOnlyGreyOut() {
        for (TerminalStatus status : TerminalStatus.values()) {
            assertEquals(status != TerminalStatus.LOCAL, RailModel.listsScreens(status), status.name());
        }
        for (TerminalStatus status : new TerminalStatus[]{TerminalStatus.NO_NETWORK, TerminalStatus.NO_POWER,
                TerminalStatus.STOPPED}) {
            assertTrue(RailModel.listsScreens(status), status + " keeps the group");
            assertFalse(RailModel.screensEnabled(status), status + " greys it");
        }
        assertTrue(RailModel.screensEnabled(TerminalStatus.ONLINE));
    }

    /** A network terminal's Screens group is exactly Crafting, Network and Automation, whatever the status. */
    @Test
    void theRailShowsOneEntryPerGroup() {
        for (boolean visibleToMenu : new boolean[]{true, false}) {
            List<TerminalTab> listed = RailModel.listed(storageTabs(), true, tab -> visibleToMenu);
            List<RailModel.Entry> entries = RailModel.entries(listed, TerminalTabs.groups());
            assertEquals(List.of(TerminalTabs.CRAFTING, TerminalTabs.NETWORK, TerminalTabs.AUTOMATION),
                    entries.stream().map(RailModel.Entry::id).toList());
            assertEquals(List.of("crafting_jobs", "order_list", "pattern_overview"), ids(entries.get(0).tabs()));
            assertEquals(List.of("network_log", "network_history"), ids(entries.get(1).tabs()));
            assertEquals(List.of("stock_keepers", "export"), ids(entries.get(2).tabs()));
        }
    }

    /** A tab of one kind of terminal (the universal terminal's) is listed only where it is visible, never greyed. */
    @Test
    void anOwnTabIsListedOnlyWhereVisible() {
        List<TerminalTab> tabs = storageTabs();
        tabs.add(tab("universal_crafting", null, 0));
        java.util.function.Predicate<TerminalTab> own = tab -> tab.id().getPath().startsWith("universal_");
        assertFalse(ids(RailModel.listed(tabs, true, tab -> false, own)).contains("universal_crafting"));
        assertTrue(ids(RailModel.listed(tabs, true, tab -> true, own)).contains("universal_crafting"));
        assertEquals(storageTabs().size(), RailModel.listed(tabs, true, tab -> false, own).size(),
                "other tabs stay listed greyed out");
    }

    @Test
    void aTabWithoutAGroupKeepsItsOwnEntryAfterTheGroups() {
        List<TerminalTab> tabs = storageTabs();
        tabs.add(tab("other_mod", null, 0));
        List<RailModel.Entry> entries = RailModel.entries(tabs, TerminalTabs.groups());
        assertEquals(4, entries.size());
        assertNull(entries.getLast().group());
        assertEquals(MaxtechStorage.id("other_mod"), entries.getLast().id());
    }

    @Test
    void aChestListsNoTabsThatAreNotVisibleToIt() {
        assertEquals(List.of(), RailModel.listed(storageTabs(), false, tab -> false));
    }

    /** A click on a group opens its last used tab when that works, else the first one that does. */
    @Test
    void aGroupOpensItsLastTabOrTheFirstThatWorks() {
        RailModel.Entry crafting = RailModel.entries(storageTabs(), TerminalTabs.groups()).getFirst();
        assertEquals("crafting_jobs", path(RailModel.target(crafting, null, tab -> true)));
        assertEquals("order_list",
                path(RailModel.target(crafting, MaxtechStorage.id("order_list").toString(), tab -> true)));
        assertEquals("crafting_jobs", path(RailModel.target(crafting, MaxtechStorage.id("order_list").toString(),
                tab -> !tab.id().getPath().equals("order_list"))), "a tab that is off is skipped");
        assertNull(RailModel.target(crafting, null, tab -> false), "nothing works: the entry is greyed");
        assertTrue(crafting.contains(MaxtechStorage.id("pattern_overview")));
        assertFalse(crafting.contains(MaxtechStorage.id("export")));
    }
}
