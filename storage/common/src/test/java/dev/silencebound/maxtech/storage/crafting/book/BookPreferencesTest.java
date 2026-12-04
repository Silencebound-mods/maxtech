package dev.silencebound.maxtech.storage.crafting.book;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** Preferred machines per category (finding design, item 4): defaults, ranks, setting and resetting, the save. */
class BookPreferencesTest {
    private static final WorkerType FURNACE = machine("minecraft", "furnace");
    private static final WorkerType BLAST = machine("minecraft", "blast_furnace");
    private static final WorkerType ARC = machine("ie", "arc_furnace");
    private static final ResourceLocation CRUSHING = ResourceLocation.fromNamespaceAndPath("create", "crushing");

    private static WorkerType machine(String namespace, String path) {
        return new WorkerType.Machine(
                new WorkerType.Target.Block(ResourceLocation.fromNamespaceAndPath(namespace, path)));
    }

    @Test
    void cookingTypesShareTheSmeltingCategory() {
        assertEquals(BookPreferences.SMELTING,
                BookPreferences.category(ResourceLocation.withDefaultNamespace("blasting")));
        assertEquals(CRUSHING, BookPreferences.category(CRUSHING));
    }

    @Test
    void defaultsPreferTheBlastFurnace() {
        BookPreferences none = BookPreferences.NONE;
        assertEquals(0, none.rank(BookPreferences.SMELTING, BLAST));
        assertEquals(1, none.rank(Optional.of(ResourceLocation.withDefaultNamespace("smelting")), FURNACE));
        assertEquals(BookPreferences.UNRANKED, none.rank(BookPreferences.SMELTING, ARC));
        assertEquals(BookPreferences.UNRANKED, none.rank(Optional.empty(), BLAST));
        assertFalse(none.custom(BookPreferences.SMELTING));
    }

    @Test
    void settingDropsDuplicatesAndTheDefaultListIsNotKept() {
        BookPreferences set = BookPreferences.NONE
                .with(BookPreferences.SMELTING, Optional.of(List.of(FURNACE, ARC, FURNACE))).orElseThrow();
        assertEquals(List.of(FURNACE, ARC), set.list(BookPreferences.SMELTING));
        assertEquals(0, set.rank(BookPreferences.SMELTING, FURNACE));
        assertTrue(set.custom(BookPreferences.SMELTING));
        BookPreferences back = set.with(BookPreferences.SMELTING, Optional.of(List.of(BLAST, FURNACE))).orElseThrow();
        assertTrue(back.isEmpty());
        BookPreferences reset = set.with(BookPreferences.SMELTING, Optional.empty()).orElseThrow();
        assertEquals(List.of(BLAST, FURNACE), reset.list(BookPreferences.SMELTING));
        BookPreferences cleared = set.with(BookPreferences.SMELTING, Optional.of(List.of())).orElseThrow();
        assertEquals(List.of(), cleared.list(BookPreferences.SMELTING));
    }

    @Test
    void tooManyCategoriesAreRefusedAndListsAreCut() {
        BookPreferences many = BookPreferences.NONE;
        for (int i = 0; i < BookPreferences.MAX_CATEGORIES; i++) {
            many = many.with(ResourceLocation.fromNamespaceAndPath("pack", "type" + i), Optional.of(List.of(ARC)))
                    .orElseThrow();
        }
        assertTrue(many.with(CRUSHING, Optional.of(List.of(ARC))).isEmpty());
        List<WorkerType> longList = new ArrayList<>();
        for (int i = 0; i < BookPreferences.MAX_LIST + 4; i++) {
            longList.add(machine("pack", "m" + i));
        }
        assertEquals(BookPreferences.MAX_LIST,
                BookPreferences.NONE.with(CRUSHING, Optional.of(longList)).orElseThrow().list(CRUSHING).size());
    }

    @Test
    void savesAndLoads() {
        BookPreferences set = BookPreferences.NONE.with(CRUSHING, Optional.of(List.of(ARC, FURNACE))).orElseThrow();
        JsonElement json = BookPreferences.CODEC.encodeStart(JsonOps.INSTANCE, set).getOrThrow();
        assertEquals(set, BookPreferences.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow());
    }
}
