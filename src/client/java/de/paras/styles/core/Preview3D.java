package de.paras.styles.core;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Rendert die Vorschau-Bilder selbst (ohne Minecraft-Renderer): Crystals als drei gedrehte
 * Würfel wie im Spiel, Blöcke als 3D-Würfel, Anchor geladen (mit Glowstone), Items als Sprite.
 * Ergebnis: ARGB-Pixel size*size.
 */
public final class Preview3D {
	private Preview3D() {}

	public interface Tex { BufferedImage get(String path); }

	/** Bild aus PNG-Bytes; bei Animationen (hohe Streifen) nur das erste Bild. */
	public static BufferedImage decode(byte[] png) {
		try {
			BufferedImage img = ImageIO.read(new ByteArrayInputStream(png));
			if (img == null) return null;
			if (img.getHeight() > img.getWidth() && img.getHeight() % img.getWidth() == 0)
				img = img.getSubimage(0, 0, img.getWidth(), img.getWidth());
			return img;
		} catch (Exception e) {
			return null;
		}
	}

	// ------------------------------------------------------------ Mini-3D

	private static final class Img {
		final int w, h; final int[] px;
		Img(BufferedImage b) { w = b.getWidth(); h = b.getHeight(); px = b.getRGB(0, 0, w, h, null, 0, w); }
		int at(double u, double v) {
			int x = (int) Math.floor(u), y = (int) Math.floor(v);
			if (x < 0) x = 0; if (y < 0) y = 0; if (x >= w) x = w - 1; if (y >= h) y = h - 1;
			return px[y * w + x];
		}
	}

	private record Face(double[][] p, double[][] uv, Img img, double shade) {}

	private static double[] mul(double[][] m, double[] v) {
		return new double[]{m[0][0] * v[0] + m[0][1] * v[1] + m[0][2] * v[2],
				m[1][0] * v[0] + m[1][1] * v[1] + m[1][2] * v[2],
				m[2][0] * v[0] + m[2][1] * v[1] + m[2][2] * v[2]};
	}

