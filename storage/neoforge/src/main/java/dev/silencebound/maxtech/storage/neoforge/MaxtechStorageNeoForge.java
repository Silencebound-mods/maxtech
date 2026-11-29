package dev.silencebound.maxtech.storage.neoforge;

import dev.silencebound.maxtech.storage.MaxtechStorage;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;

@Mod(MaxtechStorage.MOD_ID)
public final class MaxtechStorageNeoForge {
    public MaxtechStorageNeoForge(IEventBus modBus) {
        MaxtechStorage.init();
        WorldDeviceEvents.install();
    }
}
