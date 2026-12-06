package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import dev.silencebound.maxtech.farms.specimen.SpecimenKind;
import dev.silencebound.maxtech.farms.specimen.SpecimenTooltip;
import dev.silencebound.maxtech.farms.specimen.SpecimenTrait;
import dev.silencebound.maxtech.lib.api.text.TooltipIcon;
import dev.silencebound.maxtech.lib.api.text.TooltipLayout;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.jspecify.annotations.Nullable;

/** A cow specimen's tooltip is a card: the cow's portrait, its class tag, four meters and a chip per trait. */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class SpecimenCardGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_7x2x3");
    private static final String NAME = "sampler_specimen_card";

    private SpecimenCardGameTests() {
    }

    @SubscribeEvent
    static void registerFunctions(RegisterEvent event) {
        event.register(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(NAME), () -> SpecimenCardGameTests::card);
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechFarms.id("specimen_card"));
        event.registerTest(MaxtechFarms.id(NAME),
                new FunctionGameTestInstance(
                        ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(NAME)),
                        new TestData<>(environment, STRUCTURE, 20, 0, true)));
    }

    private static void card(GameTestHelper helper) {
        Specimen cow = new Specimen(SpecimenKind.MOB, ResourceLocation.withDefaultNamespace("cow"), 3, 4, 2, 5,
                EnumSet.of(SpecimenTrait.LUCKY, SpecimenTrait.HARDY), 0, 0);
        ItemStack stack = SpecimenItem.of(cow);
        TooltipLayout layout = SpecimenTooltip.card(cow, stack).build();
        helper.assertTrue(layout.portrait().isPresent(), "portrait");
        helper.assertValueEqual(layout.portrait().orElseThrow().entity().orElse(null), EntityType.COW, "portrait mob");
        TooltipLayout.@Nullable Tag tag = null;
        TooltipLayout.@Nullable Chips chips = null;
        List<Integer> lit = new ArrayList<>();
        List<String> values = new ArrayList<>();
        for (TooltipLayout.Row row : layout.rows(0)) {
            if (row instanceof TooltipLayout.Tag t) {
                tag = t;
            } else if (row instanceof TooltipLayout.Meter m) {
                helper.assertValueEqual(m.cells(), 10, "meter cells");
                lit.add(m.lit());
                values.add(m.value() == null ? "" : m.value().getString());
            } else if (row instanceof TooltipLayout.Chips c) {
                chips = c;
            }
        }
        if (tag == null || chips == null) {
            helper.fail("class tag or trait chips missing");
            return;
        }
        helper.assertValueEqual(tag.argb(), 0xFF55FF55, "class I colour");
        helper.assertValueEqual(lit, List.of(3, 4, 2, 5), "lit cells (stability, growth, gain, strength)");
        helper.assertValueEqual(values, List.of("3", "4", "2", "5"), "meter numbers (stability first)");
        helper.assertValueEqual(chips.chips().size(), 2, "chips");
        boolean clover = false;
        boolean shield = false;
        for (var chip : chips.chips()) {
            clover |= chip.icon().orElse(null) == TooltipIcon.CLOVER;
            shield |= chip.icon().orElse(null) == TooltipIcon.SHIELD;
        }
        helper.assertTrue(clover, "lucky clover");
        helper.assertTrue(shield, "hardy shield");
        helper.succeed();
    }
}
