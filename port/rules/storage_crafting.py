"""Storage's crafting area on 1.21.1 (port/storage-errors.md, step 2): patterns, assemblers, providers, the crafting
terminal and the crafting tablet's recipe use.

Each fact is checked against Minecraft 1.21.1's and NeoForge 21.1.268's sources.
"""

import re

from framework import Regex

S = "storage/common/src/main/java/dev/silencebound/maxtech/storage/"
_SMITHING = "dev.silencebound.maxtech.storage.shim.SmithingParts"
# Every file below has a `level` (ServerLevel) where it assembles.
_ASSEMBLE = (S + "crafting/assembler/AssemblerCore.java", S + "crafting/pattern/TableRecipes.java",
             S + "crafting/terminal/PatternEncoder.java", S + "terminal/crafting/CraftingPanel.java",
             S + "tool/tablet/CraftingTabletMenu.java")

RULES = [
    # Recipe.assemble takes the registries on 1.21.1
    Regex(r"\.assemble\(input\)", ".assemble(input, level.registryAccess())", files=_ASSEMBLE),
    # RecipeCraftingHolder.setRecipeUsed(Level, ServerPlayer, RecipeHolder)
    Regex(r"\.setRecipeUsed\((\w+), holder\)", r".setRecipeUsed(level, \1, holder)",
          files=(S + "terminal/crafting/CraftingPanel.java", S + "tool/tablet/CraftingTabletMenu.java")),
    # Item.onCraftedBy(stack, level, player)
    Regex(r"\.onCraftedBy\(stack, clicker\)", ".onCraftedBy(stack, clicker.level(), clicker)",
          files=(S + "tool/tablet/CraftingTabletMenu.java",)),
    # AbstractCookingRecipe.getCookingTime()
    Regex(r"\bcooking\.cookingTime\(\)", "cooking.getCookingTime()",
          files=(S + "crafting/provider/ProviderLogic.java", S + "crafting/request/PlanView.java")),
    # 26.1's stonecutter recipe list; 1.21.1's stonecutter menu asks getRecipesFor (sorted by result, its own order)
    Regex(r"for \(SelectableRecipe\.SingleInputEntry<StonecutterRecipe> entry : level\.getRecipeManager\(\)"
          r"\.stonecutterRecipes\(\)\s*\.selectByInput\(input\)\.entries\(\)\) \{\s*"
          r"entry\.recipe\(\)\.recipe\(\)\.ifPresent\(out::add\);\s*\}",
          "out.addAll(level.getRecipeManager().getRecipesFor(RecipeType.STONECUTTING, new SingleRecipeInput(input), "
          "level));", files=(S + "crafting/pattern/TableRecipes.java",)),
    Regex(r"^import net\.minecraft\.world\.item\.crafting\.SelectableRecipe;\n", "", scope="all",
          flags=re.MULTILINE, files=(S + "crafting/pattern/TableRecipes.java",)),
    # PatternPanel's server-player handlers (the file also has plain Player parameters)
    Regex(r"\(player\.level\(\)(, \w+)?\);", r"(player.serverLevel()\1);", files=(S + "crafting/terminal/PatternPanel.java",)),
    # SmithingRecipe's slots: 1.21.1 keeps them private (SmithingParts reads the recipe's serialized form)
    Regex(r"\b(\w+)\.(template|base|addition)Ingredient\(\)", rf"{_SMITHING}.\2(\1)",
          files=(S + "crafting/terminal/PatternEncoder.java",)),
    # ShapedRecipe's pattern: 26.1 lists empty cells as empty optionals, 1.21.1 as empty ingredients
    Regex(r"List<Optional<Ingredient>> ingredients = shaped\.pattern\.ingredients\(\);",
          "List<Optional<Ingredient>> ingredients = new java.util.ArrayList<>();\n"
          "            for (Ingredient portIngredient : shaped.getIngredients()) {\n"
          "                ingredients.add(portIngredient.isEmpty() ? Optional.empty() : Optional.of(portIngredient));\n"
          "            }", files=(S + "crafting/assembler/AssemblerGrid.java",)),
]

# The provider asks the machine's FE handler whether it has power (stuck reason NO_POWER). 1.21.1's neoforge namespace
# has no energy_handler capability; the vendored one is maxtech_lib:energy_handler (as Lib's FeLookups, transfer.py).
RULES += [
    Regex(r'"neoforge", "energy_handler"', '"maxtech_lib", "energy_handler"', scope="all",
          files=(S + "crafting/provider/ProviderLogic.java",)),
]
