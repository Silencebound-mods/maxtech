package dev.silencebound.maxtech.storage.crafting.cpu;

import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import dev.silencebound.maxtech.lib.content.BlockEntry;
import dev.silencebound.maxtech.lib.content.BlockLoot;
import dev.silencebound.maxtech.lib.content.BlockModel;
import dev.silencebound.maxtech.lib.content.ContentRecipe;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockPreviews;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.crafting.cpu.client.JobToasts;
import dev.silencebound.maxtech.storage.crafting.job.CraftingOutputs;
import dev.silencebound.maxtech.storage.crafting.job.JobNotice;
import dev.silencebound.maxtech.storage.crafting.job.JobToastPayload;
import dev.silencebound.maxtech.storage.crafting.job.QueueBackgroundCrafting;
import dev.silencebound.maxtech.storage.crafting.worker.CraftingDeliveries;
import dev.silencebound.maxtech.storage.crafting.stock.BackgroundCrafts;
import dev.silencebound.maxtech.storage.material.MaterialTags;
import dev.silencebound.maxtech.storage.registry.ModContent;
import dev.silencebound.maxtech.lib.api.info.InfoFormat;
import java.util.Set;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.recipes.RecipeCategory;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.material.MapColor;

/**
 * The crafting CPU (M7 C3, C4): three tiered cores, the storage, lane and cache part blocks, three co-processor tiers
 * that add lanes past the tier's cap, the core's block entity type, info and toast texts, recipes and the finished-job
 * toast payload. Placeholder textures until the owner picks the look.
 */
public final class CpuContent {
    public static final TagKey<Item> CORE_1_TAG = MaterialTags.component("crafting_cpu_tier_1");
    public static final TagKey<Item> CORE_2_TAG = MaterialTags.component("crafting_cpu_tier_2");

    public static final BlockEntry<CpuCoreBlock, CpuCoreItem> CORE_1 = core(CpuTier.TIER_1, "I",
            // Tantalite tier, built from tier-2 parts.
            (recipes,
                    item) -> recipes.shaped(RecipeCategory.MISC, item).pattern("PTP").pattern("LCL").pattern("PTP")
                            .define('P', MaterialTags.SIGNAL_ALLOY_PLATE).define('T', MaterialTags.TANTALUM_INGOT)
                            .define('L', MaterialTags.component("advanced_logic_processor"))
                            .define('C', MaterialTags.component("tantalum_capacitor"))
                            .unlockedBy("has_advanced_logic_processor",
                                    recipes.has(MaterialTags.component("advanced_logic_processor")))
                            .save(recipes.output()));
    public static final BlockEntry<CpuCoreBlock, CpuCoreItem> CORE_2 = core(CpuTier.TIER_2, "II",
            (recipes, item) -> recipes.shaped(RecipeCategory.MISC, item).pattern("DED").pattern("ECE").pattern("DED")
                    .define('D', MaterialTags.DATA_CRYSTAL).define('E', MaterialTags.component("elite_logic_processor"))
                    .define('C', CORE_1_TAG).unlockedBy("has_crafting_cpu", recipes.has(CORE_1_TAG))
                    .save(recipes.output()));
    public static final BlockEntry<CpuCoreBlock, CpuCoreItem> CORE_3 = core(CpuTier.TIER_3, "III",
            (recipes, item) -> recipes.shaped(RecipeCategory.MISC, item).pattern("VLV").pattern("ECE").pattern("VLV")
                    .define('V', MaterialTags.VOID_CRYSTAL).define('L', MaterialTags.component("void_lattice"))
                    .define('E', MaterialTags.component("elite_memory_processor")).define('C', CORE_2_TAG)
                    .unlockedBy("has_crafting_cpu", recipes.has(CORE_2_TAG)).save(recipes.output()));

    public static final BlockEntry<CpuPartBlock, BlockItem> STORAGE = part(CpuPart.STORAGE, "Crafting CPU Storage",
            "advanced_memory_processor");
    public static final BlockEntry<CpuPartBlock, BlockItem> LANE = part(CpuPart.LANE, "Crafting CPU Lane",
            "advanced_logic_processor");
    public static final BlockEntry<CpuPartBlock, BlockItem> CACHE = part(CpuPart.CACHE, "Crafting CPU Cache",
            "advanced_signal_processor");

