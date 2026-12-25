package de.paras.styles.core;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Eigene Styles von Para Styles (kein Texture Pack nötig): farbige Glints, eigene Sonnen,
 * Monde und End-Himmel sowie die Sound-Listen. Alles wird hier im Code erzeugt.
 */
public final class Builtins {
	private Builtins() {}

	public static final String PREFIX = "Paras: ";
	private static final String MC = PackScanner.MC + "textures/";

	// ------------------------------------------------------------ Sounds

	public record Snd(String name, String event, float pitch) {}

	/** Ausgedachte Sound-Liste - gilt für jeden Sound-Reiter. Events sind Minecraft-Sounds. */
	public static final List<Snd> SOUNDS = List.of(
			new Snd("Amboss", "block.anvil.land", 1.0f),
			new Snd("Amboss hoch", "block.anvil.land", 1.7f),
			new Snd("Glas klirrt", "block.glass.break", 1.0f),
			new Snd("Glocke", "block.bell.use", 1.0f),
			new Snd("Pling", "block.note_block.pling", 1.4f),
			new Snd("Glockenspiel", "block.note_block.bell", 1.2f),
			new Snd("Bass-Trommel", "block.note_block.basedrum", 1.0f),
			new Snd("Hi-Hat", "block.note_block.hat", 1.0f),
			new Snd("XP-Ding", "entity.experience_orb.pickup", 1.0f),
			new Snd("Level Up", "entity.player.levelup", 1.3f),
			new Snd("Amethyst", "block.amethyst_block.chime", 1.0f),
			new Snd("Kiste zu", "block.chest.close", 1.2f),
			new Snd("Beacon", "block.beacon.activate", 1.6f),
			new Snd("Pfeil-Treffer", "entity.arrow.hit_player", 1.0f),
			new Snd("Mace-Smash", "item.mace.smash_ground_heavy", 1.0f),
			new Snd("Feuerwerk", "entity.firework_rocket.blast", 1.0f),
			new Snd("Explosion", "entity.generic.explode", 1.4f),
			new Snd("Holztür-Hau", "entity.zombie.attack_wooden_door", 1.0f),
			new Snd("Enderman", "entity.enderman.teleport", 1.0f),
			new Snd("Schleim", "entity.slime.squish", 1.0f),
			new Snd("Ziegen-Schrei", "entity.goat.screaming.ambient", 1.0f),
			new Snd("Villager \"Hmm\"", "entity.villager.ambient", 1.0f),
			new Snd("Miau", "entity.cat.ambient", 1.0f),
			new Snd("Huhn-Plopp", "entity.chicken.egg", 1.0f),
			new Snd("Fuchs-Kreischen", "entity.fox.screech", 1.0f),
			new Snd("Quietschen", "entity.bat.hurt", 1.6f),
			new Snd("Ghast", "entity.ghast.shoot", 1.0f),
			new Snd("Totem", "item.totem.use", 1.4f)
	);

	// ------------------------------------------------------------ Glint-Farben

	private record Glint(String name, int rgb, boolean rainbow) {}

	private static final List<Glint> GLINTS = List.of(
			new Glint("Rot", 0xFF2A2A, false), new Glint("Blau", 0x2A6BFF, false), new Glint("Grün", 0x2AFF5A, false),
			new Glint("Gold", 0xFFB82A, false), new Glint("Pink", 0xFF4FD0, false), new Glint("Türkis", 0x2AFFE8, false),
			new Glint("Weiß", 0xE8E8FF, false), new Glint("Dunkel-Lila", 0x6A1AFF, false), new Glint("Regenbogen", 0, true));

	// ------------------------------------------------------------ Himmel

	/** Komplette Himmel: Name, Sonne, Mond, End-Himmel (null = nicht ändern), Wolken weg? */
	private record Sky(String name, String sun, String moon, String end, boolean noClouds) {}

