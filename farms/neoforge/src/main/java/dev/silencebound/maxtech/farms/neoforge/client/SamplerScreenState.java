package dev.silencebound.maxtech.farms.neoforge.client;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.config.FarmsClientConfig;
import dev.silencebound.maxtech.farms.neoforge.shim.ClientPayloads;
import dev.silencebound.maxtech.farms.sampler.SamplerItem;
import dev.silencebound.maxtech.farms.sampler.SamplerScan;
import dev.silencebound.maxtech.farms.sampler.SamplerScreen;
import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.specimen.DangerClass;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenTrait;
import java.util.Locale;
import java.util.Objects;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.jspecify.annotations.Nullable;

/**
 * What the local player's sampler screen shows, worked out once a client tick while a sampler is in hand: the state
 * ({@link SamplerScreen#select}), the target's client-known data (name, health, distance), the server's
 * {@link SamplerScan} payloads, and the text lines, rebuilt only when what they show changes. The renderer reads it
 * every frame and only moves the fade. Client main thread only.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID, value = Dist.CLIENT)
final class SamplerScreenState {
    static final SamplerScreenState INSTANCE = new SamplerScreenState();
    private static final String KEY = "gui.maxtech_farms.sampler_screen.";

    /** The state on the glass; while fading out, the last state that showed something. */
    SamplerScreen.State state = SamplerScreen.State.EMPTY;
    /** Whether a state other than empty is wanted, so the fade moves in. */
    boolean shown;
    float alpha;
    long stateSince;
    private long lastFrameNanos;
    SamplerScreen.@Nullable Problem problem;

    float health;
    float maxHealth;
    /** The scan payload of the mob being sampled or just sampled; null before the first. */
    @Nullable
    SamplerScan scan;
    private long doneAt;
    private int targetId = -1;
    private int healthKey = -1;
    private int distanceKey = -1;
    private int percentKey = -1;
    private int stockKey = -1;
    private SamplerScreen.@Nullable Problem linesProblem;
    private SamplerItem.@Nullable Refusal linesRefusal;
    private @Nullable SamplerScan linesScan;
    private boolean scanLinesBuilt;
    private @Nullable SamplerScan preview;
    private @Nullable String language;

    // Lines that follow the target or the scan, rebuilt when what they show changes.
    final Line name = new Line();
    final Line species = new Line();
    final Line healthText = new Line();
    final Line distance = new Line();
    final Line errorDetail = new Line();
    final Line percent = new Line();
    /** Charge and vials left. */
    final Line stock = new Line();
    final Line generation = new Line();
    /** The target's danger class. */
    final Line danger = new Line();
    /** Whether the class is above every medium, so the class warning shows. */
    boolean classWarning;
    final Line doneSummary = new Line();
    final Line[] values = {new Line(), new Line(), new Line()};
    final Line[] traits = {new Line(), new Line()};
    final int[] traitColors = new int[2];
    int traitCount;
    // Fixed lines, rebuilt when the language changes.
    final Line inRange = new Line();
    final Line hint = new Line();
    final Line scanning = new Line();
    final Line generationLabel = new Line();
    final Line[] valueLabels = {new Line(), new Line(), new Line()};
    final Line pending = new Line();
    final Line traitsLabel = new Line();
    final Line analysing = new Line();
    final Line none = new Line();
    final Line keepHolding = new Line();
    final Line sampleTaken = new Line();
    final Line stored = new Line();
    final Line errorTitle = new Line();
    final Line nothingSampled = new Line();
    final Line hp = new Line();
    final Line classWarningText = new Line();

    private SamplerScreenState() {
    }

    @SubscribeEvent
    static void registerHandler(FMLClientSetupEvent event) {
        ClientPayloads.register(SamplerScan.TYPE, INSTANCE::receive);
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        INSTANCE.update(Minecraft.getInstance());
    }

    private void receive(SamplerScan received) {
        scan = received;
        if (received.done()) {
            doneAt = Util.getMillis();
        }
    }

    /** Moves the fade to now; called once a frame by the renderer. Returns whether anything is to be drawn. */
    boolean frame() {
        long now = Util.getNanos();
        float seconds = lastFrameNanos == 0 ? 0 : Math.min(0.25F, (now - lastFrameNanos) / 1.0e9F);
        lastFrameNanos = now;
        alpha = SamplerScreen.fade(alpha, shown, seconds);
        return alpha > 0 && state != SamplerScreen.State.EMPTY;
    }

    /** Seconds the current state has been on the screen. */
    float seconds() {
        return (Util.getMillis() - stateSince) / 1000.0F;
    }

    private void update(Minecraft minecraft) {
        LocalPlayer player = minecraft.player;
        ItemStack sampler = player == null ? ItemStack.EMPTY : heldSampler(player);
        if (player == null || sampler.isEmpty() || !FarmsClientConfig.samplerScreen()) {
            show(SamplerScreen.State.EMPTY);
            return;
        }
        String selected = minecraft.getLanguageManager().getSelected();
        if (!selected.equals(language)) {
            language = selected;
            stockKey = -1;
            fixedLines(minecraft.font);
            targetId = -1;
            scanLinesBuilt = false;
        }
        boolean sampling = player.isUsingItem() && player.getUseItem().getItem() instanceof SamplerItem;
        Entity target = sampling ? SamplerItem.currentTarget(player) : pick(minecraft, player);
        if (target == null) {
            show(sampling ? SamplerScreen.State.SCANNING : SamplerScreen.State.EMPTY);
            return;
        }
        boolean inRange = player.canInteractWithEntity(target, 0);
        SamplerItem.Refusal refusal = SamplerItem.refusal(player, sampler, target);
        SamplerScreen.Problem found = SamplerScreen.problem(refusal, inRange);
        SamplerScan current = scan;
        boolean sameMob = current != null && current.entityId() == target.getId();
        boolean done = !sampling && current != null && sameMob && current.done()
                && SamplerScreen.doneShowing(doneAt, Util.getMillis());
        SamplerScreen.State next = SamplerScreen.select(sampling, found, done);
        if (next == SamplerScreen.State.EMPTY) {
            show(next);
            return;
        }
        problem = found;
        stockLines(minecraft.font, player, sampler);
        targetLines(minecraft.font, player, target, refusal);
        if (sampling) {
            int total = Math.max(1, sampler.getUseDuration(player));
            int ticks = Mth.clamp(player.getTicksUsingItem(), 0, total);
            int value = ticks * 100 / total;
            if (value != percentKey) {
                percentKey = value;
                percent.set(minecraft.font, Component.translatable(KEY + "percent", value));
            }
        }
        if (next == SamplerScreen.State.SCANNING || next == SamplerScreen.State.DONE) {
            scanLines(minecraft.font, sameMob ? current : null);
        } else if (next == SamplerScreen.State.TARGETING) {
            scanLines(minecraft.font, preview(target));
        }
        show(next);
    }

    /** What a sample of {@code target} would show, kept while the same mob stays targeted. */
    private SamplerScan preview(Entity target) {
        SamplerScan kept = preview;
        if (kept == null || kept.entityId() != target.getId()) {
            kept = SamplerScan.preview(target.getId(), SamplerItem.specimenOf(target.getType()),
                    SamplerItem.dangerLevel(target));
            preview = kept;
        }
        return kept;
    }

    /** The highest class level any medium tier allows. */
    private static int highestMedium() {
        int highest = 0;
        for (MediumTier tier : MediumTier.values()) {
            highest = Math.max(highest, FarmsServerConfig.mediumMaxClass(tier));
        }
        return highest;
    }

    private void show(SamplerScreen.State next) {
        shown = next != SamplerScreen.State.EMPTY;
        if (shown && next != state) {
            state = next;
            stateSince = Util.getMillis();
        } else if (!shown && alpha <= 0) {
            state = SamplerScreen.State.EMPTY;
        }
    }

    private static ItemStack heldSampler(LocalPlayer player) {
        ItemStack main = player.getMainHandItem();
        if (main.getItem() instanceof SamplerItem) {
            return main;
        }
        ItemStack off = player.getOffhandItem();
        return off.getItem() instanceof SamplerItem ? off : ItemStack.EMPTY;
    }

    /**
     * The entity in the crosshair: vanilla's pick within reach, else a pick out to {@link SamplerScreen#SEARCH_FACTOR}
     * times the reach, stopped by blocks, so a mob just out of range shows as such.
     */
    private static @Nullable Entity pick(Minecraft minecraft, LocalPlayer player) {
        HitResult hit = minecraft.hitResult;
        if (hit instanceof EntityHitResult entityHit) {
            return entityHit.getEntity();
        }
        double range = player.entityInteractionRange() * SamplerScreen.SEARCH_FACTOR;
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1.0F).scale(range);
        Vec3 end = eye.add(look);
        HitResult block = player.level()
                .clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        double reach = block.getType() == HitResult.Type.MISS ? range * range : eye.distanceToSqr(block.getLocation());
        AABB box = player.getBoundingBox().expandTowards(look).inflate(1.0);
        EntityHitResult entityHit = ProjectileUtil.getEntityHitResult(player, eye, end, box,
                SamplerScreenState::pickable, reach);
        return entityHit == null ? null : entityHit.getEntity();
    }

    private static boolean pickable(Entity entity) {
        return !entity.isSpectator() && entity.isPickable();
    }

    /** The charge and vials line, rebuilt when either changes. */
    private void stockLines(Font font, LocalPlayer player, ItemStack sampler) {
        int percent = SamplerScreen.chargePercent(SamplerItem.charge(sampler), SamplerItem.capacity());
        int vials = SamplerItem.vials(player);
        int key = SamplerScreen.stockKey(percent, vials);
        if (key != stockKey) {
            stockKey = key;
            stock.set(font, Component.translatable(KEY + "stock", percent, vials));
        }
    }

    private void targetLines(Font font, LocalPlayer player, Entity target, SamplerItem.@Nullable Refusal refusal) {
        if (target.getId() != targetId) {
            targetId = target.getId();
            healthKey = -1;
            distanceKey = -1;
            name.set(font, Component.literal(target.getType().getDescription().getString().toUpperCase(Locale.ROOT)));
            species.set(font, Component.translatable(KEY + "species", target.getType().getDescription()));
        }
        if (target instanceof LivingEntity living) {
            health = living.getHealth();
            maxHealth = Math.max(1, living.getMaxHealth());
        }
        int shownHealth = Mth.ceil(health) * 10_000 + Mth.ceil(maxHealth);
        if (shownHealth != healthKey) {
            healthKey = shownHealth;
            healthText.set(font, Component.translatable(KEY + "health", Mth.ceil(health), Mth.ceil(maxHealth)));
        }
        int tenths = SamplerScreen.tenths(player.getEyePosition().distanceTo(target.getBoundingBox().getCenter()));
        if (tenths != distanceKey || problem != linesProblem || refusal != linesRefusal) {
            distanceKey = tenths;
            linesProblem = problem;
            linesRefusal = refusal;
            String meters = String.format(Locale.ROOT, "%.1f", tenths / 10.0);
            distance.set(font, Component.translatable(KEY + "distance", meters));
            errorLines(font, player, meters, refusal);
        }
    }

    private void errorLines(Font font, LocalPlayer player, String meters, SamplerItem.@Nullable Refusal refusal) {
        SamplerScreen.Problem current = problem;
        if (current == null || current == SamplerScreen.Problem.NONE) {
            return;
        }
        switch (current) {
            case BOSS -> {
                errorTitle.set(font, Component.translatable(KEY + "error.boss"));
                errorDetail.set(font, Component.translatable(KEY + "error.boss.detail"));
            }
            case NOT_SAMPLABLE -> {
                errorTitle.set(font, Component.translatable(KEY + "error.not_samplable"));
                String message = refusal == null ? null : refusal.translationKey();
                errorDetail.set(font, message == null ? Component.empty() : Component.translatable(message));
            }
            case OUT_OF_RANGE -> {
                errorTitle.set(font, Component.translatable(KEY + "error.out_of_range"));
                errorDetail.set(font, Component.translatable(KEY + "error.out_of_range.detail", meters,
                        String.format(Locale.ROOT, "%.1f", player.entityInteractionRange())));
            }
            case NO_CHARGE -> {
                errorTitle.set(font, Component.translatable(KEY + "error.no_charge"));
                errorDetail.set(font, Component.translatable(KEY + "error.no_charge.detail"));
            }
            case NO_VIAL -> {
                errorTitle.set(font, Component.translatable(KEY + "error.no_vial"));
                errorDetail.set(font, Component.translatable(KEY + "error.no_vial.detail"));
            }
            case NONE -> {
            }
        }
    }

    private void scanLines(Font font, @Nullable SamplerScan current) {
        if (scanLinesBuilt && Objects.equals(current, linesScan)) {
            return;
        }
        scanLinesBuilt = true;
        linesScan = current;
        int gen = current == null ? Specimen.MIN_VALUE : current.generation();
        generation.set(font, Component.translatable(KEY + "of", gen, Specimen.MAX_GENERATION));
        doneSummary.set(font, Component.translatable(KEY + "summary", species.text, gen, Specimen.MAX_GENERATION));
        int level = current == null ? SamplerScan.NO_CLASS : current.danger();
        classWarning = SamplerScreen.aboveEveryMedium(level, highestMedium());
        danger.set(font,
                level == SamplerScan.NO_CLASS
                        ? Component.empty()
                        : Component.translatable(KEY + "danger",
                                Component.translatable(DangerClass.ofLevel(level).translationKey())));
        int[] found = current == null ? new int[3] : new int[]{current.growth(), current.gain(), current.strength()};
        for (int i = 0; i < 3; i++) {
            values[i].set(font, Component.literal(Integer.toString(found[i])));
        }
        traitCount = 0;
        if (current != null && current.done()) {
            for (SpecimenTrait trait : SpecimenTrait.values()) {
                if (current.hasTrait(trait) && traitCount < traits.length) {
                    traits[traitCount].set(font, Component.translatable(trait.translationKey()));
                    traitColors[traitCount] = SamplerScreenRenderer.traitColor(trait);
                    traitCount++;
                }
            }
        }
    }

    private void fixedLines(Font font) {
        inRange.set(font, Component.translatable(KEY + "in_range"));
        hint.set(font, Component.literal(Component.translatable(KEY + "hint", Component.keybind("key.use")).getString()
                .toUpperCase(Locale.ROOT)));
        scanning.set(font, Component.translatable(KEY + "scanning"));
        generationLabel.set(font, Component.translatable(KEY + "generation"));
        valueLabels[0].set(font, Component.translatable(KEY + "growth"));
        valueLabels[1].set(font, Component.translatable(KEY + "gain"));
        valueLabels[2].set(font, Component.translatable(KEY + "strength"));
        pending.set(font, Component.literal("..."));
        traitsLabel.set(font, Component.translatable(KEY + "traits"));
        analysing.set(font, Component.translatable(KEY + "analysing"));
        none.set(font, Component.translatable(KEY + "no_traits"));
        keepHolding.set(font, Component.translatable(KEY + "keep_holding"));
        sampleTaken.set(font, Component.translatable(KEY + "sample_taken"));
        stored.set(font, Component.translatable(KEY + "stored"));
        nothingSampled.set(font, Component.translatable(KEY + "nothing_sampled"));
        hp.set(font, Component.translatable(KEY + "hp"));
        classWarningText.set(font, Component.translatable(KEY + "class_warning"));
    }

    /** One line of text on the screen with its width in font units. */
    static final class Line {
        Component text = Component.empty();
        FormattedCharSequence sequence = FormattedCharSequence.EMPTY;
        int width;

        void set(Font font, Component value) {
            text = value;
            sequence = value.getVisualOrderText();
            width = font.width(sequence);
        }
    }
}
