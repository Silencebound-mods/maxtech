package dev.silencebound.maxtech.farms.neoforge.client;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.material.BedContent;
import dev.silencebound.maxtech.farms.material.MineralBed;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import dev.silencebound.maxtech.farms.specimen.SpecimenKind;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.IItemDecorator;
import net.neoforged.neoforge.client.event.RegisterItemDecorationsEvent;

/**
 * Draws a mineral specimen's bed ore (a crystal seed's seed) small in the corner of the specimen item, so the vial
 * tells the minerals apart in a slot or the inventory. Mob specimens keep the plain vial. Client render thread only.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID, value = Dist.CLIENT)
final class SpecimenDecorator implements IItemDecorator {
    private static final float SCALE = 0.5F;
    private static final Map<MineralBed, ItemStack> ORES = new EnumMap<>(MineralBed.class);

    private SpecimenDecorator() {
    }

    @SubscribeEvent
    static void register(RegisterItemDecorationsEvent event) {
        event.register(FarmsContent.SPECIMEN.get(), new SpecimenDecorator());
    }

    @Override
    public boolean render(GuiGraphics graphics, Font font, ItemStack stack, int x, int y) {
        Specimen specimen = SpecimenItem.data(stack);
        if (specimen == null || specimen.kind() != SpecimenKind.MINERAL) {
            return false;
        }
        ItemStack badge = badge(specimen);
        if (badge.isEmpty()) {
            return false;
        }
        graphics.pose().pushPose();
        graphics.pose().translate(x + 8, y + 8, 100);
        graphics.pose().scale(SCALE, SCALE, 1);
        graphics.renderFakeItem(badge, 0, 0);
        graphics.pose().popPose();
        return true;
    }

    private static ItemStack badge(Specimen specimen) {
        for (MineralBed bed : MineralBed.values()) {
            if (BedContent.specimen(bed).id().equals(specimen.target())) {
                return ORES.computeIfAbsent(bed, b -> new ItemStack(b.oreBlock()));
            }
        }
        Item item = BuiltInRegistries.ITEM.getOptional(specimen.target()).orElse(null);
        return item == null ? ItemStack.EMPTY : new ItemStack(item);
    }
}
