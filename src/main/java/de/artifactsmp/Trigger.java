package de.artifactsmp;

import java.util.Locale;

/** Tasten, mit denen Faehigkeiten ausgeloest werden. */
public enum Trigger {
    RIGHT_CLICK("RECHTSKLICK"),
    SNEAK_RIGHT_CLICK("RECHTSKLICK + SCHLEICHEN"),
    SWAP_HANDS("ZWEITHAND [F]"),
    SNEAK_SWAP_HANDS("ZWEITHAND [F] + SCHLEICHEN");

    private final String label;

    Trigger(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public String label(Lang lang) {
        return Messages.t(lang, "trigger_" + name());
    }

    public static Trigger parse(String s, Trigger def) {
        if (s == null || s.isBlank()) return def;
        try {
            return valueOf(s.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return def;
        }
    }
}
