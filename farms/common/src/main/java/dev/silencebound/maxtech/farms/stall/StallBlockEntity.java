package dev.silencebound.maxtech.farms.stall;

import dev.silencebound.maxtech.farms.animal.AnimalYield;
import dev.silencebound.maxtech.farms.breeding.GeneBridges;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.lab.CycleNumbers;
import dev.silencebound.maxtech.farms.lab.LabPass;
import dev.silencebound.maxtech.farms.lab.LabSpecimen;
import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import dev.silencebound.maxtech.farms.rack.PlotLamp;
import dev.silencebound.maxtech.farms.rack.RackPlot;
import dev.silencebound.maxtech.farms.specimen.Animals;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import dev.silencebound.maxtech.farms.specimen.SpecimenKind;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;
import org.jspecify.annotations.Nullable;

/**
 * One stall of a stall row (Farms PRD 5.3, FM6 item 3a): it holds one {@code ANIMAL} specimen (or its zone's) and never
 * ticks; while its row is formed ({@link StallRowControllerBlockEntity}) the row's lab takes it as a
 * {@link LabSpecimen} and rolls it in the one batched pass, every {@code animals.cycleTicks} by the row's rate and
 * speed cards and the specimen's Growth. A paid cycle that succeeds yields, once per roll of the row's batch cards, the
 * animal's loot and products ({@link AnimalYield}: the products whose tool card the row holds, filling the row's empty
 * containers, the rest as fluid into the row's tanks) with no animal in the world. Big animals fit the 1x1 stall (owner
 * 2026-12-10). The animal needs the hub's medium of at least its tier ({@link Animals#mediumOf}); in a lower one, or
 * without the research for that tier, the stall idles and pays nothing ({@link StallStatus}). Server thread only.
 */
public final class StallBlockEntity extends RackPlot<StallRowControllerBlockEntity> {
    private static final String ANIMAL = "animal";
    private static final String COLOUR = "colour";

    /** The animal of the specimen, looked up when the specimen changes; null without one or for an unknown id. */
    private @Nullable EntityType<?> animalType;
    private boolean animalKnown;
    /** The animal the loot rolls for, made once per specimen and never added to the level. */
    private @Nullable Entity rollEntity;
    private MediumTier tier = MediumTier.BASIC;
    /** What clients draw: the animal's id and a sheep's wool colour (the live render, FM6 item 3b). */
    private @Nullable ResourceLocation shownAnimal;
    private @Nullable DyeColor shownColour;
    /** The client's view of this stall (the renderer's animal and its measures); null on the server. */
    private @Nullable Object renderData;
    private @Nullable StallStatus shownStatus;
    /** The cycle and its phase the row's panel last had from this stall (the phase as in the soil tray's look). */
    private int shownCycle;
    private long shownPhase = -1;

    public StallBlockEntity(BlockPos pos, BlockState state) {
        super(StallContent.STALL_ENTITY.get(), pos, state);
    }

    /** Whether {@code stack} can go into a stall: an animal specimen. */
    public static boolean accepts(ItemStack stack) {
        Specimen data = stack.getItem() instanceof SpecimenItem ? SpecimenItem.data(stack) : null;
        return data != null && data.kind() == SpecimenKind.ANIMAL;
    }

    /**
     * The lang key of why a stall of {@code size} refuses {@code stack}: not an animal, an animal that needs the big
     * stall, or one no stall holds; null when it takes it. An animal this game does not have is taken (its status says
     * so).
     */
    public static @Nullable String refusal(ItemStack stack, StallSize size) {
        if (!accepts(stack)) {
            return StallBlock.REFUSED_KEY;
        }
        Specimen data = SpecimenItem.data(stack);
        EntityType<?> type = data == null
                ? null
                : BuiltInRegistries.ENTITY_TYPE.getOptional(data.target()).orElse(null);
        if (type == null || size.accepts(type)) {
            return null;
        }
        return type.is(StallContent.NO_STALL_ANIMALS) ? StallBlock.TOO_BIG_KEY : StallBlock.NEEDS_BIG_KEY;
    }

    /** The size of this stall. */
    public StallSize size() {
        return StallBlock.sizeOf(getBlockState());
    }

    @Override
    protected boolean acceptsSpecimen(ItemStack stack) {
        return refusal(stack, size()) == null;
    }

    /** Any animal stays: one the stall's size does not take (a stall replaced under it) shows its status instead. */
    @Override
    protected boolean keepsSpecimen(ItemStack stack) {
        return accepts(stack);
    }

    @Override
    protected @Nullable StallRowControllerBlockEntity asController(@Nullable BlockEntity entity) {
        return entity instanceof StallRowControllerBlockEntity controller ? controller : null;
    }

    @Override
    protected void forgetPlant() {
        animalKnown = false;
        animalType = null;
        rollEntity = null;
    }

    @Override
    protected EnumProperty<PlotLamp> lampProperty() {
        return StallBlock.LAMP;
    }

