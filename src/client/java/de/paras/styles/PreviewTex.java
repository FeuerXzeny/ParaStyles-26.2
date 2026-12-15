package de.paras.styles;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Macht aus Vorschau-Pixeln eine echte Textur (schnell zu zeichnen).
 * Klappt das nicht, gibt get() null zurück und die Oberfläche zeichnet die Pixel selbst.
 */
public final class PreviewTex {
	private PreviewTex() {}

	private static final Map<String, Identifier> IDS = new HashMap<>();
	private static boolean failed;
	private static int counter;
	private static Constructor<?> ctor;
	private static boolean ctorSupplier;
	private static Method register, release;

	public static boolean failed() { return failed; }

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
			return id;
		} catch (Throwable t) {
			failed = true;
			System.err.println("[Paras Styles] Vorschau-Texturen nicht möglich, zeichne Pixel direkt: " + t);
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
