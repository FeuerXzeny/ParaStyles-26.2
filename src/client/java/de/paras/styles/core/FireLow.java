package de.paras.styles.core;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

/**
 * Feuer-Höhe im Bild: verschiebt jedes Animationsbild der Feuer-Textur nach unten (oben wird durchsichtig).
 * Die Block-Modelle zeigen danach auf eine unveränderte Kopie, damit Feuer auf Blöcken normal bleibt.
 */
public final class FireLow {
	private FireLow() {}

	/** Die Modelle, die vanilla mit fire_1 zeichnet (Name -> Vorlage). */
	public static final String[][] MODELS_1 = {
			{"fire_floor1", "template_fire_floor"}, {"fire_side1", "template_fire_side"},
			{"fire_side_alt1", "template_fire_side_alt"}, {"fire_up1", "template_fire_up"},
			{"fire_up_alt1", "template_fire_up_alt"}};

	/** @param height 0.1 .. 1.0 (1.0 = normal) */
	public static byte[] lower(byte[] png, float height) throws IOException {
		BufferedImage img = ImageIO.read(new ByteArrayInputStream(png));
		if (img == null) throw new IOException("Feuer-Textur nicht lesbar");
		int w = img.getWidth(), h = img.getHeight();
		int frame = Math.min(w, h); // Animation: Bilder untereinander, je w x w
		int shift = Math.round((1f - Math.max(0.1f, Math.min(1f, height))) * frame);
		BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		for (int f = 0; f * frame < h; f++) {
			int top = f * frame;
			for (int y = 0; y < frame - shift; y++) {
				if (top + y >= h || top + y + shift >= h) continue;
				for (int x = 0; x < w; x++) out.setRGB(x, top + y + shift, img.getRGB(x, top + y));
			}
		}
		ByteArrayOutputStream bos = new ByteArrayOutputStream();
		ImageIO.write(out, "png", bos);
		return bos.toByteArray();
	}

	public static String model(String template) {
		return "{\"parent\":\"minecraft:block/" + template + "\",\"textures\":{\"particle\":\"minecraft:block/paras_fire_1\",\"fire\":\"minecraft:block/paras_fire_1\"}}";
	}
}
