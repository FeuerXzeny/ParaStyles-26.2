package de.paras.admin;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.fabricmc.loader.api.FabricLoader;
import org.lwjgl.glfw.GLFW;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static de.paras.admin.AdminUi.*;

/**
 * Para Admin: wer darf Para Styles nutzen, wer ist gerade online.
 * Oben Suche, darunter die Reiter "Alle" / "Nutzer" und der Filter "Only online".
 */
public class AdminScreen extends Screen {
	private static final int HEAD = 26, ROW = 30, FOOT = 40;

	static final class User {
		String uuid, name;
		boolean enabled, activated, online;
		long lastSeen;
	}

	// ---- Daten
	private volatile List<User> users = new ArrayList<>();
	private volatile boolean loading;
	private volatile String loadError = "";
	private long lastFetch;
	private boolean loadedOnce;

	// ---- Ansicht
	private boolean settings;
	private int tab; // 0 Alle, 1 Nutzer (= freigeschaltet)
	private boolean onlyOnline;
	private String search = "", nameText = "", serverText = "", tokenText = "";
	private int scroll;
	private EditBox searchBox, nameBox, serverBox, tokenBox;

	// ---- Zustand
	private String confirmId = "";
	private long confirmUntil;
	private String toast = "";
	private int toastColor = GREEN;
	private long toastUntil;
	private String settingsMsg = "";
	private int settingsColor = MUTED;
	private boolean adding;
	/** Neu erzeugter Key (wird nur einmal angezeigt). */
	private String panelKey, panelName;

	public AdminScreen() {
		super(Component.literal("Para Admin"));
		serverText = AdminConfig.get().server;
		tokenText = AdminConfig.get().token;
		settings = !AdminConfig.get().configured();
	}

	@Override public boolean isPauseScreen() { return false; }

	@Override
	public void onClose() { this.minecraft.gui.setScreen(null); }

	// ------------------------------------------------------------ Layout
	private int W() { return Math.min(470, this.width - 16); }
	private int H() { return Math.min(this.height - 16, 330); }
	private int X() { return (this.width - W()) / 2; }
	private int Y() { return (this.height - H()) / 2; }
	private int listTop() { return Y() + 80; }
	private int listBottom() { return Y() + H() - FOOT; }
	private int listLeft() { return X() + 10; }
	private int listWidth() { return W() - 20; }

	@Override
	protected void init() {
		searchBox = new EditBox(this.font, 0, 0, 100, 16, Component.literal("Suche"));
		searchBox.setMaxLength(32);
		searchBox.setValue(search);
		searchBox.setResponder(s -> { search = s; scroll = 0; });
		nameBox = new EditBox(this.font, 0, 0, 100, 16, Component.literal("Minecraft-Name"));
		nameBox.setMaxLength(16);
		nameBox.setValue(nameText);
		nameBox.setResponder(s -> nameText = s);
		serverBox = new EditBox(this.font, 0, 0, 100, 16, Component.literal("Server"));
		serverBox.setMaxLength(200);
		serverBox.setValue(serverText);
		serverBox.setResponder(s -> serverText = s);
		tokenBox = new EditBox(this.font, 0, 0, 100, 16, Component.literal("Passwort"));
		tokenBox.setMaxLength(200);
		tokenBox.setValue(tokenText);
		tokenBox.setResponder(s -> tokenText = s);
		this.addRenderableWidget(searchBox);
		this.addRenderableWidget(nameBox);
		this.addRenderableWidget(serverBox);
		this.addRenderableWidget(tokenBox);
		if (!settings && !loadedOnce) fetch();
	}

	/** Nicht benutzte Felder aus dem Bild schieben, benutzte hinsetzen. */
	private void placeBoxes() {
		int x = X(), y = Y(), w = W();
		boolean list = !settings && panelKey == null;
		boolean set = settings && panelKey == null;
		place(searchBox, list, x + 10, y + 34, w - 20);
		place(nameBox, list, x + 10, y + H() - FOOT + 12, w - 20 - 122);
		place(serverBox, set, x + 20, y + 64, w - 40);
		place(tokenBox, set, x + 20, y + 112, w - 40);
	}

	private void place(EditBox b, boolean show, int x, int y, int w) {
		if (show) { b.setX(x); b.setY(y); b.setWidth(w); }
		else { b.setX(-2000); b.setY(-2000); if (b.isFocused()) b.setFocused(false); }
	}