	private static double[][] mm(double[][] a, double[][] b) {
		double[][] r = new double[3][3];
		for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++) for (int k = 0; k < 3; k++) r[i][j] += a[i][k] * b[k][j];
		return r;
	}

	private static double[][] rotY(double a) { double c = Math.cos(a), s = Math.sin(a); return new double[][]{{c, 0, s}, {0, 1, 0}, {-s, 0, c}}; }
	private static double[][] rotX(double a) { double c = Math.cos(a), s = Math.sin(a); return new double[][]{{1, 0, 0}, {0, c, -s}, {0, s, c}}; }
	private static double[][] scale(double s) { return new double[][]{{s, 0, 0}, {0, s, 0}, {0, 0, s}}; }

	/** Drehung um eine beliebige Achse (Rodrigues). */
	private static double[][] rotAxis(double x, double y, double z, double a) {
		double l = Math.sqrt(x * x + y * y + z * z); x /= l; y /= l; z /= l;
		double c = Math.cos(a), s = Math.sin(a), t = 1 - c;
		return new double[][]{{t * x * x + c, t * x * y - s * z, t * x * z + s * y},
				{t * x * y + s * z, t * y * y + c, t * y * z - s * x},
				{t * x * z - s * y, t * y * z + s * x, t * z * z + c}};
	}

	/** Würfel -1..1 mit 6 Flächen; uvs[6] = {u0,v0,u1,v1} in Texel; Reihenfolge: oben, unten, vorne, hinten, links, rechts. */
	private static void cube(List<Face> out, double[][] m, Img[] imgs, double[][] uvs, boolean light) {
		double[][][] q = {
				{{-1, 1, -1}, {1, 1, -1}, {1, 1, 1}, {-1, 1, 1}},     // oben
				{{-1, -1, 1}, {1, -1, 1}, {1, -1, -1}, {-1, -1, -1}}, // unten
				{{-1, 1, 1}, {1, 1, 1}, {1, -1, 1}, {-1, -1, 1}},     // vorne (+z zum Betrachter)
				{{1, 1, -1}, {-1, 1, -1}, {-1, -1, -1}, {1, -1, -1}}, // hinten
				{{-1, 1, -1}, {-1, 1, 1}, {-1, -1, 1}, {-1, -1, -1}}, // links
				{{1, 1, 1}, {1, 1, -1}, {1, -1, -1}, {1, -1, 1}}      // rechts
		};
		double[] baseShade = {1.0, 0.5, 0.86, 0.86, 0.7, 0.7};
		for (int f = 0; f < 6; f++) {
			if (imgs[f] == null) continue;
			double[][] p = new double[4][];
			for (int k = 0; k < 4; k++) p[k] = mul(m, q[f][k]);
			double u0 = uvs[f][0], v0 = uvs[f][1], u1 = uvs[f][2], v1 = uvs[f][3];
			double[][] uv = {{u0, v0}, {u1, v0}, {u1, v1}, {u0, v1}};
			double sh = baseShade[f];
			if (light) {
				// Helligkeit nach tatsächlicher Ausrichtung (Licht von oben-vorne)
				double[] a = sub(p[1], p[0]), b = sub(p[3], p[0]);
				double[] n = norm(new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]});
				sh = 0.55 + 0.45 * Math.abs(n[1] * 0.75 + n[2] * 0.55 + n[0] * 0.2);
			}
			out.add(new Face(p, uv, imgs[f], sh));
		}
	}

	private static double[] sub(double[] a, double[] b) { return new double[]{a[0] - b[0], a[1] - b[1], a[2] - b[2]}; }
	private static double[] norm(double[] v) { double l = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]); return l == 0 ? v : new double[]{v[0] / l, v[1] / l, v[2] / l}; }

	/** Zeichnet alle Flächen (hinten zuerst) mit Alpha-Mischung, 2x Supersampling. */
	private static int[] raster(List<Face> faces, int size, double zoom) {
		int ss = 2, n = size * ss;
		float[] r = new float[n * n], g = new float[n * n], b = new float[n * n], a = new float[n * n];
		faces.sort((x, y) -> Double.compare(avgZ(x), avgZ(y))); // kleines z = weiter hinten
		double half = n / 2.0, sc = n / 2.0 * zoom;
		for (Face f : faces) {
			double[][] s = new double[4][2];
			for (int k = 0; k < 4; k++) { s[k][0] = half + f.p[k][0] * sc; s[k][1] = half - f.p[k][1] * sc; }
			tri(s[0], s[1], s[2], f.uv[0], f.uv[1], f.uv[2], f, n, r, g, b, a);
			tri(s[0], s[2], s[3], f.uv[0], f.uv[2], f.uv[3], f, n, r, g, b, a);
		}
		int[] out = new int[size * size];
		for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) {
			float sr = 0, sg = 0, sb = 0, sa = 0;
			for (int dy = 0; dy < ss; dy++) for (int dx = 0; dx < ss; dx++) {
				int i = (y * ss + dy) * n + x * ss + dx;
				sr += r[i]; sg += g[i]; sb += b[i]; sa += a[i];
			}
			float k = ss * ss;
			sa /= k;
			if (sa <= 0.004f) continue;
			out[y * size + x] = ((int) (sa * 255) << 24) | (clamp(sr / k / sa) << 16) | (clamp(sg / k / sa) << 8) | clamp(sb / k / sa);
		}
		return out;
	}

	private static int clamp(float v) { return Math.max(0, Math.min(255, Math.round(v * 255))); }
	private static double avgZ(Face f) { return (f.p[0][2] + f.p[1][2] + f.p[2][2] + f.p[3][2]) / 4; }

	private static void tri(double[] p0, double[] p1, double[] p2, double[] t0, double[] t1, double[] t2, Face f, int n,
							float[] R, float[] G, float[] B, float[] A) {
		int minX = (int) Math.max(0, Math.floor(Math.min(p0[0], Math.min(p1[0], p2[0]))));
		int maxX = (int) Math.min(n - 1, Math.ceil(Math.max(p0[0], Math.max(p1[0], p2[0]))));
		int minY = (int) Math.max(0, Math.floor(Math.min(p0[1], Math.min(p1[1], p2[1]))));
		int maxY = (int) Math.min(n - 1, Math.ceil(Math.max(p0[1], Math.max(p1[1], p2[1]))));
		double den = (p1[1] - p2[1]) * (p0[0] - p2[0]) + (p2[0] - p1[0]) * (p0[1] - p2[1]);
		if (Math.abs(den) < 1e-9) return;
		for (int y = minY; y <= maxY; y++) for (int x = minX; x <= maxX; x++) {
			double px = x + 0.5, py = y + 0.5;
			double w0 = ((p1[1] - p2[1]) * (px - p2[0]) + (p2[0] - p1[0]) * (py - p2[1])) / den;
			double w1 = ((p2[1] - p0[1]) * (px - p2[0]) + (p0[0] - p2[0]) * (py - p2[1])) / den;
			double w2 = 1 - w0 - w1;
			if (w0 < -1e-6 || w1 < -1e-6 || w2 < -1e-6) continue;
			double u = w0 * t0[0] + w1 * t1[0] + w2 * t2[0];
			double v = w0 * t0[1] + w1 * t1[1] + w2 * t2[1];
			int c = f.img.at(u, v);
			float ca = ((c >>> 24) & 255) / 255f;
			if (ca <= 0.01f) continue;
			float sh = (float) f.shade;
			float cr = ((c >> 16) & 255) / 255f * sh, cg = ((c >> 8) & 255) / 255f * sh, cb = (c & 255) / 255f * sh;
			int i = y * n + x;
			// "over"-Mischung mit vormultiplizierten Farben
			R[i] = cr * ca + R[i] * (1 - ca);
			G[i] = cg * ca + G[i] * (1 - ca);
			B[i] = cb * ca + B[i] * (1 - ca);
			A[i] = ca + A[i] * (1 - ca);
		}
	}

	// ------------------------------------------------------------ Arten

	/** Haupteinstieg. kind: CRYSTAL / ANCHOR / BLOCK / ITEM. */
	/** Abbau-Animation: grauer Stein-Würfel mit einer der späten Riss-Stufen drauf. */
	private static int[] destroy(String preview, Tex tex, int size) {
		String base = preview.substring(0, preview.lastIndexOf('_') + 1);
		BufferedImage crack = null;
		for (int i = 7; i >= 0 && crack == null; i--) crack = tex.get(base + i + ".png");
		if (crack == null) crack = tex.get(preview);
		if (crack == null) return new int[size * size];
		int w = crack.getWidth(), h = Math.min(crack.getHeight(), w);
		BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		java.util.Random r = new java.util.Random(7);
		for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
			int g = 118 + r.nextInt(22) - ((x * 16 / w + y * 16 / h) % 5 == 0 ? 14 : 0);
			int c = crack.getRGB(x, y), a = c >>> 24;
			double t = a / 255.0;
			int rr = (int) (g * (1 - t) + ((c >> 16) & 255) * t), gg = (int) (g * (1 - t) + ((c >> 8) & 255) * t), bb = (int) (g * (1 - t) + (c & 255) * t);
			out.setRGB(x, y, 0xFF000000 | (rr << 16) | (gg << 8) | bb);
		}
		return render("BLOCK", "parasstyles:destroy_preview", p -> out, size);
	}

	public static int[] render(String kind, String preview, Tex tex, int size) {
		if ("SKY".equals(kind)) return skySet(preview, tex, size);
		if ("HUD".equals(kind)) return Hud.preview(preview, tex, size);
		if ("GUI".equals(kind)) return Hud.gui(preview, tex, size);
		if ("DESTROY".equals(kind)) return destroy(preview, tex, size);
		BufferedImage main = tex.get(preview);
		if (main == null) return new int[size * size];
		return switch (kind) {
			case "CRYSTAL" -> crystal(new Img(main), size);
			case "ANCHOR" -> {
				BufferedImage side = tex.get(PackScanner.MC + "textures/block/respawn_anchor_side4.png");
				BufferedImage bottom = tex.get(PackScanner.MC + "textures/block/respawn_anchor_bottom.png");
				yield block(new Img(main), new Img(side != null ? side : main), new Img(bottom != null ? bottom : main), size);
			}
			case "BLOCK" -> { Img i = new Img(main); yield block(i, i, i, size); }
			case "GLINT" -> glint(new Img(main), size);
			case "SHIELD" -> shield(new Img(main), size);
			case "SKY" -> skySet(preview, tex, size);
			default -> item(new Img(main), size);
		};
	}

	private static double[][] view(double yaw, double pitch) { return mm(rotX(pitch), rotY(yaw)); }

	private static int[] block(Img top, Img side, Img bottom, int size) {
		List<Face> f = new ArrayList<>();
		Img[] imgs = {top, bottom, side, side, side, side};
		double[][] uvs = new double[6][];
		Img[] all = {top, bottom, side, side, side, side};
		for (int i = 0; i < 6; i++) uvs[i] = new double[]{0, 0, all[i].w, all[i].h};
		double[][] m = mm(view(Math.toRadians(45), Math.toRadians(30)), scale(0.55));
		cube(f, m, imgs, uvs, false);
		// iso-typische Helligkeit: oben hell, links mittel, rechts dunkler
		List<Face> shaded = new ArrayList<>();
		for (Face x : f) {
			double[] a = sub(x.p[1], x.p[0]), b = sub(x.p[3], x.p[0]);
			double[] nrm = norm(new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]});
			double sh = nrm[1] > 0.5 ? 1.0 : (nrm[0] < 0 ? 0.82 : 0.64);
			if (Math.abs(nrm[1]) > 0.5 && nrm[1] < 0) sh = 0.5;
			shaded.add(new Face(x.p, x.uv, x.img, sh));
		}
		return raster(shaded, size, 1.0);
	}

	/** End Crystal: drei verschachtelte, schräg gedrehte Würfel (Glas außen, Glas innen, Kern). */
	private static final double CR_SPIN = 72, CR_TILT = 60, CR_SCALE = 0.5, CR_PITCH = 12;

	/** Dreh-Animation: CR_FRAMES Bilder, als Raster mit CR_COLS Spalten (statt einem langen Streifen, damit die Textur nicht zu hoch wird). */
	public static final int CR_FRAMES = 96, CR_COLS = 12, CR_CYCLE_MS = 8000;

	private static int[] crystal(Img t, int size) {
		int rows = CR_FRAMES / CR_COLS, aw = size * CR_COLS;
		int[] out = new int[aw * size * rows];
		java.util.stream.IntStream.range(0, CR_FRAMES).parallel().forEach(f -> {
			double ph = f / (double) CR_FRAMES;
			int[] one = crystalFrame(t, size, CR_SPIN + 360 * ph, Math.sin(ph * Math.PI * 2) * 0.04);
			int ox = (f % CR_COLS) * size, oy = (f / CR_COLS) * size;
			for (int y = 0; y < size; y++) System.arraycopy(one, y * size, out, (oy + y) * aw + ox, size);
		});
		return out;
	}

	private static int[] crystalFrame(Img t, int size, double spinDeg, double bob) {
		double k = t.w / 64.0; // 64x32 Standard, 128x64 bei 32x-Packs ...
		double[][] glassUv = boxUv(0, 0, 8, k), coreUv = boxUv(32, 0, 8, k);
		Img[] imgs = {t, t, t, t, t, t};
		double tilt = Math.toRadians(CR_TILT), spin = Math.toRadians(spinDeg);
		double[][] step = mm(rotY(spin), rotAxis(Math.sin(Math.PI / 4), 0, Math.sin(Math.PI / 4), tilt));
		double[][] base = mm(view(Math.toRadians(20), Math.toRadians(CR_PITCH)), scale(CR_SCALE));
		double[][] outer = mm(base, step);
		double[][] inner = mm(outer, mm(scale(0.875), step));
		double[][] core = mm(inner, mm(scale(0.875), step));
		List<Face> f = new ArrayList<>();
		cube(f, outer, imgs, glassUv, true);
		cube(f, inner, imgs, glassUv, true);
		cube(f, core, imgs, coreUv, true);
		for (Face x : f) for (double[] q : x.p) q[1] += bob;
		return raster(f, size, 1.0);
	}

	/** UV-Flächen eines 8x8x8-Würfels im Minecraft-Layout ab (u,v), Reihenfolge wie cube(). */
	private static double[][] boxUv(double u, double v, double d, double k) {
		double w = d, h = d;
		double[][] r = {
				{u + d, v, u + d + w, v + d},                         // oben
				{u + d + w, v, u + d + w + w, v + d},                 // unten
				{u + d, v + d, u + d + w, v + d + h},                 // vorne
				{u + d + w + d, v + d, u + d + w + d + w, v + d + h}, // hinten
				{u, v + d, u + d, v + d + h},                         // links
				{u + d + w, v + d, u + d + w + d, v + d + h}          // rechts
		};
		for (double[] a : r) for (int i = 0; i < 4; i++) a[i] *= k;
		return r;
	}

	/** Item: Sprite groß, mit leichter Tiefe (dunkler Versatz dahinter). */
	/** Schild: die Vorderseite (12x22 Teile) aus dem 64x64-Bild ausschneiden und gross zeigen. */
	private static int[] shield(Img t, int size) {
		int[] out = new int[size * size];
		double k = t.w / 64.0;                 // falls das Bild groesser ist (HD)
		double u0 = 1 * k, v0 = 1 * k, uw = 12 * k, vh = 22 * k;
		int hgt = (int) (size * 0.86), wid = (int) Math.round(hgt * 12.0 / 22.0);
		int ox0 = (size - wid) / 2, oy0 = (size - hgt) / 2, depth = Math.max(1, size / 24);
		for (int pass = 0; pass < 2; pass++) {
			int off = pass == 0 ? depth : 0;
			for (int y = 0; y < hgt; y++) for (int x = 0; x < wid; x++) {
				int c = t.at(u0 + (x + 0.5) * uw / wid, v0 + (y + 0.5) * vh / hgt);
				if (((c >>> 24) & 255) < 20) continue;
				int px = ox0 + x + off, py = oy0 + y + off;
				if (px >= size || py >= size) continue;
				if (pass == 0) {
					int r = ((c >> 16) & 255) / 3, g = ((c >> 8) & 255) / 3, b = (c & 255) / 3;
					out[py * size + px] = 0xC0000000 | (r << 16) | (g << 8) | b;
				} else {
					out[py * size + px] = c | 0xFF000000;
				}
			}
		}
		return out;
	}

	private static int[] item(Img t, int size) {
		int[] out = new int[size * size];
		int pad = Math.max(2, size / 10), area = size - pad * 2;
		int depth = Math.max(1, size / 24);
		for (int pass = 0; pass < 2; pass++) {
			int off = pass == 0 ? depth : 0;
			for (int y = 0; y < area; y++) for (int x = 0; x < area; x++) {
				int c = t.at((x + 0.5) * t.w / area, (y + 0.5) * t.h / area);
				if (((c >>> 24) & 255) < 20) continue;
				int ox = pad + x + off, oy = pad + y + off;
				if (ox >= size || oy >= size) continue;
				if (pass == 0) {
					int r = ((c >> 16) & 255) / 3, g = ((c >> 8) & 255) / 3, b = (c & 255) / 3;
					out[oy * size + ox] = 0xC0000000 | (r << 16) | (g << 8) | b;
				} else {
					out[oy * size + ox] = c | 0xFF000000;
				}
			}
		}
		return out;
	}

	/** Glint: Muster leuchtet (hell = sichtbar, dunkel = durchsichtig), wie im Spiel aufaddiert. */
	private static int[] glint(Img t, int size) {
		int[] out = new int[size * size];
		int r = size / 2 - 2;
		for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) {
			double dx = x - size / 2.0 + 0.5, dy = y - size / 2.0 + 0.5;
			if (Math.abs(dx) + Math.abs(dy) > r * 1.3 || Math.max(Math.abs(dx), Math.abs(dy)) > r) continue;
			int c = t.at((x * 2.0 * t.w / size) % t.w, (y * 2.0 * t.h / size) % t.h);
			int cr = (c >> 16) & 255, cg = (c >> 8) & 255, cb = c & 255;
			int a = Math.max(cr, Math.max(cg, cb));
			out[y * size + x] = (Math.max(40, a) << 24) | (c & 0xFFFFFF);
		}
		return out;
	}

	/** Himmel: Bild groß; bei Sonne/Mond ist Schwarz durchsichtig (wie am Himmel). */
	private static int[] sky(Img t, int size, boolean blackIsClear) {
		int[] out = new int[size * size];
		int pad = size / 10, area = size - 2 * pad;
		for (int y = 0; y < area; y++) for (int x = 0; x < area; x++) {
			int c = t.at((x + 0.5) * t.w / area, (y + 0.5) * t.h / area);
			int a = (c >>> 24) & 255;
			if (blackIsClear) a = Math.min(a, Math.max((c >> 16) & 255, Math.max((c >> 8) & 255, c & 255)));
			if (a < 8) continue;
			out[(y + pad) * size + x + pad] = (a << 24) | (c & 0xFFFFFF);
		}
		return out;
	}

	private static final String ENV = PackScanner.MC + "textures/environment/";

	/**
	 * Kompletter Himmel: mit Skybox -> Skybox-Bild; sonst links Tag (Sonne), rechts Nacht (Mond, Sterne),
	 * Wolken unten drüber. Nur End-Himmel -> End-Himmel gekachelt.
	 */
	private static int[] skySet(String preview, Tex tex, int size) {
		int[] out = new int[size * size];
		BufferedImage box = preview != null && !preview.contains("/environment/") ? tex.get(preview) : null;
		if (box != null) {
			Img b = new Img(box);
			for (int y = 0; y < size; y++) for (int x = 0; x < size; x++)
				out[y * size + x] = b.at((x + 0.5) * b.w / size, (y + 0.5) * b.h / size) | 0xFF000000;
			return out;
		}
		BufferedImage sun = first(tex, ENV + "celestial/sun.png", ENV + "sun.png");
		BufferedImage moon = tex.get(ENV + "celestial/moon/full_moon.png");
		BufferedImage phases = tex.get(ENV + "moon_phases.png");
		BufferedImage clouds = tex.get(ENV + "clouds.png");
		BufferedImage end = tex.get(ENV + "end_sky.png");
		if (sun == null && moon == null && phases == null && clouds == null && end != null) {
			Img e = new Img(end);
			for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) out[y * size + x] = e.at((x * 2.0 * e.w / size) % e.w, (y * 2.0 * e.h / size) % e.h) | 0xFF000000;
			return out;
		}
		// Hintergrund: diagonal geteilt, Tag / Nacht
		java.util.Random rnd = new java.util.Random(5);
		for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) {
			boolean day = x + y < size;
			int c = day ? lerp(0x4F86E8, 0xB8D4FF, y / (double) size) : lerp(0x050A1E, 0x1A2850, y / (double) size);
			out[y * size + x] = 0xFF000000 | c;
		}
		for (int i = 0; i < size / 2; i++) {
			int x = rnd.nextInt(size), y = rnd.nextInt(size);
			if (x + y > size + 4) out[y * size + x] = 0xFFFFFFFF;
		}
		int s = size * 7 / 24;
		if (sun != null) addSprite(out, size, new Img(sun), size / 7, size / 7, s, 0, 0, 1, 1);
		if (moon != null) addSprite(out, size, new Img(moon), size - size / 7 - s, size - size / 7 - s - size / 6, s, 0, 0, 1, 1);
		else if (phases != null) addSprite(out, size, new Img(phases), size - size / 7 - s, size - size / 7 - s - size / 6, s, 0, 0, 0.25, 0.5);
		if (clouds != null) { // Wolkenstreifen unten
			Img c = new Img(clouds);
			int top = size * 3 / 4;
			for (int y = top; y < size; y++) for (int x = 0; x < size; x++) {
				int px = c.at((x * 0.5) % c.w, ((y - top) * 0.5) % c.h);
				int a = (px >>> 24) & 255;
				if (a < 20) continue;
				int bg = out[y * size + x];
				out[y * size + x] = 0xFF000000 | lerp(bg & 0xFFFFFF, px & 0xFFFFFF, a / 255.0 * 0.85);
			}
		}
		return out;
	}

	private static BufferedImage first(Tex tex, String... paths) {
		for (String p : paths) { BufferedImage b = tex.get(p); if (b != null) return b; }
		return null;
	}

	/** Sprite additiv einzeichnen (Schwarz = unsichtbar, wie Sonne/Mond am Himmel). Ausschnitt u0..u1/v0..v1 (0..1). */
	private static void addSprite(int[] out, int size, Img t, int ox, int oy, int s, double u0, double v0, double u1, double v1) {
		for (int y = 0; y < s; y++) for (int x = 0; x < s; x++) {
			int X = ox + x, Y = oy + y;
			if (X < 0 || Y < 0 || X >= size || Y >= size) continue;
			int c = t.at((u0 + (u1 - u0) * (x + 0.5) / s) * t.w, (v0 + (v1 - v0) * (y + 0.5) / s) * t.h);
			if (((c >>> 24) & 255) < 20) continue;
			int bg = out[Y * size + X];
			int r = Math.min(255, ((bg >> 16) & 255) + ((c >> 16) & 255));
			int g = Math.min(255, ((bg >> 8) & 255) + ((c >> 8) & 255));
			int b = Math.min(255, (bg & 255) + (c & 255));
			out[Y * size + X] = 0xFF000000 | (r << 16) | (g << 8) | b;
		}
	}

	private static int lerp(int a, int b, double f) {
		f = Math.max(0, Math.min(1, f));
		int r = (int) (((a >> 16) & 255) * (1 - f) + ((b >> 16) & 255) * f);
		int g = (int) (((a >> 8) & 255) * (1 - f) + ((b >> 8) & 255) * f);
		int bl = (int) ((a & 255) * (1 - f) + (b & 255) * f);
		return (r << 16) | (g << 8) | bl;
	}
}
