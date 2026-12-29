package de.bambus.client.vulkan.paket;

import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;

public final class Paket {

	private static final long GRENZE = 512L << 20;
	private static final String CODE = ".*\\.(glsl|vsh|fsh|gsh|csh|inc|settings|h)";
	private static final Pattern SCHALTER = Pattern.compile("^(\\s*)(//+\\s*)?#define[ \\t]+(\\w+)[ \\t]*(?://(.*))?$");
	private static final Pattern WERT = Pattern.compile("^(\\s*#define[ \\t]+(\\w+)[ \\t]+)([^\\s/]+)([ \\t]*//[^\\[]*\\[([^\\]]*)\\].*)$");
	private static final Pattern FEST = Pattern.compile("^(\\s*const\\s+(?:int|float|bool)\\s+(\\w+)\\s*=\\s*)([^\\s;]+)(\\s*;[ \\t]*(?://[^\\[]*(?:\\[([^\\]]*)\\])?.*)?)$");
	private static final Set<String> GEHT_NICHT = Set.of("COLORED_LIGHTING", "WORLD_SPACE_REFLECTIONS");
	private static final Pattern FRAGE = Pattern.compile("#\\s*(?:ifdef|ifndef|if|elif)\\b(.*)");

	public record Option(String name, String vorgabe, List<String> auswahl) {

		public boolean schalter() {
			return auswahl.isEmpty();
		}
	}

	public record Quelle(String code, List<String> kommentare, int version) {
	}

	public final String name;
	public final Map<String, Option> optionen = new TreeMap<>();
	private final Map<String, String> gewaehlt = new HashMap<>();
	private final Map<String, byte[]> dateien = new HashMap<>();
	private final Map<String, String> texte = new HashMap<>();
	private final Map<String, String> umgebung;
	public final Map<String, String> eigenschaften = new LinkedHashMap<>();

	private Paket(String name, Map<String, String> umgebung) {
		this.name = name;
		this.umgebung = umgebung;
	}

	public static Paket lies(Path ort, Map<String, String> umgebung, Map<String, String> gewaehlt) throws IOException {
		Paket p = new Paket(ort.getFileName().toString(), umgebung);
		if (Files.isDirectory(ort)) p.ausOrdner(ort);
		else try {
			p.ausZip(ort);
		} catch (ZipException e) {
			throw new IOException("Die Datei ist kein ZIP oder beschädigt", e);
		}
		if (p.dateien.isEmpty()) throw new IOException("Kein Shaderpack: Der Ordner „shaders“ fehlt");
		p.sucheOptionen();
		p.gewaehlt.putAll(gewaehlt);
		p.texte.clear();
		p.eigenschaften.putAll(p.liesEigenschaften("shaders.properties"));
		return p;
	}

