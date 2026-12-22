package de.paras.styles.ui;

import de.paras.styles.PreviewTex;
import de.paras.styles.StyleConfig;
import de.paras.styles.StyleStore;
import de.paras.styles.StylesClient;
import de.paras.styles.Theme;
import de.paras.styles.core.Builtins;
import de.paras.styles.core.PackScanner;
import de.paras.styles.core.PackSource;
import de.paras.styles.core.Painted;
import de.paras.styles.core.HandFix;
import de.paras.styles.core.PixelText;
import de.paras.styles.core.Preview3D;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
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

	/** Schon bemalte Bilder: bleiben erhalten, wenn man zum naechsten Bild oder Item weiterklickt. Schluessel: Kategorie|Pfad. */
	private static final class Work { int w, h, tpl; int[] px, orig; Deque<int[]> undo, redo; }
	private final Map<String, Work> work = new LinkedHashMap<>();

	// Werkzeuge
	private static final String[] TOOL_ICON = {"✎", "⌫", "◉", "▧", "╱", "✥", "T"};
	private static final String[] TOOL_NAME = {"Stift", "Radierer", "Pipette", "Füllen", "Linie", "Verschieben (auch Mittelklick / Leertaste)", "Text"};
	private static final int PAN = 5, TEXT = 6;
	private int tool, brush = 1;
	private boolean mirror;
	/** "3D anwenden": Item sieht in beiden Haenden gleich aus (nur bei einfachen Items). */
	private boolean sym;

	// Text-Werkzeug: Der Text schwebt über dem Bild, bis er eingefügt wird
	private EditBox textBox;
	private String text = "";
	private int textSize = 1, textStyle, textX, textY;
	private boolean textPlaced;
	private int grabX, grabY;

	// Farbe
	private float hue = 0.92f, sat = 0.53f, val = 0.96f;
	private int alpha = 255;
	private final List<Integer> recent = new ArrayList<>();
	private List<Integer> itemColors = new ArrayList<>();
	private EditBox hex;
	private boolean hexUpdating;

	// Maus
	private int drag; // 0 nichts, 1 malen, 2 SV, 3 Farbton, 4 Alpha, 5 Linie, 6 verschieben, 7 Text ziehen
	// Ansicht
	private float zoom = 1, offX, offY;
	private double panMX, panMY;
	private float panOX, panOY;
	private boolean space;
	private Identifier texId;
	private int texHash;
	private int[] texRef;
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
	private int px0() { return 4; }
	private int py0() { return 4; }
	private int pw() { return this.width - 8; }
	private int ph() { return this.height - 8; }
	private static final int HEAD = 26, FOOT = 28, LEFT = 108, TOOLS = 26, RIGHT = 132;
	private int leftX() { return px0() + 8; }
	private int toolX() { return leftX() + LEFT + 6; }
	private int rightX() { return px0() + pw() - 8 - RIGHT; }
	private int areaX() { return toolX() + TOOLS + 6; }
	private int areaY() { return py0() + HEAD + 6; }
	private int areaW() { return rightX() - 6 - areaX(); }
	private int areaH() { return ph() - HEAD - FOOT - 22; }
	private float canX() { return areaX() + offX; }
	private float canY() { return canTop() + offY; }
	private static final int TEXT_BAR = 40;
	/** Beim Text-Werkzeug liegt über der Malfläche die Text-Leiste. */
	private int canTop() { return areaY() + (tool == TEXT ? TEXT_BAR : 0); }
	private int canH() { return areaH() - (tool == TEXT ? TEXT_BAR : 0); }
	/** Abstand der Werkzeug-Knöpfe - bei wenig Höhe enger, damit die Pinselgrößen noch hinpassen. */
	private int toolStep() { return Math.max(15, Math.min(26, (areaH() - 64) / (TOOL_ICON.length + 1))); }
	private int toolH() { return toolStep() - 2; }
	private int sizeStep() { return toolStep() >= 24 ? 18 : 15; }
	private int sizeY() { return areaY() + (TOOL_ICON.length + 1) * toolStep() + 14; }
	private float fitZoom() {
		float z = Math.min(areaW() / (float) iw, canH() / (float) ih) * 0.96f;
		return z >= 1 ? (float) Math.floor(z) : z;
	}
	private void fitView() {
		if (px == null) return;
		zoom = fitZoom();
		offX = (areaW() - iw * zoom) / 2f;
		offY = (canH() - ih * zoom) / 2f;
	}
	private void zoomAt(double mx, double my, float nz) {
		float min = Math.min(fitZoom(), 1f) * 0.5f;
		nz = Math.max(min, Math.min(64f, nz));
		if (nz >= 1) nz = Math.round(nz);
		float ax = (float) (mx - areaX()), ay = (float) (my - canTop());
		offX = ax - (ax - offX) * nz / zoom;
		offY = ay - (ay - offY) * nz / zoom;
		zoom = nz;
	}
	private static float nextZoom(float z, boolean in) {
		if (in) return z < 1 ? z * 1.5f : Math.max(z + 1, Math.round(z * 1.35f));
		return z <= 1 ? z / 1.5f : Math.min(z - 1, Math.round(z / 1.35f));
	}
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
		textBox = new EditBox(this.font, 0, 0, 100, 16, Component.literal("Text"));
		textBox.setHint(Component.literal("Text eingeben ..."));
		textBox.setMaxLength(48);
		textBox.setValue(text);
		textBox.setResponder(v -> text = v);
		textBox.visible = false;
		this.addRenderableWidget(textBox);
		if (px != null) fitView();
		else if (!items.isEmpty()) selectItem(Math.min(itemIdx, items.size() - 1));
		syncHex();
	}

	// ------------------------------------------------------------ Laden
	private void selectItem(int i) {
		stash();
		itemIdx = i;
		String key = items.get(i);
		textures = Painted.textures(key, StyleStore.forKey(key));
		texIdx = 0;
		selectTexture();
	}

	private void selectTexture() {
		tplNames.clear(); tplData.clear(); tplIdx = 0;
		px = null; orig = null; problem = null;
		undo.clear(); redo.clear();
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
		Work w = work.get(key + "|" + path); // schon bemalt? dann genau das wiederherstellen
		if (w != null) {
			iw = w.w; ih = w.h;
			px = w.px.clone(); orig = w.orig.clone();
			tplIdx = Math.max(0, Math.min(w.tpl, tplNames.size() - 1));
			undo.clear(); undo.addAll(w.undo);
			redo.clear(); redo.addAll(w.redo);
			problem = null;
			fitView();
		}
	}

	/** Das aktuelle Bild merken (falls bemalt), bevor man zu etwas anderem wechselt. */
	private void stash() {
		if (px == null || orig == null || items.isEmpty() || textures.isEmpty()) return;
		String k = items.get(itemIdx) + "|" + textures.get(texIdx);
		if (Arrays.equals(px, orig)) { work.remove(k); return; }
		Work w = new Work();
		w.w = iw; w.h = ih; w.tpl = tplIdx;
		w.px = px.clone(); w.orig = orig.clone();
		w.undo = new ArrayDeque<>(undo); w.redo = new ArrayDeque<>(redo);
		work.put(k, w);
	}

	/** Wie viele Bilder dieser Kategorie sind schon bemalt? */
	private int editedCount() {
		if (items.isEmpty() || textures.isEmpty()) return 0;
		String pre = items.get(itemIdx) + "|", cur = pre + textures.get(texIdx);
		int n = 0;
		for (String k : work.keySet()) if (k.startsWith(pre) && !k.equals(cur)) n++;
		if (px != null && orig != null && !Arrays.equals(px, orig)) n++;
		return n;
	}

	private static BufferedImage toImage(int[] p, int w, int h) {
		BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) img.setRGB(x, y, p[y * w + x]);
		return img;
	}

	private void loadTemplate() {
		problem = null;
		BufferedImage img = Preview3D.decode(tplData.get(tplIdx));
		if (img == null) { problem = "Bild kann nicht gelesen werden"; px = null; orig = null; undo.clear(); redo.clear(); return; }
		int w = img.getWidth(), h = img.getHeight();
		if (h > w && h % w == 0 && !textures.get(texIdx).contains("/gui/")) h = w; // Animation: nur erstes Bild
		if (w > Painted.MAX || h > Painted.MAX) { problem = "Zu groß zum Malen (" + w + "×" + h + ")"; px = null; orig = null; undo.clear(); redo.clear(); return; }
		iw = w; ih = h;
		px = new int[w * h];
		for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) px[y * w + x] = img.getRGB(x, y);
		orig = px.clone();
		textPlaced = false;
		textSize = Math.max(1, Math.min(maxTextSize(), iw / 256));
		undo.clear(); redo.clear();
		fitView();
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
		while (undo.size() > Math.max(15, Math.min(60, 4_000_000 / (iw * ih)))) undo.removeLast();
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

	// ------------------------------------------------------------ Text
	private int maxTextSize() { return Math.max(1, Math.min(12, iw / 16)); }
	private boolean hasText() { return px != null && !text.isBlank() && (tool == TEXT || tool == PAN); }
	private int textW() { return PixelText.width(text) * textSize; }
	private int textH() { return PixelText.HEIGHT * textSize; }

	/** Startplatz: Mitte des Bildes, bei Inventar/Kisten/Amboss Mitte des sichtbaren Fensters (links oben im Bild). */
	private void placeText() {
		if (textPlaced) return;
		boolean gui = textures.get(texIdx).contains("/gui/container/");
		textX = (gui ? iw * 88 / 256 : iw / 2) - textW() / 2;
		textY = (gui ? ih * 83 / 256 : ih / 2) - textH() / 2;
	}

	private List<int[]> textRects() {
		placeText();
		return PixelText.rects(text, textX, textY, textSize, textStyle, alpha == 0 ? color() | 0xFF000000 : color());
	}

	/** Schreibt den schwebenden Text fest ins Bild (mit Rückgängig). */
	private void stampText() {
		if (!hasText()) return;
		List<int[]> l = textRects();
		pushUndo();
		for (int[] q : l) for (int y = 0; y < q[3]; y++) for (int x = 0; x < q[2]; x++) set(q[0] + x, q[1] + y, q[4]);
		remember(color());
		textPlaced = false;
		textBox.setValue("");
		text = "";
	}

	private void setTool(int t) {
		if (t == tool) return;
		if (t != PAN && t != TEXT) stampText(); // angefangener Text geht beim Wechseln nicht verloren
		boolean fit = px != null && Math.abs(zoom - fitZoom()) < 0.001f;
		int before = canTop();
		tool = t;
		if (fit) fitView(); else offY += before - canTop();
		if (t == TEXT) { textBox.visible = px != null; this.setFocused(textBox); }
		else if (this.getFocused() == textBox) this.setFocused(null);
	}

	private void textBar(GuiGraphicsExtractor g, int mx, int my) {
		boolean on = tool == TEXT && px != null;
		textBox.visible = on;
		if (!on) return;
		int x = areaX(), y = areaY(), w = areaW();
		textBox.setX(x); textBox.setY(y); textBox.setWidth(w);
		y += 20;
		textButton(g, mx, my, x, y, 16, "−");
		Ui.center(g, font, textSize + "x", x + 28, y + 4, Theme.TEXT);
		textButton(g, mx, my, x + 40, y, 16, "+");
		textButton(g, mx, my, x + 60, y, 50, PixelText.STYLES[textStyle]);
		textButton(g, mx, my, x + 114, y, Math.min(70, w - 114), "Einfügen");
	}

	private void textButton(GuiGraphicsExtractor g, int mx, int my, int x, int y, int w, String label) {
		Ui.framed(g, x, y, w, 16, Ui.inside(mx, my, x, y, w, 16) ? Theme.accentA(70) : 0xFF121826, 0x50FFFFFF);
		Ui.center(g, font, label, x + w / 2, y + 4, Theme.TEXT);
	}

	private boolean textBarClick(double mx, double my) {
		if (tool != TEXT || px == null) return false;
		int x = areaX(), y = areaY() + 20, w = areaW();
		if (Ui.inside(mx, my, x, y, 16, 16)) { textSize = Math.max(1, textSize - 1); return true; }
		if (Ui.inside(mx, my, x + 40, y, 16, 16)) { textSize = Math.min(maxTextSize(), textSize + 1); return true; }
		if (Ui.inside(mx, my, x + 60, y, 50, 16)) { textStyle = (textStyle + 1) % PixelText.STYLES.length; return true; }
		if (Ui.inside(mx, my, x + 114, y, Math.min(70, w - 114), 16)) { stampText(); return true; }
		return false;
	}

	private int cellAtX(double mx) { return (int) Math.floor((mx - canX()) / zoom); }
	private int cellAtY(double my) { return (int) Math.floor((my - canY()) / zoom); }
	private boolean inArea(double mx, double my) { return Ui.inside(mx, my, areaX(), canTop(), areaW(), canH()); }
	private boolean onCanvas(double mx, double my) {
		if (px == null || !inArea(mx, my)) return false;
		int x = cellAtX(mx), y = cellAtY(my);
		return x >= 0 && y >= 0 && x < iw && y < ih;
	}

	/** Malfläche als Textur (schnell, auch bei 256x256). */
	private Identifier tex() {
		if (px == null) return null;
		int hsh = java.util.Arrays.hashCode(px);
		if (texId == null || texRef != px || hsh != texHash) {
			texId = PreviewTex.live("painter", px, iw);
			texRef = px; texHash = hsh;
		}
		return texId;
	}

	private void save() {
		if (px == null) return;
		stampText(); // noch schwebenden Text mitspeichern
		try {
			stash();
			String key = items.get(itemIdx), pre = key + "|", cur = pre + textures.get(texIdx);
			List<String> paths = new ArrayList<>();
			List<BufferedImage> imgs = new ArrayList<>();
			// Hauptbild = das aktuelle (wenn bemalt), danach alle anderen bemalten Bilder dieser Kategorie
			Work cw = work.get(cur);
			if (cw != null) { paths.add(textures.get(texIdx)); imgs.add(toImage(cw.px, cw.w, cw.h)); }
			for (Map.Entry<String, Work> e : work.entrySet()) {
				if (!e.getKey().startsWith(pre) || e.getKey().equals(cur)) continue;
				paths.add(e.getKey().substring(pre.length()));
				imgs.add(toImage(e.getValue().px, e.getValue().w, e.getValue().h));
			}
			if (paths.isEmpty()) { paths.add(textures.get(texIdx)); imgs.add(toImage(px, iw, ih)); } // nichts bemalt: aktuelles Bild wie bisher
			boolean useSym = sym && HandFix.eligible(paths.get(0));
			String name = Painted.save(key, StylesScreen.catName(key), paths, imgs, useSym);
			StyleStore.refreshOwn(key);
			for (PackScanner.Style st : StyleStore.forKey(key))
				if ((Painted.PREFIX + name).equals(st.pack)) { StyleConfig.get().chosen.put(key, st.id()); break; }
			StyleConfig.save();
			StylesClient.dirty = true;
			toast("Gespeichert als „" + name + "“" + (paths.size() > 1 ? " (" + paths.size() + " Bilder)" : "") + (useSym ? " (3D)" : "") + " und ausgewählt – Anwenden drücken");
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
		textBar(g, mx, my);
		colors(g, mx, my);
		footer(g, mx, my);
		super.extractRenderState(g, mx, my, delta);
		// Werkzeug-Tooltip
		for (int i = 0; i < TOOL_NAME.length + 1; i++)
			if (Ui.inside(mx, my, toolX(), areaY() + i * toolStep(), 24, toolH()))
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
			int ed = editedCount();
			Ui.text(g, font, "BILD" + (ed > 0 ? " · " + ed + " bemalt" : ""), x, by, Theme.accent());
			String t = textures.get(texIdx); t = t.substring(t.lastIndexOf('/') + 1).replace(".png", "");
			if (px != null && orig != null && !Arrays.equals(px, orig)) t = "● " + t;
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
			int ty = y + i * toolStep();
			boolean on = i < TOOL_ICON.length ? tool == i : mirror;
			boolean hov = Ui.inside(mx, my, x, ty, 24, toolH());
			Ui.framed(g, x, ty, 24, toolH(), on ? Theme.accentA(130) : (hov ? 0xFF1A2233 : 0xFF121826), on ? Theme.accent() : 0x40FFFFFF);
			Ui.center(g, font, i < TOOL_ICON.length ? TOOL_ICON[i] : "⇋", x + 12, ty + (toolH() - 8) / 2, Theme.TEXT);
		}
		int sy = sizeY();
		Ui.center(g, font, "Größe", x + 12, sy - 10, Theme.MUTED);
		for (int b = 1; b <= 3; b++) {
			int by = sy + (b - 1) * sizeStep();
			boolean on = brush == b;
			Ui.framed(g, x, by, 24, sizeStep() - 2, on ? Theme.accentA(110) : 0xFF121826, on ? Theme.accent() : 0x40FFFFFF);
			int q = b * 2;
			g.fill(x + 12 - q / 2, by + sizeStep() / 2 - 1 - q / 2, x + 12 - q / 2 + q, by + sizeStep() / 2 - 1 - q / 2 + q, Theme.TEXT);
		}
	}

	private void canvas(GuiGraphicsExtractor g, int mx, int my) {
		int ax = areaX(), ay = canTop(), aw = areaW(), ah = canH();
		g.fill(ax, ay, ax + aw, ay + ah, 0xFF080B12);
		if (px == null) {
			Ui.center(g, font, problem != null ? problem : "Wähle links ein Item", ax + aw / 2, ay + ah / 2, Theme.MUTED);
			return;
		}
		float z = zoom, cx = canX(), cy = canY();
		int x1 = Math.max(ax, (int) Math.floor(cx)), y1 = Math.max(ay, (int) Math.floor(cy));
		int x2 = Math.min(ax + aw, (int) Math.ceil(cx + iw * z)), y2 = Math.min(ay + ah, (int) Math.ceil(cy + ih * z));
		g.enableScissor(ax, ay, ax + aw, ay + ah);
		// Rahmen + Karomuster (durchsichtig)
		g.fill((int) cx - 2, (int) cy - 2, (int) Math.ceil(cx + iw * z) + 2, (int) Math.ceil(cy + ih * z) + 2, Theme.accent());
		for (int yy = y1; yy < y2; yy += 8) for (int xx = x1; xx < x2; xx += 8)
			g.fill(xx, yy, Math.min(xx + 8, x2), Math.min(yy + 8, y2), (((xx - x1) / 8 + (yy - y1) / 8) & 1) == 0 ? 0xFF343A48 : 0xFF282D3A);
		Identifier id = tex();
		int vx0 = Math.max(0, (int) Math.floor((ax - cx) / z)), vy0 = Math.max(0, (int) Math.floor((ay - cy) / z));
		int vx1 = Math.min(iw, (int) Math.ceil((ax + aw - cx) / z)), vy1 = Math.min(ih, (int) Math.ceil((ay + ah - cy) / z));
		if (id != null) {
			g.pose().pushMatrix();
			g.pose().translate(cx, cy);
			g.pose().scale(z, z);
			g.blit(RenderPipelines.GUI_TEXTURED, id, 0, 0, 0, 0, iw, ih, iw, ih);
			g.pose().popMatrix();
		} else if ((long) (vx1 - vx0) * (vy1 - vy0) <= 20000) {
			for (int y = vy0; y < vy1; y++) for (int x = vx0; x < vx1; x++) {
				int p = px[y * iw + x];
				if ((p >>> 24) > 0) g.fill((int) (cx + x * z), (int) (cy + y * z), (int) (cx + (x + 1) * z), (int) (cy + (y + 1) * z), p);
			}
		}
		if (z >= 6) {
			for (int k = Math.max(1, vx0); k < vx1; k++) { int lx = (int) (cx + k * z); g.fill(lx, y1, lx + 1, y2, 0x18FFFFFF); }
			for (int k = Math.max(1, vy0); k < vy1; k++) { int ly = (int) (cy + k * z); g.fill(x1, ly, x2, ly + 1, 0x18FFFFFF); }
		}
		if (drag == 5) { // Linien-Vorschau
			int dx = Math.abs(lineEX - lineX), dy = -Math.abs(lineEY - lineY), sx = lineX < lineEX ? 1 : -1, sy = lineY < lineEY ? 1 : -1, err = dx + dy, x0 = lineX, y0 = lineY;
			while (true) {
				g.fill((int) (cx + x0 * z), (int) (cy + y0 * z), (int) Math.ceil(cx + (x0 + brush) * z), (int) Math.ceil(cy + (y0 + brush) * z), (color() & 0xFFFFFF) | 0xB0000000);
				if (x0 == lineEX && y0 == lineEY) break;
				int e2 = 2 * err;
				if (e2 >= dy) { err += dy; x0 += sx; }
				if (e2 <= dx) { err += dx; y0 += sy; }
			}
		}
		if (hasText()) { // schwebender Text + Rahmen
			for (int[] q : textRects())
				g.fill((int) (cx + q[0] * z), (int) (cy + q[1] * z), (int) Math.ceil(cx + (q[0] + q[2]) * z), (int) Math.ceil(cy + (q[1] + q[3]) * z), q[4]);
			int tx0 = (int) (cx + textX * z) - 2, ty0 = (int) (cy + textY * z) - 2, tx1 = (int) Math.ceil(cx + (textX + textW()) * z) + 2, ty1 = (int) Math.ceil(cy + (textY + textH()) * z) + 2;
			g.fill(tx0, ty0, tx1, ty0 + 1, 0x90FFFFFF); g.fill(tx0, ty1 - 1, tx1, ty1, 0x90FFFFFF);
			g.fill(tx0, ty0, tx0 + 1, ty1, 0x90FFFFFF); g.fill(tx1 - 1, ty0, tx1, ty1, 0x90FFFFFF);
		}
		boolean panMode = tool == PAN || tool == TEXT || space || drag == 6;
		if (onCanvas(mx, my) && !panMode) {
			int hx = cellAtX(mx), hy = cellAtY(my);
			int b = tool <= 1 || tool == 4 ? brush : 1;
			int sx = (int) (cx + hx * z), sy = (int) (cy + hy * z), ex = (int) Math.ceil(cx + (hx + b) * z), ey = (int) Math.ceil(cy + (hy + b) * z);
			g.fill(sx - 1, sy - 1, ex + 1, sy, 0xFFFFFFFF); g.fill(sx - 1, ey, ex + 1, ey + 1, 0xFFFFFFFF);
			g.fill(sx - 1, sy, sx, ey, 0xFFFFFFFF); g.fill(ex, sy, ex + 1, ey, 0xFFFFFFFF);
		}
		g.disableScissor();
		// Info + Zoom-Knöpfe unter der Fläche
		int iy = ay + ah + 5;
		if (onCanvas(mx, my)) Ui.text(g, font, "Pixel " + (cellAtX(mx) + 1) + ", " + (cellAtY(my) + 1) + "  (" + iw + "×" + ih + ")", ax, iy, Theme.MUTED);
		else if (tool == TEXT) Ui.text(g, font, "Text mit der Maus ziehen", ax, iy, 0xFF64748B);
		else Ui.text(g, font, "Mausrad = Zoom · Mittelklick/Leertaste = verschieben", ax, iy, 0xFF64748B);
		int bx = ax + aw - 3 * 20 - 40;
		Ui.right(g, font, (z >= 1 ? Math.round(z * 100) : Math.round(z * 100)) + "%", bx - 4, iy, Theme.TEXT);
		String[] zb = {"−", "+", "⤢"};
		for (int i = 0; i < 3; i++) {
			int zx = bx + i * 20;
			boolean hov = Ui.inside(mx, my, zx, iy - 4, 18, 15);
			Ui.framed(g, zx, iy - 4, 18, 15, hov ? Theme.accentA(70) : 0xFF121826, 0x50FFFFFF);
			Ui.center(g, font, zb[i], zx + 9, iy, Theme.TEXT);
		}
		Ui.text(g, font, "1:1", bx + 62, iy, Ui.inside(mx, my, bx + 60, iy - 4, 22, 15) ? Theme.accent() : Theme.MUTED);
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
		// 3D anwenden (beide Haende gleich)
		if (symVisible()) {
			int sy2 = symY();
			boolean sh = Ui.inside(mx, my, x, sy2, RIGHT, 24);
			Ui.framed(g, x, sy2 + 1, 10, 10, sym ? Theme.accent() : 0xFF121826, sh ? Theme.accent() : 0x80FFFFFF);
			if (sym) g.fill(x + 3, sy2 + 4, x + 7, sy2 + 8, 0xFF0B0F1A);
			Ui.text(g, font, "3D anwenden", x + 15, sy2 + 2, sym ? Theme.TEXT : Theme.MUTED);
			Ui.text(g, font, "beide Hände gleich", x + 15, sy2 + 13, 0xFF64748B);
		}
	}

	/** Ist das gerade bemalte Bild ein einfaches Item, bei dem "3D anwenden" geht? */
	private boolean symOk() { return px != null && !textures.isEmpty() && HandFix.eligible(textures.get(texIdx)); }

	private int symY() { return svY() + SV + 8 + 24 + 82; }

	private boolean symVisible() { return symOk() && symY() + 26 < py0() + ph() - FOOT; }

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
		// kleine Vorschau
		Identifier id = tex();
		if (px != null && id != null) {
			int vx = x + 3 * (bw + 4) + 8;
			Ui.text(g, font, "Vorschau", vx, y + 6, Theme.MUTED);
			vx += font.width("Vorschau") + 6;
			float base = Math.min(20f / ih, 90f / iw);
			for (float f : new float[]{Math.min(1f, base), base}) {
				if (f == base && f <= 1f && vx > x + 3 * (bw + 4) + 80) break;
				g.pose().pushMatrix();
				g.pose().translate(vx, y + 10 - ih * f / 2);
				g.pose().scale(f, f);
				g.blit(RenderPipelines.GUI_TEXTURED, id, 0, 0, 0, 0, iw, ih, iw, ih);
				g.pose().popMatrix();
				vx += (int) Math.ceil(iw * f) + 8;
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
		this.setFocused(null); // raus aus den Textfeldern, damit Strg+Z und Leertaste wieder gehen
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
			stash();
			texIdx = Math.floorMod(texIdx + (mx < lx + LEFT / 2 ? -1 : 1), textures.size());
			selectTexture(); return true;
		}
		if (!tplNames.isEmpty() && Ui.inside(mx, my, lx, by + 42, LEFT, 16)) {
			tplIdx = Math.floorMod(tplIdx + (mx < lx + LEFT / 2 ? -1 : 1), tplNames.size());
			loadTemplate(); return true;
		}
		if (textBarClick(mx, my)) return true;
		// Werkzeuge
		int tx = toolX();
		for (int i = 0; i <= TOOL_ICON.length; i++)
			if (Ui.inside(mx, my, tx, areaY() + i * toolStep(), 24, toolH())) { if (i < TOOL_ICON.length) setTool(i); else mirror = !mirror; return true; }
		int sy0 = sizeY();
		for (int b = 1; b <= 3; b++) if (Ui.inside(mx, my, tx, sy0 + (b - 1) * sizeStep(), 24, sizeStep() - 2)) { brush = b; return true; }
		// Farbe
		if (Ui.inside(mx, my, svX(), svY(), SV, SV)) { drag = 2; pickSV(mx, my); return true; }
		if (Ui.inside(mx, my, svX() + SV + 4, svY(), 14, SV)) { drag = 3; pickHue(my); return true; }
		if (Ui.inside(mx, my, svX() + SV + 20, svY(), 14, SV)) { drag = 4; pickAlpha(my); return true; }
		int ry = svY() + SV + 8 + 24;
		if (pickSwatch(mx, my, recent, rightX(), ry + 10) || pickSwatch(mx, my, itemColors, rightX(), ry + 50)) return true;
		if (symVisible() && Ui.inside(mx, my, rightX(), symY(), RIGHT, 24)) { sym = !sym; return true; }
		// Fußleiste
		int fx = px0() + 8, fy = py0() + ph() - FOOT + 2;
		if (Ui.inside(mx, my, fx, fy, 66, 20)) { if (!undo.isEmpty()) { redo.push(px.clone()); px = undo.pop(); } return true; }
		if (Ui.inside(mx, my, fx + 70, fy, 66, 20)) { if (!redo.isEmpty()) { undo.push(px.clone()); px = redo.pop(); } return true; }
		if (Ui.inside(mx, my, fx + 140, fy, 66, 20)) { if (orig != null) { pushUndo(); px = orig.clone(); } return true; }
		if (Ui.inside(mx, my, px0() + pw() - 138, fy, 130, 20)) { save(); return true; }
		// Zoom-Knöpfe
		int iy = areaY() + areaH() + 5, zbx = areaX() + areaW() - 100;
		if (px != null) {
			if (Ui.inside(mx, my, zbx, iy - 4, 18, 15)) { zoomAt(areaX() + areaW() / 2.0, canTop() + canH() / 2.0, nextZoom(zoom, false)); return true; }
			if (Ui.inside(mx, my, zbx + 20, iy - 4, 18, 15)) { zoomAt(areaX() + areaW() / 2.0, canTop() + canH() / 2.0, nextZoom(zoom, true)); return true; }
			if (Ui.inside(mx, my, zbx + 40, iy - 4, 18, 15)) { fitView(); return true; }
			if (Ui.inside(mx, my, zbx + 60, iy - 4, 22, 15)) { zoomAt(areaX() + areaW() / 2.0, canTop() + canH() / 2.0, 1f); return true; }
		}
		// Verschieben
		if (px != null && inArea(mx, my) && (e.button() == 2 || tool == PAN || space)) {
			drag = 6; panMX = mx; panMY = my; panOX = offX; panOY = offY;
			return true;
		}
		// Text anfassen: direkt auf dem Text = ziehen, daneben = Text dorthin holen
		if (tool == TEXT && e.button() == 0 && px != null && inArea(mx, my)) {
			if (text.isBlank()) { this.setFocused(textBox); return true; }
			placeText();
			textPlaced = true;
			int cx = cellAtX(mx), cy = cellAtY(my);
			if (cx < textX || cy < textY || cx >= textX + textW() || cy >= textY + textH()) { textX = cx - textW() / 2; textY = cy - textH() / 2; }
			grabX = cx - textX; grabY = cy - textY;
			drag = 7;
			return true;
		}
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
			case 6 -> { offX = panOX + (float) (mx - panMX); offY = panOY + (float) (my - panMY); return true; }
			case 7 -> {
				textX = Math.max(-textW() + 1, Math.min(iw - 1, cellAtX(mx) - grabX));
				textY = Math.max(-textH() + 1, Math.min(ih - 1, cellAtY(my) - grabY));
				return true;
			}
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
	public boolean mouseScrolled(double mx, double my, double sx, double sy) {
		if (px != null && inArea(mx, my) && sy != 0) { zoomAt(mx, my, nextZoom(zoom, sy > 0)); return true; }
		return super.mouseScrolled(mx, my, sx, sy);
	}

	@Override
	public boolean keyReleased(KeyEvent event) {
		if (event.key() == org.lwjgl.glfw.GLFW.GLFW_KEY_SPACE) space = false;
		return super.keyReleased(event);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (textBox != null && textBox.visible && textBox.isFocused()
				&& (event.key() == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER || event.key() == org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER)) {
			stampText();
			return true;
		}
		boolean typing = (hex != null && hex.isFocused()) || (textBox != null && textBox.isFocused());
		if (!typing && event.key() == org.lwjgl.glfw.GLFW.GLFW_KEY_SPACE) { space = true; return true; }
		if (!typing && (event.modifiers() & org.lwjgl.glfw.GLFW.GLFW_MOD_CONTROL) != 0 && event.key() == org.lwjgl.glfw.GLFW.GLFW_KEY_Z) {
			if (!undo.isEmpty()) { redo.push(px.clone()); px = undo.pop(); }
			return true;
		}
		return super.keyPressed(event);
	}
}
