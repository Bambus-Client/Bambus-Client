package de.bambus.client.vulkan;

import com.mojang.blaze3d.platform.InputConstants;
import de.bambus.client.Farben;
import de.bambus.client.Shaderpacks;
import de.bambus.client.Sprache;
import de.bambus.client.screen.MenüStil;
import de.bambus.client.screen.Neon;
import de.bambus.client.screen.Ui;
import de.bambus.client.vulkan.paket.Auswahl;
import de.bambus.client.vulkan.paket.Auswahl.Art;
import de.bambus.client.vulkan.paket.Auswahl.Zeile;
import de.bambus.client.vulkan.paket.Paket;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;

final class ShaderScreen extends Screen {

	private static final int FLAECHE = 0xFF18191C, SEITE = 0xFF111214, KARTE = 0xFF212327, KARTE_HELL = 0xFF2B2E33,
			GRUEN = 0xFF2B9A5E, GRUEN_HELL = 0xFF36B872, WARNUNG = 0xFFFBBF24, REIHE = 20, KOPF = 38, FUSS = 32;

	private record Geladen(Path ort, Auswahl auswahl, String fehler) {
	}

	private final Screen eltern;
	private final VkShaderwahl wahl;
	private final Ui.Ziele ziele = new Ui.Ziele(), rueckwaerts = new Ui.Ziele();
	private final List<Path> packs = new ArrayList<>();
	private final Deque<String> seiten = new ArrayDeque<>();
	private volatile Geladen geladen;
	private Path gezeigt;
	private boolean geaendert;
	private float listeScroll, optionenScroll;
	private int px, py, pb, ph, sb;
	private String tipp;

	ShaderScreen(Screen eltern, VkShaderwahl wahl) {
		super(Component.literal(Sprache.t("Shaderpacks")));
		this.eltern = eltern;
		this.wahl = wahl;
		sucheNeu();
		zeige(wahl.gewaehlt());
	}

	private static Path ordner() {
		return FabricLoader.getInstance().getGameDir().resolve("shaderpacks").toAbsolutePath().normalize();
	}

	private void sucheNeu() {
		packs.clear();
		try {
			Files.createDirectories(ordner());
			sammle(ordner());
			Path fremd = Shaderpacks.fremderOrdner();
			if (fremd != null) sammle(fremd);
		} catch (IOException e) {
			VkGeraet.LOG.warn("[Bambus Vulkan] {}", e.toString());
		}
		packs.sort(Comparator.comparing(p -> p.getFileName().toString(), String.CASE_INSENSITIVE_ORDER));
	}

	private void sammle(Path ordner) throws IOException {
		try (Stream<Path> alle = Files.list(ordner)) {
			alle.filter(Paket::istPaket).filter(p -> packs.stream().noneMatch(q -> q.getFileName().equals(p.getFileName()))).forEach(packs::add);
		}
	}

	private void zeige(Path ort) {
		gezeigt = ort;
		geladen = null;
		geaendert = false;
		optionenScroll = 0;
		seiten.clear();
		if (ort == null) return;
		boolean deutsch = Sprache.t("Aus").equals("Aus");
		Thread t = new Thread(() -> {
			Geladen g;
			try {
				Map<String, String> werte = VkShaderwahl.liesOptionen(ort);
				g = new Geladen(ort, new Auswahl(Paket.lies(ort, VkShaderwahl.umgebung(), werte), werte, deutsch), null);
			} catch (IOException | RuntimeException e) {
				g = new Geladen(ort, null, e.getMessage() == null ? e.toString() : e.getMessage());
			}
			if (Objects.equals(gezeigt, ort)) geladen = g;
		}, "Bambus Shader-Einstellungen");
		t.setDaemon(true);
		t.start();
	}

	private void waehle(Path ort) {
		if (Objects.equals(ort, gezeigt) && Objects.equals(ort, wahl.gewaehlt())) return;
		wahl.waehle(ort);
		zeige(ort);
	}

	private void uebernimm() {
		if (geladen == null || geladen.auswahl == null) return;
		try {
			VkShaderwahl.sichereOptionen(geladen.ort, geladen.auswahl.werte());
			geaendert = false;
			if (Objects.equals(geladen.ort, wahl.gewaehlt())) wahl.waehle(geladen.ort);
		} catch (IOException e) {
			VkGeraet.LOG.warn("[Bambus Vulkan] {}", e.toString());
		}
	}

	@Override
	public boolean isPauseScreen() {
		return eltern != null && eltern.isPauseScreen();
	}

	@Override
	public void onClose() {
		if (geaendert) uebernimm();
		minecraft.setScreen(eltern);
	}

