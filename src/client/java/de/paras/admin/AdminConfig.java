package de.paras.admin;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Server-Adresse und Admin-Passwort (config/para_admin.json). */
public final class AdminConfig {
	private AdminConfig() {}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static AdminConfig instance = new AdminConfig();

	public String server = "";
	public String token = "";

	public static AdminConfig get() { return instance; }

	private static Path file() { return FabricLoader.getInstance().getConfigDir().resolve("para_admin.json"); }

	public boolean configured() { return !server.isBlank() && !token.isBlank(); }

	public String serverUrl() {
		String s = server.trim();
		if (!s.isEmpty() && !s.startsWith("http")) s = "https://" + s;
		while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
		return s;
	}

	public static void load() {
		try {
			if (Files.exists(file())) {
				AdminConfig c = GSON.fromJson(Files.readString(file(), StandardCharsets.UTF_8), AdminConfig.class);
				if (c != null) instance = c;
			}
		} catch (Exception e) {
			System.err.println("[Para Admin] Einstellungen nicht lesbar: " + e);
		}
	}

	public static void save() {
		try {
			Files.writeString(file(), GSON.toJson(instance), StandardCharsets.UTF_8);
		} catch (Exception e) {
			System.err.println("[Para Admin] Einstellungen nicht speicherbar: " + e);
		}
	}
}
