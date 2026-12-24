package de.bambus.client;

import java.util.Collection;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Versteht Meldungen des Servers für Quests und Erfolge. Was Spieler in den Chat schreiben, zählt nie. */
final class Chatzeile {

	private static final String[] SIEG = {"victory", "you won", "winner", "gewonnen", "sieg!", "1. platz", "gewinner"};
	/** So heißt der Fortschritt für den besiegten Drachen. */
	private static final String[] DRACHE = {"free the end", "das ende befreien"};

	private Chatzeile() {}

	/** Hast du gewonnen? Meldungen über den Sieg eines anderen Spielers zählen nicht. */
	static boolean sieg(String text, String ich, Collection<String> spieler) {
		if (!enthaelt(text, SIEG) || vonSpieler(text, spieler)) return false;
		return nennt(text, ich) || spieler.stream().noneMatch(s -> nennt(text, s));
	}

	/** Meldet das Spiel, dass du den Drachen besiegt hast? */
	static boolean drache(String text, String ich, Collection<String> spieler) {
		return enthaelt(text, DRACHE) && nennt(text, ich) && !vonSpieler(text, spieler);
	}

	private static boolean enthaelt(String text, String[] woerter) {
		String t = text.toLowerCase(Locale.ROOT);
		for (String w : woerter) if (t.contains(w)) return true;
		return false;
	}

	/** „[Rang] Name: …“, „<Name> …“ oder „Name » …“: Viele Server schicken den Chat als eigene Meldung. */
	private static boolean vonSpieler(String text, Collection<String> spieler) {
		for (String s : spieler) {
			Matcher m = name(s).matcher(text);
			// Vor dem Namen darf nur ein Rang stehen, sonst ist es z. B. „BedWars » Name hat gewonnen: …“
			if (m.find() && text.substring(0, m.start()).matches("[^:»›]*")
					&& text.substring(m.end()).matches("(?s)\\s*(\\[[^]]*]\\s*)?[:»›>].*")) return true;
		}
		return false;
	}

	private static boolean nennt(String text, String spieler) {
		return name(spieler).matcher(text).find();
	}

	private static Pattern name(String spieler) {
		return Pattern.compile("(?<![A-Za-z0-9_])" + Pattern.quote(spieler) + "(?![A-Za-z0-9_])");
	}
}
