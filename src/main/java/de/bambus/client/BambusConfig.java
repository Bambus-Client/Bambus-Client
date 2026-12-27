package de.bambus.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

public class BambusConfig {

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public static class ModulPos {
		public boolean an = true;
		public int x;
		public int y;
		public float groesse = 1f;
		public Map<String, Boolean> optionen = new LinkedHashMap<>();

		public ModulPos() {}

		public ModulPos(int x, int y) {
			this.x = x;
			this.y = y;
		}
	}

	public boolean hudAn = true;
	public Map<String, ModulPos> module = new LinkedHashMap<>();

	public boolean toggleSprint = false;
	public boolean toggleSneak = false;
	public boolean scrollZoom = true;
	public boolean freelook = true;
	public boolean fullbright = false;
	public boolean capeAn = true;
	public boolean bambusHauptmenue = true;
	public boolean neuesDesign = true;
	public boolean bambusPausenmenue = true;
	public String letzterServer = "";
	public boolean startMehrspieler = false;

	public boolean scoreboardAn = true;
	public int scoreboardGroesse = 100;
	public boolean bossbarAn = true;
	public int bossbarGroesse = 100;
	public int tablisteGroesse = 100;
	public int chatGroesse = 100;

	public int thema = 0;
	public boolean verlauf = true;
	public boolean menueAnimation = true;
	public boolean hinweise = true;
	public boolean ladebildschirm = true;
	public String menueStil = "bambus";
	public String sprache = "auto";
	public int musikDurchsicht = 70;
	public int musikSchriftInsel = 1;
	public int musikSchriftWoerter = 2;
	public String emoteRad = de.bambus.client.emote.Emotes.STANDARD_RAD;
	public boolean emoteMusik = true;
	public int musikWoerterTempo = 2;
	public int musikWoerterOrt = 0;
	public String menueHintergrund = "bambuswald";
	public boolean waldEingefuehrt = false;
	public String letzteVersion = "";
	public java.util.List<String> serverFavoriten = new java.util.ArrayList<>();
	public java.util.List<String> favoriten = new java.util.ArrayList<>();
	public boolean serverMenue = true;
	public java.util.List<String> serverSterne = new java.util.ArrayList<>();

	public java.util.List<String> freunde = new java.util.ArrayList<>();
	public boolean freundHinweis = true;
	public boolean freundSchutz = false;
	public boolean autoScreenshot = false;
	public boolean discordAn = false;
	public boolean helferAn = true;

	public boolean texturenAn = true;
	public boolean lowFire = false;
	public int lowFireStaerke = 30;
	public boolean lowShield = false;
	public int lowShieldStaerke = 30;
	public boolean sideShield = false;
	public int sideShieldDrehung = 60;
	public boolean shortSword = false;
	public int shortSwordGroesse = 70;
	public boolean keinKuerbisOverlay = false;
	public boolean klaresWasser = false;
	public String discordAppId = "";

	public boolean gegnerLebenZahl = false;

	public int zeitModus = 0;
	public int wetterModus = 0;
	public boolean trefferPartikel = true;
	public boolean lowEnd = false;
	public int[] lowEndAlt = null;
	public boolean turbo = false;
	public boolean turboAuto = true;
	public int turboZiel = 0;
	public int turboMin = 60, turboFest = 75;
	public boolean turboMobs = true;

	public int punkte = 0;
	public int punkteGesamt = 0;
	public int streak = 0;
	public String letzterTag = "";
	public int letzterBonus = 0;
	public String questTag = "";
	public String questFertig = "";
	public String erfolge = "";
	public String shop = "";
	public String farbenGesehen = "";
	public int helferFragen = 0;
	public int spielminuten = 0;
	public String spielTag = "";
	public int spielBonusHeute = 0;
	public String spielVerlauf = "";
	public java.util.List<String> wegpunkte = new java.util.ArrayList<>();
	public boolean wegpunkteImKompass = true;
	public java.util.Map<String, Integer> serverProfile = new java.util.LinkedHashMap<>();
	public String sortierRegel = "art";
	public String hartTag = "";
	public String hartFertig = "";
	public String hartStand = "";
	public String hartStufe = "";
	public boolean kosmetikUmgestellt = false;

	public String capeDesign = "bambus";
	public String partikel = "aus";
	public String fluegel = "aus";
	public boolean fluegelBlock = false;
	public String hut = "aus";
	public String killEffekt = "aus";
	public String spur = "aus";

