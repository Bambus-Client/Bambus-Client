package de.bambus.client.emote;

/**
 * Die einstellbaren Werte einer {@link Pose} für selbst gebaute Emotes – in Einheiten, die man sich vorstellen kann:
 * Winkel in Grad, Höhe in Blöcken. Arme und Beine sind so gedreht, dass „mehr“ links wie rechts dasselbe
 * bedeutet (nach vorn heben, nach außen spreizen). Der Name in Kleinbuchstaben steht auch in der Emote-Datei.
 */
public enum Kanal {
	KOPF_NICKEN(Teil.KOPF, "Nicken", 90, 1, p -> p.kopfX, (p, w) -> p.kopfX = w),
	KOPF_DREHEN(Teil.KOPF, "Drehen", 90, 1, p -> p.kopfY, (p, w) -> p.kopfY = w),
	KOPF_NEIGEN(Teil.KOPF, "Neigen", 60, 1, p -> p.kopfZ, (p, w) -> p.kopfZ = w),
	KOERPER_BEUGEN(Teil.KOERPER, "Beugen", 60, 1, p -> p.koerperX, (p, w) -> p.koerperX = w),
	KOERPER_DREHEN(Teil.KOERPER, "Drehen", 60, 1, p -> p.koerperY, (p, w) -> p.koerperY = w),
	KOERPER_KIPPEN(Teil.KOERPER, "Kippen", 60, 1, p -> p.koerperZ, (p, w) -> p.koerperZ = w),
	R_ARM_HEBEN(Teil.R_ARM, "Heben", 180, -1, p -> p.rArmX, (p, w) -> p.rArmX = w),
	R_ARM_SPREIZEN(Teil.R_ARM, "Zur Seite", 180, 1, p -> p.rArmZ, (p, w) -> p.rArmZ = w),
	R_ARM_DREHEN(Teil.R_ARM, "Verdrehen", 90, 1, p -> p.rArmY, (p, w) -> p.rArmY = w),
	L_ARM_HEBEN(Teil.L_ARM, "Heben", 180, -1, p -> p.lArmX, (p, w) -> p.lArmX = w),
	L_ARM_SPREIZEN(Teil.L_ARM, "Zur Seite", 180, -1, p -> p.lArmZ, (p, w) -> p.lArmZ = w),
	L_ARM_DREHEN(Teil.L_ARM, "Verdrehen", 90, -1, p -> p.lArmY, (p, w) -> p.lArmY = w),
	R_BEIN_HEBEN(Teil.R_BEIN, "Heben", 120, -1, p -> p.rBeinX, (p, w) -> p.rBeinX = w),
	R_BEIN_SPREIZEN(Teil.R_BEIN, "Zur Seite", 90, 1, p -> p.rBeinZ, (p, w) -> p.rBeinZ = w),
	R_BEIN_DREHEN(Teil.R_BEIN, "Verdrehen", 90, 1, p -> p.rBeinY, (p, w) -> p.rBeinY = w),
	L_BEIN_HEBEN(Teil.L_BEIN, "Heben", 120, -1, p -> p.lBeinX, (p, w) -> p.lBeinX = w),
	L_BEIN_SPREIZEN(Teil.L_BEIN, "Zur Seite", 90, -1, p -> p.lBeinZ, (p, w) -> p.lBeinZ = w),
	L_BEIN_DREHEN(Teil.L_BEIN, "Verdrehen", 90, -1, p -> p.lBeinY, (p, w) -> p.lBeinY = w),
	R_ELLBOGEN_BEUGEN(Teil.R_ELLBOGEN, "Beugen", 135, -1, p -> p.rEllbogen, (p, w) -> p.rEllbogen = w),
	R_ELLBOGEN_RICHTUNG(Teil.R_ELLBOGEN, "Richtung", 180, 1, p -> p.rEllbogenRichtung, (p, w) -> p.rEllbogenRichtung = w),
	L_ELLBOGEN_BEUGEN(Teil.L_ELLBOGEN, "Beugen", 135, -1, p -> p.lEllbogen, (p, w) -> p.lEllbogen = w),
	L_ELLBOGEN_RICHTUNG(Teil.L_ELLBOGEN, "Richtung", 180, -1, p -> p.lEllbogenRichtung, (p, w) -> p.lEllbogenRichtung = w),
	R_KNIE_BEUGEN(Teil.R_KNIE, "Beugen", 135, 1, p -> p.rKnie, (p, w) -> p.rKnie = w),
	R_KNIE_RICHTUNG(Teil.R_KNIE, "Richtung", 180, -1, p -> p.rKnieRichtung, (p, w) -> p.rKnieRichtung = w),
	L_KNIE_BEUGEN(Teil.L_KNIE, "Beugen", 135, 1, p -> p.lKnie, (p, w) -> p.lKnie = w),
	L_KNIE_RICHTUNG(Teil.L_KNIE, "Richtung", 180, 1, p -> p.lKnieRichtung, (p, w) -> p.lKnieRichtung = w),
	DREHUNG(Teil.GANZ, "Im Kreis drehen", 360, 0, p -> p.drehung, (p, w) -> p.drehung = w),
	HOEHE(Teil.GANZ, "Höhe", 1.5f, 0, p -> p.hoehe, (p, w) -> p.hoehe = w),
	NEIGUNG(Teil.GANZ, "Nach vorn neigen", 180, 0, p -> p.neigung, (p, w) -> p.neigung = w);