    @Override
    public int limitGroup() {
        return LabSpecimen.STALLS;
    }

    // ---- the animal

    /** The specimen's animal; null without a specimen or for an id no entity type has. */
    public @Nullable EntityType<?> animalType() {
        if (!animalKnown) {
            animalKnown = true;
            Specimen data = SpecimenItem.data(plantSpecimen());
            animalType = data == null ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(data.target()).orElse(null);
            EntityType<?> type = animalType;
            tier = type == null ? MediumTier.BASIC : Animals.mediumOf(type);
        }
        return animalType;
    }

    /** The medium tier the animal needs (tags reload with the datapacks; looked at again with the specimen). */
    public MediumTier tier() {
        animalType();
        return tier;
    }

    /**
     * The animal the loot and products roll for: made once per specimen, a sheep coloured as the specimen records
     * (white for a specimen without a colour), and never added to the level; null when the type makes none.
     */
    public @Nullable Entity rollEntity(ServerLevel level) {
        Entity known = rollEntity;
        if (known != null) {
            return known;
        }
        EntityType<?> type = animalType();
        if (type == null) {
            return null;
        }
        Entity made = AnimalYield.rollEntity(level, type);
        if (made instanceof Sheep sheep) {
            Specimen data = SpecimenItem.data(plantSpecimen());
            DyeColor colour = data == null ? null : data.colour();
            sheep.setColor(colour == null ? DyeColor.WHITE : colour);
        }
        rollEntity = made;
        return made;
    }

    /** The status line, for the action bar and the screen. */
    public Component statusLine() {
        return Component.translatable(StallStatus.of(this).translationKey());
    }

    // ---- lab

    /** Wakes the Gene Bridges beside the stall's front floor blocks, both columns of a big stall. */
    @Override
    protected void wakeBridges() {
        if (!(level instanceof ServerLevel server) || !isLoadedPlot()) {
            return;
        }
        BlockState state = getBlockState();
        if (!(state.getBlock() instanceof StallBlock)) {
            return;
        }
        BlockPos other = worldPosition.relative(StallBlock.sideStep(state.getValue(StallBlock.FACING)),
                size().width() - 1);
        GeneBridges.parentChanged(server, Math.min(worldPosition.getX(), other.getX()), worldPosition.getY(),
                Math.min(worldPosition.getZ(), other.getZ()), Math.max(worldPosition.getX(), other.getX()),
                worldPosition.getY(), Math.max(worldPosition.getZ(), other.getZ()));
    }

    @Override
    public boolean readyToRoll(LabPass pass) {
        StallRowControllerBlockEntity row = rack();
        if (row == null || !hasPlant() || bridgeHold().held() || !row.ensureFormed() || rack() == null) {
            return false;
        }
        if (rollEntity(pass.level()) == null) {
            return false;
        }
        row.refreshResearch(pass.level());
        return !row.isMediumLocked(tier) && !row.isTankBlocked();
    }

    @Override
    public int cycleTicks(LabPass pass) {
        return cycleTicks(isBoosting(), pass.floorTicks());
    }

    /** One cycle in ticks, boosted or not, at least {@code floorTicks}. */
    public int cycleTicks(boolean boosted, int floorTicks) {
        StallRowControllerBlockEntity row = rack();
        return Math.max(floorTicks, CycleNumbers.cycleTicks(FarmsServerConfig.animalsCycleTicks(),
                boosted ? FarmsServerConfig.ratesBoostSpeedPercent() : 100, row == null ? 100 : row.speedPercent(),
                CycleNumbers.traitPercent(growth(), FarmsServerConfig.traitsGrowthPercentAt10())));
    }

    /** Nutrient in mB of one cycle, boosted or not. */
    public long nutrient(boolean boosted, int boostPercent, int strengthAtTen) {
        return CycleNumbers.cost(FarmsServerConfig.animalsNutrientPerCycle(), kills(), 100,
                boosted ? boostPercent : 100, CycleNumbers.traitPercent(strength(), strengthAtTen));
    }

    /** MU of one cycle; the same boosted or not. */
    public long mu(int strengthAtTen) {
        return CycleNumbers.cost(FarmsServerConfig.animalsMuPerCycle(), kills(), 100, 100,
                CycleNumbers.traitPercent(strength(), strengthAtTen));
    }

    private int kills() {
        StallRowControllerBlockEntity row = rack();
        return row == null ? 1 : row.kills();
    }

    @Override
    public boolean quote(LabPass pass) {
        MediumTier medium = pass.medium();
        if (medium == null || medium.compareTo(tier()) < 0) {
            return false;
        }
        pass.quote(nutrient(isBoosting(), pass.boostNutrientPercent(), pass.strengthPercentAt10()),
                mu(pass.strengthPercentAt10()));
        return true;
    }

    @Override
    public int successChance(LabPass pass) {
        return !hasPlant() || rollEntity == null ? -1 : pass.chanceAt(stability());
    }

