package dev.silencebound.maxtech.farms.specimen;

import dev.silencebound.maxtech.farms.lab.DropSummary;
import dev.silencebound.maxtech.farms.lab.MobDrops;
import dev.silencebound.maxtech.farms.material.LivingSpecimenBlock;
import dev.silencebound.maxtech.farms.material.MineralBed;
import dev.silencebound.maxtech.lib.api.text.TooltipBuilder;
import dev.silencebound.maxtech.lib.api.text.TooltipChip;
import dev.silencebound.maxtech.lib.api.text.TooltipIcon;
import dev.silencebound.maxtech.lib.api.text.TooltipPortrait;
import dev.silencebound.maxtech.lib.api.text.Tooltips;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import org.jspecify.annotations.Nullable;

/**
 * A specimen's tooltip card: the sampled mob's portrait, a tag with its danger class, four 10-cell meters (Stability,
 * Growth, Gain, Strength) and a chip per trait. A mineral shows its living specimen block, a grey Mineral tag (minerals
 * have no danger class) and the dimension of its bed. A crop or sapling shows its plant fully grown and a grey Crop or
 * Sapling tag. An animal shows its portrait like a mob, with a grey Animal tag (no danger class). Other kinds (not
 * sampled yet) show their item and a grey kind tag. Pure; any thread.
 */
public final class SpecimenTooltip {
    private static final int[] CLASS_COLOURS = {0x55FF55, 0xFFFF55, 0xFFAA00, 0xFF5555, 0xFF55FF};
    private static final int KIND_COLOUR = 0xAAAAAA;
    /** Lang key prefix of a mineral's bed line: {@code tooltip.maxtech_farms.specimen.bed.nether}, "Nether bed". */
    public static final String BED_KEY = "tooltip.maxtech_farms.specimen.bed.";
    private static final int STABILITY_COLOUR = 0x9B8CF0;
    private static final int GROWTH_COLOUR = 0x5CE08A;
    private static final int GAIN_COLOUR = 0xF0AA3C;
    private static final int STRENGTH_COLOUR = 0xE05A5A;
    private static final int CELLS = 10;

    private SpecimenTooltip() {
    }

    /** The tag colour (RGB) of a danger class. */
    public static int classColour(DangerClass danger) {
        return CLASS_COLOURS[danger.level() - 1];
    }

    /** The chip glyph of a trait. */
    public static TooltipIcon traitIcon(SpecimenTrait trait) {
        return switch (trait) {
            case LUCKY -> TooltipIcon.CLOVER;
            case FRUGAL -> TooltipIcon.COIN;
            case HARDY -> TooltipIcon.SHIELD;
        };
    }

    /** The chip colour (RGB) of a trait. */
    public static int traitColour(SpecimenTrait trait) {
        return switch (trait) {
            case LUCKY -> 0x55FF55;
            case FRUGAL -> 0x55FFFF;
            case HARDY -> 0xFFAA00;
        };
    }

    /** Lang key of the header over the drops: "Per cycle". */
    public static final String PER_CYCLE_KEY = "tooltip.maxtech_farms.specimen.per_cycle";
    /** Lang key of the header over the missing research: "Needs". */
    public static final String NEEDS_KEY = "tooltip.maxtech_farms.specimen.needs";
    /** Lang key of the class research a specimen needs: "%s researched", the class's name. */
    public static final String CLASS_RESEARCHED_KEY = "tooltip.maxtech_farms.specimen.class_researched";

    /** The card without drops or needs; see {@link #card(Specimen, ItemStack, List, boolean)}. */
    public static TooltipBuilder card(Specimen specimen, ItemStack self) {
        return card(specimen, self, List.of(), false);
    }

