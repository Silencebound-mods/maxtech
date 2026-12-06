package dev.silencebound.maxtech.farms.specimen;

import dev.silencebound.maxtech.farms.registry.FarmsContent;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import org.jspecify.annotations.Nullable;

/** A specimen of a mob (later also crops, saplings, animals, minerals); its data is {@link Specimen}. */
public class SpecimenItem extends Item {
    public static final int MAX_STACK = 16;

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

    /** The sampled thing's name: the mob's name for a mob, otherwise its id. */
    public static Component targetName(Specimen specimen) {
        if (specimen.kind() == SpecimenKind.MOB) {
            EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(specimen.target()).orElse(null);
            if (type != null) {
                return type.getDescription();
            }
        }
        return Component.literal(specimen.target().toString());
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
        SpecimenTooltip.card(specimen, stack).appendTo(portLines::add);
    }
}
