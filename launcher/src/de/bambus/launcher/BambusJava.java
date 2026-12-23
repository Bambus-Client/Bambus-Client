package de.bambus.launcher;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;

/**
 * Die Bambus-Java: JetBrains Runtime 21. Mit ihr kann der Bambus Client Mixin-Mods ohne Neustart einbauen –
 * gewöhnliches Java erlaubt nicht, geladenen Klassen neue Methoden oder Felder zu geben. Minecraft startet damit
 * genauso wie mit Mojangs Java; fehlt sie (kein Netz, Download kaputt), startet es eben mit Mojangs Java.
 *
 * <p>Die Archive kommen von JetBrains und werden gegen fest eingetragene SHA-512-Prüfsummen geprüft.</p>
 */
final class BambusJava {

	private static final String BUILD = "21.0.8-%s-b1163.69";
	private static final String QUELLE = "https://cache-redirector.jetbrains.com/intellij-jbr/jbr-%s.tar.gz";
	private static final String[][] PRUEFSUMMEN = {
			{"linux-x64", "b122110f73473746a21f8b1c36ee02c6780c856776ebfaf8dc2833784acc4db2a1f7ac4aaf7d0d0c7b1a101febf5a4b48c4169d3d4782080946bb3d885149321"},
			{"linux-aarch64", "fc15f7a98619b10afffdda37d311d7ad9a048e44a7258c4ee84c785528a7a275d439727f90743618e9c5715941485a613586e2a16ebe7fa7c036644e3b4a7922"},
			{"osx-x64", "64c1ca5a618633ec8e81daa37ee2d5a1761f1a81fb44eb819d26044ceb8d87b42e324b1271c75b8c7def45162bca712460f24a0547f320808444c95429da0415"},
			{"osx-aarch64", "8840e689f10e631b832f7e7ad32aa2440490c47bd0e219f38705c5facd6b1868997c136c4bd04a0313aa5c5ed3dbd4af9de446794243f69c101a1d9227494b5d"},
			{"windows-x64", "d703a03e15fb46fee74f5cfb2d1e380db2d6581112648ce1a7ff0f0db2619cb0966d2a88552bb3d47418b715e7a05741fb54b4636a64dfc7fed93d14f4a8e77b"},
			{"windows-aarch64", "f856551919494d71e9908c0c8ec9413e2c547fe78fc046fa65eb8d10b3de58e9c0f0526f3372772ac93ebfb5cffcb9bd04340662b7a1d60d519d1b398c4f1751"},
	};

	/** Schalter, mit denen Minecraft auf der Bambus-Java startet. */
	static final List<String> SCHALTER = Collections.unmodifiableList(Arrays.asList(
			"-XX:+AllowEnhancedClassRedefinition",   // Klassen im laufenden Spiel erweitern
			"-Djdk.attach.allowAttachSelf=true",     // der Client darf sich selbst den Austausch-Agenten geben
			"-XX:+EnableDynamicAgentLoading",        // … ohne Warnung im Protokoll
			"-XX:MarkSweepDeadRatio=0"));            // keine toten Objekte liegen lassen, sonst kann der Austausch abstürzen

	private BambusJava() {}

	/** Nur der Bambus Client für diese Minecraft-Version kann Mixins live einbauen – und braucht Java 21. */
	static boolean passtZu(String minecraftVersion) {
		return Installer.MC_VERSION.equals(minecraftVersion);
	}

	/** Die schon eingerichtete Bambus-Java (Programmdatei) oder null. */
	static Path java(Path spielOrdner) {
		String p = plattform();
		if (p == null) return null;
		Path ordner = ordner(spielOrdner, p);
		if (!Files.isRegularFile(ordner.resolve(".bambus-fertig"))) return null;
		Path java = ordner.resolve(DirektStart.os().equals("osx") ? "Contents/Home/bin/java"
				: DirektStart.os().equals("windows") ? "bin/javaw.exe" : "bin/java");
		return Files.isRegularFile(java) ? java : null;
	}

	/** Richtet die Bambus-Java ein, falls nötig. Gibt sie zurück – oder null, wenn es (gerade) nicht geht. */
	static Path sorge(Path spielOrdner, Installer.Fortschritt f, int prozent) {
		Path da = java(spielOrdner);
		if (da != null) return da;
		String p = plattform();
		if (p == null) return null;
		try {
			f.melde("Bambus-Java wird geladen (einmalig, etwa 60 MB) …", prozent);
			byte[] archiv = Installer.lade(String.format(QUELLE, String.format(BUILD, p)));
			if (!pruefsumme(p).equals(sha512(archiv))) throw new IOException("Prüfsumme der Bambus-Java stimmt nicht");
			Path ziel = ordner(spielOrdner, p);
			Path tmp = ziel.resolveSibling(ziel.getFileName() + ".tmp");
			loesche(tmp);
			entpacke(archiv, tmp);
			Files.write(tmp.resolve(".bambus-fertig"), new byte[0]);
			loesche(ziel);
			Files.move(tmp, ziel, StandardCopyOption.ATOMIC_MOVE);
			return java(spielOrdner);
		} catch (Exception e) {
			System.err.println("Bambus-Java nicht eingerichtet: " + e);
			return null;
		}
	}

