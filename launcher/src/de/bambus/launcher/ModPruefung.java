package de.bambus.launcher;

import de.bambus.mods.FehlendeKlasse;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

/**
 * Prüft vor dem Start die Mods im Mods-Ordner – so wie es Fabric beim Start auch tut, nur mit klaren Sätzen
 * und einer Lösung zum Anklicken (Autofix):
 * <ul>
 *   <li>Datei beschädigt → neu laden (eigene .jar: abschalten)</li>
 *   <li>Mod für eine andere Minecraft-, Java- oder Fabric-Loader-Version → passende Version laden</li>
 *   <li>Mod braucht eine andere Mod, die fehlt → bei Modrinth suchen und dem Profil hinzufügen</li>
 *   <li>Mod braucht eine andere Version einer Mod → eine der beiden tauschen</li>
 *   <li>Zwei Mods vertragen sich nicht („breaks“) → andere Version, sonst die zuletzt hinzugefügte abschalten</li>
 *   <li>Dieselbe Mod doppelt → die ältere Datei weg</li>
 * </ul>
 * Findet sich keine Lösung, wird die Mod abgeschaltet ({@link Problem#notloesung}), damit Minecraft startet.
 * Gelesen wird die fabric.mod.json jeder .jar samt der darin eingebetteten Mods (META-INF/jars).
 */
final class ModPruefung {

	private ModPruefung() {}

	/** Eine Lösung zum Anklicken; gibt zurück, was erledigt wurde. IOException = so ging es nicht (Grund als Text). */
	interface Behebung {
		String beheben() throws IOException;
	}

	static final class Problem {
		/** Gleich, wenn dasselbe Problem nach einem Versuch noch einmal auftaucht. */
		final String kennung;
		final String titel, text, loesung;
		final Behebung behebung;     // null = nur von Hand lösbar
		/** Letzter Ausweg, wenn {@link #behebung} nicht geht oder nichts geändert hat: abschalten (null = keiner). */
		final Behebung notloesung;
		/** Ids der Mods, um die es geht: Hat der Autofix eine davon gerade geändert, wird erst neu geprüft. */
		final Set<String> beteiligt = new HashSet<>();

		Problem(String kennung, String titel, String text, String loesung, Behebung behebung, Behebung notloesung, String... beteiligt) {
			this.kennung = kennung;
			this.titel = titel;
			this.text = text;
			this.loesung = loesung;
			this.behebung = behebung;
			this.notloesung = notloesung;
			Collections.addAll(this.beteiligt, beteiligt);
		}
	}

	/** Eine Mod-Datei im Mods-Ordner mit dem Inhalt ihrer fabric.mod.json. */
	private static final class Mod {
		Path datei;
		String id, name, version;
		Map<String, Object> braucht = new LinkedHashMap<>(), bricht = new LinkedHashMap<>();
		/** Ids, die diese Datei mitbringt (eigene, „provides“ und eingebettete Mods) mit Version. */
		final Map<String, String> bringt = new LinkedHashMap<>();
		/** Davon die eigenen (Id und „provides“) – ohne eingebettete Mods. */
		final Set<String> eigene = new HashSet<>();
		/** Zu welcher gewählten Mod im Profil die Datei gehört (null = eigene .jar). */
		String schluessel;
		/** Datei, die der Installer selbst verwaltet (Bambus Client, Fabric API) – wird nie abgeschaltet. */
		boolean geschuetzt;
		/** Die .jar lässt sich nicht öffnen – Fabric bricht damit den Start ab. */
		boolean kaputt;

		/** Dieselbe Datei für eine neue Prüfung; der gelesene Inhalt wird geteilt, er ändert sich nicht mehr. */
		Mod kopie() {
			Mod m = new Mod();
			m.datei = datei;
			m.id = id;
			m.name = name;
			m.version = version;
			m.braucht = braucht;
			m.bricht = bricht;
			m.bringt.putAll(bringt);
			m.eigene.addAll(eigene);
			m.kaputt = kaputt;
			return m;
		}
	}

	/** Ids, die Minecraft und Fabric selbst mitbringen – keine fehlende Mod. */
	private static boolean eingebaut(String id) {
		return id.equals("minecraft") || id.equals("java") || id.equals("fabricloader") || id.equals("mixinextras");
	}

