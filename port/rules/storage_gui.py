"""Storage's screens on 1.21.1 (port/storage-errors.md, steps 2 and 3a). Each rule is a 1.21.1 call of the same
meaning, checked against Minecraft 1.21.1's sources; the client boots with them (step 3a), but not every screen has
been opened in it (storage-errors.md). DeviceScreen's contents pass is Lib's ExtractContainerScreen.extractContents.
Left as they are: MultiLineEditBox has no line limit on 1.21.1, so a display text past RichText.MAX_LINES shows the
"too long" problem and cannot be saved instead of refusing the line; the display painter's render stand-ins
(rendering step).
"""

import re

from framework import ImportMove, Regex

S = "storage/common/src/main/java/dev/silencebound/maxtech/storage/"
STORAGE_CLIENT = ("storage/common/src/main/java/**/client/*.java",)
_EXTRACTOR = "dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor"
_RENDER = "dev.silencebound.maxtech.storage.shim.render"
_TOOLTIP_SCREENS = tuple(S + p for p in (
    "board/client/BoardScreen.java", "terminal/filter/client/ViewFilterScreen.java", "terminal/client/TerminalScreen.java",
    "world/client/WorldScreen.java", "iface/client/InterfaceScreen.java", "controller/client/ControllerScreen.java",
    "workbench/client/CellWorkbenchScreen.java", "machine/client/StorageMachineScreen.java",
    "sensor/client/SensorScreen.java", "port/client/PortScreen.java", "tool/tablet/client/CraftingTabletScreen.java"))
_EDITORS = (S + "display/client/MaterialListScreen.java", S + "display/client/DisplayTextScreen.java")
_PAINTER = (S + "display/client/ScreenPainter.java", S + "display/client/RichLayout.java")