	private static final List<Sky> SKIES = List.of(
			new Sky("Klassik Pixel", "Pixel-Sonne", "Glatter Mond", null, false),
			new Sky("Klarer Himmel", "Pixel-Sonne", "Glatter Mond", "Sternenhimmel", true),
			new Sky("Blutnacht", "Rote Sonne", "Blutmond", "Lila Nebel", false),
			new Sky("Eisnacht", "Blaue Sonne", "Glatter Mond", "Sternenhimmel", false));

	private static Sky sky(String name) {
		for (Sky k : SKIES) if (k.name().equals(name)) return k;
		return SKIES.get(0);
	}

	/** Eigene Styles für einen Reiter (leer, wenn es keine gibt). */
	public static List<PackScanner.Style> forKey(String key) {
		List<PackScanner.Style> l = new ArrayList<>();
		if (key.startsWith("snd:")) {
			for (Snd s : SOUNDS) {
				PackScanner.Style st = style(key, s.name(), "SOUND", null);
				st.sound = s.event();
				st.pitch = s.pitch();
				l.add(st);
			}
		} else if (key.equals("glint")) {
			for (Glint g : GLINTS) l.add(style(key, g.name(), "GLINT", MC + "misc/enchanted_glint_item.png"));
		} else if (key.equals("sky")) {
			for (Sky k : SKIES) l.add(style(key, k.name(), "SKY", MC + "environment/celestial/sun.png"));
		}
		l.addAll(Painted.forKey(key)); // selbst gemalte Items
		return l;
	}

	private static PackScanner.Style style(String key, String name, String kind, String preview) {
		PackScanner.Style st = new PackScanner.Style();
		st.key = key;
		st.pack = PREFIX + name;
		st.kind = kind;
		st.preview = preview;
		st.builtin = true;
		st.hash = (key + "/" + name).hashCode() & 0xFFFFFFFFL;
		return st;
	}

	private static String nameOf(PackScanner.Style st) { return st.pack.substring(PREFIX.length()); }

	/** Vorschaubild eines eigenen Styles (bei Skies: das Sonnenbild; Rest über images()). */
	public static BufferedImage image(PackScanner.Style st) {
		if (st.paintedFile != null) return Painted.image(st);
		if (st.key.equals("glint")) return glint(nameOf(st), 64);
		Map<String, BufferedImage> m = images(st);
		return m.isEmpty() ? null : m.values().iterator().next();
	}

	/** Alle Bilder eines eigenen Skies (Pfad -> Bild) - für Vorschau und Anwenden. */
	public static Map<String, BufferedImage> images(PackScanner.Style st) {
		Map<String, BufferedImage> m = new LinkedHashMap<>();
		if (st.paintedFile != null) {
			BufferedImage img = Painted.image(st);
			if (img != null) m.put(st.preview, img);
			if (st.paintedExtra != null) for (String[] e : st.paintedExtra) {
				BufferedImage x = Painted.read(e[1]);
				if (x != null) m.put(e[0], x);
			}
			return m;
		}
		if (!st.key.equals("sky")) return m;
		Sky k = sky(nameOf(st));
		BufferedImage sun = sun(k.sun());
		m.put(MC + "environment/celestial/sun.png", sun);
		m.put(MC + "environment/sun.png", sun);
		String[] phases = {"full_moon", "waning_gibbous", "third_quarter", "waning_crescent", "new_moon", "waxing_crescent", "first_quarter", "waxing_gibbous"};
		BufferedImage sheet = new BufferedImage(128, 64, BufferedImage.TYPE_INT_ARGB);
		for (int i = 0; i < 8; i++) {
			BufferedImage ph = moon(k.moon(), i);
			m.put(MC + "environment/celestial/moon/" + phases[i] + ".png", ph);
			for (int y = 0; y < 32; y++) for (int x = 0; x < 32; x++) sheet.setRGB((i % 4) * 32 + x, (i / 4) * 32 + y, ph.getRGB(x, y));
		}
		m.put(MC + "environment/moon_phases.png", sheet); // ältere Versionen
		if (k.end() != null) m.put(MC + "environment/end_sky.png", endSky(k.end()));
		if (k.noClouds()) m.put(MC + "environment/clouds.png", new BufferedImage(256, 256, BufferedImage.TYPE_INT_ARGB));
		return m;
	}

