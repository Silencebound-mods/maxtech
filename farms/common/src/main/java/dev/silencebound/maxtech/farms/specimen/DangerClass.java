package dev.silencebound.maxtech.farms.specimen;

import java.util.Locale;

/**
 * A mob's danger class, I to V (Farms PRD 5.4): from the score {@code max health + 2 x attack + 3 x armour} and the
 * configured score cuts, unless a pack puts the mob in a class by tag. The class sets a specimen's cycle time, its cost
 * per cycle and its start chance; the medium tier caps the class a lab cultures. Bosses have no class: they cannot be
 * sampled at all. Pure; any thread.
 */
public enum DangerClass {
    I(1), II(2), III(3), IV(4), V(5);

    private static final DangerClass[] BY_LEVEL = values();

    private final int level;

    DangerClass(int level) {
        this.level = level;
    }

    /** 1 for class I up to 5 for class V. */
    public int level() {
        return level;
    }

    /** The class at {@code level}, clamped to I and V. */
    public static DangerClass ofLevel(int level) {
        return BY_LEVEL[Math.clamp(level, 1, BY_LEVEL.length) - 1];
    }

    /** Whether this class is above {@code other}. */
    public boolean isAbove(DangerClass other) {
        return level > other.level;
    }

    /** The lower-case numeral, as in lang keys and tag paths ({@code iii}). */
    public String serializedName() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** The lang key of the class's name ("Class III"). */
    public String translationKey() {
        return "specimen.maxtech_farms.danger_class." + serializedName();
    }

    /**
     * The danger score of a mob with these default stats (PRD 5.4); a stat the mob does not have counts as 0, and a
     * negative one too.
     */
    public static double score(double maxHealth, double attackDamage, double armour) {
        return Math.max(0, maxHealth) + 2 * Math.max(0, attackDamage) + 3 * Math.max(0, armour);
    }

    /**
     * The class of {@code score}: the highest class whose cut the score reaches, class I below every cut. The cuts are
     * the lowest scores of classes II to V; they need not be in order, a higher class's cut simply wins.
     */
    public static DangerClass ofScore(double score, int classII, int classIII, int classIV, int classV) {
        if (score >= classV) {
            return V;
        }
        if (score >= classIV) {
            return IV;
        }
        if (score >= classIII) {
            return III;
        }
        return score >= classII ? II : I;
    }
}
