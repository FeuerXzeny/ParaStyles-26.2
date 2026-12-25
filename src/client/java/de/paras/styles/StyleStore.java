package de.paras.styles;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import de.paras.styles.core.Builtins;
import de.paras.styles.core.Cats;
import de.paras.styles.core.PackScanner;
import de.paras.styles.core.PackSource;
import de.paras.styles.core.Preview3D;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Scan-Ergebnisse, Hintergrund-Scan und Vorschau-Bilder. */
public final class StyleStore {
	private StyleStore() {}

	private static final Gson GSON = new Gson();
	private static List<PackScanner.Style> styles = new ArrayList<>();
	/** Für das Raster: gleiche Texturen aus mehreren Packs nur einmal. */
	private static Map<String, List<PackScanner.Style>> byKey = new LinkedHashMap<>();
	/** Alle Styles, auch doppelte (Schlüssel = Reiter + Style-ID). */
	private static Map<String, PackScanner.Style> byId = new java.util.HashMap<>();
	private static List<String> extraKeys = new ArrayList<>();

	public static volatile boolean busy;
	public static volatile String status = "";
	public static volatile int done, total;

	private static final ExecutorService EXEC = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "Para Styles");
		t.setDaemon(true);
		t.setPriority(Thread.MIN_PRIORITY); // das Spiel geht vor
		return t;
	});

	/** Vorschau-Pixel: Schlüssel = Reiter + Style-ID. */
	private static final Map<String, int[]> PIXELS = new ConcurrentHashMap<>();
	/** Angeforderte Vorschauen: wann zuletzt danach gefragt wurde (weggescrollte werden übersprungen). */
	private static final Map<String, Long> WANTED = new ConcurrentHashMap<>();
	private static final long WANTED_MS = 3000;
	public static final int PREVIEW = 96;

	public static Path packsDir() { return FabricLoader.getInstance().getGameDir().resolve("resourcepacks"); }
	private static Path cacheFile() { return FabricLoader.getInstance().getConfigDir().resolve("paras_styles_scan_v11.json"); }

	public static void load() {
		try {
			Path f = cacheFile();
			if (Files.exists(f)) {
				List<PackScanner.Style> l = GSON.fromJson(Files.readString(f), new TypeToken<List<PackScanner.Style>>() {}.getType());
				if (l != null) set(l);
			}
		} catch (Exception e) {
			System.err.println("[Para Styles] Scan-Cache defekt, bitte neu scannen: " + e);
		}
	}

	public static boolean scanned() { return Files.exists(cacheFile()); }

	private static synchronized void set(List<PackScanner.Style> l) {
		styles = l;
		Map<String, List<PackScanner.Style>> m = new LinkedHashMap<>();
		Map<String, PackScanner.Style> ids = new java.util.HashMap<>();
		Set<String> seen = new java.util.HashSet<>();
		for (PackScanner.Style s : l) {
			ids.put(s.key + "|" + s.id(), s);
			// Sounds immer mit allen Packs zeigen: man sucht sie nach dem Packnamen
			if (s.key.startsWith("snd:") || seen.add(s.key + "#" + s.hash)) m.computeIfAbsent(s.key, k -> new ArrayList<>()).add(s);
		}
		byKey = m;
		byId = ids;
		List<String> ex = new ArrayList<>();
		for (String k : m.keySet()) if (k.startsWith("x:")) ex.add(k);
		ex.sort(Comparator.comparing(k -> Cats.pretty(k.substring(2)).toLowerCase()));
		extraKeys = ex;
		PIXELS.clear();
		WANTED.clear();
		packs = null;
		PreviewTex.clear();
	}

	static { de.paras.styles.core.Painted.dir = FabricLoader.getInstance().getConfigDir().resolve("paras_styles_painted"); }

	private static final Map<String, List<PackScanner.Style>> BUILTIN = new ConcurrentHashMap<>();

	/** Nach dem Speichern im Item Painter: eigene Styles dieses Reiters neu einlesen. */
	public static void refreshOwn(String key) { BUILTIN.remove(key); }

	/** Styles eines Reiters: erst die aus deinen Packs, dann die eigenen von Para Styles. */
	public static synchronized List<PackScanner.Style> forKey(String key) {
		List<PackScanner.Style> packs = byKey.getOrDefault(key, Collections.emptyList());
		List<PackScanner.Style> own = BUILTIN.computeIfAbsent(key, Builtins::forKey);
		if (own.isEmpty()) return packs;
		List<PackScanner.Style> l = new ArrayList<>(packs);
		l.addAll(own);
		return l;
	}

	public static synchronized List<String> extraKeys() { return extraKeys; }

	private static Map<String, List<PackScanner.Style>> packs;

	/** Alle Styles, nach Pack sortiert (Name ohne Farbcodes, A-Z). Wird nur nach einem Scan neu sortiert. */
	public static synchronized Map<String, List<PackScanner.Style>> byPack() {
		if (packs != null) return packs;
		Map<String, List<PackScanner.Style>> m = new java.util.TreeMap<>(Comparator.comparing((String n) -> cleanName(n).toLowerCase()).thenComparing(n -> n));
		for (PackScanner.Style st : styles) m.computeIfAbsent(st.pack, k -> new ArrayList<>()).add(st);
		packs = m;
		return m;
	}

	/** "§dfreddihd23 pink.zip" -> "freddihd23 pink" */
	public static String cleanName(String pack) {
		return pack.replaceAll("§.", "").replaceFirst("(?i)\\.zip$", "").trim();
	}

	public static synchronized int packCount() {
		java.util.Set<String> p = new java.util.HashSet<>();
		for (PackScanner.Style s : styles) p.add(s.pack);
		return p.size();
	}

	/** Ist dieser Style gewählt - oder dieselbe Textur aus einem anderen Pack (im Raster nur einmal zu sehen)? */
	public static boolean isChosen(PackScanner.Style s, String chosenId) {
		if (chosenId == null) return false;
		return s.id().equals(chosenId) || (!s.builtin && chosenId.endsWith("|" + Long.toHexString(s.hash)));
	}

	public static synchronized PackScanner.Style find(String key, String id) {
		if (id == null) return null;
		PackScanner.Style fromPack = byId.get(key + "|" + id);
		if (fromPack != null) return fromPack;
		for (PackScanner.Style s : forKey(key)) if (s.id().equals(id)) return s;
		return null;
	}

	/** Style aus einem Preset-Code: genau dieser, sonst dieselbe Textur aus einem anderen Pack, sonst dasselbe Pack in anderer Version. */
	public static synchronized PackScanner.Style match(String key, String pack, long hash) {
		PackScanner.Style exact = find(key, pack + "|" + Long.toHexString(hash)), samePack = null;
		if (exact != null) return exact;
		for (PackScanner.Style s : styles) {
			if (!s.key.equals(key)) continue;
			if (s.hash == hash) return s;
			if (s.pack.equals(pack)) samePack = s;
		}
		return samePack;
	}

	private static PackScanner.Style ofPack(String key, String pack) {
		for (PackScanner.Style s : byPack().getOrDefault(pack, Collections.emptyList())) if (s.key.equals(key)) return s;
		return null;
	}

	/** Auswahl aus älteren Versionen anpassen: E-Gaps steckten in den Gapples, Pack-Sounds im Rest vom Pack (vor Stand 1),
	 *  das Inf-Bild bei den Crystals (vor Stand 2). */
	static void migrate(Map<String, String> chosen, Map<String, Float> hand, int from) {
		for (Map.Entry<String, String> e : new ArrayList<>(chosen.entrySet())) {
			int cut = e.getValue().lastIndexOf('|');
			if (cut < 0) continue;
			String key = e.getKey(), pack = e.getValue().substring(0, cut);
			if (!byPack().containsKey(pack)) continue; // eigener Style oder Pack fehlt gerade
			PackScanner.Style now = ofPack(key, pack);
			if (now != null && find(key, e.getValue()) == null) chosen.put(key, now.id());
			if (key.equals("crystals")) {
				PackScanner.Style inf = ofPack(Cats.INF_CRYSTALS, pack);
				if (inf != null) chosen.putIfAbsent(Cats.INF_CRYSTALS, inf.id());
				if (now == null) chosen.remove(key);
			}
			if (from >= 1) continue;
			if (key.equals("gapples")) {
				PackScanner.Style eg = ofPack(Cats.EGAPS, pack);
				if (eg != null) chosen.putIfAbsent(Cats.EGAPS, eg.id());
				if (now == null) chosen.remove(key);
			} else if (key.equals(PackScanner.REST)) {
				for (PackScanner.Style s : byPack().get(pack)) if (s.key.startsWith("snd:")) chosen.putIfAbsent(s.key, s.id());
			}
		}
		if (hand.containsKey("crystals")) hand.putIfAbsent(Cats.INF_CRYSTALS, hand.remove("crystals"));
		if (from < 1 && hand.containsKey("gapples")) hand.putIfAbsent(Cats.EGAPS, hand.get("gapples"));
	}

	private static void migrateConfig() {
		StyleConfig c = StyleConfig.get();
		if (c.format >= 2) return;
		migrate(c.chosen, c.hand, c.format);
		for (StyleConfig.Preset p : c.presets) migrate(p.chosen, p.hand, c.format);
		c.format = 2;
		StyleConfig.save();
	}

	/** Startet den Scan im Hintergrund. done läuft danach auf dem Spiel-Thread. */
	public static void scanAsync(Runnable after) {
		if (busy) return;
		busy = true;
		status = "Scanne Texture Packs ...";
		EXEC.submit(() -> {
			boolean ok = false;
			try {
				List<PackScanner.Style> l = PackScanner.scanAll(packsDir(), Applier.PACK, (name, d, t) -> {
					done = d; total = t; status = name.isEmpty() ? "Fertig" : "Scanne: " + name;
				});
				Files.writeString(cacheFile(), GSON.toJson(l));
				set(l);
				status = l.size() + " Styles aus " + packCount() + " Packs gefunden";
				ok = true;
			} catch (Exception e) {
				status = "Scan fehlgeschlagen: " + e.getMessage();
				e.printStackTrace();
			} finally {
				boolean good = ok;
				net.minecraft.client.Minecraft.getInstance().execute(() -> {
					try { if (good) migrateConfig(); } finally { busy = false; }
					after.run();
				});
			}
		});
	}

	/** Vorschau holen; ist sie noch nicht fertig, wird sie im Hintergrund erzeugt (null bis dahin). */
	public static int[] preview(PackScanner.Style s) {
		String k = s.key + "|" + s.id();
		int[] px = PIXELS.get(k);
		if (px != null) return px;
		if (WANTED.put(k, System.currentTimeMillis()) != null) return null; // läuft schon
		if (s.builtin) {
			EXEC.submit(() -> {
				if (outdated(k)) return;
				try {
					java.awt.image.BufferedImage img = Builtins.image(s);
					Map<String, java.awt.image.BufferedImage> imgs = Builtins.images(s);
					PIXELS.put(k, img == null ? new int[PREVIEW * PREVIEW]
							: Preview3D.render(s.kind, s.preview, p -> imgs.isEmpty() ? img : imgs.get(p), PREVIEW));
				} catch (Exception e) {
					PIXELS.put(k, new int[PREVIEW * PREVIEW]);
				}
			});
			return null;
		}
		EXEC.submit(() -> {
			if (outdated(k)) return;
			try (PackSource src = PackSource.open(packsDir().resolve(s.pack))) {
				int[] out = Preview3D.render(s.kind, s.preview, p -> {
					try { return src.has(p) ? Preview3D.decode(src.read(p)) : null; } catch (Exception e) { return null; }
				}, PREVIEW);
				PIXELS.put(k, out);
			} catch (Exception e) {
				PIXELS.put(k, new int[PREVIEW * PREVIEW]);
			}
		});
		return null;
	}

	/** Vorschau inzwischen weggescrollt? Dann nicht mehr berechnen (wird beim nächsten Anzeigen neu angefordert). */
	private static boolean outdated(String k) {
		Long t = WANTED.get(k);
		if (t != null && System.currentTimeMillis() - t <= WANTED_MS) return false;
		WANTED.remove(k);
		return true;
	}

	/** Pixel freigeben: sie liegen jetzt als Textur auf der Grafikkarte. */
	public static void release(String k) {
		PIXELS.remove(k);
		WANTED.remove(k);
	}

	public static String previewKey(PackScanner.Style s) { return s.key + "|" + s.id(); }
}
