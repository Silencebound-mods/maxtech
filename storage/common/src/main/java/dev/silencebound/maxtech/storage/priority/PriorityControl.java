package dev.silencebound.maxtech.storage.priority;

import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.registry.ModDataComponents;
import java.util.function.UnaryOperator;
import net.minecraft.core.component.DataComponentHolder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.DataSlot;
import org.jspecify.annotations.Nullable;

/**
 * The shared priority setting (owner decisions 2026-10-07 and 2026-10-15): one range for every block with a priority,
 * the step buttons of the priority page, and how the priority travels. The range is the whole {@code int} range, as in
 * AE2. The page sends the value it wants in a {@link PriorityPayloads.Set} payload; menus check access and apply it in
 * {@link PriorityMenu#applyPriorities}. The priority travels back in two 16-bit data slots ({@link Sync}), as data
 * slots sync shorts; a storage device's insert and extract priority and their link in five.
 */
public final class PriorityControl {
    /** Lowest priority: {@link Integer#MIN_VALUE}. */
    public static final int MIN = Integer.MIN_VALUE;
    /** Highest priority: {@link Integer#MAX_VALUE}. */
    public static final int MAX = Integer.MAX_VALUE;
    private static final int[] STEPS = {-100, -10, -1, 1, 10, 100};
    public static final int STEP_COUNT = STEPS.length;

    private static final String PREFIX = "gui." + MaxtechStorage.MOD_ID + ".priority.";
    /** "Priority": the page's title. */
    public static final String TITLE_KEY = PREFIX + "title";
    /** "Priority: %s": the tab's tooltip and item lines. */
    public static final String VALUE_KEY = PREFIX + "value";
    public static final String HELP_KEY = PREFIX + "help";
    public static final String BACK_KEY = PREFIX + "back";
    /** "insert %s, extract %s": a split value in a line. */
    public static final String PAIR_KEY = PREFIX + "pair";
    /** The page's field labels and link toggle for storage devices. */
    public static final String INSERT_KEY = PREFIX + "insert";
    public static final String EXTRACT_KEY = PREFIX + "extract";
    public static final String LINKED_KEY = PREFIX + "linked";
    public static final String SPLIT_KEY = PREFIX + "split";
    public static final String LINK_HELP_KEY = PREFIX + "link_help";

    private PriorityControl() {
    }

    /** The priority within {@link #MIN}..{@link #MAX}; every int already is. */
    public static int clamp(int priority) {
        return priority;
    }

    /**
     * The two data slots a menu syncs the priority with: live from {@code target} on the server, plain on the client.
     * {@code add} is the menu's {@code addDataSlot}.
     */
    public static Sync sync(@Nullable Prioritized target, UnaryOperator<DataSlot> add) {
        return new Sync(slot(target, Live.LOW, add), slot(target, Live.HIGH, add), null, null, null);
    }

    /**
     * The five data slots a storage device's menu syncs its insert and extract priority and the link with; see
     * {@link #sync}.
     */
    public static Sync syncStorage(@Nullable StoragePrioritized target, UnaryOperator<DataSlot> add) {
        return new Sync(slot(target, Live.LOW, add), slot(target, Live.HIGH, add), slot(target, Live.EXTRACT_LOW, add),
                slot(target, Live.EXTRACT_HIGH, add), slot(target, Live.LINKED, add));
    }

    private static DataSlot slot(@Nullable Prioritized target, int part, UnaryOperator<DataSlot> add) {
        return add.apply(target == null ? DataSlot.standalone() : new Live(target, part));
    }

    /** The priority in the data slots from {@link #sync}; the insert priority of {@link #syncStorage}. */
    public static int read(Sync sync) {
        return join(sync.low.get(), sync.high.get());
    }

    /** The extract priority in the data slots from {@link #syncStorage}; {@link #read} for {@link #sync}'s. */
    public static int readExtract(Sync sync) {
        DataSlot low = sync.extractLow;
        DataSlot high = sync.extractHigh;
        return low == null || high == null ? read(sync) : join(low.get(), high.get());
    }

