package de.bambus.launcher;

import de.bambus.mods.FehlendeKlasse;

import java.io.IOException;
import java.nio.channels.SeekableByteChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Sucht, woran der letzte Start oder Absturz lag, und übersetzt es in einen klaren Satz.
 *
 * <p>Gelesen werden der neueste Bericht in <code>crash-reports</code>, ein Java-Absturzbericht
 * (<code>hs_err_pid*.log</code>) und <code>logs/latest.log</code> – Letzteres, weil Fabric Fehler beim Hochfahren
 * (z. B. eine Mod, die einen neueren Fabric Loader verlangt) nur dort meldet und keinen Absturzbericht schreibt.
 * Wo es geht, wird die verursachende Mod genannt, damit der Launcher sie auf Knopfdruck abschalten kann.</p>
 */
final class Absturzhilfe {

	static final class Befund {
		Path datei;
		long wann;
		String ueberschrift = "";
		String erklaerung = "";
		String rat = "";
		boolean gefunden;
		/** Die Zeilen, an denen man es erkennt (nur bei der Log-Datei; sonst steht der Anfang des Berichts da). */
		String auszug = "";
		/** Id und Name der Mod, die den Fehler verursacht hat (null = unbekannt). */
		String modId, modName;
		/** Klasse aus einer Bibliothek, die {@link #modId} beim Absturz fehlte (null = daran lag es nicht). */
		String klasse;
	}

	/** {Suchtext im Bericht, Überschrift, Erklärung, Was tun} – von oben nach unten geprüft. */
	private static final String[][] MUSTER = {
			{"outofmemoryerror", "Der Arbeitsspeicher war voll",
					"Minecraft hat mehr Speicher gebraucht, als ihm zugeteilt war.",
					"Unter EINSTELLUNGEN mehr Arbeitsspeicher wählen (aber nie mehr als die Hälfte vom RAM deines Computers). Helfen auch weniger Mods und eine kleinere Sichtweite."},
			{"a fatal error has been detected by the java runtime", "Java ist abgestürzt",
					"Die Java-Maschine selbst ist ausgestiegen – meist wegen des Grafiktreibers oder zu wenig Speicher.",
					"Grafiktreiber aktualisieren und den Computer neu starten. Hilft das nicht, die zuletzt hinzugefügte Mod abschalten."},
			{"unrecognized vm option", "Eine Java-Einstellung wird nicht verstanden",
					"Das Profil gibt Java einen Schalter mit, den diese Java nicht kennt – meist, weil Minecraft nicht mit der Bambus-Java gestartet wurde.",
					"Im Bambus Launcher einmal SPIELEN drücken: Er richtet die Bambus-Java und das Profil neu ein."},
			{"could not create the java virtual machine", "Java ließ sich nicht starten",
					"Java konnte nicht hochfahren – häufig, weil mehr Arbeitsspeicher eingestellt ist, als der Computer frei hat.",
					"Unter EINSTELLUNGEN weniger Arbeitsspeicher wählen und noch einmal starten."},
			{"error occurred during initialization of vm", "Java ließ sich nicht starten",
					"Java konnte nicht hochfahren – häufig, weil mehr Arbeitsspeicher eingestellt ist, als der Computer frei hat.",
					"Unter EINSTELLUNGEN weniger Arbeitsspeicher wählen und noch einmal starten."},
			{"no space left on device", "Die Festplatte ist voll",
					"Auf dem Computer war kein Platz mehr, um Dateien zu schreiben.",
					"Platz schaffen und noch einmal starten."},
			{"incompatible mod set", "Eine Mod passt nicht zur Minecraft-Version",
					"Mindestens eine Mod im Profil ist für eine andere Minecraft-Version gebaut.",
					"Unter PROFILE schauen, welche Version das Profil spielt, und die Mods passend dazu wählen. Der Bericht nennt die Mod meist beim Namen."},
			{"requires version", "Eine Mod braucht etwas anderes",
					"Eine Mod verlangt eine bestimmte Version von Fabric, der Fabric API oder einer anderen Mod.",
					"Die verlangte Mod ergänzen oder die Mod entfernen, die sie braucht."},
			{"incompatible mods found", "Die Mods passen nicht zusammen",
					"Mindestens eine Mod im Profil fehlt, ist doppelt da oder verträgt sich nicht mit einer anderen.",
					"Unter PROFILE das Profil öffnen und MODS PRÜFEN drücken."},
			{"unsupportedclassversionerror", "Java ist zu alt",
					"Minecraft braucht ein neueres Java, als auf dem Computer installiert ist.",
					"Minecraft einmal über den offiziellen Launcher starten – er bringt das passende Java mit."},
			{"mixin apply", "Zwei Mods vertragen sich nicht",
					"Zwei Mods wollten dieselbe Stelle im Spiel verändern.",
					"Die zuletzt hinzugefügte Mod entfernen und noch einmal starten. So findet man die Störenfried-Mod Stück für Stück."},
			{"pixel format not accelerated", "Die Grafikkarte macht Ärger",
					"Minecraft konnte kein Fenster zum Zeichnen bekommen.",
					"Grafiktreiber aktualisieren und den Computer neu starten."},
			{"failed to create window", "Es ging kein Fenster auf",
					"Das Spiel konnte sein Fenster nicht öffnen – meist liegt es am Grafiktreiber.",
					"Grafiktreiber aktualisieren und den Computer neu starten."},
			{"could not execute entrypoint", "Eine Mod ist beim Start gestolpert",
					"Eine Mod hat sich beim Hochfahren verabschiedet.",
					"Der Bericht nennt die Mod. Sie unter PROFILE abschalten und schauen, ob es dann läuft."},
			{"java.lang.nullpointerexception", "Im Spiel ist etwas schiefgelaufen",
					"Eine Stelle im Spiel oder in einer Mod hat etwas erwartet, das nicht da war.",
					"Meist hilft es, die zuletzt hinzugefügte Mod zu entfernen. Hilft das nicht, schick den Bericht weiter."},
	};

