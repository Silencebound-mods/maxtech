"""Storage's models, block entity renderers and overlays on 1.21.1 (port/storage-errors.md, step 3).

Main's client classes keep their code. 26.1's block state model api (BlockStateModel, DynamicBlockStateModel,
BlockStateModelPart, QuadCollection, SimpleModelWrapper) moves to shims of the same shapes
(`shim/storage/neoforge/.../shim/model`), drawn as NeoForge 21.1 baked models by `PortBakedModel`; 26.1's two-pass
block entity renderers, submit collector and item render state move to the render shims
(`shim/storage/common/.../shim/render`), which run both passes in 1.21.1's one `render` call. Where 1.21.1's quads
differ (vertex arrays instead of packed corners and materials), a Transform swaps the method body, failing loudly if
main's anchor text moves. The overlays that submitted custom geometry draw in RenderLevelStageEvent, as Lib's do.
None of it has been seen in a running client yet.
"""

import re

from framework import ImportMove, Regex, Transform

_C = "storage/neoforge/src/main/java/dev/silencebound/maxtech/storage/neoforge/client/"
CLIENT = (_C + "*.java",)
_MODEL = "dev.silencebound.maxtech.storage.shim.model"
_RENDER = "dev.silencebound.maxtech.storage.shim.render"
_MODELS = tuple(_C + f for f in ("StorageModels.java", "StorageCableModel.java", "LinkLineModel.java",
                                  "StorageDriveModel.java", "ControllerFaceModel.java", "CpuClusterModel.java",
                                  "PartBaker.java", "QuadBaking.java"))
_RENDERERS = tuple(_C + f for f in ("SmartLabelRenderer.java", "CraftingDisplayRenderer.java",
                                     "DisplayPanelRenderer.java"))
_OVERLAYS = (_C + "CableModeClient.java", _C + "DisplayClient.java")


def _swap(start: str, end: str, replacement: str, rel_hint: str):
    """A Transform body replacing the text from `start` up to (not including) `end`; fails if either is gone."""

    def fn(text: str, rel: str) -> str:
        i = text.find(start)
        j = text.find(end, i + 1) if end else len(text)
        if i < 0 or j < 0:
            raise SystemExit(f"storage_rendering: {rel} no longer has {start!r} .. {end!r} ({rel_hint}); "
                             "re-check the rule against main")
        return text[:i] + replacement + text[j:]

    return fn


def _import(after: str, line: str):
    """A Transform body adding `import line;` after the import of `after`."""

    def fn(text: str, rel: str) -> str:
        anchor = f"import {after};\n"
        if anchor not in text:
            raise SystemExit(f"storage_rendering: {rel} no longer imports {after}")
        return text.replace(anchor, anchor + f"import {line};\n", 1)

    return fn


_QUAD_FIELD = """    // Holds no state; each bake gets its own BlockFaceUV, which bakeQuad changes in place.
    private static final FaceBakery FACE_BAKERY = new FaceBakery();

"""

_QUAD_BODY = """    private static BakedQuad quad(Face face) {
        AABB box = face.box();
        Vector3f from = new Vector3f((float) box.minX, (float) box.minY, (float) box.minZ);
        Vector3f to = new Vector3f((float) box.maxX, (float) box.maxY, (float) box.maxZ);
        // 1.21.1: colour and light as NeoForge face data, block and sky light alike (as Lib's conduit model).
        BlockElementFace element = new BlockElementFace(null, -1, "", face.uvs().toBlockFaceUV(face.rotation()),
                new ExtraFaceData(face.argb(), face.emission(), face.emission(), true), new MutableObject<>());
        return FACE_BAKERY.bakeQuad(from, to, element, face.sprite().sprite(), face.facing(),
                BlockModelRotation.X0_Y0, null, true);
    }
}
"""

_LINK_COPY = """    static BakedQuad copy(BakedQuad quad, Material.Baked line) {
        return QuadCopies.copy(quad, line.sprite(), (u, v) -> new float[]{u, v});
    }

"""

_DRIVE_COPY = """    static BakedQuad copy(BakedQuad quad, int slot, Material.Baked cell) {
        return QuadCopies.copy(quad, cell.sprite(),
                (u, v) -> new float[]{DriveBays.cellU(slot, u), DriveBays.cellV(slot, v)});
    }
}
"""

