package de.paras.styles.license;

import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Freischaltung: Para Styles laeuft nur, wenn dein Minecraft-Account auf dem Server freigeschaltet ist
 * und der richtige Key eingegeben wurde. Der Key wird einmal gespeichert und danach nie wieder abgefragt.
 */
public final class Gate {
	private Gate() {}

	public enum State { UNKNOWN, CHECKING, OK, NEED_KEY, DENIED }

	public static volatile State state = State.UNKNOWN;
	/** Meldung fuer das Key-Fenster (Fehler oder Hinweis). */
	public static volatile String message = "";
	/** Im Hauptmenue das Key-Fenster zeigen. */
	public static volatile boolean showPrompt;

	private static volatile String token = "";
	private static ScheduledExecutorService pinger;

	/** Darf die Mod gerade benutzt werden? */
	public static boolean allowed() { return state == State.OK || (state == State.CHECKING && wasOk); }

	/** War schon freigeschaltet (damit eine erneute Pruefung im Hintergrund das Menue nicht zuklappt). */
	private static volatile boolean wasOk;

	/** Beim Start von Minecraft. */
	public static void start() {
		LicenseConfig.load();
		if (LicenseConfig.key.isBlank()) { state = State.NEED_KEY; showPrompt = true; return; }
		verifyAsync(LicenseConfig.key);
	}

	/** Vom Key-Fenster: Key pruefen und bei Erfolg speichern. */
	public static void submit(String rawKey) {
		String key = rawKey == null ? "" : rawKey.replaceAll("\\s+", "");
		if (key.isEmpty()) { message = "Bitte einen Key eingeben."; return; }
		verifyAsync(key);
	}

	private static synchronized void verifyAsync(String key) {
		if (state == State.CHECKING) return;
		state = State.CHECKING;
		message = "";
		Thread t = new Thread(() -> {
			try {
				JsonObject r = login(key);
				if (r.has("ok") && r.get("ok").getAsBoolean()) {
					token = r.has("token") ? r.get("token").getAsString() : "";
					LicenseConfig.key = key;
					LicenseConfig.lastOk = System.currentTimeMillis();
					LicenseConfig.save();
					message = "";
					wasOk = true;
					state = State.OK;
					startPinger();
				} else {
					String reason = r.has("reason") ? r.get("reason").getAsString() : "unknown";
					denied(reason, r.has("message") ? r.get("message").getAsString() : null);
				}
			} catch (IOException e) {
				offline(e);
			} catch (Exception e) {
				e.printStackTrace();
				message = "Fehler: " + e.getMessage();
				state = LicenseConfig.key.isBlank() ? State.NEED_KEY : State.DENIED;
			}
		}, "Para Styles Key");
		t.setDaemon(true);
		t.start();
	}

	private static void denied(String reason, String serverMsg) {
		token = "";
		wasOk = false;
		message = switch (reason) {
			case "not_listed" -> "Dein Minecraft-Name ist nicht freigeschaltet.";
			case "disabled" -> "Dein Zugang wurde deaktiviert.";
			case "bad_key" -> "Der Key ist falsch.";
			case "need_key" -> "Bitte Key eingeben.";
			case "unverified" -> "Dein Minecraft-Konto konnte nicht bestaetigt werden. Bist du mit einem echten Account eingeloggt?";
			default -> serverMsg != null ? serverMsg : "Abgelehnt (" + reason + ")";
		};
		// falscher/fehlender Key -> neu eingeben lassen; sonst gesperrt
		boolean keyProblem = reason.equals("bad_key") || reason.equals("need_key");
		if (keyProblem) { LicenseConfig.key = ""; LicenseConfig.save(); }
		state = keyProblem ? State.NEED_KEY : State.DENIED;
		showPrompt = true;
	}

