package dev.silencebound.maxtech.storage.neoforge.compat.emi;

import dev.emi.emi.api.widget.Bounds;
import dev.silencebound.maxtech.storage.terminal.encoding.client.EncodingTerminalScreen;
import dev.emi.emi.api.EmiDragDropHandler;
import dev.emi.emi.api.EmiRegistry;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.storage.board.client.BoardScreen;
import dev.silencebound.maxtech.storage.cell.CellFilter;
import dev.silencebound.maxtech.storage.cell.FilterKeys;
import dev.silencebound.maxtech.storage.neoforge.compat.mekanism.ChemicalCellContent;
import dev.silencebound.maxtech.storage.neoforge.compat.mekanism.ChemicalIngredients;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.port.PortFilter;
import dev.silencebound.maxtech.storage.port.client.PortScreen;
import dev.silencebound.maxtech.storage.terminal.filter.client.ViewFilterScreen;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import org.jspecify.annotations.Nullable;

/**
 * EMI's ingredients dragged onto Storage's ghost slots, the counterpart of the JEI and REI ghost targets: the pattern
 * terminal's draft slots, the encoding terminal's cells, the request board's request slot, a port's filter slots and
 * the view filter's entries. With Mekanism, its chemicals (EMI stacks keyed by the chemical) set filter entries and
 * draft slots too. Only the key travels; no item moves.
 */
final class EmiGhostTargets {
    private static final boolean MEKANISM = ModList.get().isLoaded(ChemicalCellContent.MEKANISM);
    private static final int HIGHLIGHT = 0x6646B2BD;

    private EmiGhostTargets() {
    }

    static void register(EmiRegistry registry) {
        registry.addDragDropHandler(BoardScreen.class, new Targets<BoardScreen>() {
            @Override
            List<Drop> drops(BoardScreen screen, EmiIngredient dragged) {
                if (StorageKeys.inner(key(dragged)) instanceof ItemKey item) {
                    return List.of(new Drop(screen.requestSlotArea(), () -> screen.pick(item)));
                }
                return List.of();
            }
        });
        registry.addDragDropHandler(EncodingTerminalScreen.class, new Targets<EncodingTerminalScreen>() {
            @Override
            List<Drop> drops(EncodingTerminalScreen screen, EmiIngredient dragged) {
                List<Drop> drops = new ArrayList<>();
                StoredKey<?> key = key(dragged);
                if (key != null) {
                    for (EncodingTerminalScreen.DropTarget cell : screen.dropTargets()) {
                        drops.add(new Drop(cell.area(), () -> screen.drop(cell.cell(), key)));
                    }
                }
                return drops;
            }
        });
        registry.addExclusionArea(EncodingTerminalScreen.class, (screen, add) -> {
            for (Rect2i area : screen.extraAreas()) {
                add.accept(new Bounds(area.getX(), area.getY(), area.getWidth(), area.getHeight()));
            }
        });
        registry.addDragDropHandler(ViewFilterScreen.class, new Targets<ViewFilterScreen>() {
            @Override
            List<Drop> drops(ViewFilterScreen screen, EmiIngredient dragged) {
                List<Drop> drops = new ArrayList<>();
                StoredKey<?> key = key(dragged);
                for (int index = 0; key != null && index < CellFilter.SIZE; index++) {
                    int target = index;
                    drops.add(new Drop(screen.entryArea(index), () -> screen.dropOnEntry(target, key)));
                }
                return drops;
            }
        });
        registry.addDragDropHandler(PortScreen.class, new Targets<PortScreen>() {
            @Override
            List<Drop> drops(PortScreen screen, EmiIngredient dragged) {
                List<Drop> drops = new ArrayList<>();
                ItemStack ghost = ghost(dragged);
                for (int slot = 0; !ghost.isEmpty() && slot < PortFilter.SIZE; slot++) {
                    int target = slot;
                    drops.add(new Drop(screen.filterSlotArea(slot), () -> screen.dropOnFilter(target, ghost)));
                }
                return drops;
            }
        });
    }

    /** The key an ingredient stands for: the first item, fluid or chemical it shows; null for anything else. */
    static @Nullable StoredKey<?> key(EmiIngredient ingredient) {
        for (EmiStack stack : ingredient.getEmiStacks()) {
            StoredKey<?> key = EmiRecipeInputs.key(stack);
            if (key == null && MEKANISM && !stack.isEmpty()) {
                key = ChemicalIngredients.key(stack.getKey());
            }
            if (key != null) {
                return key;
            }
        }
        return null;
    }

    /**
     * What a port filter slot holds for an ingredient: the item, a fluid's filled bucket, another kind's ghost
     * ({@link FilterKeys#slotStack}); empty for the rest.
     */
    static ItemStack ghost(EmiIngredient ingredient) {
        StoredKey<?> key = key(ingredient);
        return key == null ? ItemStack.EMPTY : FilterKeys.slotStack(key);
    }

    private record Drop(Rect2i area, Runnable apply) {
        boolean contains(int x, int y) {
            return area.contains(x, y);
        }
    }

    private abstract static class Targets<S extends Screen> implements EmiDragDropHandler<S> {
        abstract List<Drop> drops(S screen, EmiIngredient dragged);

        @Override
        public boolean dropStack(S screen, EmiIngredient dragged, int x, int y) {
            for (Drop drop : drops(screen, dragged)) {
                if (drop.contains(x, y)) {
                    drop.apply().run();
                    return true;
                }
            }
            return false;
        }

        @Override
        public void render(S screen, EmiIngredient dragged, GuiGraphics graphics, int mouseX, int mouseY, float delta) {
            for (Drop drop : drops(screen, dragged)) {
                Rect2i area = drop.area();
                graphics.fill(area.getX(), area.getY(), area.getX() + area.getWidth(), area.getY() + area.getHeight(),
                        HIGHLIGHT);
            }
        }
    }
}
