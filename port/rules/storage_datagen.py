"""Storage's datagen on 1.21.1 (port/storage-errors.md, step 3): models, and what the port's own data run needs.

The 16 model files (`neoforge/datagen/*Models`, `ModelBoxes`, `StorageModelProvider`) keep main's code: 26.1's model
datagen types they name move to shims of the same names and shapes (`shim/storage/neoforge/.../shim/models`), which
write 1.21.1 block states, models and `models/item` files through Lib's content model provider (an override, with a
port hook for the models declarations cannot express). Datagen only; nothing here runs in a game, but the GameTests
that read the generated item models follow their 1.21.1 shape.
"""

import re

from framework import ImportMove, Regex

_D = "storage/neoforge/src/main/java/dev/silencebound/maxtech/storage/neoforge/datagen/"
MODELS = (_D + "*Models.java", _D + "ModelBoxes.java", _D + "StorageModelProvider.java")
_SHIM = "dev.silencebound.maxtech.storage.shim.models"

_MOVES = {
    "net.minecraft.client.data.models.BlockModelGenerators": "BlockModelGenerators",
    "net.minecraft.client.data.models.ItemModelGenerators": "ItemModelGenerators",
    "net.minecraft.client.data.models.MultiVariant": "MultiVariant",
    "net.minecraft.client.data.models.blockstates.MultiVariantGenerator": "MultiVariantGenerator",
    "net.minecraft.client.data.models.blockstates.MultiPartGenerator": "MultiPartGenerator",
    "net.minecraft.client.data.models.blockstates.PropertyDispatch": "PropertyDispatch",
    "net.minecraft.client.data.models.blockstates.ConditionBuilder": "ConditionBuilder",
    "net.minecraft.client.data.models.model.ModelLocationUtils": "ModelLocationUtils",
    "net.minecraft.client.data.models.model.ModelTemplates": "ModelTemplates",
    "net.minecraft.client.data.models.model.ModelTemplate": "ModelTemplate",
    "net.minecraft.client.data.models.model.TextureMapping": "TextureMapping",
    "net.minecraft.client.data.models.model.TextureSlot": "TextureSlot",
    "net.minecraft.client.data.models.model.ItemModelUtils": "ItemModelUtils",
    "net.minecraft.client.renderer.block.dispatch.VariantMutator": "VariantMutator",
    "net.minecraft.client.renderer.block.dispatch.multipart.CombinedCondition": "CombinedCondition",
    "net.minecraft.client.renderer.block.dispatch.multipart.Condition": "Condition",
    "net.neoforged.neoforge.client.model.generators.template.ExtendedModelTemplateBuilder":
        "ExtendedModelTemplateBuilder",
    "net.neoforged.neoforge.client.model.generators.template.ElementBuilder": "ElementBuilder",
    "net.neoforged.neoforge.client.model.generators.template.FaceBuilder": "FaceBuilder",
}

RULES = [
    *[ImportMove(old, f"{_SHIM}.{new}", files=MODELS) for old, new in _MOVES.items()],
    ImportMove("net.minecraft.client.resources.model.sprite.Material",
               "dev.silencebound.maxtech.storage.shim.render.Material", files=MODELS),
    # 26.1's registerModels override point is the shim provider's; Lib's provider is a 1.21.1 BlockStateProvider.
    ImportMove("dev.silencebound.maxtech.lib.neoforge.datagen.ContentModelProvider", f"{_SHIM}.PortModelProvider",
               files=(_D + "StorageModelProvider.java",)),
    Regex(r"\bextends ContentModelProvider\b", "extends PortModelProvider", files=(_D + "StorageModelProvider.java",)),
]

# 1.21.1's global loot modifier providers all write data/neoforge/loot_modifiers/global_loot_modifiers.json, so of two
# providers the last one to finish would list its modifiers only (and the run's output would race). One provider
# writes both of Storage's modifiers.
RULES += [
    Regex(r'(\n( *)add\("skip_token", SkipTokenLootModifier\.create\(\)\);)',
          r'\1\n\2add("research_notes", dev.silencebound.maxtech.storage.neoforge.ResearchNotesLootModifier.create());',
          scope="all", files=(_D + "ResearchDatagen.java",)),
    Regex(r"\n *event\.createProvider\(ResearchSourceDatagen\.LootModifiers::new\);", "",
          files=(_D + "StorageDataGenerators.java",)),
]

# ItemModelGameTests read the datagen's item models. On 1.21.1 an item's model file (models/item/<path>) is its
# definition, and a tinted item has a model of its own drawing the shared model's layer with its colour baked in
# (Lib's ContentModelProvider override); an untinted one is a child of the shared model.
_ITEM_MODEL_TESTS = ("storage/neoforge/src/gametest/java/dev/silencebound/maxtech/storage/neoforge/gametest/"
                     "ItemModelGameTests.java",)
_DEFINITION = (r'JsonObject definition = json\("assets/" \+ id\.getNamespace\(\) \+ "/items/" \+ id\.getPath\(\) '
               r'\+ "\.json"\)\s*')
RULES += [
    Regex(_DEFINITION + r'\.orElseThrow\(\(\) -> fail\(helper, "no item definition for " \+ id\)\);',
          'JsonObject definition = json(path(id.withPrefix("item/"), "models", ".json")).map(model -> {\n'
          '                JsonObject plain = new JsonObject();\n'
          '                plain.addProperty("model", id.withPrefix("item/").toString());\n'
          '                return plain;\n'
          '            }).orElseThrow(() -> fail(helper, "no item model for " + id));',
          scope="all", files=_ITEM_MODEL_TESTS),
    Regex(_DEFINITION + r'\.orElse\(new JsonObject\(\)\);.*?id \+ " is not tinted"\);',
          'JsonObject own = json(path(id.withPrefix("item/"), "models", ".json")).orElse(new JsonObject());\n'
          '                JsonObject ownTextures = own.getAsJsonObject("textures");\n'
          '                boolean child = own.has("parent") && own.get("parent").getAsString().equals(model.toString());\n'
          '                boolean drawsShared = ownTextures != null && ownTextures.has("layer0") && ResourceLocation\n'
          '                        .parse(ownTextures.get("layer0").getAsString()).equals(form.texture());\n'
          '                if (!child && !drawsShared) {\n'
          '                    continue;\n'
          '                }\n'
          '                users++;\n'
          '                helper.assertTrue(own.has("neoforge_data") && own.getAsJsonObject("neoforge_data").has("layers"),\n'
          '                        id + " is not tinted");',
          scope="all", flags=re.DOTALL, files=_ITEM_MODEL_TESTS),
]

# The built-in furnace reader: 1.21.1 saves a furnace's times as BurnTime, CookTime and CookTimeTotal and does not save
# the fuel's total burn time at all (it is worked out from the fuel slot on load), so burn_total has nothing to read.
_SENSOR_READERS = (_D + "SensorReaderDatagen.java",)
RULES += [
    Regex(r'"cooking_time_spent"', '"CookTime"', scope="all", files=_SENSOR_READERS),
    Regex(r'"cooking_total_time"', '"CookTimeTotal"', scope="all", files=_SENSOR_READERS),
    Regex(r'"lit_time_remaining"', '"BurnTime"', scope="all", files=_SENSOR_READERS),
    Regex(r'\n *furnace\.put\("burn_total", number\("lit_total_time", TICKS\)\);', "", scope="all",
          files=_SENSOR_READERS),
]
