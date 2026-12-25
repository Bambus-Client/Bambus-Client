package de.bambus.client;

import de.bambus.client.screen.Ui;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.EntityHitResult;

import java.util.List;

/**
 * Fadenkreuz-Modul: eigene Form, Farbe, Länge, Dicke und Lücke, dazu Zielfarbe, Angriffs-Anzeige und Treffer-Marker.
 * Gezeichnet wird in echten Bildschirm-Pixeln, damit es bei jeder GUI-Größe scharf und genau mittig ist.
 * Im Mod-Menü eine Karte unter MODULE; Einstellungen mit Vorschau über ⋮ oder Rechtsklick (screen.FadenkreuzAnsicht).
 */
public final class Fadenkreuz {

	public static final String[] FORMEN = {"Kreuz mit Lücke", "Plus", "Punkt", "Kreis", "T-Form", "X-Form", "Ecken", "Winkel"};
	private static final int KREUZ = 0, PLUS = 1, PUNKT = 2, KREIS = 3, T_FORM = 4, X_FORM = 5, ECKEN = 6;

	public static final String[] FARBNAMEN = {"Weiß", "Neon-Grün", "Rot", "Gelb", "Cyan", "Pink", "Orange", "Lila", "Blau",
			"Schwarz", "Menü-Farbe", "Regenbogen"};
	private static final int[] FARBEN = {0xFFFFFFFF, 0xFF3DFF8A, 0xFFFF4D6D, 0xFFFFE14A, 0xFF00E5FF, 0xFFFF2BD6, 0xFFFF9A3D, 0xFFB06BFF,
			0xFF4D8DFF, 0xFF101418};
	private static final int MENÜ_FARBE = 10;

	private static final String[] DICKEN = {"Fein", "Normal", "Kräftig", "Dick", "Extra dick"};
	private static final float[] DICKE_WERT = {0.5f, 1f, 1.5f, 2f, 3f};   // in GUI-Pixeln
	private static final String[] RAENDER = {"Aus", "Fein", "Normal"};
	private static final float[] RAND_WERT = {0f, 0.5f, 1f};
	private static final String[] LADE_ARTEN = {"Aus", "Balken", "Ring"};

	public static final int MIN_LAENGE = 1, MAX_LAENGE = 16, MAX_LUECKE = 12;
	private static final long TREFFER_MS = 260;

	private static float spreizung;
	private static long zuletzt;

	private Fadenkreuz() {}

	/** Wie ein Fadenkreuz aussieht – aus den Einstellungen oder aus einer Vorlage. */
	public record Aussehen(int form, int farbe, int laenge, int dicke, int luecke, boolean punkt, int rand, int deckkraft) {}

	/** Fertige Fadenkreuze zum Anklicken. */
	public record Vorlage(String name, Aussehen aussehen) {}

	public static final List<Vorlage> VORLAGEN = List.of(
			new Vorlage("Klassisch", new Aussehen(KREUZ, 0, 4, 1, 2, false, 2, 100)),
			new Vorlage("PvP", new Aussehen(KREUZ, 1, 3, 1, 1, true, 1, 100)),
			new Vorlage("Schlank", new Aussehen(KREUZ, 4, 6, 0, 3, true, 1, 100)),
			new Vorlage("Punkt", new Aussehen(PUNKT, 2, 5, 1, 0, false, 1, 100)),
			new Vorlage("T-Form", new Aussehen(T_FORM, 3, 4, 1, 2, true, 1, 100)),
			new Vorlage("Ring", new Aussehen(KREIS, 0, 5, 1, 0, true, 1, 100)),
			new Vorlage("Ecken", new Aussehen(ECKEN, 5, 3, 1, 4, true, 1, 100)),
			new Vorlage("Winkel", new Aussehen(7, 6, 5, 2, 0, false, 1, 100)));

	/**
	 * Was gerade im Spiel passiert.
	 * @param gegner   zeigt es auf ein Ziel in Reichweite?
	 * @param ladung   Angriffs-Abklingzeit, 1 = voll aufgeladen
	 * @param treffer  1 direkt nach einem Treffer, fällt auf 0
	 * @param weiter   um so viele GUI-Pixel ist die Lücke gerade größer (Bewegung)
	 */
	public record Lage(boolean gegner, float ladung, float treffer, float weiter) {
		public static final Lage RUHE = new Lage(false, 1f, 0f, 0f);
	}

