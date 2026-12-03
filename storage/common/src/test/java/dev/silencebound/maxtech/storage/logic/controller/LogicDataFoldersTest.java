package dev.silencebound.maxtech.storage.logic.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

class LogicDataFoldersTest {
    private static final ResourceLocation BOTH = ResourceLocation.parse("pack:both");
    private static final ResourceLocation LIB = ResourceLocation.parse("pack:lib_only");
    private static final ResourceLocation STORAGE = ResourceLocation.parse("pack:storage_only");

    @Test
    void bothFoldersLoadAndStoragesWinsAClash() {
        List<ResourceLocation> clashes = new ArrayList<>();
        Map<ResourceLocation, String> merged = LogicDataFolders.merge(Map.of(BOTH, "lib", LIB, "lib"),
                Map.of(BOTH, "storage", STORAGE, "storage"), clashes::add);
        assertEquals(Map.of(BOTH, "storage", LIB, "lib", STORAGE, "storage"), merged);
        assertEquals(List.of(BOTH), clashes);
    }

    @Test
    void aClashIsLoggedOncePerFileAndFolder() {
        ResourceLocation id = ResourceLocation.parse("pack:logged_once");
        assertTrue(LogicDataFolders.firstClash("readers", id));
        assertFalse(LogicDataFolders.firstClash("readers", id), "a reload logs it again");
        assertTrue(LogicDataFolders.firstClash("logic_templates", id), "another folder is another file");
    }
}
