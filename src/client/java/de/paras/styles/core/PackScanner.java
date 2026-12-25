package de.paras.styles.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.CRC32;

/**
 * Liest alle Texture Packs im resourcepacks-Ordner und sortiert die gefundenen Texturen
 * in die Reiter: Haupt-Items (Crystals, Perlen, ...) und Extras (alle anderen Block-/Item-Texturen).
 */
public final class PackScanner {
	private PackScanner() {}

	public static final String MC = "assets/minecraft/";

	/** Ein Style = was ein Pack für einen Reiter mitbringt. */
	public static final class Style {
		/** Reiter: Kategorie-ID (z. B. "crystals") oder "x:block/diamond_ore" für Extras. */
		public String key;
		public String pack;
		/** Pfade im Pack (ab Pack-Wurzel), die beim Anwenden kopiert werden. */
		public List<String> files = new ArrayList<>();
		/** Haupt-Textur für die Vorschau. */
		public String preview;
		public String kind;
		public boolean model;
		public long hash;
		/** Von Para Styles selbst erzeugt (kein Pack nötig). */
		public boolean builtin;
		/** Enthält eine komplette Skybox (braucht Nuit). */
		public boolean skybox;
		/** Nur bei Sounds: Minecraft-Sound-Event und Tonhöhe. */
		public String sound;
		public float pitch = 1f;
		/** Nur bei selbst gemalten Items (Item Painter): Datei auf der Festplatte. Wird nicht im Scan-Cache gespeichert. */
		public transient String paintedFile;
		/** Nur bei gemalten Items: "3D anwenden" - links gespiegeltes Modell, damit beide Haende gleich aussehen. */
		public transient boolean sym;
		/** Nur bei gemalten Styles mit mehreren Bildern (z. B. Abbau-Animation): weitere {Texturpfad, Datei}. */
		public transient java.util.List<String[]> paintedExtra;

		public String id() { return pack + "|" + Long.toHexString(hash); }
	}

	public interface Progress { void step(String packName, int done, int total); }

	private static final Pattern REF = Pattern.compile("\"(?:model|parent)\"\\s*:\\s*\"([^\"]+)\"");
	private static final Pattern TEX_BLOCK = Pattern.compile("\"textures\"\\s*:\\s*\\{([^}]*)\\}");
	private static final Pattern TEX_VAL = Pattern.compile("\"[^\"]+\"\\s*:\\s*\"([^\"]+)\"");

	/** Alle Packs im Ordner scannen. ownPackName wird übersprungen (das erzeugte Pack). */
	public static List<Style> scanAll(Path dir, String ownPackName, Progress progress) throws IOException {
		List<Path> packs = new ArrayList<>();
		if (Files.isDirectory(dir)) {
			try (Stream<Path> s = Files.list(dir)) {
				s.filter(p -> !p.getFileName().toString().equals(ownPackName))
						.filter(p -> Files.isDirectory(p) || p.getFileName().toString().toLowerCase().endsWith(".zip"))
						.sorted().forEach(packs::add);
			}
		}
		List<Style> out = new ArrayList<>();
		int i = 0;
		for (Path p : packs) {
			if (progress != null) progress.step(p.getFileName().toString(), i++, packs.size());
			try (PackSource src = PackSource.open(p)) {
				if (!src.valid()) continue;
				// Jedes Pack behält alle seine Texturen, auch wenn ein anderes Pack dieselben hat (sonst fehlen sie beim
				// Packs-Knopf). Doppelte blendet StyleStore erst im Raster aus.
				out.addAll(scanPack(src));
			} catch (Exception e) {
				System.err.println("[Para Styles] Pack übersprungen: " + p.getFileName() + " (" + e.getMessage() + ")");
			}
		}
		if (progress != null) progress.step("", packs.size(), packs.size());
		return out;
	}

