package de.artifactsmp;

import java.util.Locale;

/** Sprachen fuer Waffen-Texte und Meldungen. */
public enum Lang {
    EN("en"),
    DE("de");

    public final String code;

    Lang(String code) {
        this.code = code;
    }

    public Locale locale() {
        return this == DE ? Locale.GERMAN : Locale.ROOT;
    }

    public static Lang parse(String s, Lang def) {
        if (s == null) return def;
        String v = s.trim().toLowerCase(Locale.ROOT);
        for (Lang l : values()) if (l.code.equals(v)) return l;
        if (v.equals("english") || v.equals("englisch")) return EN;
        if (v.equals("deutsch") || v.equals("german") || v.equals("ger")) return DE;
        return def;
    }
}
