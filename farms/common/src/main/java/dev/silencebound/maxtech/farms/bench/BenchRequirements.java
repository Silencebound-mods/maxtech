package dev.silencebound.maxtech.farms.bench;

import dev.silencebound.maxtech.farms.research.ExperimentOption;
import dev.silencebound.maxtech.farms.specimen.DangerClass;
import dev.silencebound.maxtech.farms.specimen.DangerClasses;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import dev.silencebound.maxtech.farms.specimen.SpecimenKind;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The experiment bench's requirement lines, each met or not, which its screen draws as tick and cross rows: what the
 * specimen in the slot must be ("Class III+ specimen", "Stability 5+", or "Any specimen"), and the medium the run draws
 * from the lab hub ("Medium: 2,000 mB", met while the hub's tank holds that much). Display only: Start checks again on
 * the server. Any thread.
 */
public final class BenchRequirements {
    private static final String KEY = "gui.maxtech_farms.experiment_bench.";
    /** "%s+ specimen", the class's name. */
    public static final String CLASS_KEY = KEY + "specimen.class_check";
    /** "Stability %s+". */
    public static final String STABILITY_KEY = KEY + "specimen.stability";
    /** "Any specimen". */
    public static final String ANY_KEY = KEY + "specimen.any";
    /** "Medium: %s mB". */
    public static final String MEDIUM_KEY = KEY + "medium.check";

    /** One requirement line. */
    public record Line(boolean met, Component text) {
    }

    private BenchRequirements() {
    }

    /** What {@code option} needs of the specimen, met or not by {@code slot}; empty when it needs none. */
    public static List<Line> specimen(ExperimentOption option, ItemStack slot) {
        ExperimentOption.SpecimenNeed need = option.specimen().orElse(null);
        if (need == null) {
            return List.of();
        }
        Specimen specimen = SpecimenItem.data(slot);
        List<Line> lines = new ArrayList<>(2);
        if (need.dangerClass() > 0) {
            DangerClass wanted = DangerClass.ofLevel(need.dangerClass());
            DangerClass danger = classOf(specimen);
            lines.add(new Line(danger != null && danger.level() >= wanted.level(),
                    Component.translatable(CLASS_KEY, Component.translatable(wanted.translationKey()))));
        }
        if (need.stability() > 1) {
            lines.add(new Line(specimen != null && specimen.stability() >= need.stability(),
                    Component.translatable(STABILITY_KEY, need.stability())));
        }
        if (lines.isEmpty()) {
            lines.add(new Line(specimen != null, Component.translatable(ANY_KEY)));
        }
        return lines;
    }

    /** The medium {@code option} draws, met when {@code inTank} mB are in the hub's tank; empty when it draws none. */
    public static Optional<Line> medium(ExperimentOption option, long inTank) {
        if (option.medium() <= 0) {
            return Optional.empty();
        }
        return Optional.of(new Line(inTank >= option.medium(),
                Component.translatable(MEDIUM_KEY, String.format(Locale.ROOT, "%,d", option.medium()))));
    }

    private static @Nullable DangerClass classOf(@Nullable Specimen specimen) {
        return specimen == null || specimen.kind() != SpecimenKind.MOB
                ? null
                : DangerClasses.of(specimen.target()).orElse(null);
    }
}
