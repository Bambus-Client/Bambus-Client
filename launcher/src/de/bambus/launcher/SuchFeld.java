package de.bambus.launcher;

import java.awt.Graphics;
import java.awt.Graphics2D;

/** Eingabefeld mit Lupe und einem Hinweis, solange nichts drinsteht. */
final class SuchFeld extends NeonUI.Feld {

	private static final int TEXT_X = 38;
	private final String hinweis;

	SuchFeld(String hinweis) {
		super(TEXT_X);
		this.hinweis = hinweis;
		setFont(NeonUI.normal(13));
	}

	@Override
	protected void paintComponent(Graphics graphics) {
		super.paintComponent(graphics);
		Graphics2D g = NeonUI.glatt(graphics);
		NeonUI.icon(g, "suche", 13, getHeight() / 2 - 8, 16, NeonUI.GRAU);
		if (getText().isEmpty()) {
			g.setFont(getFont());
			g.setColor(NeonUI.alpha(NeonUI.GRAU, 170));
			g.drawString(NeonUI.passend(g, hinweis, getWidth() - TEXT_X - 10), TEXT_X, getHeight() / 2 + 5);
		}
		g.dispose();
	}
}
