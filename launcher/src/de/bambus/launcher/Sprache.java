package de.bambus.launcher;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Sprache des Launchers (Deutsch oder Englisch).
 * Der Launcher ist auf Deutsch geschrieben; bei Englisch übersetzt {@link ÜbersetzteGrafik}
 * jeden Text beim Zeichnen über diese Tabelle. Neue Texte: einfach hier ein Paar ergänzen.
 */
final class Sprache {

	static final String DE = "de", EN = "en";
	private static volatile String code = Locale.getDefault().getLanguage().equals("de") ? DE : EN;

	/** Ganze Texte (genau so). */
	private static final Map<String, String> GANZ = new HashMap<>();
	/** Teile von zusammengesetzten Texten (z. B. „Du hast Version “ + Nummer). Längste zuerst. */
	private static final List<String[]> TEILE = new ArrayList<>();
	private static final Map<String, String> GROSS = new HashMap<>();
	private static final Map<String, String> CACHE = new LinkedHashMap<String, String>(512, 0.75f, true) {
		@Override protected boolean removeEldestEntry(Map.Entry<String, String> e) { return size() > 3000; }
	};

	private Sprache() {}

	static String code() { return code; }

	static boolean englisch() { return EN.equals(code); }

	static void setze(String c) {
		code = EN.equals(c) ? EN : DE;
		synchronized (CACHE) { CACHE.clear(); }
		synchronized (RUHIG) { RUHIG.clear(); }
	}

	/** Übersetzt einen deutschen Text in die gewählte Sprache. */
	static String t(String s) {
		if (s == null || s.isEmpty() || !englisch()) return s;
		synchronized (CACHE) {
			String c = CACHE.get(s);
			if (c != null) return c;
		}
		String r = GANZ.get(s);
		if (r == null) r = GROSS.get(s);
		if (r == null) {
			String trim = s.trim();
			String g = GANZ.get(trim);
			if (g == null) g = GROSS.get(trim);
			if (g != null) r = s.replace(trim, g);
		}
		if (r == null) {
			r = s;
			for (String[] p : TEILE) if (r.contains(p[0])) r = r.replace(p[0], p[1]);
		}
		synchronized (CACHE) { CACHE.put(s, r); }
		return r;
	}

	/** Wörter mit fester Schreibweise, wenn {@link #ruhig} Großbuchstaben auflöst. */
	private static final Map<String, String> FEST = new HashMap<>();
	private static final Map<String, String> RUHIG = new HashMap<>();
	private static final java.util.Set<String> ENGLISCH_GROSS = new java.util.HashSet<>();

	static {
		for (String w : ("FPS FPS-Boost HUD HD RGB ID API CPS 3D PvP Hex-Code API-Schlüssel PvP-Texturpaket Azure-App-ID Client-ID "
				+ "Minecraft Bambus Fabric Microsoft Modrinth Blockbench CurseForge Discord Client Manager Schließen "
				+ "Minecraft-Version Minecraft-Versionen Minecraft-Name Minecraft-Launcher").split(" ")) {
			FEST.put(w.toUpperCase(Locale.ROOT), w);
		}
	}

	/** Deutsche Hauptwörter, die in den Texten nicht am Anfang stehen und groß bleiben. */
	private static final java.util.Set<String> HAUPTWOERTER = new java.util.HashSet<>(java.util.Arrays.asList(
			"BILD", "BLÄTTERN", "BONUS", "DESKTOP", "DETAILS", "FARBE", "FARBEN", "LOOK", "MODS", "ORDNUNG", "PROBLEM", "PROBLEME", "PROFIL", "PROFILS",
			"SPIEL", "SPRACHE", "STARTMENÜ", "TAGE", "VERSION", "ÄNDERN", "ÄNDERUNGEN"));

	/**
	 * Neues Design mit der Leiste oben: feste Texte in Großbuchstaben normal schreiben („MODS HINZUFÜGEN“ → „Mods hinzufügen“). Nur
	 * bekannte Oberflächen-Texte – Namen von Spielern, Profilen und Servern bleiben, wie sie sind.
	 */
	static String ruhig(String s) {
		if (!NeonUI.neu || Aufbau.MIT_LEISTE_LINKS || s == null || s.length() < 2 || !s.equals(s.toUpperCase(Locale.GERMAN))) return s;
		synchronized (RUHIG) {
			String r = RUHIG.get(s);
			if (r == null) {
				String kern = s.trim();
				boolean de = GANZ.containsKey(kern) || GROSS.containsKey(kern);
				RUHIG.put(s, r = de || ENGLISCH_GROSS.contains(kern) ? normal(s, de && !englisch()) : s);
			}
			return r;
		}
	}

	private static String normal(String s, boolean deutsch) {
		StringBuilder aus = new StringBuilder(s.length());
		boolean anfang = true;
		for (int i = 0; i < s.length(); ) {
			int j = i;
			while (j < s.length() && (Character.isLetterOrDigit(s.charAt(j)) || (s.charAt(j) == '-' || s.charAt(j) == '\'') && j > i)) j++;
			if (j == i) {   // Zeichen zwischen den Wörtern: nach „·“, „–“ und Ähnlichem beginnt ein neuer Text
				if ("·–:?!.".indexOf(s.charAt(i)) >= 0) anfang = true;
				aus.append(s.charAt(i++));
				continue;
			}
			String wort = s.substring(i, j), fest = FEST.get(wort);
			if (fest != null) aus.append(fest);
			else if (deutsch && wort.indexOf('-') > 0) for (String teil : wort.split("(?<=-)")) aus.append(gross(teil));
			else aus.append(anfang || deutsch && HAUPTWOERTER.contains(wort) ? gross(wort) : wort.toLowerCase(Locale.GERMAN));
			anfang = false;
			i = j;
		}
		return aus.toString();
	}

	private static String gross(String wort) {
		return wort.isEmpty() ? wort : wort.charAt(0) + wort.substring(1).toLowerCase(Locale.GERMAN);
	}

	private static void g(String de, String en) {
		GANZ.put(de, en);
		ENGLISCH_GROSS.add(en.toUpperCase(Locale.ENGLISH));
		GROSS.put(de.toUpperCase(Locale.GERMAN), en.toUpperCase(Locale.ENGLISH));
	}

	private static void teil(String de, String en) {
		TEILE.add(new String[]{de, en});
	}