	private static BambusConfig cfg() {
		return BambusClient.config;
	}

	// ------------------------------------------------------------- Einstellungen

	public static final Einstellbar MODUL = new Einstellbar() {
		@Override
		public String titel() {
			return "Fadenkreuz";
		}

		@Override
		public String symbol() {
			return "fadenkreuz";
		}

		@Override
		public List<Einstellung> einstellungen() {
			BambusConfig c = cfg();
			int form = aussehen().form();
			String[] zielFarben = new String[FARBNAMEN.length + 1];
			zielFarben[0] = "Aus";
			System.arraycopy(FARBNAMEN, 0, zielFarben, 1, FARBNAMEN.length);
			return List.of(
					Einstellung.Stufe.auswahl("Form", FORMEN, () -> form, w -> c.fadenkreuzForm = w, () -> true),
					Einstellung.Stufe.auswahl("Farbe", FARBNAMEN, () -> aussehen().farbe(), w -> c.fadenkreuzFarbe = w, () -> true),
					new Einstellung.Stufe("Größe", () -> aussehen().laenge(), w -> c.fadenkreuzGroesse = w, MIN_LAENGE, MAX_LAENGE, 1, "%d", () -> true),
					Einstellung.Stufe.auswahl("Dicke", DICKEN, () -> aussehen().dicke(), w -> c.fadenkreuzDicke = w, () -> form != PUNKT),
					new Einstellung.Stufe("Lücke", () -> aussehen().luecke(), w -> c.fadenkreuzLuecke = w, 0, MAX_LUECKE, 1, "%d",
							() -> hatLuecke(form)),
					Einstellung.Stufe.auswahl("Umrandung", RAENDER, () -> aussehen().rand(), w -> c.fadenkreuzRand = w, () -> true),
					new Einstellung.Stufe("Deckkraft", () -> aussehen().deckkraft(), w -> c.fadenkreuzDeckkraft = w, 20, 100, 10, "%d %%", () -> true),
					new Einstellung.Schalter("Punkt in der Mitte", () -> aussehen().punkt(), () -> c.fadenkreuzPunkt = !aussehen().punkt()),
					new Einstellung.Schalter("Bewegt sich mit", () -> c.fadenkreuzBewegt, () -> c.fadenkreuzBewegt = !c.fadenkreuzBewegt),
					new Einstellung.Schalter("Treffer-Marker", () -> c.fadenkreuzTreffer, () -> c.fadenkreuzTreffer = !c.fadenkreuzTreffer),
					Einstellung.Stufe.auswahl("Farbe am Gegner", zielFarben, () -> c.fadenkreuzZiel, w -> c.fadenkreuzZiel = w, () -> true),
					Einstellung.Stufe.auswahl("Angriffs-Anzeige", LADE_ARTEN, () -> c.fadenkreuzLadung, w -> c.fadenkreuzLadung = w, () -> true));
		}

		@Override
		public void standard() {
			BambusConfig c = cfg(), neu = new BambusConfig();
			uebernimm(VORLAGEN.get(0).aussehen());
			c.fadenkreuzBewegt = neu.fadenkreuzBewegt;
			c.fadenkreuzTreffer = neu.fadenkreuzTreffer;
			c.fadenkreuzZiel = neu.fadenkreuzZiel;
			c.fadenkreuzLadung = neu.fadenkreuzLadung;
		}
	};

	private static boolean hatLuecke(int form) {
		return form == KREUZ || form == T_FORM || form == X_FORM || form == ECKEN;
	}