	private Absturzhilfe() {}

	/** Ein Bericht, der in Frage kommt – der neueste zuerst. */
	private static final class Quelle {
		final Path datei;
		final long wann;
		final boolean log;

		Quelle(Path datei, boolean log) {
			this.datei = datei;
			this.log = log;
			this.wann = datei.toFile().lastModified();
		}
	}

	/** Woran lag der letzte Fehler? Der Befund hat gefunden = false, wenn nichts auffällt. */
	static Befund letzter(Path startOrdner) {
		List<Quelle> quellen = new ArrayList<>();
		Path crash = neuester(startOrdner.resolve("crash-reports"), "", ".txt");
		if (crash != null) quellen.add(new Quelle(crash, false));
		Path jvm = neuester(startOrdner, "hs_err_pid", ".log");
		if (jvm != null) quellen.add(new Quelle(jvm, false));
		Path log = startOrdner.resolve("logs").resolve("latest.log");
		if (Files.isRegularFile(log)) quellen.add(new Quelle(log, true));
		quellen.sort((x, y) -> Long.compare(y.wann, x.wann));
		for (Quelle q : quellen) {
			Befund b = untersuche(q);
			if (b.gefunden) return b;
		}
		return new Befund();
	}

	/** Daran erkennt man, dass Minecraft wegen der Mods gar nicht erst hochgefahren ist. */
	private static final String[] STARTFEHLER = {"incompatible mod set", "incompatible mods found", "modresolutionexception",
			"could not execute entrypoint", "mixin apply for mod"};

	/**
	 * So lange muss die Datei unverändert sein – dann ist sie fertig geschrieben. Nach einem Absturzbericht braucht der
	 * Startschutz im Spiel einen Moment, um sich zu melden; bricht Fabric ab, läuft er noch gar nicht.
	 */
	private static final int RUHE_LOG_MS = 500, RUHE_BERICHT_MS = 1200;

	/** Was der Startwächter zuletzt gelesen hat (Datei → Stand), damit er nichts zweimal untersucht. */
	private static final Map<Path, Stand> GESEHEN = new HashMap<>();

	private static final class Stand {
		long groesse = -1, geaendert, seit;
		boolean untersucht;
		int inhalt;
	}