	@Override
	public void onFilesDrop(List<Path> dateien) {
		for (Path d : dateien) {
			if (!Paket.istPaket(d) || Files.isDirectory(d)) continue;
			try {
				Path ziel = ordner().resolve(d.getFileName().toString());
				if (!Files.exists(ziel)) Files.copy(d, ziel);
			} catch (IOException e) {
				VkGeraet.LOG.warn("[Bambus Vulkan] {}", e.toString());
			}
		}
		sucheNeu();
	}

	@Override
	public void renderBackground(GuiGraphics g, int mx, int my, float delta) {
		if (minecraft.level == null) super.renderBackground(g, mx, my, delta);
		g.fill(0, 0, width, height, minecraft.level == null ? 0x80000000 : 0x40000000);
	}

	@Override
	public void render(GuiGraphics g, int mx, int my, float delta) {
		ziele.leeren();
		rueckwaerts.leeren();
		tipp = null;
		MenüStil.anwenden(MenüStil.CLEAN);
		pb = Math.min(width - 16, 620);
		ph = Math.min(height - 16, 380);
		px = (width - pb) / 2;
		py = (height - ph) / 2;
		sb = Math.max(104, Math.min(170, pb / 3));
		Ui.schatten(g, px, py + 4, pb, ph, 7, 18, 0xA0000000);
		Ui.rund(g, px, py, pb, ph, 7, FLAECHE);
		Ui.rund(g, px, py, sb, ph, 7, SEITE);
		Ui.rund(g, px + sb - 7, py, 7, ph, 0, SEITE);
		liste(g, mx, my);
		kopf(g, mx, my);
		int x = px + sb + 10, y = py + KOPF, b = pb - sb - 20, h = ph - KOPF - FUSS;
		optionen(g, mx, my, x, y, b, h);
		fuss(g, mx, my, x, py + ph - FUSS + 7, b);
		Ui.rundRand(g, px, py, pb, ph, 7, 0.34f, 0x26FFFFFF);
		super.render(g, mx, my, delta);
		MenüStil.anwenden();
	}

	private void liste(GuiGraphics g, int mx, int my) {
		Ui.icon(g, "funkeln", px + 9, py + 11, 12, Ui.text());
		Ui.text(g, font, "Shaderpacks", px + 26, py + 13, 1f, Ui.text());
		int y0 = py + 32, h = ph - 32 - 30;
		listeScroll = Math.max(0, Math.min(listeScroll, Math.max(0, (packs.size() + 1) * REIHE - h)));
		g.enableScissor(px, y0, px + sb, y0 + h);
		int y = y0 - Math.round(listeScroll);
		eintrag(g, mx, my, null, "Aus", y, y0, h);
		for (Path p : packs) eintrag(g, mx, my, p, p.getFileName().toString().replaceFirst("(?i)\\.zip$", ""), y += REIHE, y0, h);
		g.disableScissor();
		if (packs.isEmpty()) {
			Ui.text(g, font, "Shaderpack (.zip) hier", px + 10, y0 + REIHE + 8, 0.7f, Ui.leise());
			Ui.text(g, font, "ins Fenster ziehen", px + 10, y0 + REIHE + 18, 0.7f, Ui.leise());
		}
		knopf(g, mx, my, "shader-ordner", px + 7, py + ph - 24, sb - 14, 17, "Ordner öffnen", "ordner", false, () -> Util.getPlatform().openPath(ordner()));
	}

	private void eintrag(GuiGraphics g, int mx, int my, Path p, String name, int y, int oben, int hoehe) {
		if (y + REIHE <= oben || y >= oben + hoehe) return;
		boolean an = Objects.equals(p, wahl.gewaehlt());
		String s = "shader-pack:" + name;
		float hv = Ui.weich(s, Neon.ueber(mx, my, px, Math.max(y, oben), sb, REIHE) && my < oben + hoehe), da = Ui.weich(s + ":an", an);
		Ui.rund(g, px + 5, y + 1, sb - 10, REIHE - 2, 4, Farben.alpha(0xFFFFFFFF, Math.round(Math.max(26 * da, 12 * hv))));
		int farbe = Ui.mische(Ui.leise(), Ui.text(), Math.max(da, hv));
		boolean laeuft = an && p != null && wahl.fehler() == null;
		Ui.icon(g, p == null ? "x" : laeuft ? "haken" : "welt", px + 10, y + 5, 10, laeuft ? GRUEN_HELL : farbe);
		Ui.text(g, font, Ui.kuerzen(font, name, 0.8f, sb - 34), px + 25, y + 7, 0.8f, farbe);
		int von = Math.max(y, oben), bis = Math.min(y + REIHE, oben + hoehe);
		ziele.add(s, px, von, sb, bis - von, () -> waehle(p));
	}

