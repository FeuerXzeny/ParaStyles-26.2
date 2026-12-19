package de.paras.admin;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

/** Sprechen mit dem Lizenz-Server (Admin-Seite). Antwort ist immer ein JSON-Objekt mit "ok". */
public final class AdminApi {
	private AdminApi() {}

	private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
	private static final Executor POOL = Executors.newFixedThreadPool(2, r -> {
		Thread t = new Thread(r, "Para Admin HTTP");
		t.setDaemon(true);
		return t;
	});

	public static CompletableFuture<JsonObject> call(String method, String path, JsonObject body) {
		return call(AdminConfig.get().serverUrl(), AdminConfig.get().token, method, path, body);
	}

	/** Mit eigener Adresse/Passwort (zum Testen in den Einstellungen, bevor gespeichert wird). */
	public static CompletableFuture<JsonObject> call(String server, String token, String method, String path, JsonObject body) {
		return CompletableFuture.supplyAsync(() -> {
			JsonObject err = new JsonObject();
			err.addProperty("ok", false);
			try {
				if (server == null || server.isBlank()) { err.addProperty("reason", "no_server"); err.addProperty("message", "Keine Server-Adresse eingestellt."); return err; }
				HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(server + path))
						.timeout(Duration.ofSeconds(12))
						.header("Authorization", "Bearer " + token)
						.header("Content-Type", "application/json");
				HttpRequest.BodyPublisher pub = body == null ? HttpRequest.BodyPublishers.noBody()
						: HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8);
				HttpResponse<String> r = HTTP.send(b.method(method, pub).build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
				try {
					return JsonParser.parseString(r.body()).getAsJsonObject();
				} catch (Exception e) {
					err.addProperty("reason", "bad_response");
					err.addProperty("message", "Unerwartete Antwort (HTTP " + r.statusCode() + "). Stimmt die Adresse?");
					return err;
				}
			} catch (Exception e) {
				err.addProperty("reason", "network");
				err.addProperty("message", "Keine Verbindung: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()));
				return err;
			}
		}, POOL);
	}

	public static String text(JsonObject r, String fallback) {
		if (r.has("message")) return r.get("message").getAsString();
		if (r.has("reason")) {
			return switch (r.get("reason").getAsString()) {
				case "unauthorized" -> "Falsches Admin-Passwort.";
				case "not_found" -> "Server kennt diese Anfrage nicht (alte Version?).";
				default -> r.get("reason").getAsString();
			};
		}
		return fallback;
	}
}