	/** Fabric API oder ein Teil davon („fabric-rendering-v1“) – nicht jede Mod, die mit „fabric-“ anfängt. */
	private static boolean ausFabricApi(String id) {
		if (id.startsWith("fabric-permissions-api")) return false;   // eigene Bibliothek, heißt nur so
		return id.equals("fabric") || id.equals("fabric-api") || id.matches("fabric-.+-(v\\d+|base|api)");
	}

	/** Ist diese Mod-Id Sache des Installers – Minecraft, Fabric oder ein Teil der Fabric API? */
	static boolean vomInstaller(String id) {
		return eingebaut(id) || ausFabricApi(id);
	}

	// ================================================================ Prüfen

	/** Alle Mods mit dem, was sie zusammen mitbringen; dazu Minecraft, Java und Loader der gewählten Version. */
	private static final class Bestand {
		final Installer installer;
		final ModVerwaltung mods;
		final List<Mod> liste;
		/** Id → Version bzw. Datei, die Fabric dafür nehmen würde. */
		final Map<String, String> da = new LinkedHashMap<>();
		final Map<String, Mod> wer = new LinkedHashMap<>();
		/** Vom Autofix in diesem Durchgang abgeschaltete Mods – die holt er nicht wieder dazu. */
		final Set<String> aufgegeben;

		Bestand(Installer installer, ModVerwaltung mods, List<Mod> liste, Set<String> aufgegeben) {
			this.installer = installer;
			this.mods = mods;
			this.liste = liste;
			this.aufgegeben = aufgegeben;
		}

		/** Eine eigene .jar geht vor einer eingebetteten, sonst gewinnt die neueste Version – wie bei Fabric. */
		void sammle(List<Mod> ohne) {
			for (boolean eigene : new boolean[]{true, false}) {
				for (Mod m : liste) {
					if (ohne.contains(m)) continue;
					for (Map.Entry<String, String> e : m.bringt.entrySet()) {
						String id = e.getKey();
						if (m.eigene.contains(id) != eigene) continue;
						Mod schon = wer.get(id);
						if (schon != null && (schon.eigene.contains(id) || Versionen.vergleiche(da.get(id), e.getValue()) >= 0)) continue;
						da.put(id, e.getValue());
						wer.put(id, m);
					}
				}
			}
		}

		/** Version von Minecraft, Java oder Fabric Loader, mit der gespielt wird – null bei allen anderen Ids. */
		String umgebung(String id) {
			switch (id) {
				case "minecraft": return installer.version();
				case "java": return String.valueOf(javaFuer(installer.version()));
				case "fabricloader": return installer.loader();
				default: return null;
			}
		}

		/** Läuft diese Mod (fabric.mod.json) mit Minecraft, Java und Fabric Loader? */
		boolean laeuft(Map<String, Object> json) {
			Map<String, Object> d = Json.objekt(json.get("depends"));
			if (d == null) return true;
			for (Map.Entry<String, Object> e : d.entrySet()) {
				String v = umgebung(e.getKey().toLowerCase(Locale.ROOT));
				if (v != null && !Versionen.passt(e.getValue(), v)) return false;
			}
			return true;
		}

		/** Würde diese Version anstelle von „alt“ mit allen anderen Mods zusammenpassen? Fehlende Mods zählen nicht. */
		boolean passtZuAllen(Map<String, Object> json, Mod alt) {
			if (!laeuft(json)) return false;
			Mod neu = new Mod();
			fuelle(neu, json);
			for (Map.Entry<String, Object> e : neu.braucht.entrySet()) {
				Mod w = wer.get(e.getKey());
				if (w != null && w != alt && !Versionen.passt(e.getValue(), da.get(e.getKey()))) return false;
			}
			for (Map.Entry<String, Object> e : neu.bricht.entrySet()) {
				Mod w = wer.get(e.getKey());
				if (w != null && w != alt && Versionen.passt(e.getValue(), da.get(e.getKey()))) return false;
			}
			for (Mod m : liste) {
				if (m == alt) continue;
				for (String id : neu.eigene) {
					if (m.braucht.containsKey(id) && !Versionen.passt(m.braucht.get(id), neu.version)) return false;
					if (m.bricht.containsKey(id) && Versionen.passt(m.bricht.get(id), neu.version)) return false;
				}
			}
			return true;
		}

