package de.bambus.client.hud;

import de.bambus.client.BambusClient;
import de.bambus.client.BambusConfig;
import de.bambus.client.Einstellbar;
import de.bambus.client.Einstellung;
import de.bambus.client.Farben;
import de.bambus.client.screen.Ui;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

import java.util.ArrayList;
import java.util.List;

public abstract class HudModul implements Einstellbar {

	public final class Option {
		public final String schluessel;
		public final String name;
		private final boolean standard;

		private Option(String schluessel, String name, boolean standard) {
			this.schluessel = schluessel;
			this.name = name;
			this.standard = standard;
		}

		public boolean an() {
			Boolean wert = optionenSpeicher().get(schluessel);
			return wert != null ? wert : standard;
		}

		public void umschalten() {
			optionenSpeicher().put(schluessel, !an());
		}
	}

	private final List<Option> optionen = new ArrayList<>();
	public final Option hintergrund = option("hintergrund", "Hintergrund", true);

	public final String id;
	public final String name;
	private final int stdX;
	private final int stdY;
	private final boolean stdAn;
	public final String beschreibung;
	public final String kategorie;

	protected HudModul(String id, String name, int stdX, int stdY) {
		this(id, name, stdX, stdY, true, "", "HUD");
	}

	protected HudModul(String id, String name, int stdX, int stdY, boolean stdAn, String beschreibung, String kategorie) {
		this.id = id;
		this.name = name;
		this.stdX = stdX;
		this.stdY = stdY;
		this.stdAn = stdAn;
		this.beschreibung = beschreibung;
		this.kategorie = kategorie;
	}

	protected final Option option(String schluessel, String name, boolean standard) {
		Option o = new Option(schluessel, name, standard);
		optionen.add(o);
		return o;
	}

	public void optionenZuruecksetzen() {
		optionenSpeicher().clear();
	}

	@Override
	public String titel() {
		return name;
	}

	@Override
	public String symbol() {
		return id;
	}

	@Override
	public List<Einstellung> einstellungen() {
		List<Einstellung> liste = new ArrayList<>();
		for (Option o : optionen) {
			liste.add(new Einstellung.Schalter(o.name, o::an, o::umschalten));
		}
		return liste;
	}

	@Override
	public void standard() {
		optionenZuruecksetzen();
	}

	private java.util.Map<String, Boolean> optionenSpeicher() {
		BambusConfig.ModulPos p = pos();
		if (p.optionen == null) {
			p.optionen = new java.util.LinkedHashMap<>();
		}
		return p.optionen;
	}

	public abstract int breite(Minecraft mc, boolean editor);

	public abstract int hoehe(Minecraft mc, boolean editor);

	public abstract void zeichne(GuiGraphics g, Minecraft mc, int x, int y, boolean editor);

	public BambusConfig.ModulPos pos() {
		return BambusClient.config.modul(id, stdX, stdY, stdAn);
	}

	public void zuruecksetzen() {
		BambusConfig.ModulPos p = pos();
		p.x = stdX;
		p.y = stdY;
		p.groesse = 1f;
	}

	public float skala() {
		float s = pos().groesse;
		return (s >= 0.5f && s <= 2.5f) ? s : 1f;
	}

	public int breiteS(Minecraft mc, boolean editor) {
		return Math.round(breite(mc, editor) * skala());
	}

	public int hoeheS(Minecraft mc, boolean editor) {
		return Math.round(hoehe(mc, editor) * skala());
	}

	public static final int MITTE = 20000;

	public int x(Minecraft mc, boolean editor) {
		int max = mc.getWindow().getGuiScaledWidth() - breiteS(mc, editor);
		if (pos().x == MITTE) return Math.max(0, max / 2);
		return Math.max(0, Math.min(pos().x, max));
	}

	public int y(Minecraft mc, boolean editor) {
		int max = mc.getWindow().getGuiScaledHeight() - hoeheS(mc, editor);
		return Math.max(0, Math.min(pos().y, max));
	}

	public void zeichneAnPosition(GuiGraphics g, Minecraft mc, boolean editor) {
		if (breite(mc, editor) <= 0 || hoehe(mc, editor) <= 0) {
			return;
		}
		float s = skala();
		if (s == 1f) {
			zeichne(g, mc, x(mc, editor), y(mc, editor), editor);
			return;
		}
		g.pose().pushMatrix();
		g.pose().translate(x(mc, editor), y(mc, editor));
		g.pose().scale(s, s);
		zeichne(g, mc, 0, 0, editor);
		g.pose().popMatrix();
	}

	protected void panel(GuiGraphics g, int x, int y, int b, int h) {
		if (!hintergrund.an()) {
			return;
		}
		if (BambusClient.config.neuesDesign) {
			Ui.hudKarte(g, x, y, b, h);
			return;
		}
		g.fill(x, y, x + b, y + h, Farben.HINTERGRUND);
		if (BambusClient.config.verlauf) {
			g.fillGradient(x, y, x + 2, y + h, Farben.NEON, Farben.NEON_CYAN);
		} else {
			g.fill(x, y, x + 2, y + h, Farben.GRUEN);
		}
	}
}
