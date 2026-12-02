package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import dev.silencebound.maxtech.storage.display.DisplayMenu;
import dev.silencebound.maxtech.storage.display.DisplayPanelBlockEntity;
import dev.silencebound.maxtech.storage.display.DisplayPreset;
import dev.silencebound.maxtech.storage.display.DisplaySettings;
import dev.silencebound.maxtech.storage.display.DisplaySourceKind;
import dev.silencebound.maxtech.storage.display.DisplayTemplateReply;
import dev.silencebound.maxtech.storage.display.DisplayTemplateSave;
import dev.silencebound.maxtech.storage.display.DisplayTemplateUpdate;
import dev.silencebound.maxtech.storage.display.DisplayTextSave;
import dev.silencebound.maxtech.storage.display.DisplayViewers;
import dev.silencebound.maxtech.storage.display.template.DisplayTemplate;
import dev.silencebound.maxtech.storage.display.template.LayoutScript;
import dev.silencebound.maxtech.storage.display.template.TemplateReader;
import dev.silencebound.maxtech.storage.display.template.TemplateTexts;
import dev.silencebound.maxtech.storage.display.template.Templates;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/**
 * Custom displays (the template editor): saving a template through the menu and going back to the preset, the server's
 * checks of a save, sending only the changed slots and only to viewers, the values the server reads, the settings field
 * across saves and codecs, and a valid template for every preset's "Edit as text". Registered in
 * {@link DisplayGameTests}'s batch, which swaps the payload sender.
 */
final class DisplayTemplateGameTests {
    private static final StoredKey<ItemKey> COBBLE = StorageKeys.of(ItemKey.of(Items.COBBLESTONE));

    private DisplayTemplateGameTests() {
    }

    /** A generated template's words: the lang keys and item ids themselves. */
    private static final Templates.Words WORDS = new Templates.Words() {
        @Override
        public String text(String key) {
            return key;
        }

        @Override
        public String item(String id) {
            return id;
        }
    };

    private static DisplayMenu menu(ServerPlayer player) {
        return (DisplayMenu) player.containerMenu;
    }

    private static List<DisplayTemplateUpdate> updates(List<DisplayGameTests.Sent> sent,
            DisplayPanelBlockEntity panel) {
        List<DisplayTemplateUpdate> out = new ArrayList<>();
        for (DisplayGameTests.Sent each : sent) {
            if (each.payload() instanceof DisplayTemplateUpdate update && update.pos().equals(panel.getBlockPos())) {
                out.add(update);
            }
        }
        return out;
    }