	static {
		// ---------------------------------------------------------------- Navigation & Rahmen
		g("Launcher im neuen Look: Leiste oben, großes Startbild und deine Profile als Kacheln", "New launcher look: top bar, big home picture and your profiles as tiles");
		g("Style Manager: 9 fertige Styles oder eigene aus Hintergrund, Farbe, Play-Button und Ecken speichern", "Style Manager: 9 ready-made styles, or save your own from background, colour, play button and corners");
		// überall gleich geschrieben – hier nur, damit das neue Design sie normal schreibt (siehe ruhig)
		g("DEUTSCH", "DEUTSCH"); g("ENGLISH", "ENGLISH"); g("SYNTHWAVE", "SYNTHWAVE"); g("AURORA", "AURORA"); g("OFFLINE", "OFFLINE"); g("CLIENT", "CLIENT");
		g("MODRINTH", "MODRINTH"); g("CURSEFORGE", "CURSEFORGE"); g("VORSCHAU", "PREVIEW"); g("aktives", "active");
		// Leiste oben, Startseite, Style Manager, Einstellungen
		g("STYLE MANAGER", "STYLE MANAGER"); g("Style Manager", "Style Manager"); g("STYLES", "STYLES"); g("PLAY-BUTTON", "PLAY BUTTON");
		g("ECKEN", "CORNERS"); g("RUND", "ROUND"); g("KANTIG", "SHARP"); g("GLAS", "GLASS"); g("GEFÜLLT", "SOLID"); g("VERLAUF", "GRADIENT");
		g("FARBE", "COLOUR"); g("Aktuellen speichern", "Save current"); g("Wie soll dein Style heißen?", "What should your style be called?");
		g("Style speichern", "Save style"); g("Mein Style", "My style"); g("Style löschen", "Delete style"); g("löschen?", "– delete?");
		g("Das andere Design wird beim nächsten Start des Launchers übernommen.", "The other design is applied the next time the launcher starts.");
		g("Fertigen Style wählen oder selbst bauen – Hintergrund und Farbe gelten auch im Spiel.", "Pick a ready-made style or build your own – background and colour also apply in game.");
		g("Ozean", "Ocean"); g("Regenbogen", "Rainbow"); g("ANZEIGE", "DISPLAY"); g("AUSSEHEN", "LOOK"); g("UPDATES", "UPDATES");
		g("Sprache", "Language"); g("Schriftgröße", "Text size"); g("Bambus-Symbol anlegen", "Create a Bambus icon");
		g("MINECRAFT-ORDNER MITBENUTZEN", "ALSO USE THE MINECRAFT FOLDER"); g("Texturepacks", "Resource packs"); g("Shaderpacks", "Shader packs"); g("Welten", "Worlds");
		g("Zeigt im Spiel zusätzlich, was in deinem normalen Minecraft-Ordner liegt. Aus = nur der Bambus-Ordner.", "Also shows what is in your normal Minecraft folder in game. Off = only the Bambus folder.");
		g("Aus dem Ordner „resourcepacks“", "From the “resourcepacks” folder"); g("Aus „shaderpacks“, für Iris", "From “shaderpacks”, for Iris"); g("Aus „saves“ – keine Kopien", "From “saves” – not copies");
		g("Leiste oben oder links, Styles, Hintergrund, Farben und Design", "Bar at the top or on the left, styles, background, colours and design");
		g("Alle Profile", "All profiles"); g("Mods und Version dieses Profils einstellen", "Set up this profile's mods and version");
		g("Rang", "Rank"); g("Einstellungen", "Settings"); g("Helfer", "Helper"); g("Neuigkeiten", "News");
		g("Mit Microsoft anmelden", "Sign in with Microsoft"); g("Profile", "Profiles");
		g("START", "HOME"); g("MODULE", "MODULES"); g("KOSMETIK", "COSMETICS"); g("MOD-MENÜ", "MOD MENU"); g("Goldhalm", "Golden Stalk"); g("Eiskristall", "Ice Crystal"); g("Lichtkristall", "Light Crystal");
		g("Kometen", "Comets"); g("Drachenatem", "Dragon Breath"); g("Bronze", "Bronze"); g("Silber", "Silver"); g("Platin", "Platinum"); g("Diamant", "Diamond"); g("Meister", "Master"); g("Legende", "Legend");
		g("HERAUSFORDERUNGEN  –  IM SPIEL", "CHALLENGES  –  IN GAME");
		g("Sieger", "Winner"); g("Gewinne eine Runde, z. B. Bedwars", "Win a round, e.g. Bedwars");
		g("Leiter-MLG", "Ladder MLG"); g("Fang einen Sturz ab 8 Blöcken mit einer Leiter ab", "Catch a fall of 8+ blocks with a ladder");
		g("Wasser-MLG", "Water MLG"); g("Fang einen Sturz ab 8 Blöcken mit Wasser ab", "Catch a fall of 8+ blocks with water");
		g("Jäger", "Hunter"); g("Besiege 5 Spieler", "Defeat 5 players");
		g("Combo-Meister", "Combo master"); g("Lande eine 5er-Combo", "Land a 5 hit combo");
		g("Harter Aufprall", "Hard landing"); g("Überlebe einen Sturz aus 20 Blöcken", "Survive a 20 block fall");
		g("Tiefgräber", "Deep digger"); g("Grab hinunter bis Höhe Y −58", "Dig down to Y −58");
		g("Höllentor", "Hell gate"); g("Betritt den Nether", "Enter the Nether");
		g("Dauerläufer", "Long runner"); g("Sprinte 1000 Blöcke weit", "Sprint 1000 blocks");
		g("Himmelsstürmer", "Sky diver"); g("Flieg 500 Blöcke mit der Elytra", "Fly 500 blocks with elytra");
		g("Drachentöter", "Dragon slayer"); g("Den Enderdrachen besiegt", "Defeated the Ender Dragon");
		g("Quests, Blätter und Ränge (Bronze bis Legende): Punkte sammeln und Kosmetik freischalten – kostenlos", "Quests, leaves and ranks (Bronze to Legend): collect points and unlock cosmetics – free");
		g("Drei Herausforderungen am Tag im Spiel: Runde gewinnen, Leiter-MLG, Combo, Sprint und mehr", "Three in-game challenges a day: win a round, ladder MLG, combo, sprint and more");
		g("QUESTS auch im Spiel: Rechts-Shift → QUESTS", "QUESTS in game too: right Shift → QUESTS");
		g("Drei neue Umhänge und zwei neue Partikel im Quest-Shop", "Three new capes and two new particles in the quest shop"); g("QUESTS", "QUESTS"); g("Blätter", "Leaves"); g("BLÄTTER", "LEAVES");
		g("Sammle Blätter und schalte Kosmetik frei. Kostet nie Geld.", "Collect leaves and unlock cosmetics. Never costs money.");
		g("TÄGLICHER BONUS", "DAILY BONUS"); g("Heute abgeholt:", "Collected today:"); g("HEUTE", "TODAY"); g("ERFOLGE", "ACHIEVEMENTS");
		g("SHOP  –  NUR MIT BLÄTTERN", "SHOP  –  LEAVES ONLY"); g("✓ GESCHAFFT", "✓ DONE"); g("✓ FREIGESCHALTET", "✓ UNLOCKED"); g("HOLEN →", "GET →");
		g("Shop", "Shop"); g("für", "for"); g("Blätter freischalten?", "leaves – unlock it?"); g("Dafür fehlen dir noch", "You still need");
		g("Blätter.", "leaves."); g("ist freigeschaltet – du findest es in der GARDEROBE.", "is unlocked – you'll find it in the WARDROBE.");
		g("Das gibt es im Quest-Shop für", "You can get this in the quest shop for"); g("Noch gesperrt", "Still locked");
		g("Bambus Client", "Bambus Client"); g("Bambus Launcher", "Bambus Launcher"); g("Ordner", "Folder");
		g("Update", "Update"); g("Verknüpfung", "Shortcut");
		g("SICHERUNG", "BACKUP");
		g("ALLES EXPORTIEREN", "EXPORT EVERYTHING");
		g("SICHERUNG EINSPIELEN", "RESTORE BACKUP");
		g("DRIN", "INCLUDED");
		g("NICHT DRIN", "NOT INCLUDED");
		g("Alles in eine Datei packen und auf einem anderen PC wieder einspielen.", "Pack everything into one file and restore it on another PC.");
		g("Einstellungen, Module und HUD-Anordnung", "Settings, modules and HUD layout");
		g("Blätter, Rang, Quests und Serie", "Leaves, rank, quests and streak");
		g("Freigeschaltete und selbst gemachte Kosmetik", "Unlocked and self-made cosmetics");
		g("Mod-Profile, Server-Liste und Einstellungs-Profile", "Mod profiles, server list and settings profiles");
		g("Tastenbelegung, Farben, Schriftgröße, Hintergrundbild", "Key bindings, colours, text size, background image");
		g("Welten, Screenshots, Mods (lädt der Launcher neu), Microsoft-Konto", "Worlds, screenshots, mods (the launcher downloads them again), Microsoft account");
		g("So geht's: hier exportieren, Datei auf den anderen PC bringen (USB-Stick, Signal, Mail), dort einspielen.", "How it works: export here, bring the file to the other PC (USB stick, Signal, mail), restore it there.");
		g("Sicherung speichern", "Save backup");
		g("Sicherung auswählen", "Choose backup");
		g("Sicherung einspielen", "Restore backup");
		g("Sicherung vom", "Backup from");
		g("Module mit HUD-Anordnung", "modules with HUD layout");
		g("Dateien", "files");
		g("Das ersetzt Einstellungen, Kosmetik und Blätter auf diesem PC.", "This replaces settings, cosmetics and leaves on this PC.");
		g("Der jetzige Stand wird vorher automatisch gesichert.", "The current state is backed up automatically first.");
		g("Jetzt einspielen?", "Restore now?");
		g("Eingespielt. Der Launcher startet jetzt neu.", "Restored. The launcher restarts now.");
		g("Dein alter Stand liegt hier:", "Your previous state is here:");
		g("Das ist keine Bambus-Sicherung.", "This is not a Bambus backup.");
		g("Eingespielt – bitte den Launcher einmal schließen und neu öffnen.", "Restored – please close and reopen the launcher once.");
		g("Diese Einstellungen (HUD, Module, Ressourcenpakete) lädt Bambus automatisch, wenn du den Server betrittst.", "Bambus loads these settings (HUD, modules, resource packs) automatically when you join the server.");
		g("Mit diesen Mods startet ▶ Minecraft für diesen Server.", "▶ starts Minecraft with these mods for this server.");
		g("Minecraft mit den Mods für diesen Server starten", "Start Minecraft with the mods for this server");
		g("Noch keine Profile gespeichert – im Spiel: Mod-Menü → MEHR → PROFILE → SPEICHERN.", "No profiles saved yet – in game: mod menu → MORE → PROFILES → SAVE.");
		g("Emote-Rad", "Emote wheel");
		g("Wegpunkt setzen", "Set waypoint");
		g("Wegpunkte im Spiel: N setzt einen, Mod-Menü → Module → Wegpunkte ⋮ verwaltet sie, der Kompass zeigt die Entfernung", "Waypoints in game: N sets one, mod menu → Modules → Waypoints ⋮ manages them, the compass shows the distance");
		g("Inventar sortieren: Knopf ⇅ neben Inventar, Truhe und Shulkerkiste – nach Art, Name oder Menge", "Sort inventory: ⇅ button next to inventory, chest and shulker box – by type, name or amount");
		g("Server-Profile: jedem Server ein Einstellungs-Profil und ein Mod-Profil zuordnen, ▶ startet direkt", "Server profiles: give each server a settings profile and a mod profile, ▶ starts right away");
		g("Sicherung: alles in eine Datei packen und auf einem anderen PC wieder einspielen", "Backup: pack everything into one file and restore it on another PC");
		g("Blätter färben sich nach der Jahreszeit – gelbgrün, grün, golden, verschneit", "Leaves change colour with the season – lime, green, golden, snowy");
		g("MEIN SPIEL", "MY GAME");
		g("BILDER", "PICTURES");
		g("SPIELZEIT", "PLAYTIME");
		g("TASTEN", "KEYS");
		g("PROBLEME", "PROBLEMS");
		g("ORDNER ÖFFNEN", "OPEN FOLDER");
		// Autofix und Versionswahl der Mods
		g("MODS PRÜFEN", "CHECK MODS"); g("PRÜFE …", "CHECKING …"); g("AUTOFIX", "AUTOFIX");
		g("AUTOMATISCH BEHEBEN", "FIX AUTOMATICALLY"); g("TROTZDEM STARTEN", "START ANYWAY"); g("SCHLIESSEN", "CLOSE"); g("STARTEN", "START");
		g("ALLES IN ORDNUNG", "ALL GOOD"); g("AUTOFIX FERTIG", "AUTOFIX DONE"); g("1 PROBLEM MIT DEN MODS", "1 PROBLEM WITH THE MODS");
		teil("“ ist beim Start abgestürzt", "“ crashed on startup"); teil(" PROBLEME MIT DEN MODS", " PROBLEMS WITH THE MODS");
		g("Keine Probleme gefunden – alle Mods passen zusammen und zur Minecraft-Version.", "No problems found – all mods work together and fit the Minecraft version.");
		g("Alles behoben – die Mods passen jetzt zusammen.", "All fixed – the mods work together now.");
		g("So würde Minecraft nicht starten. Der Autofix kann das meiste selbst lösen.", "Minecraft would not start like this. The autofix can solve most of it.");
		g("Der Autofix kann das meiste selbst lösen.", "The autofix can solve most of it.");
		g("Start abgebrochen – Mods unter PROFILE anpassen.", "Start cancelled – adjust the mods under PROFILES.");
		g("Mods werden geprüft …", "Checking mods …"); g("Mods werden neu eingerichtet …", "Setting up mods again …");
		g("VERSION WÄHLEN", "CHOOSE VERSION"); g("ALLE MINECRAFT-VERSIONEN", "ALL MINECRAFT VERSIONS"); g("Automatisch", "Automatic");
		g("STABIL", "STABLE"); g("Versionen werden geladen …", "Loading versions …");
		g("Auch Versionen für andere Minecraft-Versionen zeigen", "Also show versions for other Minecraft versions");
		g("Profil aktivieren, Mods einrichten und auf Probleme prüfen (Autofix)", "Activate profile, set up mods and check for problems (autofix)");
		teil("Immer die neueste Version für Minecraft ", "Always the newest version for Minecraft ");
		teil("Profil spielt Minecraft ", "Profile plays Minecraft "); teil(" (empfohlen)", " (recommended)");
		teil(" ist doppelt da", " is installed twice"); teil(" vertragen sich nicht", " don't work together");
		teil(" braucht eine andere Version von ", " needs another version of "); teil(" hat die falsche Version", " has the wrong version");
		teil(" abgeschaltet", " turned off"); teil(" zum Profil hinzugefügt", " added to the profile");
		teil("Verlangt: ", "Required: "); teil(" · installiert ist ", " · installed is "); teil("Von Hand: ", "Manually: ");
		teil("Modrinth nicht erreichbar", "Modrinth not reachable");
		g("Die Mods passen jetzt zusammen. Gelb: abgeschaltet, unter PROFILE wieder einschaltbar.", "The mods work together now. Yellow: turned off (see PROFILES).");
		g("Das ließ sich nicht automatisch lösen – bitte unter PROFILE anpassen.", "This could not be fixed automatically – please adjust it under PROFILES.");
		g("Die Datei lässt sich nicht öffnen, z. B. nach einem abgebrochenen Download.", "The file can't be opened, e.g. after an interrupted download.");
		g("Datei neu laden", "Download the file again"); g("Datei abschalten", "Turn the file off");
		teil("“ ist beschädigt", "” is damaged"); teil(" (Datei beschädigt)", " (file damaged)"); teil("“ neu geladen", "” downloaded again");
		teil("Überzählige Datei ", "Extra file "); teil("“ läuft nicht mit ", "” doesn't run with "); teil("“ passt nicht zur Fabric API", "” doesn't fit the Fabric API");
		teil(" · eingerichtet: ", " · set up: "); teil(" – so startet Minecraft nicht.", " – Minecraft won't start like this.");
		teil("Version laden, die mit ", "Download a version that runs with "); teil(" läuft (sonst abschalten)", " (otherwise turn it off)");
		teil(" (läuft mit ", " (runs with "); teil(" (verträgt sich mit ", " (works with "); teil(" (verträgt sich nicht mit ", " (doesn't work with ");
		teil("“ bei Modrinth suchen und zum Profil hinzufügen (sonst ", "” – search on Modrinth and add to the profile (otherwise ");
		teil("“ ist nicht im Mods-Ordner – ohne sie startet Minecraft nicht.", "” is not in the mods folder – Minecraft won't start without it.");
		teil("“ wieder angeschaltet", "” turned back on"); teil("“ läuft sie nicht)", "” it doesn't run)"); teil(" (ohne „", " (without „");
		teil(" (keine Version für ", " (no version for "); teil(" gefunden)", " found)");
		g("Einer Mod fehlt eine Bibliothek", "A mod is missing a library"); teil("“ fehlt eine Bibliothek", "” is missing a library");
		teil("“ braucht eine andere Mod, hat das aber nicht angegeben. Gefehlt hat: ", "” needs another mod but doesn't say so. Missing: ");
		g("Oben „MODS PRÜFEN“ drücken: Der Launcher sucht die fehlende Mod und installiert sie.", "Press “CHECK MODS” above: the launcher finds the missing mod and installs it.");
		teil("Sie braucht noch eine andere Mod, gibt das aber nicht an. Beim Start fehlte: ", "It needs another mod but doesn't say so. Missing at startup: ");
		teil("Bibliothek bei Modrinth suchen und hinzufügen (sonst „", "Find the library on Modrinth and add it (otherwise turn off “"); teil("“ abschalten)", "”)");
		teil("“ zum Profil hinzugefügt – die fehlte „", "” added to the profile – it was missing for “");
		teil(" (fehlende Bibliothek nicht gefunden)", " (missing library not found)");
		g("Die Fabric API fehlt", "The Fabric API is missing"); g("Fabric API neu laden", "Download the Fabric API again"); g("Fabric API geladen", "Fabric API downloaded");
		teil("Ohne sie starten „", "Without it, “"); teil("“ und viele andere Mods nicht.", "” and many other mods won't start.");
		g("⟳ NEU LADEN", "⟳ RELOAD");
		g("BERICHT ANSEHEN", "SHOW REPORT");
		g("HEUTE", "TODAY");
		g("LETZTE 7 TAGE", "LAST 7 DAYS");
		g("INSGESAMT", "IN TOTAL");
		g("LETZTE 14 TAGE", "LAST 14 DAYS");
		g("WAS HILFT", "WHAT HELPS");
		g("BAMBUS", "BAMBUS");
		g("MINECRAFT", "MINECRAFT");
		g("Deine Screenshots aus dem Spiel – anklicken zum Vergrößern.", "Your screenshots from the game – click to enlarge.");
		g("Wie lange du gespielt hast. Zählt nur, während Bambus läuft.", "How long you have played. Only counts while Bambus is running.");
		g("Tastenbelegung ändern, ohne erst ins Spiel zu gehen.", "Change your keys without going into the game first.");
		g("Wenn Minecraft abgestürzt ist, steht hier im Klartext, woran es lag.", "If Minecraft crashed, this says in plain words what went wrong.");
		g("Noch keine Bilder. Im Spiel macht F2 einen Screenshot.", "No pictures yet. Press F2 in the game to take a screenshot.");
		g("Das Bild liegt hier:", "The picture is here:");
		g("Bild", "Picture");
		g("Gezählt wird nur die Zeit mit Bambus im Spiel. Alle 10 Minuten gibt es dafür Blätter.", "Only time played with Bambus counts. Every 10 minutes it pays leaves.");
		g("Minecraft sollte dabei geschlossen sein, sonst überschreibt es die Datei beim Beenden.", "Minecraft should be closed, otherwise it overwrites the file when it quits.");
		g("Drück jetzt die neue Taste (Esc bricht ab).", "Press the new key now (Esc cancels).");
		g("Gespeichert. Minecraft übernimmt es beim nächsten Start.", "Saved. Minecraft will use it next time it starts.");
		g("Taste gelöscht – die Aktion hat jetzt keine Taste.", "Key cleared – this action has no key now.");
		g("Konnte options.txt nicht schreiben. Ist Minecraft noch offen?", "Could not write options.txt. Is Minecraft still open?");
		g("Diese Taste kann ich nicht übernehmen – probier eine andere.", "I cannot use that key – please try another one.");
		g("Abgebrochen.", "Cancelled.");
		g("Alles gut – kein Fehler gefunden.", "All good – no error found.");
		g("Startet Minecraft nicht oder stürzt es ab, steht hier hinterher, woran es lag.", "If Minecraft won't start or crashes, this page will say what went wrong.");
		g("Mit MODS PRÜFEN gehst du alle Mods durch und lässt Unpassendes beheben.", "CHECK MODS goes through all mods and fixes what doesn't fit.");
		g("MOD ABSCHALTEN", "DISABLE MOD");
		g("Diese Mod habe ich im Mods-Ordner nicht gefunden – bitte unter MODS nachsehen.", "I couldn't find this mod in the mods folder – please look under MODS.");
		g("Bambus-Menü", "Bambus menu");
		g("Zoom", "Zoom");
		g("Freelook (umschauen)", "Freelook");
		g("HUD an/aus", "Toggle HUD");
		g("Koordinaten kopieren", "Copy coordinates");
		g("Musik: Pause / Weiter", "Music: play / pause");
		g("Musik: nächstes Lied", "Music: next song");
		g("Musik: vorheriges Lied", "Music: previous song");
		g("Vorwärts", "Forward");
		g("Nach links", "Left");
		g("Rückwärts", "Back");
		g("Nach rechts", "Right");
		g("Springen", "Jump");
		g("Schleichen", "Sneak");
		g("Sprinten", "Sprint");
		g("Inventar", "Inventory");
		g("Chat", "Chat");
		g("Spielerliste", "Player list");
		g("Perspektive wechseln", "Change perspective");
		g("Screenshot", "Screenshot");
		g("Leertaste", "Space");
		g("Shift links", "Left shift");
		g("Shift rechts", "Right shift");
		g("Strg links", "Left control");
		g("Strg rechts", "Right control");
		g("Alt links", "Left alt");
		g("Alt rechts", "Right alt");
		g("Rücktaste", "Backspace");
		g("Entf", "Delete");
		g("Einfg", "Insert");
		g("Pos1", "Home");
		g("Ende", "End");
		g("Bild hoch", "Page up");
		g("Bild runter", "Page down");
		g("Pfeil hoch", "Arrow up");
		g("Pfeil runter", "Arrow down");
		g("Pfeil links", "Arrow left");
		g("Pfeil rechts", "Arrow right");
		g("Feststell", "Caps lock");
		g("Maus links", "Mouse left");
		g("Maus rechts", "Mouse right");
		g("Maus Mitte", "Mouse middle");
		g("Der Arbeitsspeicher war voll", "Out of memory");
		g("Minecraft hat mehr Speicher gebraucht, als ihm zugeteilt war.", "Minecraft needed more memory than it was given.");
		g("Unter EINSTELLUNGEN mehr Arbeitsspeicher wählen (aber nie mehr als die Hälfte vom RAM deines Computers). Helfen auch weniger Mods und eine kleinere Sichtweite.", "Pick more memory under SETTINGS (but never more than half your computer's RAM). Fewer mods and a smaller render distance help too.");
		g("Die Festplatte ist voll", "The disk is full");
		g("Auf dem Computer war kein Platz mehr, um Dateien zu schreiben.", "There was no room left on the computer to write files.");
		g("Platz schaffen und noch einmal starten.", "Free up some space and start again.");
		g("Eine Mod passt nicht zur Minecraft-Version", "A mod does not fit the Minecraft version");
		g("Mindestens eine Mod im Profil ist für eine andere Minecraft-Version gebaut.", "At least one mod in the profile was built for a different Minecraft version.");
		g("Unter PROFILE schauen, welche Version das Profil spielt, und die Mods passend dazu wählen. Der Bericht nennt die Mod meist beim Namen.", "Check under PROFILES which version the profile plays and pick matching mods. The report usually names the mod.");
		g("Eine Mod braucht etwas anderes", "A mod needs something else");
		g("Eine Mod verlangt eine bestimmte Version von Fabric, der Fabric API oder einer anderen Mod.", "A mod asks for a certain version of Fabric, the Fabric API or another mod.");
		g("Die verlangte Mod ergänzen oder die Mod entfernen, die sie braucht.", "Add the mod it asks for, or remove the mod that needs it.");
		g("Java ist zu alt", "Java is too old");
		g("Minecraft braucht ein neueres Java, als auf dem Computer installiert ist.", "Minecraft needs a newer Java than the one installed.");
		g("Minecraft einmal über den offiziellen Launcher starten – er bringt das passende Java mit.", "Start Minecraft once through the official launcher – it brings the right Java with it.");
		g("Zwei Mods vertragen sich nicht", "Two mods clash");
		g("Zwei Mods wollten dieselbe Stelle im Spiel verändern.", "Two mods tried to change the same part of the game.");
		g("Die zuletzt hinzugefügte Mod entfernen und noch einmal starten. So findet man die Störenfried-Mod Stück für Stück.", "Remove the mod you added last and start again. That way you find the troublemaker step by step.");
		g("Die Grafikkarte macht Ärger", "The graphics card is making trouble");
		g("Minecraft konnte kein Fenster zum Zeichnen bekommen.", "Minecraft could not get a window to draw in.");
		g("Grafiktreiber aktualisieren und den Computer neu starten.", "Update the graphics driver and restart the computer.");
		g("Es ging kein Fenster auf", "No window opened");
		g("Das Spiel konnte sein Fenster nicht öffnen – meist liegt es am Grafiktreiber.", "The game could not open its window – usually it is the graphics driver.");
		g("Eine Mod ist beim Start gestolpert", "A mod stumbled at startup");
		g("Eine Mod hat sich beim Hochfahren verabschiedet.", "A mod gave up while starting.");
		g("Der Bericht nennt die Mod. Sie unter PROFILE abschalten und schauen, ob es dann läuft.", "The report names the mod. Switch it off under PROFILES and see whether it runs then.");
		g("Im Spiel ist etwas schiefgelaufen", "Something went wrong in the game");
		g("Eine Stelle im Spiel oder in einer Mod hat etwas erwartet, das nicht da war.", "A part of the game or of a mod expected something that was not there.");
		g("Meist hilft es, die zuletzt hinzugefügte Mod zu entfernen. Hilft das nicht, schick den Bericht weiter.", "Usually removing the mod you added last helps. If not, pass the report on.");
		g("Unbekannter Fehler", "Unknown error");
		g("Diesen Fehler kenne ich noch nicht.", "I do not know this error yet.");
		g("Öffne den Bericht und schick die ersten 20 Zeilen weiter – daraus lässt sich fast immer erkennen, woran es lag.", "Open the report and pass on the first 20 lines – they almost always show what went wrong.");
		g("Bambus wird geladen …", "Loading Bambus …");
		g("Einstellungen werden geladen …", "Loading settings …");
		g("Oberfläche wird aufgebaut …", "Building the interface …");
		g("Seiten werden vorbereitet …", "Preparing the pages …");
		g("Letzte Handgriffe …", "Finishing up …");
		g("Fertig", "Done");
		g("SCHRIFTGRÖSSE", "TEXT SIZE");
		g("Hauptfarbe", "Main colour");
		g("Akzentfarbe", "Accent colour");
		g("Zweite Akzentfarbe", "Second accent colour");
		g("Eigene Farben mischen", "Mix your own colours");
		g("Die Farben gelten auch im Spiel.", "The colours apply in the game too.");
		g("Live-Status, ★ heftet oben an, Ziehen am linken Rand ändert die Reihenfolge.", "Live status, ★ pins to the top, drag the left edge to reorder.");
		g("Mehrere Bereiche rund ums Spielen: Bilder, Spielzeit, Tasten und Hilfe bei Abstürzen", "Everything around playing: pictures, playtime, keys and crash help");
		g("Minecraft-Version", "Minecraft version"); g("Minecraft-Version:", "Minecraft version:");
		g("(mit Bambus Client)", "(with Bambus Client)"); g("Neues Profil", "New profile");
		g("Nur Minecraft + Fabric + deine Mods – ohne Bambus Client.", "Just Minecraft + Fabric + your mods – without the Bambus Client.");
		g("Welche Minecraft-Version soll dieses Profil spielen?", "Which Minecraft version should this profile play?");
		g("Jede Version hat eigene Mods und eigene Welten.", "Every version has its own mods and its own worlds.");
		g("VERSION", "VERSION"); g("mit Bambus Client", "with Bambus Client"); g("ohne Bambus Client", "without Bambus Client");
		g("Mehrere Minecraft-Versionen: jedes Mod-Profil spielt seine eigene (1.21.11 bis 26.3)", "Several Minecraft versions: every mod profile plays its own (1.21.11 to 26.3)");
		g("Beim Anlegen eines Profils wählst du die Version gleich mit – später über VERSION änderbar", "You pick the version when you create a profile – change it later with VERSION");
		g("Jede Version bekommt eigene Mods und eigene Welten, damit nichts durcheinandergerät", "Every version gets its own mods and its own worlds, so nothing gets mixed up");
		g("Der Bambus Client selbst läuft auf 1.21.11 – andere Versionen starten mit Fabric und deinen Mods", "The Bambus Client itself runs on 1.21.11 – other versions start with Fabric and your mods");
		g("Serverauswahl, Einstellungs-Code & mehrere Versionen", "Server list, settings code & multiple versions");
		g("Profil-Menü: jedes Profil direkt spielen, Mods hinzufügen auf eigener Seite mit Suche und Icons", "Profile menu: play any profile directly, add mods on their own page with search and icons");
		g("Neben SPIELEN: ▾-Pfeil zur Profilauswahl – das aktive Profil steht über dem Knopf", "Next to PLAY: ▾ arrow to pick a profile – the active profile is shown above the button");
		g("Neue Einzel-Module: FPS, CPS, Bambus-Schriftzug, Item in der Hand und Ingame-Tag", "New single modules: FPS, CPS, Bambus logo text, item in hand and in-game day");
		g("Bambus-Schriftzug", "Bambus logo text"); g("„Bambus Client“ im HUD", "“Bambus Client” in the HUD"); g("Bilder pro Sekunde", "Frames per second");
		g("Klicks pro Sekunde, links und rechts", "Clicks per second, left and right"); g("Item in der Hand", "Item in hand");
		g("Haltbarkeit bzw. Anzahl deines Items", "Durability or count of your item"); g("Ingame-Tag", "In-game day");
		g("Tag in der Welt, auf Wunsch mit Uhrzeit", "Day in the world, optionally with time"); g("Zeit seit dem Betreten der Welt", "Time since joining the world");
		g("Menü-Stil im Spiel wählbar: Bambus, Clean oder Kompakt", "In-game menu style: Bambus, Clean or Compact");
		g("Musik-Modul: Song mit Cover, Songtext als Karaoke und große 3D-Wörter in der Welt", "Music module: song with cover, karaoke lyrics and big 3D words in the world");
		g("Musik (Spotify)", "Music (Spotify)"); g("Song, Songtext und 3D-Wörter wie ein Musikvideo", "Song, lyrics and 3D words like a music video");
		g("MODS HINZUFÜGEN", "ADD MODS"); g("+  MODS HINZUFÜGEN", "+  ADD MODS"); g("← ZUM PROFIL", "← TO PROFILE");
		g("INSTALLIERTE MODS", "INSTALLED MODS"); g("PROFIL", "PROFILE"); g("PROFILE VERWALTEN →", "MANAGE PROFILES →");
		// neues Design
		g("DESIGN", "DESIGN"); g("KLASSISCH", "CLASSIC");
		g("Wird beim nächsten Start des Launchers übernommen.", "Applied the next time the launcher starts.");
		g("Neues Design im Launcher und im Spiel (Launcher: nach Neustart)", "New design in the launcher and in game (launcher: after restart)");
		g("Klassischer Neon-Look im Launcher und im Spiel (Launcher: nach Neustart)", "Classic neon look in the launcher and in game (launcher: after restart)");
		g("Profile verwalten →", "Manage profiles →"); g("Mods im Profil", "Mods in profile"); g("Garderobe", "Wardrobe");
		g("Status", "Status"); g("Bambuswald", "Bamboo forest"); g("Loader", "Loader"); g("Version", "Version");
		g("Dein PvP-Client – Module, Kosmetik und HUD,", "Your PvP client – modules, cosmetics and HUD,");
		g("Anmeldung nur über dein Microsoft-Konto im offiziellen Minecraft Launcher – Bambus sieht nie dein Passwort.",
				"Sign-in only via your Microsoft account in the official Minecraft Launcher – Bambus never sees your password.");
		g("▶ SPIELEN", "▶ PLAY"); g("+ DAZU", "+ ADD"); g("✓ DRIN", "✓ ADDED");
		g("Mods suchen – z. B. Sodium, Iris, Zoom …", "Search mods – e.g. Sodium, Iris, Zoom …");
		g("SPIELEN startet von allein (Windows): Der Minecraft Launcher geht auf und schließt sich wieder", "PLAY starts by itself (Windows): the Minecraft Launcher opens and closes again");
		g("Launcher wählbar: Leiste oben oder Leiste links, mit Bildern im Style Manager", "Choose your launcher: top bar or side bar, with pictures in the style manager");
		g("Launcher-Fenster an Rändern und Ecken größer ziehen, Vollbild ohne schwarze Ränder", "Drag the launcher window bigger at its edges and corners, full screen without black bars");
		g("SPIELEN startet schneller, und fehlende Bibliotheken von Mods installiert der Autofix von selbst", "PLAY starts faster, and the autofix installs libraries that mods are missing by itself");
		g("Bambus-Helfer: alle Drop-Raten, Truhen, Mobs, Tränke und Händler als Tabelle, der Rest aus dem Minecraft Wiki", "Bambus helper: all drop rates, chests, mobs, potions and trades as tables, the rest from the Minecraft Wiki");
		g("Mod-Manager: installierte Mods suchen und filtern, Bilder ansehen, .jar hineinziehen", "Mod manager: search and filter installed mods, view pictures, drop in a .jar");
		g("LAUNCHER", "LAUNCHER"); g("Neu", "New"); g("Leiste oben", "Top bar"); g("Großes Startbild,", "Big home picture,"); g("Profile als Kacheln", "profiles as tiles");
		g("Leiste links", "Side bar"); g("Alle Seiten untereinander,", "All pages in a list,"); g("Übersicht auf dem Start", "overview on the home page");
		g("DIESEN NEHMEN", "USE THIS ONE"); g("Launcher wechseln", "Switch launcher"); g("NEU STARTEN", "RESTART"); g("SPÄTER", "LATER");
		g("Der andere Launcher erscheint nach einem Neustart. Jetzt neu starten?", "The other launcher appears after a restart. Restart now?");
		g("Bitte schließe den Launcher und öffne ihn wieder.", "Please close the launcher and open it again.");
		g("ALLE", "ALL"); g("AN", "ON"); g("AUS", "OFF"); g("ALLE AN", "ALL ON"); g("ALLE AUS", "ALL OFF"); g("NÜTZLICH", "USEFUL");
		g("OPTIK", "LOOKS"); g("SPIELMECHANIK", "MECHANICS"); g("ABENTEUER", "ADVENTURE"); g("WELTEN", "WORLDS"); g("MOBS", "MOBS");
		g("AUSRÜSTUNG", "EQUIPMENT"); g("LAGER", "STORAGE"); g("CHAT", "SOCIAL"); g("BELIEBT", "POPULAR"); g("AKTUALISIERT", "UPDATED");
		g("ENTFERNEN", "REMOVE"); g("AUSSCHALTEN", "TURN OFF"); g("Einschalten", "Turn on"); g("Ausschalten", "Turn off"); g("Version wählen", "Choose version");
		g("Installierte Mods suchen …", "Search installed mods …"); g("Keine passende Mod in diesem Profil.", "No matching mod in this profile.");
		g("Alle angezeigten Mods einschalten", "Turn on all mods shown"); g("Alle angezeigten Mods ausschalten", "Turn off all mods shown");
		g("Alle angezeigten Mods ausschalten?", "Turn off all mods shown?"); g("Mods ausschalten", "Turn off mods");
		g("Beschreibung und Bilder ansehen", "View description and pictures"); g("Aus dem Profil entfernen", "Remove from this profile");
		g("oder .jar hierher ziehen", "or drop a .jar here"); g("Nicht hinzugefügt", "Not added"); g("keine Fabric-Mod", "not a Fabric mod");
		g("Suche läuft …", "Searching …"); g("Seite der Mod", "Mod page"); g("Seite der Mod im Browser öffnen", "Open the mod's page in your browser");
		g("Beschreibung konnte nicht geladen werden. Internet prüfen.", "The description could not be loaded. Check your internet.");
		g("Diese Datei ist bei Modrinth nicht bekannt – mehr Angaben gibt es nicht.", "Modrinth doesn't know this file – there are no further details.");
		teil(" · Klick zeigt Bilder und Beschreibung", " · click for pictures and description");
		g("Profil zum Spielen auswählen", "Choose the profile to play");
		g("Dieses Profil aktivieren und Minecraft starten", "Activate this profile and start Minecraft");
		g("Jedes Profil hat eigene Mods und eine eigene Minecraft-Version.", "Every profile has its own mods and its own Minecraft version.");
		teil("Für „", "For “"); teil("“ · Fabric-Mods für Minecraft ", "” · Fabric mods for Minecraft "); teil(" · „+“ fügt die Mod hinzu", " · “+” adds the mod");
		teil(" · mit Bambus", " · with Bambus"); teil(" · ohne Bambus", " · without Bambus");
		g("Einstellungs-Code: Module mit Anordnung und alle Minecraft-Einstellungen mit einem Code teilen", "Settings code: share modules with their layout and all Minecraft settings with one code");
		g("Neue Serverauswahl im Spiel: Karten mit Icon, Ping und Spielern – Favoriten ★ stehen oben", "New in-game server list: cards with icon, ping and players – favourites ★ at the top");
		g("Neues Hauptmenü im Spiel: große Karten für Einzel- und Mehrspieler", "New in-game main menu: big cards for singleplayer and multiplayer");
		g("Ping und Toggle Sprint als eigene Module – Toggle Sneak und HUD-Anzeige einzeln schaltbar", "Ping and Toggle Sprint as their own modules – Toggle Sneak and HUD display can be switched separately");
		g("Mod-Icons von Modrinth werden jetzt im Launcher angezeigt", "Mod icons from Modrinth now show up in the launcher");
		g("Bambus-Helfer kennt alle Crafting-Rezepte, versteht Deutsch besser und erklärt PvP-Taktiken", "Bambus Helper knows every crafting recipe, understands German better and explains PvP tactics");
		g("Side Shield: beim Blocken in die normale Position, danach wieder zur Seite", "Side Shield: moves to the normal position while blocking, then back to the side");
		g("Beim Server-Beitritt liegt „Abbrechen“ nicht mehr mitten im Bild", "When joining a server, “Cancel” is no longer in the middle of the screen");
		g("SAISON", "SEASON"); g("Saison-Set", "Season set"); g("Set", "Set"); g("Einzeln", "Separately"); g("du sparst", "you save");
		g("Frühling", "Spring"); g("Sommer", "Summer"); g("Herbst", "Autumn"); g("Winter", "Winter");
		g("SET HOLEN →", "GET SET →"); g("✓ KOMPLETT", "✓ COMPLETE"); g("Serie", "Streak"); g("Tage", "days"); g("Stufe", "Level");
		g("Vollbild", "Full screen"); g("Vollbild beenden", "Exit full screen");
		g("Serie gerissen", "Streak lost"); g("Du warst einen Tag nicht da – die Serie ist gerissen.", "You missed a day – your streak is gone.");
		g("Dein Rang fällt von", "Your rank drops from"); g("eine Stufe zurück.", "down one step.");
		g("Deine freigeschaltete Kosmetik behältst du.", "You keep the cosmetics you have unlocked.");
		g("Blätter bekommst du auf der Seite QUESTS.", "You earn leaves on the QUESTS page."); g("Freischalten", "Unlock");
		g("Start-Set geschenkt: Umhang, Flügel, Hut, Partikel und Pfeil-Spur gehören dir von Anfang an", "Starter set for free: cape, wings, hat, particles and arrow trail are yours from the start");
		g("Alle weitere Kosmetik kostet Blätter – Preis steht auf jeder Kachel, Kauf auch in der Garderobe", "All other cosmetics cost leaves – the price is on every tile, and you can buy in the wardrobe too");
		g("Saison-Sets: vier passende Stücke je Jahreszeit, zusammen deutlich günstiger als einzeln", "Season sets: four matching pieces per season, much cheaper together than one by one");
		g("Serie: jeden Tag mehr Bonus – aber wer einen Tag auslässt, rutscht einen Rang zurück", "Streak: more bonus every day – but miss a day and you drop one rank");
		g("Blätter und Rang immer oben rechts neben dem Konto, ein Klick führt zu den Quests", "Leaves and rank always at the top right next to your account – one click takes you to the quests");
		g("Herausforderungen steigen in Stufen: aus der 5er-Combo wird eine 10er, 15er, 20er – mit mehr Blättern", "Challenges level up: a 5-combo becomes a 10, 15, 20 – and pays more leaves");
		g("höchster Rang erreicht", "highest rank reached"); g("Umhang", "Cape"); g("Partikel", "Particles"); g("Eigenes Hintergrundbild für Launcher und Bambus-Hauptmenü", "Your own background image for the launcher and the Bambus main menu");
		g("Launcher: Texturen, Helfer und Hauptmenü lassen sich jetzt auch hier einstellen", "Launcher: textures, helper and main menu can now be set here too"); g("TEXTUREN AN", "TEXTURES ON"); g("TEXTUREN AUS", "TEXTURES OFF"); g("TEXTUREN  –  WIE EIN PVP-TEXTURPAKET", "TEXTURES  –  LIKE A PVP TEXTURE PACK");
		g("Bambus-Helfer", "Bambus Helper"); g("Fragen & Tipps bei Rechts-Shift", "Questions & tips on right Shift");
		g("Bambus-Hauptmenü", "Bambus main menu"); g("Eigener Startbildschirm im Spiel", "Your own title screen in game");
		g("Bambus-Ladebildschirm", "Bambus loading screen"); g("Mit Tipps beim Betreten einer Welt", "With tips when you enter a world");
		g("Benachrichtigungen", "Notifications"); g("Neon-Hinweise im Spiel", "Neon notices in game");
		g("Weiche Animationen", "Smooth animations"); g("Menüs und Schalter gleiten", "Menus and switches glide");
		g("Umhang anzeigen", "Show cape"); g("Deinen Umhang im Spiel zeigen", "Show your cape in game");
		g("Flammen tiefer – du siehst mehr", "Flames lower – you see more"); g("Schild tiefer – freiere Sicht", "Shield lower – clearer view");
		g("Schild seitlich gedreht", "Shield turned sideways"); g("Kürzeres Schwert in der Hand", "Shorter sword in hand");
		g("Kürbis auf dem Kopf stört nicht", "Pumpkin on your head doesn't block the view"); g("Unter Wasser klar sehen", "See clearly under water"); g("EIGENES BILD", "OWN IMAGE"); g("Hintergrundbild aussuchen", "Choose a background image"); g("Bilder (PNG, JPG)", "Images (PNG, JPG)"); g("Hintergrundbild", "Background image");
		g("Das Bild konnte nicht gelesen werden. Probier ein anderes PNG oder JPG.", "The image could not be read. Try another PNG or JPG.");
		g("Eigenes Bild als Hintergrund – gilt auch im Bambus-Hauptmenü im Spiel", "Your own image as the background – also used in the Bambus main menu in game"); g("Launcher im Pixel-Look wie im Spiel – mit Farbthemen, die auch im Spiel gelten", "Launcher in pixel style like in game – with color themes that also apply in game"); g("Flügel in zwei Stilen: HD oder Blockbench (eckig) – in der Garderobe umschaltbar", "Wings in two styles: HD or Blockbench (blocky) – switch it in the wardrobe"); g("STIL: HD", "STYLE: HD"); g("STIL: BLOCKBENCH", "STYLE: BLOCKBENCH"); g("HD = weich und biegsam · Blockbench = eckig mit groben Pixeln", "HD = smooth and bendy · Blockbench = blocky with chunky pixels"); g("FARBE  –  GILT AUCH IM SPIEL", "COLOR  –  ALSO USED IN GAME"); g("OZEAN", "OCEAN"); g("LILA", "PURPLE"); g("EIS", "ICE"); g("GARDEROBE", "WARDROBE"); g("MODS", "MODS");
		g("SERVER", "SERVERS"); g("NEUIGKEITEN", "NEWS"); g("HELFER", "HELPER");
		g("SENDEN  ➤", "SEND  ➤"); g("Schreib deine Frage, z. B. „Wie baue ich ein Netherportal?“", "Type your question, e.g. “How do I build a Nether portal?”");
		g("Frag mich alles zu Minecraft und zum Client: Drop-Raten, Truhen, Mobs, Handel, Rezepte …", "Ask me anything about Minecraft and the client: drop rates, chests, mobs, trades, recipes …"); g("OFFLINE · WIKI", "OFFLINE · WIKI");
		g("Feste Antworten und Werte aus Minecraft 1.21.11, keine KI. Was fehlt, sucht er im Minecraft Wiki – nur dann werden Suchwörter gesendet.", "Fixed answers and values from Minecraft 1.21.11, no AI. The rest is looked up in the Minecraft Wiki – only then search words are sent.");
		g("Bambus-Helfer: Hilfe-Chat zu Client und Minecraft – ohne Internet", "Bambus Helper: help chat about the client and Minecraft – no internet"); g("EINSTELLUNGEN", "SETTINGS");
		g("NAVIGATION", "NAVIGATION"); g("Kein offizielles Minecraft-Produkt.", "Not an official Minecraft product.");
		g("Nicht von Mojang oder Microsoft genehmigt", "Not approved by or associated with");
		g("oder mit ihnen verbunden.", "Mojang or Microsoft.");
		g("MICROSOFT · ANMELDEN", "MICROSOFT · SIGN IN");
		g("BITTE WARTEN", "PLEASE WAIT"); g("ÖFFNEN", "OPEN"); g("ÖFFNEN →", "OPEN →");

		// ---------------------------------------------------------------- Start
		g("SPIELEN", "PLAY"); g("Dein PvP-Client im Neon-Look. Module, Kosmetik und HUD –", "Your PvP client in neon style. Modules, cosmetics and HUD –");
		g("alles mit einem Klick an- und ausschaltbar.", "everything on and off with a single click.");
		g("Deine Profile", "Your profiles"); g("✓ Aktiv", "✓ Active"); g("Aktivieren", "Activate");
		g("Klick auf ein Profil zeigt seine Mods, der runde Knopf startet es.", "Click a profile to see its mods, the round button starts it.");
		g("Minecraft ist nicht gestartet. Schließe zuerst sein Fehlerfenster, dann lass Bambus es beheben.", "Minecraft didn't start. Close its error window first, then let Bambus fix it.");
		g("Meist ist die Mod für eine andere Minecraft-Version gebaut.", "Usually the mod was built for another Minecraft version.");
		g("Abschalten – unter PROFILE wieder einschaltbar", "Turn off – can be turned on again under PROFILES");
		g("Die Mods passen nicht zusammen", "The mods don't fit together");
		g("Mindestens eine Mod im Profil fehlt, ist doppelt da oder verträgt sich nicht mit einer anderen.", "At least one mod in the profile is missing, duplicated or doesn't work with another one.");
		g("Unter PROFILE das Profil öffnen und MODS PRÜFEN drücken.", "Open the profile under PROFILES and press CHECK MODS.");
		g("STATUS", "STATUS"); g("TIPP", "TIP");
		g("System bereit. Klicke auf SPIELEN.", "System ready. Click PLAY.");
		g("Erster Start: Alles wird automatisch eingerichtet.", "First start: everything is set up automatically.");
		g("Minecraft nicht gefunden – installiere zuerst Minecraft.", "Minecraft not found – please install Minecraft first.");
		g("◆  Anmeldung nur über dein Microsoft-Konto im offiziellen Minecraft Launcher – Bambus sieht nie dein Passwort.",
				"◆  Sign-in only with your Microsoft account in the official Minecraft Launcher – Bambus never sees your password.");
		g("Rechtsklick aufs Bambus-Symbol in der Taskleiste → „An Taskleiste anheften“", "Right-click the Bambus icon in the taskbar → “Pin to taskbar”");
		g("Starte …", "Starting …"); g("Fehler – siehe Meldung.", "Error – see message.");
		g("Bereit – öffne jetzt Minecraft.", "Ready – now open Minecraft.");
		g("Minecraft wird geöffnet – Profil „Bambus Client“ wählen.", "Opening Minecraft – choose the “Bambus Client” profile.");
		teil("Minecraft startet – viel Spaß, ", "Minecraft is starting – have fun, ");
		teil("  ·  FABRIC  ·  V", "  ·  FABRIC  ·  V");

		// ---------------------------------------------------------------- Dialoge beim Spielen
		g("Minecraft fehlt", "Minecraft missing"); g("Verstanden", "Got it"); g("Ich habe die Datei", "I have the file");
		g("Vorschau-Version", "Preview version"); g("Bambus-Installation", "Bambus installation");
		g("Bambus-Client-Mod auswählen", "Choose the Bambus Client mod");
		teil("Der Minecraft-Ordner wurde nicht gefunden:", "The Minecraft folder was not found:");
		teil("Installiere zuerst Minecraft (den offiziellen Minecraft Launcher von minecraft.net),", "Please install Minecraft first (the official Minecraft Launcher from minecraft.net),");
		teil("melde dich an und starte das Spiel einmal. Danach hier auf SPIELEN klicken.", "sign in and start the game once. Then click PLAY here.");
		teil("Das ist eine Vorschau des Bambus Launchers.", "This is a preview of the Bambus Launcher.");
		teil("Du kannst dir schon alles ansehen: Module, Kosmetik mit 3D-Figur, Mods, Server und Einstellungen.", "You can already look at everything: modules, cosmetics with a 3D figure, mods, servers and settings.");
		teil("Zum Spielen fehlt noch der Spiel-Teil (die Datei bambus-client-", "To play, the game part is still missing (the file bambus-client-");
		teil("Er kommt mit der fertigen Version (Setup für Windows bzw. .dmg für den Mac) automatisch mit.", "It comes automatically with the finished version (setup for Windows or .dmg for Mac).");
		teil("Im Minecraft Launcher das Profil „", "In the Minecraft Launcher choose the profile “");
		teil("“ wählen", "”");
		teil("(unten links neben dem grünen Spielen-Knopf) und auf „Spielen“ klicken.", "(bottom left next to the green Play button) and click “Play”.");
		teil("War der Minecraft Launcher schon offen? Dann schließe ihn einmal", "Was the Minecraft Launcher already open? Then close it once");
		teil("und öffne ihn neu, damit er das Bambus-Profil sieht.", "and open it again so it sees the Bambus profile.");
		teil("Hinweis zu den Mods:", "Note about the mods:"); teil("Alles bereit!", "All set!");
		teil("Alles bereit! Minecraft konnte ich aber nicht automatisch öffnen.", "All set! But I couldn't open Minecraft automatically.");
		teil("Öffne es bitte selbst.", "Please open it yourself."); teil("Da ist etwas schiefgegangen:", "Something went wrong:");
		teil("Prüfe deine Internetverbindung und versuche es noch einmal.", "Check your internet connection and try again.");
		teil("Der Ordner liegt hier:", "The folder is here:");

		// ---------------------------------------------------------------- Einrichten (Fortschritt)
		g("Minecraft-Version wird geprüft …", "Checking Minecraft version …"); g("Fabric-Profil fehlt.", "Fabric profile missing.");
		g("Minecraft wird geladen …", "Loading Minecraft …"); g("Bibliotheken werden geprüft …", "Checking libraries …");
		g("Spielgrafiken und Töne werden geprüft …", "Checking game graphics and sounds …"); g("Java für Minecraft wird geprüft …", "Checking Java for Minecraft …");
		g("Der Minecraft Launcher startet dein Profil …", "The Minecraft Launcher is starting your profile …");
		g("Minecraft startet – viel Spaß!", "Minecraft is starting – have fun!"); g("Minecraft läuft – viel Spaß!", "Minecraft is running – have fun!");
		g("Der Minecraft Launcher ist geschlossen.", "The Minecraft Launcher is closed.");
		g("Bestätige kurz den Hinweis im Minecraft Launcher – mit Haken kommt er nicht wieder.", "Please confirm the notice in the Minecraft Launcher – tick the box and it won't come back.");
		g("Minecraft startet …", "Minecraft is starting …"); g("Fabric API wird geprüft …", "Checking Fabric API …");
		g("Bambus Client wird kopiert …", "Copying Bambus Client …"); g("Fertig! Viel Spaß mit dem Bambus Client.", "Done! Have fun with the Bambus Client.");
		g("Fabric API wird heruntergeladen …", "Downloading Fabric API …"); g("Java für Minecraft wurde nicht gefunden.", "Java for Minecraft was not found.");
		teil(" wird eingerichtet …", " is being set up …"); teil("Profil „", "Profile “"); teil("“ wird angelegt …", "” is being created …");
		teil("Bibliotheken: ", "Libraries: "); teil("Spielgrafiken und Töne: ", "Game graphics and sounds: "); teil("Java für Minecraft: ", "Java for Minecraft: ");
		teil(" nicht bei Mojang gefunden.", " not found at Mojang."); teil("Keine Fabric API für Minecraft ", "No Fabric API for Minecraft ");
		teil(" gefunden.", " found."); teil("Download fehlgeschlagen (", "Download failed (");
		teil("Die Bambus-Client-Mod (bambus-client-….jar) wurde nicht gefunden.", "The Bambus Client mod (bambus-client-….jar) was not found.");
		teil(" ist beschädigt: ", " is damaged: "); teil("Die Datei ", "The file ");

		// ---------------------------------------------------------------- Module
		g("Karte anklicken = an/aus. Gilt ab dem nächsten Spielstart · im Spiel: RECHTS-SHIFT.", "Click a card = on/off. Applies from the next game start · in game: RIGHT SHIFT.");
		g("HUD-ANZEIGEN", "HUD DISPLAYS"); g("FUNKTIONEN", "FEATURES"); g("HUD AN", "HUD ON"); g("HUD AUS", "HUD OFF");
		g("Info", "Info"); g("FPS, Koordinaten und CPS", "FPS, coordinates and CPS"); g("W A S D, Maus und Leertaste", "W A S D, mouse and space bar");
		g("Serveradresse und Ping", "Server address and ping"); g("Zeigt Toggle Sprint / Sneak", "Shows toggle sprint / sneak");
		g("Rüstungsanzeige", "Armor Display"); g("Rüstung mit Haltbarkeit", "Armor with durability"); g("Trank-Effekte", "Potion Effects");
		g("Aktive Tränke mit Restzeit", "Active potions with time left"); g("Name, Leben und Abstand deines Ziels", "Name, health and distance of your target");
		g("Combo-Zähler", "Combo Counter"); g("Treffer in Folge", "Hits in a row"); g("Reach-Anzeige", "Reach Display");
		g("Abstand beim letzten Treffer", "Distance of your last hit"); g("Sprint-Reset vor dem Treffer?", "Sprint reset before the hit?");
		g("Kill-Zähler", "Kill Counter"); g("Kills, Tode, K/D der Sitzung", "Kills, deaths, K/D of the session"); g("Pfeil-Zähler", "Arrow Counter");
		g("Pfeile im Inventar", "Arrows in your inventory"); g("Enderperle, Schild & Co.", "Ender pearl, shield & more");
		g("Richtung", "Direction"); g("Himmelsrichtung und Winkel", "Compass direction and angle"); g("Biom", "Biome");
		g("In welchem Biom du bist", "Which biome you're in"); g("Tempo", "Speed"); g("Blöcke pro Sekunde", "Blocks per second");
		g("Uhr", "Clock"); g("Echte Uhrzeit", "Real time"); g("Arbeitsspeicher", "Memory"); g("RAM von Minecraft", "Minecraft's RAM");
		g("Restzeit von gezündetem TNT", "Time left on lit TNT"); g("Kompass-Balken", "Compass Bar"); g("Himmelsrichtungen gleiten vorbei", "Directions glide past");
		g("Koordinaten", "Coordinates"); g("Mit Nether-Umrechnung und Kopier-Taste", "With Nether conversion and copy key"); g("Spielzeit", "Playtime");
		g("Zeit seit dem Betreten, Ingame-Tag", "Time since joining, in-game day"); g("Ping-Verlauf", "Ping History");
		g("Signalbalken und Ping der letzten Minute", "Signal bars and ping of the last minute");
		g("Sprint-Taste 1× = dauerhaft", "Sprint key once = stays on"); g("Schleich-Taste 1× = dauerhaft", "Sneak key once = stays on");
		g("Zoom mit Mausrad", "Zoom with Mouse Wheel"); g("C halten · Mausrad zoomt", "Hold C · mouse wheel zooms");
		g("Linke Alt halten · umschauen", "Hold left Alt · look around"); g("Nicht auf jedem Server erlaubt", "Not allowed on every server");
		g("Alles hell, auch in Höhlen", "Everything bright, even in caves"); g("Fadenkreuz", "Crosshair"); g("Eigene Form & Farbe", "Your own shape & color");
		g("Treffer-Partikel", "Hit Particles"); g("Extra Funken beim Treffen", "Extra sparks when hitting"); g("Low-End-Modus", "Low-End Mode");
		g("Bambus Turbo im Spiel: mehr FPS bei schwacher Grafikkarte – zusätzlich zu Sodium", "Bambus Turbo in game: more FPS with a weak graphics card – on top of Sodium");
		g("Minecraft-Ordner mitbenutzen: Texturepacks, Shaderpacks und Welten einzeln einschalten (Einstellungen)", "Also use the Minecraft folder: turn on resource packs, shader packs and worlds one by one (settings)");
		g("Turbo für Mobs: mehr FPS bei vielen Mobs, Spielern und Items – ist schon eingeschaltet", "Turbo for mobs: more FPS with many mobs, players and items – already turned on");
		g("Sparsame Grafik für langsame PCs", "Lightweight graphics for slow PCs"); g("Gegner-Leben als Zahl", "Enemy Health as Number");
		g("Genaue ❤ im Target-HUD", "Exact ❤ in the Target HUD"); g("Screenshot bei jedem Spieler-Kill", "Screenshot on every player kill");
		g("Farbverlauf", "Gradient"); g("HUD-Kästen mit Farbverlauf", "HUD boxes with a color gradient");

		// ---------------------------------------------------------------- Kosmetik
		g("Deine Figur mit der Maus drehen. Cape, Flügel und Partikel sind nur für dich sichtbar.", "Rotate your figure with the mouse. Cape, wings and particles are only visible to you.");
		g("CAPES", "CAPES"); g("FLÜGEL", "WINGS"); g("PARTIKEL", "PARTICLES"); g("HÜTE", "HATS"); g("KILL", "KILL"); g("PFEIL", "ARROW");
		g("3D-VORSCHAU", "3D PREVIEW"); g("ZIEHEN = DREHEN", "DRAG = ROTATE"); g("VORNE", "FRONT"); g("HINTEN", "BACK"); g("⟳ DREHEN", "⟳ ROTATE");
		g("SKIN", "SKIN"); g("LADEN", "LOAD"); g("CAPE", "CAPE"); g("SPUR", "TRAIL"); g("HUT", "HAT"); g("EIGEN", "CUSTOM"); g("STUDIO", "STUDIO");
		g("● AKTIV", "● ACTIVE"); g("WÄHLEN", "CHOOSE"); g("RECHTSKLICK: ✕", "RIGHT-CLICK: ✕"); g("ORDNER ÖFFNEN", "OPEN FOLDER");
		// Garderobe
		g("Gesperrt", "Locked");
		g("Kein Konto gefunden", "No account found");
		g("Zeig auf etwas, um es anzuprobieren. Kosmetik ist nur für dich sichtbar.", "Hover over something to try it on. Cosmetics are only visible to you."); g("Umhänge", "Capes"); g("Hüte", "Hats"); g("Flügel", "Wings");
		g("Kills", "Kills"); g("Pfeile", "Arrows"); g("Kein Umhang", "No cape"); g("Keine Flügel", "No wings");
		g("Keine Partikel", "No particles"); g("Kein Effekt", "No effect"); g("Keine Spur", "No trail"); g("Selbst bauen", "Make your own");
		g("Eigenes Design", "Your own design"); g("Ausgewählt", "Selected"); g("Angezogen", "Equipped"); g("Anprobe", "Trying on");
		g("Ausziehen", "Take off"); g("Von dir", "Made by you"); g("Anziehen", "Equip");
		g("Von vorne", "From the front"); g("Von hinten", "From behind"); g("Automatisch drehen", "Rotate automatically"); g("Skin laden", "Load skin");
		g("Skin von Spieler …", "Skin of player …"); g("Dir fehlen noch", "You still need"); g("Nur anprobiert – gehört dir noch nicht", "Just trying it on – not yours yet"); g("Blätter verdienen", "Earn leaves");
		g("Hier liegen deine eigenen Umhänge und Flügel als PNG", "Your own capes and wings are stored here as PNG"); g("Eckig mit groben Pixeln – gilt auch im Spiel", "Blocky with chunky pixels – also used in game"); g("Weich und biegsam – gilt auch im Spiel", "Smooth and bendy – also used in game"); g("von", "of");
		g("freigeschaltet", "unlocked");
		g("Erstellen", "Create"); g("Kein Cape", "No Cape"); g("Kein Hut", "No Hat"); g("Keine", "None"); g("Keins", "None");
		g("Skin wird geladen …", "Loading skin …"); g("Minecraft-Name eingeben und LADEN klicken", "Enter a Minecraft name and click LOAD");
		g("Hier liegen deine eigenen Capes und Flügel als PNG", "Your own capes and wings are stored here as PNG");
		g("Zuletzt geladen", "Last loaded"); g("Standard-Skin", "Default skin"); g("Kein Konto gefunden – Namen eingeben", "No account found – enter a name");
		g("Aus deinem Minecraft-Konto", "From your Minecraft account"); g("Geladen", "Loaded"); g("Fehler beim Laden", "Error while loading");
		g("Dein Skin", "Your skin"); teil("Offline – ", "Offline – "); teil("Lade ", "Loading ");
		g("Eigene Kosmetik löschen", "Delete custom cosmetic"); teil("“ wirklich löschen?", "” – really delete?");
		// Namen der Kosmetik
		g("Galaxie", "Galaxy"); g("Polarlicht", "Northern Lights"); g("Glut", "Ember"); g("Engel", "Angel"); g("Drache", "Dragon");
		g("Schmetterling", "Butterfly"); g("Phönix", "Phoenix"); g("Nachtschwinge", "Nightwing"); g("Kristall", "Crystal");
		g("Neon-Funken", "Neon Sparks"); g("Sternenstaub", "Stardust"); g("Herzen", "Hearts"); g("Musik", "Music"); g("Seelenfeuer", "Soul Fire");
		g("Kirschblüten", "Cherry Blossoms"); g("Magie", "Magic"); g("Flammen", "Flames"); g("Krone", "Crown"); g("Zylinder", "Top Hat");
		g("Heiligenschein", "Halo"); g("Hörner", "Horns"); g("Katzenohren", "Cat Ears"); g("Partyhut", "Party Hat"); g("Neon-Visier", "Neon Visor");
		g("Neon-Blitz", "Neon Bolt"); g("Feuerwerk", "Fireworks"); g("Seelen", "Souls"); g("Neon-Platine", "Neon Circuit");
		// Kosmetik-Studio
		g("Kosmetik-Studio", "Cosmetics Studio"); g("KOSMETIK-STUDIO", "COSMETICS STUDIO"); g("ERSTELLE DEIN EIGENES ", "CREATE YOUR OWN ");
		g("FLÜGELPAAR", "PAIR OF WINGS"); g("ART", "TYPE"); g("VORLAGE", "TEMPLATE"); g("FARBEN  ·  KLICKEN ZUM ÄNDERN", "COLORS  ·  CLICK TO CHANGE");
		g("HAUPTFARBE", "MAIN COLOR"); g("AKZENT", "ACCENT"); g("LEUCHTEN", "GLOW"); g("INITIALEN", "INITIALS"); g("ODER", "OR"); g("NAME", "NAME");
		g("1–3 Buchstaben groß auf dem Cape, z. B. deine Initialen", "1–3 big letters on the cape, e.g. your initials");
		g("EIGENES BILD …", "OWN IMAGE …"); g("Eigenes Bild entfernen", "Remove own image"); g("🎲 ZUFALL", "🎲 RANDOM"); g("ABBRECHEN", "CANCEL");
		g("SPEICHERN & ANZIEHEN", "SAVE & WEAR"); g("Mein Cape", "My Cape"); g("Meine Flügel", "My Wings"); g("Kein Bild", "No image");
		g("Verlauf", "Gradient"); g("Streifen", "Stripes"); g("Sterne", "Stars"); g("Platine", "Circuit"); g("Welle", "Wave"); g("Federn", "Feathers");
		g("AUSSENSEITE", "OUTSIDE"); g("TEXTUR", "TEXTURE"); g("LIVE-VORSCHAU", "LIVE PREVIEW"); g("EIGENE FARBE …", "CUSTOM COLOR …");
		g("Gib deiner Kosmetik einen Namen.", "Give your cosmetic a name."); g("Das Bild ist zu groß (max. 4096 Pixel)", "The image is too big (max. 4096 pixels)");
		g("Bild für dein Cape wählen", "Choose an image for your cape"); g("Bild für deine Flügel wählen", "Choose an image for your wings");
		g("PNG/JPG: Bild wird aufs Cape gesetzt · 64×32-Cape-Dateien gehen direkt", "PNG/JPG: image is put on the cape · 64×32 cape files work directly");
		g("PNG mit Transparenz: Gelenk links oben, Flügel nach rechts", "PNG with transparency: joint top left, wing pointing right");
		g("Wird in config/bambus-kosmetik gespeichert · nur für dich sichtbar", "Saved in config/bambus-kosmetik · only visible to you");
		teil("Cape-Vorlage erkannt: ", "Cape template detected: "); teil("Bild: ", "Image: "); teil("  (ersetzt die Vorlage)", "  (replaces the template)");
		teil("Bild nicht lesbar: ", "Image not readable: "); teil("Speichern fehlgeschlagen:", "Saving failed:");

		// ---------------------------------------------------------------- Mods
		g("FPS-Boost, Mods-Menü und eigene Mods · wird beim nächsten SPIELEN eingerichtet.", "FPS boost, mod menu and your own mods · set up the next time you PLAY.");
		g("⚡ FPS-BOOST", "⚡ FPS BOOST"); g("An · bis zu doppelte FPS, weniger Ruckler", "On · up to double FPS, less stutter");
		g("Aus · Klicken für mehr FPS", "Off · click for more FPS"); g("EMPFOHLEN", "RECOMMENDED"); g("MODRINTH DURCHSUCHEN", "SEARCH MODRINTH");
		g("DEINE MODS", "YOUR MODS"); g("Noch keine. Suche oben oder füge eine .jar hinzu.", "None yet. Search above or add a .jar.");
		g("Tippe z. B. „minimap“, „zoom“ oder „shader“.", "Type e.g. “minimap”, “zoom” or “shader”."); g("SUCHEN", "SEARCH"); g("+ MOD-DATEI", "+ MOD FILE");
		g("Profile mit eigenen Mods · wird beim nächsten SPIELEN eingerichtet.", "Profiles with their own mods · set up the next time you PLAY.");
		g("PROFILE", "PROFILES"); g("KOPIE", "COPY"); g("LÖSCHEN", "DELETE");
		g("INSTALLIERT", "INSTALLED"); g("ENTDECKEN", "DISCOVER"); g("SCHLÜSSEL", "API KEY"); g("DATEI", "FILE");
		g("Profil umbenennen", "Rename profile"); g("Profil mit allen Mods kopieren", "Copy profile with all its mods"); g("Profil löschen", "Delete profile");
		g("Neues Profil", "New profile"); g("Profil kopieren", "Copy profile"); g("Name des Profils:", "Profile name:");
		g("Das letzte Profil kann nicht gelöscht werden.", "The last profile can't be deleted.");
		g("CurseForge-API-Schlüssel eintragen oder ändern", "Enter or change your CurseForge API key"); g("CurseForge-Schlüssel", "CurseForge API key");
		g("CurseForge verlangt einen eigenen API-Schlüssel (kostenlos):\n1. Auf console.curseforge.com anmelden\n2. Unter „API keys“ den Schlüssel kopieren\n3. Hier einfügen\n\nDer Schlüssel bleibt nur auf diesem Computer.",
				"CurseForge requires your own API key (free):\n1. Sign in at console.curseforge.com\n2. Copy the key under “API keys”\n3. Paste it here\n\nThe key stays on this computer only.");
		g("Suche auf CurseForge …", "Searching CurseForge …"); g("Keine Verbindung zu CurseForge. Internet prüfen.", "No connection to CurseForge. Check your internet.");
		g("CurseForge lehnt den Schlüssel ab – bitte unter SCHLÜSSEL prüfen.", "CurseForge rejects the key – please check it under API KEY.");
		teil("Fabric-Mods für ", "Fabric mods for "); teil(" · „+“ fügt die Mod zu diesem Profil hinzu", " · “+” adds the mod to this profile");
		g("SORTIEREN", "SORT"); g("ZULETZT", "RECENT"); g("NEUESTE", "NEWEST"); g("KACHELN", "TILES"); g("LISTE", "LIST");
		g("+ NEUES PROFIL", "+ NEW PROFILE"); g("← PROFILE", "← PROFILES"); g("AKTIVIEREN", "ACTIVATE"); g("✓ AKTIV", "✓ ACTIVE");
		g("Wähle ein Profil, um seine Mods einzustellen. Gespielt wird das aktive Profil.", "Pick a profile to set up its mods. You play with the active profile.");
		g("● Aktives Profil – wird beim nächsten SPIELEN eingerichtet.", "● Active profile – set up the next time you PLAY.");
		g("○ Nicht aktiv – mit AKTIVIEREN spielst du mit diesem Profil.", "○ Not active – click ACTIVATE to play with this profile.");
		g("Öffnen und Mods einstellen", "Open and set up mods"); g("Mit diesem Profil spielen", "Play with this profile");
		g("Zwischen Liste und Kacheln wechseln", "Switch between list and tiles"); g("Zurück zur Liste aller Profile", "Back to all profiles");
		teil("INSTALLIERT · ", "INSTALLED · "); g("+ NEU", "+ NEW"); teil(" · AKTIV", " · ACTIVE");
		teil("Profil „", "Profile “"); 
		teil(": nur direkt bei curseforge.com ladbar – dort laden und mit „+ MOD-DATEI“ hinzufügen", ": only downloadable on curseforge.com – get it there and add it with “+ MOD FILE”");
		g("Suche auf Modrinth …", "Searching Modrinth …"); g("Keine Verbindung zu Modrinth. Internet prüfen.", "No connection to Modrinth. Check your internet.");
		g("Neue Grafik-Engine – oft doppelt so viele FPS", "New graphics engine – often twice the FPS");
		g("Schnellere Spiel-Logik: Physik, Tiere, Chunks", "Faster game logic: physics, mobs, chunks");
		g("Braucht deutlich weniger Arbeitsspeicher", "Uses much less memory"); g("Zeichnet HUD, Text und Schilder schneller", "Draws HUD, text and signs faster");
		g("Verdeckte Tiere und Truhen werden nicht gezeichnet", "Hidden mobs and chests are not drawn");
		g("Rechnet Himmel, Licht und HUD nur neu, wenn sich etwas ändert", "Recalculates sky, light and HUD only when something changes");
		g("Verdeckte Seiten von Blöcken, Bildern und Rahmen werden nicht gezeichnet", "Hidden sides of blocks, paintings and item frames are not drawn");
		g("Spart Leistung, wenn Minecraft im Hintergrund ist", "Saves power when Minecraft is in the background");
		g("„Mods“-Knopf im Spiel: alle Mods ansehen und einstellen", "“Mods” button in game: view and configure all mods");
		g("MENÜ", "MENU"); g("eigene Mod", "own mod"); g("keine Datei", "no file"); g("Mod entfernen", "Remove mod"); g("DATEI", "FILE");
		teil("Alle Downloads direkt von modrinth.com · nur Fabric-Mods für ", "All downloads straight from modrinth.com · only Fabric mods for ");
		teil("Nichts gefunden für Minecraft ", "Nothing found for Minecraft "); teil("Mods-Ordner: ", "Mods folder: ");
		teil(" gibt es noch nicht für Minecraft ", " isn't available yet for Minecraft "); teil(" Mio.", " M"); teil(" Tsd.", " K");
		teil("“ löschen?", "” – delete?"); teil("Löschen fehlgeschlagen: ", "Deleting failed: ");

		// ---------------------------------------------------------------- Server
		g("Deine Lieblingsserver mit Live-Status. Im Spiel findest du sie unter Mehrspieler.", "Your favorite servers with live status. In game you'll find them under Multiplayer.");
		g("Serveradresse, z. B. play.beispiel.de", "Server address, e.g. play.example.com"); g("+ HINZUFÜGEN", "+ ADD"); g("⟳ AKTUALISIEREN", "⟳ REFRESH");
		g("Abfrage wie in der Mehrspieler-Liste: Es wird nur der öffentliche Status gelesen, ohne Anmeldung.", "Same check as the multiplayer list: only the public status is read, no sign-in.");
		g("Frage Status ab …", "Checking status …"); g("Online", "Online"); g("Adresse nicht gefunden", "Address not found");
		g("Keine Antwort", "No answer"); g("Nicht erreichbar", "Not reachable");
		g("Das sieht nicht wie eine Serveradresse aus (z. B. play.beispiel.de).", "That doesn't look like a server address (e.g. play.example.com).");
		teil(" ist schon in deiner Liste.", " is already in your list."); teil(" hinzugefügt – im Spiel unter Mehrspieler.", " added – in game under Multiplayer.");
		teil(" entfernt (im Spiel bleibt er in der Liste, bis du ihn dort löschst).", " removed (in game it stays in the list until you delete it there).");
		teil("Offline · ", "Offline · ");

		// ---------------------------------------------------------------- Neuigkeiten
		g("Was neu ist im Bambus Client.", "What's new in the Bambus Client."); g("NEU", "NEW");
		g("Kosmetik im HD-Look & neue Oberfläche", "HD cosmetics & new interface");
		g("3D-Flügel: biegen sich ohne Lücken, mit Knochen, Deckfedern und Glanz – neu: Bambus", "3D wings: bend without gaps, with bones, covert feathers and shine – new: Bambus");
		g("Umhänge wehen im Wind und leuchten – neu: Polarlicht und Glut", "Capes flow in the wind and glow – new: Northern Lights and Ember");
		g("Bambus-Ladebildschirm mit Tipps beim Betreten einer Welt", "Bambus loading screen with tips when joining a world");
		g("HUD-Editor: Anzeigen rasten ein, Größe mit Ecke oder Mausrad", "HUD editor: displays snap into place, resize with the corner or mouse wheel");
		g("Neue HUD-Module: Kompass-Balken, Koordinaten mit Nether-Umrechnung, Spielzeit, Ping-Verlauf", "New HUD modules: compass bar, coordinates with Nether conversion, playtime, ping history");
		g("Neon-Benachrichtigungen, weiche Animationen und einheitliche Symbole", "Neon notifications, smooth animations and matching icons");
		g("Launcher: animierte Hintergründe, Server-Favoriten mit Live-Ping, automatische Updates", "Launcher: animated backgrounds, favorite servers with live ping, automatic updates");
		g("Das große PvP-Update", "The big PvP update");
		g("Target-HUD, Combo, Reach, W-/S-Tap, Kills, Pfeile, Item-Cooldowns, TNT-Timer", "Target HUD, combo, reach, W/S tap, kills, arrows, item cooldowns, TNT timer");
		g("Eigene Zeit und eigenes Wetter, Treffer-Partikel, Low-End-Modus", "Your own time and weather, hit particles, low-end mode");
		g("Hüte, Kill-Effekte und Pfeil-Spuren", "Hats, kill effects and arrow trails");
		g("Modul-Suche, Favoriten, 7 Farbthemen, 3 Profile, Freunde, Screenshot-Galerie", "Module search, favorites, 7 color themes, 3 profiles, friends, screenshot gallery");
		g("Flügel, Studio & Mods", "Wings, studio & mods");
		g("HD-Flügel mit Gelenk und das Kosmetik-Studio für eigene Capes und Flügel", "HD wings with a joint and the cosmetics studio for your own capes and wings");
		g("MODS-Seite mit FPS-Boost (Sodium, Lithium & Co.) und Modrinth-Suche", "MODS page with FPS boost (Sodium, Lithium & more) and Modrinth search");
		g("Bambus-Hauptmenü im Spiel", "Bambus main menu in game");
		teil(" IST DA  –  oben auf „UPDATE“ klicken", " IS HERE  –  click “UPDATE” at the top");
		teil("●  Du hast Version ", "●  You have version "); teil("  –  neue Versionen kommen automatisch", "  –  new versions arrive automatically");

		// ---------------------------------------------------------------- Einstellungen
		g("ARBEITSSPEICHER", "MEMORY"); g("ORDNER", "FOLDERS"); g("HINTERGRUND", "BACKGROUND"); g("SPRACHE", "LANGUAGE");
		g("4–6 GB reichen für die meisten Computer. Nicht mehr als die Hälfte deines RAMs wählen.", "4–6 GB is enough for most computers. Don't choose more than half of your RAM.");
		g("Bambus-Spielordner", "Bambus game folder"); g("Mods", "Mods"); g("CLIENT-EINSTELLUNGEN ZURÜCKSETZEN", "RESET CLIENT SETTINGS");
		g("AUTO-UPDATE: AN", "AUTO-UPDATE: ON"); g("AUTO-UPDATE: AUS", "AUTO-UPDATE: OFF"); g("JETZT PRÜFEN", "CHECK NOW");
		g("AUF DEN DESKTOP", "TO DESKTOP"); g("INS STARTMENÜ", "TO START MENU"); g("GITTER", "GRID"); g("DATENREGEN", "DATA RAIN");
		g("Taskleiste: Rechtsklick aufs Symbol → „Anheften“", "Taskbar: right-click the icon → “Pin”");
		g("WILLKOMMENS-SEITE", "WELCOME PAGE");
		g("Alle Bambus-Einstellungen (Module, HUD-Positionen, Kosmetik) zurücksetzen?", "Reset all Bambus settings (modules, HUD positions, cosmetics)?");
		g("Zurücksetzen", "Reset"); g("Zurückgesetzt. Starte den Launcher neu, damit alle Schalter stimmen.", "Reset done. Restart the launcher so all switches are correct.");
		teil("  ·  Automatische Updates gibt es, sobald der Client über GitHub gebaut wird.", "  ·  Automatic updates arrive once the client is built on GitHub.");
		teil("Fertig! Der Bambus Launcher liegt jetzt ", "Done! The Bambus Launcher is now "); teil("auf dem Desktop", "on the desktop");
		teil("im Startmenü", "in the start menu"); teil("Das hat nicht geklappt:", "That didn't work:");
		teil("Verknüpfungen gibt es nur unter Windows.", "Shortcuts are only available on Windows.");
		teil("Version ", "Version ");

		// ---------------------------------------------------------------- Updates
		g("Suche nach Updates …", "Checking for updates …"); g("Updates", "Updates"); g("keine Verbindung", "no connection");
		g("LAUNCHER AKTUALISIEREN", "UPDATE LAUNCHER"); g("ALLE DETAILS", "ALL DETAILS"); g("Wird geladen …", "Loading …");
		g("● NEUE VERSION", "● NEW VERSION"); g("WAS IST NEU", "WHAT'S NEW"); g("… mehr unter „Alle Details“", "… more under “All details”");
		g("Neue Funktionen im Spiel kommen automatisch. Für den neuen Launcher einmal hier klicken:", "New in-game features arrive automatically. Click here once for the new launcher:");
		g("Neue Funktionen im Spiel kommen automatisch – du musst nichts weiter tun.", "New in-game features arrive automatically – you don't need to do anything.");
		g("Die neue Version ist geöffnet: Bambus Launcher in „Programme“ ziehen und ersetzen.", "The new version is open: drag Bambus Launcher into “Applications” and replace it.");
		g("Es gibt noch kein veröffentlichtes Update.", "No update has been published yet.");
		g("Für diesen Launcher ist keine Update-Quelle eingetragen.", "No update source is set for this launcher.");
		g("Die heruntergeladene Datei ist beschädigt (Prüfsumme stimmt nicht). Bitte später noch mal versuchen.", "The downloaded file is damaged (checksum mismatch). Please try again later.");
		g("Die heruntergeladene Datei ist keine gültige Mod.", "The downloaded file is not a valid mod.");
		teil("Du hast schon die neueste Version (", "You already have the newest version ("); teil("Du hast die neueste Version (", "You have the newest version (");
		teil("Client-Update ", "Client update "); teil(" ist geladen – kommt beim nächsten SPIELEN automatisch rein.", " is downloaded – it's installed automatically the next time you PLAY.");
		teil(" ist da.", " is here."); teil("Update-Suche: ", "Update check: "); teil("Du hast ", "You have "); teil(" wird geladen …", " is downloading …");
		g("JETZT NEU STARTEN", "RESTART NOW"); g("ALLE ÄNDERUNGEN", "ALL CHANGES"); g("Update ist geladen.", "Update downloaded.");
		g("Kommt beim nächsten Öffnen von selbst – oder gleich:", "Installs itself next time you open it – or right now:");
		g("Gerade wird eingerichtet – das Update kommt beim nächsten Öffnen.", "Setup is running – the update arrives next time you open it.");
		g("Bitte den Launcher schließen und neu öffnen.", "Please close and reopen the launcher.");
		g("Keine Verbindung zum Update-Server.", "No connection to the update server."); g("Die Update-Daten sind unlesbar.", "The update data is unreadable.");
		g("Die Update-Daten sind unvollständig.", "The update data is incomplete.");
		g("Das Update ist noch nicht vollständig auf dem Server – es wird später noch mal versucht.", "The update isn't fully on the server yet – trying again later.");
		g("Die heruntergeladene Datei ist kein gültiger Launcher.", "The downloaded file is not a valid launcher.");
		g("Du hast schon die neueste Version", "You already have the newest version"); g("Du hast die neueste Version.", "You have the newest version.");
		teil("Du hast die neueste Version.", "You have the newest version."); teil("Keine Verbindung zum Update-Server.", "No connection to the update server."); teil("JETZT NEU STARTEN", "RESTART NOW"); teil("Update ist geladen.", "Update downloaded.");
		teil(" · Build ", " · Build "); teil("Update ", "Update "); teil(" (Build ", " (build ");
		teil("Das Update konnte nicht geladen werden:", "The update could not be downloaded:"); teil("GitHub antwortet gerade nicht (", "GitHub isn't responding right now (");

		// ---------------------------------------------------------------- Versions-Wahl
		g("NAME & VERSION", "NAME & VERSION"); g("VERSION WÄHLEN", "CHOOSE VERSION"); g("NAME DES PROFILS", "PROFILE NAME");
		g("ERSETZEN", "REPLACE"); g("Datei ersetzen", "Replace file"); g("gibt es schon. Ersetzen?", "already exists. Replace it?");
		g("ABSCHALTEN", "TURN OFF"); g("FREISCHALTEN", "UNLOCK"); g("EINSPIELEN", "RESTORE"); g("VORHER", "BEFORE");
		g("HEX-CODE", "HEX CODE"); g("FERTIGE FARBEN", "READY-MADE COLOURS"); g("Dokumente", "Documents"); g("Bilder", "Pictures");
		g("Eigener Ordner", "Home folder"); g("Eine Ebene höher", "One level up"); g("Ordner wird gelesen …", "Reading folder …");
		g("Dieser Ordner lässt sich nicht öffnen.", "This folder can't be opened."); g("Diesen Ort gibt es nicht.", "This place doesn't exist.");
		g("Hier sind keine passenden Dateien.", "No matching files here.");
		g("Mit gedrückter Strg-Taste wählst du mehrere aus.", "Hold Ctrl to select several.");
		g("MINECRAFT-VERSION", "MINECRAFT VERSION"); g("ERSTELLEN", "CREATE"); g("ÜBERNEHMEN", "APPLY"); g("NEUESTE", "NEWEST");
		g("✓ BAMBUS CLIENT", "✓ BAMBUS CLIENT"); g("NUR FABRIC", "FABRIC ONLY"); g("Bewährt & stabil", "Proven & stable"); g("Alle neuen Features", "All the new features");
		g("Jede Version hat eigene Mods und eigene Welten – alte Welten bleiben sicher.", "Every version has its own mods and worlds – old worlds stay safe.");
		g("Dez. 2025", "Dec 2025"); g("März 2026", "Mar 2026"); g("Apr. 2026", "Apr 2026"); g("Juni 2026", "Jun 2026"); g("Sep. 2026", "Sep 2026");
		teil(" mit Bambus Client, Fabric und deinen Mods.", " with Bambus Client, Fabric and your mods.");
		teil(" mit Fabric und deinen Mods – ohne Bambus Client.", " with Fabric and your mods – without Bambus Client.");
		teil("Den Bambus Client gibt es für Minecraft ", "Bambus Client isn't available for Minecraft ");
		teil(" noch nicht. Dieses Profil startet mit Fabric und deinen Mods.", " yet. This profile starts with Fabric and your mods.");
		teil("Der Bambus Client für Minecraft ", "The Bambus Client for Minecraft "); teil(" konnte nicht geladen werden. ", " could not be downloaded. ");
		teil("Beim ersten Start dieser Version brauchst du Internet.", "You need internet the first time you start this version.");
		teil("Bambus Client für Minecraft ", "Bambus Client for Minecraft ");
		teil("Die Update-Daten sind unvollständig.", "The update data is incomplete."); teil("Die Datei ist noch nicht vollständig auf dem Server.", "The file isn't fully on the server yet.");

		// ---------------------------------------------------------------- Microsoft
		g("MICROSOFT-KONTO", "MICROSOFT ACCOUNT"); g("MIT MICROSOFT ANMELDEN", "SIGN IN WITH MICROSOFT"); g("SEITE ÖFFNEN", "OPEN PAGE");
		g("CODE KOPIEREN", "COPY CODE"); g("ABMELDEN", "SIGN OUT"); g("SPEICHERN", "SAVE"); g("Abgemeldet.", "Signed out.");
		g("App-ID gespeichert.", "App ID saved."); g("● ANGEMELDET", "● SIGNED IN"); g("○ NICHT ANGEMELDET", "○ NOT SIGNED IN");
		g("○ NOCH NICHT FREIGESCHALTET", "○ NOT ACTIVATED YET"); g("AZURE-APP-ID (CLIENT-ID)", "AZURE APP ID (CLIENT ID)");
		g("Anmeldung nur auf der offiziellen Microsoft-Seite – Bambus sieht nie dein Passwort.", "Sign-in only on the official Microsoft page – Bambus never sees your password.");
		g("Melde dich einmal an – danach startet SPIELEN Minecraft direkt.", "Sign in once – after that PLAY starts Minecraft directly.");
		g("Ohne Anmeldung geht alles wie bisher über den offiziellen Minecraft Launcher.", "Without signing in, everything works as before via the official Minecraft Launcher.");
		g("Bis dahin startet Bambus über den offiziellen Minecraft Launcher – das funktioniert immer.", "Until then Bambus starts via the official Minecraft Launcher – that always works.");
		g("Zugangsdaten liegen nur auf diesem Computer (Benutzerordner/.bambus-launcher).", "Sign-in data stays on this computer only (user folder/.bambus-launcher).");
		g("✓  DIREKT STARTEN (ohne Minecraft Launcher)", "✓  START DIRECTLY (without Minecraft Launcher)");
		g("DIREKT STARTEN: AUS (über Minecraft Launcher)", "START DIRECTLY: OFF (via Minecraft Launcher)");
		g("Verbinde mit Microsoft …", "Connecting to Microsoft …"); g("Warte auf deine Anmeldung bei Microsoft …", "Waiting for your Microsoft sign-in …");
		g("Anmeldung fehlgeschlagen.", "Sign-in failed."); g("SPIELEN startet Minecraft jetzt direkt aus Bambus – Spiel und Java kommen frisch von Mojang.", "PLAY now starts Minecraft directly from Bambus – game and Java come fresh from Mojang.");
		teil("Angemeldet als ", "Signed in as "); teil(". Viel Spaß!", ". Have fun!"); teil("Öffne ", "Open "); teil(" und gib diesen Code ein:", " and enter this code:");

		// ---------------------------------------------------------------- Willkommen
		g("WILLKOMMEN BEI", "WELCOME TO"); g("Lass uns deinen Client in vier kurzen Schritten einrichten.", "Let's set up your client in four quick steps.");
		g("WÄHLE DEINE SPRACHE", "CHOOSE YOUR LANGUAGE"); g("DEIN MINECRAFT-NAME", "YOUR MINECRAFT NAME");
		g("Für die 3D-Vorschau mit deinem Skin. Du kannst das auch überspringen.", "For the 3D preview with your skin. You can also skip this.");
		g("Minecraft-Name, z. B. Steve", "Minecraft name, e.g. Steve"); g("DEIN LOOK", "YOUR LOOK");
		g("Hintergrund im Launcher und im Bambus-Hauptmenü", "Background in the launcher and in the Bambus main menu");
		g("Farbe der Anzeigen im Spiel", "Color of the displays in game"); g("LEISTUNG", "PERFORMANCE");
		g("Wie viel Arbeitsspeicher Minecraft bekommt", "How much memory Minecraft gets");
		g("FPS-Boost: Sodium, Lithium & Co. für flüssigeres Spielen", "FPS boost: Sodium, Lithium & more for smoother gameplay");
		g("ALLES BEREIT!", "ALL SET!"); g("Du kannst alles später unter EINSTELLUNGEN ändern.", "You can change everything later under SETTINGS.");
		g("WEITER", "NEXT"); g("ZURÜCK", "BACK"); g("ÜBERSPRINGEN", "SKIP"); g("LOS GEHT'S", "LET'S GO");
		g("Gefunden", "Found"); g("Suche …", "Searching …"); g("Nicht gefunden", "Not found"); g("empfohlen", "recommended");
		teil("Dein Computer hat ", "Your computer has "); teil(" GB Arbeitsspeicher", " GB of memory");
		g("SCHRITT", "STEP"); teil("SCHRITT ", "STEP "); teil(" VON ", " OF ");
		g("NEON", "NEON"); g("OZEAN", "OCEAN"); g("SAKURA", "SAKURA"); g("GOLD", "GOLD"); g("LILA", "PURPLE"); g("EIS", "ICE"); g("RGB", "RGB");

		teil("▶  SPIELEN", "▶  PLAY"); teil("Zuletzt geladen", "Last loaded"); teil("Dein Skin", "Your skin");
		teil("Aus deinem Minecraft-Konto", "From your Minecraft account"); teil("Standard-Skin", "Default skin");
		teil("Adresse nicht gefunden", "Address not found"); teil("Nicht erreichbar", "Not reachable"); teil("Keine Antwort", "No answer");
		g("Willkommens-Seite beim ersten Start – und der Launcher spricht jetzt auch Englisch", "Welcome page on first start – and the launcher now speaks English too");
		TEILE.sort((a, b) -> b[0].length() - a[0].length());
	}
}
