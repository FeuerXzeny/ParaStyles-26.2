package de.paras.styles.core;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/** Hotbar: neue Einzelbilder (gui/sprites/hud/...) oder altes widgets.png (Packs für 1.8 bis 1.20.1). */
public final class Hud {
	public static final String SPR = PackScanner.MC + "textures/gui/sprites/hud/";
	public static final String WIDGETS = PackScanner.MC + "textures/gui/widgets.png";

	private Hud() {}

	/** Aus einem alten widgets.png die neuen Hotbar-Bilder schneiden. Koordinaten gelten für 256x256, werden skaliert. */
	public static Map<String, byte[]> fromWidgets(byte[] png) throws IOException {
		BufferedImage w = ImageIO.read(new ByteArrayInputStream(png));
		Map<String, byte[]> out = new LinkedHashMap<>();
		if (w == null) return out;
		double k = w.getWidth() / 256.0;
		out.put(SPR + "hotbar.png", crop(w, 0, 0, 182, 22, k));
		out.put(SPR + "hotbar_selection.png", crop(w, 0, 22, 24, 24, k));
		out.put(SPR + "hotbar_offhand_left.png", crop(w, 24, 22, 29, 24, k));
		out.put(SPR + "hotbar_offhand_right.png", crop(w, 53, 22, 29, 24, k));
		return out;
	}

	private static byte[] crop(BufferedImage src, int x, int y, int w, int h, double k) throws IOException {
		int sx = (int) Math.round(x * k), sy = (int) Math.round(y * k);
		int sw = Math.max(1, Math.min((int) Math.round(w * k), src.getWidth() - sx));
		int sh = Math.max(1, Math.min((int) Math.round(h * k), src.getHeight() - sy));
		BufferedImage o = new BufferedImage(sw, sh, BufferedImage.TYPE_INT_ARGB);
		o.getGraphics().drawImage(src.getSubimage(sx, sy, sw, sh), 0, 0, null);
		ByteArrayOutputStream bo = new ByteArrayOutputStream();
		ImageIO.write(o, "png", bo);
		return bo.toByteArray();
	}

	/** Vorschau: die ersten 4,5 Plätze der Hotbar groß, erster Platz ausgewählt. */
	public static int[] preview(String preview, Preview3D.Tex tex, int size) {
		BufferedImage bar, sel;
		if (preview.endsWith("widgets.png")) {
			BufferedImage w = tex.get(preview);
			if (w == null) return new int[size * size];
			double k = w.getWidth() / 256.0;
			bar = w.getSubimage(0, 0, (int) Math.round(182 * k), (int) Math.round(22 * k));
			sel = w.getSubimage(0, (int) Math.round(22 * k), (int) Math.round(24 * k), (int) Math.round(24 * k));
		} else {
			bar = tex.get(SPR + "hotbar.png");
			sel = tex.get(SPR + "hotbar_selection.png");
			if (bar == null) bar = tex.get(preview);
			if (bar == null) return new int[size * size];
		}
		double k = bar.getWidth() / 182.0;     // Pack-Auflösung
		double vis = 91;                       // sichtbare Breite in Vanilla-Pixeln
		double s = size / vis;                 // Vanilla-Pixel -> Vorschau-Pixel
		int[] out = new int[size * size];
		int top = (int) Math.round((size - 24 * s) / 2 + s);
		for (int py = 0; py < size; py++) for (int px = 0; px < size; px++) {
			double vx = px / s, vy = (py - top) / s;
			int c = 0;
			if (vy >= 0 && vy < 22 && vx < 182) c = sample(bar, vx * k, vy * k);
			if (sel != null) { // Auswahl-Rahmen: 24x24 bei (-1,-1)
				double sx = vx + 1, sy = vy + 1;
				if (sx >= 0 && sy >= 0 && sx < 24 && sy < 24) {
					double ks = sel.getWidth() / 24.0;
					int o = sample(sel, sx * ks, sy * ks);
					if ((o >>> 24) > 0) c = o;
				}
			}
			out[py * size + px] = c;
		}
		return out;
	}

	/** Vorschau für Fenster (Inventar, Kiste, Amboss): der benutzte Bereich (176 x 166 von 256) passend verkleinert. */
	public static int[] gui(String preview, Preview3D.Tex tex, int size) {
		BufferedImage im = tex.get(preview);
		int[] out = new int[size * size];
		if (im == null) return out;
		double k = im.getWidth() / 256.0;
		double gw = 176, gh = preview.endsWith("generic_54.png") ? 222 : 166;
		double s = Math.min(size / gw, size / gh);
		int ox = (int) ((size - gw * s) / 2), oy = (int) ((size - gh * s) / 2);
		for (int py = 0; py < size; py++) for (int px = 0; px < size; px++) {
			double vx = (px - ox) / s, vy = (py - oy) / s;
			if (vx < 0 || vy < 0 || vx >= gw || vy >= gh) continue;
			out[py * size + px] = sample(im, vx * k, vy * k);
		}
		return out;
	}

	private static int sample(BufferedImage im, double x, double y) {
		int ix = (int) x, iy = (int) y;
		if (ix < 0 || iy < 0 || ix >= im.getWidth() || iy >= im.getHeight()) return 0;
		return im.getRGB(ix, iy);
	}
}
