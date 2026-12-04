package dev.silencebound.maxtech.storage.neoforge.compat.emi;

import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.emi.emi.api.EmiRegistry;
import dev.emi.emi.api.recipe.EmiPlayerInventory;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.recipe.handler.EmiCraftContext;
import dev.emi.emi.api.recipe.handler.EmiRecipeHandler;
import dev.silencebound.maxtech.lib.gui.transfer.CraftingGridMenu;
import dev.silencebound.maxtech.lib.gui.transfer.CraftingGridMenus;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.storage.crafting.client.CraftingScreens;
import dev.silencebound.maxtech.storage.crafting.client.KeyDisplay;
import dev.silencebound.maxtech.storage.crafting.plan.CraftingPlanner;
import dev.silencebound.maxtech.storage.crafting.request.RequestContent;
import dev.silencebound.maxtech.storage.neoforge.compat.viewer.TerminalShortfall;
import dev.silencebound.maxtech.storage.registry.ModMenus;
import dev.silencebound.maxtech.storage.terminal.TerminalMenu;
import dev.silencebound.maxtech.storage.terminal.crafting.CraftingTerminalContent;
import dev.silencebound.maxtech.storage.terminal.encoding.EncodingPayloads;
import dev.silencebound.maxtech.storage.terminal.encoding.EncodingTerminalContent;
import dev.silencebound.maxtech.storage.crafting.book.client.RecipeDrafts;
import dev.silencebound.maxtech.storage.crafting.terminal.PatternTransfer;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeManager;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import org.jspecify.annotations.Nullable;

/**
 * EMI's fill button on Storage's menus, the counterpart of the JEI and REI handlers: on the storage terminals a missing
 * craftable input opens the planner, a crafting recipe fills the crafting terminal's grid or pulls its ingredients; on
 * registered crafting menus (the crafting tablet) a crafting recipe fills the grid; on the encoding terminal any recipe
 * fills its cells. EMI's inventory on a storage terminal is the network's stored amounts plus the player's items.
 * Client only.
 */
final class EmiTransferHandlers {
    private EmiTransferHandlers() {
    }

    static void register(EmiRegistry registry) {
        registry.addRecipeHandler(ModMenus.TERMINAL.get(), new Terminal());
        registry.addRecipeHandler(CraftingTerminalContent.MENU.get(), new Terminal());
        registry.addRecipeHandler(EncodingTerminalContent.MENU.get(), new Encoding());
        for (CraftingGridMenus.Entry<?> entry : CraftingGridMenus.menus()) {
            addGrid(registry, entry);
        }
    }

    private static <M extends AbstractContainerMenu & CraftingGridMenu> void addGrid(EmiRegistry registry,
            CraftingGridMenus.Entry<M> entry) {
        registry.addRecipeHandler(entry.menuType().get(), new Grid<M>());
    }

    static boolean isCrafting(EmiRecipe recipe) {
        return EmiRecipeInputs.isCategory(recipe, EmiRecipeInputs.CRAFTING);
    }

    /** EMI asks for more than one on a shift click; that is the crafting transfer's max flag. */
    private static boolean max(EmiCraftContext<?> context) {
        return context.getAmount() > 1;
    }

    private static @Nullable Player player() {
        return Minecraft.getInstance().player;
    }

    /** The storage terminal and the crafting terminal. */
    private static final class Terminal implements EmiRecipeHandler<TerminalMenu> {
        private final TerminalShortfall calculator = new TerminalShortfall();
        private final TerminalInventory inventory = new TerminalInventory();

        @Override
        public EmiPlayerInventory getInventory(AbstractContainerScreen<TerminalMenu> screen) {
            Player player = player();
            return player == null ? new EmiPlayerInventory(List.of()) : inventory.of(screen.getMenu(), player);
        }

        @Override
        public boolean supportsRecipe(EmiRecipe recipe) {
            return true;
        }

        @Override
        public boolean alwaysDisplaySupport(EmiRecipe recipe) {
            return true;
        }

        @Override
        public boolean canCraft(EmiRecipe recipe, EmiCraftContext<TerminalMenu> context) {
            Player player = player();
            if (player == null) {
                return false;
            }
            return isCrafting(recipe) || shortfall(recipe, context, player).craftable() != null;
        }

        @Override
        public boolean craft(EmiRecipe recipe, EmiCraftContext<TerminalMenu> context) {
            Player player = player();
            TerminalMenu menu = context.getScreenHandler();
            if (player == null) {
                return false;
            }
            if (isCrafting(recipe) && menu.craftingPanel() != null) {
                // A crafting terminal fills its grid with what there is; its request button orders the rest.
                sendGrid(menu, recipe, max(context));
                return true;
            }
            TerminalShortfall.Result shortfall = shortfall(recipe, context, player);
            StoredKey<?> craftable = shortfall.craftable();
            if (craftable != null) {
                long amount = shortfall.amount();
                List<CraftingPlanner.Root> all = shortfall.craftables();
                // EMI returns to the terminal after the fill, so open the planner after that.
                Minecraft.getInstance().tell(() -> {
                    if (all.size() > 1) {
                        CraftingScreens.openOrder(all);
                    } else {
                        CraftingScreens.openRequest(craftable, amount, true);
                    }
                });
                return true;
            }
            if (isCrafting(recipe)) {
                sendGrid(menu, recipe, max(context));
                return true;
            }
            return false;
        }

