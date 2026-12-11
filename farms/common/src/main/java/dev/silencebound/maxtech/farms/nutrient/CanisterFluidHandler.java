package dev.silencebound.maxtech.farms.nutrient;

import dev.silencebound.maxtech.farms.registry.FarmsContent;
import net.minecraft.core.component.DataComponents;
// PLATFORM-LEAK: NeoForge's item-held fluid handler; the canister's fluid item capability.
import net.neoforged.neoforge.fluids.SimpleFluidContent;
// PLATFORM-LEAK: see above.
import dev.silencebound.maxtech.lib.shim.transfer.access.ItemAccess;
// PLATFORM-LEAK: see above.
import dev.silencebound.maxtech.lib.shim.transfer.fluid.FluidResource;
// PLATFORM-LEAK: see above.
import dev.silencebound.maxtech.lib.shim.transfer.fluid.ItemAccessFluidHandler;
// PLATFORM-LEAK: see above.
import dev.silencebound.maxtech.lib.shim.transfer.item.ItemResource;
import org.jspecify.annotations.Nullable;

/**
 * The fluid handler of a canister: one tank of {@code capacity} mB that takes only nutrient media
 * ({@link NutrientTags#MEDIA}) and nucleotide gel ({@link NutrientTags#GEL}), in any amount. A canister that runs empty
 * loses its content component and its stack size override, so it stacks with fresh ones again; a filled one holds a
 * single item.
 */
public final class CanisterFluidHandler extends ItemAccessFluidHandler {
    public CanisterFluidHandler(ItemAccess access, int capacity) {
        super(access, FarmsContent.CANISTER_FLUID.get(), capacity);
    }

    @Override
    public boolean isValid(int index, FluidResource resource) {
        return super.isValid(index, resource)
                && (resource.getFluid().is(NutrientTags.MEDIA) || resource.getFluid().is(NutrientTags.GEL));
    }

    @Override
    protected @Nullable ItemResource update(ItemResource accessResource, int index, FluidResource newResource,
            int newAmount) {
        if (newAmount <= 0 || newResource.isEmpty()) {
            // Back to a fresh canister: setting the prototype's own stack size leaves no patch entry behind.
            return accessResource.without(component).with(DataComponents.MAX_STACK_SIZE, CanisterItem.EMPTY_STACK);
        }
        return accessResource.with(component, SimpleFluidContent.copyOf(newResource.toStack(newAmount)))
                .with(DataComponents.MAX_STACK_SIZE, 1);
    }
}
