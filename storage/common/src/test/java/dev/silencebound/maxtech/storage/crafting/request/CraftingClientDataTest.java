package dev.silencebound.maxtech.storage.crafting.request;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.UnknownResource;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

class CraftingClientDataTest {
    private static final int CONTAINER = 4;

    private static CompoundTag tagOf(String kind) {
        CompoundTag tag = new CompoundTag();
        tag.putString("kind", kind);
        return tag;
    }

    private static PlanView view() {
        StoredKey<?> key = UnknownResource.key(ResourceLocation.fromNamespaceAndPath("test", "thing"),
                tagOf("test:thing"));
        return new PlanView(key, 1, PlanView.Status.COMPLETE, false, List.of(), List.of(), List.of(), 0, List.of(), 0,
                List.of(), false);
    }

    @Test
    void clearingWhileAPlanRunsDropsItsAnswerAndKeepsPlanningUntilThen() {
        CraftingClientData data = new CraftingClientData();
        int request = data.newRequest();
        data.clearPlan();
        assertTrue(data.planning(), "the server still runs the plan");
        data.accept(new RequestPayloads.Plan(CONTAINER, request, view()));
        assertFalse(data.planning());
        assertNull(data.plan(), "an amount of nothing has no plan");
    }

    @Test
    void clearingDropsTheShownPlan() {
        CraftingClientData data = new CraftingClientData();
        data.accept(new RequestPayloads.Plan(CONTAINER, data.newRequest(), view()));
        assertNotNull(data.plan());
        data.clearPlan();
        assertNull(data.plan());
        assertFalse(data.planning());
    }

    @Test
    void aNewRequestKeepsItsAnswer() {
        CraftingClientData data = new CraftingClientData();
        data.newRequest();
        data.clearPlan();
        int second = data.newRequest();
        data.accept(new RequestPayloads.Plan(CONTAINER, second, view()));
        assertEquals(view(), data.plan());
    }
}
