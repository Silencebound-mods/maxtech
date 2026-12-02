package dev.silencebound.maxtech.storage.neoforge.compat.jei;

import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.storage.board.client.BoardScreen;
import dev.silencebound.maxtech.storage.crafting.terminal.PatternPanel;
import dev.silencebound.maxtech.storage.cell.CellFilter;
import dev.silencebound.maxtech.storage.cell.FilterKeys;
import dev.silencebound.maxtech.storage.neoforge.compat.mekanism.ChemicalCellContent;
import dev.silencebound.maxtech.storage.neoforge.compat.mekanism.ChemicalIngredients;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.port.PortFilter;
import dev.silencebound.maxtech.storage.port.client.PortScreen;
import dev.silencebound.maxtech.storage.terminal.client.TerminalScreen;
import dev.silencebound.maxtech.storage.terminal.filter.client.ViewFilterScreen;
import dev.silencebound.maxtech.storage.tool.wheel.WheelPins;
import dev.silencebound.maxtech.storage.tool.wheel.client.WheelScreen;
import dev.silencebound.maxtech.storage.crafting.book.client.RecipeEditorScreen;
import java.util.ArrayList;
import java.util.List;
import mezz.jei.api.gui.handlers.IGhostIngredientHandler;
import mezz.jei.api.ingredients.ITypedIngredient;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.fluids.FluidStack;
import org.jspecify.annotations.Nullable;

/**
 * JEI's ingredients dragged onto Storage's ghost slots: the pattern terminal's draft slots (an item or a fluid sets the
 * slot, B09 item 30), the request board's request slot (an item picks what to ask for), a port's filter slots and the
 * view filter's entries (an item or a fluid sets the entry, B09 item 24). With Mekanism, its chemicals (JEI shows them
 * as Mekanism's chemical stacks) set filter entries and draft slots too. Only the key travels; no item moves.
 */
final class GhostTargets {
    private static final boolean MEKANISM = ModList.get().isLoaded(ChemicalCellContent.MEKANISM);

    private GhostTargets() {
    }

    /** The view filter's nine entries. */
    static final class ViewFilter implements IGhostIngredientHandler<ViewFilterScreen> {
        @Override
        public <I> List<Target<I>> getTargetsTyped(ViewFilterScreen gui, ITypedIngredient<I> ingredient,
                boolean doStart) {
            List<Target<I>> targets = new ArrayList<>(CellFilter.SIZE);
            if (key(ingredient.getIngredient()) == null) {
                return targets;
            }
            for (int index = 0; index < CellFilter.SIZE; index++) {
                Rect2i area = gui.entryArea(index);
                int target = index;
                targets.add(new Target<>() {
                    @Override
                    public Rect2i getArea() {
                        return area;
                    }

                    @Override
                    public void accept(I dropped) {
                        StoredKey<?> key = key(dropped);
                        if (key != null) {
                            gui.dropOnEntry(target, key);
                        }
                    }
                });
            }
            return targets;
        }

        @Override
        public void onComplete() {
        }
    }

    /** The key an ingredient stands for: an item, a fluid or a chemical, one of it; null for anything else. */
    private static @Nullable StoredKey<?> key(Object ingredient) {
        if (MEKANISM) {
            StoredKey<?> chemical = ChemicalIngredients.key(ingredient);
            if (chemical != null) {
                return chemical;
            }
        }
        if (ingredient instanceof ItemStack stack && !stack.isEmpty()) {
            return StorageKeys.of(ItemKey.of(stack.copyWithCount(1)));
        }
        if (ingredient instanceof FluidStack fluid && !fluid.isEmpty()) {
            return StorageKeys.of(FluidKey.of(fluid.getFluid(), fluid.getComponentsPatch()));
        }
        return null;
    }

    /** The request wheel's slots: an item dropped on one is pinned. */
    static final class Wheel implements IGhostIngredientHandler<WheelScreen> {
        @Override
        public <I> List<Target<I>> getTargetsTyped(WheelScreen gui, ITypedIngredient<I> ingredient, boolean doStart) {
            List<Target<I>> targets = new ArrayList<>(WheelPins.SLOTS);
            if (StorageKeys.item(key(ingredient.getIngredient())) == null) {
                return targets;
            }
            for (int slot = 0; slot < WheelPins.SLOTS; slot++) {
                Rect2i area = gui.slotArea(slot);
                int target = slot;
                targets.add(new Target<>() {
                    @Override
                    public Rect2i getArea() {
                        return area;
                    }

                    @Override
                    public void accept(I dropped) {
                        if (StorageKeys.inner(key(dropped)) instanceof ItemKey item) {
                            gui.dropOnSlot(target, item);
                        }
                    }
                });
            }
            return targets;
        }

