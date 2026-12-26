package de.bambus.launcher;

import java.awt.Component;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;

/** Zeigt groß, wie der Launcher mit einem {@link Aufbau} aussieht – mit Knopf, um ihn gleich zu nehmen. */
final class AufbauFenster extends BambusFenster {

	private static final int BILD_B = 900, BILD_Y = 62;
	/** Mitgelieferte Aufnahmen beider Launcher je Sprache. */
	private static final Map<String, BufferedImage> BILDER = new HashMap<>();

	private final BufferedImage bild;
	private boolean genommen;

	private AufbauFenster(Component eltern, String titel, BufferedImage bild) {
		super(eltern, titel);
		this.bild = bild;
	}

	/** Aufnahme des Launchers mit diesem Aufbau oder null. */
	static BufferedImage bild(String aufbau) {
		return BILDER.computeIfAbsent(aufbau + (Sprache.englisch() ? "-en" : "-de"),
				n -> (BufferedImage) BambusLauncher.bild("/launcher-" + n + ".jpg"));
	}

	/** Öffnet die große Ansicht; true = „Diesen nehmen“ gedrückt. waehlbar = er ist noch nicht gewählt. */
	static boolean zeige(Component eltern, String aufbau, String titel, boolean waehlbar) {
		BufferedImage bild = bild(aufbau);
		if (bild == null) return false;
		AufbauFenster f = new AufbauFenster(eltern, titel, bild);
		int b = BILD_B + 2 * RAND, y = BILD_Y + f.bildHoehe() + 18, x = b - RAND;
		if (waehlbar) f.knopf("DIESEN NEHMEN", f.farbe, x -= 180, y, 180, f::bestaetigt);
		f.knopf("SCHLIESSEN", NeonUI.GRAU, x - (waehlbar ? 160 : 150), y, 150, f::dispose);
		f.oeffne(b, y + 38 + 22);
		return waehlbar && f.genommen;
	}

	private int bildHoehe() {
		return BILD_B * bild.getHeight() / bild.getWidth();
	}

	@Override
	void bestaetigt() {
		genommen = true;
		dispose();
	}

	@Override
	void zeichne(Graphics2D g) {
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
		g.drawImage(bild, RAND, BILD_Y, BILD_B, bildHoehe(), null);
	}
}
