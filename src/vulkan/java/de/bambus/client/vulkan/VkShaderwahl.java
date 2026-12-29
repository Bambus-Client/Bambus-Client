package de.bambus.client.vulkan;

import com.mojang.blaze3d.vertex.PoseStack;
import de.bambus.client.Farben;
import de.bambus.client.Hinweise;
import de.bambus.client.Shaderpacks;
import de.bambus.client.vulkan.paket.Paket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.state.SkyRenderState;
import net.minecraft.world.level.Level;
import org.joml.Matrix4fc;
import org.joml.Vector4f;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

public final class VkShaderwahl implements Shaderpacks.Quelle {

	private static final String[] ABSCHNITTE = {"NONE", "SKY", "SUNSET", "SUN", "MOON", "STARS", "VOID", "TERRAIN_SOLID", "TERRAIN_CUTOUT_MIPPED", "TERRAIN_CUTOUT", "ENTITIES",
			"BLOCK_ENTITIES", "DESTROY", "OUTLINE", "DEBUG", "HAND_SOLID", "TERRAIN_TRANSLUCENT", "TRIPWIRE", "PARTICLES", "CLOUDS", "RAIN_SNOW", "WORLD_BORDER", "HAND_TRANSLUCENT"};

	private record Wunsch(Path ort, String welt) {
	}

	private final Map<Wunsch, VkPlan> plaene = new ConcurrentHashMap<>();
	private final VkGeraet geraet;
	private final Path datei;
	private volatile Path gewaehlt;
	private Path letztes;
	private volatile String fehler;
	private volatile VkPlan geladen;
	private volatile Wunsch geladenFuer;
	private Wunsch wunsch;
	private VkArten arten;
	private boolean gemeldet;
	private boolean ohneSchattierung;
	private volatile int laeufe;

	VkShaderwahl(VkGeraet geraet, Path ordner) {
		this.geraet = geraet;
		datei = ordner.resolve("shader.txt");
		try {
			if (Files.isRegularFile(datei)) {
				String[] s = Files.readString(datei).strip().split("\\R");
				if (!s[0].isEmpty()) letztes = Path.of(s[0]);
				if (s.length == 1) gewaehlt = letztes;
			}
		} catch (IOException | IllegalArgumentException e) {
			VkGeraet.LOG.warn("[Bambus Vulkan] {}", e.toString());
		}
	}

	public Path gewaehlt() {
		return gewaehlt;
	}

	public String fehler() {
		return fehler;
	}

	public boolean laedt() {
		return wunsch != null && geraet.paket == null && fehler == null;
	}

	@Override
	public String status() {
		if (fehler != null) return "Geht nicht: " + fehler;
		if (gewaehlt == null) return letztes == null ? "Licht, Schatten und Wasser wie im Film" : "Aus · zuletzt " + name(letztes);
		return laedt() ? "Wird vorbereitet …" : an() ? "An: " + name(gewaehlt) : "Startet in der Welt";
	}

	@Override
	public void schalte() {
		if (gewaehlt != null) waehle(null);
		else if (letztes != null) waehle(letztes);
		else Minecraft.getInstance().setScreen(bildschirm(Minecraft.getInstance().screen));
	}

	@Override
	public Screen bildschirm(Screen eltern) {
		return new ShaderScreen(eltern, this);
	}

	private static String name(Path p) {
		return p.getFileName().toString().replaceFirst("(?i)\\.zip$", "");
	}

	public VkArten arten() {
		return arten;
	}

	public boolean ohneSchattierung() {
		return ohneSchattierung;
	}

	public void waehle(Path ort) {
		gewaehlt = ort;
		fehler = null;
		wunsch = null;
		geladen = null;
		laeufe++;
		plaene.clear();
		gemeldet = false;
		try {
			if (ort != null) letztes = ort;
			if (letztes != null) Files.writeString(datei, ort != null ? ort.toString() : letztes + "\naus");
		} catch (IOException e) {
			VkGeraet.LOG.warn("[Bambus Vulkan] {}", e.toString());
		}
		if (ort == null) raeume(true);
	}

	public static Path optionen(Path ort) {
		return ort.resolveSibling(ort.getFileName() + ".txt");
	}

	public static Map<String, String> liesOptionen(Path ort) {
		Map<String, String> aus = new HashMap<>();
		if (!Files.isRegularFile(optionen(ort))) return aus;
		Properties p = new Properties();
		try (Reader r = Files.newBufferedReader(optionen(ort), StandardCharsets.UTF_8)) {
			p.load(r);
		} catch (IOException | IllegalArgumentException e) {
			VkGeraet.LOG.warn("[Bambus Vulkan] {}: {}", optionen(ort), e.toString());
		}
		p.forEach((k, v) -> aus.put((String) k, (String) v));
		return aus;
	}

	public static void sichereOptionen(Path ort, Map<String, String> werte) throws IOException {
		Properties p = new Properties();
		p.putAll(werte);
		try (Writer w = Files.newBufferedWriter(optionen(ort), StandardCharsets.UTF_8)) {
			p.store(w, null);
		}
	}

