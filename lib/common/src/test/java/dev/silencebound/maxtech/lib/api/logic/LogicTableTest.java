package dev.silencebound.maxtech.lib.api.logic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** Registration, freezing and lookups of {@link LogicTable}, the registry behind {@link LogicRegistry}. */
class LogicTableTest {
    private static final NodeBehaviour NOTHING = context -> {
    };

    private static LogicNodeType addon(String id) {
        return LogicNodeType.builder("mymod", id).output("out", LogicPortType.NUMBER).behaviour(NOTHING).build();
    }

    private static LogicNodeType core(String owner, String id) {
        return LogicNodeType.builder(owner, id).build();
    }

    private static SensorReading reading(String path) {
        return new SensorReading(ResourceLocation.fromNamespaceAndPath("mymod", path), "reading.mymod." + path,
                state -> true, (level, pos, state, blockEntity) -> 1);
    }

    @Test
    void lookupsFindWhatWasRegisteredInOrder() {
        LogicTable table = new LogicTable();
        LogicNodeType count = table.register(core("maxtech_storage", "item_count"));
        LogicNodeType vat = table.register(addon("mymod:vat_done"));
        assertSame(count, table.node("item_count").orElseThrow());
        assertSame(vat, table.node("mymod:vat_done").orElseThrow());
        assertTrue(table.node("mymod:other").isEmpty());
        assertEquals(List.of(count, vat), table.nodes());
        SensorReading progress = table.register(reading("progress"));
        assertSame(progress, table.reading(progress.id()).orElseThrow());
        assertEquals(List.of(progress), table.readings());
        assertTrue(table.reading(ResourceLocation.fromNamespaceAndPath("mymod", "none")).isEmpty());
    }

    @Test
    void duplicateIdsAreRefused() {
        LogicTable table = new LogicTable();
        table.register(core("maxtech_storage", "and"));
        assertThrows(IllegalArgumentException.class, () -> table.register(core("maxtech_storage", "and")));
        table.register(addon("mymod:x"));
        assertThrows(IllegalArgumentException.class, () -> table.register(addon("mymod:x")));
        table.register(reading("progress"));
        assertThrows(IllegalArgumentException.class, () -> table.register(reading("progress")));
        assertEquals(2, table.nodes().size());
    }

    @Test
    void bareIdsAreStoragesOnly() {
        LogicTable table = new LogicTable();
        LogicNodeType bare = LogicNodeType.builder("mymod", "clamp").behaviour(NOTHING).build();
        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class, () -> table.register(bare));
        assertTrue(String.valueOf(refused.getMessage()).contains("mymod:clamp"), refused.getMessage());
        assertTrue(table.node("clamp").isEmpty());
        LogicNodeType farmsBare = LogicNodeType.builder("maxtech_farms", "vat_done").behaviour(NOTHING).build();
        assertThrows(IllegalArgumentException.class, () -> table.register(farmsBare));
        table.register(core("maxtech_storage", "clamp"));
        table.register(LogicNodeType.builder("maxtech_farms", "maxtech_farms:vat_done").behaviour(NOTHING).build());
    }

    @Test
    void registeringAfterFreezeThrows() {
        LogicTable table = new LogicTable();
        table.register(core("maxtech_storage", "or"));
        assertFalse(table.isFrozen());
        table.freeze();
        assertTrue(table.isFrozen());
        assertThrows(IllegalStateException.class, () -> table.register(core("maxtech_storage", "not")));
        assertThrows(IllegalStateException.class, () -> table.register(addon("mymod:late")));
        assertThrows(IllegalStateException.class, () -> table.register(reading("late")));
        assertTrue(table.node("or").isPresent(), "lookups still work");
        table.freeze();
        assertTrue(table.isFrozen());
    }
}