	/** Das eingestellte Aussehen, alle Werte im erlaubten Bereich. */
	public static Aussehen aussehen() {
		BambusConfig c = cfg();
		int form = Math.floorMod(c.fadenkreuzForm, FORMEN.length);
		boolean punkt = c.fadenkreuzPunkt != null ? c.fadenkreuzPunkt : form == KREIS;   // der Kreis hatte schon immer einen Punkt
		return new Aussehen(form, Math.floorMod(c.fadenkreuzFarbe, FARBNAMEN.length), klemme(c.fadenkreuzGroesse, MIN_LAENGE, MAX_LAENGE),
				klemme(c.fadenkreuzDicke, 0, DICKEN.length - 1), klemme(c.fadenkreuzLuecke, 0, MAX_LUECKE), punkt,
				klemme(c.fadenkreuzRand, 0, RAENDER.length - 1), klemme(c.fadenkreuzDeckkraft, 20, 100));
	}

	public static void uebernimm(Aussehen a) {
		BambusConfig c = cfg();
		c.fadenkreuzForm = a.form();
		c.fadenkreuzFarbe = a.farbe();
		c.fadenkreuzGroesse = a.laenge();
		c.fadenkreuzDicke = a.dicke();
		c.fadenkreuzLuecke = a.luecke();
		c.fadenkreuzPunkt = a.punkt();
		c.fadenkreuzRand = a.rand();
		c.fadenkreuzDeckkraft = a.deckkraft();
	}

	private static int klemme(int wert, int min, int max) {
		return Math.max(min, Math.min(max, wert));
	}

	/** Farbe zum Index (Menü-Farbe und Regenbogen ändern sich laufend). */
	public static int farbe(int index) {
		int i = Math.floorMod(index, FARBNAMEN.length);
		return i < FARBEN.length ? FARBEN[i] : i == MENÜ_FARBE ? Farben.NEON : Farben.regenbogen();
	}

	// ------------------------------------------------------------- Im Spiel

	public static void zeichne(GuiGraphics g, Minecraft mc) {
		if (!mc.options.getCameraType().isFirstPerson() || mc.options.hideGui) {
			return;
		}
		zeichneBei(g, g.guiWidth() / 2f, g.guiHeight() / 2f, aussehen(), lage(mc));
	}

	private static Lage lage(Minecraft mc) {
		if (mc.player == null) return Lage.RUHE;
		BambusConfig c = cfg();
		boolean gegner = mc.hitResult instanceof EntityHitResult ziel && ziel.getEntity() instanceof LivingEntity wen && wen.isAlive()
				&& !wen.isInvisibleTo(mc.player) && !Kampf.istFreund(wen);
		long jetzt = System.currentTimeMillis();
		float treffer = Math.max(0f, 1f - (jetzt - Kampf.letzterTreffer) / (float) TREFFER_MS);

		// Bewegung: weicher Übergang, unabhängig von den Bildern pro Sekunde
		float dt = Math.min(0.1f, (jetzt - zuletzt) / 1000f);
		zuletzt = jetzt;
		float soll = 0f;
		if (c.fadenkreuzBewegt) {
			double tempo = mc.player.getDeltaMovement().horizontalDistance();
			soll = (float) Math.min(3.0, tempo * 14) + (mc.player.onGround() ? 0f : 2f) - (mc.player.isCrouching() ? 1f : 0f);
		}
		spreizung += (soll - spreizung) * (1f - (float) Math.exp(-dt * 14));
		return new Lage(gegner, mc.player.getAttackStrengthScale(0f), treffer, spreizung);
	}

	// ------------------------------------------------------------- Zeichnen

