"""Storage's logic area on 1.21.1 (port/storage-errors.md, step 2): logic controllers, sensors, conditions, displays.

Each fact is checked against Minecraft 1.21.1's and NeoForge 21.1.268's sources.
"""

import re

from framework import ImportMove, Regex, Rename

S = "storage/common/src/main/java/dev/silencebound/maxtech/storage/"
STORAGE = ("storage/**/*.java",)
_SKY = (S + "logic/controller/SkyWatch.java",)
_READER = (S + "sensor/reader/ReaderValue.java",)
_LISTENERS = (S + "sensor/reader/PackReaderListener.java", S + "logic/template/LogicTemplateListener.java")

RULES = [
    # Level.isDay() is 26.1's isBrightOutside() (no fixed time and sky darkening below 4)
    Regex(r"\.isBrightOutside\(\)", ".isDay()", files=STORAGE),
    # 26.1's per-dimension world clocks; 1.21.1 has one day time, and the dimensions with a fixed time (the Nether and
    # the End) read 0 (26.1 gives the End a clock of its own)
    Regex(r"Optional<Holder<WorldClock>> clock = level\.dimensionType\(\)\.defaultClock\(\);\s*"
          r"long time = clock\.isPresent\(\) \? Math\.floorMod\(level\.clockManager\(\)\.getTotalTicks\(clock\.get\(\)\), "
          r"DAY_TICKS\) : 0;",
          "long time = level.dimensionType().hasFixedTime() ? 0 : Math.floorMod(level.getDayTime(), DAY_TICKS);",
          files=_SKY),
    Regex(r"^import net\.minecraft\.world\.clock\.WorldClock;\n", "", scope="all", flags=re.MULTILINE, files=_SKY),
    # NBT: 26.1's NumericTag.doubleValue()/box() are getAsDouble()/getAsNumber(); StringTag is no record
    Regex(r"\bnumeric\.doubleValue\(\)", "numeric.getAsDouble()", files=_READER),
    Regex(r"\bnumeric\.box\(\)", "numeric.getAsNumber()", files=_READER),
    Regex(r"\btag instanceof StringTag\(String (\w+)\)", r"tag instanceof StringTag portString"
          r" && portString.getAsString() instanceof String \1", files=_READER),
    # CollectionTag is generic on 1.21.1; the raw element is a Tag
    Regex(r"at = list\.get\(position\);", "at = (Tag) list.get(position);",
          files=(S + "sensor/reader/ReaderPath.java",)),
    # BlockState.getAnalogOutputSignal(level, pos): 26.1 adds the side asked from
    Regex(r"state\.getAnalogOutputSignal\(level, target, towards\.getOpposite\(\)\)",
          "state.getAnalogOutputSignal(level, target)", files=(S + "sensor/SensorReading.java",)),
    # Property.getPossibleValues() is a Collection on 1.21.1 (in declared order), a List on 26.1
    Regex(r"property\.getPossibleValues\(\)\.indexOf\(value\)",
          "java.util.List.copyOf(property.getPossibleValues()).indexOf(value)", files=(S + "sensor/SensorReading.java",)),
    # 26.1's codec-based json listener (CodecJsonReloadListener, port/shim/storage)
    ImportMove("net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener",
               "dev.silencebound.maxtech.storage.shim.CodecJsonReloadListener", files=_LISTENERS),
    Rename("SimpleJsonResourceReloadListener", "CodecJsonReloadListener", files=_LISTENERS),
    # 1.21.1's DataFixerUpper writes a record's optional fields in another order; the test is about the fields, not
    # their order (JSON objects have none)
    Regex(r'assertEquals\(List\.of\("name", "enabled", "graph", "memory"\), List\.copyOf\(json\.keySet\(\)\)\);',
          'assertEquals(java.util.Set.of("name", "enabled", "graph", "memory"), json.keySet());', scope="all",
          files=("storage/common/src/test/java/dev/silencebound/maxtech/storage/logic/controller/GraphSlotCodecTest.java",)),
    # TagKey.streamCodec (26.1) sends the tag's id
    Regex(r"\bTagKey\.streamCodec\((Registries\.\w+)\)",
          r"net.minecraft.resources.ResourceLocation.STREAM_CODEC.map(portId -> TagKey.create(\1, portId), "
          r"TagKey::location)", files=STORAGE),
]

# The sensor reads a block entity's saved data; a 1.21.1 furnace does not save its fuel total, so it is added from the
# live block entity under 26.1's name (shim/FurnaceData, through Storage's access transformer).
RULES += [
    Regex(r"return entity\.saveWithoutMetadata\(level\.registryAccess\(\)\);",
          "return dev.silencebound.maxtech.storage.shim.FurnaceData.withUnsaved(entity, "
          "entity.saveWithoutMetadata(level.registryAccess()));",
          files=(S + "sensor/SensorWorker.java",)),
]