    /**
     * The card for {@code specimen}; {@code self} is the specimen item, shown when the sampled thing has no portrait of
     * its own. {@code drops} (one kill's in a vat, {@link MobDrops}) go under a "Per cycle" header, one row each with
     * its amount and chance; with {@code classLocked} (the viewer's team has not researched the mob's class) a "Needs"
     * header and a crossed "Class IV researched" line follow.
     */
    public static TooltipBuilder card(Specimen specimen, ItemStack self, List<DropSummary.Drop> drops,
            boolean classLocked) {
        TooltipBuilder tooltip = Tooltips.builder();
        DangerClass danger = specimen.kind() == SpecimenKind.MOB
                ? DangerClasses.of(specimen.target()).orElse(null)
                : null;
        tooltip.portrait(portrait(specimen, self));
        if (danger != null) {
            tooltip.tag(Component.translatable(danger.translationKey()), classColour(danger));
        } else {
            tooltip.tag(Component.translatable(specimen.kind().translationKey()), KIND_COLOUR);
        }
        MineralBed bed = bedOf(specimen);
        if (bed != null) {
            tooltip.line(Component.translatable(BED_KEY + bed.dimension()).withStyle(ChatFormatting.GOLD));
        }
        value(tooltip, "stability", specimen.stability(), STABILITY_COLOUR);
        value(tooltip, "growth", specimen.growth(), GROWTH_COLOUR);
        value(tooltip, "gain", specimen.gain(), GAIN_COLOUR);
        value(tooltip, "strength", specimen.strength(), STRENGTH_COLOUR);
        if (specimen.traits().isEmpty()) {
            tooltip.line(Component.translatable("tooltip.maxtech_farms.specimen.no_traits")
                    .withStyle(ChatFormatting.DARK_GRAY));
        } else {
            List<TooltipChip> chips = new ArrayList<>(specimen.traits().size());
            for (SpecimenTrait trait : specimen.traits()) {
                chips.add(TooltipChip.of(traitIcon(trait), Component.translatable(trait.translationKey()),
                        traitColour(trait)));
            }
            tooltip.chips(chips);
        }
        boolean header = false;
        for (DropSummary.Drop drop : drops) {
            ResourceLocation id = ResourceLocation.tryParse(drop.item());
            Item item = id == null ? null : BuiltInRegistries.ITEM.getOptional(id).orElse(null);
            ItemStack icon = item == null ? ItemStack.EMPTY : new ItemStack(item);
            if (item == null || icon.isEmpty()) {
                continue;
            }
            if (!header) {
                tooltip.header(Component.translatable(PER_CYCLE_KEY));
                header = true;
            }
            tooltip.drop(icon, item.getDescription(), drop.min(), drop.max(), drop.chance());
        }
        if (classLocked && danger != null) {
            tooltip.header(Component.translatable(NEEDS_KEY));
            tooltip.check(false,
                    Component.translatable(CLASS_RESEARCHED_KEY, Component.translatable(danger.translationKey())));
        }
        return tooltip;
    }

    private static void value(TooltipBuilder tooltip, String name, int value, int colour) {
        tooltip.meter(Component.translatable("tooltip.maxtech_farms.specimen." + name),
                Component.literal(Integer.toString(value)), value, CELLS, colour);
    }

    /** The bed of a mineral specimen whose target is a living specimen block; null for anything else. */
    private static @Nullable MineralBed bedOf(Specimen specimen) {
        if (specimen.kind() != SpecimenKind.MINERAL) {
            return null;
        }
        Block block = BuiltInRegistries.BLOCK.getOptional(specimen.target()).orElse(null);
        return block instanceof LivingSpecimenBlock living ? living.bed() : null;
    }

    private static TooltipPortrait portrait(Specimen specimen, ItemStack self) {
        if (specimen.kind() == SpecimenKind.MOB || specimen.kind() == SpecimenKind.ANIMAL) {
            EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(specimen.target()).orElse(null);
            if (type != null) {
                return TooltipPortrait.entity(type, self);
            }
        } else if (specimen.kind() == SpecimenKind.MINERAL) {
            Block block = BuiltInRegistries.BLOCK.getOptional(specimen.target()).orElse(null);
            if (block != null && !block.defaultBlockState().isAir()) {
                return TooltipPortrait.block(block.defaultBlockState());
            }
        } else if (specimen.kind() == SpecimenKind.CROP || specimen.kind() == SpecimenKind.SAPLING) {
            Block block = BuiltInRegistries.BLOCK.getOptional(specimen.target()).orElse(null);
            if (block != null && !block.defaultBlockState().isAir()) {
                return TooltipPortrait.block(Plants.grown(block));
            }
        } else {
            Item item = BuiltInRegistries.ITEM.getOptional(specimen.target()).orElse(null);
            if (item != null) {
                return TooltipPortrait.item(new ItemStack(item));
            }
        }
        return TooltipPortrait.item(self);
    }
}
