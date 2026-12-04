package dev.silencebound.maxtech.storage.tool.settings;

import dev.silencebound.maxtech.storage.config.StorageServerConfig;
import dev.silencebound.maxtech.storage.network.NetworkAccess;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;

/**
 * The settings card (M6e): copies a device's settings and pastes them onto devices of the same kind. Used on a device
 * while empty, or on a device of another kind, it copies; used on a device of the card's kind it pastes, and sneak-used
 * it pastes along the row of such devices ({@link SettingsCards#pasteRow}, at most
 * {@code tools.settingsCard.rowLength}). Sneak-used in the air it forgets what it holds. Every copy and paste needs
 * full access to the device.
 */
public final class SettingsCardItem extends Item {
    public SettingsCardItem(Properties properties) {
        super(properties.stacksTo(1));
    }

    // PLATFORM-LEAK: NeoForge's IItemExtension hook; it runs before the device's own use, which would open its screen.
    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null) {
            return InteractionResult.PASS;
        }
        BlockPos pos = context.getClickedPos();
        BlockHitResult hit = new BlockHitResult(context.getClickLocation(), context.getClickedFace(), pos,
                context.isInside());
        return use(context.getLevel(), pos, hit, player, stack);
    }

    /** The card used on the block at {@code pos}; see the class comment. Both sides; changes only on the server. */
    public static InteractionResult use(Level level, BlockPos pos, BlockHitResult hit, Player player, ItemStack stack) {
        SettingsCopyable device = SettingsCards.at(level, pos, hit);
        if (device == null) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        CardSettings held = stack.get(SettingsCardContent.SETTINGS.get());
        boolean fits = held != null && SettingsCards.fits(device, held);
        if (held != null && !fits && player.isSecondaryUseActive()) {
            player.displayClientMessage(Component.translatable(SettingsCardContent.WRONG_KIND_KEY, kindName(held),
                    Component.translatable(DeviceSettings.storedKey(device.copyableSettings().kind()))), true);
            return InteractionResult.SUCCESS;
        }
        if (held == null || !fits) {
            if (!NetworkAccess.canConfigure(player, device)) {
                player.displayClientMessage(Component.translatable(SettingsCardContent.DENIED_KEY), true);
                return InteractionResult.SUCCESS;
            }
            CardSettings copied = SettingsCards.copy(device);
            stack.set(SettingsCardContent.SETTINGS.get(), copied);
            player.displayClientMessage(Component.translatable(SettingsCardContent.COPIED_KEY, kindName(copied)), true);
            return InteractionResult.SUCCESS;
        }
        if (player.isSecondaryUseActive()) {
            SettingsCards.Result result = SettingsCards.pasteRow(player, level, pos, hit.getDirection(), device, held,
                    StorageServerConfig.SETTINGS_CARD_ROW_LENGTH.getAsInt());
            player.displayClientMessage(result.denied() == 0
                    ? Component.translatable(SettingsCardContent.PASTED_ROW_KEY, result.pasted())
                    : Component.translatable(SettingsCardContent.PASTED_ROW_DENIED_KEY, result.pasted(),
                            result.denied()),
                    true);
            return InteractionResult.SUCCESS;
        }
        if (!NetworkAccess.canConfigure(player, device)) {
            player.displayClientMessage(Component.translatable(SettingsCardContent.DENIED_KEY), true);
            return InteractionResult.SUCCESS;
        }
        SettingsCards.paste(device, held);
        player.displayClientMessage(Component.translatable(SettingsCardContent.PASTED_KEY, kindName(held)), true);
        return InteractionResult.SUCCESS;
    }

    /** Sneak-use in the air empties the card. */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        return new InteractionResultHolder<>(portUse(level, player, hand), player.getItemInHand(hand));
    }

    private InteractionResult portUse(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!player.isSecondaryUseActive() || !stack.has(SettingsCardContent.SETTINGS.get())) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide()) {
            stack.remove(SettingsCardContent.SETTINGS.get());
            player.displayClientMessage(Component.translatable(SettingsCardContent.CLEARED_KEY), true);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> portLines, TooltipFlag flag) {
        Consumer<Component> lines = portLines::add;
        CardSettings held = stack.get(SettingsCardContent.SETTINGS.get());
        if (held == null) {
            lines.accept(Component.translatable(SettingsCardContent.TOOLTIP_EMPTY_KEY).withStyle(ChatFormatting.GRAY));
            return;
        }
        lines.accept(Component.translatable(SettingsCardContent.TOOLTIP_HELD_KEY, kindName(held)));
        lines.accept(Component.translatable(SettingsCardContent.TOOLTIP_USE_KEY).withStyle(ChatFormatting.GRAY));
    }

    private static Component kindName(CardSettings settings) {
        return Component.translatable(DeviceSettings.storedKey(settings.kind()));
    }
}
