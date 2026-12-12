package de.bambus.client.hud;

import de.bambus.client.Farben;
import de.bambus.client.Musik;
import de.bambus.client.Sprache;
import de.bambus.client.screen.Ui;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.renderer.RenderPipelines;

import java.util.Locale;

/**
 * Media Player: Karte mit großem Cover, Titel, Künstler, Fortschritt und Steuerung (zurück, Pause, weiter).
 * Bei offenem Chat ist die Maus frei – dann lassen sich die Knöpfe und der Fortschrittsbalken anklicken.
 * Quelle wie beim Musik-Modul: die Windows-Medienwiedergabe (siehe {@link Musik}).
 */
public class MediaPlayerModul extends HudModul {

	private static final int BREITE = 172, RAND = 8, COVER = 40;
	private static final int KNOPF = 14, PLAY = 16;

	private final Option cover = option("cover", "Album-Cover", true);
	private final Option steuerung = option("steuerung", "Steuerung", true);
	private final Option fortschritt = option("fortschritt", "Fortschritt", true);
	private final Option immer = option("immer", "Auch ohne Musik zeigen", false);
	private final Option nurSpotify = option("spotify", "Nur Spotify", false);

	public MediaPlayerModul() {
		super("mediaplayer", "Media Player", 10000, 62, false, "Cover, Fortschritt und Steuerung – im Chat anklickbar", "HUD");
	}

	/** „Nur Spotify“, wenn das Modul an ist – sonst null (kein Wunsch). */
	public Boolean spotifyWunsch() {
		return pos().an ? nurSpotify.an() : null;
	}

	private boolean zeigen(boolean editor) {
		return editor || Musik.laeuftEtwas || (immer.an() && Musik.moeglich());
	}

	@Override
	public int breite(Minecraft mc, boolean editor) {
		return zeigen(editor) ? BREITE : 0;
	}

	@Override
	public int hoehe(Minecraft mc, boolean editor) {
		return zeigen(editor) ? RAND + COVER + (fortschritt.an() ? 16 : RAND) : 0;
	}

	// ---------------------------------------------------------------- Aufteilung (relativ zur Ecke oben links)

	private int textX() {
		return cover.an() ? RAND + COVER + 9 : RAND + 2;
	}

	/** Mitte des Pause-Knopfs, die anderen beiden liegen links und rechts davon. */
	private int knopfMitteX() {
		return textX() + (BREITE - RAND - textX()) / 2;
	}

	private static final int KNOPF_Y = RAND + COVER - PLAY;   // unten bündig mit dem Cover

	/** Knopf i (0 zurück, 1 Pause, 2 weiter): x, y, Größe. */
	private int[] knopf(int i) {
		int g = i == 1 ? PLAY : KNOPF;
		int mx = knopfMitteX() + (i - 1) * 24;
		return new int[] {mx - g / 2, KNOPF_Y + (PLAY - g) / 2, g};
	}

	private static final int BALKEN_Y = RAND + COVER + 7;

	// ---------------------------------------------------------------- Zeichnen

	@Override
	public void zeichne(GuiGraphics g, Minecraft mc, int x, int y, boolean editor) {
		if (!zeigen(editor)) return;
		boolean beispiel = editor && !Musik.laeuftEtwas;
		boolean leer = !beispiel && !Musik.laeuftEtwas;
		Font font = mc.font;
		int b = BREITE, h = hoehe(mc, editor);
		Ui.deck = 1f;

		if (hintergrund.an()) {
			Ui.schatten(g, x, y + 2, b, h, 7, 6, 0x50000000);
			Ui.rund(g, x, y, b, h, 7, 0xD90C0E13);
			Ui.rundRand(g, x, y, b, h, 7, 1, 0x1FFFFFFF);
		}

		// Cover
		if (cover.an()) {
			int cx = x + RAND, cy = y + RAND;
			if (!beispiel && Musik.coverDa()) {
				g.blit(RenderPipelines.GUI_TEXTURED, Musik.COVER, cx, cy, 0f, 0f, COVER, COVER, COVER, COVER);
				Ui.rundRand(g, cx, cy, COVER, COVER, 3, 1, 0x26FFFFFF);
			} else {
				Ui.rund(g, cx, cy, COVER, COVER, 4, beispiel ? Farben.alpha(MusikModul.AKZENT, 0x55) : 0x1AFFFFFF);
				Ui.icon(g, "musik", cx + 12, cy + 12, 16, beispiel ? 0xFFFFFFFF : Ui.leise());
			}
		}

		// Texte
		int tx = x + textX(), tb = x + b - RAND - tx;
		String app = beispiel ? "Spotify" : leer ? "" : appName(Musik.app);
		String titel = beispiel ? "Song-Titel" : leer ? Sprache.t("Keine Wiedergabe") : Musik.titel;
		String kuenstler = beispiel ? "Künstler" : leer ? "" : Musik.kuenstler;
		if (!app.isEmpty()) {
			Ui.text(g, font, Ui.kuerzen(font, app.toUpperCase(Locale.ROOT), 0.55f, tb), tx, y + RAND, 0.55f, MusikModul.AKZENT);
		}
		Ui.text(g, font, Ui.kuerzen(font, Sprache.t(titel), 0.85f, tb), tx, y + RAND + 7, 0.85f, leer ? Ui.leise() : 0xFFFFFFFF);
		if (!kuenstler.isEmpty()) {
			Ui.text(g, font, Ui.kuerzen(font, Sprache.t(kuenstler), 0.7f, tb), tx, y + RAND + 17, 0.7f, 0xFF9AA1AD);
		}

		// Steuerung
		if (steuerung.an() && !leer) {
			int[] maus = maus(mc, x, y);
			boolean spielt = beispiel || Musik.spielt;
			String[] sym = {"zurueck", spielt ? "pause" : "spielen", "vor"};
			for (int i = 0; i < 3; i++) {
				int[] k = knopf(i);
				int kx = x + k[0], ky = y + k[1], s = k[2];
				boolean ueber = maus != null && maus[0] >= kx && maus[0] < kx + s && maus[1] >= ky && maus[1] < ky + s;
				float hv = Ui.weich("mediaplayer" + i, ueber);
				if (i == 1) {
					Ui.kreis(g, kx + s / 2f, ky + s / 2f, s / 2f + hv, 0xFFFFFFFF);
					Ui.icon(g, sym[i], kx + 4, ky + 4, s - 8, 0xFF0C0E13);
				} else {
					if (hv > 0.02f) Ui.kreis(g, kx + s / 2f, ky + s / 2f, s / 2f + 1, Farben.alpha(0xFFFFFFFF, Math.round(0x22 * hv)));
					Ui.icon(g, sym[i], kx + 3, ky + 3, s - 6, Ui.mische(0xFFB4BAC6, 0xFFFFFFFF, hv));
				}
			}
		}

		// Fortschritt mit Zeiten
		if (fortschritt.an()) {
			double dauer = beispiel ? 200 : Musik.dauer, pos = beispiel ? 72 : Musik.positionJetzt();
			String links = Musik.zeit(pos), rechts = dauer > 0 ? Musik.zeit(dauer) : "–:––";
			int lb = Ui.breite(font, "00:00", 0.55f);
			int bx = x + RAND + lb + 4, bb = b - 2 * (RAND + lb + 4), by = y + BALKEN_Y;
			Ui.text(g, font, leer ? "0:00" : links, x + RAND, by - 1.5f, 0.55f, 0xFF8A919C);
			Ui.text(g, font, leer ? "0:00" : rechts, x + b - RAND - Ui.breite(font, rechts, 0.55f), by - 1.5f, 0.55f, 0xFF8A919C);
			Ui.balken(g, bx, by, bb, 2, leer || dauer <= 0 ? 0 : (float) (pos / dauer), MusikModul.AKZENT);
		}
	}