	/** Dateien, die beim Anwenden ins ParasStyles-Pack geschrieben werden (Pfad -> PNG). */
	public static Map<String, byte[]> files(PackScanner.Style st) throws IOException {
		Map<String, byte[]> m = new LinkedHashMap<>();
		if (st.key.equals("glint")) {
			byte[] g = png(glint(nameOf(st), 64));
			// alle bekannten Dateinamen (je nach Minecraft-Version)
			m.put(MC + "misc/enchanted_glint_armor.png", g);
			m.put(MC + "misc/enchanted_glint_item.png", g);
			m.put(MC + "misc/enchanted_item_glint.png", g);
			return m;
		}
		for (Map.Entry<String, BufferedImage> e : images(st).entrySet()) m.put(e.getKey(), png(e.getValue()));
		if (st.paintedFile != null && st.sym) m.putAll(HandFix.files(st.preview, Painted.image(st)));
		return m;
	}

	public static byte[] png(BufferedImage img) throws IOException {
		ByteArrayOutputStream bos = new ByteArrayOutputStream();
		ImageIO.write(img, "png", bos);
		return bos.toByteArray();
	}

	/** Vanilla-Datei aus dem Minecraft-Spiel lesen (z. B. Feuer), null wenn nicht da. */
	public static byte[] vanilla(String path) {
		if (path.endsWith(Cats.EGAP_PNG)) path = PackScanner.MC + Cats.GAPPLE_PNG; // Minecraft nimmt für den E-Gap das Gapple-Bild
		for (ClassLoader cl : new ClassLoader[]{Builtins.class.getClassLoader(), Thread.currentThread().getContextClassLoader()}) {
			if (cl == null) continue;
			try (InputStream in = cl.getResourceAsStream(path)) {
				if (in != null) return in.readAllBytes();
			} catch (IOException ignored) {
			}
		}
		return null;
	}

	// ------------------------------------------------------------ Bilder erzeugen