	/** Körperteile, wie man sie im Creator auswählt. */
	public enum Teil {
		KOPF("Kopf", null), KOERPER("Körper", null), R_ARM("Rechter Arm", "Beide Arme"), L_ARM("Linker Arm", "Beide Arme"),
		R_ELLBOGEN("Rechter Ellenbogen", "Beide Ellenbogen"), L_ELLBOGEN("Linker Ellenbogen", "Beide Ellenbogen"),
		R_BEIN("Rechtes Bein", "Beide Beine"), L_BEIN("Linkes Bein", "Beide Beine"),
		R_KNIE("Rechtes Knie", "Beide Knie"), L_KNIE("Linkes Knie", "Beide Knie"), GANZ("Ganze Figur", null);

		public final String titel;
		/** Name für links und rechts zusammen – null, wenn es das Teil nur einmal gibt. */
		public final String paar;

		Teil(String titel, String paar) {
			this.titel = titel;
			this.paar = paar;
		}

		/** Dasselbe Teil auf der anderen Seite (oder es selbst). */
		public Teil gegenueber() {
			return paar == null ? this : valueOf((name().startsWith("R_") ? "L_" : "R_") + name().substring(2));
		}
	}

	private interface Lesen {
		float von(Pose p);
	}

	private interface Setzen {
		void auf(Pose p, float w);
	}

	static final Kanal[] ALLE = values();

	public final Teil teil;
	public final String titel;
	/** Der Regler geht von −grenze bis +grenze. */
	public final float grenze;
	/** Grad → Bogenmaß samt Vorzeichen; 1, wenn die Pose den Wert schon in unserer Einheit führt. */
	private final float faktor;
	private final Lesen lesen;
	private final Setzen setzen;

	Kanal(Teil teil, String titel, float grenze, int richtung, Lesen lesen, Setzen setzen) {
		this.teil = teil;
		this.titel = titel;
		this.grenze = grenze;
		this.faktor = richtung == 0 ? 1 : richtung * (float) Math.PI / 180;
		this.lesen = lesen;
		this.setzen = setzen;
	}

	public String id() {
		return name().toLowerCase(java.util.Locale.ROOT);
	}

	/** Blöcke statt Grad? */
	public boolean inBloecken() {
		return this == HOEHE;
	}

	/** Um welche Achse dieser Wert das Gelenk dreht (bei HOEHE: entlang welcher er schiebt) – Farben wie in Blender. */
	public enum Achse {
		X(0xFFFF4D5E), Y(0xFF7ED321), Z(0xFF4C9DFF);

		public final int farbe;

		Achse(int farbe) {
			this.farbe = farbe;
		}
	}

	public Achse achse() {
		String n = name();
		if (n.endsWith("DREHEN") || n.endsWith("RICHTUNG") || this == DREHUNG) return Achse.Y;
		if (n.endsWith("SPREIZEN") || n.endsWith("NEIGEN") || n.endsWith("KIPPEN") || this == HOEHE) return Achse.Z;
		return Achse.X;
	}

	/** Drehung im Bogenmaß je Einheit dieses Werts, mit dem Vorzeichen der {@link Pose}. */
	float bogen() {
		return faktor == 1 ? (float) Math.PI / 180 : faktor;
	}

	/** Derselbe Wert auf der anderen Seite (Kopf, Körper und ganze Figur: er selbst). */
	public Kanal gegenueber() {
		String n = name();
		return n.startsWith("R_") ? valueOf("L_" + n.substring(2)) : n.startsWith("L_") ? valueOf("R_" + n.substring(2)) : this;
	}

	/** Alle Werte einer Haltung. */
	static float[] werte(Pose p) {
		float[] w = new float[ALLE.length];
		for (Kanal k : ALLE) w[k.ordinal()] = k.lesen.von(p) / k.faktor;
		return w;
	}

	/** Die Grundhaltung: Arme leicht vom Körper weg, sonst alles 0. */
	public static float[] grundhaltung() {
		Pose p = new Pose();
		p.zuruecksetzen();
		return werte(p);
	}

	static void anwenden(float[] werte, Pose p) {
		for (Kanal k : ALLE) k.setzen.auf(p, werte[k.ordinal()] * k.faktor);
	}
}