	/** Server nicht erreichbar: weiterlaufen lassen, wenn die letzte Pruefung noch nicht lange her ist. */
	private static void offline(IOException e) {
		long graceMs = LicenseConfig.OFFLINE_GRACE_DAYS * 24L * 3600_000L;
		if (!LicenseConfig.key.isBlank() && LicenseConfig.lastOk > 0 && System.currentTimeMillis() - LicenseConfig.lastOk < graceMs) {
			message = "";
			wasOk = true;
			state = State.OK;
			startPinger();
		} else {
			wasOk = false;
			message = "Server nicht erreichbar (" + e.getMessage() + ").";
			state = LicenseConfig.key.isBlank() ? State.NEED_KEY : State.DENIED;
			showPrompt = true;
		}
	}

	private static JsonObject login(String key) throws IOException {
		if (LicenseConfig.testMode()) return testLogin(key);
		JsonObject ch = LicenseApi.get("/api/challenge");
		if (!ch.has("sid")) throw new IOException("Server antwortet nicht richtig");
		String sid = ch.get("sid").getAsString();
		McAuth.Proof p = McAuth.join(sid);
		JsonObject body = new JsonObject();
		body.addProperty("sid", sid);
		body.addProperty("key", key);
		body.addProperty("name", p.name() == null ? "" : p.name());
		body.addProperty("uuid", p.uuid() == null ? "" : p.uuid());
		body.addProperty("proof", p.joined());
		if (!p.joined() && p.error() != null) System.err.println("[Para Styles] Konto-Pruefung: " + p.error());
		return LicenseApi.post("/api/login", body, 12);
	}

	/** Ohne Server: nur der eingebaute Test-Key zaehlt. */
	private static JsonObject testLogin(String key) {
		try { Thread.sleep(500); } catch (InterruptedException ignored) {}
		JsonObject r = new JsonObject();
		boolean ok = sha256(key).equalsIgnoreCase(LicenseConfig.TEST_KEY_SHA256);
		r.addProperty("ok", ok);
		if (ok) r.addProperty("token", "test");
		else r.addProperty("reason", "bad_key");
		return r;
	}

	private static String sha256(String s) {
		try {
			byte[] d = MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
			StringBuilder sb = new StringBuilder();
			for (byte b : d) sb.append(String.format("%02x", b));
			return sb.toString();
		} catch (Exception e) {
			return "";
		}
	}

	// ------------------------------------------------------------ Online-Meldung
	private static synchronized void startPinger() {
		if (pinger != null || LicenseConfig.testMode()) return;
		pinger = Executors.newSingleThreadScheduledExecutor(r -> {
			Thread t = new Thread(r, "Para Styles Ping");
			t.setDaemon(true);
			return t;
		});
		pinger.scheduleWithFixedDelay(Gate::ping, LicenseConfig.PING_MINUTES, LicenseConfig.PING_MINUTES, TimeUnit.MINUTES);
	}

	private static void ping() {
		if (state != State.OK || token.isEmpty()) return;
		try {
			JsonObject b = new JsonObject();
			b.addProperty("token", token);
			JsonObject r = LicenseApi.post("/api/ping", b, 10);
			if (r.has("ok") && r.get("ok").getAsBoolean()) {
				LicenseConfig.lastOk = System.currentTimeMillis();
				LicenseConfig.save();
				return;
			}
			String reason = r.has("reason") ? r.get("reason").getAsString() : "unknown";
			if (reason.equals("expired") || reason.equals("bad_token")) {
				verifyAsync(LicenseConfig.key); // neu anmelden (Menue bleibt offen)
			} else {
				denied(reason, null);
			}
		} catch (IOException ignored) {
			// Server gerade nicht da - egal, naechstes Mal wieder
		}
	}

	/** Beim Beenden: dem Server sagen, dass man nicht mehr online ist. */
	public static void leave() {
		if (state != State.OK || token.isEmpty() || LicenseConfig.testMode()) return;
		try {
			JsonObject b = new JsonObject();
			b.addProperty("token", token);
			LicenseApi.post("/api/leave", b, 2);
		} catch (Exception ignored) {
		}
	}

	/** Nur fuer die Anzeige im Key-Fenster. */
	public static boolean isChecking() { return state == State.CHECKING; }

	static Minecraft mc() { return Minecraft.getInstance(); }
}
