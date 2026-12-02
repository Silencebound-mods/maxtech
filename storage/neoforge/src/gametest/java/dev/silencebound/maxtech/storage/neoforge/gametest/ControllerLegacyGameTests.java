package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.multiblock.Multiblock;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockConnections;
import dev.silencebound.maxtech.lib.api.multiblock.Multiblocks;
import dev.silencebound.maxtech.lib.api.save.SaveFormat;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.saving.Nbt;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.controller.ControllerBlockEntity;
import dev.silencebound.maxtech.storage.controller.ControllerContent;
import dev.silencebound.maxtech.storage.controller.ControllerMultiblock;
import dev.silencebound.maxtech.storage.controller.ControllerStatus;
import dev.silencebound.maxtech.storage.controller.ControllerBlock;
import dev.silencebound.maxtech.storage.save.StorageSaveFormats;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * A controller saved by a beta build (block entity data version 8, before Lib kept the multiblock) loads onto Lib: the
 * fixture {@code fixtures/controller_beta.snbt} is a structure of 18 controller blocks in a row as the beta saved them
 * (the primary at the west end with its member lists, 7 active members, 10 dark ones over the base cap of 8, FE in the
 * primary and in the last dark block, which lies in another chunk than the primary). Its blocks are put into the level
 * as a chunk load does (block states without placement hooks, then the block entities with their saved data, the far
 * member first): one controller with the same primary, counts and dark blocks, the far member back in it, the FE kept,
 * the connected textures written, and the next save in Lib's format.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class ControllerLegacyGameTests {
    private static final String BETA = "controller_beta_fixture_loads";
    private static final String FIXTURE = "/fixtures/controller_beta.snbt";

    static {
        StorageTestEnvironment.init();
        StorageTests.function(BETA, StorageTestEnvironment.clearing(ControllerLegacyGameTests::betaFixture));
    }

    private ControllerLegacyGameTests() {
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        StorageTests.test(event,
                event.registerEnvironment(MaxtechStorage.id("controller_legacy"), StorageTestEnvironment.plain()), BETA,
                MaxtechStorage.id("empty_42x4x27"), 200);
    }

    private static void betaFixture(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = helper.absolutePos(BlockPos.ZERO);
        List<StructureTemplate.StructureBlockInfo> blocks = fixture(level, origin);
        helper.assertValueEqual(blocks.size(), 18, "fixture blocks");
        BlockPos core = origin.offset(1, 1, 1);
        BlockPos far = origin.offset(18, 1, 1);
        helper.assertTrue(!new ChunkPos(core).equals(new ChunkPos(far)), "the far member lies in another chunk");
        // As a chunk load: the block states without onPlace, then the block entities, the far member's first.
        for (StructureTemplate.StructureBlockInfo info : blocks) {
            putState(level, info.pos(), info.state());
        }
        List<StructureTemplate.StructureBlockInfo> order = new ArrayList<>(blocks);
        order.sort((a, b) -> Boolean.compare(!a.pos().equals(far), !b.pos().equals(far)));
        for (StructureTemplate.StructureBlockInfo info : order) {
            CompoundTag nbt = info.nbt();
            if (nbt == null) {
                throw new GameTestAssertException("fixture block without data at " + info.pos());
            }
            loadEntity(level, info.pos(), betaData(nbt, info.pos(), origin));
        }
        long corePos = core.asLong();
        helper.startSequence().thenWaitUntil(() -> {
            Multiblock<ControllerMultiblock.State> multiblock = Multiblocks.find(ControllerMultiblock.TYPE, level, far)
                    .orElseThrow(() -> new GameTestAssertException("the far member is in no multiblock"));
            helper.assertValueEqual(multiblock.core(), corePos, "the beta primary is Lib's core");
            helper.assertValueEqual(multiblock.placedAt(), 100L, "placed when the beta save says");
            helper.assertValueEqual(multiblock.members().size(), 8, "active blocks");
            helper.assertValueEqual(multiblock.darkMembers().size(), 10, "dark blocks");
            // Lib writes the connections on the core's tick after its load.
            helper.assertTrue(
                    level.getBlockState(origin.offset(5, 1, 1))
                            .getValue(MultiblockConnections.properties()[Direction.EAST.get3DDataValue()]),
                    "connected textures written");
        }).thenExecute(() -> {
            ControllerBlockEntity primary = entity(level, core);
            helper.assertTrue(primary.isPrimary(), "the beta primary is primary");
            helper.assertValueEqual(primary.blockCount(), 8, "blocks under the cap");
            helper.assertValueEqual(primary.darkBlocks().size(), 10, "dark blocks");
            helper.assertValueEqual(primary.cap(), 8, "the saved cap");
            helper.assertTrue(primary.overCapacity(), "over the cap");
            helper.assertValueEqual(primary.networkName(), "Beta Vault", "name kept");
            ControllerBlockEntity farMember = entity(level, far);
            helper.assertFalse(farMember.isPrimary(), "the far block is a member");
            helper.assertValueEqual(farMember.primaryPos(), corePos, "of the beta primary");
            helper.assertTrue(farMember.isDark(), "dark, as saved");
            helper.assertFalse(entity(level, origin.offset(8, 1, 1)).isDark(), "the eighth block is lit");
            long total = 0;
            for (StructureTemplate.StructureBlockInfo info : blocks) {
                total += entity(level, info.pos()).buffer().stored();
            }
            helper.assertValueEqual(total, 5_700L, "no FE lost or doubled");
            BlockState middle = level.getBlockState(origin.offset(5, 1, 1));
            BlockState west = level.getBlockState(core);
            helper.assertTrue(
                    middle.hasProperty(ControllerBlock.STATUS)
                            && middle.getValue(ControllerBlock.STATUS) == ControllerStatus.ONLINE,
                    "the beta state's status");
            int middleMask = MultiblockConnections.mask(middle);
            int westMask = MultiblockConnections.mask(west);
            helper.assertValueEqual(middleMask, bit(Direction.EAST) | bit(Direction.WEST), "a middle block joins both");
            helper.assertValueEqual(westMask, bit(Direction.EAST), "the west end joins east only");
            CompoundTag saved = primary.saveWithoutMetadata(level.registryAccess());
            helper.assertTrue(saved.contains("multiblock"), "saved in Lib's record");
            helper.assertFalse(saved.contains("blocks") || saved.contains("dark") || saved.contains("over"),
                    "the beta lists are gone");
            helper.assertValueEqual(Nbt.getIntOr(saved, SaveFormat.VERSION_KEY, 0),
                    StorageSaveFormats.BLOCK_ENTITIES.currentVersion(), "saved in the new version");
        }).thenSucceed();
    }

    private static int bit(Direction side) {
        return 1 << side.get3DDataValue();
    }

    /** The fixture's controller blocks placed at {@code origin}, with their beta data. */
    private static List<StructureTemplate.StructureBlockInfo> fixture(ServerLevel level, BlockPos origin) {
        try (InputStream in = ControllerLegacyGameTests.class.getResourceAsStream(FIXTURE)) {
            if (in == null) {
                throw new GameTestAssertException("no fixture " + FIXTURE);
            }
            CompoundTag tag = NbtUtils.snbtToStructure(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            StructureTemplate template = new StructureTemplate();
            template.load(level.holderLookup(Registries.BLOCK), tag);
            return template.filterBlocks(origin, new StructurePlaceSettings(), ControllerContent.CONTROLLER.get());
        } catch (IOException | com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            throw new GameTestAssertException("fixture unreadable: " + e);
        }
    }

    /**
     * The beta data of the block at {@code pos} as its chunk would hold it: positions saved relative to the fixture's
     * origin moved to {@code origin}, and the block's own position.
     */
    private static CompoundTag betaData(CompoundTag nbt, BlockPos pos, BlockPos origin) {
        CompoundTag tag = nbt.copy();
        for (String key : new String[]{"blocks", "dark"}) {
            long[] positions = tag.getLongArray(key);
            for (int i = 0; i < positions.length; i++) {
                positions[i] = BlockPos.of(positions[i]).offset(origin).asLong();
            }
            tag.putLongArray(key, positions);
        }
        if (tag.contains("primary")) {
            tag.putLong("primary", BlockPos.of(tag.getLong("primary")).offset(origin).asLong());
        }
        tag.putInt("x", pos.getX());
        tag.putInt("y", pos.getY());
        tag.putInt("z", pos.getZ());
        return tag;
    }

    /** Sets {@code state} at {@code pos} in its chunk's section, as a chunk load has it: no hooks, no block entity. */
    private static void putState(ServerLevel level, BlockPos pos, BlockState state) {
        LevelChunk chunk = level.getChunkAt(pos);
        chunk.getSection(chunk.getSectionIndex(pos.getY())).setBlockState(pos.getX() & 15, pos.getY() & 15,
                pos.getZ() & 15, state);
        chunk.setUnsaved(true);
    }

    /** Loads the block entity at {@code pos} from {@code tag} into its chunk, as a chunk load does. */
    private static void loadEntity(ServerLevel level, BlockPos pos, CompoundTag tag) {
        BlockEntity loaded = BlockEntity.loadStatic(pos, level.getBlockState(pos), tag, level.registryAccess());
        if (loaded == null) {
            throw new GameTestAssertException("nothing loaded at " + pos.toShortString());
        }
        level.getChunkAt(pos).addAndRegisterBlockEntity(loaded);
    }

    private static ControllerBlockEntity entity(ServerLevel level, BlockPos pos) {
        if (level.getBlockEntity(pos) instanceof ControllerBlockEntity entity) {
            return entity;
        }
        throw new GameTestAssertException("no controller at " + pos.toShortString());
    }
}