	// ------------------------------------------------------------ Daten
	private void fetch() {
		if (loading) return;
		loading = true;
		lastFetch = System.currentTimeMillis();
		AdminApi.call("GET", "/admin/users", null).thenAccept(r -> Minecraft.getInstance().execute(() -> {
			loading = false;
			loadedOnce = true;
			if (r.has("ok") && r.get("ok").getAsBoolean() && r.has("users")) {
				List<User> l = new ArrayList<>();
				JsonArray arr = r.getAsJsonArray("users");
				for (JsonElement e : arr) {
					JsonObject o = e.getAsJsonObject();
					User u = new User();
					u.uuid = o.get("uuid").getAsString();
					u.name = o.get("name").getAsString();
					u.enabled = o.get("enabled").getAsBoolean();
					u.activated = o.get("activated").getAsBoolean();
					u.online = o.get("online").getAsBoolean();
					u.lastSeen = o.get("lastSeen").getAsLong();
					l.add(u);
				}
				users = l;
				loadError = "";
			} else {
				loadError = AdminApi.text(r, "Laden fehlgeschlagen");
			}
		}));
	}

	private void say(String s, int color) { toast = s; toastColor = color; toastUntil = System.currentTimeMillis() + 4500; }

	private void addUser() {
		String n = nameText.trim();
		if (adding) return;
		if (!n.matches("\\w{3,16}")) { say("Bitte einen gültigen Minecraft-Namen eingeben.", RED); return; }
		adding = true;
		JsonObject b = new JsonObject();
		b.addProperty("name", n);
		AdminApi.call("POST", "/admin/users", b).thenAccept(r -> Minecraft.getInstance().execute(() -> {
			adding = false;
			if (r.has("ok") && r.get("ok").getAsBoolean()) {
				panelKey = r.get("key").getAsString();
				panelName = r.getAsJsonObject("user").get("name").getAsString();
				nameText = "";
				nameBox.setValue("");
				fetch();
			} else {
				say(AdminApi.text(r, "Hinzufügen fehlgeschlagen"), RED);
			}
		}));
	}

	private void setEnabled(User u) {
		boolean now = !u.enabled;
		u.enabled = now; // sofort anzeigen
		if (!now) u.online = false;
		JsonObject b = new JsonObject();
		b.addProperty("enabled", now);
		AdminApi.call("POST", "/admin/users/" + u.uuid + "/enabled", b).thenAccept(r -> Minecraft.getInstance().execute(() -> {
			if (!(r.has("ok") && r.get("ok").getAsBoolean())) { say(AdminApi.text(r, "Konnte nicht geändert werden"), RED); }
			fetch();
		}));
	}

	private void rekey(User u) {
		AdminApi.call("POST", "/admin/users/" + u.uuid + "/rekey", new JsonObject()).thenAccept(r -> Minecraft.getInstance().execute(() -> {
			if (r.has("ok") && r.get("ok").getAsBoolean()) {
				panelKey = r.get("key").getAsString();
				panelName = u.name;
				fetch();
			} else say(AdminApi.text(r, "Neuer Key fehlgeschlagen"), RED);
		}));
	}

	private void delete(User u) {
		AdminApi.call("DELETE", "/admin/users/" + u.uuid, null).thenAccept(r -> Minecraft.getInstance().execute(() -> {
			if (r.has("ok") && r.get("ok").getAsBoolean()) say(u.name + " entfernt.", GREEN);
			else say(AdminApi.text(r, "Entfernen fehlgeschlagen"), RED);
			fetch();
		}));
	}

	private void copyKey() {
		if (panelKey == null) return;
		if (Clip.copy(panelKey)) { say("Key kopiert – jetzt einfach einfügen und verschicken.", GREEN); return; }
		try {
			java.nio.file.Path f = FabricLoader.getInstance().getConfigDir().resolve("para_admin_key.txt");
			Files.writeString(f, panelKey, StandardCharsets.UTF_8);
			say("Kopieren ging nicht – Key liegt in config/para_admin_key.txt (danach löschen!).", GOLD);
		} catch (Exception e) {
			say("Kopieren ging nicht.", RED);
		}
	}