	/** Gibt es schon als eigene Kategorie (Feuer) bzw. soll nicht in die Liste: Feuer-Bilder, Lagerfeuer, Fire-Layer. */
	static boolean skipExtra(String n) {
		return n.matches("(soul_)?fire(_\\d+)?") || n.contains("campfire") || n.contains("fire_layer") || n.contains("firelayer");
	}

	private static final Set<String> ENCHANTS = Set.of("protection", "fire_protection", "feather_falling", "blast_protection",
			"projectile_protection", "respiration", "aqua_affinity", "thorns", "depth_strider", "frost_walker", "binding_curse",
			"soul_speed", "swift_sneak", "sharpness", "smite", "bane_of_arthropods", "knockback", "fire_aspect", "looting",
			"sweeping_edge", "sweeping", "efficiency", "silk_touch", "unbreaking", "fortune", "power", "punch", "flame", "infinity",
			"luck_of_the_sea", "lure", "loyalty", "impaling", "riptide", "channeling", "multishot", "quick_charge", "piercing",
			"mending", "vanishing_curse", "density", "breach", "wind_burst", "lunge");
	private static final Pattern SIDE = Pattern.compile(
			"_(\\d+|top|bottom|side|sides|front|back|end|inner|outer|particle|on|off|lit|unlit|open|closed|base|overlay|powered|active|inactive"
			+ "|left|right|l|r|upper|lower|tip|tip_merge|frustum|middle|stage|up|down|dot|line|vertical|inside|outside|flipped|conditional"
			+ "|inverted|honey|ominous|bloom|pulling|standby|cast|broken|in_hand|nopattern|borderless|ctm|moist|snow|slightly_cracked"
			+ "|very_cracked|plant|pot|hanging|dead|compost|ready|eye|saw|pivot|round|tendril|can_summon|lock|data|load|save|corner"
			+ "|head|handle|3d|filled|arrow|firework|feet|bloom)\\d*$");

	/** Namen, die schon eine eigene Kategorie haben (Crystals, Perlen, Anchors, Mace ...). */
	private static final Set<String> MAIN_NAMES = mainNames();

	private static Set<String> mainNames() {
		Set<String> out = new HashSet<>();
		for (Cats.Cat c : Cats.MAIN) {
			for (String f : c.files()) {
				String n = f.substring(f.lastIndexOf('/') + 1).replace(".png", "");
				String g = groupKey("x/" + n);
				out.add(g.substring(g.indexOf('/') + 1));
			}
			for (String it : c.items()) out.add(it.substring(it.indexOf(':') + 1));
		}
		return out;
	}

	/** Ein Eintrag pro Block/Item: Seiten (oben, unten, vorne ...), Zustände (an/aus), Teile und Nummern zusammen.
	 *  Alle Verzauberungs-Bücher landen in einem Eintrag. */
	static String groupKey(String rel) {
		String dir = rel.substring(0, rel.indexOf('/') + 1), n = rel.substring(rel.indexOf('/') + 1).toLowerCase(java.util.Locale.ROOT);
		n = n.replaceAll("\\s*-\\s*copy.*$", "").replaceAll("\\s*\\(\\d+\\)$", "").trim(); // "deepslate - Copy", "x (1)"
		if (n.contains("dripstone")) return "block/dripstone";
		if (n.startsWith("music_disc")) return dir + "music_disc";
		if (n.startsWith("empty_armor_slot")) return "item/empty_armor_slot";
		if (n.startsWith("shield") || n.endsWith("_shield")) return "item/shield";
		if (n.startsWith("structure_block")) return "block/structure_block";
		if (n.equals("trip_wire") || n.equals("tripwire")) return dir + "tripwire";
		if (n.equals("trip_wire_hook") || n.equals("tripwire_hook")) return dir + "tripwire_hook";
		if (n.startsWith("redstone_dust")) return "block/redstone_dust";
		String prev;
		do { prev = n; n = SIDE.matcher(n).replaceFirst(""); } while (!n.equals(prev) && !n.isEmpty());
		if (n.isEmpty()) n = prev;
		n = n.replaceFirst("\\d+$", "").replaceFirst("_$", ""); // donut1 -> donut, stone_ -> stone
		if (n.isEmpty()) n = prev;
		String e = n.replaceFirst("^(enchanted_book_|book_)", "").replaceFirst("(_book|_enchanted_book)$", "");
		if (n.startsWith("enchanted_book") || ENCHANTS.contains(e)) return "item/enchanted_book";
		return dir + n;
	}

