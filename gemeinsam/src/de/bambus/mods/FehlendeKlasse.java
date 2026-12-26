package de.bambus.mods;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Manche Mod verschweigt, dass sie eine Bibliothek braucht: Fabric startet sie dann, und sie stürzt ab, weil eine
 * Klasse fehlt. Hier steht, welche das war und wo sie herkommen könnte. Ob ein Fund stimmt, zeigt immer die .jar.
 */
public final class FehlendeKlasse {

	private FehlendeKlasse() {}

	private static final Pattern FEHLT = Pattern.compile("(?:NoClassDefFoundError|ClassNotFoundException): ([\\w$]+(?:[./][\\w$]+)+)");

	/** Klassen, die aus keiner Bibliothek kommen: Fehlen sie, ist die Mod für ein anderes Minecraft gebaut. */
	private static final String[] KEINE_BIBLIOTHEK = {"net.minecraft.", "com.mojang.", "net.fabricmc.", "net.neoforged.",
			"net.minecraftforge.", "org.spongepowered.", "java.", "javax.", "de.bambus."};

	/** Anfang des Klassennamens → Projekt bei Modrinth, für verbreitete Bibliotheken. */
	private static final String[][] BEKANNT = {
			{"me.shedaniel.clothconfig2.", "cloth-config"}, {"me.shedaniel.autoconfig.", "cloth-config"},
			{"dev.isxander.yacl", "yacl"}, {"com.terraformersmc.modmenu.", "modmenu"}, {"dev.architectury.", "architectury-api"},
			{"software.bernie.geckolib.", "geckolib"}, {"io.wispforest.owo.", "owo-lib"}, {"fuzs.puzzleslib.", "puzzles-lib"},
			{"fuzs.forgeconfigapiport.", "forge-config-api-port"}, {"net.blay09.mods.balm.", "balm"}, {"eu.midnightdust.", "midnightlib"},
			{"com.teamresourceful.resourcefullib.", "resourceful-lib"}, {"com.teamresourceful.resourcefulconfig.", "resourceful-config"},
			{"dev.emi.trinkets.", "trinkets"}, {"org.ladysnake.cca.", "cardinal-components-api"}, {"net.kyori.adventure.", "adventure-platform-mod"},
			{"me.lucko.fabric.api.permissions.", "fabric-permissions-api"}, {"fi.dy.masa.malilib.", "malilib"},
			{"kotlin.", "fabric-language-kotlin"}, {"kotlinx.", "fabric-language-kotlin"},
			{"net.caffeinemc.mods.sodium.", "sodium"}, {"net.irisshaders.iris.", "iris"},
			{"com.supermartijn642.core.", "supermartijn642s-core-lib"}, {"com.supermartijn642.configlib.", "supermartijn642s-config-lib"},
			{"team.creative.creativecore.", "creativecore"},
	};

	/** Die Klasse (mit Punkten), die in diesem Absturzbericht fehlt – null, wenn es daran nicht lag. */
	public static String aus(String bericht) {
		Matcher m = FEHLT.matcher(bericht);
		if (!m.find()) return null;
		String klasse = m.group(1).replace('/', '.');
		for (String anfang : KEINE_BIBLIOTHEK) if (klasse.startsWith(anfang)) return null;
		return klasse;
	}

	/** Modrinth-Projekte, die diese Klasse vermutlich mitbringen. */
	public static List<String> projekte(String klasse) {
		List<String> l = new ArrayList<>();
		for (String[] b : BEKANNT) if (klasse.startsWith(b[0]) && !l.contains(b[1])) l.add(b[1]);
		return l;
	}

	/** Steckt die Klasse in dieser .jar oder in einer darin eingebetteten? */
	public static boolean stecktIn(byte[] jar, String klasse) {
		try {
			return stecktIn(jar, klasse.replace('.', '/') + ".class", 0);
		} catch (IOException e) {
			return false;
		}
	}

	private static boolean stecktIn(byte[] jar, String eintrag, int tiefe) throws IOException {
		try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(jar))) {
			for (ZipEntry e; (e = zip.getNextEntry()) != null; ) {
				if (e.getName().equals(eintrag)) return true;
				if (tiefe < 3 && e.getName().startsWith("META-INF/jars/") && e.getName().endsWith(".jar")
						&& stecktIn(lies(zip), eintrag, tiefe + 1)) return true;
			}
		}
		return false;
	}

	private static byte[] lies(InputStream in) throws IOException {
		ByteArrayOutputStream aus = new ByteArrayOutputStream();
		byte[] puffer = new byte[16384];
		for (int n; (n = in.read(puffer)) > 0; ) aus.write(puffer, 0, n);
		return aus.toByteArray();
	}
}
