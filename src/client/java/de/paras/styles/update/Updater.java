package de.paras.styles.update;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.paras.styles.StyleConfig;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.metadata.ModOrigin;

import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Auto-Update: fragt die neueste Release von GitHub ab, lädt die neue JAR herunter
 * und tauscht sie beim Beenden von Minecraft gegen die alte aus.
 * Es wird NUR von diesem einen Repo geladen und nur über HTTPS.
 */
public final class Updater {
	public static final String REPO = "FeuerXzeny/ParaStyles-26.2";
	private static final String API = "https://api.github.com/repos/" + REPO + "/releases/latest";
	private static final String MOD_ID = "parasstyles";

	public enum State { IDLE, CHECKING, UP_TO_DATE, AVAILABLE, DOWNLOADING, READY, ERROR }

	public static volatile State state = State.IDLE;
	public static volatile String latest = "";
	public static volatile String message = "";
	/** Soll im Hauptmenü gefragt bzw. gemeldet werden? */
	public static volatile boolean showPrompt;
	private static volatile String downloadUrl;
	private static volatile Path staged;

	private Updater() {}

	public static String current() {
		return FabricLoader.getInstance().getModContainer(MOD_ID)
				.map(m -> m.getMetadata().getVersion().getFriendlyString()).orElse("0");
	}

	private static Path stageDir() { return FabricLoader.getInstance().getConfigDir().resolve("paras_styles_update"); }

	/** Beim Start: Modus aus den Einstellungen beachten. manual = Knopf "Jetzt suchen". */
	public static void checkAsync(boolean manual) {
		int mode = StyleConfig.get().updateMode; // 0 = Automatisch, 1 = Fragen, 2 = Aus
		if (!manual && mode == 2) return;
		if (state == State.CHECKING || state == State.DOWNLOADING || state == State.READY) return;
		state = State.CHECKING;
		message = "Suche nach Updates ...";
		Thread t = new Thread(() -> {
			try {
				check();
				if (state == State.AVAILABLE) {
					if (mode == 0 && !manual) { download(); showPrompt = true; }
					else if (!manual) showPrompt = true;
				}
			} catch (Exception e) {
				state = State.ERROR;
				message = "Update-Suche fehlgeschlagen: " + e.getMessage();
			}
		}, "ParasStyles-Updater");
		t.setDaemon(true);
		t.start();
	}

	private static HttpClient http() {
		return HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(Duration.ofSeconds(10)).build();
	}

	private static void check() throws Exception {
		HttpRequest req = HttpRequest.newBuilder(URI.create(API))
				.header("Accept", "application/vnd.github+json")
				.header("User-Agent", "ParasStyles-Updater")
				.timeout(Duration.ofSeconds(15)).GET().build();
		HttpResponse<String> res = http().send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
		if (res.statusCode() == 404) throw new Exception("keine Release gefunden (Repo privat?)");
		if (res.statusCode() != 200) throw new Exception("GitHub antwortet " + res.statusCode());
		JsonObject o = JsonParser.parseString(res.body()).getAsJsonObject();
		String tag = o.get("tag_name").getAsString().replaceFirst("^[vV]", "");
		String url = null;
		JsonArray assets = o.getAsJsonArray("assets");
		for (JsonElement a : assets) {
			String name = a.getAsJsonObject().get("name").getAsString();
			if (name.endsWith(".jar") && !name.contains("sources")) {
				url = a.getAsJsonObject().get("browser_download_url").getAsString();
				break;
			}
		}
		latest = tag;
		if (newer(tag, current()) && url != null) {
			downloadUrl = url;
			state = State.AVAILABLE;
			message = "Neue Version v" + tag + " verfügbar (du hast v" + current() + ")";
		} else {
			state = State.UP_TO_DATE;
			message = "Du hast die neueste Version (v" + current() + ")";
		}
	}

	/** Lädt die neue JAR herunter (im Hintergrund). */
	public static void downloadAsync() {
		if (state != State.AVAILABLE) return;
		Thread t = new Thread(() -> {
			try { download(); } catch (Exception e) { state = State.ERROR; message = "Download fehlgeschlagen: " + e.getMessage(); }
		}, "ParasStyles-Download");
		t.setDaemon(true);
		t.start();
	}

