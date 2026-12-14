package de.bambus.launcher;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

/**
 * Prüft vor dem Start die Mods im Mods-Ordner – so wie es Fabric beim Start auch tut, nur mit klaren Sätzen
 * und einer Lösung zum Anklicken (Autofix):
 * <ul>
 *   <li>Mod für eine andere Minecraft-Version → passende Version laden (eigene .jar über Modrinth) oder abschalten</li>
 *   <li>Mod braucht eine andere Mod, die fehlt → bei Modrinth suchen und dem Profil hinzufügen</li>
 *   <li>Zwei Mods vertragen sich nicht („breaks“) → die zuletzt hinzugefügte abschalten</li>
 *   <li>Dieselbe Mod doppelt → die ältere Datei abschalten</li>
 * </ul>
 * Gelesen wird die fabric.mod.json jeder .jar samt der darin eingebetteten Mods (META-INF/jars).
 */
final class ModPruefung {

	private ModPruefung() {}

	/** Eine Lösung zum Anklicken; gibt zurück, was erledigt wurde. */
	interface Behebung {
		String beheben() throws IOException;
	}

	static final class Problem {
		final String titel, text, loesung;
		final Behebung behebung;   // null = nur von Hand lösbar

		Problem(String titel, String text, String loesung, Behebung behebung) {
			this.titel = titel;
			this.text = text;
			this.loesung = loesung;
			this.behebung = behebung;
		}
	}

	/** Eine Mod-Datei im Mods-Ordner mit dem Inhalt ihrer fabric.mod.json. */
	private static final class Mod {
		Path datei;
		String id, name, version;
		Map<String, Object> braucht = new LinkedHashMap<>(), bricht = new LinkedHashMap<>();
		/** Ids, die diese Datei mitbringt (eigene, „provides“ und eingebettete Mods) mit Version. */
		final Map<String, String> bringt = new LinkedHashMap<>();
		/** Zu welcher gewählten Mod im Profil die Datei gehört (null = eigene .jar). */
		String schluessel;
		/** Datei, die der Installer selbst verwaltet (Bambus Client, Fabric API) – wird nie angefasst. */
		boolean geschuetzt;
	}

	/** Ids, die Minecraft und Fabric selbst mitbringen – keine fehlende Mod. */
	private static boolean eingebaut(String id) {
		return id.equals("minecraft") || id.equals("java") || id.startsWith("fabric") || id.equals("mixinextras");
	}

	// ================================================================ Prüfen