    /**
     * Rolls the animal's loot and products once per batch roll: items into the pass (the hub's output, or its roll
     * overflow, never lost), fluids into the row's tanks (or the row's fluid overflow, which pauses the row), empty
     * containers taken from the row's input only as products fill them.
     */
    @Override
    public void succeed(LabPass pass) {
        StallRowControllerBlockEntity row = rack();
        Entity animal = rollEntity;
        if (row == null || animal == null) {
            return;
        }
        int rolls = pass.gainRolls(CycleNumbers.scaledKills(kills(), pass.baseYield(), pass.random()), gain());
        double lucky = pass.lucky(traits());
        AnimalYield.Cycle cycle = row.cycle();
        int catalyst = pass.catalystPercent(row.ownerRecord(), row.slots(), row.catalystSlot());
        @Nullable
        TagKey<Biome> climate = pass.climate(row.ownerRecord(), row.climate());
        boolean opened = false;
        for (int i = 0; i < rolls; i++) {
            opened |= AnimalYield.roll(pass.level(), animal, row.cards(), row, pass.random(), lucky, catalyst, climate,
                    cycle);
            drop(pass, cycle.loot);
            drop(pass, cycle.products);
            for (int f = 0; f < cycle.fluids.size(); f++) {
                row.acceptFluid(cycle.fluids.get(f));
            }
        }
        cycle.clear();
        if (opened) {
            // The row's catalyst lasts so many successful cycles of its stalls that it opened drops in.
            pass.wearCatalyst(row.slots(), row.catalystSlot());
        }
        Specimen data = SpecimenItem.data(plantSpecimen());
        if (data != null) {
            pass.credit().animalCycle(pass.level().getServer(), row.ownerRecord(), data.target(),
                    tier().researchLevel());
        }
    }

    private static void drop(LabPass pass, ObjectArrayList<ItemStack> stacks) {
        for (int i = 0; i < stacks.size(); i++) {
            pass.drop(stacks.get(i));
        }
    }

    // ---- look

    /**
     * Shows the stall's state: the lamp ({@link StallBlock#LAMP}) and the animal clients will draw, sent only when
     * either changed. The lab calls it when its state or this stall's cycle changes, the stall and its row when the
     * specimen, the row, the lab or the row's tanks change, so an idle stall does nothing.
     */
    @Override
    public void refreshLook() {
        ServerLevel server = lookLevel();
        if (server == null) {
            return;
        }
        StallStatus status = StallStatus.of(this);
        Specimen data = SpecimenItem.data(plantSpecimen());
        ResourceLocation animal = data == null ? null : data.target();
        DyeColor colour = data == null ? null : data.colour();
        boolean sent = !Objects.equals(animal, shownAnimal) || colour != shownColour;
        int cycle = 0;
        long phase = -1;
        if (status.isRunning() && nextRoll() >= 0 && hasPlant()) {
            cycle = cycleTicks(isBoosting(), FarmsServerConfig.limitsMinCycleTicks());
            phase = Math.floorMod(nextRoll(), (long) cycle);
        }
        StallRowControllerBlockEntity row = rack();
        // The panel shows the animal, the status, the cycle and its phase: a roll that changes none leaves it be.
        if (row != null && (sent || status != shownStatus || cycle != shownCycle || phase != shownPhase)) {
            row.hologramChanged();
        }
        shownAnimal = animal;
        shownColour = colour;
        shownStatus = status;
        shownCycle = cycle;
        shownPhase = phase;
        showLamp(server, status.lamp(), sent);
    }

    /** The animal a client draws, from the last update; null for none. */
    public @Nullable ResourceLocation shownAnimal() {
        return shownAnimal;
    }

    /** A sheep's wool colour a client draws, from the last update; null for none. */
    public @Nullable DyeColor shownColour() {
        return shownColour;
    }

    /** The client renderer's data for this stall; null until it draws one. */
    public @Nullable Object renderData() {
        return renderData;
    }

    /** Sets the client renderer's data. */
    public void setRenderData(@Nullable Object data) {
        renderData = data;
    }

    /** What a client draws: the animal and its colour; the stall's state stays on the server. */
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        ResourceLocation animal = shownAnimal;
        if (animal != null) {
            tag.putString(ANIMAL, animal.toString());
        }
        DyeColor colour = shownColour;
        if (colour != null) {
            tag.putString(COLOUR, colour.getSerializedName());
        }
        return tag;
    }

    @Override
    public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider registries) {
        shownAnimal = tag.contains(ANIMAL) ? ResourceLocation.tryParse(tag.getString(ANIMAL)) : null;
        shownColour = tag.contains(COLOUR) ? DyeColor.byName(tag.getString(COLOUR), null) : null;
    }

    @Override
    public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    /** NeoForge's default would run loadAdditional on the update tag; the client's view is read by handleUpdateTag. */
    @Override
    public void onDataPacket(Connection connection, ClientboundBlockEntityDataPacket packet,
            HolderLookup.Provider registries) {
        handleUpdateTag(packet.getTag(), registries);
    }
}