	/** Lesbarer Name der Wiedergabe-App aus der Windows-Kennung (z. B. „Spotify.exe“, „MSEdge“). */
	private static String appName(String kennung) {
		String k = kennung.toLowerCase(Locale.ROOT);
		if (k.contains("spotify")) return "Spotify";
		if (k.contains("chrome")) return "Chrome";
		if (k.contains("msedge") || k.contains("edge")) return "Edge";
		if (k.contains("firefox")) return "Firefox";
		if (k.contains("opera")) return "Opera";
		if (k.contains("brave")) return "Brave";
		if (k.contains("vlc")) return "VLC";
		if (k.contains("music") || k.contains("zune")) return "Media Player";
		if (k.isEmpty()) return "";
		String n = kennung.replaceAll("(?i)\\.exe$", "");
		int i = Math.max(n.lastIndexOf('!'), Math.max(n.lastIndexOf('\\'), n.lastIndexOf('.')));
		return i >= 0 && i < n.length() - 1 ? n.substring(i + 1) : n;
	}

	// ---------------------------------------------------------------- Maus (nur bei offenem Chat)

	/** Mausposition im Koordinatensystem von {@link #zeichne} – oder null, wenn der Chat nicht offen ist. */
	private int[] maus(Minecraft mc, int x, int y) {
		if (!(mc.screen instanceof ChatScreen)) return null;
		double mx = mc.mouseHandler.xpos() * mc.getWindow().getGuiScaledWidth() / mc.getWindow().getScreenWidth();
		double my = mc.mouseHandler.ypos() * mc.getWindow().getGuiScaledHeight() / mc.getWindow().getScreenHeight();
		float s = skala();   // (x, y) ist die Ecke oben links, egal ob mit Größe skaliert oder nicht
		return new int[] {x + (int) Math.floor((mx - x(mc, false)) / s), y + (int) Math.floor((my - y(mc, false)) / s)};
	}

	/** Klick bei offenem Chat (GUI-Koordinaten). true, wenn der Klick hier verbraucht wurde. */
	public boolean klick(Minecraft mc, double mx, double my) {
		if (!pos().an || !Musik.laeuftEtwas || !zeigen(false)) return false;
		float s = skala();
		double lx = (mx - x(mc, false)) / s, ly = (my - y(mc, false)) / s;
		if (lx < 0 || ly < 0 || lx >= BREITE || ly >= hoehe(mc, false)) return false;
		if (steuerung.an()) {
			for (int i = 0; i < 3; i++) {
				int[] k = knopf(i);
				if (lx >= k[0] - 2 && lx < k[0] + k[2] + 2 && ly >= k[1] - 2 && ly < k[1] + k[2] + 2) {
					switch (i) {
						case 0 -> Musik.zurueck();
						case 1 -> Musik.pause();
						default -> Musik.weiter();
					}
					return true;
				}
			}
		}
		if (fortschritt.an() && Musik.dauer > 0) {
			int lb = Ui.breite(mc.font, "00:00", 0.55f);
			int bx = RAND + lb + 4, bb = BREITE - 2 * (RAND + lb + 4);
			if (ly >= BALKEN_Y - 4 && ly < BALKEN_Y + 6 && lx >= bx - 2 && lx <= bx + bb + 2) {
				Musik.springe(Math.max(0, Math.min(1, (lx - bx) / bb)) * Musik.dauer);
				return true;
			}
		}
		return true;   // Klick auf die Karte selbst nicht an den Chat weitergeben
	}
}