        @Override
        public void onComplete() {
        }
    }

    /** The recipe editor's slots its mode shows: an item or a fluid sets the slot. */
    static final class Editor implements IGhostIngredientHandler<RecipeEditorScreen> {
        @Override
        public <I> List<Target<I>> getTargetsTyped(RecipeEditorScreen gui, ITypedIngredient<I> ingredient,
                boolean doStart) {
            List<Target<I>> targets = new ArrayList<>();
            if (key(ingredient.getIngredient()) == null) {
                return targets;
            }
            for (RecipeEditorScreen.DropTarget slot : gui.dropTargets()) {
                targets.add(new Target<>() {
                    @Override
                    public Rect2i getArea() {
                        return slot.area();
                    }

                    @Override
                    public void accept(I dropped) {
                        StoredKey<?> key = key(dropped);
                        if (key != null) {
                            gui.drop(slot.slot(), key);
                        }
                    }
                });
            }
            return targets;
        }

        @Override
        public void onComplete() {
        }
    }

    /** The pattern terminal's draft slots the draft's mode uses. */
    static final class Pattern implements IGhostIngredientHandler<TerminalScreen> {
        @Override
        public <I> List<Target<I>> getTargetsTyped(TerminalScreen gui, ITypedIngredient<I> ingredient,
                boolean doStart) {
            List<Target<I>> targets = new ArrayList<>();
            if (key(ingredient.getIngredient()) == null) {
                return targets;
            }
            for (int slot = 0; slot < PatternPanel.SLOTS; slot++) {
                Rect2i area = gui.patternSlotArea(slot);
                if (area != null) {
                    int target = slot;
                    targets.add(new Target<>() {
                        @Override
                        public Rect2i getArea() {
                            return area;
                        }

                        @Override
                        public void accept(I dropped) {
                            StoredKey<?> key = key(dropped);
                            if (key != null) {
                                gui.dropOnPattern(target, key);
                            }
                        }
                    });
                }
            }
            return targets;
        }

        @Override
        public void onComplete() {
        }
    }

    /** The request board's request slot: an item to ask for. */
    static final class Board implements IGhostIngredientHandler<BoardScreen> {
        @Override
        public <I> List<Target<I>> getTargetsTyped(BoardScreen gui, ITypedIngredient<I> ingredient, boolean doStart) {
            List<Target<I>> targets = new ArrayList<>(1);
            if (StorageKeys.item(key(ingredient.getIngredient())) == null) {
                return targets;
            }
            Rect2i area = gui.requestSlotArea();
            targets.add(new Target<>() {
                @Override
                public Rect2i getArea() {
                    return area;
                }

                @Override
                public void accept(I dropped) {
                    if (StorageKeys.inner(key(dropped)) instanceof ItemKey item) {
                        gui.pick(item);
                    }
                }
            });
            return targets;
        }

        @Override
        public void onComplete() {
        }
    }

    /** A port's filter slots (B09 item 18): an item names itself, a fluid its filled bucket, a chemical a ghost. */
    static final class Port implements IGhostIngredientHandler<PortScreen> {
        @Override
        public <I> List<Target<I>> getTargetsTyped(PortScreen gui, ITypedIngredient<I> ingredient, boolean doStart) {
            List<Target<I>> targets = new ArrayList<>(PortFilter.SIZE);
            if (ghost(ingredient.getIngredient()).isEmpty()) {
                return targets;
            }
            for (int slot = 0; slot < PortFilter.SIZE; slot++) {
                Rect2i area = gui.filterSlotArea(slot);
                int target = slot;
                targets.add(new Target<>() {
                    @Override
                    public Rect2i getArea() {
                        return area;
                    }

                    @Override
                    public void accept(I dropped) {
                        gui.dropOnFilter(target, ghost(dropped));
                    }
                });
            }
            return targets;
        }

        /**
         * What a filter slot holds for an ingredient: the item, a fluid's filled bucket, a chemical's ghost
         * ({@link FilterKeys#slotStack}); empty for anything else.
         */
        private static ItemStack ghost(Object ingredient) {
            if (ingredient instanceof ItemStack stack && !stack.isEmpty()) {
                return stack.copyWithCount(1);
            }
            if (ingredient instanceof FluidStack fluid && !fluid.isEmpty()) {
                return new ItemStack(fluid.getFluid().getBucket());
            }
            StoredKey<?> key = key(ingredient);
            return key == null ? ItemStack.EMPTY : FilterKeys.slotStack(key);
        }

        @Override
        public void onComplete() {
        }
    }
}