	/** Ist Minecraft nach diesem Zeitpunkt wegen einer Mod nicht gestartet? Sonst null. Jeder Bericht zählt nur einmal. */
	static synchronized Befund startfehler(Path startOrdner, long seit) {
		Befund neuester = null;
		Path crash = neuester(startOrdner.resolve("crash-reports"), "", ".txt");
		if (crash != null && !startschutzArbeitet(startOrdner, crash)) neuester = startfehlerIn(new Quelle(crash, false), seit);
		Path log = startOrdner.resolve("logs").resolve("latest.log");
		Befund b = Files.isRegularFile(log) ? startfehlerIn(new Quelle(log, true), seit) : null;
		return b != null && (neuester == null || b.wann > neuester.wann) ? b : neuester;
	}

	private static Befund startfehlerIn(Quelle q, long seit) {
		if (q.wann <= seit || !fertig(q)) return null;
		String text = lies(q.datei), klein = text.toLowerCase(Locale.ROOT);
		Stand s = GESEHEN.get(q.datei);
		s.untersucht = true;
		if (s.inhalt == text.hashCode()) return null;   // nur neu gestempelt, z. B. beim Schließen von Fabrics Fehlerfenster
		s.inhalt = text.hashCode();
		// Im Protokoll zählt nur Fabrics Abbruch; Mixin-Warnungen stehen dort auch, wenn das Spiel läuft
		for (int i = 0; i < (q.log ? 3 : STARTFEHLER.length); i++) {
			if (!klein.contains(STARTFEHLER[i])) continue;
			Befund b = untersuche(q);
			return b.gefunden ? b : null;
		}
		return null;
	}

	/**
	 * Wird die Datei nicht mehr größer, und ist dieser Stand noch nicht untersucht? Gefragt wird die geöffnete Datei:
	 * Solange Minecraft sie offen hält, zeigt Windows im Ordner noch die alte Größe und Zeit.
	 */
	private static boolean fertig(Quelle q) {
		long groesse;
		try (SeekableByteChannel k = Files.newByteChannel(q.datei)) {
			groesse = k.size();
		} catch (IOException e) {
			return false;
		}
		long jetzt = System.currentTimeMillis();
		Stand s = GESEHEN.computeIfAbsent(q.datei, d -> new Stand());
		if (s.groesse != groesse || s.geaendert != q.wann) {
			s.groesse = groesse;
			s.geaendert = q.wann;
			s.seit = jetzt;
			s.untersucht = false;
		}
		return !s.untersucht && jetzt - s.seit >= (q.log ? RUHE_LOG_MS : RUHE_BERICHT_MS);
	}

	/** Räumt gerade (oder schon fertig) der Startschutz im Spiel hinter diesem Absturz auf? Dann hält sich der Launcher heraus. */
	private static boolean startschutzArbeitet(Path startOrdner, Path bericht) {
		Path zeichen = startOrdner.resolve("config").resolve("bambus").resolve("neustart").resolve("rettung.txt");
		return zeichen.toFile().lastModified() >= bericht.toFile().lastModified();
	}

	private static Path neuester(Path ordner, String anfang, String ende) {
		if (!Files.isDirectory(ordner)) return null;
		try (Stream<Path> s = Files.list(ordner)) {
			return s.filter(p -> p.getFileName().toString().startsWith(anfang) && p.getFileName().toString().endsWith(ende))
					.max(Comparator.comparingLong(p -> p.toFile().lastModified()))
					.orElse(null);
		} catch (IOException e) {
			return null;
		}
	}

	private static String lies(Path p) {
		try (java.io.InputStream in = Files.newInputStream(p)) {
			byte[] alles = new byte[200_000];
			int n = 0, r;
			while (n < alles.length && (r = in.read(alles, n, alles.length - n)) > 0) n += r;
			return new String(alles, 0, n, StandardCharsets.UTF_8);
		} catch (IOException e) {
			return "";
		}
	}

