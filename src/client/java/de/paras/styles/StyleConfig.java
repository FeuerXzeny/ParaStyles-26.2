package de.paras.styles;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Einstellungen von Para Styles (config/paras_styles.json). */
public class StyleConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static StyleConfig instance;

	/** Reiter -> gewählter Style (Style-ID). Fehlt = Standard. */
	public Map<String, String> chosen = new LinkedHashMap<>();
	/** Reiter -> Größe in der Hand (1.0 = normal). */
	public Map<String, Float> hand = new LinkedHashMap<>();
	public boolean handEnabled = true;
	/** Feuer im Bild (wenn du brennst): 1.0 = normal, 0.3 = nur unteres Drittel. */
	public float fireHeight = 1.0f;

	// ---------- Design ----------
	/** 0 Glas, 1 Dunkel, 2 Mitternacht, 3 Sonnenuntergang, 4 Wald, 5 Ozean */
	public int bgStyle = 0;
	public int accent = 0;
	public boolean rainbow = false;
	/** Abdunklung hinter dem Menü (Glas), Prozent */
	public int dim = 45;
	/** 0 klein, 1 mittel, 2 groß */
	public int tileSize = 1;
	public boolean packNames = true;
	public boolean particles = true;
	/** 0 Regen, 1 Punkte, 2 Sterne, 3 Schnee */
	public int particleStyle = 0;
	public boolean tileGlow = true;
	/** Rezeptbuch-Knopf im Inventar nicht zeichnen (bleibt aber anklickbar). */
	public boolean hideBook = false;
	/** Scharfe Vorschau (doppelte Auflösung). */
	public boolean sharp = true;
	/** Motiv im Fenster (0 = keins, siehe core.Motifs) und wie stark es abgedunkelt wird (Prozent). */
	public int motif = 0;
	public int motifDim = 45;
	/** Auto-Update: 0 = Automatisch, 1 = Fragen, 2 = Aus. */
	public int updateMode = 1;

	// ---------- Presets ----------
	/** Stand der gespeicherten Auswahl (1 = E-Gaps und Pack-Sounds, 2 = Inf-Crystals sind eigene Reiter), siehe StyleStore.migrate. */
	public int format = 0;

	public static class Preset {
		public String name = "";
		public long time = 0L;
		public Map<String, String> chosen = new LinkedHashMap<>();
		public Map<String, Float> hand = new LinkedHashMap<>();
	}

	public List<Preset> presets = new ArrayList<>();
	/** Beim Laden eines Presets direkt anwenden. */
	public boolean presetApply = true;
	public String activePreset = "";
	/** Preset-Export: false = Desktop, true = Downloads. */
	public boolean exportDownloads = false;

	public String lastCat = "crystals";
	public int lastTab = 0;
	/** Favoriten-Reiter (Kategorie-IDs, in der Reihenfolge, wie sie markiert wurden). */
	public List<String> favorites = new ArrayList<>();

	public static StyleConfig get() {
		if (instance == null) load();
		return instance;
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("paras_styles.json");
	}

	public static void load() {
		try {
			Path f = file();
			if (Files.exists(f)) instance = GSON.fromJson(Files.readString(f), StyleConfig.class);
		} catch (Exception e) {
			System.err.println("[Para Styles] Config konnte nicht geladen werden: " + e);
		}
		if (instance == null) instance = new StyleConfig();
		if (instance.chosen == null) instance.chosen = new LinkedHashMap<>();
		if (instance.hand == null) instance.hand = new LinkedHashMap<>();
		if (instance.lastCat == null) instance.lastCat = "crystals";
		if (instance.presets == null) instance.presets = new ArrayList<>();
		instance.presets.removeIf(p -> p == null || p.name == null);
		for (Preset p : instance.presets) {
			if (p.chosen == null) p.chosen = new LinkedHashMap<>();
			if (p.hand == null) p.hand = new LinkedHashMap<>();
		}
		if (instance.activePreset == null) instance.activePreset = "";
	}

	public static void save() {
		try {
			Files.writeString(file(), GSON.toJson(get()));
		} catch (Exception e) {
			System.err.println("[Para Styles] Config konnte nicht gespeichert werden: " + e);
		}
	}

	public float handFor(String catId) {
		Float f = hand.get(catId);
		return f == null ? 1f : f;
	}
}