    public static final TagKey<Item> CO_PROCESSOR_BASIC_TAG = MaterialTags.component("crafting_cpu_co_processor_basic");
    public static final TagKey<Item> CO_PROCESSOR_ADVANCED_TAG = MaterialTags
            .component("crafting_cpu_co_processor_advanced");

    // Co-processors scale like the cores: each tier is built from the one below on the next rung of the ladder.
    public static final BlockEntry<CpuPartBlock, BlockItem> CO_PROCESSOR_BASIC = coProcessor(CpuPart.CO_PROCESSOR_BASIC,
            "Basic Co-Processor",
            (recipes, item) -> recipes.shaped(RecipeCategory.MISC, item).pattern("PLP").pattern("STS").pattern("PLP")
                    .define('P', MaterialTags.SIGNAL_ALLOY_PLATE)
                    .define('L', MaterialTags.component("advanced_logic_processor"))
                    .define('S', MaterialTags.component("advanced_signal_processor"))
                    .define('T', MaterialTags.TANTALUM_INGOT).unlockedBy("has_advanced_logic_processor",
                            recipes.has(MaterialTags.component("advanced_logic_processor")))
                    .save(recipes.output()));
    public static final BlockEntry<CpuPartBlock, BlockItem> CO_PROCESSOR_ADVANCED = coProcessor(
            CpuPart.CO_PROCESSOR_ADVANCED, "Advanced Co-Processor",
            (recipes, item) -> recipes.shaped(RecipeCategory.MISC, item).pattern("DED").pattern("ECE").pattern("DED")
                    .define('D', MaterialTags.DATA_CRYSTAL).define('E', MaterialTags.component("elite_logic_processor"))
                    .define('C', CO_PROCESSOR_BASIC_TAG)
                    .unlockedBy("has_co_processor", recipes.has(CO_PROCESSOR_BASIC_TAG)).save(recipes.output()));
    public static final BlockEntry<CpuPartBlock, BlockItem> CO_PROCESSOR_ELITE = coProcessor(CpuPart.CO_PROCESSOR_ELITE,
            "Elite Co-Processor",
            (recipes, item) -> recipes.shaped(RecipeCategory.MISC, item).pattern("VLV").pattern("ECE").pattern("VLV")
                    .define('V', MaterialTags.VOID_CRYSTAL).define('L', MaterialTags.component("void_lattice"))
                    .define('E', MaterialTags.component("elite_signal_processor"))
                    .define('C', CO_PROCESSOR_ADVANCED_TAG)
                    .unlockedBy("has_co_processor", recipes.has(CO_PROCESSOR_ADVANCED_TAG)).save(recipes.output()));

    public static final RegistryEntry<BlockEntityType<?>, BlockEntityType<CpuCoreBlockEntity>> CORE_BLOCK_ENTITY = Registrars
            .create(MaxtechStorage.MOD_ID, Registries.BLOCK_ENTITY_TYPE)
            .register("crafting_cpu", () -> new BlockEntityType<>(CpuCoreBlockEntity::new,
                    Set.of(CORE_1.get(), CORE_2.get(), CORE_3.get()), null));

    private static final String INFO = "info." + MaxtechStorage.MOD_ID + ".crafting_cpu.";
    public static final String INFO_STATS = INFO + "stats";
    /** {@link #INFO_STATS} with the lanes co-processors add. */
    public static final String INFO_STATS_CO = INFO + "stats_co";
    public static final String INFO_CONFLICT = INFO + "conflict";
    public static final String INFO_IDLE = INFO + "idle";
    public static final String INFO_RUNNING = INFO + "running";
    public static final String INFO_STALLED = INFO + "stalled";
    public static final String INFO_RETURNING = INFO + "returning";
    public static final String TOAST_ITEM = "toast." + MaxtechStorage.MOD_ID + ".crafting.item";
    /** A job cancelled by a named player (B09 item 21d). */
    public static final String TOAST_CANCELLED_BY = "toast." + MaxtechStorage.MOD_ID + ".crafting.cancelled_by";
    /** The second line of a team member's toast: the requester's name and the item line. */
    public static final String TOAST_TEAM = "toast." + MaxtechStorage.MOD_ID + ".crafting.team";

