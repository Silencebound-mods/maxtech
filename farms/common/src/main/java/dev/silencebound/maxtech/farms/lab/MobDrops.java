package dev.silencebound.maxtech.farms.lab;

import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.mineral.MineralCultures;
import dev.silencebound.maxtech.farms.specimen.DangerClasses;
import dev.silencebound.maxtech.lib.api.net.Payloads;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.ReloadableServerRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.level.storage.loot.LootTable;
import org.jetbrains.annotations.VisibleForTesting;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * What one kill of each mob drops in a gel vat ({@link DropSummary}), for the specimen tooltip: loot tables are server
 * data, so the server summarises them once per data load and the loader module sends it to each player when they join
 * and to everyone after {@code /reload}. The loader module makes the server's summary when the server has started and
 * again on the sync after a reload, from the tables the vat rolls (a fresh mob's own table, as {@link LabRolls} gets
 * it, in its common tier), so a join only sends the ready one; the client keeps the last one it got until it leaves the
 * world. Server parts on the server thread, client parts on the client's.
 */
public final class MobDrops {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** Most drops sent per mob, so a modded table cannot bloat the payload. */
    public static final int MAX_DROPS = 16;

    /** One mob's drops. */
    public record Mob(ResourceLocation type, List<DropSummary.Drop> drops) {
        public Mob {
            drops = List.copyOf(drops);
        }
    }

    /** Every summarised mob, server to client. Immutable; any thread. */
    public record Payload(List<Mob> mobs) implements CustomPacketPayload {
        public static final Type<Payload> TYPE = new Type<>(MaxtechFarms.id("mob_drops"));
        private static final StreamCodec<ByteBuf, DropSummary.Drop> DROP = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, DropSummary.Drop::item, ByteBufCodecs.VAR_INT, DropSummary.Drop::min,
                ByteBufCodecs.VAR_INT, DropSummary.Drop::max, ByteBufCodecs.FLOAT, DropSummary.Drop::chance,
                DropSummary.Drop::new);
        private static final StreamCodec<ByteBuf, Mob> MOB = StreamCodec.composite(ResourceLocation.STREAM_CODEC,
                Mob::type, DROP.apply(ByteBufCodecs.list(MAX_DROPS)), Mob::drops, Mob::new);
        public static final StreamCodec<ByteBuf, Payload> STREAM_CODEC = MOB.apply(ByteBufCodecs.list())
                .map(Payload::new, Payload::mobs);

        public Payload {
            mobs = List.copyOf(mobs);
        }

        @Override
        public Type<Payload> type() {
            return TYPE;
        }
    }

    private static @Nullable Payload made;
    private static ReloadableServerRegistries.@Nullable Holder madeFor;
    private static volatile Map<ResourceLocation, List<DropSummary.Drop>> known = Map.of();

    private MobDrops() {
    }

    /** Registers the payload; called once during mod construction. */
    public static void init() {
        Payloads.registerToClient(MaxtechFarms.MOD_ID, Payload.TYPE, Payload.STREAM_CODEC,
                (payload, player) -> accept(payload));
    }

    /**
     * The server's summary for its current data, made on first use after a load, with the mineral cultures' outputs
     * under their specimen block's id. Server thread.
     */
    // The holder is compared by identity: a reload makes a new one.
    @SuppressWarnings("ReferenceEquality")
    public static Payload payload(ServerLevel level) {
        ReloadableServerRegistries.Holder registries = level.getServer().reloadableRegistries();
        Payload current = made;
        if (current == null || madeFor != registries) {
            current = summarise(level);
            made = current;
            madeFor = registries;
        }
        // The mineral cultures are few and depend on the material mode, so they are added fresh to each send.
        List<Mob> minerals = MineralCultures.summary();
        if (minerals.isEmpty()) {
            return current;
        }
        List<Mob> all = new ArrayList<>(current.mobs().size() + minerals.size());
        all.addAll(current.mobs());
        all.addAll(minerals);
        return new Payload(all);
    }

    /** Forgets the server's summary; the server stopped. */
    public static void clear() {
        made = null;
        madeFor = null;
    }

    private static Payload summarise(ServerLevel level) {
        long start = System.nanoTime();
        List<Mob> mobs = new ArrayList<>();
        for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
            if (!isSummarised(type)) {
                continue;
            }
            try {
                List<DropSummary.Drop> drops = drops(level, type);
                if (!drops.isEmpty()) {
                    mobs.add(new Mob(BuiltInRegistries.ENTITY_TYPE.getKey(type), drops));
                }
            } catch (RuntimeException e) {
                LOGGER.warn("Gel vat drop summary skips {}: {}", BuiltInRegistries.ENTITY_TYPE.getKey(type),
                        e.toString());
            }
        }
        LOGGER.debug("Gel vat drop summary of {} mobs took {} ms", mobs.size(),
                (System.nanoTime() - start) / 1_000_000);
        return new Payload(mobs);
    }

    @SuppressWarnings("unchecked") // only checked for having default attributes, which only living types have
    private static boolean isSummarised(EntityType<?> type) {
        return DefaultAttributes.hasSupplier((EntityType<? extends LivingEntity>) type)
                && DangerClasses.classOf(type) != null;
    }

    /** One kill's drops of {@code type} in a vat: a fresh mob's own table, as the vat rolls it. */
    @VisibleForTesting
    public static List<DropSummary.Drop> drops(ServerLevel level, EntityType<?> type) {
        Entity mob = type.create(level);
        if (!(mob instanceof LivingEntity living)) {
            return List.of();
        }
        ResourceKey<LootTable> key = living.getLootTable();
        DropTiers.Tables tiers = DropTiers.of(level, key, level.getServer().reloadableRegistries().getLootTable(key));
        JsonObject common = tiers.commonJson();
        if (common == null) {
            return List.of();
        }
        List<DropSummary.Drop> drops = DropSummary.of(common, id -> {
            ResourceLocation location = ResourceLocation.tryParse(id);
            if (location == null) {
                return null;
            }
            return nested(level, ResourceKey.create(Registries.LOOT_TABLE, location));
        });
        return drops.size() > MAX_DROPS ? List.copyOf(drops.subList(0, MAX_DROPS)) : drops;
    }

    /** The JSON of the table {@code key} names; null for a missing table (EMPTY), which drops nothing. */
    @SuppressWarnings("ReferenceEquality") // a missing table is the one EMPTY instance
    private static @Nullable JsonObject nested(ServerLevel level, ResourceKey<LootTable> key) {
        LootTable table = level.getServer().reloadableRegistries().getLootTable(key);
        return table == LootTable.EMPTY ? null : DropTiers.json(level, table);
    }

    /** Keeps the summary the server sent. Client thread. */
    public static void accept(Payload payload) {
        Map<ResourceLocation, List<DropSummary.Drop>> map = new HashMap<>();
        for (Mob mob : payload.mobs()) {
            map.put(mob.type(), mob.drops());
        }
        known = Map.copyOf(map);
    }

    /** What one kill of {@code type} drops in a vat, as the server last sent; empty before or when unknown. */
    public static List<DropSummary.Drop> known(ResourceLocation type) {
        List<DropSummary.Drop> drops = known.get(type);
        return drops == null ? List.of() : drops;
    }

    /** Forgets what the server sent; the client left the world. */
    public static void forget() {
        known = Map.of();
    }
}