	private static Befund untersuche(Quelle q) {
		Befund b = new Befund();
		String text = lies(q.datei);
		if (text.isEmpty()) return b;
		String klein = text.toLowerCase(Locale.ROOT);
		b.datei = q.datei;
		b.wann = q.wann;
		boolean bekannt = deute(b, klein, q.log);
		// In der Log-Datei zählt nur ein bekannter Fehler – sonst stünde nach jedem normalen Start ein „Absturz“ da.
		if (q.log && !bekannt) return new Befund();
		b.gefunden = true;
		fabricDetails(b, text, klein);
		if (b.modId == null) verdaechtige(b, text);
		if (b.modId != null && keineEchteMod(b.modId)) {
			b.modId = null;   // Minecraft, Fabric und der Bambus Client schaltet man nicht ab
			b.modName = null;
		}
		b.klasse = q.log || b.modId == null ? null : FehlendeKlasse.aus(text);
		if (b.klasse != null) {
			b.ueberschrift = "Einer Mod fehlt eine Bibliothek";
			b.erklaerung = "„" + (b.modName != null ? b.modName : b.modId) + "“ braucht eine andere Mod, hat das aber nicht angegeben. Gefehlt hat: " + b.klasse;
			b.rat = "Oben „MODS PRÜFEN“ drücken: Der Launcher sucht die fehlende Mod und installiert sie.";
		}
		if (b.modId != null && b.rat.indexOf('„') < 0) {
			b.rat += " Die verdächtige Mod: „" + (b.modName != null ? b.modName : b.modId)
					+ "“ – unten lässt sie sich mit einem Klick abschalten.";
		}
		if (q.log) b.auszug = ausschnitt(text, klein);
		return b;
	}

	/** Setzt Überschrift, Erklärung und Rat. Gibt zurück, ob ein bekannter Fehler erkannt wurde. */
	private static boolean deute(Befund b, String text, boolean log) {
		for (String[] m : MUSTER) {
			if (log && m[0].equals("java.lang.nullpointerexception")) continue;   // zu allgemein für eine Log-Datei
			if (text.contains(m[0])) {
				b.ueberschrift = m[1];
				b.erklaerung = m[2];
				b.rat = m[3];
				return true;
			}
		}
		b.ueberschrift = "Unbekannter Fehler";
		b.erklaerung = "Diesen Fehler kenne ich noch nicht.";
		b.rat = "Öffne den Bericht und schick die ersten 20 Zeilen weiter – daraus lässt sich fast immer erkennen, woran es lag.";
		return false;
	}

	// ---------------------------------------------------------------- Fabric-Meldung

	private static final Pattern FABRIC_ZEILE = Pattern.compile(
			"[Mm]od '(.+?)' \\((.+?)\\) (\\S+) requires (.+?) of (.+?), (?:which is missing|but only the wrong version is present: (.+?))[!.]?\\s*$");
	private static final Pattern FABRIC_MOD = Pattern.compile("[Mm]od '(.+?)' \\(([^)]+)\\)");

	/**
	 * Fabric nennt beim Hochfahren selbst, welche Mod woran scheitert („Mod 'X' (x) requires …“). Die Zeilen
	 * werden übersetzt; die erste genannte Mod gilt als Verursacher.
	 */
	private static void fabricDetails(Befund b, String text, String klein) {
		int i = klein.indexOf("incompatible mod set");
		if (i < 0) i = klein.indexOf("modresolutionexception");
		if (i < 0) return;
		String bereich = text.substring(i, Math.min(text.length(), i + 8000));
		List<String> saetze = new ArrayList<>();
		String ersteId = null, ersterName = null;
		for (String zeile : bereich.split("\r?\n")) {
			Matcher m = FABRIC_ZEILE.matcher(zeile.trim());
			if (!m.find()) continue;
			if (ersteId == null) {
				ersteId = m.group(2).trim();
				ersterName = m.group(1).trim();
			}
			String ziel = m.group(5).replaceAll("^mod ", "").replace("'", "").trim();
			String version = m.group(4).trim();
			String v = "";
			if (!version.startsWith("any version")) {
				v = " (Version " + version.replaceFirst("^version ", "").replace(" or later", " oder neuer")
						.replace(" or earlier", " oder älter") + ")";
			}
			String ende = m.group(6) != null ? " – vorhanden ist nur " + m.group(6).trim() + "." : " – die fehlt.";
			String satz = "„" + m.group(1).trim() + "“ braucht " + ziel + v + ende;
			if (!saetze.contains(satz) && saetze.size() < 4) saetze.add(satz);
		}
		if (saetze.isEmpty()) {   // Fabric nennt nur eine Mod, ohne die genaue Zeile
			Matcher m = FABRIC_MOD.matcher(bereich);
			if (m.find()) {
				ersteId = m.group(2).trim();
				ersterName = m.group(1).trim();
			}
			if (ersteId == null) return;
			b.ueberschrift = "Eine Mod passt nicht zu den anderen";
			b.erklaerung = "Fabric hat den Start abgebrochen und nennt dabei „" + ersterName + "“.";
		} else {
			b.ueberschrift = "Eine Mod passt nicht zu den anderen";
			b.erklaerung = "Minecraft startet nicht, weil: " + String.join(" ", saetze);
		}
		b.rat = "Unten „MODS PRÜFEN“ drücken: Der Launcher sucht eine passende Version oder schaltet die Mod ab.";
		b.modId = ersteId;
		b.modName = ersterName;
	}

