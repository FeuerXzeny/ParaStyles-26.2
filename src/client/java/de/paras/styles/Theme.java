package de.paras.styles;

/** Farben von Paras Styles. */
public final class Theme {
	private Theme() {}

	public static final int TEXT = 0xFFF1F5F9, MUTED = 0xFF94A3B8, GREEN = 0xFF4ADE80, RED = 0xFFF87171, GOLD = 0xFFF5C02E;

	public static final String[] ACCENT_NAMES = {"Cyan", "Lila", "Pink", "Grün", "Gold", "Orange", "Rot", "Weiß", "Türkis", "Indigo"};
	public static final int[] ACCENTS = {0x38BDF8, 0xA78BFA, 0xF472B6, 0x4ADE80, 0xF5C02E, 0xFB923C, 0xF87171, 0xE5E7EB, 0x2DD4BF, 0x818CF8};

	public static final String[] BG_NAMES = {"Glas", "Dunkel", "Mitternacht", "Sonnenuntergang", "Wald", "Ozean"};
	private static final int[] TOP = {0, 0xFF07090F, 0xFF0B1020, 0xFF2A0F2E, 0xFF0A1F14, 0xFF061C2B};
	private static final int[] BOT = {0, 0xFF101419, 0xFF1B1F3B, 0xFF7A2E1E, 0xFF133524, 0xFF0E4A6B};

	public static final String[] PARTICLE_NAMES = {"Regen", "Punkte", "Sterne", "Schnee"};
	public static final String[] TILE_NAMES = {"Klein", "Mittel", "Groß"};

	public static int accent() {
		StyleConfig c = StyleConfig.get();
		if (c.rainbow) return 0xFF000000 | hsv((System.currentTimeMillis() % 12000L) / 12000f);
		return 0xFF000000 | ACCENTS[Math.floorMod(c.accent, ACCENTS.length)];
	}

	public static int accentA(int a) { return (Math.max(0, Math.min(255, a)) << 24) | (accent() & 0xFFFFFF); }

	public static boolean glass() { return StyleConfig.get().bgStyle == 0; }
	public static int top() { return TOP[Math.floorMod(StyleConfig.get().bgStyle, TOP.length)]; }
	public static int bottom() { return BOT[Math.floorMod(StyleConfig.get().bgStyle, BOT.length)]; }

	public static int hsv(float h) {
		float s = 0.65f, v = 1f;
		int i = (int) (h * 6) % 6;
		float f = h * 6 - (int) (h * 6), p = v * (1 - s), q = v * (1 - f * s), t = v * (1 - (1 - f) * s);
		float r, g, b;
		switch (i) {
			case 0 -> { r = v; g = t; b = p; }
			case 1 -> { r = q; g = v; b = p; }
			case 2 -> { r = p; g = v; b = t; }
			case 3 -> { r = p; g = q; b = v; }
			case 4 -> { r = t; g = p; b = v; }
			default -> { r = v; g = p; b = q; }
		}
		return ((int) (r * 255) << 16) | ((int) (g * 255) << 8) | (int) (b * 255);
	}
}
