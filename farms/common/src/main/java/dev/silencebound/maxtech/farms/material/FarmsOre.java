package dev.silencebound.maxtech.farms.material;

/**
 * Farms' five ores (PRD 11, FM4): the metals zinc, vitrium and cinderite and the bed ores phosphorite (Overworld) and
 * void salt (End); cinderite is the Nether's bed as well as its metal. Each has its own vein numbers in the server
 * config, under {@code worldgen.<configName>}.
 */
public enum FarmsOre {
    ZINC("zinc", "zinc", 0), PHOSPHORITE("phosphorite", "phosphorite", 1), VITRIUM("vitrium", "vitrium",
            2), CINDERITE("cinderite", "cinderite", 3), VOID_SALT("void_salt", "voidSalt", 4);

    private final String id;
    private final String configName;
    private final int index;

    FarmsOre(String id, String configName, int index) {
        this.id = id;
        this.configName = configName;
        this.index = index;
    }

    /** The material's name in ids and {@code c:} tags ({@code zinc}, {@code void_salt}). */
    public String id() {
        return id;
    }

    /** The ore's section in the server config's {@code worldgen} section ({@code voidSalt}). */
    public String configName() {
        return configName;
    }

    /**
     * Whether the ore is a dimension's mineral bed (phosphorite, cinderite, void salt), with crystal clusters and
     * living specimens around it ({@link MineralBed}).
     */
    public boolean bed() {
        return this == PHOSPHORITE || this == CINDERITE || this == VOID_SALT;
    }

    /** 0 to 4, in declaration order; an index into per-ore arrays. */
    public int index() {
        return index;
    }
}
