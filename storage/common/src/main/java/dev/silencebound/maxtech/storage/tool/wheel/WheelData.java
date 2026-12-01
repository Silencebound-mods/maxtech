package dev.silencebound.maxtech.storage.tool.wheel;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.silencebound.maxtech.lib.save.LegacySavedData;
import dev.silencebound.maxtech.lib.shim.saving.CodecSavedData;
import dev.silencebound.maxtech.lib.shim.saving.SavedDataType;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.save.StorageSaveFormats;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.MinecraftServer;

/**
 * Every player's wheel pins, one wheel per player and network (the network is named by its core's position, the
 * {@code wireless_link} a pocket uplink is bound to), in {@code data/maxtech_storage/request_wheels.dat}. A wheel that
 * has no pins is not saved. Server thread.
 */
public final class WheelData extends CodecSavedData {
    private record Wheel(UUID player, GlobalPos network, WheelPins pins) {
        static final Codec<Wheel> CODEC = RecordCodecBuilder
                .create(instance -> instance.group(UUIDUtil.CODEC.fieldOf("player").forGetter(Wheel::player),
                        GlobalPos.CODEC.fieldOf("network").forGetter(Wheel::network),
                        WheelPins.CODEC.fieldOf("pins").forGetter(Wheel::pins)).apply(instance, Wheel::new));
    }

    private record Id(UUID player, GlobalPos network) {
    }

    public static final Codec<WheelData> CODEC = Wheel.CODEC.listOf().xmap(WheelData::new, WheelData::wheels);
    public static final SavedDataType<WheelData> TYPE = StorageSaveFormats
            .savedData(MaxtechStorage.id("request_wheels"), WheelData::new, CODEC);

    private final Map<Id, WheelPins> wheels = new Object2ObjectOpenHashMap<>();

    private WheelData() {
    }

    private WheelData(List<Wheel> loaded) {
        for (Wheel wheel : loaded) {
            if (!wheel.pins().isEmpty()) {
                wheels.put(new Id(wheel.player(), wheel.network()), wheel.pins());
            }
        }
    }

    private List<Wheel> wheels() {
        List<Wheel> list = new ArrayList<>(wheels.size());
        for (Map.Entry<Id, WheelPins> entry : wheels.entrySet()) {
            list.add(new Wheel(entry.getKey().player(), entry.getKey().network(), entry.getValue()));
        }
        return list;
    }

    /** The server's wheels. */
    public static WheelData get(MinecraftServer server) {
        return LegacySavedData.computeIfAbsent(server, TYPE);
    }

    /** {@code player}'s pins for the network {@code network}; a copy, empty when they pinned nothing there. */
    public WheelPins pins(UUID player, GlobalPos network) {
        WheelPins pins = wheels.get(new Id(player, network));
        return pins == null ? new WheelPins() : WheelPins.ofList(pins.asList());
    }

    /** Replaces {@code player}'s pins for {@code network}. */
    public void setPins(UUID player, GlobalPos network, WheelPins pins) {
        Id id = new Id(player, network);
        if (pins.isEmpty()) {
            wheels.remove(id);
        } else {
            wheels.put(id, WheelPins.ofList(pins.asList()));
        }
        setDirty();
    }
}