	/** Zeichnet ein Fadenkreuz um den Punkt (mx, my) – im Spiel und in der Vorschau des Mod-Menüs. */
	public static void zeichneBei(GuiGraphics g, float mx, float my, Aussehen a, Lage lage) {
		BambusConfig c = cfg();
		int farbe = farbe(lage.gegner() && c.fadenkreuzZiel > 0 ? c.fadenkreuzZiel - 1 : a.farbe());
		float s = Minecraft.getInstance().getWindow().getGuiScale();
		Stift stift = new Stift(g, s, mitDeckkraft(farbe, a.deckkraft()), mitDeckkraft(0xC0000000, a.deckkraft()),
				Math.round(RAND_WERT[a.rand()] * s), Math.max(1, Math.round(DICKE_WERT[a.dicke()] * s)));

		g.pose().pushMatrix();
		g.pose().translate(Math.round(mx * s) / s, Math.round(my * s) / s);   // auf ganze Bildschirm-Pixel, sonst wird es unscharf
		g.pose().scale(1f / s, 1f / s);
		int laenge = Math.round(a.laenge() * s);
		int luecke = Math.max(0, Math.round((a.luecke() + 0.5f + lage.weiter()) * s));
		form(stift, a, laenge, luecke, lage.weiter() * s);
		if (a.punkt() && a.form() != PUNKT) stift.punkt(stift.dicke);

		float aussen = (a.form() == PUNKT || a.form() == ECKEN ? 2 : a.laenge()) + (hatLuecke(a.form()) ? a.luecke() + lage.weiter() : 0);
		if (c.fadenkreuzTreffer && lage.treffer() > 0f) treffer(stift, lage.treffer(), Math.round(Math.max(4, aussen * 0.7f) * s));
		if (c.fadenkreuzLadung > 0 && lage.ladung() < 1f) ladung(stift, c.fadenkreuzLadung == 2, lage.ladung(), Math.round((aussen + 5) * s));
		g.pose().popMatrix();
	}

	private static void form(Stift stift, Aussehen a, int laenge, int luecke, float weiter) {
		switch (a.form()) {
			case KREUZ -> stift.arme(luecke, laenge, 0, 1, 2, 3);
			case PLUS -> stift.plus(laenge + stift.dicke / 2);
			case PUNKT -> stift.punkt(Math.max(1, Math.round((2 * Math.max(1, a.laenge() / 3) - 1) * stift.s)));
			case KREIS -> stift.ring(laenge + weiter);
			case T_FORM -> stift.arme(luecke, laenge, 0, 1, 2);
			case X_FORM -> stift.gedreht(45, () -> stift.arme(luecke, laenge, 0, 1, 2, 3));
			case ECKEN -> stift.ecken(luecke, laenge);
			default -> stift.winkel(laenge + stift.dicke);
		}
	}

	/** Vier kurze Striche schräg um die Mitte, die nach einem Treffer nach außen laufen und verblassen. */
	private static void treffer(Stift stift, float k, int abstand) {
		int weg = Math.round((1 - k) * 2 * stift.s);
		Stift marker = stift.mit(Farben.alpha(0xFFFFFFFF, Math.round(255 * k)), Farben.alpha(0, Math.round(150 * k)));
		marker.gedreht(45, () -> marker.arme(abstand + weg, Math.round(3 * stift.s), 0, 1, 2, 3));
	}

	/** Wie weit der nächste Schlag aufgeladen ist: Balken darunter oder Ring außen herum. */
	private static void ladung(Stift stift, boolean ring, float anteil, int abstand) {
		int leer = 0x60000000, voll = Farben.alpha(stift.farbe, 230);
		if (ring) {
			int teile = 40;
			int dick = Math.max(1, Math.round(stift.s)), stueck = Math.max(2, (int) Math.ceil(2 * Math.PI * abstand / teile));
			for (int i = 0; i < teile; i++) {
				int f = i < anteil * teile ? voll : leer;
				stift.gedreht(i * 360f / teile, () -> stift.g.fill(-stueck / 2, -abstand - dick, stueck - stueck / 2, -abstand, f));
			}
			return;
		}
		int halb = Math.round(8 * stift.s), hoch = Math.max(2, Math.round(1.5f * stift.s));
		int rand = Math.max(1, Math.round(0.5f * stift.s));
		stift.g.fill(-halb - rand, abstand - rand, halb + rand, abstand + hoch + rand, 0x90000000);
		stift.g.fill(-halb, abstand, -halb + Math.round(2 * halb * anteil), abstand + hoch, voll);
	}

	private static int mitDeckkraft(int farbe, int prozent) {
		return Farben.alpha(farbe, Math.round((farbe >>> 24) * prozent / 100f));
	}

	/** Zeichnet um den Nullpunkt in Bildschirm-Pixeln; jede Form bekommt erst den dunklen Rand, dann die Farbe. */
	private record Stift(GuiGraphics g, float s, int farbe, int dunkel, int rand, int dicke) {

