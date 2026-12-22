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
		return t;
	});

	/** Vorschau-Pixel: Schlüssel = Reiter + Style-ID. */
	private static final Map<String, int[]> PIXELS = new ConcurrentHashMap<>();
	private static final Set<String> PENDING = ConcurrentHashMap.newKeySet();
	public static final int PREVIEW = 96;

	public static Path packsDir() { return FabricLoader.getInstance().getGameDir().resolve("resourcepacks"); }
	private static Path cacheFile() { return FabricLoader.getInstance().getConfigDir().resolve("paras_styles_scan_v9.json"); }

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
			if (seen.add(s.key + "#" + s.hash)) m.computeIfAbsent(s.key, k -> new ArrayList<>()).add(s);
		}
		byKey = m;
		byId = ids;
		List<String> ex = new ArrayList<>();
		for (String k : m.keySet()) if (k.startsWith("x:")) ex.add(k);
		ex.sort(Comparator.comparing(k -> Cats.pretty(k.substring(2)).toLowerCase()));
		extraKeys = ex;
		PIXELS.clear();
		PENDING.clear();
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

	/** Alle Styles, nach Pack sortiert (Name ohne Farbcodes, A-Z). */
	public static synchronized Map<String, List<PackScanner.Style>> byPack() {
		Map<String, List<PackScanner.Style>> m = new java.util.TreeMap<>(Comparator.comparing((String n) -> cleanName(n).toLowerCase()).thenComparing(n -> n));
		for (PackScanner.Style st : styles) m.computeIfAbsent(st.pack, k -> new ArrayList<>()).add(st);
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

	/** Startet den Scan im Hintergrund. done läuft danach auf dem Spiel-Thread. */
	public static void scanAsync(Runnable after) {
		if (busy) return;
		busy = true;
		status = "Scanne Texture Packs ...";
		EXEC.submit(() -> {
			try {
				List<PackScanner.Style> l = PackScanner.scanAll(packsDir(), Applier.PACK, (name, d, t) -> {
					done = d; total = t; status = name.isEmpty() ? "Fertig" : "Scanne: " + name;
				});
				Files.writeString(cacheFile(), GSON.toJson(l));
				set(l);
				status = l.size() + " Styles aus " + packCount() + " Packs gefunden";
			} catch (Exception e) {
				status = "Scan fehlgeschlagen: " + e.getMessage();
				e.printStackTrace();
			} finally {
				busy = false;
				net.minecraft.client.Minecraft.getInstance().execute(after);
			}
		});
	}

	/** Vorschau holen; ist sie noch nicht fertig, wird sie im Hintergrund erzeugt (null bis dahin). */
	public static int[] preview(PackScanner.Style s) {
		String k = s.key + "|" + s.id();
		int[] px = PIXELS.get(k);
		if (px != null || !PENDING.add(k)) return px;
		if (s.builtin) {
			EXEC.submit(() -> {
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

	public static String previewKey(PackScanner.Style s) { return s.key + "|" + s.id(); }
}
