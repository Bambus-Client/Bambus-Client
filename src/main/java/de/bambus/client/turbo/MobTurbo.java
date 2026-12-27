package de.bambus.client.turbo;

import de.bambus.client.BambusClient;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;

import java.util.List;

/**
 * Turbo für Mobs: weniger Arbeit bei vielen Mobs, Spielern und Items – für Prozessor und Grafikkarte.
 * <ul>
 * <li>Item-Flächen, die von der Kamera wegzeigen, werden gar nicht erst berechnet ({@link ItemFlaechen}).</li>
 * <li>Kleine, weit entfernte Mobs werden nur so oft neu ausgelesen, wie man es sehen kann. Dazwischen kommen ihre fertigen
 * Modelle aus dem {@link ModellSpeicher} – nur an die aktuelle Position geschoben.</li>
 * </ul>
 */
public final class MobTurbo {
	/** Ab dieser Größe (Bildpunkte) wird ein Mob in jedem Bild neu ausgelesen. */
	private static final float GROSS = 90, MITTEL = 45;
	private static final long TAKT_MITTEL = 1_000_000_000L / 60, TAKT_KLEIN = 1_000_000_000L / 30;
	private static final int HOECHSTENS_MODELLE = 2048;
	/** So weit (Blöcke) verschiebt das Kopfwackeln beim Laufen das Auge neben die Kamera. */
	private static final float WACKELN = 0.12f;

	private static final Reference2ObjectOpenHashMap<BakedQuad, ItemFlaechen> MODELLE = new Reference2ObjectOpenHashMap<>();
	private static final Matrix4f UMKEHR = new Matrix4f();
	private static final Vector3f KAMERA = new Vector3f(), MITTE = new Vector3f();

	private static boolean an, inWelt;
	/** Bildpunkte, die ein Block in einem Block Entfernung groß ist. */
	private static float bildpunkte = 800;
	private static long jetzt, bildDauer;
	private static Vec3 kamera = Vec3.ZERO;
	/** Ziel des aktuellen Modells und wie viele Eckpunkte vorher darin waren; null = nicht merken. */
	private static ModellSpeicher.Puffer puffer;
	private static int vorher;

	private MobTurbo() {}

	public static void umschalten() {
		BambusClient.config.turboMobs = !BambusClient.config.turboMobs;
		MODELLE.clear();
	}

	/** Wie groß erscheinen Dinge gerade (Sichtfeld, Zoom, Auflösung)? */
	public static void sicht(Matrix4fc projektion) {
		bildpunkte = Math.abs(projektion.m11()) * Minecraft.getInstance().getWindow().getHeight() / 2f;
	}

	/** Bevor die Mobs eines Bildes ausgelesen werden. */
	public static void bild(Vec3 kameraOrt) {
		// Shaderpacks zeichnen Mobs auch aus Sicht der Sonne und hängen eigene Daten an die Eckpunkte
		an = BambusClient.config != null && BambusClient.config.turboMobs && !Turbo.shaderpackAn();
		long t = System.nanoTime();
		bildDauer = t - jetzt;
		jetzt = t;
		kamera = kameraOrt;
	}

	// ------------------------------------------------------------------ Items

	/** Nur solange die Welt eingereicht wird, sitzt die Kamera im Ursprung – im Inventar gilt das nicht. */
	public static void inWelt(boolean w) {
		inWelt = w;
	}

	/** @param verdeckt ob die Grafikkarte Rückseiten bei diesem Item ohnehin weglässt */
	public static List<BakedQuad> sichtbar(List<BakedQuad> flaechen, Matrix4f lage, boolean verdeckt) {
		if (!inWelt || !verdeckt || flaechen.size() < 6 || !an) return flaechen;
		// Gespiegelt wären Vorder- und Rückseiten vertauscht
		if (!(lage.determinant3x3() > 1e-12f)) return flaechen;
		BakedQuad erste = flaechen.getFirst();
		ItemFlaechen f = MODELLE.get(erste);
		if (f == null || !f.passt(flaechen)) {
			if (MODELLE.size() >= HOECHSTENS_MODELLE) MODELLE.clear();
			MODELLE.put(erste, f = new ItemFlaechen(flaechen));
		}
		lage.invertAffine(UMKEHR).getTranslation(KAMERA);
		lage.transformPosition(MITTE.set(0.5f));
		float groesse = Math.max(spalte(lage.m00(), lage.m01(), lage.m02()), Math.max(spalte(lage.m10(), lage.m11(), lage.m12()), spalte(lage.m20(), lage.m21(), lage.m22())));
		return f.sichtbar(KAMERA, WACKELN / groesse, groesse * bildpunkte / Math.max(0.05f, MITTE.length()));
	}