	public static List<Style> scanPack(PackSource src) throws IOException {
		List<Style> out = new ArrayList<>();
		Set<String> claimed = new HashSet<>();
		for (String f : Cats.claimed()) claimed.add(MC + f);

		// Haupt-Reiter + Glint/Himmel
		for (Cats.Cat cat : Cats.all()) {
			Style st = new Style();
			st.key = cat.id();
			st.pack = src.name;
			st.kind = cat.kind().name();
			Set<String> files = new LinkedHashSet<>();
			for (String f : cat.files()) {
				if (src.has(MC + f)) {
					files.add(MC + f);
					if (st.preview == null) st.preview = MC + f;
					if (src.has(MC + f + ".mcmeta")) files.add(MC + f + ".mcmeta");
				}
			}
			// Skies: komplette Skyboxen (alle Dateien in den Skybox-Ordnern) gehören mit dazu
			if (cat.id().equals("sky")) {
				String box = null;
				for (String f : src.files()) {
					for (String d : Cats.SKYBOX_DIRS) {
						if (!f.startsWith(d)) continue;
						files.add(f);
						st.skybox = true;
						if (f.endsWith(".png") && (box == null || (f.contains("world0") && !box.contains("world0")))) box = f;
					}
				}
				if (box != null) st.preview = box;
			}
			// Schild: alle Banner-Muster-Bilder (entity/shield/...) gehoeren dazu
			if (cat.id().equals("shield")) {
				for (String f : src.files()) {
					if (f.startsWith(MC + "textures/entity/shield/") && (f.endsWith(".png") || f.endsWith(".png.mcmeta"))) {
						files.add(f);
						if (st.preview == null && f.endsWith(".png")) st.preview = f;
					}
				}
				// ohne Entity-Textur (nur Item-Bild/Modell) als normales Item zeigen
				if (st.preview != null && !st.preview.contains("entity/")) st.kind = Cats.Kind.ITEM.name();
			}
			// Crystals: ohne Entity-Textur nur das Item als Vorschau
			if (cat.kind() == Cats.Kind.CRYSTAL && st.preview != null && !st.preview.contains("entity/")) st.kind = Cats.Kind.ITEM.name();
			// Anchor: ohne geladene Oberseite die erste vorhandene als Block zeigen
			if (cat.kind() == Cats.Kind.ANCHOR && st.preview != null && !st.preview.endsWith("respawn_anchor_top.png")) st.kind = Cats.Kind.BLOCK.name();
			// Hotbar: altes widgets.png nur, wenn es keine neuen Hotbar-Bilder gibt
			if (cat.kind() == Cats.Kind.HUD && files.size() > 1 && files.contains(Hud.WIDGETS)) {
				files.remove(Hud.WIDGETS);
				if (Hud.WIDGETS.equals(st.preview)) st.preview = files.isEmpty() ? null : files.iterator().next();
			}
			for (String m : cat.models()) {
				if (m.startsWith("bs:")) { // Blockstate
					String bs = MC + "blockstates/" + m.substring(3) + ".json";
					if (src.has(bs)) { files.add(bs); addRefs(src, bs, files, 0); st.model = true; }
					continue;
				}
				int before = files.size();
				addModelTree(src, m.contains("/") ? "minecraft:" + m : "minecraft:item/" + m, files, 0);
				if (!m.contains("/") && src.has(MC + "items/" + m + ".json")) {
					files.add(MC + "items/" + m + ".json");
					addRefs(src, MC + "items/" + m + ".json", files, 0);
				}
				if (files.size() > before) st.model = true;
			}
			if (files.isEmpty()) continue;
			// E-Gap ohne eigenes Bild: das Pack nimmt dafür seinen Gapple
			if (cat.id().equals(Cats.EGAPS) && st.preview == null && files.contains(MC + Cats.GAPPLE_PNG)) st.preview = MC + Cats.GAPPLE_PNG;
			if (st.preview == null) { // nur Modell, keine Standard-Textur: erste Textur aus dem Modell zeigen
				for (String f : files) if (f.endsWith(".png")) { st.preview = f; break; }
				if (st.preview == null) continue;
				st.kind = (cat.kind() == Cats.Kind.ANCHOR || cat.kind() == Cats.Kind.BLOCK ? Cats.Kind.BLOCK : Cats.Kind.ITEM).name();
			}
			st.files.addAll(files);
			st.hash = hash(src, files);
			out.add(st);
		}

		// Sounds: Dateien und sounds.json-Einträge, die ein Sound-Reiter ersetzen kann
		for (Cats.SoundCat sc : Cats.SOUNDS) {
			var events = PackSounds.events(src, sc);
			if (events.isEmpty()) continue;
			Style st = new Style();
			st.key = sc.id();
			st.pack = src.name;
			st.kind = Cats.Kind.SOUND.name();
			st.files.addAll(PackSounds.files(src, events));
			st.hash = hash(src, st.files);
			out.add(st);
		}

		// Extras: alle übrigen Block- und Item-Texturen.
		// Nummerierte Varianten (z. B. fire_aspect_1, fire_aspect_2) werden zu einem Eintrag zusammengefasst.
		java.util.Map<String, List<String>> groups = new java.util.TreeMap<>();
		for (String f : src.files()) {
			if (!f.startsWith(MC + "textures/") || !f.endsWith(".png") || claimed.contains(f)) continue;
			String rel = f.substring((MC + "textures/").length(), f.length() - 4);
			boolean block = rel.startsWith("block/"), item = rel.startsWith("item/");
			if (!block && !item) continue;
			if (rel.indexOf('/') != rel.lastIndexOf('/')) continue; // Unterordner (z. B. Rüstungs-Trims) auslassen
			if (skipExtra(rel.substring(rel.indexOf('/') + 1))) continue;
			String gk = groupKey(rel);
			if (MAIN_NAMES.contains(gk.substring(gk.indexOf('/') + 1))) continue; // gibt es schon als eigene Kategorie
			groups.computeIfAbsent(gk, k -> new ArrayList<>()).add(f);
		}
		for (var e : groups.entrySet()) {
			String rel = e.getKey();
			List<String> fs = e.getValue();
			String main = MC + "textures/" + rel + ".png"; // Vorschau: am liebsten die Datei mit genau dem Namen
			fs.sort(java.util.Comparator.<String>comparingInt(x -> x.equals(main) ? 0 : 1).thenComparingInt(String::length).thenComparing(x -> x));
			Style st = new Style();
			st.key = "x:" + rel;
			st.pack = src.name;
			st.kind = rel.startsWith("block/") ? Cats.Kind.BLOCK.name() : Cats.Kind.ITEM.name();
			st.preview = fs.get(0);
			for (String f : fs) {
				st.files.add(f);
				if (src.has(f + ".mcmeta")) st.files.add(f + ".mcmeta");
			}
			st.hash = hash(src, st.files);
			out.add(st);
		}
		Style rest = rest(src, out, claimed);
		if (rest != null) out.add(rest);
		return out;
	}

