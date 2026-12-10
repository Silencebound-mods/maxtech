package dev.silencebound.maxtech.farms.specimen;

import dev.silencebound.maxtech.farms.lab.MobDrops;
import dev.silencebound.maxtech.farms.material.LivingSpecimenBlock;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.farms.research.FarmsGate;
import dev.silencebound.maxtech.farms.research.FarmsGates;
import dev.silencebound.maxtech.lib.api.text.TooltipBuilder;
import java.util.List;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import org.jspecify.annotations.Nullable;

/** A specimen of a mob or a mineral (later also crops, saplings, animals); its data is {@link Specimen}. */
public class SpecimenItem extends Item {
    public static final int MAX_STACK = 16;
    /** Lang key prefix of a bed's mineral name: {@code specimen.maxtech_farms.mineral.cinderite}, "Cinderite". */
    public static final String MINERAL_KEY = "specimen.maxtech_farms.mineral.";

    public SpecimenItem(Item.Properties properties) {
        super(properties);
    }

    /** A specimen item carrying {@code specimen}. */
    public static ItemStack of(Specimen specimen) {
        ItemStack stack = new ItemStack(FarmsContent.SPECIMEN.get());
        stack.set(FarmsContent.SPECIMEN_DATA.get(), specimen);
        return stack;
    }

    /** The specimen data on {@code stack}, or null for a blank specimen item. */
    public static @Nullable Specimen data(ItemStack stack) {
        return stack.get(FarmsContent.SPECIMEN_DATA.get());
    }

    /**
     * The sampled thing's name: the mob's name for a mob or an animal; for a mineral its bed's mineral ("Cinderite"),
     * or the block's name for a block of no bed; for a crop or sapling the plant block's name ("Wheat Crops");
     * otherwise its id.
     */
    public static Component targetName(Specimen specimen) {
        if (specimen.kind() == SpecimenKind.MOB || specimen.kind() == SpecimenKind.ANIMAL) {
            EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(specimen.target()).orElse(null);
            if (type != null) {
                return type.getDescription();
            }
        } else if (specimen.kind() == SpecimenKind.MINERAL) {
            return mineralName(specimen.target());
        } else if (specimen.kind() == SpecimenKind.CROP || specimen.kind() == SpecimenKind.SAPLING) {
            Block block = BuiltInRegistries.BLOCK.getOptional(specimen.target()).orElse(null);
            if (block != null && !block.defaultBlockState().isAir()) {
                return block.getName();
            }
        }
        return Component.literal(specimen.target().toString());
    }

    /** A mineral specimen's name from its target: its bed's mineral, the block's or the item's name, or the id. */
    public static Component mineralName(ResourceLocation target) {
        Block block = BuiltInRegistries.BLOCK.getOptional(target).orElse(null);
        if (block instanceof LivingSpecimenBlock living) {
            return Component.translatable(MINERAL_KEY + living.bed().getSerializedName());
        }
        if (block != null && !block.defaultBlockState().isAir()) {
            return block.getName();
        }
        // A mineral vat's crystal seed shows the crystal it grows, an item.
        if (BuiltInRegistries.ITEM.containsKey(target)) {
            return BuiltInRegistries.ITEM.get(target).getDescription();
        }
        return Component.literal(target.toString());
    }

    @Override
    public Component getName(ItemStack stack) {
        Specimen specimen = data(stack);
        return specimen == null
                ? super.getName(stack)
                : Component.translatable("item.maxtech_farms.specimen.named", targetName(specimen));
    }

    @Override
    @SuppressWarnings("deprecation") // overriding is intended; only calling it is deprecated
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> portLines,
            TooltipFlag flag) {
        Specimen specimen = data(stack);
        if (specimen == null) {
            return;
        }
        Level level = context.level();
        tooltip(specimen, stack, level != null && level.isClientSide() ? level.registryAccess() : null)
                .appendTo(portLines::add);
    }

    /**
     * The tooltip of {@code stack}, a specimen of {@code specimen}. On the client ({@code client} its registries) the
     * card also shows a mob's drops as the server sent them ({@link MobDrops}) and, from the team's research snapshot,
     * the class research it still needs; elsewhere (null) just the card. Client thread when {@code client} is set.
     */
    public static TooltipBuilder tooltip(Specimen specimen, ItemStack stack, @Nullable RegistryAccess client) {
        if (client != null && specimen.kind() == SpecimenKind.MINERAL) {
            return SpecimenTooltip.card(specimen, stack, MobDrops.known(specimen.target()), false);
        }
        if (client == null || specimen.kind() != SpecimenKind.MOB) {
            return SpecimenTooltip.card(specimen, stack);
        }
        DangerClass danger = DangerClasses.of(specimen.target()).orElse(null);
        FarmsGate gate = danger == null ? null : FarmsGates.ofClass(danger);
        boolean locked = gate != null && gate.missingOnClient(client).isPresent();
        return SpecimenTooltip.card(specimen, stack, MobDrops.known(specimen.target()), locked);
    }
}
