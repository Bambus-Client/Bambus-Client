package de.bambus.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * Was gerade an Musik läuft – über die Windows-Medienwiedergabe (Spotify, Browser und andere Player),
 * ohne Anmeldung und ohne Spotify Premium. Ein kleines PowerShell-Skript (assets/bambus/musik.ps1) läuft im
 * Hintergrund, solange das Musik-Modul an ist oder eine Musik-Taste gedrückt wurde.
 *
 * Nur unter Windows. Zum Testen auf anderen Systemen: -Dbambus.musik.befehl="python3 test.py".
 */
public final class Musik {

	private Musik() {}

	public static final Identifier COVER = Identifier.fromNamespaceAndPath(BambusClient.MOD_ID, "musik_cover");

	/** Aktueller Stand – wird vom Lese-Thread gesetzt, im Render-Thread gelesen. */
	public static volatile String titel = "", kuenstler = "", album = "", app = "";
	public static volatile double position, dauer;
	public static volatile boolean spielt, laeuftEtwas;
	/** Wann zuletzt Daten kamen (für eine flüssige Fortschrittsanzeige) und wann das Lied wechselte. */
	private static volatile long stand, liedWechsel;
	private static volatile boolean coverDa;
	/** Bis wann ein Druck auf Pause mehr zählt als die Meldung – der Player braucht dafür einen Moment. */
	private static volatile long pauseGiltBis;
	private static String letztesLied = "";

	// werden vom Lese-Thread und vom Spiel-Thread benutzt – darum volatile
	private static volatile Process prozess;
	private static volatile Writer eingabe;
	private static volatile long letzterStart;
	private static volatile boolean nurSpotify;
	private static volatile String fehler = "";
	/** Starts hintereinander ohne Antwort vom Skript – danach wird immer länger gewartet (15 s bis 5 min). */
	private static volatile int fehlversuche;

	public static boolean moeglich() {
		return System.getProperty("bambus.musik.befehl") != null
				|| System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
	}

	public static boolean coverDa() {
		return coverDa && laeuftEtwas;
	}

	public static String fehler() {
		return fehler;
	}

	/** Position in Sekunden, zwischen zwei Meldungen weitergerechnet. */
	public static double positionJetzt() {
		double p = position;
		if (spielt && stand > 0) p += (System.currentTimeMillis() - stand) / 1000.0;
		return dauer > 0 ? Math.min(p, dauer) : p;
	}

	/** Millisekunden seit dem letzten Liedwechsel (für „nur beim Songwechsel einblenden“). */
	public static long seitWechsel() {
		return liedWechsel == 0 ? Long.MAX_VALUE : System.currentTimeMillis() - liedWechsel;
	}

	// ================================================================ Steuerung

	/** Pause oder weiterspielen. Die Anzeige wechselt sofort, das Skript bestätigt kurz danach. */
	public static void pause() {
		befehl("pause");
		if (!laeuftEtwas) return;
		position = positionJetzt();
		stand = System.currentTimeMillis();
		pauseGiltBis = stand + 1500;
		spielt = !spielt;
	}

	public static void weiter() { befehl("weiter"); }
	public static void zurueck() { befehl("zurueck"); }

	/** An eine Stelle im Lied springen (Sekunden). */
	public static void springe(double sekunden) {
		befehl(String.format(Locale.ROOT, "springe %.1f", sekunden));
		position = sekunden;   // sofort anzeigen, das Skript bestätigt mit der nächsten Meldung
		stand = System.currentTimeMillis();
	}

	/** Nur Spotify anzeigen (sonst, was Windows gerade als aktive Wiedergabe meldet). */
	public static void nurSpotify(boolean an) {
		if (an != nurSpotify) {
			nurSpotify = an;
			if (laeuft()) befehl(an ? "modus spotify" : "modus alle");
		}
	}

	private static synchronized void befehl(String text) {
		if (!laeuft()) starte();
		if (eingabe == null) return;
		try {
			eingabe.write(text + "\n");
			eingabe.flush();
		} catch (Exception e) {
			stoppe();
		}
	}

	// ================================================================ Hintergrund-Skript

	private static boolean laeuft() {
		return prozess != null && prozess.isAlive();
	}

	/** Jeden Tick: Skript starten, solange es gebraucht wird – sonst beenden. */
	public static void tick(boolean gebraucht) {
		if (gebraucht && !laeuft() && moeglich() && System.currentTimeMillis() - letzterStart > wartezeit()) {
			starte();
		} else if (!gebraucht && laeuft() && System.currentTimeMillis() - letzterStart > 30_000) {
			stoppe();   // Modul aus: nach einer Weile beenden (Musik-Tasten starten es bei Bedarf neu)
		}
	}

	/** Wartezeit bis zum nächsten Startversuch: 15 s, nach Fehlschlägen 30 s, 1, 2, 4 und höchstens 5 Minuten. */
	private static long wartezeit() {
		return Math.min(300_000L, 15_000L << Math.min(fehlversuche, 5));
	}

