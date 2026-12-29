package de.bambus.client.vulkan.paket;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

public final class Auswahl {

	public enum Art { LEER, PROFIL, SEITE, SCHALTER, WERT }

	public record Zeile(Art art, String name) {
	}

	private static final Zeile LEER = new Zeile(Art.LEER, "");

	private final Paket paket;
	private final Map<String, String> werte;
	private final Map<String, String> sprache = new HashMap<>();
	private final Map<String, Map<String, String>> profile = new LinkedHashMap<>();

	public Auswahl(Paket paket, Map<String, String> werte, boolean deutsch) {
		this.paket = paket;
		this.werte = new TreeMap<>(werte);
		liesSprache("en_us.lang");
		if (deutsch) liesSprache("de_de.lang");
		for (String k : paket.eigenschaften.keySet()) {
			if (k.startsWith("profile.")) profile.put(k.substring(8), profil(k.substring(8), 0));
		}
	}

	private void liesSprache(String datei) {
		String s = paket.suche("lang/" + datei);
		if (s == null) return;
		for (String z : s.split("\\r?\\n")) {
			int i = z.indexOf('=');
			if (i > 0 && !z.startsWith("#")) sprache.put(z.substring(0, i).strip(), z.substring(i + 1).strip().replaceAll("[§&][0-9a-fk-orA-FK-OR]", ""));
		}
	}

	private Map<String, String> profil(String name, int tiefe) {
		Map<String, String> aus = new LinkedHashMap<>();
		String s = paket.eigenschaften.get("profile." + name);
		if (s == null || tiefe > 16) return aus;
		for (String t : s.split("\\s+")) {
			if (t.startsWith("profile.")) {
				aus.putAll(profil(t.substring(8), tiefe + 1));
				continue;
			}
			int i = t.indexOf('=') >= 0 ? t.indexOf('=') : t.indexOf(':');
			String n = i > 0 ? t.substring(0, i) : t.startsWith("!") ? t.substring(1) : t;
			if (paket.optionen.containsKey(n)) aus.put(n, i > 0 ? t.substring(i + 1) : t.startsWith("!") ? "false" : "true");
		}
		return aus;
	}

	public Map<String, String> werte() {
		return werte;
	}

	public String wert(String option) {
		return werte.getOrDefault(option, paket.optionen.get(option).vorgabe());
	}

	public void setze(String option, String wert) {
		if (wert.equals(paket.optionen.get(option).vorgabe())) werte.remove(option);
		else werte.put(option, wert);
	}

	public void weiter(String option, int schritt) {
		Paket.Option o = paket.optionen.get(option);
		if (o.schalter()) {
			setze(option, wert(option).equals("true") ? "false" : "true");
			return;
		}
		int i = o.auswahl().indexOf(wert(option));
		setze(option, o.auswahl().get(Math.floorMod(i + schritt, o.auswahl().size())));
	}

	public boolean hatProfile() {
		return !profile.isEmpty();
	}

	public String profil() {
		String bestes = null;
		int treffer = -1;
		for (Map.Entry<String, Map<String, String>> p : profile.entrySet()) {
			boolean passt = p.getValue().entrySet().stream().allMatch(e -> wert(e.getKey()).equals(e.getValue()));
			if (passt && p.getValue().size() > treffer) {
				bestes = p.getKey();
				treffer = p.getValue().size();
			}
		}
		return bestes;
	}

	public void naechstesProfil(int schritt) {
		if (profile.isEmpty()) return;
		List<String> namen = new ArrayList<>(profile.keySet());
		int i = namen.indexOf(profil());
		profile.get(namen.get(i < 0 ? 0 : Math.floorMod(i + schritt, namen.size()))).forEach(this::setze);
	}

	public List<Zeile> seite(String name) {
		String s = paket.eigenschaften.get(name.isEmpty() ? "screen" : "screen." + name);
		List<Zeile> aus = new ArrayList<>();
		if (s == null) {
			if (!name.isEmpty()) return aus;
			if (hatProfile()) aus.add(new Zeile(Art.PROFIL, ""));
			for (String o : paket.optionen.keySet()) aus.add(zeile(o));
			return aus;
		}
		for (String t : s.split("\\s+")) {
			Zeile z = t.equals("<profile>") ? hatProfile() ? new Zeile(Art.PROFIL, "") : LEER
					: t.startsWith("[") && t.endsWith("]") ? new Zeile(Art.SEITE, t.substring(1, t.length() - 1)) : t.equals("*") ? LEER : zeile(t);
			boolean leer = z.art == Art.LEER;
			if (!leer || !aus.isEmpty() && aus.get(aus.size() - 1).art != Art.LEER) aus.add(z);
		}
		while (!aus.isEmpty() && aus.get(aus.size() - 1).art == Art.LEER) aus.remove(aus.size() - 1);
		return aus;
	}

	private Zeile zeile(String option) {
		Paket.Option o = paket.optionen.get(option);
		return o == null || !o.schalter() && o.auswahl().size() < 2 ? LEER : new Zeile(o.schalter() ? Art.SCHALTER : Art.WERT, option);
	}

	private static String lesbar(String name) {
		return name.replace('_', ' ').strip();
	}

	public String titel(Zeile z) {
		return switch (z.art) {
			case LEER, PROFIL -> "";
			case SEITE -> sprache.getOrDefault("screen." + z.name, lesbar(z.name));
			case SCHALTER, WERT -> sprache.getOrDefault("option." + z.name, lesbar(z.name));
		};
	}

	public String erklaerung(Zeile z) {
		return sprache.getOrDefault((z.art == Art.SEITE ? "screen." : z.art == Art.PROFIL ? "profile" : "option.") + z.name + ".comment", "");
	}

	public String profilName() {
		String p = profil();
		return p == null ? null : sprache.getOrDefault("profile." + p, lesbar(p));
	}

	public String wertName(String option) {
		String w = wert(option);
		return sprache.getOrDefault("prefix." + option, "") + sprache.getOrDefault("value." + option + "." + w, w) + sprache.getOrDefault("suffix." + option, "");
	}
}
