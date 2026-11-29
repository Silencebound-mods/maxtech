"""Farms on 1.21.1 (port/farms-errors.md): Storage's tree-wide rules, applied to Farms' files too.

Farms uses the same 26.1 game and NeoForge apis as Storage, so every Storage rule scoped to a whole source tree
(`storage/**`, `storage/*/src/main/java/**`, `storage/neoforge/src/gametest/java/**`, ...) holds for Farms as well; the
copies here are rescoped to farms/. That includes Lib's package-wide rules, which reach Storage through storage_shared.
Rules scoped to named Storage files are not copied. They run in the order Storage runs them (module name order).
"""

import copy
import importlib.util
from pathlib import Path

from framework import ImportMove

_RULES = Path(__file__).resolve().parent
_MODULES = ("storage_api", "storage_client", "storage_compat", "storage_crafting", "storage_datagen", "storage_gametest",
            "storage_gui", "storage_logic", "storage_network", "storage_other", "storage_rendering", "storage_saving",
            "storage_shared", "storage_tools", "storage_transfer")


def _load(name: str):
    spec = importlib.util.spec_from_file_location(f"port_farms_shared_{name}", _RULES / f"{name}.py")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def _tree_wide(files: tuple[str, ...]) -> bool:
    return bool(files) and all(f.startswith("storage/") and "**" in f for f in files)


def _rescoped() -> list:
    rules = []
    for name in _MODULES:
        for rule in _load(name).RULES:
            if not _tree_wide(rule.files):
                continue
            mine = copy.copy(rule)
            mine.files = tuple("farms/" + f[len("storage/"):] for f in rule.files)
            mine.hits = 0
            mine.note = f"{name}'s rule, rescoped to Farms"
            rules.append(mine)
    return rules


RULES = _rescoped() + [
    # A copied rule that names one of Storage's shims (port/shim/storage/.../storage/shim) names Farms' copy instead
    # (port/shim/farms/.../farms/shim): Farms sees Lib's api only.
    ImportMove("dev.silencebound.maxtech.storage.shim", "dev.silencebound.maxtech.farms.shim",
               files=("farms/**/*.java",)),
]
