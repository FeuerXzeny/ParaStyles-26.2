package de.paras.styles;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.paras.styles.core.Builtins;
import de.paras.styles.core.Cats;
import de.paras.styles.core.FireLow;
import de.paras.styles.core.PackExport;
import de.paras.styles.core.PackScanner;
import de.paras.styles.core.PackSource;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.repository.PackRepository;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * "Anwenden": baut aus deiner Auswahl ein eigenes Texture Pack (resourcepacks/ParasStyles),
 * legt es ganz oben auf deine Pack-Liste und lädt die Texturen neu.
 */
public final class Applier {
	private Applier() {}

	public static final String PACK = "ParasStyles";
	public static volatile boolean busy;

	public static void applyAsync(Runnable after) {
		if (busy) return;
		busy = true;
		StyleStore.status = "Baue ParasStyles-Pack ...";
		Minecraft mc = Minecraft.getInstance();
		List<String> selectedIds = new ArrayList<>(mc.getResourcePackRepository().getSelectedIds());
		Map<String, String> chosen = new HashMap<>(StyleConfig.get().chosen);
		float fireHeight = StyleConfig.get().fireHeight;
		new Thread(() -> {
			int n = 0;
			try {
				n = build(StyleStore.packsDir().resolve(PACK), chosen, selectedIds, fireHeight);
				int count = n;
				mc.execute(() -> {
					activate(mc);
					StyleStore.status = count == 0 ? "Alles auf Standard - Texturen werden neu geladen" : count + " Styles angewendet - Texturen werden neu geladen";
					busy = false;
					after.run();
				});
			} catch (Exception e) {
				e.printStackTrace();
				StyleStore.status = "Anwenden fehlgeschlagen: " + e.getMessage();
				busy = false;
				mc.execute(after);
			}
		}, "Para Styles Apply").start();
	}

	/** Preset als fertiges Texture Pack (ZIP) auf den Desktop oder in die Downloads legen. Deine aktuelle Auswahl bleibt, wie sie ist. */
	public static void exportAsync(StyleConfig.Preset p) {
		if (busy) return;
		busy = true;
		StyleStore.status = "Exportiere \"" + p.name + "\" ...";
		List<String> selectedIds = new ArrayList<>(Minecraft.getInstance().getResourcePackRepository().getSelectedIds());
		Map<String, String> chosen = new HashMap<>(p.chosen);
		String name = p.name;
		float fireHeight = StyleConfig.get().fireHeight;
		boolean downloads = StyleConfig.get().exportDownloads;
		Thread t = new Thread(() -> {
			try {
				StyleStore.status = export(name, chosen, selectedIds, fireHeight,
						PackExport.userDir(downloads).resolve(PackExport.FOLDER), downloads ? "Downloads" : "Desktop");
			} catch (Exception e) {
				e.printStackTrace();
				StyleStore.status = "Export fehlgeschlagen: " + e.getMessage();
			} finally {
				busy = false;
			}
		}, "Para Styles Export");
		t.start();
	}

	/** Baut das Pack in einem Temp-Ordner und packt es. Gibt die Meldung für die Fußleiste zurück. */
	private static String export(String name, Map<String, String> chosen, List<String> selectedIds, float fireHeight,
			Path target, String where) throws IOException {
		int missing = 0;
		for (Map.Entry<String, String> e : chosen.entrySet()) if (StyleStore.find(e.getKey(), e.getValue()) == null) missing++;
		if (missing == chosen.size()) return chosen.isEmpty() ? "Preset ist leer - nichts zu exportieren" : "Export geht nicht: Die Packs von diesem Preset fehlen";
		Path tmp = Files.createTempDirectory("paras_styles_export");
		try {
			Path dir = tmp.resolve("pack");
			build(dir, chosen, selectedIds, fireHeight);
			Path meta = dir.resolve("pack.mcmeta");
			JsonObject root = JsonParser.parseString(Files.readString(meta)).getAsJsonObject();
			root.getAsJsonObject("pack").addProperty("description", name + " - erstellt mit Para Styles");
			Files.writeString(meta, root.toString());
			Path zip = PackExport.zip(dir, target, PackExport.fileName(name));
			return "Exportiert: " + where + "/" + PackExport.FOLDER + "/" + zip.getFileName()
					+ (missing > 0 ? "  (" + missing + " Styles fehlen)" : "");
		} finally {
			deleteTree(tmp);
		}
	}