	private void kopf(GuiGraphics g, int mx, int my) {
		int x = px + sb + 10, r = px + pb - 22;
		float h = Ui.weich("shader-zu", Neon.ueber(mx, my, r, py + 6, 16, 16));
		Ui.rund(g, r, py + 6, 16, 16, 5, Ui.mische(0x00FFFFFF, 0x24FFFFFF, h));
		Ui.icon(g, "x", r + 4, py + 10, 8, Ui.mische(Ui.leise(), Ui.text(), h));
		ziele.add("shader-zu", r, py + 6, 16, 16, this::onClose);
		String titel = gezeigt == null ? "Ohne Shader" : gezeigt.getFileName().toString().replaceFirst("(?i)\\.zip$", "");
		if (!seiten.isEmpty()) {
			float z = Ui.weich("shader-zurueck", Neon.ueber(mx, my, x - 3, py + 7, 16, 16));
			Ui.icon(g, "zurueck", x, py + 10, 10, Ui.mische(Ui.leise(), Ui.text(), z));
			ziele.add("shader-zurueck", x - 3, py + 7, 16, 16, this::zurueck);
			titel = geladen.auswahl.titel(new Zeile(Art.SEITE, seiten.peek()));
			x += 16;
		}
		Ui.text(g, font, Ui.kuerzen(font, titel, 1f, r - x - 8), x, py + 10, 1f, Ui.text());
		Ui.text(g, font, Ui.kuerzen(font, wahl.fehler() == null ? wahl.status() : wahl.fehler(), 0.7f, px + pb - 12 - x), x, py + 23, 0.7f, wahl.fehler() == null ? Ui.leise() : WARNUNG);
	}

	private void zurueck() {
		seiten.pop();
		optionenScroll = 0;
	}

	private void optionen(GuiGraphics g, int mx, int my, int x, int y, int b, int h) {
		if (gezeigt == null) {
			Ui.textMitte(g, font, "Links ein Shaderpack anklicken.", x + b / 2f, y + h / 2f - 12, 0.85f, Ui.leise());
			Ui.textMitte(g, font, "Neue Packs einfach ins Fenster ziehen.", x + b / 2f, y + h / 2f + 2, 0.7f, Ui.sehrLeise());
			return;
		}
		Geladen gel = geladen;
		if (gel == null || gel.auswahl == null) {
			Ui.textMitte(g, font, gel == null ? "Lädt …" : Ui.kuerzen(font, gel.fehler, 0.8f, b), x + b / 2f, y + h / 2f - 4, 0.8f, gel == null ? Ui.leise() : WARNUNG);
			return;
		}
		List<Zeile> zeilen = gel.auswahl.seite(seiten.isEmpty() ? "" : seiten.peek()).stream().filter(z -> z.art() != Art.LEER).toList();
		int spalten = b >= 330 ? 2 : 1, breite = (b - (spalten - 1) * 6) / spalten, reihen = (zeilen.size() + spalten - 1) / spalten;
		optionenScroll = Math.max(0, Math.min(optionenScroll, Math.max(0, reihen * (REIHE + 4) - 4 - h)));
		g.enableScissor(x, y, x + b, y + h);
		for (int i = 0; i < zeilen.size(); i++) {
			int zx = x + i % spalten * (breite + 6), zy = y + i / spalten * (REIHE + 4) - Math.round(optionenScroll);
			if (zy + REIHE > y && zy < y + h) zeile(g, mx, my, gel.auswahl, zeilen.get(i), zx, zy, breite, y, h);
		}
		g.disableScissor();
		if (zeilen.isEmpty()) Ui.textMitte(g, font, "Hier gibt es nichts einzustellen.", x + b / 2f, y + h / 2f, 0.8f, Ui.leise());
	}

