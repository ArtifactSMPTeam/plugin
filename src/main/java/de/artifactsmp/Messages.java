package de.artifactsmp;

import java.util.HashMap;
import java.util.Map;

/** Alle Meldungen in Englisch und Deutsch. Platzhalter: {0}, {1}, ... */
public final class Messages {

    private static final Map<String, String[]> M = new HashMap<>();

    static {
        // Faehigkeiten
        put("cooldown", "{0} - {1} s left", "{0} - noch {1} s");
        put("used", "{0}!", "{0}!");
        put("no_target", "No target in range", "Kein Ziel in Reichweite");
        put("no_target_range", "No target in range (max. {0} blocks)", "Kein Ziel in Reichweite (max. {0} Blöcke)");
        put("stun_slam_fall", "{0}: you must fall more than {1} blocks", "{0}: du musst aus über {1} Blöcken fallen");
        put("no_mark", "No marked enemy in range - hit an enemy to mark it", "Kein markierter Gegner in Reichweite - triff einen Gegner, um ihn zu markieren");
        put("backstab", "{0}! {1}x damage", "{0}! {1}x Schaden");
        put("slow_motion", "Slow motion!", "Zeitlupe!");
        put("chain_no_target", "{0}: aim at an enemy", "{0}: visiere einen Gegner an");
        put("chain_next", "{0} {1}/{2} - aim at the next enemy and right-click ({3} s)", "{0} {1}/{2} - nächsten Gegner anvisieren und Rechtsklick ({3} s)");
        put("chain_done", "{0}: {1} hits", "{0}: {1} Treffer");
        put("time_locked", "Frozen in time for {0} s", "{0} s in der Zeit eingefroren");
        put("dejavu", "Déjà-vu!", "Déjà-vu!");
        put("dejavu_sub", "The hit was rewound - no damage", "Der Treffer wurde zurückgespult - kein Schaden");
        put("dejavu_attacker", "Déjà-vu! {0} rewound your hit", "Déjà-vu! {0} hat deinen Treffer zurückgespult");
        put("two_hands", "{0} needs both hands - no shield possible", "{0} braucht beide Hände - kein Schild möglich");
        put("stunned", "Stunned!", "Betäubt!");
        // Tooltip
        put("trigger_RIGHT_CLICK", "RIGHT-CLICK", "RECHTSKLICK");
        put("trigger_SNEAK_RIGHT_CLICK", "RIGHT-CLICK + SNEAK", "RECHTSKLICK + SCHLEICHEN");
        put("trigger_SWAP_HANDS", "OFFHAND [F]", "ZWEITHAND [F]");
        put("trigger_SNEAK_SWAP_HANDS", "OFFHAND [F] + SNEAK", "ZWEITHAND [F] + SCHLEICHEN");
        put("passive", "PASSIVE", "PASSIV");
        put("trig_short_passive", "passive", "passiv");
        put("trig_short_RIGHT_CLICK", "Right-click", "Rechtsklick");
        put("trig_short_SNEAK_RIGHT_CLICK", "Sneak+Right-click", "Schleichen+Rechtsklick");
        put("trig_short_SWAP_HANDS", "F", "F");
        put("trig_short_SNEAK_SWAP_HANDS", "Sneak+F", "Schleichen+F");
        put("pierce_note", "Abilities pierce armor and Resistance", "Fähigkeiten durchdringen Rüstung und Resistenz");
        put("bleeding_name", "Bleeding", "Blutung");
        put("bleeding_damage", "attack damage", "Angriffsschaden");
        put("bleeding_none", "no blood ritual yet", "noch kein Blutritual");
        put("bleeding_next", "Ritual for {0}:", "Ritual für {0}:");
        put("bleeding_up", "Blood ritual complete: Bleeding {0}, +{1} attack damage!", "Blutritual vollendet: Blutung {0}, +{1} Angriffsschaden!");
        put("bleeding_missing", "Blood ritual for Bleeding {0} - missing:", "Blutritual für Blutung {0} - es fehlt:");
        put("bleeding_max", "Bleeding {0} is the highest level", "Blutung {0} ist die höchste Stufe");
        // Streitkolben
        put("mace_number", "Mace {0} of {1}", "Streitkolben {0} von {1}");
        put("mace_first", "The first mace of this world", "Der erste Streitkolben dieser Welt");
        put("mace_no_enchant", "Cannot be enchanted", "Kann nicht verzaubert werden");
        put("mace_limit", "All {0} maces have already been crafted.", "Es wurden bereits alle {0} Streitkolben gecraftet.");
        put("mace_crafted", "Mace {0} of {1} crafted.", "Streitkolben {0} von {1} gecraftet.");
        put("mace_crafted_first", "Mace {0} of {1} crafted - it is already enchanted.", "Streitkolben {0} von {1} gecraftet - er ist bereits verzaubert.");
        put("mace_cooldown", "Smash on cooldown - {0} s (normal hit)", "Smash abklingend - noch {0} s (normaler Treffer)");
        // Im Kampf
        put("combat_bar", "In combat: {0} s", "Im Kampf: {0} s");
        put("combat_bar_multi", "In combat: {0} s ({1} opponents)", "Im Kampf: {0} s ({1} Gegner)");
        put("combat_tagged", "You are in combat - don't log out!", "Du bist im Kampf - nicht ausloggen!");
        put("combat_end", "You are no longer in combat.", "Du bist nicht mehr im Kampf.");
        put("combat_no_pearl", "No ender pearls while in combat!", "Im Kampf keine Enderperlen!");
        put("combat_no_elytra", "No elytra while in combat!", "Im Kampf keine Elytra!");
        put("combat_logged_broadcast", "{0} logged out during combat - counts as a death.", "{0} hat sich im Kampf ausgeloggt - zählt als Tod.");
        put("combat_logged_join", "You logged out during combat: your items were dropped and you were sent back to your spawn.",
                "Du hast dich im Kampf ausgeloggt: deine Items wurden fallen gelassen und du wurdest an deinen Spawn gebracht.");
        put("combat_tnt_dropped", "TNT minecarts dropped - not allowed in your hotbar during combat!", "TNT-Loren fallen gelassen - im Kampf nicht in der Hotbar erlaubt!");
        put("combat_tnt_blocked", "No TNT minecarts in your hotbar during combat!", "Im Kampf keine TNT-Loren in der Hotbar!");
        put("spear_banned", "Spears are banned on this server.", "Speere sind auf diesem Server verboten.");
        put("potion_banned", "Poison and Harming potions are banned on this server.", "Gift- und Schadenstränke sind auf diesem Server verboten.");
        // Trust
        put("trust_usage", "/trust <player> - weapon abilities can't hurt each other | /untrust <player>", "/trust <spieler> - Waffen-Fähigkeiten treffen euch gegenseitig nicht | /untrust <spieler>");
        put("trust_sent", "Trust request sent to {0}.", "Trust-Anfrage an {0} gesendet.");
        put("trust_request", "{0} wants to trust you - your weapon abilities won't hurt each other.", "{0} möchte dir vertrauen - eure Waffen-Fähigkeiten treffen euch gegenseitig nicht.");
        put("trust_accept_btn", "[Accept]", "[Annehmen]");
        put("trust_deny_btn", "[Deny]", "[Ablehnen]");
        put("trust_accepted", "You and {0} now trust each other.", "Du und {0} vertraut euch jetzt.");
        put("trust_denied", "{0} declined your trust request.", "{0} hat deine Trust-Anfrage abgelehnt.");
        put("trust_denied_self", "Trust request declined.", "Trust-Anfrage abgelehnt.");
        put("trust_no_request", "No open trust request from {0}.", "Keine offene Trust-Anfrage von {0}.");
        put("trust_self", "You can't trust yourself.", "Du kannst dir nicht selbst vertrauen.");
        put("trust_already", "You already trust {0}.", "Du vertraust {0} bereits.");
        put("trust_offline", "{0} is not online.", "{0} ist nicht online.");
        put("trust_removed", "Trust with {0} removed.", "Trust mit {0} beendet.");
        put("trust_removed_other", "{0} removed your trust.", "{0} hat euren Trust beendet.");
        put("trust_not", "You don't trust {0}.", "Du vertraust {0} nicht.");
        put("trust_list", "You trust: {0}", "Du vertraust: {0}");
        put("trust_none", "You don't trust anyone yet.", "Du vertraust noch niemandem.");
        // Sprache
        put("lang_prompt", "Choose the language for weapon texts:", "Wähle die Sprache für Waffen-Texte:");
        put("lang_hover", "Click to choose", "Klicken zum Auswählen");
        put("lang_set", "Weapon texts are now in English. Change it anytime with /language.", "Waffen-Texte sind jetzt auf Deutsch. Ändern jederzeit mit /sprache.");
        put("lang_usage", "/language <en|de>", "/sprache <de|en>");
        // Befehle
        put("no_permission", "You don't have permission to do that.", "Dafür hast du keine Rechte.");
        put("player_not_found", "Player not found.", "Spieler nicht gefunden.");
        put("usage", "/a weapon give <weapon> [player] | list | where [weapon] | tracker <weapon> | pack [player] | resetcd [player]", "/a waffe give <waffe> [spieler] | list | wo [waffe] | tracker <waffe> | pack [spieler] | resetcd [spieler]");
        put("artifact_help", "/a weapon … | weapon where [weapon] | weapon tracker <weapon> | menu | item give <item> [player] [amount] | item list | altar … | cooldown on|off|show|status [player|all] | rules on|off | tracker [kills|deaths|time|reset|confirm] | achievement [reset] | structure rotate <id> <degrees> | load", "/a waffe … | waffe wo [waffe] | waffe tracker <waffe> | menu | item give <item> [spieler] [anzahl] | item list | altar … | cooldown an|aus|show|status [spieler|all] | rules an|aus | tracker [kills|tode|zeit|reset|confirm] | achievement [reset] | struktur rotate <id> <grad> | load");
        put("master_free", "Nobody has \"Master of the Artifacts\" yet.", "\"Master of the Artifacts\" hat noch niemand.");
        put("master_taken", "\"Master of the Artifacts\" belongs to {0} (since {1}).", "\"Master of the Artifacts\" gehört {0} (seit {1}).");
        put("master_reset", "\"Master of the Artifacts\" was reset and can be earned once again.", "\"Master of the Artifacts\" wurde zurückgesetzt und kann wieder einmal geholt werden.");
        put("master_error", "The achievement is not available, see the server console.", "Das Achievement ist gerade nicht verfügbar, siehe Server-Konsole.");
        put("tracker_usage", "/a tracker [kills|deaths|time] | /a tracker reset [all] | /a tracker confirm", "/a tracker [kills|tode|zeit] | /a tracker reset [alles] | /a tracker confirm");
        put("tracker_reset_ask", "This resets the PLAYTIME of ALL players in the tracker. Type /a tracker confirm within 60 seconds to do it.", "Das setzt die SPIELZEIT ALLER Spieler im Tracker zurück. Zum endgültigen Zurücksetzen innerhalb von 60 Sekunden /a tracker confirm eingeben.");
        put("tracker_reset_ask_all", "This resets PLAYTIME, KILLS AND DEATHS of ALL players in the tracker. Type /a tracker confirm within 60 seconds to do it.", "Das setzt SPIELZEIT, KILLS UND TODE ALLER Spieler im Tracker zurück. Zum endgültigen Zurücksetzen innerhalb von 60 Sekunden /a tracker confirm eingeben.");
        put("tracker_reset_none", "Nothing to confirm. Type /a tracker reset first (valid for 60 seconds).", "Es gibt nichts zu bestätigen. Zuerst /a tracker reset eingeben (gilt 60 Sekunden).");
        put("tracker_reset_done", "Playtime of {0} players has been reset. The old values are in the file above.", "Spielzeit von {0} Spielern zurückgesetzt. Die alten Werte stehen in der eben gespeicherten Datei.");
        put("tracker_reset_done_all", "Playtime, kills and deaths of {0} players have been reset. The old values are in the file above.", "Spielzeit, Kills und Tode von {0} Spielern zurückgesetzt. Die alten Werte stehen in der eben gespeicherten Datei.");
        put("tracker_since_time", "Playtime counted since the reset on {0}", "Spielzeit gezählt seit dem Reset am {0}");
        put("tracker_since_kills", "Kills and deaths counted since the reset on {0}", "Kills und Tode gezählt seit dem Reset am {0}");
        put("tracker_running", "The player list is already being created.", "Die Spielerliste wird gerade schon erstellt.");
        put("tracker_done", "Player list with {0} players saved: {1}", "Spielerliste mit {0} Spielern gespeichert: {1}");
        put("tracker_failed", "Could not save the player list: {0}", "Spielerliste konnte nicht gespeichert werden: {0}");
        put("tracker_title", "ArtifactSMP player tracker - {0} - {1} players", "ArtifactSMP Spieler-Tracker - {0} - {1} Spieler");
        put("tracker_columns", "Player|Kills|Deaths|Playtime", "Spieler|Kills|Tode|Spielzeit");
        put("rules_on", "Server rules are ON again: bans, crystal and golden apple limit, mace rules and combat mode apply.", "Server-Regeln sind wieder AN: Bans, Kristall- und Gapple-Limit, Streitkolben-Regeln und Kampfmodus gelten.");
        put("rules_off", "Server rules are OFF: no bans, no crystal or golden apple limit, no mace rules, no combat mode.", "Server-Regeln sind AUS: keine Bans, kein Kristall- oder Gapple-Limit, keine Streitkolben-Regeln, kein Kampfmodus.");
        put("rules_status_on", "Server rules: ON (/a rules off to disable)", "Server-Regeln: AN (/a rules aus zum Abschalten)");
        put("rules_status_off", "Server rules: OFF (/a rules on to enable)", "Server-Regeln: AUS (/a rules an zum Einschalten)");
        put("cd_usage", "/a cooldown off [player|all] = no ability cooldowns | on [player|all] = normal again | show [player] = boss bars | status", "/a cooldown aus [spieler|all] = keine Abklingzeiten | an [spieler|all] = wieder normal | show [spieler] = Bossbars | status");
        put("gui_hint_title", "Tip:", "Tipp:");
        put("gui_hint", "Please don't play on GUI Scale 4 - use 3 or lower (Options > Video Settings > GUI Scale), otherwise weapon tooltips get cut off.",
                "Spiel bitte nicht auf GUI-Skalierung 4, sondern auf 3 oder kleiner (Optionen > Grafikeinstellungen > GUI-Größe), sonst werden die Waffen-Tooltips abgeschnitten.");
        put("debug_on", "Debug logs ON - resource pack details are written to the server console.", "Debug-Logs AN - Resourcepack-Details stehen jetzt in der Server-Konsole.");
        put("debug_off", "Debug logs OFF.", "Debug-Logs AUS.");
        put("cd_bars_on", "Cooldown boss bars ON for {0} (same command turns them off).", "Cooldown-Bossbars für {0} an (gleicher Befehl schaltet sie aus).");
        put("cd_bars_off", "Cooldown boss bars OFF for {0}.", "Cooldown-Bossbars für {0} aus.");
        put("cd_off_all", "Ability cooldowns are now OFF for everyone.", "Abklingzeiten sind jetzt für ALLE aus.");
        put("cd_on_all", "Ability cooldowns are ON again for everyone (single players stay as set).", "Abklingzeiten sind wieder für alle an (einzeln eingestellte Spieler bleiben so).");
        put("cd_off_player", "Ability cooldowns are now OFF for {0}.", "Abklingzeiten sind jetzt für {0} aus.");
        put("cd_on_player", "Ability cooldowns are ON again for {0}.", "Abklingzeiten sind für {0} wieder an.");
        put("cd_status", "Cooldowns for everyone: {0} | Without cooldowns: {1}", "Abklingzeiten für alle: {0} | Ohne Abklingzeiten: {1}");
        put("item_usage", "/a item give <item> [player] [amount] | /a item list", "/a item give <item> [spieler] [anzahl] | /a item list");
        put("item_unknown", "Unknown item: {0}", "Unbekanntes Item: {0}");
        put("item_given", "Gave {0}x {1} to {2}.", "{0}x {1} an {2} gegeben.");
        put("recipes_title", "Recipes", "Rezepte");
        put("recipes_click", "Click: show recipe", "Klick: Rezept anzeigen");
        put("recipes_table", "Crafting Table", "Werkbank");
        put("recipes_back", "Back", "Zurück");
        put("cooldowns_reset", "Cooldowns of {0} reset.", "Abklingzeiten von {0} zurückgesetzt.");
        put("which_weapon", "Which weapon? /{0} list", "Welche Waffe? /{0} list");
        put("unknown_weapon", "Unknown weapon: {0}", "Unbekannte Waffe: {0}");
        put("given", "{0} given to {1}.", "{0} an {1} gegeben.");
        put("weapons", "Weapons:", "Waffen:");
        put("pack_sent", "Resource pack sent.", "Resourcepack gesendet.");
        put("pack_not_ready", "Resource pack is not set up (config.yml).", "Resourcepack ist nicht eingerichtet (config.yml).");
        put("pack_failed", "The weapon resource pack could not be loaded. Please contact an admin.", "Das Waffen-Resourcepack konnte nicht geladen werden. Melde dich bei einem Admin.");
        put("reloaded", "ArtifactSMP reloaded:", "ArtifactSMP neu geladen:");
        put("config_error", " - config.yml has a typo in line {0}. The file was not changed and the previous settings stay active. Fix it and run /a load again.",
                " - config.yml hat in Zeile {0} einen Tippfehler. Die Datei wurde nicht verändert, die bisherigen Werte gelten weiter. Bitte beheben und noch einmal /a load eingeben.");
        put("reloaded_configs", " - config.yml + {0} weapon configs", " - config.yml + {0} Waffen-Configs");
        put("reloaded_items", " - {0} weapons in inventories updated", " - {0} Waffen in Inventaren aktualisiert");
        put("reloaded_pack", " - Resource pack: {0}", " - Resourcepack: {0}");
        put("reloaded_sent", " - new pack sent to {0} players", " - neues Pack an {0} Spieler gesendet");
        put("heat_bar", "🔥 Heat {0}/{1}", "🔥 Hitze {0}/{1}");
        put("overheated", "Overheated! Cooling down for {0}s", "Überhitzt! {0}s abkühlen");
        put("altar_recipe", "Recipe", "Rezept");
        put("altar_missing", "You are still missing ingredients (they must be in your inventory).", "Dir fehlen noch Zutaten (sie müssen im Inventar sein).");
        put("altar_hint", "Right-click with all ingredients in your inventory to forge it.", "Rechtsklick mit allen Zutaten im Inventar, um sie zu schmieden.");
        put("altar_ready", "You have everything - right-click (without sneaking) to forge it!", "Du hast alles - Rechtsklick (ohne Schleichen) zum Schmieden!");
        put("altar_claimed_prefix", "", "");
        put("altar_claimed_suffix", " has already been forged ({0}/{1}).", " wurde schon geschmiedet ({0}/{1}).");
        put("altar_busy", "The altar is busy right now.", "Der Altar ist gerade beschäftigt.");
        put("altar_forged", "You forged ", "Du hast geschmiedet: ");
        put("altar_broadcast", " has forged ", " hat geschmiedet: ");
        put("altar_label_use", "Right-click to forge · sneak: what you still need", "Rechtsklick zum Schmieden · Schleichen: was dir noch fehlt");
        put("altar_label_count", "Forged: {0}/{1}", "Geschmiedet: {0}/{1}");
        put("altar_label_claimed", "Already forged", "Bereits geschmiedet");
        put("altar_placed", "Altar placed: ", "Altar gesetzt: ");
        put("altar_removed", "Altar removed: ", "Altar entfernt: ");
        put("altar_none_near", "No altar found (nearest: within 6 blocks).", "Kein Altar gefunden (ohne Angabe: im Umkreis von 6 Blöcken).");
        put("altar_unknown", "Unknown weapon: {0}", "Unbekannte Waffe: {0}");
        put("altar_reset", "Forge counter reset.", "Schmiede-Zähler zurückgesetzt.");
        put("altar_list", "Altars: {0}", "Altäre: {0}");
        // Endkristalle
        put("crystal_cooldown", "End crystal: wait {0} s", "Endkristall: noch {0} s");
        put("crystal_bedrock", "End crystals can only be placed on bedrock", "Endkristalle gehen nur auf Grundgestein");
        put("gap_limit", "You can carry at most {0} enchanted golden apples", "Du kannst höchstens {0} OP-Goldäpfel tragen");
        put("crystal_limit", "You can carry at most {0} end crystals", "Du kannst höchstens {0} Endkristalle tragen");
        // Waffen-Ortung / Admin-Menue / Rezepte
        put("where_title", "Where are the weapons?", "Wo sind die Waffen?");
        put("apostle_usage", "/apostel <1-8> set <player> | /apostel <1-8> remove | /apostel list", "/apostel <1-8> set <spieler> | /apostel <1-8> remove | /apostel list");
        put("apostle_none", "There are no apostles yet.", "Es gibt noch keine Apostel.");
        put("apostle_unknown", "{0} was never on this server.", "{0} war noch nie auf dem Server.");
        put("apostle_taken", "{1} is already {0}. Free it first with /apostel {2} remove.", "{1} ist schon {0}. Mach den Platz erst frei: /apostel {2} remove");
        put("apostle_already", "{0} already is {1}.", "{0} ist schon {1}.");
        put("apostle_free", "Nobody is {0}.", "{0} ist niemand.");
        put("apostle_set", "{0} is now {1}.", "{0} ist jetzt {1}.");
        put("apostle_set_offline", "{0} will be {1} as soon as they join.", "{0} ist {1}, sobald er dem Server beitritt.");
        put("apostle_removed", "{0} is no longer {1}.", "{0} ist nicht mehr {1}.");
        put("apostle_you", "You are now {0}. Everyone sees this name, you are not in the tab list and you join and leave without a message.", "Du bist jetzt {0}. Alle sehen diesen Namen, du stehst nicht in der Tab-Liste und kommst und gehst ohne Nachricht.");
        put("apostle_you_removed", "You are no longer an apostle. Everyone sees your name {0} again.", "Du bist kein Apostel mehr. Alle sehen wieder deinen Namen {0}.");
        put("compass_usage", "/a weapon tracker <weapon>", "/a waffe tracker <waffe>");
        put("compass_given", "Hover over the compass to see dimension and coordinates. It points to: ", "Dimension und Koordinaten siehst du, wenn du mit der Maus über den Kompass gehst. Er zeigt auf: ");
        put("compass_have", "You already have a compass for this weapon. It is up to date now.", "Du hast schon einen Kompass für diese Waffe. Er ist jetzt aktualisiert.");
        put("compass_dimension", "Dimension:", "Dimension:");
        put("compass_coords", "Coordinates:", "Koordinaten:");
        put("compass_other_dimension", "You are in another dimension, the needle just spins.", "Du bist in einer anderen Dimension, die Nadel dreht sich nur.");
        put("where_click_tp", "Click to teleport there", "Klicken zum Hinteleportieren");
        put("admin_title", "ArtifactSMP - Weapons", "ArtifactSMP - Waffen");
        put("admin_forged", "Forged: {0}/{1}", "Geschmiedet: {0}/{1}");
        put("admin_where", "Where:", "Wo:");
        put("admin_altars", "Altars: {0}", "Altäre: {0}");
        put("admin_left", "Left-click: teleport to the weapon", "Linksklick: zur Waffe teleportieren");
        put("admin_right", "Right-click: teleport to the altar", "Rechtsklick: zum Altar teleportieren");
        put("admin_shift_right", "Shift + right-click (2x): reset forge counter", "Shift + Rechtsklick (2x): Schmiede-Zähler zurücksetzen");
        put("admin_confirm_reset", "Shift + right-click again within 5 s to reset the forge counter.", "Zum Zurücksetzen des Schmiede-Zählers innerhalb von 5 s nochmal Shift + Rechtsklick.");
        put("admin_no_location", "Location of this weapon is unknown.", "Der Ort dieser Waffe ist unbekannt.");
        put("admin_no_altar", "No altar placed for this weapon.", "Für diese Waffe steht kein Altar.");
        put("recipes_weapons", "Weapons - can they still be forged?", "Waffen - noch schmiedbar?");
        put("recipes_weapon_free", "Can still be forged ({0}/{1})", "Noch schmiedbar ({0}/{1})");
        put("recipes_weapon_taken", "Already forged", "Bereits geschmiedet");
        put("recipes_weapon_hint", "Find its altar - the recipe is shown there", "Finde den Altar - dort steht das Rezept");
        put("update_found", "New plugin version {0} found - switching without restart ...", "Neue Plugin-Version {0} gefunden - wird ohne Neustart geladen ...");
        put("update_done", "ArtifactSMP updated without restart: {0} -> {1}", "ArtifactSMP ohne Neustart aktualisiert: {0} -> {1}");
    }

    private Messages() {
    }

    private static void put(String key, String en, String de) {
        M.put(key, new String[]{en, de});
    }

    public static String t(Lang lang, String key, Object... args) {
        String[] v = M.get(key);
        String s = v == null ? key : v[lang == Lang.DE ? 1 : 0];
        for (int i = 0; i < args.length; i++) s = s.replace("{" + i + "}", String.valueOf(args[i]));
        return s;
    }
}