	/** Schreibt das Pack neu nach dir. Gibt zurück, wie viele Styles drin sind. */
	private static int build(Path dir, Map<String, String> chosen, List<String> selectedIds, float fireHeight) throws IOException {
		deleteTree(dir);
		Files.createDirectories(dir);
		Files.writeString(dir.resolve("pack.mcmeta"), mcmeta(selectedIds), StandardCharsets.UTF_8);
		int n = 0;
		StringBuilder info = new StringBuilder("Erzeugt von Para Styles. Nicht von Hand ändern - wird bei 'Anwenden' neu gebaut.\n\n");
		JsonObject sounds = new JsonObject();
		n += writeRest(dir, chosen, info); // zuerst, damit einzeln gewählte Styles gewinnen
		for (Map.Entry<String, String> e : chosen.entrySet()) {
			if (e.getKey().equals(PackScanner.REST)) continue;
			PackScanner.Style st = StyleStore.find(e.getKey(), e.getValue());
			if (st == null) continue;
			if (st.builtin) {
				if ("SOUND".equals(st.kind)) {
					Cats.SoundCat sc = Cats.sound(e.getKey());
					if (sc == null) continue;
					for (String ev : sc.events()) {
						JsonObject snd = new JsonObject();
						snd.addProperty("name", st.sound);
						snd.addProperty("type", "event");
						snd.addProperty("pitch", st.pitch);
						JsonArray arr = new JsonArray();
						arr.add(snd);
						JsonObject entry = new JsonObject();
						entry.addProperty("replace", true);
						entry.add("sounds", arr);
						sounds.add(ev, entry);
					}
				} else {
					forceVanillaDefs(dir, e.getKey(), st); // gemalte Anchors auch mit Redstone Tweaks zeigen
					for (Map.Entry<String, byte[]> f : Builtins.files(st).entrySet()) write(dir, f.getKey(), f.getValue());
				}
				n++;
				info.append(e.getKey()).append(" <- ").append(st.pack).append('\n');
				continue;
			}
			try (PackSource src = PackSource.open(StyleStore.packsDir().resolve(st.pack))) {
				forceVanillaDefs(dir, e.getKey(), st);
				for (String f : st.files) {
					if (!src.has(f)) continue;
					if (f.equals(de.paras.styles.core.Hud.WIDGETS)) { // alte Hotbar -> neue Einzelbilder
						for (Map.Entry<String, byte[]> h : de.paras.styles.core.Hud.fromWidgets(src.read(f)).entrySet()) write(dir, h.getKey(), h.getValue());
						continue;
					}
					Path out = dir.resolve(f);
					if (!out.normalize().startsWith(dir)) continue;
					Files.createDirectories(out.getParent());
					Files.write(out, src.read(f));
				}
				n++;
				info.append(e.getKey()).append(" <- ").append(st.pack).append('\n');
			} catch (Exception ex) {
				System.err.println("[Para Styles] Konnte " + st.pack + " nicht lesen: " + ex);
			}
		}
		if (sounds.size() > 0) mergeSounds(dir, sounds);
		if (sounds.size() > 0) write(dir, PackScanner.MC + "sounds.json", sounds.toString().getBytes(StandardCharsets.UTF_8));
		if (fireHeight < 0.99f && lowerFire(dir, chosen, fireHeight)) {
			n++;
			info.append("Feuer-Höhe: ").append(Math.round(fireHeight * 100)).append("%\n");
		}
		Files.writeString(dir.resolve("paras_styles_info.txt"), info.toString(), StandardCharsets.UTF_8);
		return n;
	}