        @Override
        public List<ClientTooltipComponent> getTooltip(EmiRecipe recipe, EmiCraftContext<TerminalMenu> context) {
            Player player = player();
            List<ClientTooltipComponent> lines = new ArrayList<>();
            if (player == null) {
                return lines;
            }
            TerminalShortfall.Result shortfall = shortfall(recipe, context, player);
            if (shortfall.missing().isEmpty()) {
                return lines;
            }
            lines.add(line(Component.translatable(RequestContent.JEI_MISSING_KEY)));
            StoredKey<?> craftable = shortfall.craftable();
            if (craftable != null) {
                lines.add(line(Component.translatable(RequestContent.JEI_CRAFT_KEY, KeyDisplay.name(craftable))));
            } else if (isCrafting(recipe) && context.getScreenHandler().craftingPanel() != null) {
                lines.add(line(Component.translatable(CraftingTerminalContent.VIEWER_MISSING_KEY)));
            }
            return lines;
        }

        private TerminalShortfall.Result shortfall(EmiRecipe recipe, EmiCraftContext<TerminalMenu> context,
                Player player) {
            return calculator.compute(context.getScreenHandler(), player, EmiRecipeInputs.shortfallInputs(recipe));
        }
    }

    /**
     * The encoding terminal: any recipe fills its cells (sets the mode and, for a machine recipe, the worker); nothing
     * is saved and no item moves. While the Recipe Book editor is open over the menu, the recipe fills its draft.
     */
    private static final class Encoding implements EmiRecipeHandler<TerminalMenu> {
        @Override
        public EmiPlayerInventory getInventory(AbstractContainerScreen<TerminalMenu> screen) {
            Player player = player();
            return player == null ? new EmiPlayerInventory(List.of()) : EmiPlayerInventory.of(player);
        }

        @Override
        public boolean supportsRecipe(EmiRecipe recipe) {
            return true;
        }

        @Override
        public boolean alwaysDisplaySupport(EmiRecipe recipe) {
            return true;
        }

        @Override
        public boolean canCraft(EmiRecipe recipe, EmiCraftContext<TerminalMenu> context) {
            return true;
        }

        @Override
        public boolean craft(EmiRecipe recipe, EmiCraftContext<TerminalMenu> context) {
            TerminalMenu menu = context.getScreenHandler();
            if (isCrafting(recipe)) {
                List<List<ItemStack>> cells = EmiRecipeInputs.gridCells(recipe);
                if (!RecipeDrafts.fillCrafting(menu, cells)) {
                    Platform.get().network().sendToServer(new EncodingPayloads.FillCrafting(menu.containerId, cells));
                }
                return true;
            }
            Minecraft minecraft = Minecraft.getInstance();
            RecipeManager recipes = minecraft.level == null ? null : minecraft.level.getRecipeManager();
            Optional<ResourceLocation> type = EmiRecipeInputs.recipeType(recipe, recipes);
            Optional<ResourceLocation> id = EmiRecipeInputs.recipeId(recipe, recipes);
            List<PatternTransfer.Entry> inputs = EmiRecipeInputs.patternEntries(recipe.getInputs(),
                    PatternTransfer.MAX_INPUTS);
            List<PatternTransfer.Entry> outputs = EmiRecipeInputs.patternEntries(recipe.getOutputs(),
                    PatternTransfer.MAX_ENTRIES);
            if (!RecipeDrafts.fill(menu, type, id, inputs, outputs)) {
                Platform.get().network()
                        .sendToServer(new EncodingPayloads.FillTransfer(menu.containerId, type, id, inputs, outputs));
            }
            return true;
        }
    }

    /**
     * A crafting menu registered with {@link CraftingGridMenus}: the client cannot see its ingredient source, so it
     * never reports missing items.
     */
    private static final class Grid<M extends AbstractContainerMenu & CraftingGridMenu> implements EmiRecipeHandler<M> {
        @Override
        public EmiPlayerInventory getInventory(AbstractContainerScreen<M> screen) {
            Player player = player();
            return player == null ? new EmiPlayerInventory(List.of()) : EmiPlayerInventory.of(player);
        }

        @Override
        public boolean supportsRecipe(EmiRecipe recipe) {
            return isCrafting(recipe);
        }

        @Override
        public boolean canCraft(EmiRecipe recipe, EmiCraftContext<M> context) {
            return true;
        }

        @Override
        public boolean craft(EmiRecipe recipe, EmiCraftContext<M> context) {
            sendGrid(context.getScreenHandler(), recipe, max(context));
            return true;
        }
    }

    private static void sendGrid(AbstractContainerMenu menu, EmiRecipe recipe, boolean maxTransfer) {
        Platform.get().network().sendToServer(
                new CraftingGridMenus.Transfer(menu.containerId, EmiRecipeInputs.gridCells(recipe), maxTransfer));
    }

    private static ClientTooltipComponent line(Component text) {
        return ClientTooltipComponent.create(text.getVisualOrderText());
    }
}
