package de.paras.styles.ui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Kleine Zeichen-Helfer, damit der Rest des Codes lesbar bleibt. */
public final class Ui {
	private Ui() {}

	/** Senkrechter Farbverlauf (in schmalen Streifen gezeichnet). */
	public static void gradient(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int top, int bottom) {
		int h = Math.max(1, y2 - y1);
		int step = 4;
		for (int y = 0; y < h; y += step) {
			float f = (y + step / 2f) / h;
			int a = (int) (((top >>> 24) & 255) * (1 - f) + ((bottom >>> 24) & 255) * f);
			int r = (int) (((top >> 16) & 255) * (1 - f) + ((bottom >> 16) & 255) * f);
			int gg = (int) (((top >> 8) & 255) * (1 - f) + ((bottom >> 8) & 255) * f);
			int b = (int) ((top & 255) * (1 - f) + (bottom & 255) * f);
			g.fill(x1, y1 + y, x2, Math.min(y2, y1 + y + step), (a << 24) | (r << 16) | (gg << 8) | b);
		}
	}

	public static boolean inside(double mx, double my, int x, int y, int w, int h) {
		return mx >= x && mx < x + w && my >= y && my < y + h;
	}

	public static int argb(int rgb, int alpha) {
		return (Math.max(0, Math.min(255, alpha)) << 24) | (rgb & 0xFFFFFF);
	}

	/** Rechteck mit abgeschnittenen Ecken (wirkt abgerundet). */
	public static void round(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
		g.fill(x + 1, y, x + w - 1, y + h, color);
		g.fill(x, y + 1, x + w, y + h - 1, color);
	}

	/** Gefuelltes Rechteck mit 1px-Rand. */
	public static void framed(GuiGraphicsExtractor g, int x, int y, int w, int h, int fill, int border) {
		round(g, x, y, w, h, border);
		round(g, x + 1, y + 1, w - 2, h - 2, fill);
	}

	public static void text(GuiGraphicsExtractor g, Font f, String s, int x, int y, int color) {
		g.text(f, s, x, y, color, true);
	}

	public static void center(GuiGraphicsExtractor g, Font f, String s, int cx, int y, int color) {
		g.text(f, s, cx - f.width(s) / 2, y, color, true);
	}

	public static void right(GuiGraphicsExtractor g, Font f, String s, int rx, int y, int color) {
		g.text(f, s, rx - f.width(s), y, color, true);
	}

	/** Winziges Schloss (5x6 px), sitzt oben links in der Ecke bei x,y. */
	public static void lock(GuiGraphicsExtractor g, int x, int y) {
		g.fill(x + 1, y, x + 4, y + 1, 0xFFE5E7EB);
		g.fill(x + 1, y + 1, x + 2, y + 3, 0xFFE5E7EB);
		g.fill(x + 3, y + 1, x + 4, y + 3, 0xFFE5E7EB);
		g.fill(x, y + 3, x + 5, y + 6, 0xFFFFC83D);
		g.fill(x + 2, y + 4, x + 3, y + 5, 0xFF7A5200);
	}

	/** Text mit dunklem Rand rundherum (gut lesbar auf hellem Hintergrund). */
	public static void outlined(GuiGraphicsExtractor g, Font f, String s, int x, int y, int color) {
		int dark = (color & 0xFF000000) | 0x101010;
		for (int dx = -1; dx <= 1; dx++)
			for (int dy = -1; dy <= 1; dy++)
				if (dx != 0 || dy != 0) g.text(f, s, x + dx, y + dy, dark, false);
		g.text(f, s, x, y, color, false);
	}
}
