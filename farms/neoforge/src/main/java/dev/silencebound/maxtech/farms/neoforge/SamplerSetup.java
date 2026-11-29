package dev.silencebound.maxtech.farms.neoforge;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.farms.sampler.SamplerItem;
import dev.silencebound.maxtech.farms.sampler.SamplerUpgrades;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import dev.silencebound.maxtech.lib.shim.transfer.bridge.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.event.ItemAttributeModifierEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/** Loader glue for the sampler: FE charging, sampling ahead of a mob's own interaction, the creative tab. */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
final class SamplerSetup {
    private static final ResourceLocation RANGE_MODIFIER = MaxtechFarms.id("sampler_range_upgrade");

    private SamplerSetup() {
    }

    @SubscribeEvent
    static void registerCapabilities(RegisterCapabilitiesEvent event) {
        event.registerItem(Capabilities.Energy.ITEM, (stack, access) -> new SamplerEnergyHandler(access),
                FarmsContent.SAMPLER.get());
    }

    /**
     * The range upgrade as an interaction range bonus while the sampler is in a hand, so vanilla's own targeting, the
     * reach check and the screen's range all follow it. Computed from the tier and config on each query, never stored
     * on the stack.
     */
    @SubscribeEvent
    static void rangeUpgrade(ItemAttributeModifierEvent event) {
        ItemStack stack = event.getItemStack();
        if (!(stack.getItem() instanceof SamplerItem)) {
            return;
        }
        int tier = SamplerUpgrades.tier(stack, SamplerUpgrades.Kind.RANGE);
        if (tier > 0) {
            event.addModifier(Attributes.ENTITY_INTERACTION_RANGE, new AttributeModifier(RANGE_MODIFIER,
                    SamplerUpgrades.rangeBonusPercent(tier) / 100.0, AttributeModifier.Operation.ADD_MULTIPLIED_BASE),
                    EquipmentSlotGroup.HAND);
        }
    }

    /**
     * Villagers trade and horses mount on use; once sampling starts it wins over that. A refused sample passes, so the
     * entity's own interaction still happens.
     */
    @SubscribeEvent
    static void interactEntity(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getItemStack().getItem() instanceof SamplerItem)) {
            return;
        }
        InteractionResult result = SamplerItem.startSampling(event.getEntity(), event.getHand(), event.getTarget(),
                true);
        if (result.consumesAction()) {
            event.setCancellationResult(result);
            event.setCanceled(true);
        }
    }
}
