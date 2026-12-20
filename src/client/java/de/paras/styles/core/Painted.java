package de.paras.styles.core;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Selbst gemalte Texturen (Item Painter).
 * Gespeichert unter config/paras_styles_painted/&lt;kategorie&gt;/&lt;name&gt;.png, daneben &lt;name&gt;.path mit dem
 * Texturpfad im Pack (z. B. assets/minecraft/textures/item/totem_of_undying.png).
 * In Para Styles erscheinen sie als eigene Kachel ("Eigene: Mein Totem 1").
 */
public final class Painted {
	public static final String PREFIX = "Eigene: ";
	/** Größer als das lässt sich auf der Leinwand nicht sinnvoll malen. */
	public static final int MAX = 512;

	/** Ordner wird beim Start von StyleStore gesetzt. */
	public static Path dir;

	private Painted() {}

	/** Kategorie-ID -> sicherer Ordnername ("x:block/diamond_ore" -> "x_block_diamond_ore"). */
	private static String folder(String key) { return key.replaceAll("[^A-Za-z0-9_-]", "_"); }

	/** Mögliche Bilder einer Kategorie (nur PNGs); welche malbar sind, entscheidet die Größe beim Laden. */
	public static List<String> textures(String key, List<PackScanner.Style> styles) {
		Set<String> out = new LinkedHashSet<>();
		Cats.Cat c = Cats.byId(key);
		if (c != null) {
			if (c.kind() == Cats.Kind.SOUND || c.kind() == Cats.Kind.SKY || c.kind() == Cats.Kind.GLINT) return new ArrayList<>();
			for (String f : c.files()) if (f.endsWith(".png")) out.add(f.startsWith("assets/") ? f : PackScanner.MC + f);
		}
		if (key.startsWith("x:")) out.add(PackScanner.MC + "textures/" + key.substring(2) + ".png");
		for (PackScanner.Style st : styles) {
			if (st.builtin) continue;
			for (String f : st.files) if (f.endsWith(".png") && f.contains("/textures/")) out.add(f);
		}
		return new ArrayList<>(out);
	}

	/** Gemalte Styles einer Kategorie. */
	public static List<PackScanner.Style> forKey(String key) {
		List<PackScanner.Style> l = new ArrayList<>();
		if (dir == null) return l;
		Path d = dir.resolve(folder(key));
		if (!Files.isDirectory(d)) return l;
		try (Stream<Path> s = Files.list(d)) {
			s.filter(p -> p.getFileName().toString().endsWith(".png")).sorted().forEach(p -> {
				try {
					String name = p.getFileName().toString();
					name = name.substring(0, name.length() - 4);
					Path side = p.resolveSibling(name + ".path");
					if (!Files.exists(side)) return;
					PackScanner.Style st = new PackScanner.Style();
					st.key = key;
					st.pack = PREFIX + name;
					st.kind = kindFor(key, Files.readString(side, StandardCharsets.UTF_8).trim());
					st.preview = Files.readString(side, StandardCharsets.UTF_8).trim();
					st.builtin = true;
					st.paintedFile = p.toString();
					st.sym = Files.exists(p.resolveSibling(name + ".sym")) && HandFix.eligible(st.preview);
					if (st.sym) st.model = true; // Kachel zeigt das "3D"-Zeichen
					st.hash = java.util.Arrays.hashCode(Files.readAllBytes(p)) & 0xFFFFFFFFL;
					l.add(st);
				} catch (IOException ignored) {
				}
			});
		} catch (IOException ignored) {
		}
		return l;
	}

	/** Damit die Kachel-Vorschau passt (3D-Crystal, Inventar-Bild, Block ...). */
	private static String kindFor(String key, String path) {
		Cats.Cat c = Cats.byId(key);
		if (c != null) switch (c.kind()) {
			case CRYSTAL: return path.contains("end_crystal") ? "CRYSTAL" : "ITEM";
			case GUI: return "GUI";
			case HUD: return "HUD";
			case BLOCK: return "BLOCK";
			case SHIELD: return path.contains("entity/shield") ? "SHIELD" : "ITEM";
			default: break;
		}
		return path.contains("/textures/block/") ? "BLOCK" : "ITEM";
	}

	/** Loescht einen selbst gemalten Style (Bild + Zusatzdateien). */
	public static boolean delete(PackScanner.Style st) {
		if (st == null || st.paintedFile == null) return false;
		try {
			Path p = Path.of(st.paintedFile);
			String n = p.getFileName().toString();
			n = n.substring(0, n.length() - 4);
			boolean ok = Files.deleteIfExists(p);
			Files.deleteIfExists(p.resolveSibling(n + ".path"));
			Files.deleteIfExists(p.resolveSibling(n + ".sym"));
			return ok;
		} catch (IOException e) {
			return false;
		}
	}

	public static BufferedImage image(PackScanner.Style st) {
		try {
			return st.paintedFile == null ? null : ImageIO.read(Path.of(st.paintedFile).toFile());
		} catch (IOException e) {
			return null;
		}
	}

	/** Speichert eine gemalte Textur als "Mein &lt;label&gt; N" und gibt den Namen zurück. */
	public static String save(String key, String label, String texPath, BufferedImage img) throws IOException {
		return save(key, label, texPath, img, false);
	}

	/** sym = "3D anwenden": beide Haende gleich (siehe HandFix). */
	public static String save(String key, String label, String texPath, BufferedImage img, boolean sym) throws IOException {
		Path d = dir.resolve(folder(key));
		Files.createDirectories(d);
		String l = label.replaceAll("[^A-Za-z0-9ÄÖÜäöüß _-]", "").trim();
		if (l.endsWith("s") && l.length() > 4) l = l.substring(0, l.length() - 1); // "Totems" -> "Totem"
		String base = "Mein " + l;
		if (base.equals("Mein")) base = "Mein Item";
		int n = 1;
		while (Files.exists(d.resolve(base + " " + n + ".png"))) n++;
		String name = base + " " + n;
		ImageIO.write(img, "png", d.resolve(name + ".png").toFile());
		Files.writeString(d.resolve(name + ".path"), texPath, StandardCharsets.UTF_8);
		if (sym && HandFix.eligible(texPath)) Files.writeString(d.resolve(name + ".sym"), "1", StandardCharsets.UTF_8);
		return name;
	}
}
