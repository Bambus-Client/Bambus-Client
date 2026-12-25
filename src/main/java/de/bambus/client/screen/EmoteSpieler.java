package de.bambus.client.screen;

import de.bambus.client.Kosmetik;
import de.bambus.client.emote.Emote;
import de.bambus.client.emote.EmoteFigur;
import de.bambus.client.emote.Emotes;
import de.bambus.client.render.OutfitZustand;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Der eigene Spieler (mit Skin, Cape und Kosmetik), der ein bestimmtes Emote vorführt – für Rad, Emote-Menü und Creator. */
public final class EmoteSpieler {

	private EmoteSpieler() {}

	/** Volle Helligkeit, damit das Modell im Menü nicht vom Licht in der Welt abhängt. */
	private static final int HELL = 0xF000F0;

	/** Von vorn, wie es Rad und Listen zeigen. */
	public static void zeichne(GuiGraphics g, Emote e, float t, int x1, int y1, int x2, int y2, int groesse) {
		zeichne(g, e, t, x1, y1, x2, y2, groesse, 0);
	}

	/**
	 * Zeichnet den Spieler in den Bereich (x1, y1)–(x2, y2) mit dem Emote zum Zeitpunkt t (e == null: steht einfach da).
	 * Ohne Welt gibt es keinen Spieler – dann tanzt eine Strichfigur.
	 * @param groesse  Maßstab wie im Inventar: Spielerhöhe ≈ 1,8 · groesse
	 * @param blick    um so viel Grad ist der Spieler gedreht (0 = von vorn)
	 */
	public static void zeichne(GuiGraphics g, Emote e, float t, int x1, int y1, int x2, int y2, int groesse, float blick) {
		zeichne(g, e, t, x1, y1, x2, y2, groesse, blick, new Quaternionf().rotateZ((float) Math.PI).rotateX((float) Math.toRadians(4)), null, null);
	}

	/**
	 * Wie oben, mit freier Kamera.
	 * @param drehung  Drehung der Ansicht: 180° um Z (oben ist oben), dann nach Wunsch um X
	 * @param versatz  Verschiebung der Füße aus der Mitte des Bereichs in Blöcken – null: die Figur steht mittig
	 */
	public static void zeichne(GuiGraphics g, Emote e, float t, int x1, int y1, int x2, int y2, int groesse, float blick,
							   Quaternionf drehung, Vector3f versatz) {
		zeichne(g, e, t, x1, y1, x2, y2, groesse, blick, drehung, versatz, null);
	}

	/**
	 * Anprobe: der Spieler steht still und trägt ein bestimmtes Outfit.
	 * @param mitte  diese Höhe (in Blöcken über dem Boden) liegt in der Mitte des Bereichs – so lässt sich z. B. der Kopf zeigen
	 */
	public static void anprobe(GuiGraphics g, Kosmetik.Outfit outfit, int x1, int y1, int x2, int y2, int groesse, float blick, float mitte) {
		zeichne(g, null, 0, x1, y1, x2, y2, groesse, blick, new Quaternionf().rotateZ((float) Math.PI).rotateX((float) Math.toRadians(4)),
				new Vector3f(0, mitte, 0), outfit);
	}

	private static void zeichne(GuiGraphics g, Emote e, float t, int x1, int y1, int x2, int y2, int groesse, float blick,
								Quaternionf drehung, Vector3f versatz, Kosmetik.Outfit outfit) {
		Minecraft mc = Minecraft.getInstance();
		if (x2 <= x1 || y2 <= y1 || groesse <= 0) return;
		if (mc.player == null) {
			if (e != null) {
				EmoteFigur.zeichne(g, e, e.schleife() ? t : t % (e.dauer() + 0.8f), (x1 + x2) / 2f, (y1 + y2) / 2f + groesse * 0.1f,
						groesse * 0.13f, e.farbe());
			}
			return;
		}
		EntityRenderState z;
		Emotes.erzwinge(e, t);   // gilt nur für dieses eine Modell
		try {
			z = mc.getEntityRenderDispatcher().getRenderer(mc.player).createRenderState(mc.player, 1f);
		} finally {
			Emotes.erzwinge(null, 0);
		}
		if (z instanceof OutfitZustand o) o.bambus$setzeOutfit(outfit);
		z.lightCoords = HELL;
		z.shadowPieces.clear();
		z.outlineColor = 0;
		if (z instanceof LivingEntityRenderState l) {
			l.bodyRot = 180 + blick;
			l.yRot = 0;
			l.xRot = 0;
			l.boundingBoxWidth /= l.scale;
			l.boundingBoxHeight /= l.scale;
			l.scale = 1;
		}
		Quaternionf kamera = new Quaternionf().rotateZ((float) -Math.PI).mul(drehung);
		if (versatz == null) versatz = new Vector3f(0, z.boundingBoxHeight / 2 + 0.0625f, 0);
		g.enableScissor(x1, y1, x2, y2);
		g.submitEntityRenderState(z, groesse, versatz, drehung, kamera, x1, y1, x2, y2);
		g.disableScissor();
	}
}