		Stift mit(int andereFarbe, int anderesDunkel) {
			return new Stift(g, s, andereFarbe, anderesDunkel, rand, dicke);
		}

		void gedreht(float grad, Runnable was) {
			g.pose().pushMatrix();
			g.pose().rotate((float) Math.toRadians(grad));
			was.run();
			g.pose().popMatrix();
		}

		/** Rechtecke {x1, y1, x2, y2}: zuerst alle Ränder, damit kein Rand über einer Farbe liegt. */
		private void teile(int[]... teile) {
			if (rand > 0) {
				for (int[] t : teile) g.fill(t[0] - rand, t[1] - rand, t[2] + rand, t[3] + rand, dunkel);
			}
			for (int[] t : teile) g.fill(t[0], t[1], t[2], t[3], farbe);
		}

		/** Gerade Arme mit Lücke zur Mitte: 0 = links, 1 = rechts, 2 = unten, 3 = oben. */
		void arme(int luecke, int laenge, int... welche) {
			int v = -(dicke / 2), b = v + dicke;   // die Dicke liegt um die Mitte
			int[][] alle = {{-luecke - laenge, v, -luecke, b}, {luecke, v, luecke + laenge, b},
					{v, luecke, b, luecke + laenge}, {v, -luecke - laenge, b, -luecke}};
			int[][] teile = new int[welche.length][];
			for (int i = 0; i < welche.length; i++) teile[i] = alle[welche[i]];
			teile(teile);
		}

		void plus(int laenge) {
			int v = -(dicke / 2), b = v + dicke;
			teile(new int[]{-laenge, v, laenge, b}, new int[]{v, -laenge, b, v}, new int[]{v, b, b, laenge});
		}

		void punkt(int groesse) {
			int v = -(groesse / 2);
			if (groesse < 4) {
				teile(new int[]{v, v, v + groesse, v + groesse});
				return;
			}
			if (rand > 0) rund(v - rand, groesse + 2 * rand, dunkel);
			rund(v, groesse, farbe);
		}

		private void rund(int v, int groesse, int f) {
			inGuiPixeln(() -> Ui.rund(g, v / s, v / s, groesse / s, groesse / s, groesse / s / 2f, f));
		}

		/** Ui rechnet selbst in Bildschirm-Pixel um – die Verkleinerung darum kurz aufheben. */
		private void inGuiPixeln(Runnable was) {
			g.pose().pushMatrix();
			g.pose().scale(s, s);
			was.run();
			g.pose().popMatrix();
		}

		void ring(float radius) {
			float innen = (radius + dicke / 2f) / s, aussen = innen + rand / s;
			inGuiPixeln(() -> {
				if (rand > 0) Ui.rundRand(g, -aussen, -aussen, 2 * aussen, 2 * aussen, aussen, (dicke + 2 * rand) / s, dunkel);
				Ui.rundRand(g, -innen, -innen, 2 * innen, 2 * innen, innen, dicke / s, farbe);
			});
		}

		/** Vier Ecken wie ein Sucher. */
		void ecken(int luecke, int laenge) {
			int a = luecke + dicke, l = Math.max(dicke, Math.min(laenge, a - Math.round(s)));
			int[][] teile = new int[8][];
			int n = 0;
			for (int x = -1; x <= 1; x += 2) {
				for (int y = -1; y <= 1; y += 2) {
					int x1 = x < 0 ? -a : a - dicke, y1 = y < 0 ? -a : a - dicke;
					teile[n++] = new int[]{x < 0 ? -a : a - l, y1, x < 0 ? -a + l : a, y1 + dicke};
					teile[n++] = new int[]{x1, y < 0 ? -a + dicke : a - l, x1 + dicke, y < 0 ? -a + l : a - dicke};
				}
			}
			teile(teile);
		}

		/** Winkel, dessen Spitze genau auf die Mitte zeigt. */
		void winkel(int laenge) {
			gedreht(45, () -> teile(new int[]{0, 0, laenge, dicke}, new int[]{0, dicke, dicke, laenge}));
		}
	}
}
