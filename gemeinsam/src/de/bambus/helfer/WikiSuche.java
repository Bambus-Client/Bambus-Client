package de.bambus.helfer;

import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.regex.Pattern;

/**
 * Schlägt im Minecraft Wiki nach, was der Helfer nicht selbst weiß, und zeigt die ersten Sätze mit Quelle.
 * Gesendet werden nur die Suchwörter der Frage. Es wird nichts gespeichert: Die Texte gehören dem Wiki (CC BY-NC-SA 3.0).
 * {@link #antwort} wartet auf das Internet und darf nie im Zeichen-Thread laufen.
 */
public final class WikiSuche {

	private static final int WARTEN_MS = 6000, HOECHSTENS = 460;

	/** Seiten über einzelne Versionen – die enthalten fast jedes Wort, helfen aber selten. */
	private static final Pattern VERSION = Pattern.compile("^(\\d|Alpha|Beta|Classic|Indev|Infdev|Versionen|Vollversion|(Java|Bedrock|Pocket|Legacy|New).* Edition)|Pre-Release|Snapshot");

	/** Wörter, die sagen, was man wissen will, aber nicht worüber. */
	private static final Pattern TAETIGKEIT = Pattern.compile("(?i)funktionier\\w*|installier\\w*|bedeute\\w*|passier\\w*|benutz\\w*|verwend\\w*|aktivier\\w*|befehl|command|install|works?|working|meaning|means?|happens?|activate");

	private WikiSuche() {}

	/** Liefert immer eine Antwort: den Fund, sonst einen Hinweis, dass nichts da ist oder das Internet fehlt. */
	public static HelferWissen.Eintrag antwort(String frage, boolean en) {
		String suche = suchwoerter(frage);
		if (suche.isEmpty()) return unbekannt();
		try {
			String kern = laengstes(suche);
			HelferWissen.Eintrag e = suche(suche, en);
			if (e == null && !kern.equals(suche)) e = suche(kern, en);
			if (e == null) e = suche(suche, !en);
			return e != null ? e : unbekannt();
		} catch (Exception e) {   // offline, Zeitüberschreitung oder unerwartete Antwort
			return new HelferWissen.Eintrag("",
					"Das weiß ich nicht auswendig, und das Minecraft Wiki erreiche ich gerade nicht. Prüf deine Internetverbindung und frag dann noch einmal.",
					"I don't know that by heart, and I can't reach the Minecraft Wiki right now. Check your internet connection and ask again.");
		}
	}

	private static HelferWissen.Eintrag unbekannt() {
		return new HelferWissen.Eintrag("", HelferWissen.unbekannt(false), HelferWissen.unbekannt(true));
	}

	/** Die Frage ohne Füllwörter: „Wer ist eigentlich Herobrine?“ → „Herobrine“. */
	static String suchwoerter(String frage) {
		StringBuilder b = new StringBuilder();
		for (String w : frage.replaceAll("[^\\p{L}\\p{N}.\\- ]", " ").trim().split("\\s+")) {
			w = w.replaceAll("^[.\\-]+|[.\\-]+$", "");
			if (w.isEmpty() || HelferWissen.fuellwort(HelferWissen.norm(w))) continue;
			if (b.length() > 0) b.append(' ');
			b.append(w);
		}
		return b.length() > 100 ? b.substring(0, 100) : b.toString();
	}

	/** Das längste Wort ist meistens das Thema: „installiere Datapacks“ → „Datapacks“. */
	private static String laengstes(String suche) {
		String l = "";
		for (String w : suche.split(" ")) if (w.length() >= l.length() && !TAETIGKEIT.matcher(w).matches()) l = w;
		return l.isEmpty() ? suche : l;
	}