		/**
		 * Andere Version von m einsetzen, die „muss“ erfüllt: am liebsten eine, die zu allen Mods passt – sonst
		 * (nurIdeal = false) eine, die wenigstens läuft. Was dann noch klemmt, löst die nächste Runde.
		 */
		String tausche(Mod m, boolean nurIdeal, Predicate<Map<String, Object>> muss) throws IOException {
			String v = mods.tauscheVersion(m.datei, m.schluessel, j -> passtZuAllen(j, m) && muss.test(j));
			if (v == null && !nurIdeal) v = mods.tauscheVersion(m.datei, m.schluessel, j -> laeuft(j) && muss.test(j));
			return v;
		}

		/** Letzter Ausweg für diese Mod; null, wenn sie nicht abgeschaltet werden darf. */
		Behebung aus(Mod m) {
			return m.geschuetzt ? null : () -> {
				aufgegeben.add(m.id);
				return abschalten(m, this);
			};
		}
	}

	/** Java, mit der diese Minecraft-Version läuft. */
	static int javaFuer(String mc) {
		if (Versionen.vergleiche(mc, "26") >= 0) return 25;
		return Versionen.vergleiche(mc, "1.20.5") >= 0 ? 21 : 17;
	}

	/**
	 * Alle Probleme im Mods-Ordner der Version, die der Installer gerade benutzt. In „aufgegeben“ merkt sich der
	 * Autofix über mehrere Runden, welche Mods er abgeschaltet hat.
	 */
	static List<Problem> pruefe(Installer installer, ModVerwaltung mods, Set<String> aufgegeben) {
		List<Problem> probleme = new ArrayList<>();
		List<Mod> liste = new ArrayList<>();
		Bestand b = new Bestand(installer, mods, liste, aufgegeben);
		for (Mod m : lies(installer, mods)) {
			if (m.kaputt) probleme.add(kaputt(m, b));
			else liste.add(m);
		}

		// dieselbe Mod doppelt
		Map<String, List<Mod>> nachId = new LinkedHashMap<>();
		for (Mod m : liste) {
			List<Mod> l = nachId.get(m.id);
			if (l == null) nachId.put(m.id, l = new ArrayList<>());
			l.add(m);
		}
		List<Mod> doppelt = new ArrayList<>();
		for (List<Mod> l : nachId.values()) {
			if (l.size() < 2) continue;
			// Bambus-Dateien gehen vor, dann was zum Profil gehört, dann die neueste
			l.sort((x, y) -> x.geschuetzt != y.geschuetzt ? (x.geschuetzt ? -1 : 1)
					: rang(x, mods) != rang(y, mods) ? rang(x, mods) - rang(y, mods) : -Versionen.vergleiche(x.version, y.version));
			for (Mod weg : l.subList(1, l.size())) {
				doppelt.add(weg);
				probleme.add(doppelt(weg, l.get(0), b));
			}
		}
		liste.removeAll(doppelt);
		b.sammle(doppelt);

		boolean ohneFabricApi = false;
		for (Mod m : liste) {
			if (m.geschuetzt) continue;
			Problem umgebung = falscheUmgebung(m, b);
			if (umgebung != null) {
				probleme.add(umgebung);
				continue;   // weitere Meldungen zu dieser Datei wären nur Folgefehler
			}
			for (Map.Entry<String, Object> e : m.braucht.entrySet()) {
				String id = e.getKey();
				if (eingebaut(id)) continue;
				if (b.da.containsKey(id)) {
					if (!Versionen.passt(e.getValue(), b.da.get(id))) probleme.add(falscheModVersion(m, id, e.getValue(), b));
				} else if (!ausFabricApi(id)) {
					probleme.add(fehlt(m, id, b));
				} else if (b.wer.containsKey("fabric-api")) {
					probleme.add(fehltInFabricApi(m, id, b));
				} else if (!ohneFabricApi) {   // einmal genügt, auch wenn viele Mods sie brauchen
					ohneFabricApi = true;
					probleme.add(fabricApiFehlt(m, b));
				}
			}
			for (Map.Entry<String, Object> e : m.bricht.entrySet()) {
				Mod andere = b.wer.get(e.getKey());
				if (andere == null || andere == m || !Versionen.passt(e.getValue(), b.da.get(e.getKey()))) continue;
				probleme.add(unvertraeglich(m, andere, e.getKey(), e.getValue(), b));
			}
		}
		return probleme;
	}

