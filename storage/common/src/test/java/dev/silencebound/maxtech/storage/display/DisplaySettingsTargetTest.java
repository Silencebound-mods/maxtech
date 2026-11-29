package dev.silencebound.maxtech.storage.display;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.serialization.DataResult;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import org.junit.jupiter.api.Test;

class DisplaySettingsTargetTest {
    @Test
    void settingsSavedBeforeTheTargetStillDecode() {
        CompoundTag old = new CompoundTag();
        old.putString("mode", "big");
        old.putString("source", "power_in");
        old.putInt("accent", 2);
        DataResult<DisplaySettings> result = DisplaySettings.CODEC.parse(NbtOps.INSTANCE, old);
        DisplaySettings settings = result.getOrThrow();
        assertEquals(DisplayMode.BIG, settings.mode());
        assertEquals(DisplaySourceKind.POWER_IN, settings.source());
        assertEquals(2, settings.accent());
        assertTrue(settings.target().isEmpty());
    }

    @Test
    void emptySaveIsTheDefault() {
        assertEquals(DisplaySettings.DEFAULT,
                DisplaySettings.CODEC.parse(NbtOps.INSTANCE, new CompoundTag()).getOrThrow());
    }
}
