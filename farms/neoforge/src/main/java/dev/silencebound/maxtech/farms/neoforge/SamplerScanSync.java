package dev.silencebound.maxtech.farms.neoforge;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.neoforge.shim.ClientPayloads;
import dev.silencebound.maxtech.farms.sampler.SamplerItem;
import dev.silencebound.maxtech.farms.sampler.SamplerScan;
import java.util.function.BiConsumer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import org.jetbrains.annotations.VisibleForTesting;
import org.jspecify.annotations.Nullable;

/**
 * Sends the sampling player what the server has found so far ({@link SamplerScan}), from the use tick sampling already
 * runs: every {@link SamplerScan#interval} ticks and in the completing tick, nothing while not sampling. The client
 * registers the handler.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class SamplerScanSync {
    private static BiConsumer<Player, SamplerScan> sink = SamplerScanSync::send;

    private SamplerScanSync() {
    }

    @SubscribeEvent
    static void registerPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(SamplerScan.TYPE, SamplerScan.STREAM_CODEC, ClientPayloads::handle);
    }

    /**
     * Fires before the sampler's own use tick. The completing tick is the one with one tick left; its payload goes out
     * only if the sample will succeed, checked as {@link SamplerItem#complete} checks it later in the same tick.
     */
    @SubscribeEvent
    static void useTick(LivingEntityUseItemEvent.Tick event) {
        if (!(event.getEntity() instanceof Player player) || player.level().isClientSide()
                || !(event.getItem().getItem() instanceof SamplerItem)
                || !SamplerScan.shouldSend(event.getDuration(), event.getItem().getUseDuration(player))) {
            return;
        }
        LivingEntity target = SamplerItem.currentTarget(player);
        if (target == null || SamplerItem.refusal(player, event.getItem(), target) != null) {
            return;
        }
        sink.accept(player, SamplerScan.of(target.getId(), event.getDuration(), event.getItem().getUseDuration(player),
                SamplerItem.specimenOf(target), SamplerItem.dangerLevel(target)));
    }

    private static void send(Player player, SamplerScan scan) {
        if (player instanceof ServerPlayer serverPlayer) {
            PacketDistributor.sendToPlayer(serverPlayer, scan);
        }
    }

    /** Sends payloads to {@code testSink} instead of players' connections, or back to them for null; GameTests only. */
    @VisibleForTesting
    public static void sendTo(@Nullable BiConsumer<Player, SamplerScan> testSink) {
        sink = testSink == null ? SamplerScanSync::send : testSink;
    }
}