	/**
	 * Andere aktive Packs (z. B. Redstone Tweaks) können Blöcke auf eigene Modelle mit eigenen Bildern umbiegen.
	 * Dann kämen unsere Texturen nie an. Deshalb schreiben wir für diese Reiter die normalen Minecraft-Definitionen
	 * mit ins Pack - außer das gewählte Pack bringt eigene mit (die werden danach kopiert und gewinnen).
	 */
	private static void forceVanillaDefs(Path dir, String key, PackScanner.Style st) throws IOException {
		if (!"anchors".equals(key)) return;
		String mc = PackScanner.MC;
		if (!st.files.contains(mc + "blockstates/respawn_anchor.json")) {
			StringBuilder v = new StringBuilder("{\"variants\":{");
			for (int i = 0; i <= 4; i++) v.append(i == 0 ? "" : ",").append("\"charges=").append(i).append("\":{\"model\":\"minecraft:block/respawn_anchor_").append(i).append("\"}");
			write(dir, mc + "blockstates/respawn_anchor.json", v.append("}}").toString().getBytes(StandardCharsets.UTF_8));
		}
		for (int i = 0; i <= 4; i++) {
			String m = mc + "models/block/respawn_anchor_" + i + ".json";
			if (st.files.contains(m)) continue;
			String json = "{\"parent\":\"minecraft:block/cube_bottom_top\",\"textures\":{\"bottom\":\"minecraft:block/respawn_anchor_bottom\","
					+ "\"side\":\"minecraft:block/respawn_anchor_side" + i + "\",\"top\":\"minecraft:block/respawn_anchor_top" + (i == 0 ? "_off" : "") + "\"}}";
			write(dir, m, json.getBytes(StandardCharsets.UTF_8));
		}
		if (!st.files.contains(mc + "items/respawn_anchor.json"))
			write(dir, mc + "items/respawn_anchor.json",
					"{\"model\":{\"type\":\"minecraft:model\",\"model\":\"minecraft:block/respawn_anchor_0\"}}".getBytes(StandardCharsets.UTF_8));
	}

	/** Alles Übrige aus einem ganzen Pack (Rüstung, Partikel, Sounds, Modelle ...). */
	private static int writeRest(Path dir, Map<String, String> chosen, StringBuilder info) {
		PackScanner.Style rest = StyleStore.find(PackScanner.REST, chosen.get(PackScanner.REST));
		if (rest == null) return 0;
		// Reiter, die auf ein anderes Pack gestellt sind: deren Item-/Block-Modelle nicht aus dem Rest nehmen
		java.util.Set<String> other = new java.util.HashSet<>();
		for (Map.Entry<String, String> e : chosen.entrySet()) {
			PackScanner.Style st = e.getKey().equals(PackScanner.REST) ? null : StyleStore.find(e.getKey(), e.getValue());
			if (st == null || st.pack.equals(rest.pack)) continue;
			Cats.Cat c = Cats.byId(e.getKey());
			if (c != null) for (String it : c.items()) other.add(it.substring(it.indexOf(58) + 1));
			else if (e.getKey().startsWith("x:")) other.add(e.getKey().substring(e.getKey().indexOf(47) + 1));
		}
		try (PackSource src = PackSource.open(StyleStore.packsDir().resolve(rest.pack))) {
			for (String f : rest.files) {
				if (!src.has(f)) continue;
				if (f.matches("assets/minecraft/(items|blockstates|models/item|models/block)/[^/]+\\.json")
						&& other.contains(f.substring(f.lastIndexOf(47) + 1, f.length() - 5))) continue;
				try {
					write(dir, f, src.read(f));
				} catch (Exception ex) { // z. B. Dateiname, den Windows nicht erlaubt
					System.err.println("[Para Styles] Datei übersprungen: " + f + " (" + ex + ")");
				}
			}
			info.append(PackScanner.REST).append(" <- ").append(rest.pack).append("\n");
			return 1;
		} catch (Exception ex) {
			System.err.println("[Para Styles] Konnte " + rest.pack + " nicht lesen: " + ex);
			return 0;
		}
	}

	/** Bringt das ganze Pack eine eigene sounds.json mit, bleiben deren übrige Sounds erhalten. */
	private static void mergeSounds(Path dir, JsonObject sounds) {
		Path f = dir.resolve(PackScanner.MC + "sounds.json");
		if (!Files.exists(f)) return;
		try {
			JsonObject old = JsonParser.parseString(Files.readString(f)).getAsJsonObject();
			for (String k : old.keySet()) if (!sounds.has(k)) sounds.add(k, old.get(k));
		} catch (Exception ex) {
			System.err.println("[Para Styles] sounds.json aus dem Pack nicht lesbar: " + ex);
		}
	}

	private static void write(Path dir, String rel, byte[] data) throws IOException {
		Path out = dir.resolve(rel);
		if (!out.normalize().startsWith(dir)) return;
		Files.createDirectories(out.getParent());
		Files.write(out, data);
	}