    /**
     * A save makes an item counter custom and keeps its source underneath; a second save in the tick, an unknown item
     * and too many lines are refused; "Back to preset" drops the template and leaves the counter as it was, and a
     * preset picked on a custom display drops it too.
     */
    static void saveAndReset(GameTestHelper helper) {
        DisplayPanelBlockEntity panel = DisplayGameTests.poweredPanel(helper,
                DisplaySettings.DEFAULT.withSource(DisplaySourceKind.ITEM_COUNT).withItem(COBBLE));
        ServerPlayer editor = DisplayGameTests.editor(helper, "template_editor", NetworkGameTests.at(3), panel);
        String template = "{cyan}Cobble{/}{right}{count cobblestone}";
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(panel.network() != null, "no network"))
                .thenExecute(() -> {
                    helper.assertValueEqual(DisplayTemplateSave.apply(editor, 7, template),
                            DisplayTextSave.Result.SAVED, "the save");
                    helper.assertValueEqual(DisplayTemplateSave.apply(editor, 7, "again {bytes used}"),
                            DisplayTextSave.Result.TOO_SOON, "a second save in the tick");
                    helper.assertValueEqual(panel.settings().template(), template, "the template");
                    helper.assertTrue(panel.settings().custom(), "the display is not custom");
                    helper.assertValueEqual(panel.settings().source(), DisplaySourceKind.ITEM_COUNT, "the source");
                }).thenIdle(1).thenExecute(() -> {
                    helper.assertValueEqual(DisplayTemplateSave.apply(editor, 7, "{count no_such_item}"),
                            DisplayTextSave.Result.INVALID, "a save with an unknown item");
                }).thenIdle(1).thenExecute(() -> {
                    helper.assertValueEqual(DisplayTemplateSave.apply(editor, 7, "x\n".repeat(30)),
                            DisplayTextSave.Result.INVALID, "a save over the line limit");
                    helper.assertValueEqual(panel.settings().template(), template, "the template after refusals");
                    helper.assertTrue(menu(editor).clickMenuButton(editor, DisplayMenu.BACK_TO_PRESET),
                            "back to preset refused");
                    helper.assertValueEqual(panel.settings().template(), "", "the template after the reset");
                    helper.assertValueEqual(panel.settings().source(), DisplaySourceKind.ITEM_COUNT,
                            "the source after the reset");
                    helper.assertValueEqual(panel.settings().item(), Optional.of(COBBLE), "the item after the reset");
                    helper.assertFalse(menu(editor).clickMenuButton(editor, DisplayMenu.BACK_TO_PRESET),
                            "back to preset on a display that is not custom");
                }).thenIdle(1).thenExecute(() -> {
                    helper.assertValueEqual(DisplayTemplateSave.apply(editor, 7, template),
                            DisplayTextSave.Result.SAVED, "the second save");
                    helper.assertTrue(
                            menu(editor).clickMenuButton(editor,
                                    DisplayMenu.PRESET_BASE
                                            + List.of(DisplayPreset.values()).indexOf(DisplayPreset.POWER)),
                            "the preset");
                    helper.assertValueEqual(panel.settings().template(), "", "the template after a preset");
                    helper.assertValueEqual(panel.settings().source(), DisplaySourceKind.POWER_STORED,
                            "the preset's source");
                }).thenSucceed();
    }

    /** A stranger on an owned display, a player out of reach and another menu id cannot save; the owner can. */
    static void saveAccess(GameTestHelper helper) {
        DisplayPanelBlockEntity panel = DisplayGameTests.poweredPanel(helper, DisplaySettings.DEFAULT);
        ServerPlayer owner = DisplayGameTests.editor(helper, "template_owner", NetworkGameTests.at(3), panel);
        panel.setOwner(OwnerRecord.of(owner));
        ServerPlayer stranger = DisplayGameTests.editor(helper, "template_stranger", NetworkGameTests.at(3), panel);
        ServerPlayer far = DisplayGameTests.editor(helper, "template_far", NetworkGameTests.at(3), panel);
        far.setPos(far.getX() + 40, far.getY(), far.getZ());
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(panel.network() != null, "no network"))
                .thenExecute(() -> {
                    helper.assertValueEqual(DisplayTemplateSave.apply(stranger, 7, "{bytes used}"),
                            DisplayTextSave.Result.NO_ACCESS, "the stranger's save");
                    helper.assertValueEqual(DisplayTemplateSave.apply(far, 7, "{bytes used}"),
                            DisplayTextSave.Result.NO_ACCESS, "a save from out of reach");
                    helper.assertValueEqual(DisplayTemplateSave.apply(owner, 8, "{bytes used}"),
                            DisplayTextSave.Result.NO_MENU, "a save for another menu");
                    helper.assertFalse(panel.settings().custom(), "a refused save made the display custom");
                    helper.assertFalse(menu(stranger).clickMenuButton(stranger, DisplayMenu.BACK_TO_PRESET),
                            "the stranger's reset");
                    helper.assertValueEqual(DisplayTemplateSave.apply(owner, 7, "{bytes used}"),
                            DisplayTextSave.Result.SAVED, "the owner's save");
                }).thenSucceed();
    }

    /**
     * A counts-only template sends every slot once to a new viewer, then only the slot that changed; an item in none of
     * them sends nothing, and after the viewer leaves nothing is sent.
     */
    static void sendsChangedSlots(GameTestHelper helper) {
        DisplayPanelBlockEntity panel = DisplayGameTests.poweredPanel(helper, DisplaySettings.DEFAULT
                .withTemplate("Cobble {count cobblestone}\nPlanks {count #planks}\nDirt {count dirt}"));
        ServerPlayer viewer = NetworkGameTests.player(helper.getLevel(), "template_viewer");
        List<DisplayGameTests.Sent> sent = DisplayGameTests.collect(helper, viewer);
        long chunk = DisplayGameTests.chunk(helper, NetworkGameTests.at(3));
        helper.startSequence().thenWaitUntil(() -> helper
                .assertTrue(panel.worker().isStarted() && panel.network() != null, "the screen is not running"))
                .thenExecute(() -> {
                    NetworkGameTests.insert(panel.network(), COBBLE, 2);
                    DisplayViewers.watch(helper.getLevel(), viewer, chunk);
                }).thenWaitUntil(() -> helper.assertValueEqual(updates(sent, panel).size(), 1, "updates on first view"))
                .thenExecute(() -> {
                    DisplayTemplateUpdate first = updates(sent, panel).getFirst();
                    helper.assertTrue(first.full(), "the first update is not full");
                    helper.assertValueEqual(first.size(), 3, "slots");
                    helper.assertValueEqual(values(first), List.of(2L, 0L, 0L), "first values");
                    RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(),
                            helper.getLevel().registryAccess());
                    DisplayTemplateUpdate.STREAM_CODEC.encode(buffer, first);
                    helper.assertValueEqual(DisplayTemplateUpdate.STREAM_CODEC.decode(buffer), first, "decoded");
                    NetworkGameTests.insert(panel.network(), StorageKeys.of(ItemKey.of(Items.STONE)), 5);
                }).thenIdle(30).thenExecute(() -> {
                    helper.assertValueEqual(updates(sent, panel).size(), 1, "updates after stone");
                    NetworkGameTests.insert(panel.network(), StorageKeys.of(ItemKey.of(Items.OAK_PLANKS)), 4);
                }).thenWaitUntil(() -> helper.assertValueEqual(updates(sent, panel).size(), 2, "updates after planks"))
                .thenExecute(() -> {
                    DisplayTemplateUpdate second = updates(sent, panel).getLast();
                    helper.assertFalse(second.full(), "the second update is full");
                    helper.assertValueEqual(second.entries(),
                            List.of(new DisplayTemplateUpdate.Entry(1, 4, Optional.empty())), "the changed slot");
                    helper.assertValueEqual(panel.worker().templateSends(), 2, "the worker's sends");
                    DisplayViewers.unwatch(helper.getLevel(), viewer, chunk);
                    NetworkGameTests.insert(panel.network(), COBBLE, 1);
                }).thenIdle(30)
                .thenExecute(() -> helper.assertValueEqual(updates(sent, panel).size(), 2, "updates without viewer"))
                .thenSucceed();
    }

    private static List<Long> values(DisplayTemplateUpdate update) {
        List<Long> out = new ArrayList<>();
        for (DisplayTemplateUpdate.Entry entry : update.entries()) {
            out.add(entry.value());
        }
        return out;
    }

    /**
     * The sampled placeholders read the network: bytes, the top item with its item, the rate of an item being added, no
     * jobs or alarms, nothing for a job or time left that does not exist.
     */
    static void readsStats(GameTestHelper helper) {
        DisplayPanelBlockEntity panel = DisplayGameTests.poweredPanel(helper,
                DisplaySettings.DEFAULT.withTemplate("{bytes used} {bytes free} {power stored} {alarms count}\n"
                        + "{jobs running} {top 1} {job cobblestone progress} {rate cobblestone 10s} {count #logs}"));
        ServerPlayer viewer = NetworkGameTests.player(helper.getLevel(), "template_stats");
        List<DisplayGameTests.Sent> sent = DisplayGameTests.collect(helper, viewer);
        long chunk = DisplayGameTests.chunk(helper, NetworkGameTests.at(3));
        helper.startSequence().thenWaitUntil(() -> helper
                .assertTrue(panel.worker().isStarted() && panel.network() != null, "the screen is not running"))
                .thenExecute(() -> {
                    NetworkGameTests.insert(panel.network(), COBBLE, 100);
                    NetworkGameTests.insert(panel.network(), StorageKeys.of(ItemKey.of(Items.OAK_LOG)), 3);
                    DisplayViewers.watch(helper.getLevel(), viewer, chunk);
                }).thenWaitUntil(() -> helper.assertFalse(updates(sent, panel).isEmpty(), "no update"))
                .thenExecute(() -> {
                    long[] values = Objects.requireNonNull(panel.worker().sentTemplateValues(), "nothing sent");
                    helper.assertValueEqual(values.length, 9, "slots sent");
                    NetworkState network = Objects.requireNonNull(panel.network(), "no network");
                    helper.assertValueEqual(values[0], network.usedBytes(), "bytes used");
                    helper.assertValueEqual(values[1], network.totalBytes() - network.usedBytes(), "bytes free");
                    helper.assertValueEqual(values[2], network.storedEnergy(), "power stored");
                    helper.assertValueEqual(values[3], 0L, "alarms");
                    helper.assertValueEqual(values[4], 0L, "jobs running");
                    helper.assertValueEqual(values[5], 100L, "the top item's count");
                    TemplateReader reader = panel.worker().template();
                    helper.assertTrue(reader != null && Items.COBBLESTONE.equals(reader.items()[5]), "the top item");
                    helper.assertValueEqual(values[6], TemplateReader.NONE, "a job that does not run");
                    helper.assertValueEqual(values[8], 3L, "the logs tag");
                    NetworkGameTests.insert(panel.network(), COBBLE, 100);
                }).thenWaitUntil(() -> {
                    long[] values = panel.worker().sentTemplateValues();
                    helper.assertTrue(values != null && values[7] > 0, "the rate did not rise");
                }).thenSucceed();
    }

    /**
     * A template with a bar, a light and an icon saves and runs on a live network: the placeholders inside the widgets
     * are slots the server reads and sends like any other, and the widgets count toward the limit.
     */
    static void widgets(GameTestHelper helper) {
        String template = "{bar {count cobblestone} 1k} {light {count cobblestone} 50 200}{right}{icon diamond}";
        DisplayPanelBlockEntity panel = DisplayGameTests.poweredPanel(helper, DisplaySettings.DEFAULT);
        ServerPlayer editor = DisplayGameTests.editor(helper, "template_widgets", NetworkGameTests.at(3), panel);
        List<DisplayGameTests.Sent> sent = DisplayGameTests.collect(helper, editor);
        long chunk = DisplayGameTests.chunk(helper, NetworkGameTests.at(3));
        helper.startSequence().thenWaitUntil(() -> helper
                .assertTrue(panel.worker().isStarted() && panel.network() != null, "the screen is not running"))
                .thenExecute(() -> {
                    DisplayTemplate parsed = Templates.parse(template);
                    helper.assertTrue(parsed.ok(), "the template: " + parsed.problems());
                    helper.assertValueEqual(parsed.used(), 5, "placeholders and widgets used");
                    helper.assertValueEqual(DisplayTemplateSave.save(editor, 7, template), DisplayTextSave.Result.SAVED,
                            "the save");
                    NetworkGameTests.insert(panel.network(), COBBLE, 100);
                    DisplayViewers.watch(helper.getLevel(), editor, chunk);
                }).thenWaitUntil(() -> helper.assertFalse(updates(sent, panel).isEmpty(), "no update"))
                .thenExecute(() -> {
                    TemplateReader reader = Objects.requireNonNull(panel.worker().template(), "no reader");
                    helper.assertValueEqual(reader.size(), 2, "slots read");
                    helper.assertValueEqual(values(updates(sent, panel).getLast()), List.of(100L, 100L),
                            "the widgets' values");
                    NetworkGameTests.insert(panel.network(), COBBLE, 150);
                }).thenWaitUntil(() -> {
                    long[] values = panel.worker().sentTemplateValues();
                    helper.assertTrue(values != null && values[0] == 250 && values[1] == 250,
                            "the widgets' values after more cobblestone");
                }).thenExecute(() -> {
                    DisplayTemplateUpdate last = updates(sent, panel).getLast();
                    helper.assertFalse(last.full(), "the change sent everything");
                    helper.assertValueEqual(last.entries().size(), 2, "the changed slots");
                }).thenSucceed();
    }

    private static DisplayTemplateReply last(GameTestHelper helper, List<DisplayGameTests.Sent> sent) {
        List<DisplayTemplateReply> replies = replies(sent);
        helper.assertFalse(replies.isEmpty(), "no reply");
        return replies.getLast();
    }

    private static List<DisplayTemplateReply> replies(List<DisplayGameTests.Sent> sent) {
        List<DisplayTemplateReply> out = new ArrayList<>();
        for (DisplayGameTests.Sent each : sent) {
            if (each.payload() instanceof DisplayTemplateReply reply) {
                out.add(reply);
            }
        }
        return out;
    }

    /**
     * Every save the server refuses tells the saving player why (the first problem, no access, too fast) and a saved
     * one says so; the reply survives its codec and reaches the open menu it names. A save for another menu gets no
     * answer.
     */
    static void refusalReason(GameTestHelper helper) {
        DisplayPanelBlockEntity panel = DisplayGameTests.poweredPanel(helper, DisplaySettings.DEFAULT);
        ServerPlayer owner = DisplayGameTests.editor(helper, "template_refused", NetworkGameTests.at(3), panel);
        panel.setOwner(OwnerRecord.of(owner));
        ServerPlayer stranger = DisplayGameTests.editor(helper, "template_refused_other", NetworkGameTests.at(3),
                panel);
        List<DisplayGameTests.Sent> sent = DisplayGameTests.collect(helper, owner);
        List<DisplayGameTests.Sent> strangers = DisplayGameTests.collect(helper, stranger);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(panel.network() != null, "no network"))
                .thenExecute(() -> {
                    String bad = "ok\n{bar {count no_such_item} 10}";
                    helper.assertValueEqual(DisplayTemplateSave.save(owner, 7, bad), DisplayTextSave.Result.INVALID,
                            "the bad save");
                    DisplayTemplateReply reply = last(helper, sent);
                    helper.assertFalse(reply.saved(), "a refused save says saved");
                    Component reason = Component.translatable(TemplateTexts.REFUSED_PROBLEM, TemplateTexts
                            .problem(new DisplayTemplate.Problem(2, 1, DisplayTemplate.NO_SUCH_ITEM, "no_such_item")));
                    helper.assertValueEqual(reply.reason(), reason, "the reason");
                    RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(),
                            helper.getLevel().registryAccess());
                    DisplayTemplateReply.STREAM_CODEC.encode(buffer, reply);
                    DisplayTemplateReply decoded = DisplayTemplateReply.STREAM_CODEC.decode(buffer);
                    helper.assertValueEqual(decoded, reply, "the decoded reply");
                    DisplayTemplateReply.handle(decoded, owner);
                    helper.assertValueEqual(menu(owner).templateReplies(), 1, "replies the menu took");
                    helper.assertTrue(decoded.equals(menu(owner).templateReply()), "the menu's reply");
                    DisplayTemplateReply.handle(new DisplayTemplateReply(8, true, Component.empty()), owner);
                    helper.assertValueEqual(menu(owner).templateReplies(), 1, "a reply for another menu was taken");
                    helper.assertValueEqual(DisplayTemplateSave.save(owner, 7, "{bytes used}"),
                            DisplayTextSave.Result.TOO_SOON, "a second save in the tick");
                    helper.assertValueEqual(last(helper, sent).reason(),
                            Component.translatable(TemplateTexts.REFUSED_TOO_SOON), "the too-soon reason");
                    helper.assertValueEqual(DisplayTemplateSave.save(stranger, 7, "{bytes used}"),
                            DisplayTextSave.Result.NO_ACCESS, "the stranger's save");
                    helper.assertValueEqual(last(helper, strangers).reason(),
                            Component.translatable(TemplateTexts.REFUSED_ACCESS), "the stranger's reason");
                    int before = replies(sent).size();
                    helper.assertValueEqual(DisplayTemplateSave.save(owner, 8, "{bytes used}"),
                            DisplayTextSave.Result.NO_MENU, "a save for another menu");
                    helper.assertValueEqual(replies(sent).size(), before, "replies after a save for another menu");
                }).thenIdle(1).thenExecute(() -> {
                    helper.assertValueEqual(DisplayTemplateSave.save(owner, 7, "{bytes used}"),
                            DisplayTextSave.Result.SAVED, "the good save");
                    DisplayTemplateReply reply = last(helper, sent);
                    helper.assertTrue(reply.saved(), "a saved template says refused");
                    helper.assertValueEqual(reply.reason(), Component.empty(), "a saved template's reason");
                }).thenSucceed();
    }

    /**
     * A rate read again after nobody saw the screen shows nothing until it has a new span, not the change over the gap
     * as a rate; then it reads normally.
     */
    static void rateAfterGap(GameTestHelper helper) {
        DisplayPanelBlockEntity panel = DisplayGameTests.poweredPanel(helper,
                DisplaySettings.DEFAULT.withTemplate("{rate cobblestone 10s}"));
        ServerPlayer viewer = NetworkGameTests.player(helper.getLevel(), "template_rate_gap");
        List<DisplayGameTests.Sent> sent = DisplayGameTests.collect(helper, viewer);
        long chunk = DisplayGameTests.chunk(helper, NetworkGameTests.at(3));
        int[] before = new int[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(panel.worker().isStarted() && panel.network() != null,
                        "the screen is not running"))
                .thenExecute(() -> DisplayViewers.watch(helper.getLevel(), viewer, chunk)).thenWaitUntil(() -> {
                    long[] values = panel.worker().sentTemplateValues();
                    helper.assertTrue(values != null && values[0] != TemplateReader.NONE, "no rate while watched");
                }).thenExecute(() -> {
                    DisplayViewers.unwatch(helper.getLevel(), viewer, chunk);
                    NetworkGameTests.insert(panel.network(), COBBLE, 5000);
                }).thenIdle(80).thenExecute(() -> {
                    before[0] = updates(sent, panel).size();
                    DisplayViewers.watch(helper.getLevel(), viewer, chunk);
                }).thenWaitUntil(() -> helper.assertTrue(updates(sent, panel).size() > before[0], "no update"))
                .thenExecute(() -> {
                    DisplayTemplateUpdate first = updates(sent, panel).get(before[0]);
                    helper.assertValueEqual(values(first), List.of(TemplateReader.NONE),
                            "the first rate after the gap");
                }).thenWaitUntil(() -> {
                    long[] values = panel.worker().sentTemplateValues();
                    helper.assertTrue(values != null && values[0] == 0, "the rate did not settle at 0");
                }).thenSucceed();
    }

    /**
     * Settings saved before templates load without one, and a template survives the save codec, the network codec and
     * the panel's update tag; the save payload survives its codec.
     */
    static void settingsRoundTrip(GameTestHelper helper) {
        var ops = helper.getLevel().registryAccess().createSerializationContext(NbtOps.INSTANCE);
        DisplaySettings plain = DisplaySettings.DEFAULT.withSource(DisplaySourceKind.ITEM_COUNT).withItem(COBBLE);
        CompoundTag old = (CompoundTag) DisplaySettings.CODEC.encodeStart(ops, plain).getOrThrow();
        old.remove("template");
        DisplaySettings loaded = DisplaySettings.CODEC.parse(ops, old).getOrThrow();
        helper.assertValueEqual(loaded, plain, "an old save");
        helper.assertValueEqual(loaded.template(), "", "an old save's template");
        CompoundTag written = old.copy();
        written.putString("template", "{bytes used}");
        helper.assertValueEqual(DisplaySettings.CODEC.parse(ops, written).getOrThrow().template(), "{bytes used}",
                "the saved field");
        DisplaySettings custom = plain.withTemplate("{amber}Cobble{/} {count cobblestone}");
        Tag saved = DisplaySettings.CODEC.encodeStart(ops, custom).getOrThrow();
        helper.assertValueEqual(DisplaySettings.CODEC.parse(ops, saved).getOrThrow(), custom, "a saved template");
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(),
                helper.getLevel().registryAccess());
        DisplaySettings.STREAM_CODEC.encode(buffer, custom);
        helper.assertValueEqual(DisplaySettings.STREAM_CODEC.decode(buffer), custom, "a synced template");
        String longest = "x".repeat(DisplayTemplate.MAX_LENGTH + 10);
        helper.assertValueEqual(plain.withTemplate(longest).template().length(), DisplayTemplate.MAX_LENGTH,
                "a template cut to the cap");
        RegistryFriendlyByteBuf save = new RegistryFriendlyByteBuf(Unpooled.buffer(),
                helper.getLevel().registryAccess());
        DisplayTemplateSave.STREAM_CODEC.encode(save, new DisplayTemplateSave(7, "{bytes used}"));
        helper.assertValueEqual(DisplayTemplateSave.STREAM_CODEC.decode(save),
                new DisplayTemplateSave(7, "{bytes used}"), "a decoded save");
        DisplayPanelBlockEntity panel = DisplayGameTests.panel(helper, NetworkGameTests.at(3), Direction.NORTH);
        panel.applyToWall(custom);
        CompoundTag update = panel.getUpdateTag(helper.getLevel().registryAccess());
        helper.assertValueEqual(DisplaySettings.CODEC.parse(ops, update.get("display")).getOrThrow().template(),
                custom.template(), "the client's template");
        helper.succeed();
    }

    /**
     * "Edit as text" gives a template the server accepts for every preset and every source, with the counted item or
     * tag in it; a text sign's counts carry over.
     */
    static void presetsParse(GameTestHelper helper) {
        DisplaySettings base = DisplaySettings.DEFAULT.withItem(COBBLE).withTag(ItemTags.PLANKS);
        for (DisplayPreset preset : DisplayPreset.values()) {
            String text = Templates.of(preset.apply(base), preset.name(), WORDS);
            DisplayTemplate parsed = Templates.parse(text);
            helper.assertTrue(parsed.ok(), preset + ": " + parsed.problems() + " in " + text);
        }
        for (DisplaySourceKind source : DisplaySourceKind.values()) {
            String text = Templates.of(base.withSource(source), source.name(), WORDS);
            helper.assertTrue(Templates.parse(text).ok(), source + ": " + text);
        }
        String counter = Templates.of(base.withSource(DisplaySourceKind.ITEM_COUNT), "", WORDS);
        helper.assertTrue(counter.contains("{count minecraft:cobblestone}"), "the counter's item: " + counter);
        String tag = Templates.of(base.withSource(DisplaySourceKind.TAG_COUNT), "", WORDS);
        helper.assertTrue(tag.contains("{count #minecraft:planks}"), "the tag: " + tag);
        String sign = Templates.of(base.withSource(DisplaySourceKind.TEXT)
                .withText("<center><gold>Stock</gold>\n<right>Cobble {count:minecraft:cobblestone}"), "", WORDS);
        helper.assertValueEqual(sign, "Stock\n{right}Cobble {count minecraft:cobblestone}", "the text sign");
        Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse("minecraft:air"));
        helper.assertTrue(Items.AIR.equals(item) && !Templates.isItem("minecraft:air"), "air counts as an item");
        helper.succeed();
    }

    /**
     * A layout script saves through the same menu path, is kept across the settings codecs, runs on a live network (the
     * placeholders of its widgets are the slots the server reads and sends) and goes back to the preset like a
     * template; a script with a problem is refused with its reason.
     */
    static void script(GameTestHelper helper) {
        String script = "#script\nrow: icon diamond | big {count cobblestone}\ncolumns 2\n  gauge {count cobblestone} 1k\n"
                + "  ring {bytes percent}";
        DisplayPanelBlockEntity panel = DisplayGameTests.poweredPanel(helper,
                DisplaySettings.DEFAULT.withSource(DisplaySourceKind.ITEM_COUNT).withItem(COBBLE));
        ServerPlayer editor = DisplayGameTests.editor(helper, "template_script", NetworkGameTests.at(3), panel);
        List<DisplayGameTests.Sent> sent = DisplayGameTests.collect(helper, editor);
        long chunk = DisplayGameTests.chunk(helper, NetworkGameTests.at(3));
        helper.startSequence().thenWaitUntil(() -> helper
                .assertTrue(panel.worker().isStarted() && panel.network() != null, "the screen is not running"))
                .thenExecute(() -> {
                    LayoutScript parsed = Templates.parseScript(script);
                    helper.assertTrue(parsed.ok(), "the script: " + parsed.problems());
                    helper.assertValueEqual(DisplayTemplateSave.save(editor, 7, script), DisplayTextSave.Result.SAVED,
                            "the save");
                    helper.assertValueEqual(panel.settings().template(), script, "the saved script");
                    helper.assertTrue(panel.settings().custom(), "the display is not custom");
                    var ops = helper.getLevel().registryAccess().createSerializationContext(NbtOps.INSTANCE);
                    Tag saved = DisplaySettings.CODEC.encodeStart(ops, panel.settings()).getOrThrow();
                    helper.assertValueEqual(DisplaySettings.CODEC.parse(ops, saved).getOrThrow().template(), script,
                            "the script after a save and load");
                    NetworkGameTests.insert(panel.network(), COBBLE, 100);
                    DisplayViewers.watch(helper.getLevel(), editor, chunk);
                }).thenWaitUntil(() -> helper.assertFalse(updates(sent, panel).isEmpty(), "no update"))
                .thenExecute(() -> {
                    TemplateReader reader = Objects.requireNonNull(panel.worker().template(), "no reader");
                    helper.assertValueEqual(reader.size(), 3, "slots read");
                    long[] values = Objects.requireNonNull(panel.worker().sentTemplateValues(), "nothing sent");
                    helper.assertValueEqual(values[0], 100L, "the big number");
                    helper.assertValueEqual(values[1], 100L, "the gauge");
                    NetworkGameTests.insert(panel.network(), COBBLE, 150);
                }).thenWaitUntil(() -> {
                    long[] values = panel.worker().sentTemplateValues();
                    helper.assertTrue(values != null && values[0] == 250 && values[1] == 250,
                            "the counts after more cobblestone");
                }).thenIdle(1).thenExecute(() -> {
                    helper.assertValueEqual(DisplayTemplateSave.save(editor, 7, "#script\n  big 1"),
                            DisplayTextSave.Result.INVALID, "a script with a bad indent");
                    DisplayTemplateReply reply = last(helper, sent);
                    helper.assertFalse(reply.saved(), "a refused script says saved");
                    Component reason = Component.translatable(TemplateTexts.REFUSED_PROBLEM,
                            TemplateTexts.problem(new DisplayTemplate.Problem(2, 1, LayoutScript.BAD_INDENT, "")));
                    helper.assertValueEqual(reply.reason(), reason, "the reason");
                    helper.assertValueEqual(panel.settings().template(), script, "the script after the refusal");
                }).thenIdle(1).thenExecute(() -> {
                    helper.assertTrue(menu(editor).clickMenuButton(editor, DisplayMenu.BACK_TO_PRESET),
                            "back to preset refused");
                    helper.assertValueEqual(panel.settings().template(), "", "the template after the reset");
                    helper.assertValueEqual(panel.settings().source(), DisplaySourceKind.ITEM_COUNT,
                            "the source after the reset");
                }).thenSucceed();
    }
}
