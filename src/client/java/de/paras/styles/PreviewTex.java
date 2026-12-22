package de.paras.styles;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Macht aus Vorschau-Pixeln eine echte Textur (schnell zu zeichnen).
 * Klappt das nicht, gibt get() null zurück und die Oberfläche zeichnet die Pixel selbst.
 */
public final class PreviewTex {
	private PreviewTex() {}

	/** Zuletzt benutzte zuletzt; über MAX werden die ältesten freigegeben. */
	private static final LinkedHashMap<String, Identifier> IDS = new LinkedHashMap<>(64, 0.75f, true);
	private static final int MAX = 400;
	private static boolean failed;
	private static int errors;
	private static int counter;
	private static Constructor<?> ctor;
	private static boolean ctorSupplier;
	private static Method register, release, upload;

	/** Live-Texturen (Painter): key -> {Identifier, Textur, NativeImage, w, h}. */
	private static final Map<String, Object[]> LIVE = new HashMap<>();

	/** Textur, die sich ändern darf (z. B. die Malfläche). Bei gleicher Größe wird nur neu hochgeladen. */
	public static Identifier live(String key, int[] px, int w) {
		if (failed) return null;
		try {
			if (ctor == null) setup();
			int h = px.length / w;
			Object[] e = LIVE.get(key);
			if (e != null && upload != null && (int) e[3] == w && (int) e[4] == h) {
				NativeImage img = (NativeImage) e[2];
				for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) img.setPixel(x, y, px[y * w + x]);
				upload.invoke(e[1]);
				return (Identifier) e[0];
			}
			if (e != null && release != null) {
				try { release.invoke(Minecraft.getInstance().getTextureManager(), e[0]); } catch (Throwable ignored) {}
			}
			NativeImage img = new NativeImage(w, h, false);
			for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) img.setPixel(x, y, px[y * w + x]);
			Object tex = ctorSupplier ? ctor.newInstance((Supplier<String>) () -> "parasstyles_live", img) : ctor.newInstance(img);
			Identifier id = Identifier.fromNamespaceAndPath("parasstyles", "live/" + (counter++));
			register.invoke(Minecraft.getInstance().getTextureManager(), id, tex);
			LIVE.put(key, new Object[]{id, tex, img, w, h});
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
			if (ctor == null) setup();
			int h = px.length / size; // Animationen: mehrere Bilder untereinander
			NativeImage img = new NativeImage(size, h, false);
			for (int y = 0; y < h; y++) for (int x = 0; x < size; x++) img.setPixel(x, y, px[y * size + x]);
			Object tex = ctorSupplier ? ctor.newInstance((Supplier<String>) () -> "parasstyles_preview", img) : ctor.newInstance(img);
			id = Identifier.fromNamespaceAndPath("parasstyles", "preview/" + (counter++));
			register.invoke(Minecraft.getInstance().getTextureManager(), id, tex);
			IDS.put(key, id);
			errors = 0;
			if (IDS.size() > MAX) {
				var it = IDS.entrySet().iterator();
				Identifier old = it.next().getValue();
				it.remove();
				if (release != null) try { release.invoke(Minecraft.getInstance().getTextureManager(), old); } catch (Throwable ignored) {}
			}
			return id;
		} catch (Throwable t) {
			// Ein einzelner Fehler schaltet die schnellen Texturen nicht mehr für immer ab
			failed = register == null || ++errors >= 5;
			System.err.println("[Para Styles] Vorschau-Texturen nicht möglich, zeichne Pixel direkt: " + t);
			return null;
		}
	}

	private static void setup() throws Exception {
		Class<?> dyn = Class.forName("net.minecraft.client.renderer.texture.DynamicTexture");
		for (Constructor<?> c : dyn.getConstructors()) {
			Class<?>[] p = c.getParameterTypes();
			if (p.length == 2 && p[0] == Supplier.class && p[1] == NativeImage.class) { ctor = c; ctorSupplier = true; break; }
			if (p.length == 1 && p[0] == NativeImage.class) { ctor = c; ctorSupplier = false; }
		}
		if (ctor == null) throw new IllegalStateException("DynamicTexture-Konstruktor fehlt");
		for (Method m : dyn.getMethods()) if (m.getName().equals("upload") && m.getParameterCount() == 0) upload = m;
		Object tm = Minecraft.getInstance().getTextureManager();
		for (Method m : tm.getClass().getMethods()) {
			Class<?>[] p = m.getParameterTypes();
			if (m.getName().equals("register") && p.length == 2 && p[0] == Identifier.class && p[1].isAssignableFrom(dyn)) register = m;
			if (m.getName().equals("release") && p.length == 1 && p[0] == Identifier.class) release = m;
		}
		if (register == null) throw new IllegalStateException("TextureManager.register fehlt");
	}

	/** Alle Vorschau-Texturen freigeben (nach neuem Scan). */
	public static void clear() {
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> {
			Map<String, Identifier> old = new HashMap<>(IDS);
			IDS.clear();
			if (release == null) return;
			for (Identifier id : old.values()) {
				try { release.invoke(mc.getTextureManager(), id); } catch (Throwable ignored) {}
			}
		});
	}
}
