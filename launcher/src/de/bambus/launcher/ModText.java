package de.bambus.launcher;

import java.util.ArrayList;
import java.util.List;

/**
 * Macht aus der Beschreibung einer Mod (Markdown und HTML gemischt, wie bei Modrinth und CurseForge) einfache
 * Absätze zum Zeichnen: Überschriften, Punkte und Text. Bilder, Links und Tabellenlinien fallen weg.
 */
final class ModText {

	enum Art { TEXT, TITEL, PUNKT }

	/** Mehr liest im Launcher niemand; der Rest steht auf der Seite der Mod. */
	private static final int MAX_ZEICHEN = 40_000, MAX_ABSAETZE = 160;

	final Art art;
	final String text;

	private ModText(Art art, String text) {
		this.art = art;
		this.text = text;
	}

	static List<ModText> lies(String roh) {
		String s = roh.length() > MAX_ZEICHEN ? roh.substring(0, MAX_ZEICHEN) : roh;
		s = s.replace("\r", "")
				.replaceAll("(?s)<!--.*?-->", "")
				.replaceAll("(?is)<(style|script|iframe)\\b.*?</\\1>", "")
				.replaceAll("(?i)<img\\b[^>]*>", "")
				.replaceAll("!\\[[^\\]]*\\](\\([^)]*\\)|\\[[^\\]]*\\])", "")
				.replaceAll("(?i)<h[1-6]\\b[^>]*>", "\n\n# ").replaceAll("(?i)</h[1-6]>", "\n\n")
				.replaceAll("(?i)<li\\b[^>]*>\\s*", "\n- ")
				.replaceAll("(?i)<br\\s*/?>", "\n\n")
				.replaceAll("(?i)</?(p|div|center|ul|ol|table|tr|blockquote|details|summary|hr)\\b[^>]*>", "\n\n")
				.replaceAll("</?[a-zA-Z][^>]*>", "")
				.replaceAll("\\[([^\\]]*)\\]\\([^)]*\\)", "$1")
				.replaceAll("(?m)^\\s*\\[[^\\]]+\\]:.*$", "")
				.replaceAll("\\[([^\\]]+)\\]\\[[^\\]]*\\]", "$1");
		List<ModText> absaetze = new ArrayList<>();
		StringBuilder offen = new StringBuilder();
		Art art = Art.TEXT;
		for (String zeile : s.split("\n")) {
			String z = zeile.trim();
			while (z.startsWith(">")) z = z.substring(1).trim();
			if (z.isEmpty() || nurStriche(z)) {
				art = schliesse(absaetze, offen, art);
				continue;
			}
			int rauten = 0;
			while (rauten < z.length() && z.charAt(rauten) == '#') rauten++;
			if (rauten > 0 && rauten <= 6) {
				schliesse(absaetze, offen, art);
				offen.append(z.substring(rauten).trim());
				art = schliesse(absaetze, offen, Art.TITEL);
				continue;
			}
			String punkt = z.replaceFirst("^([-*+•]|\\d{1,2}[.)])\\s+", "");
			if (punkt.length() < z.length()) {
				schliesse(absaetze, offen, art);
				art = Art.PUNKT;
				z = punkt;
			}
			if (offen.length() > 0) offen.append(' ');
			offen.append(z);
		}
		schliesse(absaetze, offen, art);
		return absaetze.size() > MAX_ABSAETZE ? absaetze.subList(0, MAX_ABSAETZE) : absaetze;
	}

	/** Hängt den gesammelten Text als Absatz an und beginnt einen neuen. */
	private static Art schliesse(List<ModText> absaetze, StringBuilder offen, Art art) {
		String t = schlicht(offen.toString());
		if (!t.isEmpty()) absaetze.add(new ModText(art, t));
		offen.setLength(0);
		return Art.TEXT;
	}

	/** Trennlinien, Tabellenlinien und die Zeilen um Code-Blöcke. */
	private static boolean nurStriche(String z) {
		if (z.startsWith("```") || z.startsWith("~~~")) return true;
		int zeichen = 0;
		for (int i = 0; i < z.length(); i++) {
			char c = z.charAt(i);
			if (c == ' ') continue;
			if ("-*_=|:".indexOf(c) < 0) return false;
			zeichen++;
		}
		return zeichen >= 3;
	}

	/** Auszeichnungen (fett, kursiv, Code) und HTML-Zeichen auflösen. */
	private static String schlicht(String s) {
		return s.replace("**", "").replace("__", "").replace("~~", "").replace("`", "")
				.replaceAll("(?<![\\w*])\\*([^*]+)\\*(?![\\w*])", "$1").replaceAll("(?<!\\w)_([^_]+)_(?!\\w)", "$1")
				.replaceAll("\\\\([\\\\`*_{}\\[\\]()#+.!|~>-])", "$1")
				.replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
				.replace("&#39;", "'").replace("&apos;", "'").replace("&amp;", "&")
				.replace('|', ' ').replaceAll("\\s+", " ").trim();
	}
}