	private static void download() throws Exception {
		state = State.DOWNLOADING;
		message = "Lade v" + latest + " herunter ...";
		if (!downloadUrl.startsWith("https://github.com/" + REPO + "/")
				&& !downloadUrl.startsWith("https://objects.githubusercontent.com/")
				&& !downloadUrl.startsWith("https://release-assets.githubusercontent.com/"))
			throw new Exception("fremde Download-Adresse");
		Files.createDirectories(stageDir());
		Path tmp = stageDir().resolve("download.tmp");
		HttpRequest req = HttpRequest.newBuilder(URI.create(downloadUrl))
				.header("User-Agent", "ParasStyles-Updater").timeout(Duration.ofSeconds(120)).GET().build();
		HttpResponse<InputStream> res = http().send(req, HttpResponse.BodyHandlers.ofInputStream());
		if (res.statusCode() != 200) throw new Exception("GitHub antwortet " + res.statusCode());
		try (InputStream in = res.body()) { Files.copy(in, tmp, StandardCopyOption.REPLACE_EXISTING); }
		// Prüfen: echte Paras-Styles-JAR?
		try (ZipFile z = new ZipFile(tmp.toFile())) {
			ZipEntry e = z.getEntry("fabric.mod.json");
			if (e == null) throw new Exception("keine Mod-Datei");
			String json = new String(z.getInputStream(e).readAllBytes(), StandardCharsets.UTF_8);
			JsonObject meta = JsonParser.parseString(json).getAsJsonObject();
			if (!MOD_ID.equals(meta.get("id").getAsString())) throw new Exception("falsche Mod");
		}
		Path target = stageDir().resolve("paras-styles-26.2-" + latest + ".jar");
		Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
		staged = target;
		state = State.READY;
		message = "v" + latest + " ist geladen - Minecraft neu starten, dann ist sie drin.";
	}

	/** Pfad der gerade laufenden JAR. */
	private static Optional<Path> ownJar() {
		Optional<ModContainer> m = FabricLoader.getInstance().getModContainer(MOD_ID);
		if (m.isEmpty()) return Optional.empty();
		ModOrigin o = m.get().getOrigin();
		if (o.getKind() != ModOrigin.Kind.PATH) return Optional.empty();
		List<Path> paths = o.getPaths();
		for (Path p : paths) if (p.toString().endsWith(".jar") && Files.isRegularFile(p)) return Optional.of(p);
		return Optional.empty();
	}

	/** Beim Beenden: alte JAR gegen neue tauschen (Windows: kleiner Helfer, der wartet bis Minecraft zu ist). */
	public static void installOnExit() {
		Path neu = staged;
		if (neu == null || !Files.isRegularFile(neu)) return;
		Optional<Path> old = ownJar();
		if (old.isEmpty()) return; // z. B. beim Entwickeln - dann nichts anfassen
		Path oldJar = old.get();
		Path dest = oldJar.resolveSibling(neu.getFileName().toString());
		try {
			if (System.getProperty("os.name", "").toLowerCase().contains("win")) {
				String ps = "$o='" + q(oldJar) + "';$n='" + q(neu) + "';$d='" + q(dest) + "';"
						+ "for($i=0;$i -lt 120;$i++){try{Remove-Item -LiteralPath $o -Force -ErrorAction Stop;break}catch{Start-Sleep -Milliseconds 500}};"
						+ "if(-not (Test-Path -LiteralPath $o)){Move-Item -LiteralPath $n -Destination $d -Force}";
				new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden",
						"-ExecutionPolicy", "Bypass", "-Command", ps).start();
			} else {
				Files.move(neu, dest, StandardCopyOption.REPLACE_EXISTING);
				if (!dest.equals(oldJar)) Files.deleteIfExists(oldJar);
			}
		} catch (Exception ignored) {
		}
	}

	private static String q(Path p) { return p.toAbsolutePath().toString().replace("'", "''"); }

	/** true, wenn a neuer als b ist (1.10.0 > 1.9.2). */
	static boolean newer(String a, String b) {
		String[] x = a.split("[.+-]"), y = b.split("[.+-]");
		for (int i = 0; i < Math.max(x.length, y.length); i++) {
			int p = i < x.length ? num(x[i]) : 0, r = i < y.length ? num(y[i]) : 0;
			if (p != r) return p > r;
		}
		return false;
	}

	private static int num(String s) {
		try { return Integer.parseInt(s.replaceAll("\\D", "")); } catch (Exception e) { return 0; }
	}
}
