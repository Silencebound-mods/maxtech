"""Storage's transfer area on 1.21.1 (port/storage-errors.md, step 1): ports, interfaces, import/export ports, bridges.

They compile with core's transfer move and storage_api.py; what is left is behaviour. 1.21.1 inventories reach
Storage through Lib's Legacy* wrappers, which have no transactions and all want direct moves (owner 2026-11-28). A
port's moves (PortTransfers) on them go foreign side last through PortDirectMoves (port/shim/storage/...), as Lib's
own ports do since #91/#92. The storage bus (PortStorage) moves inside its network's transactions, so its 1.21.1 side
cannot go last: it moves at once and counts what really moved, and a LegacyDirectJournal undoes exactly that on
rollback. Storage's other moves on 1.21.1 handlers still go through Lib's ledger (the compile gate's areas).

A dry run that reached the bus would really move the handler and only undo it on rollback, losing what a handler
refuses back (a furnace's output). The terminal's probe (TerminalComfort.available, on every recipe pull and deposit)
therefore reads the network's cached total instead of extracting in a transaction it never commits.
"""

import re

from framework import Transform

_PORT_TRANSFERS = ("storage/common/src/main/java/dev/silencebound/maxtech/storage/port/PortTransfers.java",)
_LEGACY_DIRECT = "dev.silencebound.maxtech.lib.shim.transfer.bridge.legacy.LegacyDirect"

# method -> (its inventory parameter, the arguments PortDirectMoves takes after the direct handler)
_HOOKS = {
    "pull": ("source", "resource, amount, transfer"),
    "push": ("target", "key, resource, amount, transfer"),
    "pullMany": ("source", "source, start, filter, amount, kind, transfer, moves"),
    "pushMany": ("target", "target, list, start, room, maxTries, amount, kind, transfer, moves"),
}
_METHOD = re.compile(r"static <T extends Resource> long (pull|push|pullMany|pushMany)\(ResourceHandler<T> (\w+),"
                     r"[^{]*\)\s*\{\n")


def direct_moves(text: str, rel: str) -> str:
    """Each of PortTransfers' four moves hands a direct 1.21.1 handler to PortDirectMoves first."""
    found = []

    def hook(m: re.Match[str]) -> str:
        name, param = m.group(1), m.group(2)
        expected, args = _HOOKS[name]
        if param != expected:
            raise SystemExit(f"storage_transfer.py: PortTransfers.{name} changed on main; re-check its 1.21.1 hook")
        found.append(name)
        return (f"{m.group(0)}        {_LEGACY_DIRECT}<T> portDirect = {_LEGACY_DIRECT}.of({param});\n"
                f"        if (portDirect != null) {{\n"
                f"            return PortDirectMoves.{name}(portDirect, {args});\n"
                f"        }}\n")

    text = _METHOD.sub(hook, text)
    if sorted(found) != sorted(_HOOKS):
        raise SystemExit(f"storage_transfer.py: PortTransfers has moves {found}, expected {sorted(_HOOKS)}")
    return text


_PORT_STORAGE = ("storage/common/src/main/java/dev/silencebound/maxtech/storage/port/PortStorage.java",)
_JOURNAL = "dev.silencebound.maxtech.lib.shim.transfer.bridge.legacy.LegacyDirectJournal"

# (old, new, how often old occurs): the bus's stores and takes on direct handlers go through the journal
_BUS_EDITS = [
    ("    private final Host host;\n",
     "    private final Host host;\n"
     "    /** 1.21.1: the moves on handlers without transactions, undone when their transaction rolls back. */\n"
     f"    private final {_JOURNAL} direct = new {_JOURNAL}();\n", 1),
    (": PortTransfers.insertStacking(handler, (ItemResource) StackKeys.toResource(key), ask,\n",
     ": PortDirectMoves.busInsert(direct, handler, (ItemResource) StackKeys.toResource(key), ask,\n", 1),
    (": PortTransfers.insertStacking(handler, (FluidResource) StackKeys.toResource(key), ask,\n",
     ": PortDirectMoves.busInsert(direct, handler, (FluidResource) StackKeys.toResource(key), ask,\n", 1),
    (": handler.extract((ItemResource) StackKeys.toResource(key), ask, transaction);\n",
     ": PortDirectMoves.busExtract(direct, handler, (ItemResource) StackKeys.toResource(key), ask,\n"
     "                                transaction);\n", 1),
    (": handler.extract((FluidResource) StackKeys.toResource(key), ask, transaction);\n",
     ": PortDirectMoves.busExtract(direct, handler, (FluidResource) StackKeys.toResource(key), ask,\n"
     "                                transaction);\n", 1),
]


def bus_moves(text: str, rel: str) -> str:
    """PortStorage's stores and takes on a direct 1.21.1 handler move at once, undone exactly on rollback."""
    for old, new, count in _BUS_EDITS:
        if text.count(old) != count:
            raise SystemExit(f"storage_transfer.py: PortStorage changed on main; re-check the 1.21.1 edit at:\n{old}")
        text = text.replace(old, new)
    return text


_TERMINAL_COMFORT = ("storage/common/src/main/java/dev/silencebound/maxtech/storage/terminal/TerminalComfort.java",)

_PROBE = """    static long available(TerminalSource source, ItemKey key) {
        try (Transaction probe = Transaction.openRoot()) {
            return source.extract(key, Integer.MAX_VALUE, probe);
        }
    }
"""
_CACHED = """    static long available(TerminalSource source, ItemKey key) {
        // 1.21.1 (port/rules/storage_transfer.py): a network's cached total, so the probe never reaches a storage bus,
        // which moves a 1.21.1 handler at once and may not get all of it back on rollback
        dev.silencebound.maxtech.storage.network.NetworkState network = source.network();
        if (network != null) {
            return source.amount(network.contents().keyId(key));
        }
        try (Transaction probe = Transaction.openRoot()) {
            return source.extract(key, Integer.MAX_VALUE, probe);
        }
    }
"""


def cached_probe(text: str, rel: str) -> str:
    """TerminalComfort.available reads a network source's cached total instead of a never-committed extract."""
    if text.count(_PROBE) != 1:
        raise SystemExit("storage_transfer.py: TerminalComfort.available changed on main; re-check its 1.21.1 edit")
    return text.replace(_PROBE, _CACHED)


RULES = [
    Transform(cached_probe, name="TerminalComfort: probe a network's cached total", files=_TERMINAL_COMFORT),
    Transform(bus_moves, name="PortStorage: direct 1.21.1 handlers through a journal", files=_PORT_STORAGE),
    Transform(direct_moves, name="PortTransfers: direct 1.21.1 handlers foreign side last", files=_PORT_TRANSFERS),
]
