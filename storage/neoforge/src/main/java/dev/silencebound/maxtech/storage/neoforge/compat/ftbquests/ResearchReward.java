package dev.silencebound.maxtech.storage.neoforge.compat.ftbquests;

import dev.ftb.mods.ftblibrary.config.ConfigGroup;
import dev.ftb.mods.ftbquests.quest.Quest;
import dev.ftb.mods.ftbquests.quest.reward.Reward;
import dev.ftb.mods.ftbquests.quest.reward.RewardType;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/**
 * FTB Quests reward "grant research X": completes a research entry for the claiming player's Lib team, whatever it
 * requires (Lib's {@code Research.grant}), so it also works as a skip-the-prerequisites reward.
 */
public final class ResearchReward extends Reward {
    private ResourceLocation entry = MaxtechStorage.id("start");

    public ResearchReward(long id, Quest quest) {
        super(id, quest);
    }

    @Override
    public RewardType getType() {
        return FtbQuestsCompat.researchReward();
    }

    @Override
    public boolean claim(ServerPlayer player, boolean notify) {
        return player.getServer() != null && FtbQuestsCompat.grant(player.getServer(), player, entry);
    }

    @Override
    public void writeData(CompoundTag nbt, HolderLookup.Provider provider) {
        super.writeData(nbt, provider);
        nbt.putString("research", entry.toString());
    }

    @Override
    public void readData(CompoundTag nbt, HolderLookup.Provider provider) {
        super.readData(nbt, provider);
        ResourceLocation id = ResourceLocation.tryParse(nbt.getString("research"));
        entry = id != null ? id : MaxtechStorage.id("start");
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
        config.addString("research", entry.toString(), value -> {
            ResourceLocation id = ResourceLocation.tryParse(value);
            if (id != null) {
                entry = id;
            }
        }, "maxtech_storage:start");
    }

    @Override
    public Component getAltTitle() {
        return Component.translatable(FtbQuestsLang.GRANT_TITLE, entry.toString());
    }
}
