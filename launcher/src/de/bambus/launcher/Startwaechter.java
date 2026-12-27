package de.bambus.launcher;

import javax.swing.SwingUtilities;
import java.nio.file.Path;

final class Startwaechter {

	private static final int TAKT_MS = 500;

	private final BambusLauncher l;

	private Startwaechter(BambusLauncher l) {
		this.l = l;
	}

	static void starte(BambusLauncher l) {
		Startwaechter w = new Startwaechter(l);
		Thread t = new Thread(() -> {
			while (true) {
				try {
					Thread.sleep(TAKT_MS);
					w.schaue();
				} catch (InterruptedException e) {
					return;
				} catch (Exception e) {
					System.err.println("[Bambus] Startwächter: " + e);
				}
			}
		}, "Bambus-Startwächter");
		t.setDaemon(true);
		t.start();
	}

	private void schaue() throws Exception {
		if (l.start.istBeschaeftigt()) return;
		String version = l.mods.versionDesProfils(l.mods.aktivesProfil());
		if (!version.equals(l.installer.version())) return;
		Path ordner = l.installer.startOrdner(version);
		Absturzhilfe.Befund b = Absturzhilfe.startfehler(ordner, l.letzterFehler);
		if (b == null) return;
		l.letzterFehler = b.wann;
		SwingUtilities.invokeAndWait(l::speichereLauncherEinstellungen);

		ModPruefung.Problem absturz = b.modId == null ? null : ModPruefung.absturz(l.installer, l.mods, b.modId, b.klasse);
		ModAutofix.nachFehlstart(l, l.installer, l.mods, absturz);
		SwingUtilities.invokeLater(() -> {
			l.modsSeite.aktualisiere();
			l.start.aktualisiere();
		});
	}
}