	/** Alle Probleme im Mods-Ordner der Version, die der Installer gerade benutzt. */
	static List<Problem> pruefe(Installer installer, ModVerwaltung mods) {
		List<Mod> liste = lies(installer, mods);
		Map<String, String> da = new LinkedHashMap<>();
		Map<String, Mod> wer = new LinkedHashMap<>();
		for (Mod m : liste) {
			for (Map.Entry<String, String> e : m.bringt.entrySet()) {
				da.put(e.getKey(), e.getValue());
				wer.put(e.getKey(), m);
			}
		}
		String mc = installer.version();
		List<Problem> probleme = new ArrayList<>();
		Set<String> fehlendGemeldet = new HashSet<>();

		// 1. dieselbe Mod doppelt
		Map<String, List<Mod>> nachId = new LinkedHashMap<>();
		for (Mod m : liste) {
			List<Mod> l = nachId.get(m.id);
			if (l == null) nachId.put(m.id, l = new ArrayList<>());
			l.add(m);
		}
		List<Mod> doppelt = new ArrayList<>();
		for (List<Mod> l : nachId.values()) {
			if (l.size() < 2) continue;
			l.sort((a, b) -> -Versionen.vergleiche(a.version, b.version));
			Mod behalten = l.get(0);
			for (Mod m : l) if (m.geschuetzt || m.schluessel != null) behalten = m;   // Bambus-Dateien gehen vor
			for (Mod m : l) {
				if (m == behalten) continue;
				doppelt.add(m);
				final Mod weg = m;
				probleme.add(new Problem("„" + m.name + "“ ist doppelt da",
						weg.datei.getFileName() + " (" + weg.version + ") und " + behalten.datei.getFileName() + " (" + behalten.version + ")",
						"Ältere Datei " + weg.datei.getFileName() + " abschalten",
						weg.schluessel == null && !weg.geschuetzt ? () -> {
							abschaltenDatei(weg.datei);
							return "Ältere Datei " + weg.datei.getFileName() + " abgeschaltet";
						} : null));
			}
		}

		for (Mod m : liste) {
			if (m.geschuetzt || doppelt.contains(m)) continue;

			// 2. für eine andere Minecraft-Version gebaut
			Object mcBedingung = m.braucht.get("minecraft");
			if (mcBedingung != null && !Versionen.passt(mcBedingung, mc)) {
				probleme.add(falscheVersion(m, mc, mods));
				continue;   // weitere Meldungen zu dieser Datei wären nur Folgefehler
			}

			// 3. fehlende oder falsche Abhängigkeiten
			for (Map.Entry<String, Object> e : m.braucht.entrySet()) {
				String id = e.getKey();
				if (id.equals("fabricloader") && !Versionen.passt(e.getValue(), installer.loader())) {
					final String loader = installer.loader();
					probleme.add(new Problem("„" + m.name + "“ braucht einen neueren Fabric Loader",
							"Verlangt: " + text(e.getValue()) + " · eingerichtet: " + loader + " – so startet Minecraft nicht.",
							"Eine ältere Version von „" + m.name + "“ laden, die mit Fabric Loader " + loader + " läuft (sonst abschalten)", () -> {
								try {
									String v = mods.tauscheVersion(m.datei, m.schluessel, json -> {
										Map<String, Object> d = Json.objekt(json.get("depends"));
										return d == null || d.get("fabricloader") == null || Versionen.passt(d.get("fabricloader"), loader);
									});
									if (v != null) return "„" + m.name + "“ → Version " + v + " (läuft mit Fabric Loader " + loader + ")";
								} catch (IOException ex) {
									return abschalten(m, mods) + " (Modrinth nicht erreichbar)";
								}
								return abschalten(m, mods) + " (keine ältere Version gefunden)";
							}));
				}
				if (eingebaut(id)) continue;
				if (!da.containsKey(id)) {
					if (fehlendGemeldet.add(id)) probleme.add(fehlt(m, id, mods));
				} else if (!Versionen.passt(e.getValue(), da.get(id))) {
					probleme.add(falscheModVersion(m, id, e.getValue(), wer.get(id), da.get(id), mods));
				}
			}

			// 4. verträgt sich nicht mit einer anderen Mod
			for (Map.Entry<String, Object> e : m.bricht.entrySet()) {
				String id = e.getKey();
				Mod andere = wer.get(id);
				if (andere == null || andere == m || !Versionen.passt(e.getValue(), da.get(id))) continue;
				Mod weg = opfer(m, andere);
				Mod bleibt = weg == m ? andere : m;
				Object bedingung = e.getValue();
				boolean nurVersion = !"*".equals(bedingung) && !andere.geschuetzt && andere.id.equals(id);
				probleme.add(new Problem("„" + m.name + "“ und „" + andere.name + "“ vertragen sich nicht",
						"„" + m.name + "“ läuft laut Autor nicht mit „" + andere.name + "“"
								+ ("*".equals(bedingung) ? "" : " " + text(bedingung) + " (da ist " + da.get(id) + ")") + ".",
						nurVersion ? "Andere Version von „" + andere.name + "“ suchen (sonst „" + (weg != null ? weg.name : andere.name) + "“ abschalten)"
								: weg == null ? "Eine der beiden unter PROFILE abschalten" : "„" + weg.name + "“ abschalten, „" + bleibt.name + "“ bleibt",
						weg == null && !nurVersion ? null : () -> {
							if (nurVersion) {
								String v = mods.tauscheVersion(andere.datei, andere.schluessel,
										json -> !Versionen.passt(bedingung, str(json.get("version"), "0")));
								if (v != null) return "„" + andere.name + "“ → Version " + v + " (verträgt sich mit „" + m.name + "“)";
							}
							if (weg == null) throw new IOException("Keine passende Version von „" + andere.name + "“ gefunden");
							return abschalten(weg, mods);
						}));
			}
		}
		return probleme;
	}

