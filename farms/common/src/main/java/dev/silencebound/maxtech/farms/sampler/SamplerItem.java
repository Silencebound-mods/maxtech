package dev.silencebound.maxtech.farms.sampler;

import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.hub.HubMenu;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.farms.specimen.Animals;
import dev.silencebound.maxtech.farms.specimen.DangerClass;
import dev.silencebound.maxtech.farms.specimen.DangerClasses;
import dev.silencebound.maxtech.farms.specimen.Plants;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import dev.silencebound.maxtech.farms.specimen.SpecimenKind;
import dev.silencebound.maxtech.lib.api.text.TooltipBar;
import dev.silencebound.maxtech.lib.api.text.TooltipIcon;
import dev.silencebound.maxtech.lib.api.text.TooltipSection;
import dev.silencebound.maxtech.lib.api.text.Tooltips;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import dev.silencebound.maxtech.farms.material.LivingSpecimenBlock;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.component.DataComponentHolder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * Takes a specimen from a living mob: hold use on the mob for {@link #BASE_USE_TICKS} ticks (fewer with a scan speed
 * upgrade). Releasing, the mob dying or despawning, or leaving reach cancels at no cost; completing spends
 * {@code sampler.muPerSample} MU and one vial from the player's inventory and gives a fresh specimen, leaving the mob
 * unharmed. Players, {@code c:bosses}, baby mobs and anything that is not a mob are refused, as is a sampler without
 * the charge for one sample and a player without a vial. With the mineral upgrade it samples a living mineral specimen
 * block ({@link LivingSpecimenBlock}) the same way, at block reach, leaving the block in place; with the botany upgrade
 * a planted crop or sapling ({@link Plants}), at any age, leaving the plant. With the husbandry upgrade an animal
 * ({@link Animals}) gives an {@code ANIMAL} specimen; without it, as a mob. The charge is MU in
 * {@link FarmsContent#SAMPLER_CHARGE}; the upgrades are tiers in {@link SamplerUpgrades}.
 */
public class SamplerItem extends Item {
    /** How long sampling takes without a scan speed upgrade. */
    public static final int BASE_USE_TICKS = 40;
    /** The Farms accent, mint. */
    public static final int BAR_COLOR = 0x5fe08a;
    /** Mobs no sampler may sample. */
    public static final TagKey<EntityType<?>> BOSSES = TagKey.create(Registries.ENTITY_TYPE,
            ResourceLocation.fromNamespaceAndPath("c", "bosses"));

    private static final UUID NO_ENTITY = new UUID(0, 0);

    /** Mob each player is sampling; one map per side, since singleplayer runs both in one game. Owner thread only. */
    private static final Map<UUID, Target> SERVER_TARGETS = new HashMap<>();
    private static final Map<UUID, Target> CLIENT_TARGETS = new HashMap<>();

    public SamplerItem(Item.Properties properties) {
        super(properties);
    }

    /** Why a sample of {@code target} is refused, and the action bar message it shows, if any. */
    public enum Refusal {
        PLAYER("player"), NOT_A_MOB(null), BOSS("boss"), BABY("baby"), NO_CHARGE("no_charge"), NO_VIAL(
                "no_vial"), NOT_A_SPECIMEN(null), NO_MINERAL_UPGRADE("no_mineral_upgrade"), NO_BOTANY_UPGRADE(
                        "no_botany_upgrade"), NO_HUSBANDRY_UPGRADE("no_husbandry_upgrade");

        private final @Nullable String key;

        Refusal(@Nullable String name) {
            this.key = name == null ? null : "message.maxtech_farms.sampler." + name;
        }

        /** The lang key of the message; null for no message (anything that is not a mob, a specimen or a plant). */
        public @Nullable String translationKey() {
            return key;
        }
    }

    /** MU in {@code components}: a sampler without the charge component is full. Never above the capacity. */
    public static long charge(DataComponentHolder components) {
        long capacity = capacity();
        Long stored = components.get(FarmsContent.SAMPLER_CHARGE.get());
        return stored == null ? capacity : Mth.clamp(stored, 0, capacity);
    }

    /** Sets the charge of {@code stack} to {@code mu}. */
    public static void setCharge(ItemStack stack, long mu) {
        stack.set(FarmsContent.SAMPLER_CHARGE.get(), Math.max(0, mu));
    }

    /** The capacity in MU ({@code sampler.capacityMu}). */
    public static long capacity() {
        return FarmsServerConfig.samplerCapacityMu();
    }

    /** MU one sample costs ({@code sampler.muPerSample}). */
    public static long costPerSample() {
        return FarmsServerConfig.samplerMuPerSample();
    }

    /** Vials {@code player} carries, in any slot. */
    public static int vials(Player player) {
        Inventory inventory = player.getInventory();
        int count = 0;
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (stack.is(FarmsContent.VIAL.get())) {
                count += stack.getCount();
            }
        }
        return count;
    }

    /** Takes one vial from {@code player}'s inventory; false, taking nothing, when there is none. */
    private static boolean takeVial(Player player) {
        Inventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (stack.is(FarmsContent.VIAL.get())) {
                stack.shrink(1);
                return true;
            }
        }
        return false;
    }

    /** Why {@code player} may not sample {@code target} with {@code sampler}, or null when they may. */
    public static @Nullable Refusal refusal(Player player, ItemStack sampler, Entity target) {
        if (target instanceof Player) {
            return Refusal.PLAYER;
        }
        if (!(target instanceof Mob mob) || !target.isAlive()) {
            return Refusal.NOT_A_MOB;
        }
        if (target.getType().is(BOSSES)) {
            return Refusal.BOSS;
        }
        if (mob.isBaby()) {
            return Refusal.BABY;
        }
        // Animals belong in stalls, which take only ANIMAL specimens (owner 2026-12-10, FM6 item 3a).
        if (Animals.isAnimal(target.getType()) && !SamplerUpgrades.hasHusbandry(sampler)) {
            return Refusal.NO_HUSBANDRY_UPGRADE;
        }
        return costRefusal(player, sampler);
    }

    /**
     * Why {@code player} may not sample the block {@code state} with {@code sampler}, or null when they may: anything
     * but a living mineral specimen or a plant ({@link Plants#kindOf}) is not samplable, a sampler without the mineral
     * upgrade refuses a mineral and one without the botany upgrade a plant.
     */
    public static @Nullable Refusal refusal(Player player, ItemStack sampler, BlockState state) {
        if (state.getBlock() instanceof LivingSpecimenBlock) {
            if (!SamplerUpgrades.hasMineral(sampler)) {
                return Refusal.NO_MINERAL_UPGRADE;
            }
        } else if (Plants.kindOf(state) != null) {
            if (!SamplerUpgrades.hasBotany(sampler)) {
                return Refusal.NO_BOTANY_UPGRADE;
            }
        } else {
            return Refusal.NOT_A_SPECIMEN;
        }
        return costRefusal(player, sampler);
    }

    /** Whether the sampler can sample the block {@code state} with the right upgrade: a living mineral or a plant. */
    public static boolean samplable(BlockState state) {
        return state.getBlock() instanceof LivingSpecimenBlock || Plants.kindOf(state) != null;
    }

    private static @Nullable Refusal costRefusal(Player player, ItemStack sampler) {
        if (charge(sampler) < costPerSample()) {
            return Refusal.NO_CHARGE;
        }
        if (vials(player) < 1) {
            return Refusal.NO_VIAL;
        }
        return null;
    }

    /**
     * Starts sampling {@code target} with the sampler in {@code hand} and consumes the click. A refusal passes, so the
     * entity's own interaction (trading, mounting, an item frame) still happens; players, bosses, babies and a missing
     * charge also get an action bar message. Both sides call it (the client to show the use animation); the loader glue
     * calls it ahead of the mob's own interaction, so villagers and horses can be sampled too.
     */
    public static InteractionResult startSampling(Player player, InteractionHand hand, Entity target) {
        return startSampling(player, hand, target, true);
    }

    /**
     * As {@link #startSampling(Player, InteractionHand, Entity)}; {@code notify} off keeps a refusal silent. On
     * NeoForge the loader glue's call is followed by {@link #interactLivingEntity} for a refused click, which stays
     * silent so the player sees each message once.
     */
    public static InteractionResult startSampling(Player player, InteractionHand hand, Entity target, boolean notify) {
        ItemStack sampler = player.getItemInHand(hand);
        if (!(sampler.getItem() instanceof SamplerItem) || player.isUsingItem()) {
            return InteractionResult.PASS;
        }
        Refusal refusal = refusal(player, sampler, target);
        if (refusal != null) {
            String message = refusal.translationKey();
            if (notify && message != null && !player.level().isClientSide()) {
                player.displayClientMessage(Component.translatable(message), true);
            }
            return InteractionResult.PASS;
        }
        int useTicks = SamplerUpgrades.useTicks(sampler);
        if (!player.level().isClientSide()) {
            // Research is asked once, here: an unresearched upgrade tier is ignored for this sample.
            int rangeTier = SamplerUpgrades.tier(sampler, SamplerUpgrades.Kind.RANGE);
            int reach = SamplerUpgrades.researchedTier(player, SamplerUpgrades.Kind.RANGE, rangeTier);
            if (reach < rangeTier) {
                double base = player.getAttributeBaseValue(Attributes.ENTITY_INTERACTION_RANGE);
                double lost = base
                        * (SamplerUpgrades.rangeBonusPercent(rangeTier) - SamplerUpgrades.rangeBonusPercent(reach))
                        / 100.0;
                if (!player.canInteractWithEntity(target, -lost)) {
                    if (notify) {
                        player.displayClientMessage(
                                Component.translatable("message.maxtech_farms.sampler.range_locked"), true);
                    }
                    return InteractionResult.PASS;
                }
            }
            int speedTier = SamplerUpgrades.tier(sampler, SamplerUpgrades.Kind.SPEED);
            useTicks = SamplerUpgrades.useTicks(sampler, SamplerUpgrades.researchedTier(player,
                    SamplerUpgrades.Kind.SPEED, speedTier,
                    Animals.isAnimal(target.getType()) ? SamplerUpgrades.Subject.ANIMAL : SamplerUpgrades.Subject.MOB));
        }
        targets(player.level()).put(player.getUUID(), new Target(target.getId(), target.getUUID(), null, useTicks));
        player.startUsingItem(hand);
        return InteractionResult.CONSUME;
    }

    /**
     * Starts sampling the living mineral specimen or plant at {@code pos} with the sampler in {@code hand}. Anything
     * else passes silently; a block the sampler refuses shows the refusal on the action bar and passes. Both sides call
     * it, as for mobs; the scan speed upgrade applies (a mineral's gated by the Minerals tab, a plant's by the Crops
     * tab), the range upgrade does not (block reach).
     */
    public static InteractionResult startSampling(Player player, InteractionHand hand, BlockPos pos) {
        ItemStack sampler = player.getItemInHand(hand);
        if (!(sampler.getItem() instanceof SamplerItem) || player.isUsingItem()) {
            return InteractionResult.PASS;
        }
        BlockState state = player.level().getBlockState(pos);
        Refusal refusal = refusal(player, sampler, state);
        if (refusal != null) {
            String message = refusal.translationKey();
            if (message != null && !player.level().isClientSide()) {
                player.displayClientMessage(Component.translatable(message), true);
            }
            return InteractionResult.PASS;
        }
        int useTicks = SamplerUpgrades.useTicks(sampler);
        if (!player.level().isClientSide()) {
            int speedTier = SamplerUpgrades.tier(sampler, SamplerUpgrades.Kind.SPEED);
            useTicks = SamplerUpgrades.useTicks(sampler,
                    SamplerUpgrades.researchedTier(player, SamplerUpgrades.Kind.SPEED, speedTier,
                            state.getBlock() instanceof LivingSpecimenBlock
                                    ? SamplerUpgrades.Subject.BED
                                    : SamplerUpgrades.Subject.PLANT));
        }
        targets(player.level()).put(player.getUUID(), new Target(-1, NO_ENTITY, pos.immutable(), useTicks));
        player.startUsingItem(hand);
        return InteractionResult.CONSUME;
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        // Plants start in onItemUseFirst, ahead of their own use (picking sweet berries).
        if (player == null || Plants.kindOf(context.getLevel().getBlockState(context.getClickedPos())) != null) {
            return InteractionResult.PASS;
        }
        return startSampling(player, context.getHand(), context.getClickedPos());
    }

    /**
     * Starts sampling a plant before the block is used, so a ripe sweet berry bush is sampled, not picked. A refusal
     * passes, and the block's own use still happens.
     */
    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null || Plants.kindOf(context.getLevel().getBlockState(context.getClickedPos())) == null) {
            return InteractionResult.PASS;
        }
        return startSampling(player, context.getHand(), context.getClickedPos());
    }

    /** The mob {@code player} is sampling, while it is still alive and in reach; else null. */
    public static @Nullable LivingEntity currentTarget(Player player) {
        Target target = targets(player.level()).get(player.getUUID());
        if (target == null || target.block() != null) {
            return null;
        }
        Entity entity = player.level().getEntity(target.id());
        if (!(entity instanceof LivingEntity living) || !entity.getUUID().equals(target.uuid()) || !entity.isAlive()
                || !player.canInteractWithEntity(entity, 0)) {
            return null;
        }
        return living;
    }

    /** The living mineral specimen or plant {@code player} is sampling, while it is still there and in reach. */
    public static @Nullable BlockPos currentBlock(Player player) {
        Target target = targets(player.level()).get(player.getUUID());
        BlockPos pos = target == null ? null : target.block();
        if (pos == null || !samplable(player.level().getBlockState(pos)) || !player.canInteractWithBlock(pos, 0)) {
            return null;
        }
        return pos;
    }

    @Override
    public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target,
            InteractionHand hand) {
        return startSampling(player, hand, target, false);
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity user) {
        // The sample in progress keeps the duration it started with, which research may have shortened.
        Target current = targets(user.level()).get(user.getUUID());
        return current == null ? SamplerUpgrades.useTicks(stack) : current.useTicks();
    }

    @Override
    public boolean shouldCauseReequipAnimation(ItemStack oldStack, ItemStack newStack, boolean slotChanged) {
        // A change of charge alone does not re-equip; any other change does, as vanilla's.
        if (slotChanged) {
            return true;
        }
        ItemStack before = oldStack.copy();
        ItemStack after = newStack.copy();
        before.remove(FarmsContent.SAMPLER_CHARGE.get());
        after.remove(FarmsContent.SAMPLER_CHARGE.get());
        return !ItemStack.matches(before, after);
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.BOW;
    }

    @Override
    public void onUseTick(Level level, LivingEntity user, ItemStack stack, int ticksRemaining) {
        if (!(user instanceof Player player) || (currentTarget(player) == null && currentBlock(player) == null)) {
            user.stopUsingItem();
        }
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity user) {
        if (user instanceof Player player) {
            complete(player, stack);
        }
        return stack;
    }

    /**
     * Finishes a sample: spends the MU and one vial and gives {@code player} a fresh specimen of the mob or living
     * mineral specimen or plant in reach, into the inventory or dropped at the player when it is full. The block stays
     * as it is. Returns whether a specimen was given; nothing changes otherwise.
     */
    public static boolean complete(Player player, ItemStack sampler) {
        LivingEntity target = currentTarget(player);
        BlockPos block = currentBlock(player);
        targets(player.level()).remove(player.getUUID());
        if (player.level().isClientSide()) {
            return false;
        }
        Specimen result;
        if (target != null && refusal(player, sampler, target) == null) {
            result = specimenOf(target, SamplerUpgrades.hasHusbandry(sampler));
        } else if (block != null && refusal(player, sampler, player.level().getBlockState(block)) == null) {
            result = specimenOf(player.level(), block, player.level().getBlockState(block));
        } else {
            return false;
        }
        if (!takeVial(player)) {
            return false;
        }
        setCharge(sampler, charge(sampler) - costPerSample());
        ItemStack specimen = SpecimenItem.of(result);
        if (!player.getInventory().add(specimen)) {
            player.drop(specimen, false);
        }
        return true;
    }

    /**
     * The specimen a sample of {@code target} gives, with the hitbox the sampler sees (a small slime's is smaller),
     * which sizes its gel vat; the sampler screen shows it while sampling.
     */
    public static Specimen specimenOf(LivingEntity target) {
        return specimenOf(target.getType()).withSize(target.getBbWidth(), target.getBbHeight());
    }

    /**
     * The specimen a sample of {@code target} gives: an {@code ANIMAL} one when {@code husbandry} (the sampler holds
     * the husbandry upgrade) and the mob is an {@linkplain Animals#isAnimal animal}, else as
     * {@link #specimenOf(LivingEntity)}.
     */
    public static Specimen specimenOf(LivingEntity target, boolean husbandry) {
        Specimen mob = specimenOf(target);
        if (!husbandry || !Animals.isAnimal(target.getType())) {
            return mob;
        }
        Specimen animal = Specimen.fresh(SpecimenKind.ANIMAL, mob.target()).withSize(mob.width(), mob.height());
        // A sheep keeps its wool's colour, so its stall shears that colour (owner 2026-12-10).
        return target instanceof Sheep sheep ? animal.withColour(sheep.getColor()) : animal;
    }

    /** The specimen a sample of a mob of {@code type} gives. */
    public static Specimen specimenOf(EntityType<?> type) {
        return Specimen.fresh(SpecimenKind.MOB, EntityType.getKey(type));
    }

    /** The specimen a sample of the living mineral specimen {@code block} gives: a fresh mineral of the block's id. */
    public static Specimen specimenOf(Block block) {
        return Specimen.fresh(SpecimenKind.MINERAL, BuiltInRegistries.BLOCK.getKey(block));
    }

    /**
     * The specimen a sample of the block {@code state} at {@code pos} gives: a plant's crop or sapling specimen of the
     * plant it belongs to ({@link Plants#plantOf}), else a living mineral's.
     */
    public static Specimen specimenOf(LevelReader level, BlockPos pos, BlockState state) {
        SpecimenKind kind = Plants.kindOf(state);
        if (kind == null) {
            return specimenOf(state.getBlock());
        }
        return Specimen.fresh(kind, BuiltInRegistries.BLOCK.getKey(Plants.plantOf(level, pos, state)));
    }

    /** The danger class level of {@code target}, 1 to 5, or {@link SamplerScan#NO_CLASS} for a boss. */
    public static int dangerLevel(Entity target) {
        DangerClass danger = DangerClasses.classOf(target.getType());
        return danger == null ? SamplerScan.NO_CLASS : danger.level();
    }

    @Override
    public void onStopUsing(ItemStack stack, LivingEntity entity, int count) {
        targets(entity.level()).remove(entity.getUUID());
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return true;
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        return (int) Math.round(13.0 * charge(stack) / capacity());
    }

    @Override
    public int getBarColor(ItemStack stack) {
        return BAR_COLOR;
    }

    @Override
    @SuppressWarnings("deprecation") // overriding is intended; only calling it is deprecated
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> portLines,
            TooltipFlag flag) {
        Consumer<Component> builder = portLines::add;
        long charge = charge(stack);
        long capacity = capacity();
        int rangeTier = SamplerUpgrades.tier(stack, SamplerUpgrades.Kind.RANGE);
        int speedTier = SamplerUpgrades.tier(stack, SamplerUpgrades.Kind.SPEED);
        boolean mineral = SamplerUpgrades.hasMineral(stack);
        boolean botany = SamplerUpgrades.hasBotany(stack);
        boolean husbandry = SamplerUpgrades.hasHusbandry(stack);
        Component none = Component.translatable("tooltip.maxtech_farms.sampler.none");
        Tooltips.builder(HubMenu.THEME)
                .bar(TooltipBar.ENERGY,
                        Component.translatable("tooltip.maxtech_farms.sampler.charge", charge, capacity), charge,
                        capacity)
                .section(TooltipSection.STATS)
                .stat(TooltipIcon.ENERGY, Component.translatable("tooltip.maxtech_farms.sampler.cost", costPerSample()))
                .stat(TooltipIcon.RANGE, Component.translatable("tooltip.maxtech_farms.sampler.range"),
                        rangeTier == 0 ? none : UpgradeItem.effect(SamplerUpgrades.Kind.RANGE, rangeTier))
                .stat(TooltipIcon.KINDS, Component.translatable("tooltip.maxtech_farms.sampler.speed"),
                        speedTier == 0 ? none : UpgradeItem.effect(SamplerUpgrades.Kind.SPEED, speedTier))
                .stat(TooltipIcon.CELLS, Component.translatable("tooltip.maxtech_farms.sampler.mineral"),
                        mineral ? UpgradeItem.effect(SamplerUpgrades.Kind.MINERAL, 1) : none)
                .stat(TooltipIcon.CLOVER, Component.translatable("tooltip.maxtech_farms.sampler.botany"),
                        botany ? UpgradeItem.effect(SamplerUpgrades.Kind.BOTANY, 1) : none)
                .stat(TooltipIcon.COIN, Component.translatable("tooltip.maxtech_farms.sampler.husbandry"),
                        husbandry ? UpgradeItem.effect(SamplerUpgrades.Kind.HUSBANDRY, 1) : none)
                .section(TooltipSection.HINTS)
                .line(Component.translatable(SamplerUpgrades.usageKey(mineral, botany, husbandry))
                        .withStyle(ChatFormatting.GRAY))
                .line(Component.translatable("tooltip.maxtech_farms.sampler.vial").withStyle(ChatFormatting.GRAY))
                .appendTo(builder);
    }

    private static Map<UUID, Target> targets(Level level) {
        return level.isClientSide() ? CLIENT_TARGETS : SERVER_TARGETS;
    }

    /**
     * The sampled mob by network id, checked against its UUID in case the id was reused; or, with {@code block} set,
     * the sampled living mineral specimen.
     */
    private record Target(int id, UUID uuid, @Nullable BlockPos block, int useTicks) {
    }
}