	/** Reiter-Schlüssel für alles aus einem Pack, was in keinem Reiter auftaucht. Nur über den Packs-Knopf wählbar. */
	public static final String REST = "rest";

	/** Rüstung, Partikel, Mobs, Sounds, Modelle ohne eigene Textur ...: damit "ganzes Pack" wirklich alles übernimmt. */
	private static Style rest(PackSource src, List<Style> styles, Set<String> claimed) {
		Set<String> used = new HashSet<>(), own = new HashSet<>(claimed);
		for (Style s : styles) {
			if (s.key.startsWith("snd:")) continue; // dieselbe Datei gilt oft noch für andere Sounds -> bleibt auch im Rest
			used.addAll(s.files);
			if (s.key.startsWith("x:")) own.addAll(s.files);
		}
		Set<String> files = new LinkedHashSet<>();
		for (String f : src.files()) {
			if (!f.startsWith("assets/") || used.contains(f)) continue;
			// Shader passen nur zu genau einer Minecraft-Version und können sonst das Laden aller Packs abbrechen
			if (f.matches("assets/[^/]+/(shaders|post_effect)/.*")) continue;
			files.add(f);
		}
		if (files.isEmpty()) return null;
		// Modelle im Rest können Modelle/Bilder brauchen, die schon zu einem Reiter gehören (z. B. ein gemeinsames
		// Eltern-Modell). Die kommen mit, damit nichts fehlt, wenn dieser Reiter später auf ein anderes Pack gestellt wird.
		Set<String> refs = new LinkedHashSet<>();
		for (String f : files)
			if (f.endsWith(".json") && f.matches("assets/[^/]+/(models|items|blockstates)/.*")) addRefs(src, f, refs, 0);
		for (String f : refs) if (!own.contains(f)) files.add(f);

		Style st = new Style();
		st.key = REST;
		st.pack = src.name;
		st.kind = Cats.Kind.ITEM.name();
		st.preview = "pack.png";
		st.files.addAll(files);
		CRC32 crc = new CRC32(); // nur die Namen: große Packs müssen dafür nicht komplett gelesen werden
		for (String f : files) crc.update(f.getBytes(StandardCharsets.UTF_8));
		st.hash = crc.getValue();
		return st;
	}