	/** Was behalten wird, wenn eine Mod doppelt da ist: 0 = im Profil gewählt, 1 = mitgeladen, 2 = eigene .jar. */
	private static int rang(Mod m, ModVerwaltung mods) {
		return m.schluessel == null ? 2 : mods.imAktivenProfil(m.schluessel) ? 0 : 1;
	}

	// ================================================================ Die Probleme und ihre Lösungen

	private static Problem kaputt(Mod m, Bestand b) {
		String datei = m.datei.getFileName().toString();
		boolean neuLaden = m.geschuetzt || m.schluessel != null;
		return new Problem("kaputt:" + datei, "„" + datei + "“ ist beschädigt",
				"Die Datei lässt sich nicht öffnen, z. B. nach einem abgebrochenen Download.",
				neuLaden ? "Datei neu laden" : "Datei abschalten", () -> {
					if (!neuLaden) {
						abschaltenDatei(m.datei);
						return "„" + datei + "“ abgeschaltet (Datei beschädigt)";
					}
					b.mods.entferneDatei(m.datei, m.schluessel);
					if (m.geschuetzt) b.installer.fabricApi((text, prozent) -> { });
					return "„" + datei + "“ neu geladen";
				}, null, datei);
	}

	private static Problem doppelt(Mod weg, Mod behalten, Bestand b) {
		String datei = weg.datei.getFileName().toString();
		return new Problem("doppelt:" + datei, "„" + weg.name + "“ ist doppelt da",
				datei + " (" + weg.version + ") und " + behalten.datei.getFileName() + " (" + behalten.version + ")",
				"Überzählige Datei " + datei + " abschalten",
				weg.geschuetzt ? null : () -> {
					if (weg.schluessel != null) b.mods.entferneDatei(weg.datei, weg.schluessel);
					else abschaltenDatei(weg.datei);
					return "Überzählige Datei " + datei + " abgeschaltet";
				}, null, weg.id);
	}

	/** Gebaut für eine andere Minecraft-, Java- oder Fabric-Loader-Version? Sonst null. */
	private static Problem falscheUmgebung(Mod m, Bestand b) {
		for (String id : new String[]{"minecraft", "fabricloader", "java"}) {
			Object bedingung = m.braucht.get(id);
			String da = b.umgebung(id);
			if (Versionen.passt(bedingung, da)) continue;
			boolean mc = id.equals("minecraft");
			String was = mc ? "Minecraft " + da : id.equals("java") ? "Java " + da : "Fabric Loader " + da;
			return new Problem(id + ":" + m.id,
					mc ? "„" + m.name + "“ hat die falsche Version" : "„" + m.name + "“ läuft nicht mit " + was,
					mc ? "Gebaut für Minecraft " + text(bedingung) + " – das Profil spielt " + da + "."
							: "Verlangt: " + text(bedingung) + " · eingerichtet: " + da + " – so startet Minecraft nicht.",
					"Version laden, die mit " + was + " läuft (sonst abschalten)", () -> {
						String v = b.tausche(m, false, j -> true);
						if (v == null) throw new IOException("keine Version für " + was + " gefunden");
						return "„" + m.name + "“ → Version " + v + " (läuft mit " + was + ")";
					}, b.aus(m), m.id);
		}
		return null;
	}

