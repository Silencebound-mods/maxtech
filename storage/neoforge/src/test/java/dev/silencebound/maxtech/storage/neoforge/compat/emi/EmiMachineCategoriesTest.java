package dev.silencebound.maxtech.storage.neoforge.compat.emi;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.emi.emi.api.EmiRegistry;
import dev.emi.emi.api.recipe.EmiRecipeCategory;
import dev.silencebound.maxtech.storage.neoforge.compat.viewer.StorageRecipeViews;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** {@link EmiMachineCategories}: every Storage processing machine gets an EMI category and a workstation. */
class EmiMachineCategoriesTest {
    @Test
    void everyProcessingMachineGetsACategoryAndItsWorkstation() {
        List<EmiRecipeCategory> categories = new ArrayList<>();
        List<EmiRecipeCategory> workstations = new ArrayList<>();
        EmiRegistry registry = (EmiRegistry) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{EmiRegistry.class}, (proxy, method, args) -> {
                    if (method.getName().equals("addCategory")) {
                        categories.add((EmiRecipeCategory) args[0]);
                    } else if (method.getName().equals("addWorkstation")) {
                        workstations.add((EmiRecipeCategory) args[0]);
                    }
                    return null;
                });
        EmiMachineCategories.register(registry, kind -> List.of());
        List<StorageRecipeViews.Category> expected = StorageRecipeViews.categories();
        assertTrue(expected.size() >= 3, "the lithograph, fabricator and assembler at least");
        assertEquals(expected.size(), categories.size());
        for (int i = 0; i < expected.size(); i++) {
            assertEquals(expected.get(i).id(), categories.get(i).getId());
            assertTrue(workstations.contains(categories.get(i)), "the machine is its category's workstation");
        }
    }
}
