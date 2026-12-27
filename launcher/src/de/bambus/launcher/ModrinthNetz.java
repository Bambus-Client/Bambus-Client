package de.bambus.launcher;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class ModrinthNetz {

	static final String API = "https://api.modrinth.com/v2/";
	private static final long GUELTIG_MS = 10 * 60_000, STOERUNG_MS = 10_000;

	private static final ExecutorService LADER = Executors.newFixedThreadPool(8, r -> {
		Thread t = new Thread(r, "Bambus-Modrinth");
		t.setDaemon(true);
		return t;
	});
	private static final Map<String, Antwort> ANTWORTEN = new ConcurrentHashMap<>();
	private static final Map<String, CompletableFuture<byte[]>> DATEIEN = new ConcurrentHashMap<>();

	private ModrinthNetz() {}

	private static final class Antwort {
		final CompletableFuture<Object> wert;
		private volatile long seit = System.currentTimeMillis();

		Antwort(String pfad) {
			wert = starte(() -> frage(pfad));
			wert.whenComplete((o, e) -> seit = System.currentTimeMillis());
		}

		boolean gilt() {
			return !wert.isDone() || System.currentTimeMillis() - seit < (wert.isCompletedExceptionally() ? STOERUNG_MS : GUELTIG_MS);
		}
	}

	private interface Aufgabe<T> {
		T tu() throws IOException;
	}

	private static <T> CompletableFuture<T> starte(Aufgabe<T> a) {
		return CompletableFuture.supplyAsync(() -> {
			try {
				return a.tu();
			} catch (IOException e) {
				throw new CompletionException(e);
			}
		}, LADER);
	}

	private static <T> T warte(CompletableFuture<T> f) throws IOException {
		try {
			return f.join();
		} catch (CompletionException e) {
			if (e.getCause() instanceof IOException) throw (IOException) e.getCause();
			throw e;
		}
	}

	static Object frage(String pfad) throws IOException {
		return Json.parse(new String(ladeSicher(API + pfad), StandardCharsets.UTF_8));
	}

	static CompletableFuture<Object> voraus(String pfad) {
		return ANTWORTEN.compute(pfad, (p, da) -> da != null && da.gilt() ? da : new Antwort(p)).wert;
	}

	static Object gemerkt(String pfad) throws IOException {
		return warte(voraus(pfad));
	}

	static boolean gibtEsNicht(IOException e) {
		return e.getMessage() != null && e.getMessage().contains("(404)");
	}

	static void ladeVoraus(Map<String, Object> datei) {
		DATEIEN.computeIfAbsent(adresse(datei), a -> starte(() -> ladeGeprueft(datei)));
	}

	static byte[] lade(Map<String, Object> datei) throws IOException {
		CompletableFuture<byte[]> f = DATEIEN.remove(adresse(datei));
		return f != null ? warte(f) : ladeGeprueft(datei);
	}

	static void raeumeAuf() {
		DATEIEN.clear();
	}

	private static byte[] ladeGeprueft(Map<String, Object> datei) throws IOException {
		String url = adresse(datei);
		Map<String, Object> hashes = Json.objekt(datei.get("hashes"));
		Object soll = hashes == null ? null : hashes.get("sha1");
		for (int versuch = 1; ; versuch++) {
			byte[] jar = ladeSicher(url);
			if (!(soll instanceof String) || ((String) soll).equalsIgnoreCase(DirektStart.sha1(jar))) return jar;
			if (versuch == 2) throw new IOException("Download beschädigt: " + datei.get("filename"));
		}
	}

	private static String adresse(Map<String, Object> datei) {
		return datei.get("url") instanceof String ? (String) datei.get("url") : "";
	}

	private static byte[] ladeSicher(String url) throws IOException {
		try {
			return Installer.lade(url);
		} catch (IOException e) {
			if (gibtEsNicht(e) || e instanceof java.net.UnknownHostException) throw e;
			try {
				Thread.sleep(1200);
			} catch (InterruptedException i) {
				Thread.currentThread().interrupt();
				throw e;
			}
			return Installer.lade(url);
		}
	}

	static Map<String, Object> beste(List<Object> versionen) {
		if (versionen == null || versionen.isEmpty()) return null;
		for (Object o : versionen) {
			Map<String, Object> v = Json.objekt(o);
			if (v != null && "release".equals(v.get("version_type"))) return v;
		}
		return Json.objekt(versionen.get(0));
	}

	static Map<String, Object> primaerDatei(Map<String, Object> version) throws IOException {
		List<Object> dateien = Json.liste(version.get("files"));
		if (dateien == null || dateien.isEmpty()) throw new IOException("keine Datei");
		for (Object o : dateien) {
			Map<String, Object> d = Json.objekt(o);
			if (d != null && Boolean.TRUE.equals(d.get("primary"))) return d;
		}
		return Json.objekt(dateien.get(0));
	}
}
