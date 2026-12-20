package de.paras.styles.core;

import java.util.Random;

/** Motive für den Fenster-Hintergrund (Pixel-Look, selbst gemalt). Ergebnis: ARGB, W x H. */
public final class Motifs {
	public static final String[] NAMES = {"Keins", "Sonnenuntergang", "Dunkler Wald", "Schnee", "Sternennacht", "Ozean", "Kirschblüte"};
	public static final int W = 192, H = 108;

	private Motifs() {}

	public static int[] render(int id) {
		int[] p = new int[W * H];
		switch (id) {
			case 1 -> sunset(p);
			case 2 -> forest(p);
			case 3 -> snow(p);
			case 4 -> night(p);
			case 5 -> ocean(p);
			case 6 -> cherry(p);
			default -> { return null; }
		}
		return p;
	}

	// ---------------------------------------------------------------- Motive
	private static void sunset(int[] p) {
		grad(p, 0x2B1055, 0xE8673C, 0, 70);
		grad(p, 0xE8673C, 0xFFB35C, 70, 80);
		disc(p, 96, 74, 18, 0xFFE08A, 0.9);
		disc(p, 96, 74, 26, 0xFFC070, 0.25);
		Random r = new Random(1);
		for (int i = 0; i < 40; i++) { int x = r.nextInt(W), y = r.nextInt(40); set(p, x, y, blend(get(p, x, y), 0xFFFFFF, 0.5)); }
		ridge(p, 2, 62, 10, 0.05, 0x5A2350);
		ridge(p, 3, 74, 9, 0.08, 0x3A1640);
		ridge(p, 4, 86, 7, 0.11, 0x200B26);
		fillBelow(p, 98, 0x14061A);
	}

	private static void forest(int[] p) {
		grad(p, 0x0E2A2A, 0x2E5A44, 0, H);
		disc(p, 150, 22, 9, 0xE6F2D8, 0.9);
		Random r = new Random(2);
		int[][] rows = {{50, 0x1F4334, 14}, {66, 0x173426, 11}, {82, 0x0F2419, 9}, {100, 0x08150E, 7}};
		for (int[] row : rows) {
			for (int x = -10; x < W + 10; x += row[2] + r.nextInt(row[2])) pine(p, x, row[0], 14 + r.nextInt(16) + (row[0] - 40) / 3, row[1], -1);
			fillBelow2(p, row[0], row[1]);
			fog(p, row[0] - 6, 10, 0x9FC4B0, 0.12);
		}
	}

	private static void snow(int[] p) {
		grad(p, 0x7FA8D8, 0xDCEBFA, 0, 70);
		ridge(p, 5, 58, 12, 0.06, 0xB9CCE4);
		ridge(p, 6, 72, 8, 0.09, 0xE8F0FA);
		Random r = new Random(3);
		for (int x = -6; x < W + 6; x += 9 + r.nextInt(10)) pine(p, x, 84 + r.nextInt(6), 16 + r.nextInt(12), 0x24483C, 0xF4F8FF);
		ridge(p, 7, 90, 4, 0.1, 0xF7FAFF);
		fillBelow(p, 92, 0xF7FAFF);
		for (int i = 0; i < 120; i++) { int x = r.nextInt(W), y = r.nextInt(H); set(p, x, y, 0xFFFFFF); }
	}

	private static void night(int[] p) {
		grad(p, 0x050816, 0x1B2550, 0, H);
		Random r = new Random(4);
		for (int i = 0; i < 160; i++) {
			int x = r.nextInt(W), y = r.nextInt(80);
			set(p, x, y, blend(get(p, x, y), 0xFFFFFF, 0.3 + r.nextDouble() * 0.7));
		}
		// Milchstraße
		for (int i = 0; i < 900; i++) {
			double t = r.nextDouble();
			int x = (int) (t * W), y = (int) (70 - t * 55 + r.nextGaussian() * 6);
			if (y >= 0 && y < H) set(p, x, y, blend(get(p, x, y), 0xB8C4FF, 0.15));
		}
		disc(p, 40, 24, 8, 0xF4F1DC, 1.0);
		disc(p, 43, 22, 7, 0x0B1230, 1.0); // Sichel
		ridge(p, 8, 88, 6, 0.07, 0x0B0F24);
		fillBelow(p, 96, 0x070A18);
	}

	private static void ocean(int[] p) {
		grad(p, 0x0A3D62, 0x041B33, 0, H);
		Random r = new Random(5);
		for (int i = 0; i < 6; i++) { // Lichtstrahlen
			int x0 = 20 + i * 30 + r.nextInt(10);
			for (int y = 0; y < H; y++) for (int dx = 0; dx < 6; dx++) {
				int x = x0 + dx + y / 4;
				if (x >= 0 && x < W) set(p, x, y, blend(get(p, x, y), 0x7FD3F5, 0.05 * (1 - y / (double) H)));
			}
		}
		for (int y = 0; y < 6; y++) for (int x = 0; x < W; x++) if ((x + y * 3) % 11 < 4) set(p, x, y, blend(get(p, x, y), 0xBFF0FF, 0.25));
		for (int i = 0; i < 40; i++) { int x = r.nextInt(W), y = 20 + r.nextInt(80); set(p, x, y, blend(get(p, x, y), 0xCFF6FF, 0.5)); }
		ridge(p, 9, 94, 6, 0.12, 0xC9B27C); // Sandboden
		fillBelow(p, 100, 0xB59D69);
		for (int x = 8; x < W; x += 23) for (int y = 0; y < 18 + (x % 7); y++) set(p, x + (int) (Math.sin(y * 0.5 + x) * 1.5), 95 - y, 0x1E7A4E);
	}

