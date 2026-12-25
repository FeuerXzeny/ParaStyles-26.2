package de.paras.styles.ui;

import de.paras.styles.Applier;
import de.paras.styles.PresetCode;
import de.paras.styles.PreviewTex;
import de.paras.styles.SoundPreview;
import de.paras.styles.StyleConfig;
import de.paras.styles.StyleStore;
import de.paras.styles.StylesClient;
import de.paras.styles.Theme;
import de.paras.styles.core.Cats;
import de.paras.styles.core.Painted;
import de.paras.styles.core.PackScanner;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Das Para-Styles-Menü: Reiter links, Styles als Raster, Suche oben, Buttons unten, Einstellungen oben rechts. */
public class StylesScreen extends Screen {
	private static final int SIDE_W = 150, HEAD_H = 28, FOOT_H = 30;

	private EditBox search;
	private String query = "";
	private int tab;            // 0 ITEMS, 1 EXTRAS, 2 FAVORITEN
	private boolean settings;   // Einstellungen offen?
	private String cat;         // aktueller Reiter (Cat-ID oder "x:...")
	private double sideScroll, gridScroll;
	/** Eigene Styles loeschen: erster Klick fragt nach, zweiter loescht. */
	private String delPending = "";
	private long delUntil;
	private boolean draggingHand;
	private ControlList settingsList;
	private boolean presets;    // Presets offen?
	private boolean packs;      // Pack-Liste offen?
	private double packScroll;
	private EditBox presetName;
	private String presetTyped = "";
	private double presetScroll;
	private int confirmDelete = -1;
	private static Map<String, Item> items;

	public StylesScreen() {
		super(Component.literal("Para Styles"));
		StyleConfig c = StyleConfig.get();
		tab = c.lastTab;
		cat = c.lastCat;
	}