    private static final String VIEW = "gui." + MaxtechStorage.MOD_ID + ".crafting_cpu.";
    /** The progress view's tag beside the title: tier, steps and lanes. */
    public static final String VIEW_SIZE = VIEW + "size";
    public static final String VIEW_IDLE = VIEW + "idle";
    public static final String VIEW_IDLE_HINT = VIEW + "idle_hint";
    public static final String VIEW_LOADING = VIEW + "loading";
    public static final String VIEW_ELAPSED = VIEW + "elapsed";
    public static final String VIEW_ELAPSED_UNKNOWN = VIEW + "elapsed_unknown";
    public static final String VIEW_LEFT = VIEW + "left";
    public static final String VIEW_LEFT_HINT = VIEW + "left_hint";
    public static final String VIEW_LIST = VIEW + "view_list";
    public static final String VIEW_STALLED = VIEW + "stalled";
    public static final String VIEW_WAITING_LINE = VIEW + "waiting_line";
    public static final String VIEW_NOTHING_WAITING = VIEW + "nothing_waiting";
    public static final String VIEW_USAGE = VIEW + "usage";
    public static final String VIEW_STARTED_BY = VIEW + "started_by";
    public static final String VIEW_STARTED_AUTO = VIEW + "started_auto";
    public static final String VIEW_OVERVIEW = VIEW + "overview";
    public static final String VIEW_COUNT = VIEW + "count";
    public static final String VIEW_IN_FLIGHT = VIEW + "in_flight";
    public static final String VIEW_FROM_STORAGE = VIEW + "from_storage";
    public static final String VIEW_WAITING_FOR = VIEW + "waiting_for";
    public static final String VIEW_MISSING_INPUT = VIEW + "missing_input";
    public static final String VIEW_NO_POWER = VIEW + "no_power";
    public static final String VIEW_PROVIDER_AT = VIEW + "provider_at";
    /** A Recipe Book step's worker group: "2 of 5 busy". */
    public static final String VIEW_WORKERS = VIEW + "workers";
    /** A step whose recipe no worker on the network runs. */
    public static final String VIEW_NO_WORKERS = VIEW + "no_workers";
    /** One stuck worker of a step's group, on expand: "Stuck at 10 64 -3: the machine is full". */
    public static final String VIEW_WORKER_STUCK = VIEW + "worker_stuck";
    public static final String VIEW_FOLDED = VIEW + "folded";