	public boolean fadenkreuzAn = false;
	public int fadenkreuzForm = 0;
	public int fadenkreuzFarbe = 0;
	public int fadenkreuzGroesse = 4;
	public int fadenkreuzDicke = 1;
	public int fadenkreuzLuecke = 2;
	public int fadenkreuzRand = 2;
	public int fadenkreuzDeckkraft = 100;
	public Boolean fadenkreuzPunkt = null;
	public boolean fadenkreuzBewegt = false;
	public boolean fadenkreuzTreffer = true;
	public int fadenkreuzZiel = 3;
	public int fadenkreuzLadung = 1;

	public ModulPos modul(String id, int stdX, int stdY, boolean stdAn) {
		return module.computeIfAbsent(id, k -> {
			ModulPos p = new ModulPos(stdX, stdY);
			p.an = stdAn;
			return p;
		});
	}

	public static BambusConfig ausJson(String json) {
		try {
			BambusConfig c = GSON.fromJson(json, BambusConfig.class);
			if (c != null && c.module == null) {
				c.module = new LinkedHashMap<>();
			}
			if (c != null && c.favoriten == null) c.favoriten = new java.util.ArrayList<>();
			if (c != null && c.freunde == null) c.freunde = new java.util.ArrayList<>();
			return c;
		} catch (Exception e) {
			return null;
		}
	}

	public String alsJson() {
		return GSON.toJson(this);
	}

	private static Path datei() {
		return FabricLoader.getInstance().getConfigDir().resolve("bambus.json");
	}

	private static volatile long bekannteAenderung = Long.MIN_VALUE;
	private static final Object SCHLOSS = new Object();

	public static BambusConfig laden() {
		Path p = datei();
		if (!Files.exists(p)) {
			return new BambusConfig();
		}
		for (int versuch = 0; versuch < 4; versuch++) {
			BambusConfig c = lesen(p);
			if (c != null) return c;
			try {
				Thread.sleep(40);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				break;
			}
		}
		try {
			Path sicherung = p.resolveSibling("bambus.json.kaputt-" + java.time.LocalDateTime.now()
					.format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")));
			Files.copy(p, sicherung, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
			System.err.println("[Bambus] bambus.json war unlesbar – gesichert als " + sicherung.getFileName());
		} catch (Exception e) {
			System.err.println("[Bambus] Einstellungen konnten nicht gelesen werden: " + e);
		}
		return new BambusConfig();
	}

	private static BambusConfig lesen(Path p) {
		synchronized (SCHLOSS) {
			try {
				long zeit = aenderungszeit();
				BambusConfig c;
				try (Reader r = Files.newBufferedReader(p, StandardCharsets.UTF_8)) {
					c = GSON.fromJson(r, BambusConfig.class);
				}
				if (c == null) return null;
				if (c.module == null) c.module = new LinkedHashMap<>();
				if (c.favoriten == null) c.favoriten = new java.util.ArrayList<>();
				if (c.freunde == null) c.freunde = new java.util.ArrayList<>();
				bekannteAenderung = zeit;
				return c;
			} catch (Exception e) {
				return null;
			}
		}
	}

	public static BambusConfig vonAussenGeaendert() {
		long t = aenderungszeit();
		if (t == -1 || t == bekannteAenderung) return null;
		BambusConfig neu = lesen(datei());
		if (neu == null) bekannteAenderung = t;
		return neu;
	}

	private static long aenderungszeit() {
		try {
			return Files.getLastModifiedTime(datei()).toMillis() * 31 + Files.size(datei());
		} catch (Exception e) {
			return -1;
		}
	}

	static void schreibeSicher(Path ziel, String text) throws java.io.IOException {
		Files.createDirectories(ziel.getParent());
		Path tmp = ziel.resolveSibling(ziel.getFileName() + ".speichern");
		Files.writeString(tmp, text, StandardCharsets.UTF_8);
		try {
			Files.move(tmp, ziel, java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
		} catch (java.io.IOException e) {
			Files.move(tmp, ziel, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
		}
	}

	public void speichern() {
		synchronized (SCHLOSS) {
			try {
				schreibeSicher(datei(), alsJson());
				bekannteAenderung = aenderungszeit();
			} catch (Exception e) {
				System.err.println("[Bambus] Einstellungen konnten nicht gespeichert werden: " + e);
			}
		}
	}
}