	private void testSettings() {
		settingsMsg = "Teste ...";
		settingsColor = MUTED;
		String srv = normalize(serverText), tok = tokenText.trim();
		AdminApi.call(srv, tok, "GET", "/admin/ping", null).thenAccept(r -> Minecraft.getInstance().execute(() -> {
			if (r.has("ok") && r.get("ok").getAsBoolean()) {
				AdminConfig c = AdminConfig.get();
				c.server = srv;
				c.token = tok;
				AdminConfig.save();
				settingsMsg = "Verbunden ✓ – gespeichert.";
				settingsColor = GREEN;
				settings = false;
				loadedOnce = false;
				say("Verbunden ✓", GREEN);
				fetch();
			} else {
				settingsMsg = AdminApi.text(r, "Verbindung fehlgeschlagen");
				settingsColor = RED;
			}
		}));
	}

	private static String normalize(String s) {
		s = s.trim();
		if (!s.isEmpty() && !s.startsWith("http")) s = "https://" + s;
		while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
		return s;
	}

	// ------------------------------------------------------------ Ansicht
	private List<User> view() {
		List<User> out = new ArrayList<>();
		String q = search.trim().toLowerCase(Locale.ROOT);
		for (User u : users) {
			if (tab == 1 && !u.enabled) continue;
			if (onlyOnline && !u.online) continue;
			if (!q.isEmpty() && !u.name.toLowerCase(Locale.ROOT).contains(q)) continue;
			out.add(u);
		}
		return out;
	}

	private int count(int which) {
		int n = 0;
		for (User u : users) if (which == 0 || u.enabled) n++;
		return n;
	}

	private int onlineCount() {
		int n = 0;
		for (User u : users) if (u.online) n++;
		return n;
	}

	private static String ago(long t) {
		long s = Math.max(0, (System.currentTimeMillis() - t) / 1000);
		if (s < 60) return "vor " + s + " Sek.";
		if (s < 3600) return "vor " + s / 60 + " Min.";
		if (s < 172800) return "vor " + s / 3600 + " Std.";
		return "vor " + s / 86400 + " Tagen";
	}

	private String statusText(User u) {
		if (!u.enabled) return "ausgeschaltet";
		if (u.online) return "online";
		if (!u.activated) return "noch nicht aktiviert";
		return u.lastSeen > 0 ? "zuletzt " + ago(u.lastSeen) : "offline";
	}

	private int statusColor(User u) {
		if (!u.enabled) return RED;
		if (u.online) return GREEN;
		if (!u.activated) return GOLD;
		return DIM;
	}

	// ------------------------------------------------------------ Zeichnen
	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		g.fill(0, 0, this.width, this.height, 0xA0000000);
		if (!settings && !loading && System.currentTimeMillis() - lastFetch > 20_000 && AdminConfig.get().configured()) fetch();
		placeBoxes();

		int x = X(), y = Y(), w = W(), h = H();
		round(g, x - 1, y - 1, w + 2, h + 2, alpha(ACCENT, 110));
		round(g, x, y, w, h, BG);

		header(g, mx, my);
		if (settings) settingsView(g, mx, my);
		else listView(g, mx, my);

