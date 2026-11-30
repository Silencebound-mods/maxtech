package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.neoforge.compat.kubejs.StorageRecipeSchemas;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Every Storage recipe type has a KubeJS schema. KubeJS is not in the test run, so this holds the schema list the
 * plugin registers ({@link StorageRecipeSchemas}) against the recipe type registry, both ways.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class KubeJSSchemaGameTests {
    private static final String NAME = "kubejs_schemas_cover_recipe_types";

    static {
        StorageTests.function(NAME, KubeJSSchemaGameTests::schemasCoverRecipeTypes);
    }

    private KubeJSSchemaGameTests() {
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        var environment = event.registerEnvironment(MaxtechStorage.id("kubejs"));
        StorageTests.test(event, environment, NAME, StorageTests.SMALL, 20);
    }

    private static void schemasCoverRecipeTypes(GameTestHelper helper) {
        Set<ResourceLocation> types = new HashSet<>();
        for (ResourceLocation id : BuiltInRegistries.RECIPE_TYPE.keySet()) {
            if (id.getNamespace().equals(MaxtechStorage.MOD_ID)) {
                types.add(id);
            }
        }
        Set<ResourceLocation> schemas = Set.copyOf(StorageRecipeSchemas.MACHINE_RECIPES);
        helper.assertTrue(!types.isEmpty(), "Storage registers no recipe types");
        helper.assertTrue(types.equals(schemas),
                "Recipe types " + types + " and KubeJS schemas " + schemas + " differ");
        helper.assertTrue(StorageTests.uncoveredSerializers(schemas).isEmpty(),
                "Recipe serializers without a KubeJS schema or an entry in StorageTests.SERIALIZERS_WITHOUT_OWN_TYPE: "
                        + StorageTests.uncoveredSerializers(schemas));
        helper.succeed();
    }
}
