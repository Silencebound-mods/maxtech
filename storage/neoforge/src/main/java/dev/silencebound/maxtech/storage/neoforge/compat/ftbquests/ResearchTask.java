package dev.silencebound.maxtech.storage.neoforge.compat.ftbquests;

import dev.ftb.mods.ftblibrary.config.ConfigGroup;
import dev.ftb.mods.ftbquests.quest.Quest;
import dev.ftb.mods.ftbquests.quest.TeamData;
import dev.ftb.mods.ftbquests.quest.task.Task;
import dev.ftb.mods.ftbquests.quest.task.TaskType;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * FTB Quests task "finish research X": done when the quest team's Lib team has completed a research entry of any
 * MaxTech research tree. Completes on Lib's completion event, and is checked again when a member logs in.
 */
public final class ResearchTask extends Task {
    private ResourceLocation entry = MaxtechStorage.id("start");

    public ResearchTask(long id, Quest quest) {
        super(id, quest);
    }

    @Override
    public TaskType getType() {
        return FtbQuestsCompat.researchTask();
    }

    ResourceLocation entry() {
        return entry;
    }

    /** Completes the task for {@code data}; nothing once done or while the quest is locked. */
    void complete(TeamData data) {
        if (!data.isCompleted(this) && checkTaskSequence(data)) {
            data.setProgress(this, 1L);
        }
    }

    @Override
    public void submitTask(TeamData data, ServerPlayer player, ItemStack craftedItem) {
        if (player.getServer() != null && FtbQuestsCompat.researchDone(player.getServer(), player, entry)) {
            complete(data);
        }
    }

    @Override
    public void writeData(CompoundTag nbt, HolderLookup.Provider provider) {
        super.writeData(nbt, provider);
        nbt.putString("research", entry.toString());
    }

    @Override
    public void readData(CompoundTag nbt, HolderLookup.Provider provider) {
        super.readData(nbt, provider);
        entry = safeResourceLocation(nbt.getString("research"), MaxtechStorage.id("start"));
    }

    @Override
    public void writeNetData(RegistryFriendlyByteBuf buffer) {
        super.writeNetData(buffer);
        buffer.writeResourceLocation(entry);
    }

    @Override
    public void readNetData(RegistryFriendlyByteBuf buffer) {
        super.readNetData(buffer);
        entry = buffer.readResourceLocation();
    }

    @Override
    public void fillConfigGroup(ConfigGroup config) {
        super.fillConfigGroup(config);
        config.addString("research", entry.toString(),
                value -> entry = safeResourceLocation(value, MaxtechStorage.id("start")), "maxtech_storage:start");
    }

    @Override
    public Component getAltTitle() {
        return Component.translatable(FtbQuestsLang.RESEARCH_TITLE, entry.toString());
    }
}