    static {
        ModContent.CONTENT.translation(CpuMenu.NO_NETWORK_KEY, "This CPU is on no network");
        ModContent.CONTENT.translation(CpuMenu.DENIED_KEY, "You have no access to this CPU's network");
        ModContent.CONTENT.translation(VIEW_SIZE, "Tier %s · %s steps · %s lanes");
        ModContent.CONTENT.translation(VIEW_IDLE, "Idle: no job");
        ModContent.CONTENT.translation(VIEW_IDLE_HINT,
                "Jobs from a crafting terminal run on the smallest free CPU they fit; this one takes jobs of up to %s steps.");
        ModContent.CONTENT.translation(VIEW_LOADING, "Loading the job...");
        ModContent.CONTENT.translation(VIEW_ELAPSED, "%s elapsed");
        ModContent.CONTENT.translation(VIEW_ELAPSED_UNKNOWN, "elapsed unknown");
        ModContent.CONTENT.translation(VIEW_LEFT, "~%s left");
        ModContent.CONTENT.translation(VIEW_LEFT_HINT, "Approximate: the crafts left at the pace of those done so far");
        ModContent.CONTENT.translation(VIEW_LIST, "List");
        ModContent.CONTENT.translation(VIEW_STALLED, "Waiting for power");
        ModContent.CONTENT.translation(VIEW_WAITING_LINE, "%s waits: %s");
        ModContent.CONTENT.translation(VIEW_NOTHING_WAITING, "No step is waiting");
        ModContent.CONTENT.translation(VIEW_USAGE, "Lanes %s/%s · %s MU/t");
        ModContent.CONTENT.translation(VIEW_STARTED_BY, "Started by %s, %s");
        ModContent.CONTENT.translation(VIEW_STARTED_AUTO, "Started by automation, %s");
        ModContent.CONTENT.translation(VIEW_OVERVIEW, "Overview");
        ModContent.CONTENT.translation(VIEW_COUNT, "%s/%s");
        ModContent.CONTENT.translation(VIEW_IN_FLIGHT, "%s in flight");
        ModContent.CONTENT.translation(VIEW_FROM_STORAGE, "From storage");
        ModContent.CONTENT.translation(VIEW_WAITING_FOR, "Waiting: %s");
        ModContent.CONTENT.translation(VIEW_MISSING_INPUT, "missing input");
        ModContent.CONTENT.translation(VIEW_NO_POWER, "no power");
        ModContent.CONTENT.translation(VIEW_PROVIDER_AT, "Worker at %s %s %s");
        ModContent.CONTENT.translation(VIEW_WORKERS, "%s of %s busy");
        ModContent.CONTENT.translation(VIEW_NO_WORKERS, "No worker");
        ModContent.CONTENT.translation(VIEW_WORKER_STUCK, "Stuck at %s %s %s: %s");
        ModContent.CONTENT.translation(VIEW_FOLDED, "Folded: shows the worst state below it");
        for (CpuNodeState state : CpuNodeState.values()) {
            ModContent.CONTENT.translation(state.translationKey(), state.english());
        }
        ModContent.CONTENT.translation(INFO_STATS, "CPU: %s steps, %s lanes, %s crafts per dispatch");
        ModContent.CONTENT.translation(INFO_STATS_CO,
                "CPU: %s steps, %s lanes (%s from co-processors), %s crafts per dispatch");
        ModContent.CONTENT.translation(INFO_CONFLICT, "Another CPU core touches this cluster: neither runs");
        ModContent.CONTENT.translation(INFO_IDLE, "Idle");
        ModContent.CONTENT.translation(INFO_RUNNING, "Crafting %s %s");
        ModContent.CONTENT.translation(INFO_STALLED, "Stalled without power: %s %s");
        ModContent.CONTENT.translation(INFO_RETURNING, "Job ended; waiting for room in storage for %s");
        ModContent.CONTENT.translation(TOAST_ITEM, "%s x %s");
        ModContent.CONTENT.translation(TOAST_CANCELLED_BY, "Crafting cancelled by %s");
        ModContent.CONTENT.translation(TOAST_TEAM, "%s's job: %s");
        ModContent.CONTENT.translation(JobNotice.DONE.toastKey(), "Crafting done");
        ModContent.CONTENT.translation(JobNotice.MISSING.toastKey(), "Crafting stopped: %s x %s missing");
        ModContent.CONTENT.translation(JobNotice.PROVIDER_LOCKED.toastKey(),
                "Crafting held up: its workers are busy or stuck");
        ModContent.CONTENT.translation(JobNotice.RECIPE_CHANGED.toastKey(), "Crafting stopped: a recipe changed");
        ModContent.CONTENT.translation(JobNotice.STOPPED.toastKey(), "Crafting stopped");
        ModContent.CONTENT.translation(JobNotice.CANCELLED.toastKey(), "Crafting cancelled");
        ModContent.CONTENT.translation(JobNotice.WAITING_CPU.reasonKey(), "A job of yours waits for a free CPU");
        ModContent.CONTENT.translation(JobNotice.WAITING_POWER.reasonKey(), "A job of yours waits for power");
        ModContent.CONTENT.translation(JobNotice.MISSING.reasonKey(), "A job of yours stopped: items missing");
        ModContent.CONTENT.translation(JobNotice.PROVIDER_LOCKED.reasonKey(),
                "A job of yours is held up: its workers are busy or stuck");
        ModContent.CONTENT.translation(JobNotice.RECIPE_CHANGED.reasonKey(),
                "A job of yours stopped: a recipe changed");
        ModContent.CONTENT.translation(JobNotice.STOPPED.reasonKey(), "A job of yours stopped");
    }

    private CpuContent() {
    }