	private static HelferWissen.Eintrag suche(String suche, boolean en) throws Exception {
		String wiki = en ? "https://minecraft.wiki" : "https://de.minecraft.wiki";
		NodeList seiten = lade(wiki + "/api.php?action=query&format=xml&generator=search&gsrlimit=10&gsrnamespace=0&prop=extracts%7Cinfo&inprop=url"
				+ "&exintro=1&explaintext=1&exlimit=10&gsrsearch=" + URLEncoder.encode(suche, "UTF-8"));
		Element beste = null;
		int punkte = Integer.MIN_VALUE;
		for (int i = 0; i < seiten.getLength(); i++) {
			Element s = (Element) seiten.item(i);
			int p = punkte(s, suche);
			if (p > punkte) { punkte = p; beste = s; }
		}
		if (beste == null || punkte <= 0) return null;
		String titel = beste.getAttribute("title"), adresse = beste.getAttribute("fullurl"), text = kuerze(auszug(beste));
		HelferWissen.Eintrag e = new HelferWissen.Eintrag("",
				(text.isEmpty() ? "Dazu hat das Minecraft Wiki eine eigene Seite." : text) + "\n\nQuelle: Minecraft Wiki, „" + titel + "“ (CC BY-NC-SA 3.0)",
				(text.isEmpty() ? "The Minecraft Wiki has a page about this." : text) + "\n\nSource: Minecraft Wiki, “" + titel + "” (CC BY-NC-SA 3.0)");
		return adresse.startsWith(wiki + "/") ? e.aktion("Im Wiki weiterlesen", "Read on in the wiki", adresse) : e;
	}

	/** Wie gut eine Seite passt: Wörter im Titel zählen am meisten, dann im Text, dann der Platz in der Trefferliste. */
	private static int punkte(Element seite, String suche) {
		if (VERSION.matcher(seite.getAttribute("title")).find() && !suche.matches(".*\\d.*")) return 0;
		String titel = " " + HelferWissen.norm(seite.getAttribute("title")) + " ", text = " " + HelferWissen.norm(auszug(seite)) + " ";
		int p = 0, treffer = 0;
		String[] woerter = HelferWissen.norm(suche).split(" ");
		for (String w : woerter) {
			String stamm = HelferWissen.stamm(w);
			boolean imTitel = titel.contains(" " + stamm), imText = text.contains(" " + stamm);
			p += imTitel ? 20 : imText ? 8 : 0;
			if (imTitel || imText) treffer++;
		}
		int platz = Integer.parseInt("0" + seite.getAttribute("index"));
		if (platz == 1 && woerter.length == 1) treffer++;                // gefunden über eine Weiterleitung: „Weltgrenze“ → „Weltbarriere“
		if (treffer * 2 < woerter.length || p < 20 && (platz > 1 || text.length() < 60)) return 0;
		if (titel.trim().equals(HelferWissen.norm(suche))) p += 40;
		p -= Math.max(0, titel.split(" ").length - woerter.length) * 3;
		return p - platz * 2 + 20;
	}

	private static String auszug(Element seite) {
		NodeList l = seite.getElementsByTagName("extract");
		return l.getLength() == 0 ? "" : l.item(0).getTextContent().replaceAll("\\s+", " ").trim();
	}

	/** Kürzt auf ganze Sätze. */
	static String kuerze(String s) {
		if (s.length() <= HOECHSTENS) return s;
		int ende = -1;
		for (int i = 80; i < HOECHSTENS; i++) {
			if (".!?".indexOf(s.charAt(i)) >= 0 && s.charAt(i + 1) == ' ' && !Character.isDigit(s.charAt(i - 1)) && s.charAt(i - 2) != ' ' && s.charAt(i - 2) != '.') ende = i + 1;
		}
		return ende > 0 ? s.substring(0, ende) : s.substring(0, s.lastIndexOf(' ', HOECHSTENS)) + " …";
	}

	private static NodeList lade(String adresse) throws Exception {
		HttpURLConnection c = (HttpURLConnection) new URL(adresse).openConnection();
		c.setConnectTimeout(WARTEN_MS);
		c.setReadTimeout(WARTEN_MS);
		c.setRequestProperty("User-Agent", "MinecraftHelper/1.0");
		try {
			if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
			DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
			f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);   // keine fremden Dateien nachladen
			try (InputStream in = c.getInputStream()) {
				return f.newDocumentBuilder().parse(in).getElementsByTagName("page");
			}
		} finally {
			c.disconnect();
		}
	}
}
