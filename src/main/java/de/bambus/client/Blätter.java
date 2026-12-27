package de.bambus.client;

import de.bambus.client.emote.Emote;
import de.bambus.client.emote.Emotes;
import de.bambus.quests.Quests;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.time.LocalDate;
import java.util.Collections;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class Blätter {

	private static final int MINUTEN_PRO_BONUS = 10;
	private static final int BONUS = 5;
	private static final int BONUS_MAX_PRO_TAG = 30;

	private static int ticks;
	private static double letzteX, letzteZ;
	private static boolean letzteGesetzt;
	private static float hoechsterFall;
	private static boolean leiterDabei, eimerDabei;
	private static int gezaehlteKills;
	private static double sprintRest, flugRest;
	private static boolean warTief, warNether, warCombo;

	private Blätter() {}

	public static int blaetter() { return BambusClient.config.punkte; }

	public static int gesammelt() { return BambusClient.config.punkteGesamt; }

	public static String rangName() { return Quests.rangName(gesammelt()); }

	public static int rangFarbe() { return Quests.rangFarbe(gesammelt()); }

	private static void gib(int wieviel) {
		BambusClient.config.punkte += wieviel;
		BambusClient.config.punkteGesamt += wieviel;
	}

	public static boolean gesperrt(String art, String id) {
		return !istEntwickler() && !gehoert(art, id);
	}

	public static boolean gehoert(String art, String id) {
		stelleUm();
		return id == null || id.isEmpty() || Kosmetik.AUS.equals(id) || Quests.imStartset(id) || Kosmetik.istEigen(id)
				|| preis(art, id) == 0 || menge("shop").contains(id);
	}

	public static int preis(String art, String id) {
		Emote e = "emote".equals(art) ? Emotes.nachId(id) : null;
		return e != null ? e.preis() : Quests.preis(art, id);
	}

	public static boolean istEntwickler() {
		Minecraft mc = Minecraft.getInstance();
		return mc != null && mc.getUser() != null && Quests.istEntwickler(mc.getUser().getName());
	}

	public static boolean kaufe(String art, String id) {
		if (!gesperrt(art, id)) return false;
		int preis = preis(art, id);
		if (BambusClient.config.punkte < preis) return false;
		BambusClient.config.punkte -= preis;
		schalteFrei(id);
		return true;
	}

	private static void schalteFrei(String id) {
		Set<String> m = menge("shop");
		m.add(id);
		BambusClient.config.shop = String.join(",", m);
		BambusClient.config.speichern();
	}

	public static String[] saison() {
		return Quests.saison(LocalDate.now().getMonthValue());
	}

	public static boolean saisonOffen() {
		for (String[] st : Quests.saisonStuecke(saison())) if (gesperrt(st[0], st[1])) return true;
		return false;
	}

	public static boolean kaufeSaison() {
		String[] s = saison();
		int preis = Integer.parseInt(s[3]);
		if (!saisonOffen() || BambusClient.config.punkte < preis) return false;
		BambusClient.config.punkte -= preis;
		Set<String> m = menge("shop");
		for (String[] st : Quests.saisonStuecke(s)) m.add(st[1]);
		BambusClient.config.shop = String.join(",", m);
		BambusClient.config.speichern();
		return true;
	}

	public static List<String[]> heute() {
		return Quests.auswahl(Quests.HART, LocalDate.now().toEpochDay(), Quests.HART_ANZAHL);
	}

	public static int stufe(String id) {
		for (String t : BambusClient.config.hartStufe.split(",")) {
			String[] teil = t.split(":");
			if (teil.length == 2 && teil[0].trim().equals(id)) {
				try {
					return Math.max(1, Math.min(Quests.STUFE_MAX, Integer.parseInt(teil[1].trim())));
				} catch (NumberFormatException e) {
					return 1;
				}
			}
		}
		return 1;
	}

	private static void stufeHoch(String id) {
		int neu = Math.min(Quests.STUFE_MAX, stufe(id) + 1);
		Map<String, Integer> alle = new LinkedHashMap<>();
		for (String t : BambusClient.config.hartStufe.split(",")) {
			String[] teil = t.split(":");
			if (teil.length != 2) continue;
			try {
				alle.put(teil[0].trim(), Integer.parseInt(teil[1].trim()));
			} catch (NumberFormatException ignoriert) {
			}
		}
		alle.put(id, neu);
		StringBuilder sb = new StringBuilder();
		for (Map.Entry<String, Integer> e : alle.entrySet()) {
			if (sb.length() > 0) sb.append(',');
			sb.append(e.getKey()).append(':').append(e.getValue());
		}
		BambusClient.config.hartStufe = sb.toString();
	}

	public static int blattFarbe() {
		return 0xFF000000 | Quests.blattFarbe(LocalDate.now().getMonthValue());
	}

	public static boolean fertig(String id) {
		tagPruefen();
		return menge("hartFertig").contains(id);
	}

	public static int stand(String id) {
		tagPruefen();
		Integer w = staende().get(id);
		return w == null ? 0 : w;
	}

	private static void setzeStand(String id, int wert) {
		String[] q = Quests.finde(Quests.HART, id);
		if (q == null || fertig(id)) return;
		int ziel = Quests.ziel(q, stufe(id));
		Map<String, Integer> alle = staende();
		Integer vorher = alle.get(id);
		if (vorher != null && vorher >= wert) return;
		alle.put(id, wert);
		StringBuilder sb = new StringBuilder();
		for (Map.Entry<String, Integer> e : alle.entrySet()) {
			if (sb.length() > 0) sb.append(',');
			sb.append(e.getKey()).append(':').append(e.getValue());
		}
		BambusClient.config.hartStand = sb.toString();
		if (wert >= ziel) abschliessen(id);
	}

	public static void schaffe(String id) {
		zaehle(id, stand(id) + 1);
	}

	private static void abschliessen(String id) {
		String[] q = Quests.finde(Quests.HART, id);
		int stufe = stufe(id);
		Set<String> f = menge("hartFertig");
		f.add(id);
		BambusClient.config.hartFertig = String.join(",", f);
		int p = Quests.lohn(q, stufe);
		gib(p);
		stufeHoch(id);
		BambusClient.config.speichern();
		Hinweise.zeige("stern", "Quest geschafft: " + q[1], "+" + p + " Blätter", rangFarbe());
	}

	private static void zaehle(String id, int neuerStand) {
		for (String[] q : heute()) {
			if (q[0].equals(id)) {
				setzeStand(id, neuerStand);
				return;
			}
		}
	}

	public static void tick(Minecraft mc) {
		LocalPlayer p = mc.player;
		if (p == null) return;
		tagPruefen();
		herausforderungen(mc, p);

		if (++ticks < 20 * 60) return;
		ticks = 0;
		BambusConfig c = BambusClient.config;
		c.spielminuten++;
		verlaufPlusEins(c);
		if (c.spielminuten % MINUTEN_PRO_BONUS == 0 && c.spielBonusHeute < BONUS_MAX_PRO_TAG) {
			c.spielBonusHeute += BONUS;
			gib(BONUS);
			Hinweise.zeige("blatt", "+" + BONUS + " Blätter", c.spielminuten + " Minuten gespielt", blattFarbe());
		}
		c.speichern();
	}

	private static void verlaufPlusEins(BambusConfig c) {
		String heute = LocalDate.now().toString();
		Map<String, Integer> tage = new LinkedHashMap<>();
		for (String t : c.spielVerlauf.split(",")) {
			int d = t.lastIndexOf(':');
			if (d <= 0) continue;
			try {
				tage.put(t.substring(0, d).trim(), Integer.parseInt(t.substring(d + 1).trim()));
			} catch (NumberFormatException ignoriert) {
			}
		}
		tage.put(heute, tage.getOrDefault(heute, 0) + 1);
		List<String> schluessel = new ArrayList<>(tage.keySet());
		Collections.sort(schluessel);
		Collections.reverse(schluessel);
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < schluessel.size() && i < 30; i++) {
			if (sb.length() > 0) sb.append(',');
			sb.append(schluessel.get(i)).append(':').append(tage.get(schluessel.get(i)));
		}
		c.spielVerlauf = sb.toString();
	}

	private static void herausforderungen(Minecraft mc, LocalPlayer p) {
		if (letzteGesetzt) {
			double dx = p.getX() - letzteX, dz = p.getZ() - letzteZ;
			double weg = Math.sqrt(dx * dx + dz * dz);
			if (weg > 0.01 && weg < 20) {
				if (p.isSprinting()) sprintRest = strecke("sprint1000", sprintRest + weg);
				if (p.isFallFlying()) flugRest = strecke("elytra500", flugRest + weg);
			}
		}
		letzteX = p.getX();
		letzteZ = p.getZ();
		letzteGesetzt = true;

		float fall = (float) p.fallDistance;
		if (fall > hoechsterFall) hoechsterFall = fall;
		if (fall > 1f) {
			if (hatItem(p, Items.LADDER)) leiterDabei = true;
			if (hatItem(p, Items.WATER_BUCKET)) eimerDabei = true;
		}
		if (hoechsterFall >= 8f) {
			if (p.onClimbable() && leiterDabei) {
				schaffe("mlg_leiter");
				sturzEnde();
			} else if (p.isInWater() && eimerDabei) {
				schaffe("mlg_wasser");
				sturzEnde();
			}
		}
		if (p.onGround() || p.isInWater() || p.onClimbable() || p.isFallFlying()) {
			if (p.onGround() && hoechsterFall >= 20f && p.isAlive() && p.getHealth() > 0) schaffe("fall20");
			sturzEnde();
		}

		boolean tief = p.getY() <= (warTief ? -50 : -58);
		if (tief && !warTief) schaffe("tief");
		warTief = tief;
		boolean nether = mc.level != null && mc.level.dimension().identifier().getPath().contains("nether");
		if (nether && !warNether) schaffe("nether");
		warNether = nether;
		boolean combo = Kampf.combo >= 5;
		if (combo && !warCombo) schaffe("combo5");
		warCombo = combo;
		if (Kampf.killsSpieler > gezaehlteKills) {
			zaehle("kills5", stand("kills5") + Kampf.killsSpieler - gezaehlteKills);
			gezaehlteKills = Kampf.killsSpieler;
			BambusClient.config.speichern();
		}
	}

	private static double strecke(String id, double weg) {
		int ganze = (int) weg;
		if (ganze > 0) zaehle(id, stand(id) + ganze);
		return weg - ganze;
	}

	private static void sturzEnde() {
		hoechsterFall = 0f;
		leiterDabei = false;
		eimerDabei = false;
	}

	private static boolean hatItem(LocalPlayer p, net.minecraft.world.item.Item item) {
		ItemStack haupt = p.getMainHandItem(), neben = p.getOffhandItem();
		return haupt.is(item) || neben.is(item);
	}

	public static void stelleUm() {
		BambusConfig c = BambusClient.config;
		if (c.kosmetikUmgestellt) return;
		Set<String> m = menge("shop");
		for (String[] e : Quests.STARTSET) m.add(e[1]);
		for (String id : new String[]{c.capeDesign, c.fluegel, c.hut, c.partikel, c.spur, c.killEffekt}) {
			if (id != null && !id.isEmpty() && !Kosmetik.AUS.equals(id)) m.add(id);
		}
		c.shop = String.join(",", m);
		c.kosmetikUmgestellt = true;
		c.speichern();
	}

	public static void weltBetreten() {
		stelleUm();
		sturzEnde();
		letzteGesetzt = false;
	}

	public static void nachricht(String text) {
		Minecraft mc = Minecraft.getInstance();
		if (text == null || mc.player == null || mc.getConnection() == null) return;
		String ich = mc.player.getGameProfile().name();
		List<String> spieler = mc.getConnection().getOnlinePlayers().stream().map(i -> i.getProfile().name()).toList();
		if (Chatzeile.sieg(text, ich, spieler)) schaffe("sieg");
		if (Chatzeile.drache(text, ich, spieler)) erfolgDrache();
	}

	public static void erfolgDrache() {
		Set<String> e = menge("erfolge");
		if (!e.add("drache")) return;
		BambusClient.config.erfolge = String.join(",", e);
		String[] a = Quests.finde(Quests.ERFOLGE, "drache");
		gib(Integer.parseInt(a[3]));
		BambusClient.config.speichern();
		Hinweise.zeige("stern", "Erfolg: " + a[1], "+" + a[3] + " Blätter", rangFarbe());
	}

	private static void tagPruefen() {
		String heute = LocalDate.now().toString();
		BambusConfig c = BambusClient.config;
		if (!heute.equals(c.hartTag)) {
			c.hartTag = heute;
			c.hartFertig = "";
			c.hartStand = "";
		}
		if (!heute.equals(c.spielTag)) {
			c.spielTag = heute;
			c.spielBonusHeute = 0;
		}
	}

	private static Set<String> menge(String welche) {
		String roh = "shop".equals(welche) ? BambusClient.config.shop
				: "erfolge".equals(welche) ? BambusClient.config.erfolge : BambusClient.config.hartFertig;
		Set<String> s = new LinkedHashSet<>();
		for (String t : roh.split(",")) if (!t.trim().isEmpty()) s.add(t.trim());
		return s;
	}

	private static Map<String, Integer> staende() {
		Map<String, Integer> m = new LinkedHashMap<>();
		for (String t : BambusClient.config.hartStand.split(",")) {
			String[] teil = t.split(":");
			if (teil.length != 2) continue;
			try {
				m.put(teil[0].trim(), Integer.parseInt(teil[1].trim()));
			} catch (NumberFormatException ignoriert) {
			}
		}
		return m;
	}

	public static List<String[]> heuteMitStand() {
		List<String[]> aus = new ArrayList<>();
		for (String[] q : heute()) {
			int stufe = stufe(q[0]);
			aus.add(new String[]{q[0], q[1] + (stufe > 1 ? "  ·  Stufe " + stufe : ""), q[2],
					String.valueOf(Quests.lohn(q, stufe)), String.valueOf(Quests.ziel(q, stufe)),
					String.valueOf(stand(q[0])), fertig(q[0]) ? "1" : "0"});
		}
		return aus;
	}
}
