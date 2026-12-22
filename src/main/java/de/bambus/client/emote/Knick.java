package de.bambus.client.emote;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.geom.ModelPart;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Zeichnet einen Quader, der in der Mitte abknickt – Arm mit Ellenbogen, Bein mit Knie. Jede Seitenfläche wird am
 * Gelenk geteilt; beide Hälften treffen sich auf der Winkelhalbierenden, darum entsteht weder Lücke noch Überlappung.
 */
public final class Knick {

	private Knick() {}

	/** Drehung des unteren Teils: um eine waagerechte Achse, die {@code richtung} dreht. */
	public static Quaternionf drehung(float beuge, float richtung) {
		return new Quaternionf().rotateAxis(beuge, (float) Math.cos(richtung), 0, (float) Math.sin(richtung));
	}

	public static void zeichne(PoseStack.Pose pose, VertexConsumer ziel, ModelPart.Cube q, int licht, int overlay, int farbe,
							   float beuge, float richtung, float hoehe) {
		float teilung = (hoehe - q.minY) / (q.maxY - q.minY);
		if (teilung <= 0 || teilung >= 1) {   // das Gelenk liegt nicht in diesem Quader
			q.compile(pose, ziel, licht, overlay, farbe);
			return;
		}
		Rechner r = new Rechner(pose, ziel, licht, overlay, farbe, drehung(beuge, richtung), (float) Math.tan(beuge / 2),
				(float) -Math.sin(richtung), (float) Math.cos(richtung), (q.minX + q.maxX) / 2, hoehe, (q.minZ + q.maxZ) / 2);
		float mitte = (q.minY + q.maxY) / 2;
		for (ModelPart.Polygon flaeche : q.polygons) {
			ModelPart.Vertex[] e = flaeche.vertices();
			boolean oben = false, unten = false;
			for (ModelPart.Vertex v : e) {
				if (v.y() < mitte) oben = true;
				else unten = true;
			}
			if (oben) r.flaeche(flaeche, false, unten, mitte, teilung);
			if (unten) r.flaeche(flaeche, true, oben, mitte, teilung);
		}
	}

	private record Rechner(PoseStack.Pose pose, VertexConsumer ziel, int licht, int overlay, int farbe, Quaternionf drehung,
						   float schraege, float bx, float bz, float cx, float cy, float cz) {

		/** Eine Fläche oder – bei Seitenflächen (geteilt) – ihre obere bzw. untere Hälfte. */
		void flaeche(ModelPart.Polygon f, boolean untere, boolean geteilt, float mitte, float teilung) {
			Vector3f n = new Vector3f(f.normal());
			if (untere) drehung.transform(n);
			pose.transformNormal(n, n);
			ModelPart.Vertex[] e = f.vertices();
			for (int i = 0; i < e.length; i++) {
				ModelPart.Vertex v = e[i];
				boolean unten = v.y() >= mitte;
				if (geteilt && unten != untere) am(v, partner(e, i, mitte), unten ? 1 - teilung : teilung, n);
				else if (untere) ecke(drehung.transform(new Vector3f(v.x() - cx, v.y() - cy, v.z() - cz)).add(cx, cy, cz), v.u(), v.v(), n);
				else ecke(new Vector3f(v.x(), v.y(), v.z()), v.u(), v.v(), n);
			}
		}

		/** Ecke auf der Schnittfläche am Gelenk (anteil = wie weit von v zum Partner am anderen Ende der Kante). */
		private void am(ModelPart.Vertex v, ModelPart.Vertex partner, float anteil, Vector3f n) {
			float x = v.x() - cx, z = v.z() - cz;
			ecke(new Vector3f(v.x(), cy - (x * bx + z * bz) * schraege, v.z()),
					v.u() + (partner.u() - v.u()) * anteil, v.v() + (partner.v() - v.v()) * anteil, n);
		}

		private static ModelPart.Vertex partner(ModelPart.Vertex[] e, int i, float mitte) {
			ModelPart.Vertex davor = e[(i + e.length - 1) % e.length], danach = e[(i + 1) % e.length];
			return (davor.y() < mitte) != (e[i].y() < mitte) ? davor : danach;
		}

		private void ecke(Vector3f p, float u, float v, Vector3f n) {
			pose.pose().transformPosition(p.div(16));
			ziel.addVertex(p.x, p.y, p.z, farbe, u, v, overlay, licht, n.x, n.y, n.z);
		}
	}
}
