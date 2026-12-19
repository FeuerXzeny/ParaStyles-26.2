package de.paras.styles.license;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Einstellungen der Key-Abfrage.
 *
 * SERVER_URL: hier die Adresse deines Cloudflare-Workers eintragen (siehe ANLEITUNG-SERVER.txt),
 * z. B. "https://para-lizenz.meinname.workers.dev". Solange dort noch "DEIN-WORKER" steht, laeuft die Mod
 * im TESTMODUS: Es gibt keinen Server, nur der eingebaute Test-Key wird akzeptiert.
 * VOR DER WEITERGABE UNBEDINGT DIE ECHTE ADRESSE EINTRAGEN!
 */
public final class LicenseConfig {
	private LicenseConfig() {}

	public static final String SERVER_URL = "https://DEIN-WORKER.DEIN-NAME.workers.dev";

	/** SHA-256 des eingebauten Test-Keys (nur im Testmodus gueltig). */
	static final String TEST_KEY_SHA256 = "e37425e34b491e6d23cadf2e5113ad66bfa69440d5cd87ae577848d0100f2c30";

	/** So lange (Tage) darf die Mod ohne Server-Antwort weiterlaufen, wenn sie vorher schon freigeschaltet war. */
	static final int OFFLINE_GRACE_DAYS = 3;
	/** Wie oft die Mod beim Server meldet, dass sie laeuft (Minuten). */
	static final int PING_MINUTES = 5;

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	/** Gespeicherter Key + Zeitpunkt der letzten erfolgreichen Pruefung (config/paras_styles_license.json). */
	public static String key = "";
	public static long lastOk = 0L;
	private static String serverOverride = "";

	public static boolean testMode() { return server().contains("DEIN-WORKER"); }

	public static String server() {
		String s = serverOverride.isBlank() ? SERVER_URL : serverOverride.trim();
		while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
		return s;
	}

	private static Path file() { return FabricLoader.getInstance().getConfigDir().resolve("paras_styles_license.json"); }

	public static synchronized void load() {
		try {
			if (!Files.exists(file())) return;
			JsonObject o = JsonParser.parseString(Files.readString(file(), StandardCharsets.UTF_8)).getAsJsonObject();
			key = o.has("key") ? o.get("key").getAsString() : "";
			lastOk = o.has("lastOk") ? o.get("lastOk").getAsLong() : 0L;
			serverOverride = o.has("server") ? o.get("server").getAsString() : "";
		} catch (Exception e) {
			System.err.println("[Para Styles] Lizenz-Datei nicht lesbar: " + e);
		}
	}

	public static synchronized void save() {
		try {
			JsonObject o = new JsonObject();
			o.addProperty("key", key);
			o.addProperty("lastOk", lastOk);
			if (!serverOverride.isBlank()) o.addProperty("server", serverOverride);
			Files.writeString(file(), GSON.toJson(o), StandardCharsets.UTF_8);
		} catch (Exception e) {
			System.err.println("[Para Styles] Lizenz-Datei nicht speicherbar: " + e);
		}
	}
}
