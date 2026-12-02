package dev.silencebound.maxtech.lib.viewer;

import dev.silencebound.maxtech.lib.api.recipe.ResourceInput;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;

/** Fluid lookups the recipe viewer pages share. */
public final class ViewerFluids {
    private ViewerFluids() {
    }

    /**
     * The source fluids a tank input accepts: its one resource, or every fluid in its tag. Empty for an input of
     * another kind.
     */
    public static List<Fluid> candidates(ResourceInput input) {
        List<Fluid> fluids = new ArrayList<>();
        if (input.kind() != ResourceTypes.FLUID) {
            return fluids;
        }
        if (input.resource().isPresent()) {
            if (input.resource().get().key() instanceof FluidKey key) {
                fluids.add(key.fluid());
            }
            return fluids;
        }
        for (Fluid fluid : BuiltInRegistries.FLUID) {
            if (!fluid.equals(Fluids.EMPTY) && fluid.defaultFluidState().isSource()
                    && input.test(new StoredKey<>(ResourceTypes.FLUID, FluidKey.of(fluid)))) {
                fluids.add(fluid);
            }
        }
        return fluids;
    }
}
