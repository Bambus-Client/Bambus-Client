package de.bambus.client.vulkan.paket;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class Vorprozessor {

	private static final Pattern BEFEHL = Pattern.compile("^\\s*#\\s*(\\w+)(.*)$", Pattern.DOTALL);
	private static final Pattern MAKRO = Pattern.compile("^\\s*(\\w+)(\\(([^)]*)\\))?(.*)$", Pattern.DOTALL);
	private static final Pattern DEFINIERT = Pattern.compile("\\bdefined\\s*(?:\\(\\s*(\\w+)\\s*\\)|(\\w+))");
	private static final Pattern DATEI = Pattern.compile("[\"<]([^\">]+)[\">]");
	private static final int TIEFE = 64;

	private static final Ausdruck.Umgebung LEER = new Ausdruck.Umgebung() {
		@Override
		public double[] wert(String name) {
			return new double[1];
		}

		@Override
		public double geglaettet(int nummer, double ziel, double hoch, double runter) {
			return ziel;
		}
	};

	interface Dateien {
		String lies(String pfad);
	}

	private record Makro(List<String> teile, String rumpf) {
	}

	private static final class Zweig {
		private final boolean aussen;
		private boolean an, gewaehlt;

		private Zweig(boolean aussen, boolean an) {
			this.aussen = aussen;
			this.an = this.gewaehlt = aussen && an;
		}
	}

	private final Map<String, Makro> makros = new HashMap<>();
	private final Dateien dateien;
	private final boolean ersetzen;
	private final Deque<Zweig> zweige = new ArrayDeque<>();
	private final StringBuilder offen = new StringBuilder(), code = new StringBuilder();
	final List<String> kommentare = new ArrayList<>();
	int version = 110;

	Vorprozessor(Dateien dateien, Map<String, String> werte, boolean ersetzen) {
		this.dateien = dateien;
		this.ersetzen = ersetzen;
		werte.forEach((k, v) -> makros.put(k, new Makro(null, v)));
	}

	String verarbeite(String pfad, String text) {
		datei(pfad, text, 0);
		leere();
		return code.toString();
	}

	private boolean an() {
		return zweige.isEmpty() || zweige.peek().an;
	}

	private void leere() {
		code.append(ersetzen ? ersetze(offen.toString(), Set.of()) : offen);
		offen.setLength(0);
	}

	private void datei(String pfad, String text, int tiefe) {
		if (tiefe > TIEFE) throw new IllegalArgumentException("Dateien binden sich gegenseitig ein: " + pfad);
		text = text.replace("\r\n", "\n").replace("\\\n", "");
		StringBuilder zeile = new StringBuilder();
		List<String> texte = new ArrayList<>();
		int n = text.length();
		for (int i = 0; i <= n; i++) {
			char c = i < n ? text.charAt(i) : '\n';
			if (ersetzen && c == '/' && i + 1 < n && (text.charAt(i + 1) == '/' || text.charAt(i + 1) == '*')) {
				boolean lang = text.charAt(i + 1) == '*';
				int ende = text.indexOf(lang ? "*/" : "\n", i + 2);
				if (ende < 0) ende = n;
				texte.add(text.substring(i + 2, ende));
				zeile.append(' ');
				i = lang ? ende + 1 : ende - 1;
			} else if (c != '\n') {
				zeile.append(c);
			} else {
				zeile(pfad, zeile.toString(), tiefe);
				if (an()) kommentare.addAll(texte);
				texte.clear();
				zeile.setLength(0);
			}
		}
	}

	private void zeile(String pfad, String z, int tiefe) {
		Matcher m = BEFEHL.matcher(z);
		if (!m.matches()) {
			if (an()) offen.append(z).append('\n');
			return;
		}
		String rest = m.group(2);
		switch (m.group(1)) {
			case "if" -> zweige.push(new Zweig(an(), an() && stimmt(rest)));
			case "ifdef" -> zweige.push(new Zweig(an(), makros.containsKey(rest.strip())));
			case "ifndef" -> zweige.push(new Zweig(an(), !makros.containsKey(rest.strip())));
			case "elif" -> {
				Zweig g = zweige.peek();
				if (g == null) return;
				g.an = g.aussen && !g.gewaehlt && stimmt(rest);
				g.gewaehlt |= g.an;
			}
			case "else" -> {
				Zweig g = zweige.peek();
				if (g == null) return;
				g.an = g.aussen && !g.gewaehlt;
				g.gewaehlt = true;
			}
			case "endif" -> zweige.poll();
			default -> {
				if (an()) befehl(pfad, m.group(1), rest, tiefe);
			}
		}
	}

	private void befehl(String pfad, String was, String rest, int tiefe) {
		switch (was) {
			case "define" -> {
				Matcher m = MAKRO.matcher(rest);
				if (!m.matches()) return;
				leere();
				List<String> teile = null;
				if (m.group(2) != null) {
					teile = new ArrayList<>();
					for (String t : m.group(3).split(",")) if (!t.isBlank()) teile.add(t.strip());
				}
				makros.put(m.group(1), new Makro(teile, m.group(4).strip()));
			}
			case "undef" -> {
				leere();
				makros.remove(rest.strip());
			}
			case "include" -> {
				Matcher m = DATEI.matcher(rest);
				if (!m.find()) return;
				String ziel = pfad(pfad, m.group(1)), inhalt = dateien.lies(ziel);
				if (inhalt == null) throw new IllegalArgumentException("Datei fehlt: " + ziel);
				datei(ziel, inhalt, tiefe + 1);
			}
			case "version" -> version = Integer.parseInt(rest.strip().split("\\s+")[0]);
			case "error" -> throw new IllegalArgumentException("Shader meldet: " + rest.strip());
			default -> {
			}
		}
	}

	static String pfad(String von, String ziel) {
		Deque<String> teile = new ArrayDeque<>();
		String ganz = ziel.startsWith("/") ? ziel : von.substring(0, von.lastIndexOf('/') + 1) + ziel;
		for (String t : ganz.split("/")) {
			if (t.equals("..")) teile.pollLast();
			else if (!t.isEmpty() && !t.equals(".")) teile.addLast(t);
		}
		return String.join("/", teile);
	}

	private boolean stimmt(String bedingung) {
		String s = DEFINIERT.matcher(bedingung).replaceAll(m -> makros.containsKey(m.group(1) != null ? m.group(1) : m.group(2)) ? "1" : "0");
		return Ausdruck.lies(ersetze(s, Set.of()).strip()).wahr(LEER);
	}

	private String ersetze(String s, Set<String> verboten) {
		StringBuilder aus = new StringBuilder(s.length());
		int n = s.length();
		for (int i = 0; i < n; ) {
			char c = s.charAt(i);
			if (!Character.isLetter(c) && c != '_') {
				if (Character.isDigit(c)) {
					int j = i;
					while (j < n && (Character.isLetterOrDigit(s.charAt(j)) || s.charAt(j) == '.')) j++;
					aus.append(s, i, j);
					i = j;
				} else {
					aus.append(c);
					i++;
				}
				continue;
			}
			int j = i;
			while (j < n && (Character.isLetterOrDigit(s.charAt(j)) || s.charAt(j) == '_')) j++;
			String wort = s.substring(i, j);
			Set<String> weiter = verboten;
			Makro m = verboten.contains(wort) ? null : makros.get(wort);
			while (m != null && m.teile == null) {
				weiter = mit(weiter, wort);
				String neu = ersetze(m.rumpf, weiter);
				Makro naechstes = weiter.contains(neu) ? null : makros.get(neu);
				if (naechstes == null || naechstes.teile == null) {
					aus.append(neu);
					m = null;
					wort = null;
				} else {
					wort = neu;
					m = naechstes;
				}
			}
			int k = j;
			while (m != null && k < n && Character.isWhitespace(s.charAt(k))) k++;
			if (m == null || k >= n || s.charAt(k) != '(') {
				if (wort != null) aus.append(wort);
				i = j;
				continue;
			}
			List<String> werte = new ArrayList<>();
			int ende = argumente(s, k, werte);
			if (ende < 0) {
				aus.append(wort);
				i = j;
				continue;
			}
			aus.append(ersetze(setze(m, werte, verboten), mit(weiter, wort)));
			i = ende;
		}
		return aus.toString();
	}

	private static Set<String> mit(Set<String> alle, String neu) {
		Set<String> s = new HashSet<>(alle);
		s.add(neu);
		return s;
	}

	private static int argumente(String s, int auf, List<String> werte) {
		int tiefe = 0, von = auf + 1;
		for (int i = auf; i < s.length(); i++) {
			char c = s.charAt(i);
			if (c == '(' || c == '[' || c == '{') tiefe++;
			if (c == ')' || c == ']' || c == '}') tiefe--;
			if (tiefe == 0 || tiefe == 1 && c == ',') {
				werte.add(s.substring(von, i).strip());
				von = i + 1;
			}
			if (tiefe == 0) return i + 1;
		}
		return -1;
	}

	private String setze(Makro m, List<String> werte, Set<String> verboten) {
		Map<String, String> roh = new HashMap<>();
		for (int i = 0; i < m.teile.size(); i++) roh.put(m.teile.get(i), i < werte.size() ? werte.get(i) : "");
		String s = Pattern.compile("(\\w+)\\s*##\\s*(\\w+)").matcher(m.rumpf)
				.replaceAll(x -> Matcher.quoteReplacement(roh.getOrDefault(x.group(1), x.group(1)) + roh.getOrDefault(x.group(2), x.group(2))));
		return Pattern.compile("\\b[A-Za-z_]\\w*\\b").matcher(s)
				.replaceAll(x -> Matcher.quoteReplacement(roh.containsKey(x.group()) ? ersetze(roh.get(x.group()), verboten) : x.group()));
	}
}
