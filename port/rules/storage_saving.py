"""Storage's saving on 1.21.1 (port/storage-errors.md, step 1): saved data and the NBT getters Lib's rules don't cover.

Applied to all of Storage, since saved data lives in many packages. Block entity IO and the typed NBT getters come
from Lib's saving rules through storage_shared.py.
"""

import importlib.util
from pathlib import Path

from framework import ImportMove, Regex, Transform

_RULES = Path(__file__).resolve().parent
_SAVING = "dev.silencebound.maxtech.lib.shim.saving"
STORAGE = ("storage/**/*.java",)


def _lib_saving():
    spec = importlib.util.spec_from_file_location("port_storage_saving_lib", _RULES / "saving.py")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


RULES = [
    # 26.1's codec-based saved data: the type is Lib's shim, the data saves through it (shim.saving.CodecSavedData)
    ImportMove("net.minecraft.world.level.saveddata.SavedDataType", f"{_SAVING}.SavedDataType", files=STORAGE),
    Regex(r"\bextends SavedData(\s*\{)", rf"extends {_SAVING}.CodecSavedData\1", files=STORAGE,
          note="1.21.1 saved data saves itself; CodecSavedData saves through its type's codec"),
    # storage.computeIfAbsent(TYPE), get(TYPE), set(TYPE, data) take a factory and a file name on 1.21.1
    Regex(r"((?:\w+(?:\([^()]*\))?\s*\.\s*)*)getDataStorage\(\)(\s*)\.(computeIfAbsent|get|set)\(",
          rf"{_SAVING}.SavedDataType.\3(\1getDataStorage(),\2", files=STORAGE),
    # ContainerHelper's ValueOutput/ValueInput overloads (26.1) write 1.21.1's tag format through PortSaving
    Regex(r"\bContainerHelper\.(saveAllItems|loadAllItems)\(", rf"{_SAVING}.PortSaving.\1(", files=STORAGE),
    # CompoundTag.getIntArray/getLongArray return an Optional in 26.1 (Nbt passes ValueInput's on)
    Transform(_lib_saving().receiver_calls(("getIntArray", "getLongArray"), f"{_SAVING}.Nbt"),
              name="26.1 CompoundTag array getters -> Nbt shim", files=STORAGE),
]
