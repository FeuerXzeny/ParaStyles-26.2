package de.paras.styles.core;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * "3D anwenden" im Painter: In der linken Hand wird ein Item von Minecraft gespiegelt dargestellt
 * (bei einem Totem mit Weihnachtsmuetze zeigt der Zipfel dann in die andere Richtung).
 * Hier bekommt das Item deshalb ein eigenes Modell: Fuer die linke Hand (Ego + Dritte Person) wird ein
 * waagerecht gespiegeltes Bild benutzt, ueberall sonst (Inventar, Boden, Rahmen, rechte Hand) das normale.
 * Ergebnis: Das Item sieht in beiden Haenden gleich aus.
 */
public final class HandFix {
	private HandFix() {}

	private static final Pattern ITEM = Pattern.compile("^assets/minecraft/textures/item/([a-z0-9_]+)\\.png$");
	/** Items mit Sonderverhalten (mehrere Zustaende, Farb-Ebenen, eigene Modelle): hier NICHT anbieten. */
	private static final String[] NO = {"bow", "shield", "trident", "rod", "elytra", "spyglass", "brush", "compass", "clock",
			"on_a_stick", "pulling", "cast", "horn", "banner", "bundle", "map", "potion", "overlay", "leather_", "spawn_egg",
			"firework", "tipped_arrow", "head", "skull", "armor_trim", "smithing", "template", "music_disc", "decorated_pot",
			"_helmet", "_chestplate", "_leggings", "_boots", "_horse_armor", "saddle", "boat", "raft", "minecart", "bed",
			"_sign", "_door", "_spear", "_empty", "_charged", "_broken", "_blocking", "_open", "_closed", "_lit", "_off", "_on"};

	/** Name des Items, wenn der Texturpfad ein einfaches, in der Hand gehaltenes Item ist - sonst null. */
	public static String itemName(String texPath) {
		if (texPath == null) return null;
		Matcher m = ITEM.matcher(texPath);
		if (!m.matches()) return null;
		String n = m.group(1);
		if (n.endsWith("_para_left")) return null;
		for (String bad : NO) if (n.contains(bad)) return null;
		return n;
	}

	public static boolean eligible(String texPath) { return itemName(texPath) != null; }

	private static String parent(String n) {
		if (n.equals("mace")) return "minecraft:item/handheld_mace";
		if (n.equals("stick") || n.endsWith("_sword") || n.endsWith("_pickaxe") || n.endsWith("_axe")
				|| n.endsWith("_shovel") || n.endsWith("_hoe")) return "minecraft:item/handheld";
		return "minecraft:item/generated";
	}

	/** Dateien fuer das Pack (Pfad -> Inhalt). Leer, wenn das Item nicht geeignet ist. */
	public static Map<String, byte[]> files(String texPath, BufferedImage img) throws IOException {
		Map<String, byte[]> m = new LinkedHashMap<>();
		String n = itemName(texPath);
		if (n == null || img == null) return m;
		String mc = PackScanner.MC;
		String left = n + "_para_left";

		BufferedImage flipped = new BufferedImage(img.getWidth(), img.getHeight(), BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < img.getHeight(); y++)
			for (int x = 0; x < img.getWidth(); x++) flipped.setRGB(img.getWidth() - 1 - x, y, img.getRGB(x, y));
		m.put(mc + "textures/item/" + left + ".png", Builtins.png(flipped));

		String p = parent(n);
		m.put(mc + "models/item/" + n + ".json", model(p, n));
		m.put(mc + "models/item/" + left + ".json", model(p, left));
		String sel = "{\"model\":{\"type\":\"minecraft:select\",\"property\":\"minecraft:display_context\","
				+ "\"cases\":[{\"when\":[\"firstperson_lefthand\",\"thirdperson_lefthand\"],"
				+ "\"model\":{\"type\":\"minecraft:model\",\"model\":\"minecraft:item/" + left + "\"}}],"
				+ "\"fallback\":{\"type\":\"minecraft:model\",\"model\":\"minecraft:item/" + n + "\"}}}";
		m.put(mc + "items/" + n + ".json", sel.getBytes(StandardCharsets.UTF_8));
		return m;
	}

	private static byte[] model(String parent, String tex) {
		return ("{\"parent\":\"" + parent + "\",\"textures\":{\"layer0\":\"minecraft:item/" + tex + "\"}}").getBytes(StandardCharsets.UTF_8);
	}
}
