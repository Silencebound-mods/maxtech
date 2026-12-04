package dev.silencebound.maxtech.lib.shim.gametest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestAssertPosException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.network.registration.ChannelAttributes;

/**
 * Port only (1.21.1): 26.1 GameTestHelper methods 1.21.1 lacks, as static calls (port/rules/saving.py rewrites
 * {@code helper.m(args)} to {@code GameTestHelpers.m(helper, args)}).
 */
public final class GameTestHelpers {
    /**
     * Payloads mods send to players without checking that the client listens. NeoForge 21.1 throws when one goes to a
     * connection that never negotiated it, and the mock player's connection negotiated nothing.
     */
    private static final ResourceLocation[] LOGIN_PAYLOADS = {
            // Jade's CommonProxy.playerJoin (PlayerLoggedInEvent)
            ResourceLocation.fromNamespaceAndPath("jade", "server_ping_v1"),
            // NeoForge's sync of mods' synced data attachments (Thaumaturge's player knowledge, on login)
            ResourceLocation.fromNamespaceAndPath("neoforge", "sync_attachments"),};
    /**
     * Mekanism's clientbound payloads (10.7.19, {@code mekanism.common.network.to_client}), which it sends from player
     * events (log out, start tracking, dimension change, radiation) when it is loaded (-PwithMekanism).
     */
    private static final String[] MEKANISM_PAYLOADS = {"batch_security", "chemical_network", "environmental_radiation",
            "fluid_network", "hit_block", "network_scale", "player_data", "player_radiation", "portal_fx",
            "render_bolt", "reset_client", "set_delta_movement", "sync_security", "transporter_batch",
            "transporter_sync", "update_container", "update_qio", "update_tile"};
    /**
     * Curios' clientbound payloads (9.6.1, {@code curios.common.network.server}), which it sends on join (datapack
     * sync) and on curio changes when it is loaded (-PwithCurios).
     */
    private static final String[] CURIOS_PAYLOADS = {"break", "grabbed_item", "quick_move", "server_page", "set_icons",
            "sync_active", "sync_curios", "sync_data", "sync_modifiers", "sync_render", "sync_stack"};
    /**
     * Ars Nouveau's clientbound payloads (5.14, {@code arsnouveau.common.network.Networking}), which it sends on login,
     * dimension change and datapack sync when it is loaded (-PwithArs).
     */
    private static final String[] ARS_PAYLOADS = {"add_fading_light", "anim_entity", "change_biome",
            "client_delay_effect", "effect", "export_docs", "get_persistent_data", "glow_sync", "highlight_area",
            "init_docs", "joined_server", "no_spam_chat_message", "not_enough_mana", "one_shot_animation",
            "open_glyph_craft", "open_spell_book", "potion_sync", "prestidigitation", "rewind_effect",
            "server_to_client_storage", "set_camera_view", "sync_lit_entities", "sync_player_cap", "sync_tag",
            "terminal_settings", "tick_emitter", "timed_event", "toggle_debug", "toggle_light", "update_book_gui",
            "update_flight", "update_mana", "update_planarium", "update_storage_packet", "warp_position"};
    /**
     * Mods whose every payload is allowed: Thaumaturge (1.1.1, {@code thaumaturge.network.TTPayloads}, more than twenty
     * clientbound payloads) sends its aspect index and more on login and datapack sync when it is loaded
     * (-PwithThaumaturge). KubeJS (2101.7.2) sends {@code kubejs:sync_server_data} and more to every joining player
     * (-PwithKubeJs).
     */
    private static final Set<String> WHOLE_NAMESPACES = Set.of("thaumaturge", "kubejs");

    private GameTestHelpers() {
    }

    /** 26.1's {@code getBlockEntity(pos, type)}: the block entity at {@code pos}, which must be a {@code type}. */
    public static <T extends BlockEntity> T getBlockEntity(GameTestHelper helper, BlockPos pos, Class<T> type) {
        BlockPos absolute = helper.absolutePos(pos);
        BlockEntity blockEntity = helper.getLevel().getBlockEntity(absolute);
        if (blockEntity == null) {
            throw new GameTestAssertPosException("Missing block entity, expected " + type.getSimpleName(), absolute,
                    pos, helper.getTick());
        }
        if (!type.isInstance(blockEntity)) {
            throw new GameTestAssertPosException(
                    "Expected block entity " + type.getSimpleName() + ", got " + blockEntity.getClass().getSimpleName(),
                    absolute, pos, helper.getTick());
        }
        return type.cast(blockEntity);
    }

    /**
     * 1.21.1's {@code makeMockServerPlayerInLevel}, with the payloads of {@link #LOGIN_PAYLOADS} allowed on the mock
     * connection; without that, Jade's login ping makes {@code PlayerList.placeNewPlayer} throw.
     */
    public static ServerPlayer makeMockServerPlayerInLevel(GameTestHelper helper) {
        return makeMockServerPlayerInLevel(helper, "test-mock-player");
    }

    /** {@link #makeMockServerPlayerInLevel(GameTestHelper)} named {@code name}, for commands that select by name. */
    public static ServerPlayer makeMockServerPlayerInLevel(GameTestHelper helper, String name) {
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), name),
                false);
        ServerPlayer player = new ServerPlayer(helper.getLevel().getServer(), helper.getLevel(), cookie.gameProfile(),
                cookie.clientInformation()) {
            @Override
            public boolean isSpectator() {
                return false;
            }

            @Override
            public boolean isCreative() {
                return true;
            }
        };
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        allowModPayloads(connection);
        helper.getLevel().getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        return player;
    }

    /**
     * Lets the mock {@code connection} receive the payloads mods send to players without asking
     * ({@link #LOGIN_PAYLOADS}, Mekanism's, Curios', Ars Nouveau's, Thaumaturge's), as a real client with those mods
     * would.
     */
    public static void allowModPayloads(Connection connection) {
        for (ResourceLocation id : LOGIN_PAYLOADS) {
            ChannelAttributes.getOrCreateAdHocChannels(connection).add(id);
        }
        for (String path : MEKANISM_PAYLOADS) {
            ChannelAttributes.getOrCreateAdHocChannels(connection)
                    .add(ResourceLocation.fromNamespaceAndPath("mekanism", path));
        }
        for (String path : CURIOS_PAYLOADS) {
            ChannelAttributes.getOrCreateAdHocChannels(connection)
                    .add(ResourceLocation.fromNamespaceAndPath("curios", path));
        }
        for (String path : ARS_PAYLOADS) {
            ChannelAttributes.getOrCreateAdHocChannels(connection)
                    .add(ResourceLocation.fromNamespaceAndPath("ars_nouveau", path));
        }
        AllowedChannels allowed = new AllowedChannels();
        allowed.addAll(ChannelAttributes.getOrCreateAdHocChannels(connection));
        connection.channel().attr(ChannelAttributes.ADHOC_CHANNELS).set(allowed);
    }

    /** The listed channels, and every channel of {@link #WHOLE_NAMESPACES}. */
    private static final class AllowedChannels extends HashSet<ResourceLocation> {
        private static final long serialVersionUID = 1L;

        @Override
        public boolean contains(Object o) {
            return super.contains(o)
                    || o instanceof ResourceLocation id && WHOLE_NAMESPACES.contains(id.getNamespace());
        }
    }
}