    /** Whether the priorities synced by {@link #syncStorage} are linked; true for {@link #sync}'s. */
    public static boolean readLinked(Sync sync) {
        DataSlot linked = sync.linked;
        return linked == null || linked.get() != 0;
    }

    /** The low 16 bits of {@code priority}, as a data slot carries them. */
    static int low(int priority) {
        return priority & 0xFFFF;
    }

    /** The high 16 bits of {@code priority}. */
    static int high(int priority) {
        return priority >>> 16;
    }

    /** The priority from the halves {@link #low} and {@link #high} made; sign extension of a half is ignored. */
    static int join(int low, int high) {
        return (low & 0xFFFF) | (high << 16);
    }

    /** {@code priority + step}, stopping at {@link #MIN} and {@link #MAX} instead of wrapping around. */
    public static int add(int priority, int step) {
        return (int) Math.clamp((long) priority + step, MIN, MAX);
    }

    /** Step {@code i} of the page's buttons: -100, -10, -1, +1, +10, +100. */
    public static int step(int i) {
        return STEPS[i];
    }

    /** The label of step button {@code i}: "-100", "+1" and so on. */
    public static String stepLabel(int i) {
        int step = STEPS[i];
        return step > 0 ? "+" + step : Integer.toString(step);
    }

    /**
     * Writes {@code priority} into an item's or the blueprint card's components: the insert priority in {@code insert}
     * unless 0, the extract priority in {@link ModDataComponents#EXTRACT_PRIORITY} while split.
     */
    public static void write(StoragePriority priority, DataComponentMap.Builder components,
            DataComponentType<Integer> insert) {
        if (priority.insert() != 0) {
            components.set(insert, priority.insert());
        }
        if (!priority.linked()) {
            components.set(ModDataComponents.EXTRACT_PRIORITY.get(), priority.extract());
        }
    }

    /** What {@link #write} wrote; an item from before the split carries {@code insert} only and reads linked. */
    public static StoragePriority read(DataComponentHolder components, DataComponentType<Integer> insert) {
        int value = components.getOrDefault(insert, 0);
        Integer extract = components.get(ModDataComponents.EXTRACT_PRIORITY.get());
        StoragePriority priority = new StoragePriority();
        priority.set(value, extract == null ? value : extract, extract == null);
        return priority;
    }

    /** "Priority: 5". */
    public static Component line(int priority) {
        return Component.translatable(VALUE_KEY, Integer.toString(priority));
    }

    /** The data slots of a menu's priority: two halves, or for a storage device two halves each and the link. */
    public static final class Sync {
        private final DataSlot low;
        private final DataSlot high;
        private final @Nullable DataSlot extractLow;
        private final @Nullable DataSlot extractHigh;
        private final @Nullable DataSlot linked;

        Sync(DataSlot low, DataSlot high, @Nullable DataSlot extractLow, @Nullable DataSlot extractHigh,
                @Nullable DataSlot linked) {
            this.low = low;
            this.high = high;
            this.extractLow = extractLow;
            this.extractHigh = extractHigh;
            this.linked = linked;
        }
    }

    /** One part of the priority read live from its block; server side. */
    private static final class Live extends DataSlot {
        static final int LOW = 0;
        static final int HIGH = 1;
        static final int EXTRACT_LOW = 2;
        static final int EXTRACT_HIGH = 3;
        static final int LINKED = 4;
        private final Prioritized target;
        private final int part;

        Live(Prioritized target, int part) {
            this.target = target;
            this.part = part;
        }

        @Override
        public int get() {
            if (part < EXTRACT_LOW || !(target instanceof StoragePrioritized storage)) {
                return part == HIGH ? high(target.priority()) : low(target.priority());
            }
            StoragePriority priorities = storage.priorities();
            return switch (part) {
                case EXTRACT_LOW -> low(priorities.extract());
                case EXTRACT_HIGH -> high(priorities.extract());
                default -> priorities.linked() ? 1 : 0;
            };
        }

        @Override
        public void set(int value) {
            // Server side the block is the truth; the payload changes it.
        }
    }
}