RULES = [
    # Key categories are translation keys on 1.21.1 (26.1's Category label is key.category.<namespace>.<path>)
    Regex(r"public static final KeyMapping\.Category CATEGORY = new KeyMapping\.Category\(MaxtechStorage\.id\(\"(\w+)\"\)\);",
          r'public static final String CATEGORY = "key.category." + MaxtechStorage.MOD_ID + ".\1";', scope="all",
          files=(S + "terminal/client/TerminalKeys.java", S + "tool/carried/client/CarriedKeys.java")),
    # Vanilla widgets and key mappings take 1.21.1's int arguments (Lib's KeyEvent shim carries them)
    Regex(r"(?<![\w.])(?!super\b|current\b)(\w+)\.keyPressed\(event\)", r"\1.keyPressed(event.key(), event.scancode(), event.modifiers())",
          files=STORAGE_CLIENT),
    Regex(r"(TerminalKeys\.\w+)\.matches\(event\)", r"\1.matches(event.key(), event.scancode())", files=STORAGE_CLIENT),
    Regex(r"editor\.charTyped\(new CharacterEvent\((\w+)\)\)", r"editor.charTyped((char) \1, 0)", files=_EDITORS),
    Regex(r"(?<![\w.])(\w+)\.extractRenderState\(graphics, mouseX, mouseY, a\)",
          r"\1.render(graphics.graphics(), mouseX, mouseY, a)", files=(S + "devicetab/client/DeviceTabs.java",)),
    # Screen tooltips: Lib's ExtractContainerScreen draws them through 1.21.1's renderTooltip
    Regex(r"protected void extractTooltip\(GuiGraphicsExtractor graphics, int mouseX, int mouseY\) \{",
          "protected void renderTooltip(net.minecraft.client.gui.GuiGraphics portGraphics, int mouseX, int mouseY) {\n"
          f"        GuiGraphicsExtractor graphics = {_EXTRACTOR}.of(portGraphics);", files=_TOOLTIP_SCREENS),
    Regex(r"super\.extractTooltip\(graphics, mouseX, mouseY\)", "super.renderTooltip(portGraphics, mouseX, mouseY)",
          files=_TOOLTIP_SCREENS),
    # AbstractContainerScreen.hasClickedOutside takes the button on 1.21.1
    Regex(r"protected boolean hasClickedOutside\(double mouseX, double mouseY, int left, int top\)",
          "protected boolean hasClickedOutside(double mouseX, double mouseY, int left, int top, int portButton)",
          files=STORAGE_CLIENT),
    Regex(r"super\.hasClickedOutside\(mouseX, mouseY, left, top\)",
          "super.hasClickedOutside(mouseX, mouseY, left, top, portButton)", files=STORAGE_CLIENT),
    # A later stratum is a higher z on 1.21.1's depth-tested GUI. The offset is not popped: it holds for the rest of
    # the frame's drawing, which is what 26.1's stratum does too (DeviceScreen's flyout, JobToastPanel)
    Regex(r"\bgraphics\.nextStratum\(\);", "graphics.graphics().pose().translate(0.0F, 0.0F, 200.0F);",
          files=STORAGE_CLIENT),
    # Window.getGuiScale() is a double on 1.21.1 (whole numbers either way)
    Regex(r"\b(\w+(?:\.getWindow\(\))?)\.getGuiScale\(\)", r"(int) \1.getGuiScale()",
          files=(S + "logic/controller/client/LogicControllerScreen.java",
                 S + "logic/controller/client/LogicEditorScreen.java")),
    # Registry.getTagNames() is 26.1's getTags() mapped to the keys
    Regex(r"\.getTags\(\)\.map\(set -> set\.key\(\)\)", ".getTagNames()",
          files=(S + "logic/controller/client/LogicEditorScreen.java",)),
    # MultiLineEditBox: 1.21.1's constructor (fixed colours, no line limit); setValue has no cursor flag
    Regex(r"MultiLineEditBox\.builder\(\)\.setX\(([^)]*)\)\.setY\(([^)]*)\)\s*"
          r"\.setTextColor\([^)]*\)\.setCursorColor\([^)]*\)\s*\.build\(font, (\w+), (\w+), ([^;]*)\);",
          r"new MultiLineEditBox(font, \1, \2, \3, \4, \5, \5);", files=_EDITORS),
    Regex(r"editor\.setValue\(([^;]*), true\);", r"editor.setValue(\1);", files=_EDITORS),
    Regex(r"\s*editor\.setLineLimit\([^;]*\);", "", files=_EDITORS),
    # The model datagen is left out until the rendering step (exclude.txt)
    Regex(r"\.models\(StorageModelProvider::new\)", "",
          files=("storage/neoforge/src/main/java/dev/silencebound/maxtech/storage/neoforge/datagen/StorageDataGenerators.java",)),
    # The display painter's 26.1 render types (render stand-ins, port/shim/storage/.../shim/render)
    ImportMove("net.minecraft.client.renderer.SubmitNodeCollector", f"{_RENDER}.SubmitNodeCollector", files=_PAINTER),
    ImportMove("net.minecraft.client.renderer.item.ItemStackRenderState", f"{_RENDER}.ItemStackRenderState",
               files=_PAINTER),
    Regex(r"^import net\.minecraft\.client\.renderer\.rendertype\.RenderTypes;\n", "", scope="all",
          flags=re.MULTILINE, files=_PAINTER),
    Regex(r"\bRenderTypes\.debugQuads\(\)", "net.minecraft.client.renderer.RenderType.debugQuads()", files=_PAINTER),
    ImportMove("net.minecraft.util.LightCoordsUtil", "net.minecraft.client.renderer.LightTexture", files=_PAINTER),
    Regex(r"\bLightCoordsUtil\.FULL_BRIGHT\b", "LightTexture.FULL_BRIGHT", files=_PAINTER),
    Regex(r"\bminecraft\.getItemModelResolver\(\)\.updateForTopItem\(", "ItemStackRenderState.updateForTopItem(",
          files=_PAINTER),
]
