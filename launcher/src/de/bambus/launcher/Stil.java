package de.bambus.launcher;

import java.awt.Color;
import java.util.List;
import java.util.Properties;

/** Ein Style des Launchers: Hintergrund, Farbe, SPIELEN-Knopf und Ecken unter einem Namen. */
final class Stil {

	/** Fertige Styles, die immer da sind. */
	static final Stil[] FERTIG = {
			new Stil("Bambus", "bambuswald", 0, "", "glas", false),
			new Stil("Ozean", "partikel", 1, "", "glas", false),
			new Stil("Sakura", "bambuswald", 2, "", "glas", false),
			new Stil("Gold", "gitter", 3, "", "flaeche", false),
			new Stil("Amethyst", "bambuswald", 4, "", "verlauf", false),
			new Stil("Synthwave", "synthwave", 2, "", "verlauf", true),
			new Stil("Polarlicht", "aurora", 5, "", "glas", false),
			new Stil("Matrix", "datenregen", 0, "", "flaeche", true),
			new Stil("Regenbogen", "partikel", 6, "", "verlauf", false),
	};

	final String name, hintergrund, eigeneFarben, spielKnopf;
	final int thema;
	final boolean kantig;

	/** @param eigeneFarben die drei selbst gemischten Farben („RRGGBB,RRGGBB,RRGGBB“) – nur beim Thema EIGEN wichtig */
	Stil(String name, String hintergrund, int thema, String eigeneFarben, String spielKnopf, boolean kantig) {
		this.name = name;
		this.hintergrund = hintergrund;
		this.thema = thema;
		this.eigeneFarben = eigeneFarben;
		this.spielKnopf = spielKnopf;
		this.kantig = kantig;
	}

	/** Haupt-, Akzent- und zweite Akzentfarbe. */
	Color[] farben() {
		if (thema != NeonUI.EIGEN) return NeonUI.themaFarben(thema);
		String[] f = eigeneFarben.split(",");
		return new Color[] {NeonUI.farbe(f[0]), NeonUI.farbe(f[1]), NeonUI.farbe(f[2])};
	}

	boolean gleicht(Stil s) {
		return hintergrund.equals(s.hintergrund) && thema == s.thema && (thema != NeonUI.EIGEN || eigeneFarben.equals(s.eigeneFarben))
				&& (!NeonUI.neu || spielKnopf.equals(s.spielKnopf) && kantig == s.kantig);   // Klassisch kennt nur einen Knopf und eine Eckenform
	}

	static void speichere(Properties p, List<Stil> stile) {
		p.setProperty("stile", String.valueOf(stile.size()));
		for (int i = 0; i < stile.size(); i++) {
			Stil s = stile.get(i);
			String k = "stil." + i + ".";
			p.setProperty(k + "name", s.name);
			p.setProperty(k + "hintergrund", s.hintergrund);
			p.setProperty(k + "thema", String.valueOf(s.thema));
			p.setProperty(k + "farben", s.eigeneFarben);
			p.setProperty(k + "spielKnopf", s.spielKnopf);
			p.setProperty(k + "kantig", String.valueOf(s.kantig));
		}
	}

	static void lade(Properties p, List<Stil> stile) {
		stile.clear();
		int anzahl = Integer.parseInt(p.getProperty("stile", "0"));
		for (int i = 0; i < anzahl; i++) {
			String k = "stil." + i + ".";
			String name = p.getProperty(k + "name");
			if (name == null) continue;
			stile.add(new Stil(name, p.getProperty(k + "hintergrund", "bambuswald"), Integer.parseInt(p.getProperty(k + "thema", "0")),
					p.getProperty(k + "farben", ""), p.getProperty(k + "spielKnopf", "glas"), Boolean.parseBoolean(p.getProperty(k + "kantig"))));
		}
	}
}