	@Override public boolean isPauseScreen() { return false; }
	@Override public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float delta) {}

	// ------------------------------------------------------------ Aufbau

	private int px() { return 10; }
	private int py() { return 10; }
	private int pw() { return this.width - 20; }
	private int ph() { return this.height - 20; }
	private int mainX() { return px() + SIDE_W + 10; }
	private int mainW() { return pw() - SIDE_W - 20; }
	private int gridY() { return py() + HEAD_H + 44; }
	private int gridH() { return ph() - HEAD_H - 44 - FOOT_H - 6; }
	private int tile() { return new int[]{48, 62, 78}[Math.floorMod(StyleConfig.get().tileSize, 3)]; }
	private int gap() { return 6; }
	private int cols() { return Math.max(1, (mainW() + gap()) / (tile() + gap())); }

	@Override
	protected void init() {
		search = new EditBox(this.font, 0, 0, 160, 16, Component.literal("Suchen"));
		search.setHint(Component.literal("Suchen ..."));
		search.setValue(query);
		search.setResponder(s -> { query = s; sideScroll = 0; gridScroll = 0; });
		this.addRenderableWidget(search);
		presetName = new EditBox(this.font, 0, 0, 160, 18, Component.literal("Preset-Name"));
		presetName.setHint(Component.literal("Name, z.B. Crystal PvP"));
		presetName.setMaxLength(24);
		presetName.setValue(presetTyped);
		presetName.setResponder(v -> presetTyped = v);
		this.addRenderableWidget(presetName);
		buildSettings();
		if (!StyleStore.scanned() && !StyleStore.busy) StyleStore.scanAsync(() -> {});
	}

	private void buildSettings() {
		StyleConfig c = StyleConfig.get();
		settingsList = new ControlList(this.font);
		settingsList.add(ControlList.header("Hintergrund"))
			.add(ControlList.cycle("Stil", Theme.BG_NAMES, () -> c.bgStyle, v -> c.bgStyle = v))
			.add(ControlList.cycle("Motiv im Fenster", de.paras.styles.core.Motifs.NAMES, () -> c.motif, v -> c.motif = v))
			.add(ControlList.slider("Motiv-Abdunklung", 0, 80, 5, () -> c.motifDim, v -> c.motifDim = (int) v, v -> (int) v + "%"))
			.add(ControlList.slider("Abdunklung (Glas)", 0, 90, 5, () -> c.dim, v -> c.dim = (int) v, v -> (int) v + "%"))
			.add(ControlList.toggle("Partikel", () -> c.particles, v -> c.particles = v))
			.add(ControlList.cycle("Partikel-Art", Theme.PARTICLE_NAMES, () -> c.particleStyle, v -> c.particleStyle = v))
			.add(ControlList.header("Farben"))
			.add(ControlList.swatches("Akzentfarbe", Theme.ACCENTS, () -> c.accent, v -> c.accent = v, true))
			.add(ControlList.toggle("Regenbogen-Akzent", () -> c.rainbow, v -> c.rainbow = v))
			.add(ControlList.header("Kacheln"))
			.add(ControlList.cycle("Kachelgröße", Theme.TILE_NAMES, () -> c.tileSize, v -> c.tileSize = v))
			.add(ControlList.toggle("Packnamen anzeigen", () -> c.packNames, v -> c.packNames = v))
			.add(ControlList.toggle("Leuchtender Rahmen bei Auswahl", () -> c.tileGlow, v -> c.tileGlow = v))
			.add(ControlList.header("Inventar"))
			.add(ControlList.toggle("Rezeptbuch unsichtbar", () -> c.hideBook, v -> c.hideBook = v))
			.add(ControlList.header("Größe in der Hand"))
			.add(ControlList.toggle("Größe in der Hand aktiv", () -> c.handEnabled, v -> c.handEnabled = v))
			.add(ControlList.button("Alle Hand-Größen zurücksetzen", null, () -> { c.hand.clear(); StyleConfig.save(); }, true))
			.add(ControlList.header("Updates"))
			.add(ControlList.cycle("Updates", new String[]{"Automatisch", "Fragen", "Aus"}, () -> c.updateMode, v -> c.updateMode = v))
			.add(ControlList.button("Jetzt nach Updates suchen", () -> "Jetzt nach Updates suchen  (du hast v" + de.paras.styles.update.Updater.current() + ")",
					() -> { de.paras.styles.update.Updater.checkAsync(true); this.minecraft.gui.setScreen(new de.paras.styles.update.UpdateScreen(this)); }, false))
			.add(ControlList.header("Info"))
			.add(ControlList.info("Packs-Ordner: .minecraft/resourcepacks"))
			.add(ControlList.info("Erzeugtes Pack: ParasStyles (wird bei Anwenden neu gebaut)"));
	}

	static ItemStack icon(String id) {
		if (items == null) {
			items = new HashMap<>();
			for (Item it : BuiltInRegistries.ITEM) items.put(BuiltInRegistries.ITEM.getKey(it).toString(), it);
		}
		Item it = items.get(id);
		return it == null ? ItemStack.EMPTY : new ItemStack(it);
	}

	/** Icon für einen Extras-Reiter ("x:block/diamond_ore" -> minecraft:diamond_ore, wenn es das Item gibt). */
	private static ItemStack extraIcon(String key) {
		String n = key.substring(key.indexOf('/') + 1);
		ItemStack st = icon("minecraft:" + n);
		if (st.isEmpty()) st = icon("minecraft:" + n.replace("_top", "").replace("_side", "").replace("_front", ""));
		return st;
	}

	static String catName(String key) {
		if (key.startsWith("#")) return key.substring(1);
		return Cats.name(key);
	}

	static ItemStack keyIcon(String key) {
		return key.startsWith("x:") ? extraIcon(key) : icon(Cats.icon(key));
	}

	private static boolean isSound(String key) { return key.startsWith("snd:"); }
	/** Reiter, bei denen "Größe in der Hand" Sinn ergibt. */
	private static boolean handable(String key) {
		return key.startsWith("x:") || (Cats.byId(key) != null && !Cats.byId(key).items().isEmpty());
	}

	private List<String> sideCache, sideKeys;
	private String sideFor;

	/** Einträge der Seitenleiste; "#..." = Überschrift. Nur neu bauen, wenn sich Suche, Reiter oder Scan ändern. */
	private List<String> sideEntries() {
		if (tab == 2) return buildSide(); // Favoriten: kurz und änderbar
		List<String> keys = StyleStore.extraKeys();
		String k = tab + "|" + query;
		if (sideCache == null || sideKeys != keys || !k.equals(sideFor)) { sideCache = buildSide(); sideKeys = keys; sideFor = k; }
		return sideCache;
	}

	private List<String> buildSide() {
		List<String> l = new ArrayList<>();
		String q = query.toLowerCase(Locale.ROOT).trim();
		if (tab == 0) {
			for (Cats.Cat c : Cats.MAIN) if (q.isEmpty() || c.name().toLowerCase(Locale.ROOT).contains(q)) l.add(c.id());
			List<String> blocks = new ArrayList<>();
			for (String k : StyleStore.extraKeys())
				if (q.isEmpty() || catName(k).toLowerCase(Locale.ROOT).contains(q) || k.contains(q)) blocks.add(k);
			if (!blocks.isEmpty()) { l.add("#BLÖCKE & ITEMS AUS DEINEN PACKS"); l.addAll(blocks); }
		} else if (tab == 2) {
			for (String k : StyleConfig.get().favorites)
				if (q.isEmpty() || catName(k).toLowerCase(Locale.ROOT).contains(q)) l.add(k);
		} else {
			l.add("#RÜSTUNG");
			l.add("glint");
			l.add("#SOUNDS");
			for (Cats.SoundCat c : Cats.SOUNDS) l.add(c.id());
			l.add("#HUD");
			l.add("hotbar");
			l.add("#GUI");
			l.add("gui_inventory");
			l.add("gui_chest");
			l.add("gui_anvil");
			l.add("#HIMMEL");
			l.add("sky");
			if (!q.isEmpty()) l.removeIf(k -> !k.startsWith("#") && !catName(k).toLowerCase(Locale.ROOT).contains(q));
		}
		return l;
	}

	private List<PackScanner.Style> gridEntries() {
		return StyleStore.forKey(cat);
	}

	// ------------------------------------------------------------ Zeichnen

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		StyleConfig c = StyleConfig.get();
		uploads = 4;
		backdrop(g);
		int x = px(), y = py(), w = pw(), h = ph();
		Ui.round(g, x - 1, y - 1, w + 2, h + 2, Theme.accentA(90));
		if (!drawMotif(g, x, y, w, h)) Ui.round(g, x, y, w, h, Theme.glass() ? 0xC00B0F1A : 0xE60B0F1A);

		header(g, mx, my);
		presetName.visible = presets && !settings;
		if (presets && !settings) {
			presetsView(g, mx, my);
		} else if (packs && !settings) {
			packsView(g, mx, my);
		} else if (settings) {
			settingsList.bounds(x + 16, y + HEAD_H + 10, w - 32, h - HEAD_H - FOOT_H - 16);
			settingsList.render(g, mx, my);
		} else {
			sidebar(g, mx, my);
			main(g, mx, my);
		}
		footer(g, mx, my);
		super.extractRenderState(g, mx, my, delta);
	}

	/** Gekürzte Namen merken: Textbreiten in jedem Bild neu zu messen ist teuer. */
	private final Map<String, String> fitted = new HashMap<>();

	private String fit(String name, int maxW) {
		String k = maxW + "|" + name, r = fitted.get(k);
		if (r != null) return r;
		if (fitted.size() > 3000) fitted.clear();
		r = name.replaceAll("(?i)\\.zip$", "");
		while (font.width(r) > maxW && r.length() > 2) r = r.substring(0, r.length() - 2) + ".";
		fitted.put(k, r);
		return r;
	}

	/** So viele Vorschauen dürfen in diesem Bild noch hochgeladen werden (sonst ruckelt es beim Scrollen). */
	private int uploads;

	private void backdrop(GuiGraphicsExtractor g) {
		StyleConfig c = StyleConfig.get();
		if (Theme.glass()) g.fill(0, 0, this.width, this.height, Ui.argb(0x000000, c.dim * 255 / 100));
		else Ui.gradient(g, 0, 0, this.width, this.height, Theme.top(), Theme.bottom());
		if (!c.particles) return;
		long t = System.currentTimeMillis();
		for (int i = 0; i < 70; i++) {
			double sx = (i * 7919L % 1000) / 1000.0, sy = (i * 104729L % 1000) / 1000.0;
			int a = 25 + (i % 5) * 12;
			switch (c.particleStyle) {
				case 1 -> {
					double yy = (sy - t * (0.00001 + (i % 7) * 0.000004)) % 1.0; if (yy < 0) yy += 1;
					int px = (int) (sx * width), py = (int) (yy * height);
					g.fill(px, py, px + 1 + (i % 3 == 0 ? 1 : 0), py + 1 + (i % 3 == 0 ? 1 : 0), Theme.accentA(a));
				}
				case 2 -> {
					double tw = 0.5 + 0.5 * Math.sin(t * 0.002 + i * 1.7);
					int px = (int) (sx * width), py = (int) (sy * height);
					g.fill(px, py, px + 1, py + 1, Theme.accentA((int) (25 + tw * 150)));
				}
				case 3 -> {
					double yy = (sy + t * (0.00003 + (i % 7) * 0.000008)) % 1.0;
					int px = (int) ((sx + Math.sin(t * 0.0009 + i) * 0.015) * width), py = (int) (yy * height);
					g.fill(px, py, px + 2, py + 2, Ui.argb(0xFFFFFF, a + 40));
				}
				default -> { // Regen: schräge Streifen
					double yy = (sy + t * (0.0004 + (i % 5) * 0.00008)) % 1.0;
					int px = (int) (sx * width), py = (int) (yy * height);
					g.fillGradient(px, py, px + 1, py + 12, Ui.argb(0xBFD7FF, a), Ui.argb(0xBFD7FF, a - 15));
				}
			}
		}
	}

	private void header(GuiGraphicsExtractor g, int mx, int my) {
		int x = px(), y = py(), w = pw();
		// Logo
		Ui.framed(g, x + 6, y + 6, 16, 16, 0xFF0B0F1A, Theme.accentA(160));
		Ui.center(g, font, "+", x + 14, y + 10, Theme.accent());
		g.pose().pushMatrix();
		g.pose().translate(x + 28, y + 8);
		g.pose().scale(1.4f);
		Ui.text(g, font, "Para", 0, 0, Theme.accent());
		g.pose().popMatrix();
		Ui.text(g, font, "Styles", x + 28 + (int) (font.width("Para") * 1.4f) + 4, y + 12, Theme.TEXT);
		// Suche oben in der Mitte
		// Suche zwischen Logo und Knöpfen (schmal, damit "Packs" daneben Platz hat)
		int left = x + 28 + (int) (font.width("Para") * 1.4f) + 4 + font.width("Styles") + 10;
		int right = x + w - 98 - 76 - 66 - 70 - 8;
		int sw = Math.max(60, Math.min(150, right - left));
		int sx0 = Math.max(left, Math.min(x + w / 2 - sw / 2, right - sw));
		search.setX(sx0); search.setY(y + 6); search.setWidth(sw);
		search.visible = !settings && !presets;
		if (presets && !settings) Ui.center(g, font, "PRESETS", x + w / 2, y + 10, Theme.accent());
		if (settings) Ui.center(g, font, "EINSTELLUNGEN", x + w / 2, y + 10, Theme.accent());
		// Einstellungen + Presets oben rechts
		int bw = 92, bx = x + w - bw - 6;
		boolean hov = Ui.inside(mx, my, bx, y + 5, bw, 18);
		Ui.framed(g, bx, y + 5, bw, 18, settings ? Theme.accentA(120) : (hov ? Theme.accentA(70) : 0xFF0B0F1A), Theme.accentA(180));
		Ui.center(g, font, settings ? "< Zurück" : "Einstellungen", bx + bw / 2, y + 10, Theme.TEXT);
		int pbw = 70, pbx = bx - pbw - 6;
		boolean phov = Ui.inside(mx, my, pbx, y + 5, pbw, 18);
		boolean pOn = presets && !settings;
		Ui.framed(g, pbx, y + 5, pbw, 18, pOn ? Theme.accentA(120) : (phov ? Theme.accentA(70) : 0xFF0B0F1A), Theme.accentA(180));
		Ui.center(g, font, pOn ? "< Zurück" : "Presets", pbx + pbw / 2, y + 10, Theme.TEXT);
		int kbw = 60, kbx = pbx - kbw - 6;
		boolean khov = Ui.inside(mx, my, kbx, y + 5, kbw, 18);
		boolean kOn = packs && !settings && !presets;
		Ui.framed(g, kbx, y + 5, kbw, 18, kOn ? Theme.accentA(120) : (khov ? Theme.accentA(70) : 0xFF0B0F1A), Theme.accentA(180));
		Ui.center(g, font, kOn ? "< Zurück" : "Packs", kbx + kbw / 2, y + 10, Theme.TEXT);
		int abw = 64, abx = kbx - abw - 6;
		boolean ahov = Ui.inside(mx, my, abx, y + 5, abw, 18);
		Ui.framed(g, abx, y + 5, abw, 18, ahov ? Theme.accentA(70) : 0xFF0B0F1A, Theme.accentA(180));
		Ui.center(g, font, "✎ Painter", abx + abw / 2, y + 10, Theme.TEXT);
		g.fill(x + 4, y + HEAD_H, x + w - 4, y + HEAD_H + 1, Theme.accentA(70));
	}

	private void sidebar(GuiGraphicsExtractor g, int mx, int my) {
		int x = px() + 6, y = py() + HEAD_H + 6, w = SIDE_W - 6;
		// ITEMS / EXTRAS / FAVORITEN (etwas kleiner, damit drei nebeneinander passen)
		String[] tabs = {"ITEMS", "EXTRAS", "★ FAV"};
		int tw = (w - 6) / 3;
		for (int i = 0; i < 3; i++) {
			int tx = x + i * (tw + 3);
			boolean sel = tab == i, hov = Ui.inside(mx, my, tx, y, tw, 16);
			Ui.framed(g, tx, y, tw, 16, sel ? Theme.accentA(90) : (hov ? 0x30FFFFFF : 0xFF0B0F1A), sel ? Theme.accent() : 0x40FFFFFF);
			g.pose().pushMatrix();
			g.pose().translate(tx + tw / 2f, y + 5f);
			g.pose().scale(0.8f);
			Ui.center(g, font, tabs[i], 0, 0, i == 2 && !sel ? 0xFFFACC15 : (sel ? Theme.TEXT : Theme.MUTED));
			g.pose().popMatrix();
		}
		int ly = y + 22, lh = ph() - HEAD_H - FOOT_H - 34;
		List<String> list = sideEntries();
		int rowH = 20;
		double max = Math.max(0, list.size() * rowH - lh);
		sideScroll = Math.max(0, Math.min(max, sideScroll));
		g.enableScissor(x, ly, x + w, ly + lh);
		for (int i = 0; i < list.size(); i++) {
			int ry = ly + i * rowH - (int) sideScroll;
			if (ry + rowH < ly || ry > ly + lh) continue;
			String k = list.get(i);
			if (k.startsWith("#")) {
				Ui.text(g, font, k.substring(1), x + 2, ry + 9, Theme.accent());
				g.fill(x + 2, ry + 18, x + w, ry + 19, Theme.accentA(60));
				continue;
			}
			boolean sel = k.equals(cat), hov = Ui.inside(mx, my, x, ry, w, rowH) && Ui.inside(mx, my, x, ly, w, lh);
			if (sel) { g.fill(x, ry, x + w, ry + rowH - 1, Theme.accentA(55)); g.fill(x, ry, x + 2, ry + rowH - 1, Theme.accent()); }
			else if (hov) g.fill(x, ry, x + w, ry + rowH - 1, 0x22FFFFFF);
			ItemStack ic = keyIcon(k);
			if (!ic.isEmpty()) g.item(ic, x + 4, ry + 2);
			else Ui.center(g, font, catName(k).substring(0, 1), x + 12, ry + 6, Theme.MUTED);
			String name = catName(k);
			int n = StyleStore.forKey(k).size();
			String cnt = String.valueOf(n);
			boolean fav = StyleConfig.get().favorites.contains(k);
			int maxW = w - 26 - font.width(cnt) - 18;
			name = fit(name, maxW);
			Ui.text(g, font, name, x + 24, ry + 6, sel ? Theme.TEXT : 0xFFCBD5E1);
			Ui.right(g, font, cnt, x + w - 16, ry + 6, n == 0 ? 0xFF475569 : Theme.MUTED);
			// Stern: Favorit an/aus (leer nur beim Drüberfahren sichtbar)
			boolean starHov = hov && mx >= x + w - 14;
			if (fav || hov) Ui.center(g, font, fav ? "★" : "☆", x + w - 8, ry + 6, fav ? 0xFFFACC15 : (starHov ? 0xFFFDE68A : 0xFF64748B));
			if (StyleConfig.get().chosen.containsKey(k)) g.fill(x + w - 2, ry + 3, x + w, ry + rowH - 4, Theme.GREEN);
		}
		g.disableScissor();
		if (list.isEmpty() && tab == 2) {
			Ui.center(g, font, "Noch keine Favoriten", x + w / 2, ly + 10, Theme.MUTED);
			Ui.center(g, font, "Fahr über eine Kategorie", x + w / 2, ly + 24, 0xFF64748B);
			Ui.center(g, font, "und klick auf ☆", x + w / 2, ly + 35, 0xFF64748B);
		} else if (list.isEmpty()) Ui.center(g, font, "Nichts gefunden", x + w / 2, ly + 10, Theme.MUTED);
		g.fill(px() + SIDE_W + 2, py() + HEAD_H + 4, px() + SIDE_W + 3, py() + ph() - FOOT_H - 2, 0x30FFFFFF);
	}

	private void main(GuiGraphicsExtractor g, int mx, int my) {
		StyleConfig c = StyleConfig.get();
		int x = mainX(), y = py() + HEAD_H + 8, w = mainW();
		List<PackScanner.Style> list = gridEntries();
		// Titel + Anzahl
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(1.5f);
		Ui.text(g, font, catName(cat), 0, 0, Theme.TEXT);
		g.pose().popMatrix();
		int tx = x + (int) (font.width(catName(cat)) * 1.5f) + 8;
		String badge = list.size() + " Styles";
		Ui.framed(g, tx, y, font.width(badge) + 10, 14, 0xFF0B0F1A, Theme.accentA(140));
		Ui.text(g, font, badge, tx + 5, y + 3, Theme.MUTED);
		Ui.right(g, font, "Klick = auswählen  ·  Doppelklick = anwenden", x + w, y + 3, Theme.MUTED);

		// Regler: Größe in der Hand (pro Reiter) bzw. Feuer-Höhe
		int sy = y + 20;
		boolean fire = cat.equals("fire");
		if (fire || handable(cat)) {
			String lab = fire ? "Feuer-Höhe (wenn du brennst)" : "Größe in der Hand";
			Ui.text(g, font, lab, x, sy + 3, Theme.TEXT);
			int bx = x + font.width(lab) + 10, bw = Math.min(200, w - (bx - x) - 60);
			float val = fire ? c.fireHeight : c.handFor(cat);
			float f = fire ? (val - 0.1f) / 0.9f : (val - 0.3f) / (2.0f - 0.3f);
			g.fill(bx, sy + 6, bx + bw, sy + 8, 0x40FFFFFF);
			g.fill(bx, sy + 6, bx + (int) (bw * f), sy + 8, Theme.accent());
			int kx = bx + (int) (bw * f);
			Ui.round(g, kx - 3, sy + 2, 7, 10, Ui.inside(mx, my, bx - 4, sy, bw + 8, 14) ? 0xFFFFFFFF : 0xFFE2E8F0);
			Ui.text(g, font, fire ? Math.round(val * 100) + "%" : String.format(Locale.ROOT, "%.2fx", val), bx + bw + 8, sy + 3, Theme.MUTED);
			if (draggingHand) setHand(mx, bx, bw);
		} else if (isSound(cat)) {
			Ui.text(g, font, "▶ = anhören  ·  Klick auf den Namen = auswählen", x, sy + 3, Theme.MUTED);
		} else if (cat.equals("sky")) {
			Ui.text(g, font, "Komplette Himmel: Sonne, Mond, Wolken, End-Himmel + Skybox (SKYBOX braucht Nuit)", x, sy + 3, Theme.MUTED);
		}
		if (isSound(cat)) { soundList(g, mx, my, x, w); return; }

		// Raster
		int gy = gridY(), gh = gridH(), t = tile(), gp = gap(), cols = cols();
		int labelH = c.packNames ? 10 : 0;
		int cellH = t + labelH + gp;
		int count = list.size() + 1;
		int rows = (count + cols - 1) / cols;
		double max = Math.max(0, rows * cellH - gh);
		gridScroll = Math.max(0, Math.min(max, gridScroll));
		String chosen = c.chosen.get(cat);
		g.enableScissor(x, gy, x + w, gy + gh);
		String hoverName = null;
		for (int i = 0; i < count; i++) {
			int cx = x + (i % cols) * (t + gp), cy = gy + (i / cols) * cellH - (int) gridScroll;
			if (cy + cellH < gy || cy > gy + gh) continue;
			boolean hov = Ui.inside(mx, my, cx, cy, t, t) && Ui.inside(mx, my, x, gy, w, gh);
			PackScanner.Style s = i == 0 ? null : list.get(i - 1);
			boolean sel = s == null ? chosen == null : StyleStore.isChosen(s, chosen);
			// Kachel
			if (sel && c.tileGlow) { Ui.round(g, cx - 2, cy - 2, t + 4, t + 4, Theme.accentA(60)); }
			Ui.framed(g, cx, cy, t, t, hov ? 0xFF1A2233 : 0xFF121826, sel ? Theme.accent() : (hov ? 0x60FFFFFF : 0x30FFFFFF));
			if (s == null) {
				ItemStack ic = keyIcon(cat);
				if (!ic.isEmpty()) {
					g.pose().pushMatrix();
					g.pose().translate(cx + t / 2f - t * 0.25f, cy + t / 2f - t * 0.2f);
					g.pose().scale(t / 32f);
					g.item(ic, 0, 0);
					g.pose().popMatrix();
				}
				g.fill(cx + 2, cy + 2, cx + 2 + font.width("STANDARD") / 2 + 6, cy + 9, 0xC0000000);
				g.pose().pushMatrix();
				g.pose().translate(cx + 4, cy + 3);
				g.pose().scale(0.5f);
				Ui.text(g, font, "STANDARD", 0, 0, Theme.TEXT);
				g.pose().popMatrix();
				if (hov) hoverName = "Standard (keine Änderung)";
			} else {
				drawPreview(g, s, cx + 2, cy + 2, t - 4);
				if (s.model || s.skybox) {
					String tag = s.skybox ? "SKYBOX" : "3D";
					int bw = font.width(tag) / 2 + 4;
					g.fill(cx + t - 2 - bw, cy + 2, cx + t - 2, cy + 9, 0xC0000000);
					g.pose().pushMatrix(); g.pose().translate(cx + t - bw, cy + 3); g.pose().scale(0.5f);
					Ui.text(g, font, tag, 0, 0, Theme.GOLD); g.pose().popMatrix();
				}
				if (hov) hoverName = s.pack;
				if (s.paintedFile != null && hov) { // eigener (gemalter) Style: Loeschen-Knopf
					boolean xh = Ui.inside(mx, my, cx + 2, cy + 2, 11, 11);
					boolean pend = s.id().equals(delPending) && System.currentTimeMillis() < delUntil;
					g.fill(cx + 2, cy + 2, cx + 13, cy + 13, pend ? 0xFFF87171 : (xh ? 0xE0DC2626 : 0xC0000000));
					Ui.center(g, font, pend ? "?" : "×", cx + 7, cy + 3, pend ? 0xFF0B0F1A : 0xFFF87171);
					if (xh) hoverName = pend ? "Nochmal klicken: endgültig löschen" : "Eigenen Style löschen";
				}
			}
			if (sel) { // Haken oben rechts
				g.fill(cx + t - 10, cy + t - 10, cx + t - 2, cy + t - 2, Theme.accent());
				g.fill(cx + t - 8, cy + t - 6, cx + t - 7, cy + t - 4, 0xFF0B0F1A);
				g.fill(cx + t - 7, cy + t - 5, cx + t - 6, cy + t - 3, 0xFF0B0F1A);
				g.fill(cx + t - 6, cy + t - 7, cx + t - 5, cy + t - 4, 0xFF0B0F1A);
				g.fill(cx + t - 5, cy + t - 8, cx + t - 4, cy + t - 6, 0xFF0B0F1A);
			}
			if (c.packNames) {
				String name = s == null ? "Standard" : s.pack;
				g.pose().pushMatrix();
				g.pose().translate(cx + t / 2f, cy + t + 2);
				g.pose().scale(0.75f);
				int maxW = (int) (t / 0.75f);
				name = fit(name, maxW);
				Ui.center(g, font, name, 0, 0, sel ? Theme.TEXT : Theme.MUTED);
				g.pose().popMatrix();
			}
		}
		g.disableScissor();
		if (list.isEmpty()) {
			String msg = StyleStore.busy ? "Scanne ..." : "Keine Styles gefunden - Packs in den resourcepacks-Ordner legen und Scan drücken";
			Ui.center(g, font, msg, x + w / 2, gy + t + 30, Theme.MUTED);
		}
		if (max > 0) {
			int bh = Math.max(16, (int) (gh * gh / (double) (rows * cellH)));
			int by = gy + (int) ((gh - bh) * (gridScroll / max));
			g.fill(x + w - 2, by, x + w, by + bh, Theme.accentA(200));
		}
		if (hoverName != null) g.setTooltipForNextFrame(font, Component.literal(hoverName), mx, my);
	}

	// ------------------------------------------------------------ Sounds

	private int soundCols() { return mainW() >= 360 ? 2 : 1; }
	private static final int SROW = 20;

	private void soundList(GuiGraphicsExtractor g, int mx, int my, int x, int w) {
		StyleConfig c = StyleConfig.get();
		List<PackScanner.Style> list = gridEntries();
		int gy = gridY(), gh = gridH(), cols = soundCols(), cw = (w - (cols - 1) * 8) / cols;
		int count = list.size() + 1, rows = (count + cols - 1) / cols;
		double max = Math.max(0, rows * SROW - gh);
		gridScroll = Math.max(0, Math.min(max, gridScroll));
		String chosen = c.chosen.get(cat), hover = null;
		g.enableScissor(x, gy, x + w, gy + gh);
		for (int i = 0; i < count; i++) {
			int col = i / rows, row = i % rows;
			int rx = x + col * (cw + 8), ry = gy + row * SROW - (int) gridScroll;
			if (ry + SROW < gy || ry > gy + gh) continue;
			PackScanner.Style s = i == 0 ? null : list.get(i - 1);
			boolean sel = s == null ? chosen == null : s.id().equals(chosen);
			boolean inArea = Ui.inside(mx, my, x, gy, w, gh);
			boolean hov = inArea && Ui.inside(mx, my, rx, ry, cw, SROW - 2);
			boolean playHov = inArea && Ui.inside(mx, my, rx, ry, 18, SROW - 2);
			Ui.framed(g, rx, ry, cw, SROW - 2, sel ? Theme.accentA(60) : (hov ? 0xFF1A2233 : 0xFF121826), sel ? Theme.accent() : 0x30FFFFFF);
			Ui.framed(g, rx + 2, ry + 2, 14, SROW - 6, playHov ? Theme.accentA(150) : 0xFF0B0F1A, Theme.accentA(170));
			Ui.center(g, font, "▶", rx + 9, ry + 5, Theme.TEXT);
			boolean fromPack = s != null && !s.builtin;
			String name = s == null ? "Standard (Minecraft)" : fromPack ? StyleStore.cleanName(s.pack) : s.pack.substring(s.pack.indexOf(':') + 1).trim();
			Ui.text(g, font, fit(name, cw - 26 - (fromPack ? 44 : 14)), rx + 22, ry + 5, sel ? Theme.TEXT : 0xFFCBD5E1);
			if (fromPack) Ui.right(g, font, "Pack", rx + cw - (sel ? 16 : 6), ry + 5, Theme.accent());
			if (fromPack && hov) hover = name;
			if (s != null && Math.abs(s.pitch - 1f) > 0.01f)
				Ui.right(g, font, String.format(Locale.ROOT, "Tonhöhe %.1f", s.pitch), rx + cw - (sel ? 16 : 6), ry + 5, Theme.MUTED);
			if (sel) Ui.right(g, font, "✓", rx + cw - 5, ry + 5, Theme.GREEN);
		}
		g.disableScissor();
		if (hover != null) g.setTooltipForNextFrame(font, Component.literal(hover), mx, my);
	}

	private int soundAt(double mx, double my, boolean[] play) {
		int x = mainX(), w = mainW(), gy = gridY(), gh = gridH(), cols = soundCols(), cw = (w - (cols - 1) * 8) / cols;
		if (!Ui.inside(mx, my, x, gy, w, gh)) return -2;
		int count = gridEntries().size() + 1, rows = (count + cols - 1) / cols;
		int col = (int) ((mx - x) / (cw + 8));
		if (col >= cols || mx - x - col * (cw + 8) > cw) return -2;
		int row = (int) ((my - gy + gridScroll) / SROW);
		int i = col * rows + row;
		if (row >= rows || i >= count) return -2;
		play[0] = mx - x - col * (cw + 8) < 18;
		return i - 1; // -1 = Standard
	}


	private static final Map<Integer, int[]> MOTIFS = new HashMap<>();

	/** Motiv als Fenster-Hintergrund (außen bleibt der normale Stil, z. B. Glas). false = kein Motiv. */
	private boolean drawMotif(GuiGraphicsExtractor g, int x, int y, int w, int h) {
		StyleConfig c = StyleConfig.get();
		int id = Math.floorMod(c.motif, de.paras.styles.core.Motifs.NAMES.length);
		if (id == 0) return false;
		int[] px = MOTIFS.computeIfAbsent(id, de.paras.styles.core.Motifs::render);
		if (px == null) return false;
		int mw = de.paras.styles.core.Motifs.W, mh = de.paras.styles.core.Motifs.H;
		Identifier tex = PreviewTex.get("parasstyles_motif_" + id, px, mw);
		if (tex == null) return false;
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(w / (float) mw, h / (float) mh);
		g.blit(RenderPipelines.GUI_TEXTURED, tex, 0, 0, 0, 0, mw, mh, mw, mh);
		g.pose().popMatrix();
		int extra = (id == 3 || id == 6) ? 20 : 0; // helle Motive (Schnee, Kirschblüte) etwas dunkler, damit Schrift lesbar bleibt
		int a = Math.max(0, Math.min(95, c.motifDim + extra)) * 255 / 100;
		g.fill(x, y, x + w, y + h, Ui.argb(0x080A12, a));
		return true;
	}

	/** Vorschau zeichnen: als Textur (schnell) oder Pixel für Pixel (Notlösung). */
	private void drawPreview(GuiGraphicsExtractor g, PackScanner.Style s, int x, int y, int size) {
		if (isSound(s.key)) { Ui.center(g, font, "♪", x + size / 2, y + size / 2 - 4, Theme.accent()); return; }
		String key = StyleStore.previewKey(s);
		int n = StyleStore.PREVIEW;
		Identifier tex = PreviewTex.peek(key);
		int[] px = tex != null ? null : StyleStore.preview(s);
		if (tex == null && px != null && !PreviewTex.failed() && uploads > 0) {
			uploads--;
			tex = PreviewTex.get(key, px, n);
			if (tex != null) StyleStore.release(key);
		}
		if (tex == null && (px == null || !PreviewTex.failed())) {
			long t = System.currentTimeMillis() / 120 % 3;
			Ui.center(g, font, t == 0 ? "." : t == 1 ? ".." : "...", x + size / 2, y + size / 2 - 4, Theme.MUTED);
			return;
		}
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(size / (float) n);
		if (tex != null) {
			g.blit(RenderPipelines.GUI_TEXTURED, tex, 0, 0, 0, 0, n, n, n, n);
		} else {
			// Notlösung (nur wenn Texturen gar nicht gehen): grob, gleiche Farben am Stück
			final int q = 6;
			for (int yy = 0; yy < n; yy += q) {
				int start = -1, col = 0;
				for (int xx = 0; xx <= n; xx += q) {
					int c = xx < n ? px[(yy + q / 2) * n + xx + q / 2] : 0;
					if (((c >>> 24) & 255) < 16) c = 0;
					if (c != col || xx == n) {
						if (col != 0 && start >= 0) g.fill(start, yy, xx, yy + q, col);
						col = c; start = xx;
					}
				}
			}
		}
		g.pose().popMatrix();
	}

	private void footer(GuiGraphicsExtractor g, int mx, int my) {
		StyleConfig c = StyleConfig.get();
		int x = px(), y = py() + ph() - FOOT_H, w = pw();
		g.fill(x + 4, y, x + w - 4, y + 1, Theme.accentA(70));
		Ui.text(g, font, c.chosen.size() + " aktiv", x + 10, y + 11, Theme.MUTED);
		String st = StyleStore.busy && StyleStore.total > 0 ? StyleStore.status + "  (" + StyleStore.done + "/" + StyleStore.total + ")" : StyleStore.status;
		Ui.text(g, font, st, x + 60, y + 11, StyleStore.busy || Applier.busy ? Theme.GOLD : Theme.MUTED);
		String[] labels = {"Alles zurücksetzen", "Scan", Applier.busy ? "Wendet an ..." : (StylesClient.dirty ? "Anwenden" : "Angewendet ✓")};
		int[] widths = {110, 60, 96};
		int bx = x + w - 8;
		for (int i = labels.length - 1; i >= 0; i--) {
			bx -= widths[i];
			boolean hov = Ui.inside(mx, my, bx, y + 6, widths[i], 18);
			boolean primary = i == 2;
			int border = primary ? (StylesClient.dirty ? Theme.accent() : Theme.GREEN) : (i == 0 ? 0xFFF87171 : Theme.accentA(160));
			Ui.framed(g, bx, y + 6, widths[i], 18, hov ? Ui.argb(border, 70) : 0xFF0B0F1A, border);
			Ui.center(g, font, labels[i], bx + widths[i] / 2, y + 11, primary && !StylesClient.dirty ? Theme.GREEN : Theme.TEXT);
			bx -= 6;
		}
	}

	private int footerButton(double mx, double my) {
		int x = px(), y = py() + ph() - FOOT_H, w = pw();
		int[] widths = {110, 60, 96};
		int bx = x + w - 8;
		for (int i = widths.length - 1; i >= 0; i--) {
			bx -= widths[i];
			if (Ui.inside(mx, my, bx, y + 6, widths[i], 18)) return i;
			bx -= 6;
		}
		return -1;
	}

	// ------------------------------------------------------------ Presets

	private int plx() { return px() + 14; }
	private int plw() { return Math.min(190, pw() / 3); }
	private int ply() { return py() + HEAD_H + 12; }
	private int prx() { return plx() + plw() + 24; }
	private int prw() { return px() + pw() - 12 - prx(); }
	private int pcy0() { return py() + HEAD_H + 28; }
	private int plh() { return py() + ph() - FOOT_H - 6 - pcy0(); }
	private static final int CARD = 66;
	private static final java.text.SimpleDateFormat DATE = new java.text.SimpleDateFormat("dd.MM. HH:mm");
	private static final int EXPORT_W = 52 + 74 + 18 + 10;
	/** Zweite Knopfreihe eines Presets: Exportieren | Teilen. */
	private static final int SHARE_W = 62, EXP_W = EXPORT_W - SHARE_W - 5;

	private static boolean sameAs(StyleConfig.Preset p, StyleConfig c) {
		return p.chosen.equals(c.chosen);
	}

	// ------------------------------------------------------------ Packs (ganzes Pack übernehmen)

	private static final int PROW = 30;

	private int pkx() { return px() + 12; }
	private int pky() { return py() + HEAD_H + 30; }
	private int pkw() { return pw() - 24; }
	private int pkh() { return ph() - HEAD_H - FOOT_H - 36; }

	private List<Map.Entry<String, List<PackScanner.Style>>> packList() {
		String q = search.getValue().trim().toLowerCase(Locale.ROOT);
		List<Map.Entry<String, List<PackScanner.Style>>> l = new ArrayList<>();
		for (Map.Entry<String, List<PackScanner.Style>> e : StyleStore.byPack().entrySet())
			if (q.isEmpty() || StyleStore.cleanName(e.getKey()).toLowerCase(Locale.ROOT).contains(q)) l.add(e);
		return l;
	}

	/** Ist dieses Pack gerade komplett ausgewählt? */
	private static boolean packActive(List<PackScanner.Style> l) {
		Map<String, String> ch = StyleConfig.get().chosen;
		if (ch.size() != l.size()) return false;
		for (PackScanner.Style st : l) if (!st.id().equals(ch.get(st.key))) return false;
		return true;
	}

	private void packsView(GuiGraphicsExtractor g, int mx, int my) {
		int x = pkx(), w = pkw(), top = py() + HEAD_H + 8;
		Ui.text(g, font, "TEXTURE PACKS", x, top, Theme.accent());
		Ui.right(g, font, "Klick = ganzes Pack übernehmen (alles, was im Pack ist)", x + w, top, Theme.MUTED);
		g.fill(x, top + 11, x + w, top + 12, Theme.accentA(70));
		List<Map.Entry<String, List<PackScanner.Style>>> l = packList();
		int y0 = pky(), h = pkh();
		double max = Math.max(0, l.size() * PROW - h);
		packScroll = Math.max(0, Math.min(max, packScroll));
		if (l.isEmpty()) { Ui.center(g, font, StyleStore.busy ? "Scanne ..." : "Keine Packs gefunden", x + w / 2, y0 + 20, Theme.MUTED); return; }
		g.enableScissor(x, y0, x + w, y0 + h);
		for (int i = 0; i < l.size(); i++) {
			int ry = y0 + i * PROW - (int) packScroll;
			if (ry + PROW < y0 || ry > y0 + h) continue;
			List<PackScanner.Style> st = l.get(i).getValue();
			boolean active = packActive(st), hov = Ui.inside(mx, my, x, ry, w, PROW - 2) && my >= y0 && my < y0 + h;
			Ui.framed(g, x, ry, w, PROW - 2, active ? Theme.accentA(60) : (hov ? 0xFF1A2233 : 0xFF121826), active ? Theme.accent() : 0x30FFFFFF);
			PackScanner.Style icon = st.get(0);
			for (PackScanner.Style s2 : st) if ("crystals".equals(s2.key)) { icon = s2; break; }
			drawPreview(g, icon, x + 3, ry + 2, PROW - 6);
			int cats = 0, extras = 0, rest = 0;
			for (PackScanner.Style s2 : st) { if (s2.key.equals(PackScanner.REST)) rest = s2.files.size(); else if (s2.key.startsWith("x:")) extras++; else cats++; }
			Ui.text(g, font, StyleStore.cleanName(l.get(i).getKey()), x + PROW + 4, ry + 5, Theme.TEXT);
			Ui.text(g, font, cats + " Kategorien" + (extras > 0 ? "  +  " + extras + " Blöcke/Items" : "") + (rest > 0 ? "  +  " + rest + " weitere Dateien" : ""), x + PROW + 4, ry + 16, Theme.MUTED);
			int bw = 92, bx = x + w - bw - 6;
			boolean bh = Ui.inside(mx, my, bx, ry + 5, bw, 18);
			Ui.framed(g, bx, ry + 5, bw, 18, active ? Theme.accentA(120) : (bh ? Theme.accentA(90) : 0xFF0B0F1A), active ? Theme.GREEN : Theme.accentA(180));
			Ui.center(g, font, active ? "Aktiv ✓" : "Übernehmen", bx + bw / 2, ry + 10, active ? Theme.GREEN : Theme.TEXT);
		}
		g.disableScissor();
	}

	private boolean packsClick(double mx, double my) {
		int x = pkx(), w = pkw(), y0 = pky(), h = pkh();
		if (!Ui.inside(mx, my, x, y0, w, h)) return false;
		List<Map.Entry<String, List<PackScanner.Style>>> l = packList();
		int i = (int) ((my - y0 + packScroll) / PROW);
		if (i < 0 || i >= l.size()) return false;
		StyleConfig c = StyleConfig.get();
		c.chosen.clear();
		for (PackScanner.Style st : l.get(i).getValue()) c.chosen.put(st.key, st.id());
		c.activePreset = "";
		StyleConfig.save();
		StylesClient.dirty = true;
		StyleStore.status = StyleStore.cleanName(l.get(i).getKey()) + " übernommen";
		if (c.presetApply) apply();
		return true;
	}

	private void presetsView(GuiGraphicsExtractor g, int mx, int my) {
		StyleConfig c = StyleConfig.get();
		int lx = plx(), ly = ply(), lw = plw();
		Ui.text(g, font, "NEUES PRESET", lx, ly, Theme.accent());
		g.fill(lx, ly + 11, lx + lw, ly + 12, Theme.accentA(70));
		Ui.text(g, font, "Speichert deine aktuelle Auswahl", lx, ly + 18, Theme.MUTED);
		Ui.text(g, font, "(alle Reiter + Größe in der Hand)", lx, ly + 28, Theme.MUTED);
		presetName.setX(lx); presetName.setY(ly + 40); presetName.setWidth(lw);
		int hw = (lw - 4) / 2; // Speichern | Code laden
		boolean sh = Ui.inside(mx, my, lx, ly + 62, hw, 20), ch = Ui.inside(mx, my, lx + lw - hw, ly + 62, hw, 20);
		Ui.framed(g, lx, ly + 62, hw, 20, sh ? Theme.accentA(140) : Theme.accentA(90), Theme.accent());
		Ui.center(g, font, "Speichern", lx + hw / 2, ly + 68, Theme.TEXT);
		Ui.framed(g, lx + lw - hw, ly + 62, hw, 20, ch ? Theme.accentA(90) : 0xFF0B0F1A, Theme.accentA(180));
		Ui.center(g, font, "Code laden", lx + lw - hw / 2, ly + 68, Theme.TEXT);

		Ui.text(g, font, "OPTIONEN", lx, ly + 92, Theme.accent());
		g.fill(lx, ly + 103, lx + lw, ly + 104, Theme.accentA(70));
		Ui.text(g, font, "Beim Laden sofort anwenden", lx, ly + 111, Theme.TEXT);
		Ui.round(g, lx + lw - 16, ly + 109, 14, 11, c.presetApply ? Theme.GREEN : Theme.RED);
		g.fill(c.presetApply ? lx + lw - 7 : lx + lw - 14, ly + 111, c.presetApply ? lx + lw - 4 : lx + lw - 11, ly + 118, 0xFFFFFFFF);
		Ui.text(g, font, "Export nach", lx, ly + 127, Theme.TEXT);
		boolean eh = Ui.inside(mx, my, lx + lw - 70, ly + 123, 70, 15);
		Ui.framed(g, lx + lw - 70, ly + 123, 70, 15, eh ? Theme.accentA(90) : 0xFF0B0F1A, Theme.accentA(180));
		Ui.center(g, font, c.exportDownloads ? "Downloads" : "Desktop", lx + lw - 35, ly + 127, Theme.TEXT);
		String[] hints = {"Laden = Auswahl übernehmen", "Überschreiben = jetzige Auswahl", "x zweimal klicken = löschen", "Exportieren = ZIP, Ordner geht auf",
				"Teilen = Code kopieren", "Code laden = kopierten Code nehmen"};
		for (int i = 0; i < hints.length && ly + 152 + i * 9 < py() + ph() - FOOT_H; i++) Ui.text(g, font, hints[i], lx, ly + 143 + i * 9, Theme.MUTED);
		g.fill(lx + lw + 12, py() + HEAD_H + 6, lx + lw + 13, py() + ph() - FOOT_H - 4, 0x30FFFFFF);

		int rx = prx(), rw = prw(), ry = py() + HEAD_H + 10;
		Ui.text(g, font, "GESPEICHERTE PRESETS  (" + c.presets.size() + ")", rx, ry, Theme.accent());
		g.fill(rx, ry + 11, rx + rw, ry + 12, Theme.accentA(70));
		int cy0 = pcy0(), lh = plh();
		double max = Math.max(0, c.presets.size() * CARD - lh);
		presetScroll = Math.max(0, Math.min(max, presetScroll));
		if (c.presets.isEmpty()) {
			Ui.center(g, font, "Noch keine Presets - links Namen eingeben und speichern", rx + rw / 2, cy0 + 20, Theme.MUTED);
		}
		g.enableScissor(rx, cy0, rx + rw, cy0 + lh);
		String hover = null;
		for (int i = 0; i < c.presets.size(); i++) {
			StyleConfig.Preset p = c.presets.get(i);
			int cy = cy0 + i * CARD - (int) presetScroll;
			if (cy + CARD < cy0 || cy > cy0 + lh) continue;
			boolean act = p.name.equals(c.activePreset) && sameAs(p, c);
			boolean hov = Ui.inside(mx, my, rx, cy, rw, CARD - 6) && Ui.inside(mx, my, rx, cy0, rw, lh);
			Ui.framed(g, rx, cy, rw, CARD - 6, hov ? 0xFF1A2233 : 0xFF121826, act ? Theme.GREEN : (hov ? 0x5AFFFFFF : 0x30FFFFFF));
			g.pose().pushMatrix();
			g.pose().translate(rx + 8, cy + 6);
			g.pose().scale(1.15f);
			Ui.text(g, font, p.name, 0, 0, Theme.TEXT);
			g.pose().popMatrix();
			if (act) {
				int ax = rx + 8 + (int) (font.width(p.name) * 1.15f) + 6;
				Ui.framed(g, ax, cy + 5, 34, 11, 0xFF14532D, Theme.GREEN);
				Ui.center(g, font, "Aktiv", ax + 17, cy + 7, Theme.GREEN);
			}
			String date = DATE.format(new java.util.Date(p.time));
			Ui.text(g, font, p.chosen.size() + " Styles  ·  " + date, rx + 8, cy + 18, Theme.MUTED);
			// Mini-Vorschauen
			int btnW = 52 + 74 + 18 + 15;
			int maxTiles = Math.max(1, (rw - 16 - btnW - 12) / 34);
			int j = 0;
			for (Map.Entry<String, String> en : p.chosen.entrySet()) {
				if (j >= maxTiles) break;
				int tx = rx + 8 + j * 34, ty = cy + 28;
				Ui.framed(g, tx, ty, 30, 30, 0xFF0C101A, 0x28FFFFFF);
				PackScanner.Style st = StyleStore.find(en.getKey(), en.getValue());
				if (st != null) drawPreview(g, st, tx + 1, ty + 1, 28);
				else Ui.center(g, font, "?", tx + 15, ty + 11, Theme.RED);
				if (Ui.inside(mx, my, tx, ty, 30, 30) && Ui.inside(mx, my, rx, cy0, rw, lh))
					hover = catName(en.getKey()) + ": " + (st != null ? st.pack : "Pack fehlt");
				j++;
			}
			if (p.chosen.size() > maxTiles) Ui.text(g, font, "+" + (p.chosen.size() - maxTiles), rx + 8 + j * 34 + 2, cy + 40, Theme.MUTED);
			// Knöpfe
			String[] lab = {"Laden", "Überschreiben", confirmDelete == i ? "?" : "x"};
			int[] wd = {52, 74, 18};
			int[] col = {Theme.accent(), 0xFFFACC15, Theme.RED};
			int bx = rx + rw - 8;
			for (int k = 2; k >= 0; k--) {
				bx -= wd[k];
				boolean bh = Ui.inside(mx, my, bx, cy + 21, wd[k], 18);
				boolean danger = k == 2 && confirmDelete == i;
				Ui.framed(g, bx, cy + 21, wd[k], 18, danger ? 0xFFB91C1C : (bh ? Ui.argb(col[k], 80) : 0xFF0B0F1A), col[k]);
				Ui.center(g, font, lab[k], bx + wd[k] / 2, cy + 26, Theme.TEXT);
				bx -= 5;
			}
			// Exportieren: unter den drei Knöpfen, gleich breit
			int exx = rx + rw - 8 - EXPORT_W;
			boolean exh = Ui.inside(mx, my, exx, cy + 42, EXP_W, 15), shh = Ui.inside(mx, my, exx + EXP_W + 5, cy + 42, SHARE_W, 15);
			Ui.framed(g, exx, cy + 42, EXP_W, 15, exh ? Theme.accentA(90) : 0xFF0B0F1A, Theme.accentA(180));
			Ui.center(g, font, "Exportieren", exx + EXP_W / 2, cy + 46, Theme.TEXT);
			Ui.framed(g, exx + EXP_W + 5, cy + 42, SHARE_W, 15, shh ? Ui.argb(Theme.GREEN, 80) : 0xFF0B0F1A, Theme.GREEN);
			Ui.center(g, font, "Teilen", exx + EXP_W + 5 + SHARE_W / 2, cy + 46, Theme.TEXT);
		}
		g.disableScissor();
		if (max > 0) {
			int bh = Math.max(16, (int) (lh * lh / (double) (c.presets.size() * CARD)));
			int by = cy0 + (int) ((lh - bh) * (presetScroll / max));
			g.fill(rx + rw + 3, by, rx + rw + 5, by + bh, Theme.accentA(200));
		}
		if (hover != null) g.setTooltipForNextFrame(font, Component.literal(hover), mx, my);
	}

	private boolean presetsClick(double mx, double my) {
		StyleConfig c = StyleConfig.get();
		int lx = plx(), ly = ply(), lw = plw();
		int hw = (lw - 4) / 2;
		if (Ui.inside(mx, my, lx, ly + 62, hw, 20)) { savePreset(); return true; }
		if (Ui.inside(mx, my, lx + lw - hw, ly + 62, hw, 20)) { importCode(); return true; }
		if (Ui.inside(mx, my, lx, ly + 107, lw, 14)) { c.presetApply = !c.presetApply; StyleConfig.save(); return true; }
		if (Ui.inside(mx, my, lx + lw - 70, ly + 123, 70, 15)) { c.exportDownloads = !c.exportDownloads; StyleConfig.save(); return true; }
		int rx = prx(), rw = prw(), cy0 = pcy0(), lh = plh();
		if (!Ui.inside(mx, my, rx, cy0, rw, lh)) { confirmDelete = -1; return false; }
		int i = (int) ((my - cy0 + presetScroll) / CARD);
		if (i < 0 || i >= c.presets.size()) { confirmDelete = -1; return true; }
		int cy = cy0 + i * CARD - (int) presetScroll;
		int exx = rx + rw - 8 - EXPORT_W;
		if (Ui.inside(mx, my, exx, cy + 42, EXP_W, 15)) { confirmDelete = -1; Applier.exportAsync(c.presets.get(i)); return true; }
		if (Ui.inside(mx, my, exx + EXP_W + 5, cy + 42, SHARE_W, 15)) { confirmDelete = -1; shareCode(c.presets.get(i)); return true; }
		int[] wd = {52, 74, 18};
		int bx = rx + rw - 8;
		for (int k = 2; k >= 0; k--) {
			bx -= wd[k];
			if (Ui.inside(mx, my, bx, cy + 21, wd[k], 18)) {
				StyleConfig.Preset p = c.presets.get(i);
				if (k == 0) { confirmDelete = -1; loadPreset(p); }
				else if (k == 1) { confirmDelete = -1; overwritePreset(p); }
				else if (confirmDelete == i) {
					c.presets.remove(i);
					if (p.name.equals(c.activePreset)) c.activePreset = "";
					StyleConfig.save();
					confirmDelete = -1;
					StyleStore.status = "Preset \"" + p.name + "\" gelöscht";
				} else confirmDelete = i;
				return true;
			}
			bx -= 5;
		}
		confirmDelete = -1;
		return true;
	}

	/** Preset als Code in die Zwischenablage. */
	private void shareCode(StyleConfig.Preset p) {
		if (StyleStore.busy) { StyleStore.status = "Warte kurz, der Scan läuft noch"; return; }
		try {
			PresetCode.Made m = PresetCode.create(p);
			this.minecraft.keyboardHandler.setClipboard(m.code());
			StyleStore.status = "Code kopiert (" + m.code().length() + " Zeichen)"
					+ (m.skipped() > 0 ? " - " + m.skipped() + " gemalte zu groß" : " - mit Strg+V verschicken");
		} catch (Exception e) {
			StyleStore.status = "Code ging nicht: " + e.getMessage();
		}
	}

	/** Preset aus dem Code in der Zwischenablage anlegen (wird noch nicht angewendet). */
	private void importCode() {
		if (StyleStore.busy) { StyleStore.status = "Warte kurz, der Scan läuft noch"; return; }
		PresetCode.Loaded l;
		try {
			l = PresetCode.read(this.minecraft.keyboardHandler.getClipboard());
		} catch (Exception e) {
			StyleStore.status = "kein Code".equals(e.getMessage()) ? "Kein Preset-Code kopiert" : "Code ist kaputt oder unvollständig";
			return;
		}
		String miss = String.join(", ", l.missing());
		if (l.preset().chosen.isEmpty() && !l.missing().isEmpty()) { StyleStore.status = "Dir fehlt das Pack: " + miss; return; }
		StyleConfig c = StyleConfig.get();
		String base = l.preset().name;
		for (int n = 2; hasPreset(c, l.preset().name); n++) l.preset().name = base + " (" + n + ")";
		c.presets.add(l.preset());
		StyleConfig.save();
		presetScroll = Double.MAX_VALUE; // neues Preset steht unten
		StyleStore.status = "Preset \"" + l.preset().name + "\" da" + (!l.missing().isEmpty() ? " - fehlt: " + miss
				: !l.other().isEmpty() ? " - andere Version: " + String.join(", ", l.other()) : " - klick auf Laden");
	}

	private static boolean hasPreset(StyleConfig c, String name) {
		for (StyleConfig.Preset p : c.presets) if (p.name.equalsIgnoreCase(name)) return true;
		return false;
	}

	private void savePreset() {
		StyleConfig c = StyleConfig.get();
		String name = presetTyped.trim();
		if (name.isEmpty()) name = "Preset " + (c.presets.size() + 1);
		StyleConfig.Preset target = null;
		for (StyleConfig.Preset p : c.presets) if (p.name.equalsIgnoreCase(name)) target = p;
		boolean over = target != null;
		if (target == null) { target = new StyleConfig.Preset(); target.name = name; c.presets.add(target); }
		target.chosen = new java.util.LinkedHashMap<>(c.chosen);
		target.hand = new java.util.LinkedHashMap<>(c.hand);
		target.time = System.currentTimeMillis();
		c.activePreset = target.name;
		StyleConfig.save();
		presetTyped = "";
		presetName.setValue("");
		StyleStore.status = "Preset \"" + target.name + "\" " + (over ? "überschrieben" : "gespeichert");
	}

	private void overwritePreset(StyleConfig.Preset p) {
		StyleConfig c = StyleConfig.get();
		p.chosen = new java.util.LinkedHashMap<>(c.chosen);
		p.hand = new java.util.LinkedHashMap<>(c.hand);
		p.time = System.currentTimeMillis();
		c.activePreset = p.name;
		StyleConfig.save();
		StyleStore.status = "Preset \"" + p.name + "\" überschrieben";
	}

	private void loadPreset(StyleConfig.Preset p) {
		if (StyleStore.busy) { StyleStore.status = "Warte kurz, der Scan läuft noch"; return; }
		StyleConfig c = StyleConfig.get();
		c.chosen.clear();
		List<String> missing = new ArrayList<>();
		for (Map.Entry<String, String> en : p.chosen.entrySet()) {
			PackScanner.Style st = StyleStore.find(en.getKey(), en.getValue());
			if (st != null) c.chosen.put(en.getKey(), en.getValue());
			else {
				String pack = en.getValue().contains("|") ? en.getValue().substring(0, en.getValue().indexOf('|')) : en.getValue();
				if (!missing.contains(pack)) missing.add(pack);
			}
		}
		c.hand.clear();
		c.hand.putAll(p.hand);
		c.activePreset = p.name;
		StyleConfig.save();
		StylesClient.dirty = true;
		String msg = "Preset \"" + p.name + "\" geladen";
		if (!missing.isEmpty()) msg += " - fehlt: " + String.join(", ", missing) + " (Standard)";
		final String done = msg;
		if (c.presetApply && !Applier.busy) {
			Applier.applyAsync(() -> { StylesClient.dirty = false; StyleStore.status = done + " und angewendet"; });
		}
		StyleStore.status = done;
	}

	// ------------------------------------------------------------ Eingaben

	private void setHand(double mx, int bx, int bw) {
		float f = (float) Math.max(0, Math.min(1, (mx - bx) / bw));
		if (cat.equals("fire")) {
			float v = Math.round((0.1f + f * 0.9f) * 20f) / 20f;
			if (v != StyleConfig.get().fireHeight) StylesClient.dirty = true;
			StyleConfig.get().fireHeight = v;
			return;
		}
		float v = Math.round((0.3f + f * 1.7f) * 20f) / 20f;
		StyleConfig.get().hand.put(cat, v);
	}

	private void deleteStyle(PackScanner.Style s) {
		long now = System.currentTimeMillis();
		if (!(s.id().equals(delPending) && now < delUntil)) { delPending = s.id(); delUntil = now + 3500; return; }
		delPending = "";
		if (Painted.delete(s)) {
			StyleConfig c = StyleConfig.get();
			if (s.id().equals(c.chosen.get(s.key))) c.chosen.remove(s.key);
			StyleConfig.save();
			StyleStore.refreshOwn(s.key);
			StylesClient.dirty = true;
			StyleStore.status = "Gelöscht: " + s.pack.substring(Painted.PREFIX.length());
		} else {
			StyleStore.status = "Löschen fehlgeschlagen";
		}
	}

	private void select(PackScanner.Style s) {
		StyleConfig c = StyleConfig.get();
		if (s == null) c.chosen.remove(cat); else c.chosen.put(cat, s.id());
		StyleConfig.save();
		StylesClient.dirty = true;
	}

	private void apply() {
		if (Applier.busy) return;
		Applier.applyAsync(() -> StylesClient.dirty = false);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent e, boolean dbl) {
		double mx = e.x(), my = e.y();
		int x = px(), y = py(), w = pw();
		// Einstellungen
		if (Ui.inside(mx, my, x + w - 98, y + 5, 92, 18)) { settings = !settings; if (settings) { presets = false; packs = false; } return true; }
		if (Ui.inside(mx, my, x + w - 98 - 76, y + 5, 70, 18)) { presets = !presets || settings; settings = false; packs = false; confirmDelete = -1; return true; }
		if (Ui.inside(mx, my, x + w - 98 - 76 - 66 - 70, y + 5, 64, 18)) { this.minecraft.gui.setScreen(new PainterScreen(this)); return true; }
		if (Ui.inside(mx, my, x + w - 98 - 76 - 66, y + 5, 60, 18)) { packs = !packs || settings || presets; settings = false; presets = false; packScroll = 0; return true; }
		// Fußleiste
		int b = footerButton(mx, my);
		if (b == 0) { StyleConfig.get().chosen.clear(); StyleConfig.save(); apply(); return true; }
		if (b == 1) { StyleStore.scanAsync(() -> {}); return true; }
		if (b == 2) { apply(); return true; }
		if (settings) {
			if (settingsList.click(mx, my)) return true;
			return super.mouseClicked(e, dbl);
		}
		if (presets) {
			if (super.mouseClicked(e, dbl)) return true;
			return presetsClick(mx, my);
		}
		if (packs) {
			if (super.mouseClicked(e, dbl)) return true;
			return packsClick(mx, my);
		}
		if (super.mouseClicked(e, dbl)) return true;
		// ITEMS / EXTRAS
		int sx = x + 6, sy = y + HEAD_H + 6, tw = (SIDE_W - 6 - 6) / 3;
		for (int i = 0; i < 3; i++) {
			if (Ui.inside(mx, my, sx + i * (tw + 3), sy, tw, 16)) {
				tab = i; sideScroll = 0; gridScroll = 0;
				List<String> l = sideEntries();
				List<String> favs = StyleConfig.get().favorites;
				cat = i == 0 ? "crystals" : i == 1 ? "glint" : (favs.isEmpty() ? cat : favs.get(0));
				remember();
				return true;
			}
		}
		// Seitenleiste
		int ly = sy + 22, lh = ph() - HEAD_H - FOOT_H - 34;
		if (Ui.inside(mx, my, sx, ly, SIDE_W - 6, lh)) {
			int i = (int) ((my - ly + sideScroll) / 20);
			List<String> l = sideEntries();
			if (i >= 0 && i < l.size() && !l.get(i).startsWith("#")) {
				String k = l.get(i);
				if (mx >= sx + SIDE_W - 6 - 14) { // Stern geklickt
					List<String> favs = StyleConfig.get().favorites;
					if (!favs.remove(k)) favs.add(k);
					StyleConfig.save();
					return true;
				}
				cat = k; gridScroll = 0; remember();
			}
			return true;
		}
		// Hand-Regler
		int mxx = mainX(), hy = py() + HEAD_H + 28;
		String lab = cat.equals("fire") ? "Feuer-Höhe (wenn du brennst)" : "Größe in der Hand";
		int bx = mxx + font.width(lab) + 10, bw = Math.min(200, mainW() - (bx - mxx) - 60);
		if ((cat.equals("fire") || handable(cat)) && Ui.inside(mx, my, bx - 4, hy, bw + 8, 14)) { draggingHand = true; setHand(mx, bx, bw); return true; }
		if (isSound(cat)) {
			boolean[] play = new boolean[1];
			int si = soundAt(mx, my, play);
			if (si == -2) return false;
			List<PackScanner.Style> list = gridEntries();
			if (play[0]) {
				PackScanner.Style ps = si == -1 ? null : list.get(si);
				if (ps != null && ps.builtin) SoundPreview.event(ps.sound, ps.pitch);
				else SoundPreview.play(Cats.sound(cat), ps);
				return true;
			}
			select(si == -1 ? null : list.get(si));
			if (dbl) apply();
			return true;
		}
		// Raster
		int gy = gridY(), gh = gridH(), t = tile(), gp = gap(), cols = cols();
		int cellH = t + (StyleConfig.get().packNames ? 10 : 0) + gp;
		if (Ui.inside(mx, my, mxx, gy, mainW(), gh)) {
			int col = (int) ((mx - mxx) / (t + gp)), row = (int) ((my - gy + gridScroll) / cellH);
			double inX = (mx - mxx) - col * (t + gp), inY = (my - gy + gridScroll) - row * cellH;
			if (col < cols && inX < t && inY < t) {
				int i = row * cols + col;
				List<PackScanner.Style> list = gridEntries();
				if (i > 0 && i - 1 < list.size() && list.get(i - 1).paintedFile != null && inX >= 2 && inX < 13 && inY >= 2 && inY < 13) {
					deleteStyle(list.get(i - 1));
					return true;
				}
				if (i == 0) select(null);
				else if (i - 1 < list.size()) select(list.get(i - 1));
				else return true;
				if (dbl) apply();
			}
			return true;
		}
		return false;
	}

	private void remember() {
		StyleConfig c = StyleConfig.get();
		c.lastCat = cat; c.lastTab = tab;
		StyleConfig.save();
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
		if (settings) return settingsList.drag(e.x()) || super.mouseDragged(e, dx, dy);
		return draggingHand || super.mouseDragged(e, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent e) {
		if (draggingHand) { draggingHand = false; StyleConfig.save(); }
		settingsList.release();
		return super.mouseReleased(e);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double sx, double sy) {
		if (settings) { settingsList.scroll(sy); return true; }
		if (presets) { presetScroll -= sy * 30; return true; }
		if (packs) { packScroll -= sy * 30; return true; }
		if (mx < mainX() - 4) sideScroll -= sy * 20; else gridScroll -= sy * 30;
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (presets && presetName != null && presetName.isFocused()
				&& (event.key() == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER || event.key() == org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER)) {
			savePreset();
			return true;
		}
		boolean typing = (search != null && search.isFocused()) || (presetName != null && presetName.isFocused());
		if (!typing && StylesClient.OPEN.matches(event)) {
			this.minecraft.gui.setScreen(null);
			return true;
		}
		return super.keyPressed(event);
	}
}
