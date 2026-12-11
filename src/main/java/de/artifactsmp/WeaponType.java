package de.artifactsmp;

/** Alle Waffen. Die id ist auch der Name der Config-Datei (id.yml). */
public enum WeaponType {
    BERGSPALTER("bergspalter"),
    BLUTMOND_KATANA("blutmond_katana"),
    CHRONOS_ZEPTER("chronos_zepter"),
    FROST_SCYTHE("frost_scythe"),
    DONNERHAMMER("donnerhammer"),
    SHADOW_BLADE("shadow_blade"),
    DRAGONS_CROSSBOW("dragons_crossbow"),
    POSEIDONS_TRIDENT("poseidons_trident");

    public final String id;

    WeaponType(String id) {
        this.id = id;
    }

    public String fileName() {
        return id + ".yml";
    }

    public static WeaponType byId(String s) {
        if (s == null) return null;
        for (WeaponType t : values()) if (t.id.equalsIgnoreCase(s)) return t;
        return null;
    }
}
