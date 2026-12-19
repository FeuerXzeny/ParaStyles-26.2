package de.paras.styles.license;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/** Spricht mit deinem Lizenz-Server (Cloudflare Worker). */
final class LicenseApi {
	private LicenseApi() {}

	private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();

	static JsonObject get(String path) throws IOException {
		return send(HttpRequest.newBuilder(URI.create(LicenseConfig.server() + path)).timeout(Duration.ofSeconds(10)).GET().build());
	}

	static JsonObject post(String path, JsonObject body, int timeoutSec) throws IOException {
		return send(HttpRequest.newBuilder(URI.create(LicenseConfig.server() + path))
				.timeout(Duration.ofSeconds(timeoutSec))
				.header("Content-Type", "application/json")
				.POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8)).build());
	}

	private static JsonObject send(HttpRequest req) throws IOException {
		try {
			HttpResponse<String> r = HTTP.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
			try {
				return JsonParser.parseString(r.body()).getAsJsonObject();
			} catch (Exception e) {
				throw new IOException("Unerwartete Antwort vom Server (HTTP " + r.statusCode() + ")");
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IOException("Abgebrochen");
		}
	}
}
