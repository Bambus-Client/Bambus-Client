package de.bambus.client.emote;

import net.minecraft.client.gui.GuiGraphics;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class EmoteFigur {

	private EmoteFigur() {}

	private static final Pose POSE = new Pose();

	public static void zeichne(GuiGraphics g, Emote e, float t, float cx, float cy, float s, int farbe) {
		Pose p = e.pose(t, POSE);
		float d = s * 0.6f;
		cy -= p.hoehe * 8 * s;

		g.pose().pushMatrix();
		g.pose().translate(cx, cy);
		g.pose().rotate((float) Math.toRadians(p.neigung) * 0.4f + p.koerperZ * 0.6f);
		glied(g, -s, 0, p.rBeinX, p.rBeinY, p.rBeinZ, p.rKnie, p.rKnieRichtung, 6 * s, d, farbe);
		glied(g, s, 0, p.lBeinX, p.lBeinY, p.lBeinZ, p.lKnie, p.lKnieRichtung, 6 * s, d, farbe);
		g.fill(Math.round(-1.5f * s), Math.round(-6 * s), Math.round(1.5f * s), 0, farbe);
		g.pose().pushMatrix();
		g.pose().translate(0, -6 * s);
		g.pose().rotate(-p.kopfZ);
		g.fill(Math.round(-2 * s), Math.round(-4.4f * s), Math.round(2 * s), Math.round(-0.4f * s), farbe);
		g.pose().popMatrix();
		glied(g, -2.2f * s, -5.6f * s, p.rArmX, p.rArmY, p.rArmZ, p.rEllbogen, p.rEllbogenRichtung, 5.5f * s, d, farbe);
		glied(g, 2.2f * s, -5.6f * s, p.lArmX, p.lArmY, p.lArmZ, p.lEllbogen, p.lEllbogenRichtung, 5.5f * s, d, farbe);
		g.pose().popMatrix();
	}

	private static void glied(GuiGraphics g, float x, float y, float rx, float ry, float rz, float beuge, float richtung,
							  float laenge, float dicke, int farbe) {
		Quaternionf dreh = new Quaternionf().rotationZYX(rz, ry, rx);
		Vector3f oben = dreh.transform(new Vector3f(0, laenge / 2, 0));
		Vector3f unten = dreh.transform(Knick.drehung(beuge, richtung).transform(new Vector3f(0, laenge / 2, 0)));
		strich(g, x, y, oben, dicke, farbe);
		strich(g, x - oben.x, y + oben.y, unten, dicke, farbe);
	}

	private static void strich(GuiGraphics g, float x, float y, Vector3f r, float dicke, int farbe) {
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().rotate((float) Math.atan2(r.x, r.y));
		g.fill(Math.round(-dicke), 0, Math.round(dicke), Math.max(1, Math.round((float) Math.hypot(r.x, r.y))), farbe);
		g.pose().popMatrix();
	}
}
