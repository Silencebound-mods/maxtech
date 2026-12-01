package dev.silencebound.maxtech.storage.terminal.client;

import dev.silencebound.maxtech.storage.terminal.TerminalStatus;

/**
 * Which entries the terminal's rail lists and which of them work, by the terminal's status (owner 2026-12-01): the
 * entries of a terminal type never come and go with the network's state, they are greyed out and say why instead. Only
 * a storage chest, which has no network at all, has no Screens group. Pure, so it can be tested.
 */
final class RailModel {
    private RailModel() {
    }

    /** Whether the rail has the Screens group and the craftable filter: every terminal with a network concept. */
    static boolean listsScreens(TerminalStatus status) {
        return status != TerminalStatus.LOCAL;
    }

    /** Whether the screens and the craftable filter can be used now: only on a network that is online. */
    static boolean screensEnabled(TerminalStatus status) {
        return status == TerminalStatus.ONLINE;
    }
}