	/**
	 * Mod m braucht id in einer bestimmten Version, da ist aber eine andere: erst eine passende Version der
	 * gebrauchten Mod suchen, sonst eine Version von m, die mit der vorhandenen läuft.
	 */
	private static Problem falscheModVersion(Mod m, String id, Object bedingung, Mod anbieter, String da, ModVerwaltung mods) {
		boolean tauschbar = !anbieter.geschuetzt && anbieter.id.equals(id);   // eingebettete Mods lassen sich nicht einzeln tauschen
		return new Problem("„" + m.name + "“ braucht eine andere Version von „" + anbieter.name + "“",
				"Verlangt: " + anbieter.name + " " + text(bedingung) + " · installiert ist " + da + ".",
				tauschbar ? "Passende Version von „" + anbieter.name + "“ laden (sonst eine passende von „" + m.name + "“)"
						: "Passende Version von „" + m.name + "“ laden", () -> {
					if (tauschbar) {
						String v = mods.tauscheVersion(anbieter.datei, anbieter.schluessel,   // ersetzt auch eine fest gewählte Version
								json -> Versionen.passt(bedingung, str(json.get("version"), "0")));
						if (v != null) return "„" + anbieter.name + "“ → Version " + v;
					}
					String w = mods.tauscheVersion(m.datei, m.schluessel, json -> {
						Map<String, Object> braucht = Json.objekt(json.get("depends"));
						return braucht == null || Versionen.passt(braucht.get(id), da);
					});
					if (w != null) return "„" + m.name + "“ → Version " + w + " (läuft mit „" + anbieter.name + "“ " + da + ")";
					throw new IOException("Keine passende Version gefunden – unter PROFILE bei „" + m.name + "“ oder „"
							+ anbieter.name + "“ eine Version wählen");
				});
	}

	/** fabric.mod.json einer .jar (als Bytes), oder null. */
	static Map<String, Object> modJson(byte[] jar) {
		try (ZipInputStream zin = new ZipInputStream(new ByteArrayInputStream(jar))) {
			ZipEntry e;
			while ((e = zin.getNextEntry()) != null) {
				if (e.getName().equals("fabric.mod.json")) {
					return Json.objekt(Json.parse(new String(Installer.liesAlles(zin), StandardCharsets.UTF_8)));
				}
			}
		} catch (Exception ignoriert) {
			// keine Fabric-Mod
		}
		return null;
	}

	private static Problem falscheVersion(Mod m, String mc, ModVerwaltung mods) {
		String text = "Gebaut für Minecraft " + text(m.braucht.get("minecraft")) + " – das Profil spielt " + mc + ".";
		if (m.schluessel != null) {
			if (mods.hatFesteVersion(m.schluessel)) {
				return new Problem("„" + m.name + "“ hat die falsche Version", text,
						"Feste Version lösen und die neueste für Minecraft " + mc + " laden", () -> {
							mods.loeseFesteVersion(m.schluessel);
							return "„" + m.name + "“: neueste Version für Minecraft " + mc;
						});
			}
			return new Problem("„" + m.name + "“ passt nicht zu Minecraft " + mc, text, "„" + m.name + "“ im Profil abschalten", () -> {
				mods.schalteAusImAktiven(m.schluessel);
				return "„" + m.name + "“ abgeschaltet";
			});
		}
		return new Problem("„" + m.name + "“ hat die falsche Version", text,
				"Passende Version bei Modrinth suchen und austauschen (sonst abschalten)", () -> {
					String neu = null;
					boolean offline = false;
					try {
						neu = mods.passendeFuerEigene(m.datei);
					} catch (IOException e) {
						offline = true;   // Modrinth nicht erreichbar – trotzdem abschalten, sonst startet Minecraft nicht
					}
					abschaltenDatei(m.datei);
					return neu != null ? "„" + m.name + "“ durch " + neu + " ersetzt"
							: "„" + m.name + "“ abgeschaltet (" + (offline ? "Modrinth nicht erreichbar"
							: "keine Version für Minecraft " + mc + " gefunden") + ")";
				});
	}

