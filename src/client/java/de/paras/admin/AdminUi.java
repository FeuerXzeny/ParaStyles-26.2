package de.paras.admin;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Farben und kleine Zeichen-Helfer. */
final class AdminUi {
	private AdminUi() {}

	static final int ACCENT = 0xFFA78BFA, TEXT = 0xFFF1F5F9, MUTED = 0xFF94A3B8, DIM = 0xFF64748B;
	static final int GREEN = 0xFF4ADE80, RED = 0xFFF87171, GOLD = 0xFFF5C02E;
	static final int BG = 0xF00B0F1A, CARD = 0xFF121826, CARD_HOVER = 0xFF1A2233, LINE = 0x30FFFFFF;

	static int alpha(int rgb, int a) { return (Math.max(0, Math.min(255, a)) << 24) | (rgb & 0xFFFFFF); }

	static boolean inside(double mx, double my, int x, int y, int w, int h) {
		return mx >= x && mx < x + w && my >= y && my < y + h;
	}

	static void round(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
		g.fill(x + 1, y, x + w - 1, y + h, color);
		g.fill(x, y + 1, x + w, y + h - 1, color);
	}

	static void framed(GuiGraphicsExtractor g, int x, int y, int w, int h, int fill, int border) {
		round(g, x, y, w, h, border);
		round(g, x + 1, y + 1, w - 2, h - 2, fill);
	}

	static void text(GuiGraphicsExtractor g, Font f, String s, int x, int y, int color) { g.text(f, s, x, y, color, true); }

	static void center(GuiGraphicsExtractor g, Font f, String s, int cx, int y, int color) { g.text(f, s, cx - f.width(s) / 2, y, color, true); }

	static void right(GuiGraphicsExtractor g, Font f, String s, int rx, int y, int color) { g.text(f, s, rx - f.width(s), y, color, true); }

	/** Text kuerzen, damit er in die Breite passt. */
	static String fit(Font f, String s, int w) {
		if (f.width(s) <= w) return s;
		while (s.length() > 1 && f.width(s + "…") > w) s = s.substring(0, s.length() - 1);
		return s + "…";
	}

	/** Knopf mit Text; gibt zurueck, ob die Maus drauf ist. */
	static boolean button(GuiGraphicsExtractor g, Font f, String label, int x, int y, int w, int h, int mx, int my, int fill, int textColor) {
		boolean hov = inside(mx, my, x, y, w, h);
		round(g, x, y, w, h, hov ? brighten(fill) : fill);
		center(g, f, label, x + w / 2, y + (h - 8) / 2, textColor);
		return hov;
	}

	private static int brighten(int c) {
		int a = c >>> 24, r = Math.min(255, ((c >> 16) & 255) + 28), gg = Math.min(255, ((c >> 8) & 255) + 28), b = Math.min(255, (c & 255) + 28);
		return (a << 24) | (r << 16) | (gg << 8) | b;
	}
}
