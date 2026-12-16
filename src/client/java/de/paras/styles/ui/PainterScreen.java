package de.paras.styles.ui;

import de.paras.styles.StyleConfig;
import de.paras.styles.StyleStore;
import de.paras.styles.StylesClient;
import de.paras.styles.Theme;
import de.paras.styles.core.Builtins;
import de.paras.styles.core.PackScanner;
import de.paras.styles.core.PackSource;
import de.paras.styles.core.Painted;
import de.paras.styles.core.Preview3D;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Item Painter: favorisierte Kategorien bemalen und als eigenen Style speichern. */
public class PainterScreen extends Screen {
	private final Screen parent;

	// Auswahl
	private final List<String> items = new ArrayList<>();
	private int itemIdx;
	private List<String> textures = new ArrayList<>();
	private int texIdx;
	/** Vorlagen: Name + Bytes (Vanilla zuerst, dann Packs). */
	private final List<String> tplNames = new ArrayList<>();
	private final List<byte[]> tplData = new ArrayList<>();
	private int tplIdx;

	// Bild
	private int iw, ih;
	private int[] px, orig;
	private final Deque<int[]> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
	private String problem; // warum gerade nicht gemalt werden kann

	// Werkzeuge
	private static final String[] TOOL_ICON = {"✎", "⌫", "◉", "▧", "╱"};
	private static final String[] TOOL_NAME = {"Stift", "Radierer", "Pipette", "Füllen", "Linie"};
	private int tool, brush = 1;
	private boolean mirror;

	// Farbe
	private float hue = 0.92f, sat = 0.53f, val = 0.96f;
	private int alpha = 255;
	private final List<Integer> recent = new ArrayList<>();
	private List<Integer> itemColors = new ArrayList<>();
	private EditBox hex;
	private boolean hexUpdating;

	// Maus
	private int drag; // 0 nichts, 1 malen, 2 SV, 3 Farbton, 4 Alpha, 5 Linie
	private int lastX = -1, lastY = -1, lineX, lineY, lineEX, lineEY;
	private String toast = "";
	private long toastUntil;

	public PainterScreen(Screen parent) {
		super(Component.literal("Item Painter"));
		this.parent = parent;
	}

	@Override public boolean isPauseScreen() { return false; }

	@Override
	public void onClose() { this.minecraft.gui.setScreen(parent); }

	// ------------------------------------------------------------ Layout
	private int px0() { return 10; }
	private int py0() { return 10; }
	private int pw() { return this.width - 20; }
	private int ph() { return this.height - 20; }
	private static final int HEAD = 26, FOOT = 28, LEFT = 118, TOOLS = 26, RIGHT = 132;
	private int leftX() { return px0() + 8; }
	private int toolX() { return leftX() + LEFT + 6; }
	private int rightX() { return px0() + pw() - 8 - RIGHT; }
	private int areaX() { return toolX() + TOOLS + 8; }
	private int areaY() { return py0() + HEAD + 8; }
	private int areaW() { return rightX() - 8 - areaX(); }
	private int areaH() { return ph() - HEAD - FOOT - 26; }
	private int cell() {
		if (px == null) return 1;
		return Math.max(1, Math.min(areaW() / iw, areaH() / ih));
	}
	private int canX() { return areaX() + (areaW() - iw * cell()) / 2; }
	private int canY() { return areaY() + (areaH() - ih * cell()) / 2; }
	private static final int SV = 80;
	private int svX() { return rightX(); }
	private int svY() { return py0() + HEAD + 20; }

	@Override
	protected void init() {
		items.clear();
		items.addAll(StyleConfig.get().favorites);
		hex = new EditBox(this.font, 0, 0, 60, 14, Component.literal("HEX"));
		hex.setMaxLength(9);
		hex.setResponder(this::hexTyped);
		this.addRenderableWidget(hex);
		if (!items.isEmpty()) selectItem(Math.min(itemIdx, items.size() - 1));
		syncHex();
	}

	// ------------------------------------------------------------ Laden
	private void selectItem(int i) {
		itemIdx = i;
		String key = items.get(i);
		textures = Painted.textures(key, StyleStore.forKey(key));
		texIdx = 0;
		selectTexture();
	}