	/**
	 * Mod m braucht id in einer bestimmten Version, da ist aber eine andere: erst eine Version der gebrauchten Mod
	 * suchen, die zu allen passt, dann eine von m, die mit der vorhandenen läuft.
	 */
	private static Problem falscheModVersion(Mod m, String id, Object bedingung, Bestand b) {
		Mod anbieter = b.wer.get(id);
		String da = b.da.get(id);
		boolean tauschbar = !anbieter.geschuetzt && anbieter != m && anbieter.eigene.contains(id);   // eingebettete Mods lassen sich nicht einzeln tauschen
		Predicate<Map<String, Object>> erfuellt = j -> Versionen.passt(bedingung, str(j.get("version"), "0"));
		return new Problem("version:" + m.id + ":" + id, "„" + m.name + "“ braucht eine andere Version von „" + anbieter.name + "“",
				"Verlangt: " + (anbieter.eigene.contains(id) ? anbieter.name : id) + " " + text(bedingung) + " · installiert ist " + da + ".",
				tauschbar ? "Passende Version von „" + anbieter.name + "“ laden (sonst eine passende von „" + m.name + "“)"
						: "Passende Version von „" + m.name + "“ laden", () -> {
					String v = tauschbar ? b.tausche(anbieter, true, erfuellt) : null;   // ersetzt auch eine fest gewählte Version
					if (v != null) return "„" + anbieter.name + "“ → Version " + v;
					v = b.tausche(m, false, j -> {
						Map<String, Object> braucht = Json.objekt(j.get("depends"));
						return braucht == null || Versionen.passt(braucht.get(id), da);
					});
					if (v != null) return "„" + m.name + "“ → Version " + v + " (läuft mit „" + anbieter.name + "“ " + da + ")";
					v = tauschbar ? b.tausche(anbieter, false, erfuellt) : null;
					if (v != null) return "„" + anbieter.name + "“ → Version " + v;
					throw new IOException("keine Version gefunden, die zu „" + anbieter.name + "“ " + da + " passt");
				}, b.aus(m), m.id, anbieter.id);
	}

	private static Problem fehlt(Mod m, String id, Bestand b) {
		boolean suchen = !b.aufgegeben.contains(id);
		return new Problem("fehlt:" + m.id + ":" + id, "„" + m.name + "“ braucht „" + id + "“",
				"Die Mod „" + id + "“ ist nicht im Mods-Ordner – ohne sie startet Minecraft nicht.",
				suchen ? "„" + id + "“ bei Modrinth suchen und zum Profil hinzufügen (sonst „" + m.name + "“ abschalten)"
						: "„" + m.name + "“ abschalten", () -> {
					String erg = suchen ? b.mods.fuegeAbhaengigkeitHinzu(id, m.datei, b::laeuft) : null;
					if (erg == null) throw new IOException("ohne „" + id + "“ läuft sie nicht");
					return erg;
				}, b.aus(m), m.id, id);
	}

	private static Problem fabricApiFehlt(Mod m, Bestand b) {
		return new Problem("fabricapi", "Die Fabric API fehlt", "Ohne sie starten „" + m.name + "“ und viele andere Mods nicht.",
				"Fabric API neu laden", () -> {
					b.installer.fabricApi((text, prozent) -> { });
					return "Fabric API geladen";
				}, null, "fabric-api");
	}

	/** Die Mod braucht einen Teil der Fabric API, den es für diese Minecraft-Version nicht (mehr) gibt. */
	private static Problem fehltInFabricApi(Mod m, String id, Bestand b) {
		return new Problem("fabricapi:" + m.id, "„" + m.name + "“ passt nicht zur Fabric API",
				"Der Teil „" + id + "“ fehlt in der Fabric API für Minecraft " + b.installer.version() + ".",
				"Passende Version von „" + m.name + "“ laden (sonst abschalten)", () -> {
					String v = b.tausche(m, false, j -> {
						Map<String, Object> braucht = Json.objekt(j.get("depends"));
						return braucht == null || !braucht.containsKey(id);
					});
					if (v == null) throw new IOException("keine Version ohne „" + id + "“ gefunden");
					return "„" + m.name + "“ → Version " + v;
				}, b.aus(m), m.id);
	}

