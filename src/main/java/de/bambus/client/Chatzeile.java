package de.bambus.client;

import java.util.Collection;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class Chatzeile {

	private static final String[] SIEG = {"victory", "you won", "winner", "gewonnen", "sieg!", "1. platz", "gewinner"};
	private static final String[] DRACHE = {"free the end", "das ende befreien"};

	private Chatzeile() {}

	static boolean sieg(String text, String ich, Collection<String> spieler) {
		if (!enthaelt(text, SIEG) || vonSpieler(text, spieler)) return false;
		return nennt(text, ich) || spieler.stream().noneMatch(s -> nennt(text, s));
	}

	static boolean drache(String text, String ich, Collection<String> spieler) {
		return enthaelt(text, DRACHE) && nennt(text, ich) && !vonSpieler(text, spieler);
	}

	private static boolean enthaelt(String text, String[] woerter) {
		String t = text.toLowerCase(Locale.ROOT);
		for (String w : woerter) if (t.contains(w)) return true;
		return false;
	}

	private static boolean vonSpieler(String text, Collection<String> spieler) {
		for (String s : spieler) {
			Matcher m = name(s).matcher(text);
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