	private static synchronized void starte() {
		if (laeuft() || !moeglich()) return;
		letzterStart = System.currentTimeMillis();
		fehlversuche++;   // zählt zurück auf 0, sobald das Skript sich meldet
		try {
			List<String> befehl = new ArrayList<>();
			String test = System.getProperty("bambus.musik.befehl");
			if (test != null) {
				for (String teil : test.split(" ")) befehl.add(teil);
			} else {
				String skript;
				try (InputStream in = Musik.class.getResourceAsStream("/assets/bambus/musik.ps1")) {
					// ohne Kommentare und Leerzeilen: Windows erlaubt höchstens 32767 Zeichen im Befehl
					skript = new String(in.readAllBytes(), StandardCharsets.UTF_8).lines()
							.filter(z -> !z.isBlank() && !z.stripLeading().startsWith("#")).collect(Collectors.joining("\n"));
				}
				String kodiert = Base64.getEncoder().encodeToString(skript.getBytes(StandardCharsets.UTF_16LE));
				befehl.addAll(List.of("powershell.exe", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass",
						"-WindowStyle", "Hidden", "-EncodedCommand", kodiert));
			}
			ProcessBuilder pb = new ProcessBuilder(befehl);
			pb.redirectErrorStream(true);
			prozess = pb.start();
			eingabe = new OutputStreamWriter(prozess.getOutputStream(), StandardCharsets.UTF_8);
			if (nurSpotify) {
				eingabe.write("modus spotify\n");
				eingabe.flush();
			}
			Process p = prozess;
			Thread leser = new Thread(() -> lies(p), "Bambus-Musik");
			leser.setDaemon(true);
			leser.start();
			fehler = "";
			BambusClient.LOGGER.info("[Musik] Hintergrund-Abfrage gestartet");
		} catch (Exception e) {
			fehler = "Musik-Anzeige konnte nicht starten: " + e.getMessage();
			BambusClient.LOGGER.warn("Musik-Anzeige nicht gestartet: {}", e.toString());
			prozess = null;
			eingabe = null;
		}
	}

	public static synchronized void stoppe() {
		try {
			if (eingabe != null) eingabe.close();   // das Skript beendet sich, wenn die Eingabe zu ist
		} catch (Exception ignoriert) {
			// schon zu
		}
		if (prozess != null) prozess.destroy();
		prozess = null;
		eingabe = null;
		laeuftEtwas = false;
	}

	private static void lies(Process p) {
		int meldungen = 0;
		String letzteMeldung = "";
		try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
			String zeile;
			while ((zeile = r.readLine()) != null) {
				zeile = zeile.trim();
				if (zeile.isEmpty()) continue;
				if (!zeile.startsWith("{")) {   // Meldung von PowerShell (meist ein Fehler) – ins Log
					letzteMeldung = zeile;
					if (meldungen++ < 20) BambusClient.LOGGER.warn("[Musik] {}", zeile);
					continue;
				}
				try {
					verarbeite(JsonParser.parseString(zeile).getAsJsonObject());
				} catch (Exception e) {
					BambusClient.LOGGER.warn("[Musik] Unlesbare Zeile: {}", zeile);
				}
			}
		} catch (Exception ignoriert) {
			// Prozess beendet
		}
		laeuftEtwas = false;
		try {
			int code = p.waitFor();
			if (code != 0 && fehler.isEmpty() && p == prozess) {   // absichtlich beendet (stoppe) ist kein Fehler
				fehler = letzteMeldung.isEmpty() ? "Musik-Skript beendet (Code " + code + ")" : letzteMeldung;
			}
			BambusClient.LOGGER.info("[Musik] Skript beendet mit Code {}{}", code, fehler.isEmpty() ? "" : " – " + fehler);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	private static void verarbeite(JsonObject o) {
		fehlversuche = 0;   // das Skript läuft und antwortet
		if (o.has("bereit")) {
			fehler = "";
			BambusClient.LOGGER.info("[Musik] Windows-Medienwiedergabe verbunden");
			return;
		}
		if (o.has("fehler")) {
			fehler = text(o, "fehler");
			BambusClient.LOGGER.warn("[Musik] {}", fehler);
			return;
		}
		if (o.has("hinweis")) {   // Kleinigkeit (z. B. Cover nicht lesbar) – die Anzeige läuft weiter
			BambusClient.LOGGER.warn("[Musik] {}", text(o, "hinweis"));
			return;
		}
		if (o.has("leer")) {
			laeuftEtwas = false;
			return;
		}
		titel = text(o, "titel");
		kuenstler = text(o, "kuenstler");
		album = text(o, "album");
		app = text(o, "app");
		dauer = o.has("dauer") ? o.get("dauer").getAsDouble() : 0;
		boolean gemeldet = o.has("spielt") && o.get("spielt").getAsBoolean();
		if (gemeldet == spielt || System.currentTimeMillis() >= pauseGiltBis) {
			position = o.has("position") ? o.get("position").getAsDouble() : 0;
			spielt = gemeldet;
			stand = System.currentTimeMillis();
		}
		laeuftEtwas = !titel.isEmpty();
		fehler = "";
		String lied = titel + "|" + kuenstler;
		if (!lied.equals(letztesLied)) {
			letztesLied = lied;
			liedWechsel = System.currentTimeMillis();
		}
		if (o.has("cover")) {
			String b64 = text(o, "cover");
			if (b64.isEmpty()) {
				coverDa = false;
			} else {
				byte[] bild = Base64.getDecoder().decode(b64);
				Minecraft.getInstance().execute(() -> ladeCover(bild));
			}
		}
	}

	/** Im Render-Thread: Cover als Textur hochladen (die alte wird dabei ersetzt). */
	private static void ladeCover(byte[] png) {
		try {
			NativeImage bild = NativeImage.read(png);
			Minecraft.getInstance().getTextureManager().register(COVER, new DynamicTexture(() -> "bambus-musik-cover", bild));
			coverDa = true;
		} catch (Exception e) {
			coverDa = false;
		}
	}

	private static String text(JsonObject o, String name) {
		return o.has(name) && !o.get(name).isJsonNull() ? o.get(name).getAsString() : "";
	}

	/** Zeit als m:ss. */
	public static String zeit(double sekunden) {
		int s = (int) Math.max(0, sekunden);
		return (s / 60) + ":" + String.format("%02d", s % 60);
	}
}
