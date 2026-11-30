package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.lib.api.recipe.MachineRecipeType;
import dev.silencebound.maxtech.lib.api.recipe.MachineRecipeViews;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.resources.ResourceKey;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * Every recipe type and recipe serializer Farms registers is a machine recipe type that Lib shows in JEI and gives a
 * KubeJS schema, read from the registries so a new type without a registration fails here. Lib's plugins cover each
 * type registered with {@link MachineRecipeViews} (viewer page, sync) and each {@link MachineRecipeType} (schema).
 * Whether JEI really draws the category is not checked here: GameTests run on a server without JEI (JEI is client only
 * and never in a GameTest run), so Lib's plugin builds a category for exactly the registered types, which this test
 * pins, and the page itself is looked at with {@code -PwithJei=true}.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class RecipeViewerGameTests {
    private static final String NAME = "recipe_types_have_viewer_categories";
    /** A crafting recipe (vanilla's type, shown by the crafting viewers), not a machine recipe. */
    private static final ResourceLocation SAMPLER_UPGRADE = MaxtechFarms.id("sampler_upgrade");
    /** A shapeless crafting recipe with the config's count, which the crafting viewers show as any shapeless one. */
    private static final ResourceLocation VIAL = MaxtechFarms.id("vial");
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_7x2x3");

    private RecipeViewerGameTests() {
    }

    /** The test functions, registered on the mod bus; the GameTest source set only exists in dev runs. */
    @SubscribeEvent
    static void registerFunctions(RegisterEvent event) {
        event.register(dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION,
                MaxtechFarms.id(NAME), () -> (Consumer<GameTestHelper>) RecipeViewerGameTests::covered);
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechFarms.id("recipe_viewer"));
        event.registerTest(MaxtechFarms.id(NAME),
                new FunctionGameTestInstance(
                        ResourceKey.create(dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION,
                                MaxtechFarms.id(NAME)),
                        new TestData<>(environment, STRUCTURE, 20, 0, true)));
    }

    private static void covered(GameTestHelper helper) {
        Set<ResourceLocation> viewed = new HashSet<>();
        for (MachineRecipeType type : MachineRecipeType.all()) {
            if (type.id().getNamespace().equals(MaxtechFarms.MOD_ID)) {
                viewed.add(type.id());
                helper.assertTrue(MachineRecipeViews.isRegistered(type),
                        "recipe type " + type.id() + " is not registered with MachineRecipeViews");
                String key = "recipe_category." + type.id().getNamespace() + "." + type.id().getPath();
                helper.assertFalse(Component.translatable(key).getString().equals(key), "no title " + key);
                helper.assertTrue(BuiltInRegistries.RECIPE_TYPE.containsKey(type.id()),
                        "recipe type " + type.id() + " is not registered");
            }
        }
        helper.assertFalse(viewed.isEmpty(), "Farms defines no machine recipe type");
        for (ResourceLocation id : BuiltInRegistries.RECIPE_TYPE.keySet()) {
            if (id.getNamespace().equals(MaxtechFarms.MOD_ID)) {
                helper.assertTrue(viewed.contains(id),
                        "recipe type " + id + " is no MachineRecipeType, so it has no JEI category or KubeJS schema");
            }
        }
        for (ResourceLocation id : BuiltInRegistries.RECIPE_SERIALIZER.keySet()) {
            if (id.getNamespace().equals(MaxtechFarms.MOD_ID)) {
                helper.assertTrue(viewed.contains(id) || id.equals(SAMPLER_UPGRADE) || id.equals(VIAL),
                        "recipe serializer " + id + " has no recipe type of its own");
            }
        }
        helper.succeed();
    }
}