	private static Problem fehlt(Mod m, String id, ModVerwaltung mods) {
		return new Problem("„" + m.name + "“ braucht „" + id + "“",
				"Die Mod „" + id + "“ ist nicht im Mods-Ordner – ohne sie startet Minecraft nicht.",
				"„" + id + "“ bei Modrinth suchen und zum Profil hinzufügen", () -> {
					String titel = mods.fuegeAbhaengigkeitHinzu(id, m.datei);
					if (titel == null) {
						throw new IOException("„" + id + "“ gibt es bei Modrinth nicht für diese Minecraft-Version – „"
								+ m.name + "“ unter PROFILE abschalten");
					}
					return titel + " zum Profil hinzugefügt";
				});
	}

	/** Welche von zwei Mods weicht? Die zuletzt hinzugefügte – nie Bambus Client oder Fabric API. */
	private static Mod opfer(Mod a, Mod b) {
		if (a.geschuetzt && b.geschuetzt) return null;
		if (a.geschuetzt) return b;
		if (b.geschuetzt) return a;
		return a.datei.toFile().lastModified() >= b.datei.toFile().lastModified() ? a : b;
	}

	private static String abschalten(Mod m, ModVerwaltung mods) throws IOException {
		if (m.schluessel != null && mods.imAktivenProfil(m.schluessel)) {
			mods.schalteAusImAktiven(m.schluessel);
		} else {
			abschaltenDatei(m.datei);
		}
		return "„" + m.name + "“ abgeschaltet";
	}

	/**
	 * Schaltet die Mod mit dieser Id ab (Bambus Client und Fabric API bleiben unangetastet). Gibt zurück, was erledigt
	 * wurde, oder null, wenn es keine solche Mod im Mods-Ordner gibt.
	 */
	static String abschalten(Installer installer, ModVerwaltung mods, String modId) throws IOException {
		for (Mod m : lies(installer, mods)) {
			if (m.geschuetzt || !m.bringt.containsKey(modId.toLowerCase(Locale.ROOT))) continue;
			return abschalten(m, mods);
		}
		return null;
	}

	/** .jar → .jar.disabled: bleibt im Ordner und lässt sich unter PROFILE wieder einschalten. */
	private static void abschaltenDatei(Path jar) throws IOException {
		if (Files.isRegularFile(jar)) {
			Files.move(jar, jar.resolveSibling(jar.getFileName() + ".disabled"), StandardCopyOption.REPLACE_EXISTING);
		}
	}

	private static String text(Object bedingung) {
		if (bedingung instanceof List) {
			List<String> teile = new ArrayList<>();
			for (Object o : (List<?>) bedingung) teile.add(String.valueOf(o));
			return String.join(" oder ", teile);
		}
		return String.valueOf(bedingung);
	}

	// ================================================================ Lesen

	private static List<Mod> lies(Installer installer, ModVerwaltung mods) {
		List<Mod> liste = new ArrayList<>();
		if (!Files.isDirectory(installer.modsOrdner)) return liste;
		try (DirectoryStream<Path> ds = Files.newDirectoryStream(installer.modsOrdner, "*.jar")) {
			for (Path p : ds) {
				Mod m = liesJar(p);
				if (m == null) continue;   // keine Fabric-Mod (oder kaputt) – Fabric meldet das selbst
				String n = p.getFileName().toString();
				m.geschuetzt = n.equals(Installer.MOD_DATEI) || n.startsWith("fabric-api-");
				m.schluessel = mods.schluesselFuerDatei(n);
				liste.add(m);
			}
		} catch (IOException e) {
			return liste;
		}
		liste.sort((a, b) -> a.datei.getFileName().toString().compareToIgnoreCase(b.datei.getFileName().toString()));
		return liste;
	}

