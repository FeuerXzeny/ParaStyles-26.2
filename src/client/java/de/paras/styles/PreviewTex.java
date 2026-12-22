package de.paras.styles;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Macht aus Vorschau-Pixeln eine echte Textur (schnell zu zeichnen).
 * Klappt das nicht, gibt get() null zurück und die Oberfläche zeichnet die Pixel selbst.
 *
 * Wichtig: Minecraft-Klassen hier direkt benutzen, nie über ihren Namen suchen (Reflection) -
 * im fertigen Spiel 1.21.11 heißen sie anders, dann würde immer der langsame Weg benutzt.
 */
public final class PreviewTex {
	private PreviewTex() {}

	/** Zuletzt benutzte zuletzt; über MAX werden die ältesten freigegeben. */
	private static final LinkedHashMap<String, Identifier> IDS = new LinkedHashMap<>(64, 0.75f, true);
	private static final int MAX = 400;
	private static boolean failed;
	private static int errors;
	private static int counter;

	private record Live(Identifier id, DynamicTexture tex, NativeImage img, int w, int h) {}

	/** Live-Texturen (Painter). */
	private static final Map<String, Live> LIVE = new HashMap<>();

	private static void fill(NativeImage img, int[] px, int w, int h) {
		for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) img.setPixel(x, y, px[y * w + x]);
	}

	/** Textur, die sich ändern darf (z. B. die Malfläche). Bei gleicher Größe wird nur neu hochgeladen. */
	public static Identifier live(String key, int[] px, int w) {
		if (failed) return null;
		try {
			int h = px.length / w;
			Live e = LIVE.get(key);
			if (e != null && e.w() == w && e.h() == h) {
				fill(e.img(), px, w, h);
				e.tex().upload();
				return e.id();
			}
			if (e != null) Minecraft.getInstance().getTextureManager().release(e.id());
			NativeImage img = new NativeImage(w, h, false);
			fill(img, px, w, h);
			DynamicTexture tex = new DynamicTexture(() -> "parasstyles_live", img);
			Identifier id = Identifier.fromNamespaceAndPath("parasstyles", "live/" + (counter++));
			Minecraft.getInstance().getTextureManager().register(id, tex);
			LIVE.put(key, new Live(id, tex, img, w, h));
			return id;
		} catch (Throwable t) {
			failed = true;
			System.err.println("[Para Styles] Live-Textur nicht möglich, zeichne Pixel direkt: " + t);
			return null;
		}
	}

	public static boolean failed() { return failed; }

	/** Schon hochgeladene Textur oder null. */
	public static Identifier peek(String key) { return failed ? null : IDS.get(key); }

	/** Textur für diese Vorschau (auf dem Spiel-Thread aufrufen). */
	public static Identifier get(String key, int[] px, int size) {
		if (failed) return null;
		Identifier id = IDS.get(key);
		if (id != null) return id;
		try {
			int h = px.length / size; // Animationen: mehrere Bilder untereinander
			NativeImage img = new NativeImage(size, h, false);
			fill(img, px, size, h);
			id = Identifier.fromNamespaceAndPath("parasstyles", "preview/" + (counter++));
			Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(() -> "parasstyles_preview", img));
			IDS.put(key, id);
			errors = 0;
			if (IDS.size() > MAX) {
				var it = IDS.entrySet().iterator();
				Identifier old = it.next().getValue();
				it.remove();
				Minecraft.getInstance().getTextureManager().release(old);
			}
			return id;
		} catch (Throwable t) {
			// Ein einzelner Fehler schaltet die schnellen Texturen nicht für immer ab
			failed = ++errors >= 5;
			System.err.println("[Para Styles] Vorschau-Texturen nicht möglich, zeichne Pixel direkt: " + t);
			return null;
		}
	}

	/** Alle Vorschau-Texturen freigeben (nach neuem Scan). */
	public static void clear() {
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> {
			List<Identifier> old = new ArrayList<>(IDS.values());
			IDS.clear();
			for (Identifier id : old) mc.getTextureManager().release(id);
		});
	}
}