    private static BlockEntry<CpuCoreBlock, CpuCoreItem> core(CpuTier tier, String roman,
            ContentRecipe<? super CpuCoreItem> recipe) {
        String name = "crafting_cpu_tier_" + tier.level();
        return ModContent.CONTENT.block(name, p -> new CpuCoreBlock(tier, p))
                .properties(p -> p.mapColor(MapColor.COLOR_CYAN).strength(3.0F, 6.0F).sound(SoundType.METAL))
                .item((block, p) -> new CpuCoreItem(block, p))
                .model(BlockModel.existing(MaxtechStorage.id("block/" + name))).lang("Crafting CPU " + roman)
                .loot(BlockLoot.SELF).tag(BlockTags.MINEABLE_WITH_PICKAXE).itemTag(MaterialTags.component(name))
                .recipe(recipe).creativeTab().register();
    }

    private static BlockEntry<CpuPartBlock, BlockItem> part(CpuPart part, String lang, String processor) {
        TagKey<Item> processorTag = MaterialTags.component(processor);
        String name = "crafting_cpu_" + part.partName();
        return ModContent.CONTENT.block(name, p -> new CpuPartBlock(part, p))
                .properties(p -> p.mapColor(MapColor.COLOR_CYAN).strength(3.0F, 6.0F).sound(SoundType.METAL))
                .simpleItem().model(BlockModel.existing(MaxtechStorage.id("block/" + name))).lang(lang)
                .loot(BlockLoot.SELF).tag(BlockTags.MINEABLE_WITH_PICKAXE)
                .recipe((recipes, item) -> recipes.shaped(RecipeCategory.MISC, item).pattern("PXP").pattern("XTX")
                        .pattern("PXP").define('P', MaterialTags.SIGNAL_ALLOY_PLATE).define('X', processorTag)
                        .define('T', MaterialTags.TANTALUM_INGOT)
                        .unlockedBy("has_" + processor, recipes.has(processorTag)).save(recipes.output()))
                .creativeTab().register();
    }

    private static BlockEntry<CpuPartBlock, BlockItem> coProcessor(CpuPart part, String lang,
            ContentRecipe<? super BlockItem> recipe) {
        String name = "crafting_cpu_" + part.partName();
        return ModContent.CONTENT.block(name, p -> new CpuPartBlock(part, p))
                .properties(p -> p.mapColor(MapColor.COLOR_CYAN).strength(3.0F, 6.0F).sound(SoundType.METAL))
                .simpleItem().model(BlockModel.existing(MaxtechStorage.id("block/" + name))).lang(lang)
                .loot(BlockLoot.SELF).tag(BlockTags.MINEABLE_WITH_PICKAXE).itemTag(MaterialTags.component(name))
                .recipe(recipe).creativeTab().register();
    }

    /** The stats line of {@code stats}: {@link #INFO_STATS}, or {@link #INFO_STATS_CO} with co-processor lanes. */
    public static Component statsLine(CpuStats stats) {
        if (stats.coLanes() > 0) {
            return Component.translatable(INFO_STATS_CO, InfoFormat.number(stats.steps()),
                    InfoFormat.number(stats.lanes()), InfoFormat.number(stats.coLanes()),
                    InfoFormat.number(stats.batch()));
        }
        return Component.translatable(INFO_STATS, InfoFormat.number(stats.steps()), InfoFormat.number(stats.lanes()),
                InfoFormat.number(stats.batch()));
    }

    /**
     * Loads the class during mod construction, installs the job queue for background crafts, registers the toast and
     * the CPU's multiblock preview.
     */
    public static void init() {
        MultiblockPreviews.register(CpuCluster.TYPE, CpuCluster.PREVIEW);
        BackgroundCrafts.install(QueueBackgroundCrafting.INSTANCE);
        CraftingDeliveries.listen(CraftingOutputs.INSTANCE);
        Platform.get().network().registerToClient(MaxtechStorage.MOD_ID, JobToastPayload.TYPE,
                JobToastPayload.STREAM_CODEC, (payload, player) -> JobToasts.show(payload));
        Platform.get().network().registerToClient(MaxtechStorage.MOD_ID, CpuStatus.TYPE, CpuStatus.CODEC,
                (payload, player) -> {
                    if (player.containerMenu instanceof CpuMenu menu && menu.containerId == payload.containerId()) {
                        menu.accept(payload);
                    }
                });
    }
}
