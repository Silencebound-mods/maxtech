"""Storage's transfer area on 1.21.1 (port/storage-errors.md, step 1): ports, interfaces, import/export ports, bridges.

They compile with core's transfer move and storage_api.py; what is left is behaviour. 1.21.1 inventories reach
Storage through Lib's Legacy* wrappers, which have no transactions. A port's moves (PortTransfers) on a wrapper that
wants direct moves go foreign side last through PortDirectMoves (port/shim/storage/...), as Lib's own ports do since
#91/#92; every other move keeps 26.1's transaction order (through Lib's ledger for 1.21.1 item handlers with
setStackInSlot, whose extraction is real and restored on rollback).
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


RULES = [
    Transform(direct_moves, name="PortTransfers: direct 1.21.1 handlers foreign side last", files=_PORT_TRANSFERS),
]