	/**
	 * Feuer im Bild absenken: fire_1 wird nach unten verschoben, die Block-Modelle zeigen auf eine
	 * unveränderte Kopie (paras_fire_1), damit Feuer auf Blöcken normal bleibt.
	 */
	private static boolean lowerFire(Path dir, Map<String, String> chosen, float height) {
		String tex = PackScanner.MC + "textures/block/fire_1.png";
		byte[] png = null, meta = null;
		PackScanner.Style st = chosen.containsKey("fire") ? StyleStore.find("fire", chosen.get("fire")) : null;
		if (st != null && !st.builtin) {
			try (PackSource src = PackSource.open(StyleStore.packsDir().resolve(st.pack))) {
				if (src.has(tex)) png = src.read(tex);
				if (src.has(tex + ".mcmeta")) meta = src.read(tex + ".mcmeta");
			} catch (Exception ignored) {
			}
		}
		if (png == null) {
			png = Builtins.vanilla(tex);
			meta = Builtins.vanilla(tex + ".mcmeta");
		}
		if (png == null) {
			System.err.println("[Para Styles] Feuer-Textur nicht gefunden - Feuer-Höhe übersprungen");
			return false;
		}
		try {
			String base = PackScanner.MC + "textures/block/";
			write(dir, base + "paras_fire_1.png", png);
			write(dir, base + "fire_1.png", FireLow.lower(png, height));
			if (meta != null) {
				write(dir, base + "paras_fire_1.png.mcmeta", meta);
				write(dir, base + "fire_1.png.mcmeta", meta);
			}
			for (String[] m : FireLow.MODELS_1)
				write(dir, PackScanner.MC + "models/block/" + m[0] + ".json", FireLow.model(m[1]).getBytes(StandardCharsets.UTF_8));
			return true;
		} catch (IOException e) {
			System.err.println("[Para Styles] Feuer-Höhe fehlgeschlagen: " + e);
			return false;
		}
	}

	/**
	 * pack.mcmeta: Formatangaben von einem Pack übernehmen, das gerade bei dir aktiv ist
	 * (das funktioniert sicher mit deiner Minecraft-Version). Sonst ein Standardwert.
	 */
	private static String mcmeta(List<String> selectedIds) {
		for (int i = selectedIds.size() - 1; i >= 0; i--) {
			String id = selectedIds.get(i);
			if (!id.startsWith("file/")) continue;
			String name = id.substring(5);
			if (name.equals(PACK)) continue;
			Path p = StyleStore.packsDir().resolve(name);
			if (!Files.exists(p)) continue;
			try (PackSource src = PackSource.open(p)) {
				JsonObject root = JsonParser.parseString(new String(src.read("pack.mcmeta"), StandardCharsets.UTF_8)).getAsJsonObject();
				JsonObject pack = root.getAsJsonObject("pack");
				JsonObject outPack = new JsonObject();
				for (String k : new String[]{"pack_format", "supported_formats", "min_format", "max_format"})
					if (pack.has(k)) outPack.add(k, pack.get(k));
				outPack.addProperty("description", "Para Styles - deine Auswahl");
				JsonObject out = new JsonObject();
				out.add("pack", outPack);
				return out.toString();
			} catch (Exception ignored) {
			}
		}
		return FALLBACK_MCMETA;
	}

	/** Für Minecraft 26.2 (Format wie aktuelle 26.2-Packs). */
	static final String FALLBACK_MCMETA = "{\"pack\":{\"description\":\"Para Styles - deine Auswahl\",\"min_format\":84,\"max_format\":999}}";

	/** Pack auswählen (ganz oben) und Texturen neu laden. */
	private static void activate(Minecraft mc) {
		PackRepository repo = mc.getResourcePackRepository();
		repo.reload();
		String id = "file/" + PACK;
		repo.removePack(id);
		repo.addPack(id);
		List<String> before = new ArrayList<>(mc.options.resourcePacks);
		mc.options.updateResourcePacks(repo);
		if (before.equals(mc.options.resourcePacks)) mc.reloadResourcePacks();
	}

	private static void deleteTree(Path dir) throws IOException {
		if (!Files.exists(dir)) return;
		try (Stream<Path> s = Files.walk(dir)) {
			for (Path p : s.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
		}
	}
}