	private void zeile(GuiGraphics g, int mx, int my, Auswahl a, Zeile z, int x, int y, int b, int oben, int hoehe) {
		String s = "shader-zeile:" + z.art() + z.name();
		int von = Math.max(y, oben), bis = Math.min(y + REIHE, oben + hoehe);
		boolean ueber = Neon.ueber(mx, my, x, von, b, bis - von);
		float hv = Ui.weich(s, ueber);
		if (ueber) tipp = a.erklaerung(z);
		Ui.rund(g, x, y, b, REIHE, 4, Ui.mische(KARTE, KARTE_HELL, hv));
		String wert = switch (z.art()) {
			case PROFIL -> a.profilName() == null ? "Eigenes" : a.profilName();
			case WERT -> a.wertName(z.name());
			default -> "";
		};
		int rechts;
		if (z.art() == Art.SEITE) {
			Ui.icon(g, "rechts", x + b - 15, y + 5.5f, 9, Ui.leise());
			rechts = 22;
		} else if (z.art() == Art.SCHALTER) {
			float an = Ui.weich(s + ":an", a.wert(z.name()).equals("true"));
			Ui.rund(g, x + b - 26, y + 5, 20, 10, 5, Ui.mische(0xFF3A3E45, GRUEN, an));
			Ui.kreis(g, x + b - 21 + 10 * an, y + 10, 3.6f, 0xFFFFFFFF);
			rechts = 32;
		} else {
			String w = Ui.kuerzen(font, wert, 0.75f, b / 2);
			rechts = Ui.breite(font, w, 0.75f) + 14;
			Ui.text(g, font, w, x + b - rechts + 6, y + 7, 0.75f, z.art() == Art.PROFIL ? GRUEN_HELL : Ui.text());
		}
		Ui.text(g, font, Ui.kuerzen(font, z.art() == Art.PROFIL ? "Profil" : a.titel(z), 0.75f, b - rechts - 10), x + 8, y + 7, 0.75f, Ui.mische(Ui.leise(), Ui.text(), 0.5f + 0.5f * hv));
		ziele.add(s, x, von, b, bis - von, () -> klicke(a, z, 1));
		rueckwaerts.add(s, x, von, b, bis - von, () -> klicke(a, z, -1));
	}

	private void klicke(Auswahl a, Zeile z, int schritt) {
		switch (z.art()) {
			case SEITE -> {
				seiten.push(z.name());
				optionenScroll = 0;
			}
			case PROFIL -> a.naechstesProfil(schritt);
			case SCHALTER, WERT -> a.weiter(z.name(), schritt);
			case LEER -> {
			}
		}
		if (z.art() != Art.SEITE) geaendert = true;
	}

	private void fuss(GuiGraphics g, int mx, int my, int x, int y, int b) {
		if (gezeigt == null || geladen == null || geladen.auswahl == null) return;
		int k = Math.min(96, b / 3);
		if (geaendert) knopf(g, mx, my, "shader-uebernehmen", x + b - k, y, k, 18, "Übernehmen", "haken", true, this::uebernimm);
		if (!geladen.auswahl.werte().isEmpty()) {
			knopf(g, mx, my, "shader-standard", x + b - k - (geaendert ? k + 6 : 0), y, k, 18, "Standard", "rueckgaengig", false, () -> {
				geladen.auswahl.werte().clear();
				geaendert = true;
			});
		}
		String t = tipp == null || tipp.isEmpty() ? "Linksklick: weiter · Rechtsklick: zurück" : tipp;
		Ui.text(g, font, Ui.kuerzen(font, t, 0.65f, b - (geaendert ? k + 6 : 0) - (geladen.auswahl.werte().isEmpty() ? 0 : k + 6)), x, y + 6, 0.65f, Ui.sehrLeise());
	}

	private void knopf(GuiGraphics g, int mx, int my, String schluessel, int x, int y, int b, int h, String text, String symbol, boolean haupt, Runnable aktion) {
		float hv = Ui.weich(schluessel, Neon.ueber(mx, my, x, y, b, h));
		int farbe = haupt ? Ui.mische(GRUEN, GRUEN_HELL, hv) : Ui.mische(KARTE, KARTE_HELL, hv);
		Ui.rund(g, x, y, b, h, 5, Ui.mische(farbe, 0xFF000000, 0.25f * ziele.druck(schluessel)));
		String t = Ui.kuerzen(font, text, 0.75f, b - 20);
		float sx = x + (b - 13 - Ui.breite(font, t, 0.75f)) / 2f;
		Ui.icon(g, symbol, sx, y + (h - 8) / 2f, 8, 0xFFFFFFFF);
		Ui.text(g, font, t, sx + 13, y + (h - 6) / 2f, 0.75f, 0xFFFFFFFF);
		ziele.add(schluessel, x, y, b, h, aktion);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent e, boolean doppelt) {
		if (e.button() == InputConstants.MOUSE_BUTTON_LEFT && ziele.klick(e.x(), e.y())) return true;
		if (e.button() == InputConstants.MOUSE_BUTTON_RIGHT && rueckwaerts.klick(e.x(), e.y())) return true;
		return super.mouseClicked(e, doppelt);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double horizontal, double vertikal) {
		if (mx < px + sb) listeScroll -= (float) (vertikal * 20);
		else optionenScroll -= (float) (vertikal * 24);
		return true;
	}
}