	public static Map<String, String> umgebung() {
		Map<String, String> u = new HashMap<>(Map.of("MC_VERSION", "12111", "MC_GL_VERSION", "460", "MC_GLSL_VERSION", "460", "MC_GL_VENDOR_OTHER", "",
				"MC_GL_RENDERER_OTHER", "", "MC_RENDER_QUALITY", "1.0", "MC_SHADOW_QUALITY", "1.0", "MC_HAND_DEPTH", String.valueOf(VkPaket.HANDTIEFE),
				"MC_OLD_HAND_LIGHT", "", "MC_OLD_LIGHTING", ""));
		String s = System.getProperty("os.name").toLowerCase(Locale.ROOT);
		u.put(s.contains("win") ? "MC_OS_WINDOWS" : s.contains("mac") ? "MC_OS_MAC" : "MC_OS_LINUX", "");
		for (int i = 0; i < ABSCHNITTE.length; i++) u.put("MC_RENDER_STAGE_" + ABSCHNITTE[i], String.valueOf(i));
		return u;
	}

	private static String welt(Level l) {
		return l.dimension() == Level.NETHER ? "world-1" : l.dimension() == Level.END ? "world1" : "world0";
	}

	public void vorWelt() {
		Path ort = gewaehlt;
		Level l = Minecraft.getInstance().level;
		if (ort == null || l == null) return;
		Wunsch neu = new Wunsch(ort, welt(l));
		if (!neu.equals(wunsch)) {
			wunsch = neu;
			fehler = null;
			raeume(false);
			VkPlan da = plaene.get(neu);
			if (da != null) setzeEin(da);
			else lade(neu, ++laeufe);
		}
		if (geladen != null && Objects.equals(geladenFuer, wunsch)) {
			VkPlan p = geladen;
			geladen = null;
			setzeEin(p);
		}
	}

	private void lade(Wunsch w, int lauf) {
		Thread t = new Thread(() -> {
			long start = System.nanoTime();
			try {
				if (!Files.exists(w.ort)) throw new IOException("Shaderpack fehlt: " + w.ort.getFileName());
				Paket p = Paket.lies(w.ort, umgebung(), liesOptionen(w.ort));
				String noetig = p.eigenschaften.get("iris.features.required");
				if (noetig != null && !noetig.isBlank()) throw new IOException("Braucht Technik, die Bambus noch nicht kann: " + noetig);
				VkPlan plan = new VkPlan(p, ordner(p, w.welt), geraet.shader);
				if (plan.vorhanden("gbuffers_terrain") == null && plan.nachher.isEmpty()) throw new IOException("Kein nutzbares Shaderpack");
				plan.bereite();
				VkGeraet.LOG.info("[Bambus Vulkan] {} übersetzt in {} ms", p.name, (System.nanoTime() - start) / 1_000_000);
				if (lauf != laeufe) return;
				plaene.put(w, plan);
				geladen = plan;
				geladenFuer = w;
			} catch (IOException | RuntimeException | LinkageError e) {
				if (lauf == laeufe) scheitere(e);
			}
		}, "Bambus Shaderpack");
		t.setDaemon(true);
		t.start();
	}

	private static String ordner(Paket p, String welt) {
		if (p.hatOrdner(welt)) return welt + "/";
		return p.datei("gbuffers_terrain.fsh") == null && p.datei("final.fsh") == null && p.hatOrdner("world0") ? "world0/" : "";
	}

	private void setzeEin(VkPlan p) {
		try {
			geraet.paket = new VkPaket(geraet, p);
			arten = p.arten;
			ohneSchattierung = !"true".equals(p.eigenschaft("oldLighting"));
			Minecraft.getInstance().levelRenderer.allChanged();
			VkGeraet.LOG.info("[Bambus Vulkan] Shaderpack {} ist an", p.paket.name);
			if (!gemeldet) Hinweise.zeige("stern", "Shaderpack ist an", name(gewaehlt), Farben.NEON);
			gemeldet = true;
		} catch (RuntimeException e) {
			scheitere(e);
		}
	}

	private void raeume(boolean neuBauen) {
		VkPaket alt = geraet.paket;
		geraet.paket = null;
		arten = null;
		ohneSchattierung = false;
		if (alt == null) return;
		alt.schliesse();
		if (neuBauen && Minecraft.getInstance().level != null) Minecraft.getInstance().levelRenderer.allChanged();
	}

	void scheitere(Throwable e) {
		fehler = e.getMessage() == null ? e.toString() : e.getMessage();
		VkGeraet.LOG.error("[Bambus Vulkan] Shaderpack aus: {}", fehler, e);
		Hinweise.zeige("stern", "Shaderpack ist aus", fehler, 0xFFFBBF24);
	}

	private void versuche(BiConsumer<VkPaket, VkShaderwahl> was) {
		VkPaket p = geraet.paket;
		if (p == null) return;
		try {
			was.accept(p, this);
		} catch (RuntimeException e) {
			p.brichAb();
			scheitere(e);
			raeume(true);
		}
	}

	@Override
	public boolean an() {
		return geraet.paket != null;
	}

	public void beginneWelt(VkSzene.Welt welt, Matrix4fc blick, Matrix4fc sicht, SkyRenderState himmel, Vector4f nebel, float teil) {
		versuche((p, w) -> p.beginneWelt(blick, sicht, himmel, nebel, teil, welt));
	}

	public void vorWasser() {
		versuche((p, w) -> p.vorWasser());
	}

	public void horizont() {
		versuche((p, w) -> p.horizont());
	}

	public boolean beendeWelt() {
		boolean[] fertig = new boolean[1];
		versuche((p, w) -> fertig[0] = p.beendeWelt());
		return fertig[0];
	}

	public boolean aus(String was) {
		VkPaket p = geraet.paket;
		return p != null && p.plan.aus(was);
	}

	public void dreheBahn(PoseStack lage) {
		VkPaket p = geraet.paket;
		if (p != null) p.werte().dreheBahn(lage);
	}
}
