package dev.silencebound.maxtech.farms.material;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

/**
 * The crystal seed every bed's crystals drop (FM4 item 2). In a mineral vat's Culture slot it stays and grows a
 * cultured crystal each cycle, picked by the medium tier in the lab's tank (FM4 item 9); the tooltip says which.
 */
public final class CrystalSeedItem extends Item {
    /** "Grows in a mineral vat:". */
    public static final String GROWS_KEY = "item.maxtech_farms.crystal_seed.grows";
    /** One line per tier: "Basic medium: Dull Crystal" and so on, with the tier's name as the key's last part. */
    public static final String TIER_KEY = "item.maxtech_farms.crystal_seed.tier.";

    public CrystalSeedItem(Properties properties) {
        super(properties);
    }

    @Override
    @SuppressWarnings("deprecation") // overriding is intended; only calling it is deprecated
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> portLines,
            TooltipFlag flag) {
        portLines.add(Component.translatable(GROWS_KEY).withStyle(ChatFormatting.GRAY));
        for (String tier : new String[]{"basic", "enriched", "advanced"}) {
            portLines.add(Component.translatable(TIER_KEY + tier).withStyle(ChatFormatting.DARK_GRAY));
        }
    }
}