	public static boolean istPaket(Path ort) {
		if (Files.isDirectory(ort)) return Files.isDirectory(ort.resolve("shaders"));
		return ort.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".zip");
	}

	private void ausOrdner(Path ort) throws IOException {
		Path wurzel = ort.resolve("shaders");
		if (!Files.isDirectory(wurzel)) return;
		long summe = 0;
		try (Stream<Path> alle = Files.walk(wurzel)) {
			for (Path d : (Iterable<Path>) alle::iterator) {
				if (!Files.isRegularFile(d)) continue;
				if ((summe += Files.size(d)) > GRENZE) throw new IOException("Shaderpack ist zu groß");
				dateien.put(wurzel.relativize(d).toString().replace('\\', '/'), Files.readAllBytes(d));
			}
		}
	}

	private void ausZip(Path ort) throws IOException {
		long summe = 0;
		try (ZipFile zip = new ZipFile(ort.toFile())) {
			for (Enumeration<? extends ZipEntry> e = zip.entries(); e.hasMoreElements(); ) {
				ZipEntry z = e.nextElement();
				String n = "/" + z.getName().replace('\\', '/');
				int i = n.indexOf("/shaders/");
				if (z.isDirectory() || i < 0) continue;
				try (InputStream in = zip.getInputStream(z)) {
					byte[] b = in.readNBytes((int) (GRENZE - summe));
					if ((summe += b.length) >= GRENZE) throw new IOException("Shaderpack ist zu groß");
					dateien.putIfAbsent(n.substring(i + 9), b);
				}
			}
		}
	}

	public byte[] datei(String pfad) {
		return dateien.get(pfad.startsWith("/") ? pfad.substring(1) : pfad);
	}

	public boolean hatOrdner(String ordner) {
		return dateien.keySet().stream().anyMatch(d -> d.startsWith(ordner + "/"));
	}

	public String suche(String pfad) {
		for (String d : dateien.keySet()) if (d.equalsIgnoreCase(pfad)) return text(d);
		return null;
	}

	public String text(String pfad) {
		String fertig = texte.get(pfad);
		if (fertig != null) return fertig;
		byte[] b = datei(pfad);
		if (b == null) return null;
		String s = new String(b, StandardCharsets.UTF_8);
		if (s.startsWith("\uFEFF")) s = s.substring(1);
		if (pfad.matches(CODE) && !gewaehlt.isEmpty()) s = waehle(s);
		texte.put(pfad, s);
		return s;
	}

	private void sucheOptionen() {
		StringBuilder fragen = new StringBuilder(" ");
		List<String> pfade = dateien.keySet().stream().filter(d -> d.matches(CODE)).sorted().toList();
		for (String d : pfade) {
			Matcher m = FRAGE.matcher(text(d));
			while (m.find()) fragen.append(m.group(1)).append(' ');
		}
		Set<String> gefragt = new HashSet<>(Arrays.asList(fragen.toString().split("\\W+")));
		for (String d : pfade) {
			for (String z : text(d).split("\\r?\\n")) {
				if (!z.contains("#define") && !z.contains("const ")) continue;
				Matcher m = WERT.matcher(z);
				if (m.matches()) {
					merke(m.group(2), m.group(3), m.group(5));
				} else if ((m = SCHALTER.matcher(z)).matches()) {
					if (gefragt.contains(m.group(3))) optionen.putIfAbsent(m.group(3), new Option(m.group(3), m.group(2) == null ? "true" : "false", List.of()));
				} else if ((m = FEST.matcher(z)).matches() && m.group(5) != null) {
					merke(m.group(2), m.group(3), m.group(5));
				}
			}
		}
		optionen.keySet().removeAll(GEHT_NICHT);
	}

	private void merke(String name, String wert, String auswahl) {
		List<String> werte = new ArrayList<>();
		for (String w : auswahl.strip().split("[\\s,]+")) if (!w.isEmpty() && !werte.contains(w)) werte.add(w);
		if (!werte.contains(wert)) werte.add(wert);
		optionen.putIfAbsent(name, new Option(name, wert, werte));
	}

	private String waehle(String s) {
		StringBuilder aus = new StringBuilder(s.length());
		for (String z : s.split("\\r?\\n", -1)) aus.append(waehleZeile(z)).append('\n');
		return aus.toString();
	}

	private String waehleZeile(String z) {
		if (!z.contains("#define") && !z.contains("const ")) return z;
		Matcher m = WERT.matcher(z);
		boolean fest = false;
		if (m.matches() || (fest = (m = FEST.matcher(z)).matches())) {
			String w = gewaehlt.get(m.group(2));
			return w == null || !optionen.containsKey(m.group(2)) ? z : m.group(1) + w + m.group(4);
		}
		m = SCHALTER.matcher(z);
		if (!m.matches() || !optionen.containsKey(m.group(3))) return z;
		String w = gewaehlt.get(m.group(3));
		return w == null ? z : (w.equals("true") ? "" : "//") + "#define " + m.group(3);
	}

	public String wert(String option) {
		Option o = optionen.get(option);
		return o == null ? null : gewaehlt.getOrDefault(option, o.vorgabe);
	}

	private Map<String, String> makros() {
		Map<String, String> m = new HashMap<>(umgebung);
		for (Option o : optionen.values()) {
			String w = wert(o.name);
			if (!w.equals("false")) m.put(o.name, w.equals("true") ? "1" : w);
		}
		return m;
	}

	public Map<String, String> liesEigenschaften(String pfad) {
		Map<String, String> aus = new LinkedHashMap<>();
		String s = text(pfad);
		if (s == null) return aus;
		String flach = new Vorprozessor(this::text, makros(), false).verarbeite(pfad, s.replaceAll("(?m)^\\s*#(?!\\s*(?:if|ifdef|ifndef|elif|else|endif|define|undef)\\b).*$", ""));
		try {
			new Properties() {
				@Override
				public synchronized Object put(Object k, Object v) {
					aus.put(((String) k).strip(), ((String) v).strip());
					return null;
				}
			}.load(new StringReader(flach));
		} catch (IOException | IllegalArgumentException e) {
			throw new IllegalArgumentException(pfad + ": " + e.getMessage(), e);
		}
		return aus;
	}

	public boolean anGeschaltet(String programm) {
		String bedingung = eigenschaften.get("program." + programm + ".enabled");
		if (bedingung == null) return true;
		Map<String, String> alle = makros();
		return Ausdruck.lies(bedingung).wahr(new Ausdruck.Umgebung() {
			@Override
			public double[] wert(String name) {
				String w = alle.get(name);
				try {
					return new double[]{w == null ? 0 : Double.parseDouble(w)};
				} catch (NumberFormatException e) {
					return new double[1];
				}
			}

			@Override
			public double geglaettet(int nummer, double ziel, double hoch, double runter) {
				return ziel;
			}
		});
	}

	public Quelle quelle(String pfad) {
		String s = text(pfad);
		if (s == null) return null;
		Vorprozessor v = new Vorprozessor(this::text, umgebung, true);
		String code = v.verarbeite(pfad, s);
		return new Quelle(code, v.kommentare, v.version);
	}
}