	/** m nennt „andere“ unter „breaks“: andere Version einer der beiden, sonst weicht die zuletzt hinzugefügte. */
	private static Problem unvertraeglich(Mod m, Mod andere, String id, Object bedingung, Bestand b) {
		String da = b.da.get(id);
		boolean alle = "*".equals(bedingung);
		boolean tauschbar = !alle && !andere.geschuetzt && andere.eigene.contains(id);
		Mod weg = opfer(m, andere);
		return new Problem("bricht:" + m.id + ":" + id, "„" + m.name + "“ und „" + andere.name + "“ vertragen sich nicht",
				"„" + m.name + "“ läuft laut Autor nicht mit „" + andere.name + "“"
						+ (alle ? "" : " " + text(bedingung) + " (da ist " + da + ")") + ".",
				"Version suchen, die sich verträgt (sonst „" + weg.name + "“ abschalten)", () -> {
					String v = tauschbar ? b.tausche(andere, true, j -> !Versionen.passt(bedingung, str(j.get("version"), "0"))) : null;
					if (v != null) return "„" + andere.name + "“ → Version " + v + " (verträgt sich mit „" + m.name + "“)";
					v = b.tausche(m, true, j -> true);
					if (v != null) return "„" + m.name + "“ → Version " + v + " (verträgt sich mit „" + andere.name + "“)";
					throw new IOException("verträgt sich nicht mit „" + (weg == m ? andere : m).name + "“");
				}, b.aus(weg), m.id, andere.id);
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

	/** Alle Mod-Ids, die eine .jar (als Bytes) mitbringt – auch „provides“ und eingebettete Mods. */
	static Set<String> mitgebracht(byte[] jar) {
		Map<String, String> bringt = new LinkedHashMap<>();
		try {
			eingebettet(jar, bringt, 0);
		} catch (Exception ignoriert) {
			// keine lesbare Fabric-Mod
		}
		return bringt.keySet();
	}

	/** Welche von zwei Mods weicht? Die zuletzt hinzugefügte – nie Bambus Client oder Fabric API. */
	private static Mod opfer(Mod a, Mod b) {
		if (a.geschuetzt) return b;
		if (b.geschuetzt) return a;
		return a.datei.toFile().lastModified() >= b.datei.toFile().lastModified() ? a : b;
	}

	/**
	 * Schaltet eine Mod ab. Hat Bambus sie nur mitgeladen, weil andere sie brauchen, gehen diese mit aus – sonst käme
	 * sie beim nächsten Einrichten einfach wieder.
	 */
	private static String abschalten(Mod m, Bestand b) throws IOException {
		if (m.schluessel == null) {
			abschaltenDatei(m.datei);
			return "„" + m.name + "“ abgeschaltet";
		}
		if (b.mods.imAktivenProfil(m.schluessel)) {
			b.mods.schalteAusImAktiven(m.schluessel);
			return "„" + m.name + "“ abgeschaltet";
		}
		Set<Mod> weg = new LinkedHashSet<>();
		sammleAbhaengige(m, b, weg);
		List<String> namen = new ArrayList<>();
		for (Mod a : weg) {
			if (a == m || a.geschuetzt) continue;
			if (a.schluessel == null) abschaltenDatei(a.datei);
			else if (b.mods.imAktivenProfil(a.schluessel)) b.mods.schalteAusImAktiven(a.schluessel);
			else continue;   // selbst nur mitgeladen
			b.aufgegeben.add(a.id);
			namen.add("„" + a.name + "“");
		}
		b.mods.entferneDatei(m.datei, m.schluessel);
		return (namen.isEmpty() ? "„" + m.name + "“" : String.join(", ", namen) + " mit „" + m.name + "“") + " abgeschaltet";
	}

	/** m und alle Mods, die m brauchen (laut fabric.mod.json oder Modrinth), auch über mehrere Ecken. */
	private static void sammleAbhaengige(Mod m, Bestand b, Set<Mod> weg) {
		if (!weg.add(m)) return;
		Set<String> von = m.schluessel == null ? Collections.<String>emptySet() : b.mods.gebrauchtVon(m.schluessel);
		for (Mod a : b.liste) {
			boolean braucht = a.schluessel != null && von.contains(a.schluessel);
			for (String id : m.eigene) braucht |= a.braucht.containsKey(id);
			if (braucht) sammleAbhaengige(a, b, weg);
		}
	}

	/**
	 * Schaltet die Mod mit dieser Id ab (Bambus Client und Fabric API bleiben unangetastet). Gibt zurück, was erledigt
	 * wurde, oder null, wenn es keine solche Mod im Mods-Ordner gibt.
	 */
	static String abschalten(Installer installer, ModVerwaltung mods, String modId) throws IOException {
		String id = modId.toLowerCase(Locale.ROOT);
		List<Mod> liste = new ArrayList<>();
		for (Mod m : lies(installer, mods)) if (!m.kaputt) liste.add(m);
		Bestand b = new Bestand(installer, mods, liste, new HashSet<>());
		for (boolean eigene : new boolean[]{true, false}) {   // erst die Mod selbst, dann eine, die sie eingebettet hat
			for (Mod m : liste) {
				if (!m.geschuetzt && (eigene ? m.eigene.contains(id) : m.bringt.containsKey(id))) return abschalten(m, b);
			}
		}
		return null;
	}

	/**
	 * Diese Mod ist beim Start abgestürzt. Fehlte ihr dabei eine Klasse aus einer Bibliothek (klasse, sonst null), wird
	 * die gesucht und hinzugefügt, sonst die Mod abgeschaltet. null, wenn sie nicht (mehr) an ist oder nicht abgeschaltet werden darf.
	 */
	static Problem absturz(Installer installer, ModVerwaltung mods, String modId, String klasse) {
		String id = modId.toLowerCase(Locale.ROOT);
		for (Mod m : lies(installer, mods)) {
			if (m.kaputt || m.geschuetzt || !m.eigene.contains(id) && !m.bringt.containsKey(id)) continue;
			Behebung aus = () -> abschalten(installer, mods, id);
			if (klasse == null) {
				return new Problem("absturz:" + id, "„" + m.name + "“ ist beim Start abgestürzt",
						"Meist ist die Mod für eine andere Minecraft-Version gebaut.", "Abschalten – unter PROFILE wieder einschaltbar",
						null, aus, id);
			}
			Bestand b = new Bestand(installer, mods, Collections.<Mod>emptyList(), new HashSet<>());
			return new Problem("absturz:" + id, "„" + m.name + "“ fehlt eine Bibliothek",
					"Sie braucht noch eine andere Mod, gibt das aber nicht an. Beim Start fehlte: " + klasse.substring(klasse.lastIndexOf('.') + 1),
					"Bibliothek bei Modrinth suchen und hinzufügen (sonst „" + m.name + "“ abschalten)", () -> {
						String erg = mods.fuegeBibliothekHinzu(klasse, m.datei, b::laeuft);
						if (erg == null) throw new IOException("fehlende Bibliothek nicht gefunden");
						return erg + " – die fehlte „" + m.name + "“";
					}, aus, id);
		}
		return null;
	}

	/** Steckt diese Klasse in einer der Mods, die an sind? */
	static boolean vorhanden(Installer installer, String klasse) {
		for (Stand s : staende(installer.modsOrdner)) {
			try {
				if (s.mod != null && FehlendeKlasse.stecktIn(Files.readAllBytes(s.mod.datei), klasse)) return true;
			} catch (IOException ignoriert) {
				// Datei gerade nicht lesbar
			}
		}
		return false;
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

	/** Liest den Mods-Ordner schon einmal im Hintergrund, damit die Prüfung vor dem Start nicht wartet. */
	static void liesVoraus(Path modsOrdner) {
		CompletableFuture.runAsync(() -> staende(modsOrdner));
	}

	private static List<Stand> staende(Path modsOrdner) {
		List<Path> jars = new ArrayList<>();
		if (Files.isDirectory(modsOrdner)) {
			try (DirectoryStream<Path> ds = Files.newDirectoryStream(modsOrdner, "*.jar")) {
				for (Path p : ds) if (Files.isRegularFile(p)) jars.add(p);
			} catch (IOException e) {
				return Collections.emptyList();
			}
		}
		return jars.parallelStream().map(ModPruefung::stand).collect(Collectors.toList());
	}

	private static List<Mod> lies(Installer installer, ModVerwaltung mods) {
		List<Mod> liste = new ArrayList<>();
		for (Stand s : staende(installer.modsOrdner)) {
			if (s.mod == null) continue;   // keine Fabric-Mod – die übergeht Fabric
			Mod m = s.mod.kopie();
			String n = m.datei.getFileName().toString();
			m.geschuetzt = n.equals(Installer.MOD_DATEI) || n.startsWith("fabric-api-");
			m.schluessel = mods.schluesselFuerDatei(n);
			liste.add(m);
		}
		liste.sort((a, b) -> a.datei.getFileName().toString().compareToIgnoreCase(b.datei.getFileName().toString()));
		return liste;
	}

	/** Eine schon gelesene .jar. Gilt, solange die Datei gleich groß und gleich alt ist. */
	private static final class Stand {
		final long groesse, geaendert;
		final Mod mod;

		Stand(Path jar) {
			groesse = jar.toFile().length();
			geaendert = jar.toFile().lastModified();
			mod = liesJar(jar);
		}
	}

	private static final Map<Path, Stand> GELESEN = new ConcurrentHashMap<>();

	private static Stand stand(Path jar) {
		Stand s = GELESEN.get(jar);
		if (s != null && s.groesse == jar.toFile().length() && s.geaendert == jar.toFile().lastModified()) return s;
		s = new Stand(jar);
		if (s.mod != null) GELESEN.put(jar, s);   // null kann auch „gerade gesperrt“ heißen
		return s;
	}

	/** Mod einer .jar; null, wenn es keine Fabric-Mod für den Client ist. */
	private static Mod liesJar(Path jar) {
		Mod m = new Mod();
		m.datei = jar;
		try (ZipFile zip = new ZipFile(jar.toFile())) {
			ZipEntry eintrag = zip.getEntry("fabric.mod.json");
			if (eintrag == null) return null;
			Map<String, Object> json;
			try (InputStream in = zip.getInputStream(eintrag)) {
				json = Json.objekt(Json.parse(new String(Installer.liesAlles(in), StandardCharsets.UTF_8)));
			}
			if (json == null || !(json.get("id") instanceof String)) return null;
			if ("server".equals(json.get("environment"))) return null;   // lädt Fabric im Spiel nicht
			fuelle(m, json);
			m.bringt.putAll(eigene(json));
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
		} catch (java.util.zip.ZipException e) {
			m.kaputt = true;
			return m;
		} catch (Exception e) {
			return null;
		}
	}

	/** Id, Name, Version und Bedingungen aus einer fabric.mod.json übernehmen. */
	private static void fuelle(Mod m, Map<String, Object> json) {
		m.id = str(json.get("id"), "").toLowerCase(Locale.ROOT);
		m.version = str(json.get("version"), "0");
		m.name = str(json.get("name"), m.id);
		bedingungen(json.get("depends"), m.braucht);
		bedingungen(json.get("breaks"), m.bricht);
		m.eigene.addAll(eigene(json).keySet());
	}

	private static void bedingungen(Object von, Map<String, Object> nach) {
		Map<String, Object> o = Json.objekt(von);
		if (o != null) for (Map.Entry<String, Object> e : o.entrySet()) nach.put(e.getKey().toLowerCase(Locale.ROOT), e.getValue());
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
		for (Map.Entry<String, String> e : eigene(json).entrySet()) {
			String schon = bringt.get(e.getKey());
			if (schon == null || Versionen.vergleiche(schon, e.getValue()) < 0) bringt.put(e.getKey(), e.getValue());
		}
		for (byte[] b : innen.values()) eingebettet(b, bringt, tiefe + 1);
	}

	/** Die Id einer Mod und was sie laut „provides“ ersetzt, mit ihrer Version. */
	private static Map<String, String> eigene(Map<String, Object> json) {
		Map<String, String> ids = new LinkedHashMap<>();
		if (!(json.get("id") instanceof String)) return ids;
		String version = str(json.get("version"), "0");
		ids.put(((String) json.get("id")).toLowerCase(Locale.ROOT), version);
		List<Object> provides = Json.liste(json.get("provides"));
		if (provides != null) for (Object o : provides) if (o instanceof String) ids.put(((String) o).toLowerCase(Locale.ROOT), version);
		return ids;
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
			return vergleicheVorab(va, vb);
		}

		/** „beta.9“ vor „beta.10“, „alpha“ vor „rc“; Zahlen vor Wörtern, kürzer vor länger (wie SemVer). */
		private static int vergleicheVorab(String a, String b) {
			String[] ta = a.split("[.-]"), tb = b.split("[.-]");
			for (int i = 0; i < Math.min(ta.length, tb.length); i++) {
				boolean za = istZahl(ta[i]), zb = istZahl(tb[i]);
				int c = za && zb ? Long.compare(zahl(ta[i]), zahl(tb[i])) : za != zb ? (za ? -1 : 1) : ta[i].compareToIgnoreCase(tb[i]);
				if (c != 0) return c;
			}
			return Integer.compare(ta.length, tb.length);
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