	/** Kachelbares Streifen-Muster in einer Farbe (Glint wird im Spiel aufaddiert -> dunkel = durchsichtig). */
	static BufferedImage glint(String name, int n) {
		Glint g = GLINTS.get(0);
		for (Glint x : GLINTS) if (x.name().equals(name)) g = x;
		BufferedImage img = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) {
			double a = 2 * Math.PI / n;
			// zwei Lagen schräger Streifen, leicht gewellt (kachelbar)
			double s1 = Math.pow(0.5 + 0.5 * Math.sin((x * 2 + y) * a + 0.8 * Math.sin(y * a * 2)), 6);
			double s2 = Math.pow(0.5 + 0.5 * Math.sin((x - y * 2) * a * 2 + 1.1 + 0.6 * Math.sin(x * a)), 9);
			double v = Math.min(1, 0.12 + s1 * 0.85 + s2 * 0.6);
			int rgb = g.rainbow() ? hsv(((x + y) % n) / (float) n) : g.rgb();
			int r = (int) (((rgb >> 16) & 255) * v), gg = (int) (((rgb >> 8) & 255) * v), b = (int) ((rgb & 255) * v);
			img.setRGB(x, y, 0xFF000000 | (r << 16) | (gg << 8) | b);
		}
		return img;
	}

	static BufferedImage sun(String name) {
		int core = name.startsWith("Rot") ? 0xFF5A3C : name.startsWith("Blau") ? 0x7FD4FF : 0xFFE27A;
		int glow = name.startsWith("Rot") ? 0xB0201A : name.startsWith("Blau") ? 0x2A6BFF : 0xFF9A2A;
		BufferedImage img = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < 32; y++) for (int x = 0; x < 32; x++) {
			double d = Math.hypot(x - 15.5, y - 15.5);
			int c;
			if (d < 7.5) c = core;
			else if (d < 9.5) c = mix(core, glow, (d - 7.5) / 2);
			else if (d < 15) c = mix(glow, 0, (d - 9.5) / 5.5);
			else c = 0;
			img.setRGB(x, y, 0xFF000000 | c); // schwarz = unsichtbar am Himmel
		}
		return img;
	}

	/** Runder Mond mit Kratern, Phase 0 = voll ... 4 = neu. */
	static BufferedImage moon(String name, int phase) {
		boolean blood = name.startsWith("Blut");
		int base = blood ? 0xD8463A : 0xE6E9F0, dark = blood ? 0x7A1E18 : 0x9AA2B2;
		BufferedImage img = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
		Random rnd = new Random(42);
		int[][] craters = new int[6][3];
		for (int[] cr : craters) { cr[0] = 10 + rnd.nextInt(13); cr[1] = 10 + rnd.nextInt(13); cr[2] = 1 + rnd.nextInt(3); }
		double lit = phase <= 4 ? 1 - phase / 4.0 : (phase - 4) / 4.0; // Anteil beleuchtet
		boolean fromRight = phase <= 4;
		for (int y = 0; y < 32; y++) for (int x = 0; x < 32; x++) {
			double dx = x - 15.5, dy = y - 15.5;
			if (dx * dx + dy * dy > 10 * 10) { img.setRGB(x, y, 0xFF000000); continue; }
			int c = base;
			for (int[] cr : craters) if (Math.hypot(x - cr[0], y - cr[1]) <= cr[2]) c = dark;
			double edge = Math.sqrt(Math.max(0, 100 - dy * dy));
			double t = (dx + edge) / (2 * edge + 1e-9); // 0 links .. 1 rechts
			boolean lightHere = fromRight ? t > 1 - lit : t < lit;
			img.setRGB(x, y, 0xFF000000 | (lightHere ? c : mix(c, 0, 0.88)));
		}
		return img;
	}

	static BufferedImage endSky(String name) {
		boolean nebula = name.startsWith("Lila");
		BufferedImage img = new BufferedImage(128, 128, BufferedImage.TYPE_INT_ARGB);
		Random rnd = new Random(7);
		for (int y = 0; y < 128; y++) for (int x = 0; x < 128; x++) {
			int c;
			if (nebula) {
				double v = 0.5 + 0.25 * Math.sin(x * 0.098) * Math.cos(y * 0.073) + 0.25 * Math.sin((x + y) * 0.049);
				c = mix(0x12052A, 0x8A2BE2, Math.max(0, Math.min(1, v)) * 0.8);
			} else {
				c = 0x050818;
			}
			img.setRGB(x, y, 0xFF000000 | c);
		}
		for (int i = 0; i < 90; i++) {
			int x = rnd.nextInt(128), y = rnd.nextInt(128);
			int s = rnd.nextInt(10) == 0 ? 0xFFFFFF : 0xAFC4FF;
			img.setRGB(x, y, 0xFF000000 | s);
		}
		return img;
	}

	private static int mix(int a, int b, double f) {
		f = Math.max(0, Math.min(1, f));
		int r = (int) (((a >> 16) & 255) * (1 - f) + ((b >> 16) & 255) * f);
		int g = (int) (((a >> 8) & 255) * (1 - f) + ((b >> 8) & 255) * f);
		int bl = (int) ((a & 255) * (1 - f) + (b & 255) * f);
		return (r << 16) | (g << 8) | bl;
	}

	private static int hsv(float h) {
		int i = (int) (h * 6) % 6;
		float f = h * 6 - (int) (h * 6), q = 1 - f, t = f;
		float r, g, b;
		switch (i) {
			case 0 -> { r = 1; g = t; b = 0; }
			case 1 -> { r = q; g = 1; b = 0; }
			case 2 -> { r = 0; g = 1; b = t; }
			case 3 -> { r = 0; g = q; b = 1; }
			case 4 -> { r = t; g = 0; b = 1; }
			default -> { r = 1; g = 0; b = q; }
		}
		return ((int) (r * 255) << 16) | ((int) (g * 255) << 8) | (int) (b * 255);
	}
}
