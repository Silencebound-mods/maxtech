package dev.silencebound.maxtech.storage.neoforge.compat.ftbquests;

import dev.ftb.mods.ftblibrary.config.ConfigGroup;
import dev.ftb.mods.ftblibrary.icon.Icon;
import dev.ftb.mods.ftblibrary.icon.ItemIcon;
import dev.ftb.mods.ftbquests.quest.Quest;
import dev.ftb.mods.ftbquests.quest.TeamData;
import dev.ftb.mods.ftbquests.quest.task.Task;
import dev.ftb.mods.ftbquests.quest.task.TaskType;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.quest.QuestProgress;
import java.util.Optional;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import org.jspecify.annotations.Nullable;

/**
 * FTB Quests task "have N of X in your team's networks": done when the networks of the quest team's Lib team hold
 * {@code count} of an item, or mB of a fluid, together. Progress follows Storage's change marks ({@link QuestProgress},
 * at most once a second per team and resource) and is checked again when a member logs in; nothing polls. Components on
 * the resource are not looked at (the plain item or fluid is counted).
 */
public final class NetworkStockTask extends Task {
    private ResourceLocation resource = BuiltInRegistries.ITEM.getKey(Items.IRON_INGOT);
    private boolean fluid;
    private long count = 1;
    private @Nullable StoredKey<?> key;

    public NetworkStockTask(long id, Quest quest) {
        super(id, quest);
    }

    @Override
    public TaskType getType() {
        return FtbQuestsCompat.networkTask();
    }

    @Override
    public long getMaxProgress() {
        return count;
    }

    /** The resource as Storage keys it; null for an id no item or fluid has. */
    @Nullable
    StoredKey<?> key() {
        StoredKey<?> known = key;
        if (known == null) {
            known = resolve(resource, fluid);
            key = known;
            if (known != null) {
                QuestProgress.track(known);
            }
        }
        return known;
    }

    static @Nullable StoredKey<?> resolve(ResourceLocation id, boolean fluid) {
        if (fluid) {
            Optional<Fluid> found = BuiltInRegistries.FLUID.getOptional(id);
            return found.isEmpty() || found.get().isSame(Fluids.EMPTY)
                    ? null
                    : StorageKeys.of(FluidKey.of(found.get()));
        }
        ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.get(id));
        return stack.isEmpty() ? null : StorageKeys.of(ItemKey.of(stack.getItem()));
    }

    /** Sets the team's progress to what its networks hold, capped at the target; nothing once done or locked. */
    void update(TeamData data, long total) {
        if (data.isCompleted(this) || !checkTaskSequence(data)) {
            return;
        }
        data.setProgress(this, Math.max(0, Math.min(total, count)));
    }

    @Override
    public void submitTask(TeamData data, ServerPlayer player, ItemStack craftedItem) {
        StoredKey<?> known = key();
        if (known != null && player.getServer() != null) {
            update(data, QuestProgress.count(player.getServer(), FtbQuestsCompat.libTeam(data), known));
        }
    }

    @Override
    public void writeData(CompoundTag nbt, HolderLookup.Provider provider) {
        super.writeData(nbt, provider);
        nbt.putString("resource", resource.toString());
        if (fluid) {
            nbt.putBoolean("fluid", true);
        }
        nbt.putLong("count", count);
    }

    @Override
    public void readData(CompoundTag nbt, HolderLookup.Provider provider) {
        super.readData(nbt, provider);
        resource = safeResourceLocation(nbt.getString("resource"), BuiltInRegistries.ITEM.getKey(Items.IRON_INGOT));
        fluid = nbt.getBoolean("fluid");
        count = Math.max(1L, nbt.getLong("count"));
        key = null;
        key();
    }

    @Override
    public void writeNetData(RegistryFriendlyByteBuf buffer) {
        super.writeNetData(buffer);
        buffer.writeResourceLocation(resource);
        buffer.writeBoolean(fluid);
        buffer.writeVarLong(count);
    }

    @Override
    public void readNetData(RegistryFriendlyByteBuf buffer) {
        super.readNetData(buffer);
        resource = buffer.readResourceLocation();
        fluid = buffer.readBoolean();
        count = buffer.readVarLong();
        key = null;
    }

    @Override
    public void fillConfigGroup(ConfigGroup config) {
        super.fillConfigGroup(config);
        config.addString("resource", resource.toString(),
                value -> resource = safeResourceLocation(value, BuiltInRegistries.ITEM.getKey(Items.IRON_INGOT)),
                "minecraft:iron_ingot");
        config.addBool("fluid", fluid, value -> fluid = value, false);
        config.addLong("count", count, value -> count = value, 1L, 1L, Long.MAX_VALUE);
    }

    @Override
    public Component getAltTitle() {
        Component name = fluid
                ? BuiltInRegistries.FLUID.get(resource).getFluidType().getDescription()
                : new ItemStack(BuiltInRegistries.ITEM.get(resource)).getHoverName();
        return Component.translatable(FtbQuestsLang.NETWORK_TITLE, count, name);
    }

    @Override
    public Icon getAltIcon() {
        return fluid ? super.getAltIcon() : ItemIcon.getItemIcon(BuiltInRegistries.ITEM.get(resource));
    }
}