	private void selectTexture() {
		tplNames.clear(); tplData.clear(); tplIdx = 0;
		px = null; problem = null;
		if (textures.isEmpty()) { problem = "Diese Kategorie kann man nicht bemalen"; return; }
		String key = items.get(itemIdx), path = textures.get(texIdx);
		byte[] v = Builtins.vanilla(path);
		if (v != null) { tplNames.add("Vanilla"); tplData.add(v); }
		Set<String> seen = new LinkedHashSet<>();
		for (PackScanner.Style st : StyleStore.forKey(key)) {
			if (st.builtin || !st.files.contains(path) || !seen.add(st.pack)) continue;
			try (PackSource src = PackSource.open(StyleStore.packsDir().resolve(st.pack))) {
				byte[] b = src.read(path);
				if (b != null) { tplNames.add(StyleStore.cleanName(st.pack)); tplData.add(b); }
			} catch (Exception ignored) {
			}
		}
		if (tplData.isEmpty()) { problem = "Keine Vorlage gefunden"; return; }
		loadTemplate();
	}

	private void loadTemplate() {
		problem = null;
		BufferedImage img = Preview3D.decode(tplData.get(tplIdx));
		if (img == null) { problem = "Bild kann nicht gelesen werden"; px = null; return; }
		int w = img.getWidth(), h = img.getHeight();
		if (h > w && h % w == 0 && !textures.get(texIdx).contains("/gui/")) h = w; // Animation: nur erstes Bild
		if (w > Painted.MAX || h > Painted.MAX) { problem = "Zu groß zum Malen (" + w + "×" + h + ")"; px = null; return; }
		iw = w; ih = h;
		px = new int[w * h];
		for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) px[y * w + x] = img.getRGB(x, y);
		orig = px.clone();
		undo.clear(); redo.clear();
		// Farben aus dem Bild (bis 10, nach Farbton sortiert)
		Set<Integer> cols = new LinkedHashSet<>();
		for (int c : px) if ((c >>> 24) > 0) cols.add(c | 0xFF000000);
		List<Integer> l = new ArrayList<>(cols);
		l.sort((a, b) -> Float.compare(Color.RGBtoHSB((a >> 16) & 255, (a >> 8) & 255, a & 255, null)[0], Color.RGBtoHSB((b >> 16) & 255, (b >> 8) & 255, b & 255, null)[0]));
		itemColors = new ArrayList<>();
		int step = Math.max(1, l.size() / 10);
		for (int i = 0; i < l.size() && itemColors.size() < 10; i += step) itemColors.add(l.get(i));
	}

	// ------------------------------------------------------------ Farbe
	private int color() { return (alpha << 24) | (Color.HSBtoRGB(hue, sat, val) & 0xFFFFFF); }

	private void setColor(int argb) {
		float[] hsb = Color.RGBtoHSB((argb >> 16) & 255, (argb >> 8) & 255, argb & 255, null);
		if (hsb[1] > 0.01f) hue = hsb[0];
		sat = hsb[1]; val = hsb[2];
		alpha = argb >>> 24;
		syncHex();
	}

	private void syncHex() {
		if (hex == null) return;
		hexUpdating = true;
		hex.setValue(String.format(Locale.ROOT, "#%06X", color() & 0xFFFFFF));
		hexUpdating = false;
	}

	private void hexTyped(String s) {
		if (hexUpdating) return;
		String t = s.trim().replace("#", "");
		if (t.length() != 6) return;
		try {
			int rgb = Integer.parseInt(t, 16);
			float[] hsb = Color.RGBtoHSB((rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255, null);
			if (hsb[1] > 0.01f) hue = hsb[0];
			sat = hsb[1]; val = hsb[2];
			if (alpha == 0) alpha = 255;
		} catch (NumberFormatException ignored) {
		}
	}

	private void remember(int c) {
		recent.remove((Integer) c);
		recent.add(0, c);
		while (recent.size() > 10) recent.remove(recent.size() - 1);
	}

	// ------------------------------------------------------------ Malen
	private void pushUndo() {
		undo.push(px.clone());
		while (undo.size() > 60) undo.removeLast();
		redo.clear();
	}

	private void dot(int x, int y, int c) {
		for (int dy = 0; dy < brush; dy++) for (int dx = 0; dx < brush; dx++) {
			set(x + dx, y + dy, c);
			if (mirror) set(iw - 1 - (x + dx), y + dy, c);
		}
	}

	private void set(int x, int y, int c) { if (x >= 0 && y >= 0 && x < iw && y < ih) px[y * iw + x] = c; }

	private void stroke(int x0, int y0, int x1, int y1, int c) {
		int dx = Math.abs(x1 - x0), dy = -Math.abs(y1 - y0), sx = x0 < x1 ? 1 : -1, sy = y0 < y1 ? 1 : -1, err = dx + dy;
		while (true) {
			dot(x0, y0, c);
			if (x0 == x1 && y0 == y1) break;
			int e2 = 2 * err;
			if (e2 >= dy) { err += dy; x0 += sx; }
			if (e2 <= dx) { err += dx; y0 += sy; }
		}
	}

	private void fill(int x, int y, int c) {
		int target = px[y * iw + x];
		if (target == c) return;
		Deque<int[]> st = new ArrayDeque<>();
		st.push(new int[]{x, y});
		while (!st.isEmpty()) {
			int[] p = st.pop();
			int qx = p[0], qy = p[1];
			if (qx < 0 || qy < 0 || qx >= iw || qy >= ih || px[qy * iw + qx] != target) continue;
			px[qy * iw + qx] = c;
			st.push(new int[]{qx + 1, qy}); st.push(new int[]{qx - 1, qy}); st.push(new int[]{qx, qy + 1}); st.push(new int[]{qx, qy - 1});
		}
	}

	private int cellAtX(double mx) { return (int) Math.floor((mx - canX()) / cell()); }
	private int cellAtY(double my) { return (int) Math.floor((my - canY()) / cell()); }
	private boolean onCanvas(double mx, double my) {
		return px != null && mx >= canX() && my >= canY() && mx < canX() + iw * cell() && my < canY() + ih * cell();
	}

	private void save() {
		if (px == null) return;
		try {
			BufferedImage img = new BufferedImage(iw, ih, BufferedImage.TYPE_INT_ARGB);
			for (int y = 0; y < ih; y++) for (int x = 0; x < iw; x++) img.setRGB(x, y, px[y * iw + x]);
			String key = items.get(itemIdx);
			String name = Painted.save(key, StylesScreen.catName(key), textures.get(texIdx), img);
			StyleStore.refreshOwn(key);
			for (PackScanner.Style st : StyleStore.forKey(key))
				if ((Painted.PREFIX + name).equals(st.pack)) { StyleConfig.get().chosen.put(key, st.id()); break; }
			StyleConfig.save();
			StylesClient.dirty = true;
			toast("Gespeichert als „" + name + "“ und ausgewählt – Anwenden drücken");
		} catch (Exception e) {
			toast("Speichern fehlgeschlagen: " + e.getMessage());
		}
	}

	private void toast(String s) { toast = s; toastUntil = System.currentTimeMillis() + 4000; }

	// ------------------------------------------------------------ Zeichnen
	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		g.fill(0, 0, this.width, this.height, Theme.glass() ? Ui.argb(0x000000, StyleConfig.get().dim * 255 / 100) : 0xF00B0F1A);
		int x = px0(), y = py0(), w = pw(), h = ph();
		Ui.round(g, x - 1, y - 1, w + 2, h + 2, Theme.accentA(90));
		Ui.round(g, x, y, w, h, 0xE60B0F1A);
		// Kopf
		g.pose().pushMatrix();
		g.pose().translate(x + 8, y + 7);
		g.pose().scale(1.4f);
		Ui.text(g, font, "Para", 0, 0, Theme.accent());
		g.pose().popMatrix();
		Ui.text(g, font, "Styles", x + 8 + (int) (font.width("Para") * 1.4f) + 4, y + 10, Theme.TEXT);
		Ui.center(g, font, "ITEM PAINTER", x + w / 2, y + 10, Theme.TEXT);
		boolean bh = Ui.inside(mx, my, x + w - 78, y + 5, 70, 18);
		Ui.framed(g, x + w - 78, y + 5, 70, 18, bh ? Theme.accentA(70) : 0xFF0B0F1A, Theme.accentA(180));
		Ui.center(g, font, "< Zurück", x + w - 43, y + 10, Theme.TEXT);
		g.fill(x, y + HEAD, x + w, y + HEAD + 1, 0x30FFFFFF);

		left(g, mx, my);
		toolsBar(g, mx, my);
		canvas(g, mx, my);
		colors(g, mx, my);
		footer(g, mx, my);
		super.extractRenderState(g, mx, my, delta);
		// Werkzeug-Tooltip
		for (int i = 0; i < TOOL_NAME.length + 1; i++)
			if (Ui.inside(mx, my, toolX(), areaY() + i * 26, 24, 24))
				Ui.text(g, font, i < TOOL_NAME.length ? TOOL_NAME[i] : "Spiegeln (links = rechts)", mx + 10, my - 4, Theme.TEXT);
	}

	private void left(GuiGraphicsExtractor g, int mx, int my) {
		int x = leftX(), y = areaY();
		Ui.text(g, font, "FAVORITEN", x, y, Theme.accent());
		g.fill(x, y + 10, x + LEFT, y + 11, Theme.accentA(70));
		if (items.isEmpty()) {
			Ui.text(g, font, "Noch keine Favoriten.", x, y + 18, Theme.MUTED);
			Ui.text(g, font, "Im Menü mit ☆ markieren,", x, y + 30, 0xFF64748B);
			Ui.text(g, font, "dann hier bemalen.", x, y + 41, 0xFF64748B);
			return;
		}
		for (int i = 0; i < items.size(); i++) {
			int ry = y + 16 + i * 20;
			if (ry > areaY() + areaH() - 70) break;
			boolean sel = i == itemIdx, hov = Ui.inside(mx, my, x, ry, LEFT, 18);
			Ui.framed(g, x, ry, LEFT, 18, sel ? Theme.accentA(70) : (hov ? 0xFF1A2233 : 0xFF121826), sel ? Theme.accent() : 0x30FFFFFF);
			ItemStack ic = StylesScreen.keyIcon(items.get(i));
			if (!ic.isEmpty()) g.item(ic, x + 1, ry + 1);
			String n = StylesScreen.catName(items.get(i));
			while (font.width(n) > LEFT - 24 && n.length() > 2) n = n.substring(0, n.length() - 2) + ".";
			Ui.text(g, font, n, x + 20, ry + 5, sel ? Theme.TEXT : 0xFFCBD5E1);
		}
		int by = areaY() + areaH() - 62;
		if (textures.size() > 1) {
			Ui.text(g, font, "BILD", x, by, Theme.accent());
			String t = textures.get(texIdx); t = t.substring(t.lastIndexOf('/') + 1).replace(".png", "");
			arrowBox(g, mx, my, x, by + 10, t);
		}
		if (!tplNames.isEmpty()) {
			Ui.text(g, font, "VORLAGE", x, by + 32, Theme.accent());
			arrowBox(g, mx, my, x, by + 42, tplNames.get(tplIdx));
		}
	}

	private void arrowBox(GuiGraphicsExtractor g, int mx, int my, int x, int y, String label) {
		Ui.framed(g, x, y, LEFT, 16, 0xFF121826, 0x50FFFFFF);
		Ui.text(g, font, "◀", x + 4, y + 4, Ui.inside(mx, my, x, y, 16, 16) ? Theme.accent() : Theme.MUTED);
		Ui.right(g, font, "▶", x + LEFT - 4, y + 4, Ui.inside(mx, my, x + LEFT - 16, y, 16, 16) ? Theme.accent() : Theme.MUTED);
		while (font.width(label) > LEFT - 34 && label.length() > 2) label = label.substring(0, label.length() - 2) + ".";
		Ui.center(g, font, label, x + LEFT / 2, y + 4, Theme.TEXT);
	}

	private void toolsBar(GuiGraphicsExtractor g, int mx, int my) {
		int x = toolX(), y = areaY();
		for (int i = 0; i <= TOOL_ICON.length; i++) {
			int ty = y + i * 26;
			boolean on = i < TOOL_ICON.length ? tool == i : mirror;
			boolean hov = Ui.inside(mx, my, x, ty, 24, 24);
			Ui.framed(g, x, ty, 24, 24, on ? Theme.accentA(130) : (hov ? 0xFF1A2233 : 0xFF121826), on ? Theme.accent() : 0x40FFFFFF);
			Ui.center(g, font, i < TOOL_ICON.length ? TOOL_ICON[i] : "⇋", x + 12, ty + 8, Theme.TEXT);
		}
		int sy = y + (TOOL_ICON.length + 1) * 26 + 6;
		Ui.center(g, font, "Größe", x + 12, sy, Theme.MUTED);
		for (int b = 1; b <= 3; b++) {
			int by = sy + 10 + (b - 1) * 18;
			boolean on = brush == b;
			Ui.framed(g, x, by, 24, 16, on ? Theme.accentA(110) : 0xFF121826, on ? Theme.accent() : 0x40FFFFFF);
			int q = b * 2;
			g.fill(x + 12 - q / 2, by + 8 - q / 2, x + 12 - q / 2 + q, by + 8 - q / 2 + q, Theme.TEXT);
		}
	}

	private void canvas(GuiGraphicsExtractor g, int mx, int my) {
		if (px == null) {
			Ui.center(g, font, problem != null ? problem : "Wähle links ein Item", areaX() + areaW() / 2, areaY() + areaH() / 2, Theme.MUTED);
			return;
		}
		int c = cell(), cx = canX(), cy = canY();
		g.fill(cx - 2, cy - 2, cx + iw * c + 2, cy + ih * c + 2, Theme.accent());
		for (int y = 0; y < ih; y++) for (int x = 0; x < iw; x++) {
			int sx = cx + x * c, sy = cy + y * c;
			g.fill(sx, sy, sx + c, sy + c, ((x + y) & 1) == 0 ? 0xFF343A48 : 0xFF282D3A);
			int p = px[y * iw + x];
			if ((p >>> 24) > 0) g.fill(sx, sy, sx + c, sy + c, p);
		}
		if (c >= 6) {
			for (int k = 1; k < iw; k++) g.fill(cx + k * c, cy, cx + k * c + 1, cy + ih * c, 0x16FFFFFF);
			for (int k = 1; k < ih; k++) g.fill(cx, cy + k * c, cx + iw * c, cy + k * c + 1, 0x16FFFFFF);
		}
		if (drag == 5) { // Linien-Vorschau
			int dx = Math.abs(lineEX - lineX), dy = -Math.abs(lineEY - lineY), sx = lineX < lineEX ? 1 : -1, sy = lineY < lineEY ? 1 : -1, err = dx + dy, x0 = lineX, y0 = lineY;
			while (true) {
				g.fill(cx + x0 * c, cy + y0 * c, cx + x0 * c + c * brush, cy + y0 * c + c * brush, (color() & 0xFFFFFF) | 0xB0000000);
				if (x0 == lineEX && y0 == lineEY) break;
				int e2 = 2 * err;
				if (e2 >= dy) { err += dy; x0 += sx; }
				if (e2 <= dx) { err += dx; y0 += sy; }
			}
		}
		if (onCanvas(mx, my)) {
			int hx = cellAtX(mx), hy = cellAtY(my);
			int sx = cx + hx * c, sy = cy + hy * c, s = c * (tool <= 1 || tool == 4 ? brush : 1);
			g.fill(sx - 1, sy - 1, sx + s + 1, sy, 0xFFFFFFFF); g.fill(sx - 1, sy + s, sx + s + 1, sy + s + 1, 0xFFFFFFFF);
			g.fill(sx - 1, sy, sx, sy + s, 0xFFFFFFFF); g.fill(sx + s, sy, sx + s + 1, sy + s, 0xFFFFFFFF);
			Ui.text(g, font, "Pixel " + (hx + 1) + ", " + (hy + 1), areaX(), areaY() + areaH() + 4, Theme.MUTED);
		} else {
			Ui.text(g, font, "Links = malen · Rechts = Pipette", areaX(), areaY() + areaH() + 4, 0xFF64748B);
		}
	}

	private void colors(GuiGraphicsExtractor g, int mx, int my) {
		int x = rightX(), y = areaY();
		Ui.text(g, font, "FARBE", x, y, Theme.accent());
		g.fill(x, y + 10, x + RIGHT, y + 11, Theme.accentA(70));
		int sx = svX(), sy = svY();
		// Sättigung/Helligkeit: Spalten mit Verlauf nach Schwarz
		int cols = SV / 2;
		for (int i = 0; i < cols; i++) {
			float s = i / (float) (cols - 1);
			int top = 0xFF000000 | (Color.HSBtoRGB(hue, s, 1f) & 0xFFFFFF);
			Ui.gradient(g, sx + i * 2, sy, sx + i * 2 + 2, sy + SV, top, 0xFF000000);
		}
		int kx = sx + Math.round(sat * (SV - 1)), ky = sy + Math.round((1 - val) * (SV - 1));
		g.fill(kx - 3, ky - 3, kx + 4, ky - 2, 0xFFFFFFFF); g.fill(kx - 3, ky + 3, kx + 4, ky + 4, 0xFFFFFFFF);
		g.fill(kx - 3, ky - 2, kx - 2, ky + 3, 0xFFFFFFFF); g.fill(kx + 3, ky - 2, kx + 4, ky + 3, 0xFFFFFFFF);
		// Farbton
		int hx = sx + SV + 6;
		for (int i = 0; i < SV; i += 2) g.fill(hx, sy + i, hx + 10, sy + i + 2, 0xFF000000 | (Color.HSBtoRGB(i / (float) SV, 1f, 1f) & 0xFFFFFF));
		int hy = sy + Math.round(hue * (SV - 1));
		g.fill(hx - 2, hy - 1, hx + 12, hy + 1, 0xFFFFFFFF);
		// Alpha
		int ax = hx + 16;
		for (int i = 0; i < SV; i += 4) g.fill(ax, sy + i, ax + 10, sy + i + 4, ((i / 4) & 1) == 0 ? 0xFF343A48 : 0xFF282D3A);
		Ui.gradient(g, ax, sy, ax + 10, sy + SV, 0xFF000000 | (color() & 0xFFFFFF), color() & 0xFFFFFF);
		int ay = sy + Math.round((1 - alpha / 255f) * (SV - 1));
		g.fill(ax - 2, ay - 1, ax + 12, ay + 1, 0xFFFFFFFF);
		// aktuelle Farbe + HEX
		int cy = sy + SV + 8;
		g.fill(x, cy, x + 22, cy + 16, 0xFF000000 | color());
		hex.setX(x + 28); hex.setY(cy + 1); hex.setWidth(RIGHT - 28 - 4);
		// Zuletzt benutzt / Farben aus dem Item
		int ry = cy + 24;
		Ui.text(g, font, "Zuletzt", x, ry, Theme.MUTED);
		swatches(g, mx, my, recent, x, ry + 10);
		Ui.text(g, font, "Aus dem Item", x, ry + 40, Theme.MUTED);
		swatches(g, mx, my, itemColors, x, ry + 50);
	}

	private void swatches(GuiGraphicsExtractor g, int mx, int my, List<Integer> l, int x, int y) {
		for (int i = 0; i < 10; i++) {
			int sx = x + (i % 5) * 26, sy = y + (i / 5) * 13;
			if (i < l.size()) {
				boolean hov = Ui.inside(mx, my, sx, sy, 24, 11);
				g.fill(sx, sy, sx + 24, sy + 11, hov ? 0xFFFFFFFF : 0x50FFFFFF);
				g.fill(sx + 1, sy + 1, sx + 23, sy + 10, l.get(i) | 0xFF000000);
			} else g.fill(sx, sy, sx + 24, sy + 11, 0x20FFFFFF);
		}
	}

	private static final String[] FOOT_BTN = {"↶ Zurück", "↷ Vor", "Zurücksetzen"};

	private void footer(GuiGraphicsExtractor g, int mx, int my) {
		int x = px0() + 8, y = py0() + ph() - FOOT + 2, bw = 66;
		g.fill(px0(), y - 5, px0() + pw(), y - 4, 0x30FFFFFF);
		for (int i = 0; i < 3; i++) {
			int bx = x + i * (bw + 4);
			boolean hov = Ui.inside(mx, my, bx, y, bw, 20);
			Ui.framed(g, bx, y, bw, 20, hov ? 0xFF1A2233 : 0xFF121826, 0x50FFFFFF);
			Ui.center(g, font, FOOT_BTN[i], bx + bw / 2, y + 6, Theme.TEXT);
		}
		// kleine Vorschau in echter Größe
		if (px != null) {
			int vx = x + 3 * (bw + 4) + 8;
			Ui.text(g, font, "Vorschau", vx, y + 6, Theme.MUTED);
			vx += font.width("Vorschau") + 6;
			for (int s : new int[]{1, 2}) {
				int scale = s * Math.max(1, 16 / Math.max(iw, ih));
				for (int yy = 0; yy < ih; yy++) for (int xx = 0; xx < iw; xx++) {
					int p = px[yy * iw + xx];
					if ((p >>> 24) > 0) g.fill(vx + xx * scale, y + yy * scale - (ih * scale - 20) / 2, vx + xx * scale + scale, y + yy * scale + scale - (ih * scale - 20) / 2, p);
				}
				vx += iw * scale + 8;
			}
		}
		int sw = 130, sx = px0() + pw() - 8 - sw;
		boolean hov = Ui.inside(mx, my, sx, y, sw, 20), ok = px != null;
		Ui.framed(g, sx, y, sw, 20, ok ? (hov ? Theme.accentA(255) : Theme.accentA(210)) : 0xFF121826, Theme.accent());
		Ui.center(g, font, "Als Style speichern", sx + sw / 2, y + 6, ok ? 0xFF0B0F1A : Theme.MUTED);
		if (System.currentTimeMillis() < toastUntil) Ui.right(g, font, toast, sx - 8, y + 6, Theme.GREEN);
	}

	// ------------------------------------------------------------ Eingaben
	@Override
	public boolean mouseClicked(MouseButtonEvent e, boolean dbl) {
		if (super.mouseClicked(e, dbl)) return true;
		double mx = e.x(), my = e.y();
		int x = px0(), w = pw();
		if (Ui.inside(mx, my, x + w - 78, py0() + 5, 70, 18)) { onClose(); return true; }
		// Liste links
		int lx = leftX(), ly = areaY();
		for (int i = 0; i < items.size(); i++) {
			int ry = ly + 16 + i * 20;
			if (ry > areaY() + areaH() - 70) break;
			if (Ui.inside(mx, my, lx, ry, LEFT, 18)) { selectItem(i); return true; }
		}
		int by = areaY() + areaH() - 62;
		if (textures.size() > 1 && Ui.inside(mx, my, lx, by + 10, LEFT, 16)) {
			texIdx = Math.floorMod(texIdx + (mx < lx + LEFT / 2 ? -1 : 1), textures.size());
			selectTexture(); return true;
		}
		if (!tplNames.isEmpty() && Ui.inside(mx, my, lx, by + 42, LEFT, 16)) {
			tplIdx = Math.floorMod(tplIdx + (mx < lx + LEFT / 2 ? -1 : 1), tplNames.size());
			loadTemplate(); return true;
		}
		// Werkzeuge
		int tx = toolX();
		for (int i = 0; i <= TOOL_ICON.length; i++)
			if (Ui.inside(mx, my, tx, areaY() + i * 26, 24, 24)) { if (i < TOOL_ICON.length) tool = i; else mirror = !mirror; return true; }
		int sy0 = areaY() + (TOOL_ICON.length + 1) * 26 + 16;
		for (int b = 1; b <= 3; b++) if (Ui.inside(mx, my, tx, sy0 + (b - 1) * 18, 24, 16)) { brush = b; return true; }
		// Farbe
		if (Ui.inside(mx, my, svX(), svY(), SV, SV)) { drag = 2; pickSV(mx, my); return true; }
		if (Ui.inside(mx, my, svX() + SV + 4, svY(), 14, SV)) { drag = 3; pickHue(my); return true; }
		if (Ui.inside(mx, my, svX() + SV + 20, svY(), 14, SV)) { drag = 4; pickAlpha(my); return true; }
		int ry = svY() + SV + 8 + 24;
		if (pickSwatch(mx, my, recent, rightX(), ry + 10) || pickSwatch(mx, my, itemColors, rightX(), ry + 50)) return true;
		// Fußleiste
		int fx = px0() + 8, fy = py0() + ph() - FOOT + 2;
		if (Ui.inside(mx, my, fx, fy, 66, 20)) { if (!undo.isEmpty()) { redo.push(px.clone()); px = undo.pop(); } return true; }
		if (Ui.inside(mx, my, fx + 70, fy, 66, 20)) { if (!redo.isEmpty()) { undo.push(px.clone()); px = redo.pop(); } return true; }
		if (Ui.inside(mx, my, fx + 140, fy, 66, 20)) { if (orig != null) { pushUndo(); px = orig.clone(); } return true; }
		if (Ui.inside(mx, my, px0() + pw() - 138, fy, 130, 20)) { save(); return true; }
		// Leinwand
		if (onCanvas(mx, my)) {
			int cx = cellAtX(mx), cy = cellAtY(my);
			boolean right = e.button() == 1;
			if (right || tool == 2) { setColor(px[cy * iw + cx]); if (alpha == 0) alpha = 255; syncHex(); return true; }
			if (tool == 3) { pushUndo(); fill(cx, cy, color()); remember(color()); return true; }
			if (tool == 4) { drag = 5; lineX = lineEX = cx; lineY = lineEY = cy; return true; }
			pushUndo();
			int c = tool == 1 ? 0 : color();
			if (tool == 0) remember(color());
			dot(cx, cy, c);
			drag = 1; lastX = cx; lastY = cy;
			return true;
		}
		return false;
	}

	private boolean pickSwatch(double mx, double my, List<Integer> l, int x, int y) {
		for (int i = 0; i < l.size() && i < 10; i++)
			if (Ui.inside(mx, my, x + (i % 5) * 26, y + (i / 5) * 13, 24, 11)) { setColor(l.get(i) | 0xFF000000); return true; }
		return false;
	}

	private void pickSV(double mx, double my) {
		sat = (float) Math.max(0, Math.min(1, (mx - svX()) / (SV - 1)));
		val = 1f - (float) Math.max(0, Math.min(1, (my - svY()) / (SV - 1)));
		if (alpha == 0) alpha = 255;
		syncHex();
	}
	private void pickHue(double my) { hue = (float) Math.max(0, Math.min(0.999, (my - svY()) / (SV - 1))); syncHex(); }
	private void pickAlpha(double my) { alpha = (int) Math.round(255 * (1 - Math.max(0, Math.min(1, (my - svY()) / (SV - 1))))); }

	@Override
	public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
		double mx = e.x(), my = e.y();
		switch (drag) {
			case 1 -> {
				if (px == null) return true;
				int cx = Math.max(0, Math.min(iw - 1, cellAtX(mx))), cy = Math.max(0, Math.min(ih - 1, cellAtY(my)));
				stroke(lastX, lastY, cx, cy, tool == 1 ? 0 : color());
				lastX = cx; lastY = cy;
				return true;
			}
			case 2 -> { pickSV(mx, my); return true; }
			case 3 -> { pickHue(my); return true; }
			case 4 -> { pickAlpha(my); return true; }
			case 5 -> { lineEX = Math.max(0, Math.min(iw - 1, cellAtX(mx))); lineEY = Math.max(0, Math.min(ih - 1, cellAtY(my))); return true; }
			default -> { return super.mouseDragged(e, dx, dy); }
		}
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent e) {
		if (drag == 5 && px != null) { pushUndo(); stroke(lineX, lineY, lineEX, lineEY, color()); remember(color()); }
		drag = 0;
		return super.mouseReleased(e);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		boolean typing = hex != null && hex.isFocused();
		if (!typing && (event.modifiers() & org.lwjgl.glfw.GLFW.GLFW_MOD_CONTROL) != 0 && event.key() == org.lwjgl.glfw.GLFW.GLFW_KEY_Z) {
			if (!undo.isEmpty()) { redo.push(px.clone()); px = undo.pop(); }
			return true;
		}
		return super.keyPressed(event);
	}
}
