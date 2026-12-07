package dev.silencebound.maxtech.farms.material;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.lib.api.registry.Registrar;
import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

/**
 * The mineral beds' blocks (FM4 item 2): per bed four crystal sizes (small, medium and large bud, cluster; vanilla's
 * amethyst cluster block, which never ticks), the living specimen, and the one crystal seed every bed's crystals drop.
 * Nothing grows: the sizes are placed by worldgen as they are.
 */
public final class BedContent {
    /** Crystal sizes, smallest first: id pattern, outline height, outline inset, light, sound. */
    private static final String[] SIZE_IDS = {"small_%s_bud", "medium_%s_bud", "large_%s_bud", "%s_cluster"};
    private static final float[] SIZE_HEIGHTS = {3.0F, 4.0F, 5.0F, 7.0F};
    private static final float[] SIZE_INSETS = {4.0F, 3.0F, 3.0F, 3.0F};
    private static final int[] SIZE_LIGHT = {1, 2, 4, 5};
    private static final SoundType[] SIZE_SOUNDS = {SoundType.SMALL_AMETHYST_BUD, SoundType.MEDIUM_AMETHYST_BUD,
            SoundType.LARGE_AMETHYST_BUD, SoundType.AMETHYST_CLUSTER};

    private static final Registrar<Item> ITEMS = Registrars.create(MaxtechFarms.MOD_ID, Registries.ITEM);
    private static final Registrar<Block> BLOCKS = Registrars.create(MaxtechFarms.MOD_ID, Registries.BLOCK);
    private static final List<RegistryEntry<Item, ? extends Item>> ALL_ITEMS = new ArrayList<>();
    private static final List<RegistryEntry<Block, ? extends Block>> ALL_BLOCKS = new ArrayList<>();
    private static final Map<MineralBed, List<RegistryEntry<Block, AmethystClusterBlock>>> CRYSTALS = new EnumMap<>(
            MineralBed.class);
    private static final Map<MineralBed, RegistryEntry<Block, LivingSpecimenBlock>> SPECIMENS = new EnumMap<>(
            MineralBed.class);

    /** What every bed's buds and clusters drop; grows into cultured crystals in a mineral vat (FM4 item 9). */
    public static final RegistryEntry<Item, Item> CRYSTAL_SEED;

    static {
        for (MineralBed bed : MineralBed.values()) {
            List<RegistryEntry<Block, AmethystClusterBlock>> sizes = new ArrayList<>();
            for (int size = 0; size < SIZE_IDS.length; size++) {
                sizes.add(crystal(SIZE_IDS[size].replace("%s", bed.crystal()), bed, size));
            }
            CRYSTALS.put(bed, List.copyOf(sizes));
            SPECIMENS.put(bed, registerSpecimen(bed));
        }
        CRYSTAL_SEED = ITEMS.register("crystal_seed",
                (ResourceLocation id) -> new CrystalSeedItem(new Item.Properties()));
        ALL_ITEMS.add(CRYSTAL_SEED);
    }

    private BedContent() {
    }

    /** Loads the class so its entries are queued before registration; called from {@link MaxtechFarms#init()}. */
    public static void init() {
    }

    /** The bed's crystals, smallest first: small, medium and large bud, then the cluster. */
    public static List<RegistryEntry<Block, AmethystClusterBlock>> crystals(MineralBed bed) {
        return CRYSTALS.getOrDefault(bed, List.of());
    }

    /** The bed's full-grown cluster, the last of {@link #crystals}. */
    public static RegistryEntry<Block, AmethystClusterBlock> cluster(MineralBed bed) {
        List<RegistryEntry<Block, AmethystClusterBlock>> sizes = crystals(bed);
        return sizes.get(sizes.size() - 1);
    }

    /** The bed's living specimen block. */
    public static RegistryEntry<Block, LivingSpecimenBlock> specimen(MineralBed bed) {
        RegistryEntry<Block, LivingSpecimenBlock> specimen = SPECIMENS.get(bed);
        if (specimen == null) {
            throw new IllegalStateException("no specimen for " + bed);
        }
        return specimen;
    }

    /** Every block of this class, bed by bed: crystals, then the specimen. */
    public static List<RegistryEntry<Block, ? extends Block>> blocks() {
        return List.copyOf(ALL_BLOCKS);
    }

    /** Every item of this class in creative tab order, the crystal seed last. */
    public static List<RegistryEntry<Item, ? extends Item>> items() {
        return List.copyOf(ALL_ITEMS);
    }

    private static RegistryEntry<Block, AmethystClusterBlock> crystal(String name, MineralBed bed, int size) {
        RegistryEntry<Block, AmethystClusterBlock> block = BLOCKS.register(name,
                (ResourceLocation id) -> new AmethystClusterBlock(SIZE_HEIGHTS[size], SIZE_INSETS[size],
                        BlockBehaviour.Properties.of().mapColor(color(bed)).forceSolidOn().noOcclusion()
                                .sound(SIZE_SOUNDS[size]).strength(1.5F).lightLevel(state -> SIZE_LIGHT[size])
                                .pushReaction(PushReaction.DESTROY)));
        add(name, block);
        return block;
    }

    private static RegistryEntry<Block, LivingSpecimenBlock> registerSpecimen(MineralBed bed) {
        SoundType sound = switch (bed) {
            case PHOSPHORITE -> SoundType.MOSS;
            case CINDERITE -> SoundType.FUNGUS;
            case VOID_SALT -> SoundType.SPORE_BLOSSOM;
        };
        RegistryEntry<Block, LivingSpecimenBlock> block = BLOCKS.register(bed.specimen(),
                (ResourceLocation id) -> new LivingSpecimenBlock(bed,
                        BlockBehaviour.Properties.of().mapColor(color(bed)).noCollission().instabreak().sound(sound)
                                .pushReaction(PushReaction.DESTROY)));
        add(bed.specimen(), block);
        return block;
    }

    private static MapColor color(MineralBed bed) {
        return switch (bed) {
            case PHOSPHORITE -> MapColor.COLOR_YELLOW;
            case CINDERITE -> MapColor.COLOR_ORANGE;
            case VOID_SALT -> MapColor.COLOR_PURPLE;
        };
    }

    private static void add(String name, RegistryEntry<Block, ? extends Block> block) {
        ALL_BLOCKS.add(block);
        ALL_ITEMS.add(ITEMS.register(name, (ResourceLocation id) -> new BlockItem(block.get(), new Item.Properties())));
    }
}