	/** JetBrains-Name dieses Systems, oder null, wenn es keine passende Bambus-Java gibt. */
	static String plattform() {
		String os = DirektStart.os();
		String a = System.getProperty("os.arch", "").toLowerCase(java.util.Locale.ROOT);
		String arch = a.contains("aarch64") || a.contains("arm64") ? "aarch64" : a.equals("amd64") || a.equals("x86_64") ? "x64" : null;
		if (arch == null) return null;   // 32 Bit u. Ä.
		String p = os + "-" + arch;
		return pruefsumme(p) == null ? null : p;
	}

	private static String pruefsumme(String plattform) {
		for (String[] s : PRUEFSUMMEN) if (s[0].equals(plattform)) return s[1];
		return null;
	}

	private static Path ordner(Path spielOrdner, String plattform) {
		return spielOrdner.resolve("runtime").resolve("bambus-java-" + String.format(BUILD, plattform));
	}

	// ================================================================ Entpacken

	/** tar.gz entpacken; die oberste Ordnerebene fällt weg. Links gibt es nur bei Lizenztexten – sie bleiben weg. */
	private static void entpacke(byte[] archiv, Path ziel) throws IOException {
		Files.createDirectories(ziel);
		Path wurzel = ziel.toAbsolutePath().normalize();
		try (InputStream in = new GZIPInputStream(new ByteArrayInputStream(archiv), 65536)) {
			byte[] kopf = new byte[512];
			String langerName = null;
			while (lies(in, kopf)) {
				if (kopf[0] == 0) break;   // Ende des Archivs
				String name = text(kopf, 0, 100);
				String praefix = text(kopf, 345, 155);
				if (!praefix.isEmpty()) name = praefix + "/" + name;
				long groesse = oktal(kopf, 124, 12);
				int modus = (int) oktal(kopf, 100, 8);
				char typ = (char) kopf[156];
				byte[] inhalt = new byte[(int) groesse];
				if (!lies(in, inhalt)) throw new IOException("Bambus-Java-Archiv ist unvollständig");
				ueberspringe(in, (512 - groesse % 512) % 512);
				if (typ == 'L') {   // GNU: langer Name für den nächsten Eintrag
					langerName = new String(inhalt, StandardCharsets.UTF_8).replace("\0", "");
					continue;
				}
				if (typ == 'x' || typ == 'g') {   // PAX: Zusatzangaben, evtl. mit Pfad
					String pfad = paxPfad(inhalt);
					if (typ == 'x' && pfad != null) langerName = pfad;
					continue;
				}
				if (langerName != null) {
					name = langerName;
					langerName = null;
				}
				int schnitt = name.indexOf('/');
				if (schnitt < 0 || schnitt == name.length() - 1) continue;   // der oberste Ordner selbst
				Path p = wurzel.resolve(name.substring(schnitt + 1)).normalize();
				if (!p.startsWith(wurzel)) throw new IOException("Unerlaubter Pfad im Archiv: " + name);
				if (typ == '5') {
					Files.createDirectories(p);
				} else if (typ == '0' || typ == 0) {
					Files.createDirectories(p.getParent());
					Files.write(p, inhalt);
					if ((modus & 0111) != 0) p.toFile().setExecutable(true, false);
				}
			}
		}
	}

	private static String paxPfad(byte[] inhalt) {
		for (String zeile : new String(inhalt, StandardCharsets.UTF_8).split("\n")) {
			int leer = zeile.indexOf(' ');
			if (leer > 0 && zeile.startsWith("path=", leer + 1)) return zeile.substring(leer + 6);
		}
		return null;
	}

	/** Füllt b ganz. false = das Archiv war schon vorher zu Ende. */
	private static boolean lies(InputStream in, byte[] b) throws IOException {
		int n = 0;
		while (n < b.length) {
			int r = in.read(b, n, b.length - n);
			if (r < 0) {
				if (n == 0) return false;
				throw new IOException("Bambus-Java-Archiv ist unvollständig");
			}
			n += r;
		}
		return true;
	}

	private static void ueberspringe(InputStream in, long n) throws IOException {
		if (n > 0 && !lies(in, new byte[(int) n])) throw new IOException("Bambus-Java-Archiv ist unvollständig");
	}

	private static String text(byte[] b, int von, int laenge) {
		int ende = von;
		while (ende < von + laenge && b[ende] != 0) ende++;
		return new String(b, von, ende - von, StandardCharsets.UTF_8);
	}

	private static long oktal(byte[] b, int von, int laenge) {
		String s = text(b, von, laenge).trim();
		return s.isEmpty() ? 0 : Long.parseLong(s, 8);
	}

	private static String sha512(byte[] daten) throws Exception {
		StringBuilder s = new StringBuilder();
		for (byte x : MessageDigest.getInstance("SHA-512").digest(daten)) s.append(String.format("%02x", x));
		return s.toString();
	}

	private static void loesche(Path p) throws IOException {
		if (!Files.exists(p)) return;
		try (Stream<Path> alle = Files.walk(p)) {
			for (Path x : (Iterable<Path>) alle.sorted(Comparator.reverseOrder())::iterator) Files.delete(x);
		}
	}
}