	private static Mod liesJar(Path jar) {
		try (ZipFile zip = new ZipFile(jar.toFile())) {
			ZipEntry eintrag = zip.getEntry("fabric.mod.json");
			if (eintrag == null) return null;
			Map<String, Object> json;
			try (InputStream in = zip.getInputStream(eintrag)) {
				json = Json.objekt(Json.parse(new String(Installer.liesAlles(in), StandardCharsets.UTF_8)));
			}
			if (json == null || !(json.get("id") instanceof String)) return null;
			Mod m = new Mod();
			m.datei = jar;
			m.id = ((String) json.get("id")).toLowerCase(Locale.ROOT);
			m.version = str(json.get("version"), "0");
			m.name = str(json.get("name"), m.id);
			Map<String, Object> braucht = Json.objekt(json.get("depends"));
			if (braucht != null) for (Map.Entry<String, Object> e : braucht.entrySet()) m.braucht.put(e.getKey().toLowerCase(Locale.ROOT), e.getValue());
			Map<String, Object> bricht = Json.objekt(json.get("breaks"));
			if (bricht != null) for (Map.Entry<String, Object> e : bricht.entrySet()) m.bricht.put(e.getKey().toLowerCase(Locale.ROOT), e.getValue());
			bringt(json, m.bringt);
			// eingebettete Mods (Jar-in-Jar) bringen ihre Ids mit
			List<Object> jars = Json.liste(json.get("jars"));
			if (jars != null) {
				for (Object o : jars) {
					Map<String, Object> j = Json.objekt(o);
					ZipEntry innen = j == null ? null : zip.getEntry(str(j.get("file"), ""));
					if (innen == null) continue;
					try (InputStream in = zip.getInputStream(innen)) {
						eingebettet(Installer.liesAlles(in), m.bringt, 0);
					}
				}
			}
			return m;
		} catch (Exception e) {
			return null;
		}
	}

	/** Ids einer eingebetteten Jar (und ihrer eigenen eingebetteten Jars) sammeln. */
	private static void eingebettet(byte[] jar, Map<String, String> bringt, int tiefe) throws IOException {
		Map<String, byte[]> innen = new LinkedHashMap<>();
		Map<String, Object> json = null;
		try (ZipInputStream zin = new ZipInputStream(new ByteArrayInputStream(jar))) {
			ZipEntry e;
			while ((e = zin.getNextEntry()) != null) {
				if (e.getName().equals("fabric.mod.json")) {
					json = Json.objekt(Json.parse(new String(Installer.liesAlles(zin), StandardCharsets.UTF_8)));
				} else if (tiefe < 2 && e.getName().startsWith("META-INF/jars/") && e.getName().endsWith(".jar")) {
					innen.put(e.getName(), Installer.liesAlles(zin));
				}
			}
		}
		if (json == null) return;
		bringt(json, bringt);
		for (byte[] b : innen.values()) eingebettet(b, bringt, tiefe + 1);
	}

	private static void bringt(Map<String, Object> json, Map<String, String> bringt) {
		if (!(json.get("id") instanceof String)) return;
		String version = str(json.get("version"), "0");
		bringt.put(((String) json.get("id")).toLowerCase(Locale.ROOT), version);
		List<Object> provides = Json.liste(json.get("provides"));
		if (provides != null) for (Object o : provides) if (o instanceof String) bringt.put(((String) o).toLowerCase(Locale.ROOT), version);
	}

	private static String str(Object o, String standard) {
		return o instanceof String ? (String) o : standard;
	}

	// ================================================================ Versionsbedingungen (wie Fabric)

	/** Fabric-Versionsbedingungen: „*“, „1.21.x“, „>=1.21 <1.22“, „~1.21.4“, „^1.0“, Listen = oder. */
	static final class Versionen {
		private Versionen() {}

		static boolean passt(Object bedingung, String version) {
			if (bedingung == null || version == null) return true;
			if (bedingung instanceof List) {
				List<?> l = (List<?>) bedingung;
				for (Object o : l) if (passt(o, version)) return true;
				return l.isEmpty();
			}
			if (!(bedingung instanceof String)) return true;
			String b = ((String) bedingung).trim();
			if (b.isEmpty() || b.equals("*")) return true;
			for (String teil : b.split("\\s+")) if (!einzeln(teil, version)) return false;
			return true;
		}

