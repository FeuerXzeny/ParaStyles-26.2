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
		if (key.equals(Cats.EGAPS) || key.equals(Cats.INF_CRYSTALS)) return new ArrayList<>(out); // nicht das Gapple-/Crystal-Bild bemalen, das manche Packs mitbenutzen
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
					long h = java.util.Arrays.hashCode(Files.readAllBytes(p)) & 0xFFFFFFFFL;
					Path ex = p.resolveSibling(name + ".extra"); // weitere Bilder desselben Styles
					if (Files.exists(ex)) {
						st.paintedExtra = new ArrayList<>();
						for (String line : Files.readAllLines(ex, StandardCharsets.UTF_8)) {
							String[] a = line.split("\t", 2);
							if (a.length != 2) continue;
							Path xf = p.resolveSibling(name + ".x" + a[0] + ".png");
							if (!Files.exists(xf)) continue;
							st.paintedExtra.add(new String[]{a[1], xf.toString()});
							h = (h * 31 + java.util.Arrays.hashCode(Files.readAllBytes(xf))) & 0xFFFFFFFFL;
						}
					}
					st.hash = h;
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
			case CRYSTAL: return path.contains("entity/") ? "CRYSTAL" : "ITEM";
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
			Files.deleteIfExists(p.resolveSibling(n + ".extra"));
			if (st.paintedExtra != null) for (String[] e : st.paintedExtra) Files.deleteIfExists(Path.of(e[1]));
			return ok;
		} catch (IOException e) {
			return false;
		}
	}

	/** Bild einer Datei lesen (null bei Fehler). */
	public static BufferedImage read(String file) {
		try {
			return ImageIO.read(Path.of(file).toFile());
		} catch (IOException e) {
			return null;
		}
	}

	public static BufferedImage image(PackScanner.Style st) {
		try {
			return st.paintedFile == null ? null : ImageIO.read(Path.of(st.paintedFile).toFile());
		} catch (IOException e) {
			return null;
		}
	}

	/** Mehrere Bilder in EINEM Style (erstes = Hauptbild): z. B. alle Stufen einer Abbau-Animation. */
	public static String save(String key, String label, List<String> paths, List<BufferedImage> imgs, boolean sym) throws IOException {
		String name = save(key, label, paths.get(0), imgs.get(0), sym);
		if (paths.size() > 1) {
			Path d = dir.resolve(folder(key));
			StringBuilder sb = new StringBuilder();
			for (int i = 1; i < paths.size(); i++) {
				ImageIO.write(imgs.get(i), "png", d.resolve(name + ".x" + i + ".png").toFile());
				sb.append(i).append('\t').append(paths.get(i)).append('\n');
			}
			Files.writeString(d.resolve(name + ".extra"), sb.toString(), StandardCharsets.UTF_8);
		}
		return name;
	}

	/** Gleiche Prüfsumme wie in forKey (Hauptbild, dann weitere Bilder). */
	public static long hash(List<byte[]> images) {
		long h = java.util.Arrays.hashCode(images.get(0)) & 0xFFFFFFFFL;
		for (int i = 1; i < images.size(); i++) h = (h * 31 + java.util.Arrays.hashCode(images.get(i))) & 0xFFFFFFFFL;
		return h;
	}

	/** Ist das ein lesbares PNG in erlaubter Größe? Die Größe wird geprüft, bevor das Bild entpackt wird. */
	public static boolean validPng(byte[] b) {
		var it = ImageIO.getImageReadersByFormatName("png");
		if (!it.hasNext()) return false;
		var r = it.next();
		try (var in = ImageIO.createImageInputStream(new java.io.ByteArrayInputStream(b))) {
			if (!r.getOriginatingProvider().canDecodeInput(in)) return false;
			r.setInput(in);
			int w = r.getWidth(0), h = r.getHeight(0);
			return w > 0 && h > 0 && w <= MAX && h <= MAX && r.read(0) != null;
		} catch (IOException | RuntimeException e) {
			return false;
		} finally {
			r.dispose();
		}
	}

	/** Gemalten Style aus einem Preset-Code speichern (Bilder unverändert, damit die Prüfsumme gleich bleibt). */
	public static void importRaw(String key, String label, List<String> paths, List<byte[]> images, boolean sym) throws IOException {
		Path d = dir.resolve(folder(key));
		Files.createDirectories(d);
		String base = label.replaceAll("[^A-Za-z0-9ÄÖÜäöüß _-]", "").trim();
		if (base.length() > 40) base = base.substring(0, 40).trim();
		if (base.isEmpty()) base = "Geteilt";
		String name = base;
		for (int n = 2; Files.exists(d.resolve(name + ".png")); n++) name = base + " (" + n + ")";
		StringBuilder sb = new StringBuilder();
		for (int i = 1; i < paths.size(); i++) {
			Files.write(d.resolve(name + ".x" + i + ".png"), images.get(i));
			sb.append(i).append('\t').append(paths.get(i)).append('\n');
		}
		if (sb.length() > 0) Files.writeString(d.resolve(name + ".extra"), sb.toString(), StandardCharsets.UTF_8);
		Files.writeString(d.resolve(name + ".path"), paths.get(0), StandardCharsets.UTF_8);
		if (sym && HandFix.eligible(paths.get(0))) Files.writeString(d.resolve(name + ".sym"), "1", StandardCharsets.UTF_8);
		Files.write(d.resolve(name + ".png"), images.get(0));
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