	private static void cherry(int[] p) {
		grad(p, 0xF7C6D9, 0xFCE7EE, 0, 80);
		ridge(p, 10, 70, 8, 0.06, 0xE8B4C8);
		ridge(p, 11, 84, 5, 0.09, 0x8FB37A);
		fillBelow(p, 90, 0x7DA36B);
		Random r = new Random(6);
		for (int t = 0; t < 4; t++) {
			int cx = 20 + t * 50 + r.nextInt(14), base = 92;
			for (int y = base; y > base - 26; y--) { set(p, cx, y, 0x5A3A2E); set(p, cx + 1, y, 0x5A3A2E); }
			for (int i = 0; i < 260; i++) {
				double a = r.nextDouble() * Math.PI * 2, d = Math.sqrt(r.nextDouble()) * 16;
				int x = cx + (int) (Math.cos(a) * d * 1.3), y = base - 32 + (int) (Math.sin(a) * d * 0.8);
				set(p, x, y, r.nextBoolean() ? 0xF49AC1 : 0xFBC4DA);
			}
		}
		for (int i = 0; i < 60; i++) set(p, r.nextInt(W), r.nextInt(H), 0xF49AC1);
	}

	// ---------------------------------------------------------------- Pinsel
	private static void grad(int[] p, int top, int bot, int y0, int y1) {
		for (int y = Math.max(0, y0); y < Math.min(H, y1); y++) {
			int c = blend(top, bot, (y - y0) / (double) Math.max(1, y1 - y0 - 1));
			for (int x = 0; x < W; x++) p[y * W + x] = 0xFF000000 | c;
		}
		if (y1 < H) for (int y = y1; y < H; y++) for (int x = 0; x < W; x++) p[y * W + x] = 0xFF000000 | bot;
	}

	private static void ridge(int[] p, long seed, int base, int amp, double freq, int col) {
		Random r = new Random(seed);
		double ph1 = r.nextDouble() * 10, ph2 = r.nextDouble() * 10;
		for (int x = 0; x < W; x++) {
			int top = base - (int) (amp * (0.6 * Math.sin(x * freq + ph1) + 0.4 * Math.sin(x * freq * 2.3 + ph2)));
			for (int y = Math.max(0, top); y < H; y++) set(p, x, y, col);
		}
	}

	private static void fillBelow(int[] p, int y0, int col) { for (int y = Math.max(0, y0); y < H; y++) for (int x = 0; x < W; x++) set(p, x, y, col); }
	private static void fillBelow2(int[] p, int y0, int col) { fillBelow(p, y0, col); }

	private static void fog(int[] p, int y0, int h, int col, double a) {
		for (int y = y0; y < y0 + h; y++) for (int x = 0; x < W; x++) {
			if (y < 0 || y >= H) continue;
			double k = a * (1 - Math.abs(y - (y0 + h / 2.0)) / (h / 2.0));
			set(p, x, y, blend(get(p, x, y), col, Math.max(0, k)));
		}
	}

	/** Tanne: Spitze oben, Fuß bei y. snowCol >= 0 = Schnee auf den Ästen. */
	private static void pine(int[] p, int cx, int y, int h, int col, int snowCol) {
		for (int i = 0; i < h; i++) {
			int yy = y - i;
			double t = i / (double) h;
			int half = (int) Math.round((1 - t) * h * 0.28 * (1 + 0.35 * ((i / 3) % 2 == 0 ? 1 : 0)));
			for (int dx = -half; dx <= half; dx++) set(p, cx + dx, yy, col);
			if (snowCol >= 0 && (i / 3) % 2 == 0 && half > 0) { set(p, cx - half, yy, snowCol); set(p, cx + half, yy, snowCol); }
		}
		for (int i = 0; i < 3; i++) set(p, cx, y + i, 0x3B2A1E);
	}

	private static void disc(int[] p, int cx, int cy, int r, int col, double a) {
		for (int y = cy - r; y <= cy + r; y++) for (int x = cx - r; x <= cx + r; x++) {
			if ((x - cx) * (x - cx) + (y - cy) * (y - cy) <= r * r) set(p, x, y, blend(get(p, x, y), col, a));
		}
	}

	private static int get(int[] p, int x, int y) { return x < 0 || y < 0 || x >= W || y >= H ? 0 : p[y * W + x] & 0xFFFFFF; }
	private static void set(int[] p, int x, int y, int c) { if (x >= 0 && y >= 0 && x < W && y < H) p[y * W + x] = 0xFF000000 | (c & 0xFFFFFF); }

	private static int blend(int a, int b, double t) {
		t = Math.max(0, Math.min(1, t));
		int r = (int) (((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
		int g = (int) (((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
		int bl = (int) ((a & 255) * (1 - t) + (b & 255) * t);
		return (r << 16) | (g << 8) | bl;
	}
}