	private static float spalte(float x, float y, float z) {
		return Mth.sqrt(x * x + y * y + z * z);
	}

	// ------------------------------------------------------------------ Mobs

	/** Was an jedem Mob gemerkt wird. */
	public interface Gemerkt {
		EntityRenderState bambus$zustand();
		long bambus$zeit();
		void bambus$merke(EntityRenderState zustand, long zeit);
		ModellSpeicher bambus$modelle();
	}

	/** Was an jedem ausgelesenen Zustand hängt: die Modelle, die daraus schon berechnet wurden (null = nicht merken). */
	public interface Zustand {
		ModellSpeicher bambus$speicher();
		void bambus$speicher(ModellSpeicher speicher);
	}

	/** Der zuletzt ausgelesene Zustand mit aktueller Position – oder null, wenn neu ausgelesen werden muss. */
	public static EntityRenderState gemerkt(Entity mob, float teil) {
		Gemerkt g = (Gemerkt) mob;
		EntityRenderState z = g.bambus$zustand();
		if (z == null) return null;
		long takt = an ? takt(mob, z) : 0;
		if (jetzt - g.bambus$zeit() >= takt) {
			g.bambus$merke(null, 0);
			return null;
		}
		z.x = Mth.lerp(teil, mob.xOld, mob.getX());
		z.y = Mth.lerp(teil, mob.yOld, mob.getY());
		z.z = Mth.lerp(teil, mob.zOld, mob.getZ());
		ModellSpeicher m = ((Zustand) z).bambus$speicher();
		if (m != null) m.ort(z.x - kamera.x, z.y - kamera.y, z.z - kamera.z);
		return z;
	}

	public static void merke(Entity mob, EntityRenderState zustand) {
		long takt = an ? takt(mob, zustand) : 0;
		if (takt == 0) return;
		Gemerkt g = (Gemerkt) mob;
		g.bambus$merke(zustand, jetzt);
		// Merken lohnt sich nur, wenn der Zustand mindestens zwei weitere Bilder gilt
		if (bildDauer * 2 >= takt) return;
		ModellSpeicher m = g.bambus$modelle();
		m.leeren();
		m.ort(zustand.x - kamera.x, zustand.y - kamera.y, zustand.z - kamera.z);
		((Zustand) zustand).bambus$speicher(m);
	}

	/** Wie lange der Zustand gelten darf: 0 = in jedem Bild neu. */
	private static long takt(Entity mob, EntityRenderState z) {
		// Leinen und Reittiere hängen an der Position anderer
		if (jetzt == 0 || z.leashStates != null || mob.isPassenger() || mob.isVehicle()) return 0;
		double weite = z.distanceToCameraSq;
		float hoehe = Math.max(z.boundingBoxHeight, z.boundingBoxWidth) * bildpunkte;
		if (weite * GROSS * GROSS < (double) hoehe * hoehe) return 0;
		return weite * MITTEL * MITTEL < (double) hoehe * hoehe ? TAKT_MITTEL : TAKT_KLEIN;
	}

	// ------------------------------------------------------------------ Modelle

	/**
	 * Zeichnet ein Modell aus dem Speicher. false = ganz normal zeichnen, danach {@link #gezeichnet}.
	 * @param zustand der ausgelesene Zustand, aus dem das Modell entsteht
	 */
	public static boolean ausSpeicher(Object zustand, Object ziel, Object modell, Object art, Object bild, int licht, int ueberzug, int farbe, Matrix4f lage) {
		puffer = null;
		ModellSpeicher s = zustand instanceof Zustand z ? z.bambus$speicher() : null;
		if (s == null || !(ziel instanceof ModellSpeicher.Puffer p)) return false;
		int anzahl = p.bambus$anzahl();
		if (anzahl < 0) return false;
		if (s.zeichne(p, modell, art, bild, licht, ueberzug, farbe, lage)) return true;
		puffer = p;
		vorher = anzahl;
		return false;
	}

	/** Das Modell wurde normal gezeichnet: Ergebnis für die nächsten Bilder merken. */
	public static void gezeichnet(Object zustand, Object modell, Object art, Object bild, int licht, int ueberzug, int farbe, Matrix4f lage) {
		if (puffer == null) return;
		ModellSpeicher.Puffer p = puffer;
		puffer = null;
		int neu = p.bambus$anzahl() - vorher;
		if (neu >= 0) ((Zustand) zustand).bambus$speicher().merke(p, neu, modell, art, bild, licht, ueberzug, farbe, lage);
	}
}