	private static final Pattern VERDAECHTIG = Pattern.compile("Suspected Mods?:\\s*([^\\r\\n]+)");
	private static final Pattern MIXIN_MOD = Pattern.compile("(?i)mixin apply for mod (\\S+) failed");
	private static final Pattern EINSTIEG = Pattern.compile("(?i)provided by '([^']+)'");

	private static boolean keineEchteMod(String id) {
		return id.equals("minecraft") || id.equals("java") || id.equals("fabricloader") || id.equals("fabric-loader")
				|| id.equals("fabric") || id.equals("fabric-api") || id.equals("bambus") || id.equals("bambus-client") || id.equals("mixinextras");
	}

	/** Verdächtige Mod aus einem Absturzbericht oder einer Log-Datei: „Suspected Mods“, Mixin-Fehler, Einstiegspunkt. */
	private static void verdaechtige(Befund b, String text) {
		Matcher m = VERDAECHTIG.matcher(text);
		if (m.find()) {
			Matcher id = Pattern.compile("([^,()]+?)\\s*\\(([^)]+)\\)").matcher(m.group(1));
			while (id.find()) {
				String i = id.group(2).trim();
				if (keineEchteMod(i)) continue;
				b.modId = i;
				b.modName = id.group(1).trim();
				return;
			}
		}
		m = MIXIN_MOD.matcher(text);
		if (m.find()) {
			b.modId = m.group(1).trim();
			return;
		}
		m = EINSTIEG.matcher(text);
		if (m.find()) b.modId = m.group(1).trim();
	}

	/** Die Zeilen um den ersten erkannten Fehler in einer Log-Datei. */
	private static String ausschnitt(String text, String klein) {
		int treffer = -1;
		for (String[] m : MUSTER) {
			if (m[0].equals("java.lang.nullpointerexception")) continue;
			int i = klein.indexOf(m[0]);
			if (i >= 0 && (treffer < 0 || i < treffer)) treffer = i;
		}
		int i = klein.indexOf("incompatible mod set");
		if (i >= 0 && (treffer < 0 || i < treffer)) treffer = i;
		if (treffer < 0) return "";
		int start = text.lastIndexOf('\n', Math.max(0, treffer - 1));
		start = start < 0 ? 0 : start + 1;
		StringBuilder sb = new StringBuilder();
		int zeilen = 0;
		for (String z : text.substring(start).split("\r?\n")) {
			if (zeilen++ >= 40) break;
			sb.append(z).append('\n');
		}
		return sb.toString();
	}

	/** Die ersten Zeilen des Berichts, für die Anzeige im Launcher. */
	static String anfang(Path datei, int zeilen) {
		try {
			StringBuilder sb = new StringBuilder();
			int i = 0;
			for (String z : Files.readAllLines(datei, StandardCharsets.UTF_8)) {
				if (i++ >= zeilen) break;
				sb.append(z).append('\n');
			}
			return sb.toString();
		} catch (IOException e) {
			return "";
		}
	}
}