	/** Modell-Datei + Eltern-Modelle + benutzte Texturen (nur was im Pack selbst liegt). */
	private static void addModelTree(PackSource src, String ref, Set<String> files, int depth) {
		if (depth > 6 || ref.startsWith("builtin/") || ref.startsWith("#")) return;
		String path = refPath(ref, "models/", ".json");
		if (path == null || !src.has(path) || files.contains(path)) return;
		files.add(path);
		addRefs(src, path, files, depth);
	}

	private static void addRefs(PackSource src, String jsonPath, Set<String> files, int depth) {
		String json;
		try { json = new String(src.read(jsonPath), StandardCharsets.UTF_8); } catch (IOException e) { return; }
		Matcher m = REF.matcher(json);
		while (m.find()) addModelTree(src, m.group(1), files, depth + 1);
		Matcher tb = TEX_BLOCK.matcher(json);
		while (tb.find()) {
			Matcher tv = TEX_VAL.matcher(tb.group(1));
			while (tv.find()) {
				String t = tv.group(1);
				if (t.startsWith("#")) continue;
				String tp = refPath(t, "textures/", ".png");
				if (tp != null && src.has(tp)) {
					files.add(tp);
					if (src.has(tp + ".mcmeta")) files.add(tp + ".mcmeta");
				}
			}
		}
	}

	/** "minecraft:item/x" -> "assets/minecraft/<folder>item/x<ext>" */
	static String refPath(String ref, String folder, String ext) {
		String ns = "minecraft", p = ref;
		int c = ref.indexOf(':');
		if (c >= 0) { ns = ref.substring(0, c); p = ref.substring(c + 1); }
		if (p.isEmpty() || p.contains("..")) return null;
		return "assets/" + ns + "/" + folder + p + ext;
	}

	private static long hash(PackSource src, Iterable<String> files) throws IOException {
		CRC32 crc = new CRC32();
		for (String f : files) {
			crc.update(f.getBytes(StandardCharsets.UTF_8));
			crc.update(src.read(f));
		}
		return crc.getValue();
	}
}
