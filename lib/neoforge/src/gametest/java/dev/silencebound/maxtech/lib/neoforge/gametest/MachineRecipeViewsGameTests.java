package dev.silencebound.maxtech.lib.neoforge.gametest;

import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.api.recipe.MachineRecipeType;
import dev.silencebound.maxtech.lib.api.recipe.MachineRecipeViews;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.lib.platform.RegistryHelper;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;

/**
 * {@link MachineRecipeViews}: a type is registered once with its machine, a second registration is refused, lookups
 * answer for registered and unregistered types, and {@link MachineRecipeType#all()} lists the defined types. The
 * registry holds recipe types, so this is a GameTest rather than a JUnit test (a type needs Lib's registrars).
 */
@EventBusSubscriber(modid = MaxtechLib.MOD_ID)
public final class MachineRecipeViewsGameTests {
    private static final String NAME = "machine_recipe_views";
    private static final RegistryHelper.Registrar<Consumer<GameTestHelper>> FUNCTIONS = Platform.get().registry()
            .registrar(MaxtechLib.MOD_ID, dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION);

    static {
        FUNCTIONS.register(NAME, () -> MachineRecipeViewsGameTests::views);
    }

    private MachineRecipeViewsGameTests() {
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechLib.id("recipe_views"));
        ResourceLocation id = MaxtechLib.id(NAME);
        event.registerTest(id,
                new FunctionGameTestInstance(ResourceKey
                        .create(dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION, id),
                        new TestData<>(environment, LibGameTests.EMPTY_STRUCTURE, 20, 0, true)));
    }

    private static void views(GameTestHelper helper) {
        MachineRecipeType registered = MachineRecipeGameTests.TEST_MACHINE;
        MachineRecipeType other = MachineProcessGameTests.TYPE;
        helper.assertFalse(MachineRecipeViews.isRegistered(registered), "not registered before");
        helper.assertTrue(MachineRecipeViews.machine(registered).isEmpty(), "no machine before");
        MachineRecipeViews.register(registered, () -> Items.FURNACE);
        helper.assertTrue(MachineRecipeViews.isRegistered(registered), "registered after");
        helper.assertFalse(MachineRecipeViews.isRegistered(other), "another type stays unregistered");
        helper.assertTrue(MachineRecipeViews.machine(registered).orElseThrow().get().equals(Items.FURNACE),
                "the machine is the one registered");
        helper.assertTrue(MachineRecipeViews.entries().stream().anyMatch(entry -> entry.type().equals(registered)),
                "entries list the type");
        boolean refused = false;
        try {
            MachineRecipeViews.register(registered, () -> Items.STONE);
        } catch (IllegalStateException e) {
            refused = true;
        }
        helper.assertTrue(refused, "a second registration is refused");
        helper.assertTrue(MachineRecipeType.all().contains(registered) && MachineRecipeType.all().contains(other),
                "all() lists the defined types");
        helper.succeed();
    }
}