RULES = [
    # --- the block state model api, Storage's code-built models ----------------------------------------------------
    *[ImportMove(old, f"{_MODEL}.{new}", files=_MODELS) for old, new in (
        ("net.minecraft.client.renderer.block.dispatch.BlockStateModelPart", "BlockStateModelPart"),
        ("net.minecraft.client.renderer.block.dispatch.BlockStateModel", "BlockStateModel"),
        ("net.neoforged.neoforge.client.model.DynamicBlockStateModel", "DynamicBlockStateModel"),
        ("net.minecraft.client.resources.model.geometry.QuadCollection", "QuadCollection"),
        ("net.minecraft.client.resources.model.SimpleModelWrapper", "SimpleModelWrapper"),
    )],
    ImportMove("net.minecraft.client.resources.model.sprite.Material", f"{_RENDER}.Material", files=_MODELS),
    ImportMove("net.minecraft.client.resources.model.geometry.BakedQuad",
               "net.minecraft.client.renderer.block.model.BakedQuad", files=_MODELS),
    ImportMove("net.minecraft.client.renderer.block.BlockAndTintGetter", "net.minecraft.world.level.BlockAndTintGetter",
               files=_MODELS),
    # 26.1's material flags live on the model shims (1.21.1 takes layers from the parts, animation from the sprite)
    Regex(r"\bBakedQuad\.FLAG_(TRANSLUCENT|ANIMATED)\b", r"BlockStateModel.FLAG_\1", files=_MODELS),
    Transform(_import("net.minecraft.client.renderer.block.model.BakedQuad", f"{_MODEL}.BlockStateModel"),
              name="import the flags' holder", files=(_C + "ControllerFaceModel.java",)),
    Regex(r"\bBlockAndTintGetter\.EMPTY\b", f"{_MODEL}.PortLevels.EMPTY", files=_MODELS),
    # A 1.21.1 quad names its sprite directly
    Regex(r"\bquad\.materialInfo\(\)\.sprite\(\)", "quad.getSprite()", files=_MODELS),
    # StorageModels: 26.1's baking result by block state and its texture getter by id
    Regex(r"\bevent\.getBakingResult\(\)\.blockStateModels\(\)", f"{_MODEL}.PortModels.blockStateModels(event)",
          files=(_C + "StorageModels.java",)),
    Regex(r"\bevent\.getTextureGetter\(\)", f"{_MODEL}.PortModels.atlas(event)", files=(_C + "StorageModels.java",)),
    # QuadBaking: 1.21.1's FaceBakery bakes from a BlockElementFace (Lib's conduit model does the same)
    Transform(_swap("    private static final ModelBaker.Interner NO_INTERNING", "    private QuadBaking() {",
                    _QUAD_FIELD, "the interner"), name="face bakery instead of the interner",
              files=(_C + "QuadBaking.java",)),
    Transform(_swap("    private static BakedQuad quad(Face face) {", "", _QUAD_BODY, "quad baking"),
              name="bake a 1.21.1 quad", files=(_C + "QuadBaking.java",)),
    Regex(r"import net\.minecraft\.client\.renderer\.block\.dispatch\.BlockModelRotation;",
          "import net.minecraft.client.resources.model.BlockModelRotation;", files=(_C + "QuadBaking.java",)),
    Regex(r"import net\.minecraft\.client\.resources\.model\.ModelBaker;",
          "import net.minecraft.client.renderer.block.model.BlockElementFace;", files=(_C + "QuadBaking.java",)),
    Regex(r"import net\.minecraft\.client\.resources\.model\.cuboid\.FaceBakery;",
          "import net.minecraft.client.renderer.block.model.FaceBakery;", files=(_C + "QuadBaking.java",)),
    Regex(r"import org\.joml\.Vector3fc;", "import org.apache.commons.lang3.mutable.MutableObject;",
          files=(_C + "QuadBaking.java",)),
    # LinkLineModel, StorageDriveModel: the copies of a front quad on another sprite (QuadCopies)
    Transform(_swap("    static BakedQuad copy(BakedQuad quad, Material.Baked line) {",
                    "    @Override\n    public void collectParts(", _LINK_COPY, "the line copy"),
              name="copy a 1.21.1 quad", files=(_C + "LinkLineModel.java",)),
    Transform(_swap("    static BakedQuad copy(BakedQuad quad, int slot, Material.Baked cell) {", "", _DRIVE_COPY,
                    "the cell copy"), name="copy a 1.21.1 quad", files=(_C + "StorageDriveModel.java",)),
    Regex(r"import net\.minecraft\.client\.model\.geom\.builders\.UVPair;",
          f"import {_MODEL}.QuadCopies;", files=(_C + "LinkLineModel.java", _C + "StorageDriveModel.java")),

    # --- block entity renderers: 26.1's two passes, run by the shim's adapter ---------------------------------------
    *[ImportMove(old, f"{_RENDER}.{new}", files=_RENDERERS + _OVERLAYS) for old, new in (
        ("net.minecraft.client.renderer.blockentity.BlockEntityRenderer", "BlockEntityRenderer"),
        ("net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState", "BlockEntityRenderState"),
        ("net.minecraft.client.renderer.feature.ModelFeatureRenderer", "ModelFeatureRenderer"),
        ("net.minecraft.client.renderer.state.level.CameraRenderState", "CameraRenderState"),
        ("net.minecraft.client.renderer.SubmitNodeCollector", "SubmitNodeCollector"),
        ("net.minecraft.client.renderer.item.ItemStackRenderState", "ItemStackRenderState"),
    )],
    Regex(r"\b(?:Minecraft\.getInstance\(\)|minecraft)\.getItemModelResolver\(\)\.updateForTopItem\(",
          "ItemStackRenderState.updateForTopItem(", files=_RENDERERS),
    Regex(r"^import net\.minecraft\.client\.renderer\.rendertype\.RenderTypes;\n", "", scope="all",
          flags=re.MULTILINE, files=_RENDERERS + _OVERLAYS),
    Regex(r"\bRenderTypes\.debugQuads\(\)", "net.minecraft.client.renderer.RenderType.debugQuads()",
          files=_RENDERERS + _OVERLAYS),
    ImportMove("net.minecraft.util.LightCoordsUtil", "net.minecraft.client.renderer.LightTexture",
               files=_RENDERERS),
    Regex(r"\bLightCoordsUtil\.FULL_BRIGHT\b", "LightTexture.FULL_BRIGHT", files=_RENDERERS),
    Regex(r"\bcontext\.font\(\)", "context.getFont()", files=_RENDERERS),
    # Registration: a 26.1-shaped renderer goes in through the shim's adapter
    Regex(r"\.registerBlockEntityRenderer\(([\w.()]+), (\w+)::new\)",
          rf".registerBlockEntityRenderer(\1, {_RENDER}.BlockEntityRenderer.of(\2::new))", files=CLIENT),

    # --- overlays: 26.1's custom geometry submission is a level stage on 1.21.1 -------------------------------------
    ImportMove("net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent",
               "net.neoforged.neoforge.client.event.RenderLevelStageEvent", files=_OVERLAYS),
    Regex(r"static void submit\(SubmitCustomGeometryEvent event\) \{",
          "static void submit(RenderLevelStageEvent event) {\n"
          "        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) {\n"
          "            return;\n"
          "        }", files=_OVERLAYS),
    Regex(r"\bevent\.getLevelRenderState\(\)\.cameraRenderState\.pos\b", "event.getCamera().getPosition()",
          files=_OVERLAYS),
    Regex(r"\bevent\.getSubmitNodeCollector\(\)",
          f"{_RENDER}.SubmitNodeCollector.of(net.minecraft.client.Minecraft.getInstance().renderBuffers()"
          ".bufferSource(), net.minecraft.client.Minecraft.getInstance().font, true)", files=_OVERLAYS),
    # DisplayClient: 26.1's extract pass runs at the start of the same stage, before the parts draw
    ImportMove("net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent",
               "net.neoforged.neoforge.client.event.RenderLevelStageEvent", files=(_C + "DisplayClient.java",)),
    Regex(r"@SubscribeEvent\n    static void extract\(ExtractLevelRenderStateEvent event\) \{",
          "static void extract(RenderLevelStageEvent event) {", files=(_C + "DisplayClient.java",)),
    Regex(r"(static void submit\(RenderLevelStageEvent event\) \{\n.*?\n        \}\n)",
          r"\1        extract(event);\n", flags=re.DOTALL, files=(_C + "DisplayClient.java",)),
    Regex(r"\bevent\.getRenderState\(\)\.cameraRenderState\.pos\b", "event.getCamera().getPosition()",
          files=(_C + "DisplayClient.java",)),
    Regex(r"\bevent\.getLevel\(\)", "net.minecraft.client.Minecraft.getInstance().level",
          files=(_C + "DisplayClient.java",)),
    Regex(r"\bevent\.getDeltaTracker\(\)", "event.getPartialTick()", files=(_C + "DisplayClient.java",)),
    # 1.21.1 has no picture-in-picture renderers: the settings preview registers with Lib's gui shim drawers
    # (shim DisplayPreviewClient; DisplayPreviewRenderer and DisplayPreviewState are overrides)
    Regex(r"\n    @SubscribeEvent\n    static void registerPictures\(RegisterPictureInPictureRenderersEvent event\) \{\n"
          r"        event\.register\(DisplayPreviewState\.class, DisplayPreviewRenderer::new\);\n    \}\n", "",
          scope="all", files=(_C + "DisplayClient.java",)),
    Regex(r"^import (?:net\.neoforged\.neoforge\.client\.event\.RegisterPictureInPictureRenderersEvent|"
          r"dev\.silencebound\.maxtech\.storage\.display\.client\.DisplayPreview(?:Renderer|State));\n", "",
          scope="all", flags=re.MULTILINE, files=(_C + "DisplayClient.java",)),
]