		private static boolean einzeln(String p, String v) {
			String op = "";
			for (String o : new String[]{">=", "<=", ">", "<", "=", "~", "^"}) {
				if (p.startsWith(o)) {
					op = o;
					p = p.substring(o.length()).trim();
					break;
				}
			}
			if (p.isEmpty() || p.equals("*")) return true;
			// Snapshots und Ähnliches („25w14a“) lassen sich nicht sicher vergleichen – dann nicht meckern
			if (!Character.isDigit(p.charAt(0)) || v.isEmpty() || !Character.isDigit(v.charAt(0))) return true;
			String[] pt = kern(p).split("\\.");
			int stern = -1;
			for (int i = 0; i < pt.length; i++) if (pt[i].equalsIgnoreCase("x") || pt[i].equals("*")) { stern = i; break; }
			if (stern >= 0) {   // „1.21.x“: die Teile davor müssen gleich sein
				String[] vt = kern(v).split("\\.");
				for (int i = 0; i < stern; i++) if (zahl(i < vt.length ? vt[i] : "0") != zahl(pt[i])) return false;
				return true;
			}
			if (!kern(p).matches("[0-9.]+") || !kern(v).matches("[0-9.]+")) return true;   // z. B. Snapshot „25w14a“
			int c = vergleiche(v, p);
			switch (op) {
				case ">=": return c >= 0;
				case ">": return c > 0;
				case "<=": return c <= 0;
				case "<": return c < 0;
				case "~": return c >= 0 && vergleiche(v, naechste(pt, pt.length > 1 ? 1 : 0)) < 0;
				case "^": return c >= 0 && vergleiche(v, naechste(pt, 0)) < 0;
				default: return c == 0;
			}
		}

		/** „1.21.4“ mit Stelle 1 → „1.22“. */
		private static String naechste(String[] teile, int stelle) {
			StringBuilder sb = new StringBuilder();
			for (int i = 0; i < stelle; i++) sb.append(zahl(teile[i])).append('.');
			return sb.append(zahl(teile[stelle]) + 1).toString();
		}

		/** Versionen vergleichen (Build-Angaben nach „+“ zählen nicht, „-beta“ ist kleiner als die fertige). */
		static int vergleiche(String a, String b) {
			String ka = kern(a), kb = kern(b);
			String[] ta = ka.split("\\."), tb = kb.split("\\.");
			for (int i = 0; i < Math.max(ta.length, tb.length); i++) {
				String x = i < ta.length ? ta[i] : "0", y = i < tb.length ? tb[i] : "0";
				int c = istZahl(x) && istZahl(y) ? Long.compare(zahl(x), zahl(y)) : x.compareToIgnoreCase(y);
				if (c != 0) return c;
			}
			String va = vor(a), vb = vor(b);
			if (va.isEmpty() || vb.isEmpty()) return va.isEmpty() == vb.isEmpty() ? 0 : va.isEmpty() ? 1 : -1;
			return va.compareToIgnoreCase(vb);
		}

		private static String kern(String v) {
			String s = v.split("\\+", 2)[0];
			int i = s.indexOf('-');
			return i >= 0 ? s.substring(0, i) : s;
		}

		private static String vor(String v) {
			String s = v.split("\\+", 2)[0];
			int i = s.indexOf('-');
			return i >= 0 ? s.substring(i + 1) : "";
		}

		private static boolean istZahl(String s) {
			return !s.isEmpty() && s.chars().allMatch(Character::isDigit);
		}

		private static long zahl(String s) {
			StringBuilder z = new StringBuilder();
			for (char c : s.toCharArray()) {
				if (!Character.isDigit(c)) break;
				z.append(c);
			}
			try {
				return z.length() == 0 ? 0 : Long.parseLong(z.toString());
			} catch (NumberFormatException e) {
				return 0;
			}
		}
	}

}