		super.extractRenderState(g, mx, my, delta);
		overlays(g);
		if (panelKey != null) keyPanel(g, mx, my);
	}

	private void header(GuiGraphicsExtractor g, int mx, int my) {
		int x = X(), y = Y(), w = W();
		g.pose().pushMatrix();
		g.pose().translate(x + 10, y + 7);
		g.pose().scale(1.3f);
		text(g, font, "Para", 0, 0, ACCENT);
		g.pose().popMatrix();
		text(g, font, "Admin", x + 10 + (int) (font.width("Para") * 1.3f) + 4, y + 9, TEXT);
		int bw = 84, bx = x + w - bw - 8;
		button(g, font, settings ? "Zurück" : "Einstellungen", bx, y + 5, bw, 17, mx, my, CARD, TEXT);
		if (!settings) {
			int rw = 64;
			button(g, font, loading ? "Lade ..." : "Neu laden", bx - rw - 6, y + 5, rw, 17, mx, my, CARD, TEXT);
		}
		g.fill(x, y + HEAD, x + w, y + HEAD + 1, LINE);
	}

	private void listView(GuiGraphicsExtractor g, int mx, int my) {
		int x = X(), y = Y(), w = W();
		// Reiter + Filter
		String[] tabs = {"Alle (" + count(0) + ")", "Nutzer (" + count(1) + ")"};
		int tx = x + 10, ty = y + 56;
		for (int i = 0; i < 2; i++) {
			int tw = font.width(tabs[i]) + 22;
			boolean on = tab == i, hov = inside(mx, my, tx, ty, tw, 18);
			framed(g, tx, ty, tw, 18, on ? alpha(ACCENT, 70) : (hov ? CARD_HOVER : CARD), on ? ACCENT : LINE);
			center(g, font, tabs[i], tx + tw / 2, ty + 5, on ? TEXT : MUTED);
			tx += tw + 4;
		}
		String lbl = "Only online (" + onlineCount() + ")";
		int cbw = font.width(lbl) + 18, cbx = x + w - 10 - cbw;
		boolean chov = inside(mx, my, cbx, ty, cbw, 18);
		framed(g, cbx, ty + 4, 10, 10, onlyOnline ? ACCENT : CARD, chov ? ACCENT : alpha(0xFFFFFF, 90));
		if (onlyOnline) g.fill(cbx + 3, ty + 7, cbx + 7, ty + 11, 0xFF0B0F1A);
		text(g, font, lbl, cbx + 15, ty + 5, onlyOnline ? TEXT : MUTED);

		// Liste
		int lt = listTop(), lb = listBottom(), lx = listLeft(), lw = listWidth();
		List<User> v = view();
		int total = v.size() * ROW;
		scroll = Math.max(0, Math.min(scroll, Math.max(0, total - (lb - lt))));
		g.enableScissor(lx, lt, lx + lw, lb);
		for (int i = 0; i < v.size(); i++) {
			int ry = lt + i * ROW - scroll;
			if (ry + ROW < lt || ry > lb) continue;
			row(g, v.get(i), lx, ry, lw, mx, my);
		}
		g.disableScissor();
		if (v.isEmpty()) {
			String msg = loading && !loadedOnce ? "Lade ..." : !loadError.isEmpty() ? loadError
					: users.isEmpty() ? "Noch niemand in der Liste. Unten einen Namen hinzufügen." : "Nichts gefunden.";
			center(g, font, fit(font, msg, lw - 20), x + w / 2, lt + 30, loadError.isEmpty() ? MUTED : RED);
		} else if (!loadError.isEmpty()) {
			text(g, font, fit(font, loadError, lw), lx, lb - 10, RED);
		}
		if (total > lb - lt) { // Scrollleiste
			int bh = Math.max(14, (lb - lt) * (lb - lt) / total);
			int by = lt + (int) ((long) (lb - lt - bh) * scroll / Math.max(1, total - (lb - lt)));
			g.fill(lx + lw + 3, by, lx + lw + 5, by + bh, alpha(0xFFFFFF, 80));
		}

		// Fuss: Name hinzufuegen
		int fy = y + H() - FOOT;
		g.fill(x, fy, x + w, fy + 1, LINE);
		int bx = x + w - 10 - 112;
		button(g, font, adding ? "Füge hinzu ..." : "+ Hinzufügen", bx, fy + 11, 112, 18, mx, my, alpha(ACCENT, 210), 0xFF0B0F1A);
	}

	private void row(GuiGraphicsExtractor g, User u, int x, int y, int w, int mx, int my) {
		boolean hov = inside(mx, my, x, y, w, ROW - 3);
		framed(g, x, y, w, ROW - 3, hov ? CARD_HOVER : CARD, LINE);
		int dot = u.online ? GREEN : (!u.enabled ? RED : alpha(0xFFFFFF, 70));
		round(g, x + 8, y + 9, 8, 8, dot);
		// rechts: Schalter, Key, Entfernen
		int rx = x + w - 6;
		int delW = 22, keyW = 38, swW = 40;
		int delX = rx - delW, keyX = delX - 4 - keyW, swX = keyX - 8 - swW;
		boolean confirmDel = (u.uuid + ":del").equals(confirmId) && System.currentTimeMillis() < confirmUntil;
		boolean confirmKey = (u.uuid + ":key").equals(confirmId) && System.currentTimeMillis() < confirmUntil;
		int nameMax = swX - (x + 24) - 8;
		text(g, font, fit(font, u.name, nameMax), x + 24, y + 4, u.enabled ? TEXT : MUTED);
		text(g, font, fit(font, statusText(u), nameMax), x + 24, y + 15, statusColor(u));
		// Schalter
		round(g, swX, y + 6, swW, 14, u.enabled ? alpha(GREEN, 200) : 0xFF2A3040);
		int knob = u.enabled ? swX + swW - 14 : swX + 2;
		round(g, knob, y + 8, 12, 10, 0xFFF1F5F9);
		center(g, font, u.enabled ? "AN" : "AUS", u.enabled ? swX + 11 : swX + swW - 12, y + 9, u.enabled ? 0xFF0B0F1A : MUTED);
		// Key
		button(g, font, confirmKey ? "Sicher?" : "Key", keyX, y + 6, keyW, 14, mx, my, confirmKey ? alpha(GOLD, 220) : 0xFF2A3040, confirmKey ? 0xFF0B0F1A : TEXT);
		// Entfernen
		button(g, font, confirmDel ? "?" : "✕", delX, y + 6, delW, 14, mx, my, confirmDel ? alpha(RED, 230) : 0xFF2A3040, confirmDel ? 0xFF0B0F1A : RED);
	}

	private void settingsView(GuiGraphicsExtractor g, int mx, int my) {
		int x = X(), y = Y(), w = W();
		text(g, font, "Verbindung zum Lizenz-Server", x + 20, y + 38, ACCENT);
		text(g, font, "Server-Adresse (z. B. https://para-lizenz.name.workers.dev)", x + 20, y + 52, MUTED);
		text(g, font, "Admin-Passwort (ADMIN_TOKEN aus Cloudflare)", x + 20, y + 100, MUTED);
		int bw = 150, by = y + 140;
		button(g, font, "Speichern & testen", x + 20, by, bw, 20, mx, my, alpha(ACCENT, 210), 0xFF0B0F1A);
		if (!settingsMsg.isEmpty()) text(g, font, fit(font, settingsMsg, w - 40), x + 20, by + 30, settingsColor);
		text(g, font, "Das Passwort steht nur auf diesem PC (config/para_admin.json).", x + 20, y + H() - 22, DIM);
	}

	/** Dinge, die ueber den Eingabefeldern liegen muessen. */
	private void overlays(GuiGraphicsExtractor g) {
		if (panelKey != null) return;
		if (!settings) {
			if (searchBox.getValue().isEmpty() && !searchBox.isFocused()) text(g, font, "Suche", searchBox.getX() + 4, searchBox.getY() + 4, DIM);
			if (nameBox.getValue().isEmpty() && !nameBox.isFocused()) text(g, font, "Minecraft-Name hinzufügen", nameBox.getX() + 4, nameBox.getY() + 4, DIM);
			if (System.currentTimeMillis() < toastUntil) {
				String t = fit(font, toast, W() - 20);
				text(g, font, t, X() + 10, Y() + H() - 11, toastColor);
			}
		}
	}

	private void keyPanel(GuiGraphicsExtractor g, int mx, int my) {
		g.fill(0, 0, this.width, this.height, 0xC0000000);
		int pw = Math.min(400, this.width - 20), ph = 128;
		int px = (this.width - pw) / 2, py = (this.height - ph) / 2;
		round(g, px - 1, py - 1, pw + 2, ph + 2, alpha(ACCENT, 160));
		round(g, px, py, pw, ph, 0xFF0B0F1A);
		center(g, font, "Neuer Key für " + panelName, this.width / 2, py + 12, ACCENT);
		center(g, font, "Wird nur jetzt angezeigt. Schick ihn dem Spieler (z. B. per Discord).", this.width / 2, py + 28, MUTED);
		String shown = panelKey.length() > 36 ? panelKey.substring(0, 28) + " … " + panelKey.substring(panelKey.length() - 6) : panelKey;
		framed(g, px + 16, py + 46, pw - 32, 18, CARD, LINE);
		center(g, font, shown, this.width / 2, py + 51, TEXT);
		center(g, font, panelKey.length() + " Zeichen – kopiert wird der ganze Key", this.width / 2, py + 68, DIM);
		button(g, font, "Kopieren", px + 16, py + ph - 30, (pw - 40) / 2, 20, mx, my, alpha(ACCENT, 210), 0xFF0B0F1A);
		button(g, font, "Schließen", px + 24 + (pw - 40) / 2, py + ph - 30, (pw - 40) / 2, 20, mx, my, 0xFF2A3040, TEXT);
		if (System.currentTimeMillis() < toastUntil) center(g, font, fit(font, toast, pw - 20), this.width / 2, py + ph - 44, toastColor);
	}

	// ------------------------------------------------------------ Eingaben
	@Override
	public boolean mouseClicked(MouseButtonEvent e, boolean dbl) {
		double mx = e.x(), my = e.y();
		if (panelKey != null) { // Fenster mit dem neuen Key blockiert alles andere
			int pw = Math.min(400, this.width - 20), ph = 128;
			int px = (this.width - pw) / 2, py = (this.height - ph) / 2;
			if (inside(mx, my, px + 16, py + ph - 30, (pw - 40) / 2, 20)) copyKey();
			else if (inside(mx, my, px + 24 + (pw - 40) / 2, py + ph - 30, (pw - 40) / 2, 20)) panelKey = null;
			return true;
		}
		if (super.mouseClicked(e, dbl)) return true;
		int x = X(), y = Y(), w = W();
		// Kopfzeile
		int bw = 84, bx = x + w - bw - 8;
		if (inside(mx, my, bx, y + 5, bw, 17)) {
			settings = !settings;
			settingsMsg = "";
			if (!settings && AdminConfig.get().configured()) fetch();
			return true;
		}
		if (settings) {
			if (inside(mx, my, x + 20, y + 140, 150, 20)) { testSettings(); return true; }
			return false;
		}
		if (inside(mx, my, bx - 64 - 6, y + 5, 64, 17)) { fetch(); return true; }
		// Reiter
		String[] tabs = {"Alle (" + count(0) + ")", "Nutzer (" + count(1) + ")"};
		int tx = x + 10, ty = y + 56;
		for (int i = 0; i < 2; i++) {
			int tw = font.width(tabs[i]) + 22;
			if (inside(mx, my, tx, ty, tw, 18)) { tab = i; scroll = 0; return true; }
			tx += tw + 4;
		}
		String lbl = "Only online (" + onlineCount() + ")";
		int cbw = font.width(lbl) + 18, cbx = x + w - 10 - cbw;
		if (inside(mx, my, cbx, ty, cbw, 18)) { onlyOnline = !onlyOnline; scroll = 0; return true; }
		// Hinzufuegen
		int fy = y + H() - FOOT;
		if (inside(mx, my, x + w - 10 - 112, fy + 11, 112, 18)) { addUser(); return true; }
		// Zeilen
		int lt = listTop(), lb = listBottom(), lx = listLeft(), lw = listWidth();
		if (my >= lt && my < lb && mx >= lx && mx < lx + lw) {
			List<User> v = view();
			int i = (int) ((my - lt + scroll) / ROW);
			if (i >= 0 && i < v.size()) {
				User u = v.get(i);
				int ry = lt + i * ROW - scroll;
				int rx = lx + lw - 6, delX = rx - 22, keyX = delX - 4 - 38, swX = keyX - 8 - 40;
				if (inside(mx, my, swX, ry + 6, 40, 14)) { setEnabled(u); return true; }
				if (inside(mx, my, keyX, ry + 6, 38, 14)) {
					if ((u.uuid + ":key").equals(confirmId) && System.currentTimeMillis() < confirmUntil) { confirmId = ""; rekey(u); }
					else { confirmId = u.uuid + ":key"; confirmUntil = System.currentTimeMillis() + 3500; say("Nochmal klicken: erzeugt einen NEUEN Key, der alte wird ungültig.", GOLD); }
					return true;
				}
				if (inside(mx, my, delX, ry + 6, 22, 14)) {
					if ((u.uuid + ":del").equals(confirmId) && System.currentTimeMillis() < confirmUntil) { confirmId = ""; delete(u); }
					else { confirmId = u.uuid + ":del"; confirmUntil = System.currentTimeMillis() + 3500; say("Nochmal klicken: " + u.name + " wird entfernt.", GOLD); }
					return true;
				}
			}
		}
		return false;
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double sx, double sy) {
		if (panelKey == null && !settings && inside(mx, my, listLeft(), listTop(), listWidth(), listBottom() - listTop())) {
			scroll = Math.max(0, scroll - (int) (sy * 18));
			return true;
		}
		return super.mouseScrolled(mx, my, sx, sy);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		int k = event.key();
		if (k == GLFW.GLFW_KEY_ESCAPE && panelKey != null) { panelKey = null; return true; }
		if (k == GLFW.GLFW_KEY_ENTER || k == GLFW.GLFW_KEY_KP_ENTER) {
			if (panelKey != null) return true;
			if (!settings && nameBox.isFocused()) { addUser(); return true; }
			if (settings && (serverBox.isFocused() || tokenBox.isFocused())) { testSettings(); return true; }
		}
		return super.keyPressed(event);
	}
}
