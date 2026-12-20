package de.paras.styles.ui;

import de.paras.styles.StyleConfig;
import de.paras.styles.Theme;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.ArrayList;
import java.util.List;
import java.util.function.*;

/** Scrollbare Liste aus Einstellungs-Zeilen (Schalter, Slider, Farbfelder ...). */
public final class ControlList {
	public abstract static class Row {
		public int h = 22;
		abstract void render(GuiGraphicsExtractor g, Font f, int x, int y, int w, int mx, int my);
		boolean click(double mx, double my, int x, int y, int w) { return false; }
		void drag(double mx, int x, int w) {}
		boolean draggable() { return false; }
	}

	private final List<Row> rows = new ArrayList<>();
	public int x, y, w, h;
	private double scroll;
	private Row dragging;
	private int dragX, dragW;
	private final Font font;

	public ControlList(Font font) { this.font = font; }

	public ControlList bounds(int x, int y, int w, int h) { this.x = x; this.y = y; this.w = w; this.h = h; return this; }
	public ControlList add(Row r) { rows.add(r); return this; }

	private int total() { int t = 0; for (Row r : rows) t += r.h; return t; }

	public void scroll(double amount) {
		double max = Math.max(0, total() - h);
		scroll = Math.max(0, Math.min(max, scroll - amount * 14));
	}

	public void render(GuiGraphicsExtractor g, int mx, int my) {
		g.enableScissor(x, y, x + w, y + h);
		int cy = y - (int) scroll;
		int rw = w - 8;
		for (Row r : rows) {
			if (cy + r.h > y && cy < y + h) r.render(g, font, x, cy, rw, mx, my);
			cy += r.h;
		}
		g.disableScissor();
		int t = total();
		if (t > h) {
			int bh = Math.max(16, h * h / t);
			int by = y + (int) ((h - bh) * (scroll / (t - h)));
			g.fill(x + w - 3, y, x + w - 1, y + h, 0x30FFFFFF);
			g.fill(x + w - 3, by, x + w - 1, by + bh, Theme.accentA(200));
		}
	}

	public boolean click(double mx, double my) {
		if (!Ui.inside(mx, my, x, y, w, h)) return false;
		int cy = y - (int) scroll;
		int rw = w - 8;
		for (Row r : rows) {
			if (my >= cy && my < cy + r.h) {
				if (r.click(mx, my, x, cy, rw)) {
					if (r.draggable()) { dragging = r; dragX = x; dragW = rw; r.drag(mx, dragX, dragW); }
					return true;
				}
				return false;
			}
			cy += r.h;
		}
		return false;
	}

	public boolean drag(double mx) {
		if (dragging == null) return false;
		dragging.drag(mx, dragX, dragW);
		return true;
	}

	public void release() { if (dragging != null) { dragging = null; StyleConfig.save(); } }

	// ------------------------------------------------------------------ Zeilentypen

	public static Row header(String text) {
		return new Row() {
			{ h = 18; }
			void render(GuiGraphicsExtractor g, Font f, int x, int y, int w, int mx, int my) {
				Ui.text(g, f, text.toUpperCase(), x + 2, y + 8, Theme.accent());
				g.fill(x + 2, y + 17, x + w, y + 18, Theme.accentA(70));
			}
		};
	}

	public static Row info(String text) {
		return new Row() {
			{ h = 14; }
			void render(GuiGraphicsExtractor g, Font f, int x, int y, int w, int mx, int my) {
				Ui.text(g, f, text, x + 2, y + 3, Theme.MUTED);
			}
		};
	}

	public static Row toggle(String label, BooleanSupplier get, Consumer<Boolean> set) {
		return new Row() {
			void render(GuiGraphicsExtractor g, Font f, int x, int y, int w, int mx, int my) {
				Ui.text(g, f, label, x + 2, y + 7, Theme.TEXT);
				boolean on = get.getAsBoolean();
				int bx = x + w - 34, by = y + 4;
				Ui.round(g, bx, by, 32, 14, on ? 0xFF1F7A45 : 0xFF7A2B2B);
				int kx = on ? bx + 18 : bx + 2;
				Ui.round(g, kx, by + 2, 12, 10, on ? Theme.GREEN : Theme.RED);
			}
			boolean click(double mx, double my, int x, int y, int w) { set.accept(!get.getAsBoolean()); StyleConfig.save(); return true; }
		};
	}

	public static Row slider(String label, double min, double max, double step, DoubleSupplier get, DoubleConsumer set, DoubleFunction<String> fmt) {
		return new Row() {
			{ h = 28; }
			void render(GuiGraphicsExtractor g, Font f, int x, int y, int w, int mx, int my) {
				Ui.text(g, f, label, x + 2, y + 3, Theme.TEXT);
				Ui.right(g, f, fmt.apply(get.getAsDouble()), x + w, y + 3, Theme.MUTED);
				int bx = x + 2, bw = w - 4, by = y + 17;
				g.fill(bx, by, bx + bw, by + 4, 0xFF0B0F1A);
				double frac = (get.getAsDouble() - min) / (max - min);
				int fw = (int) (bw * Math.max(0, Math.min(1, frac)));
				g.fill(bx, by, bx + fw, by + 4, Theme.accent());
				g.fill(bx + fw - 2, by - 2, bx + fw + 2, by + 6, 0xFFFFFFFF);
			}
			boolean click(double mx, double my, int x, int y, int w) { return true; }
			boolean draggable() { return true; }
			void drag(double mx, int x, int w) {
				double frac = Math.max(0, Math.min(1, (mx - (x + 2)) / (w - 4)));
				double v = min + frac * (max - min);
				v = Math.round(v / step) * step;
				set.accept(Math.max(min, Math.min(max, v)));
			}
		};
	}

	public static Row cycle(String label, String[] options, IntSupplier get, IntConsumer set) {
		return new Row() {
			void render(GuiGraphicsExtractor g, Font f, int x, int y, int w, int mx, int my) {
				Ui.text(g, f, label, x + 2, y + 7, Theme.TEXT);
				String s = options[Math.floorMod(get.getAsInt(), options.length)];
				int bw = Math.max(70, f.width(s) + 14);
				int bx = x + w - bw;
				boolean hov = Ui.inside(mx, my, bx, y + 2, bw, 18);
				Ui.framed(g, bx, y + 2, bw, 18, hov ? Theme.accentA(90) : 0xFF0B0F1A, Theme.accentA(160));
				Ui.center(g, f, s, bx + bw / 2, y + 7, Theme.TEXT);
			}
			boolean click(double mx, double my, int x, int y, int w) {
				set.accept((get.getAsInt() + 1) % options.length); StyleConfig.save(); return true;
			}
		};
	}

	/** Farbfelder. Gibt entweder RGB-Wert (colors) zurueck oder Index, je nach byIndex. */
	public static Row swatches(String label, int[] colors, IntSupplier selected, IntConsumer pick, boolean byIndex) {
		return new Row() {
			{ h = 38; }
			void render(GuiGraphicsExtractor g, Font f, int x, int y, int w, int mx, int my) {
				Ui.text(g, f, label, x + 2, y + 3, Theme.TEXT);
				int sx = x + 2;
				for (int i = 0; i < colors.length; i++) {
					int c = 0xFF000000 | colors[i];
					boolean sel = byIndex ? selected.getAsInt() == i : (selected.getAsInt() & 0xFFFFFF) == colors[i];
					g.fill(sx - 1, y + 15, sx + 15, y + 31, sel ? 0xFFFFFFFF : 0x40FFFFFF);
					g.fill(sx, y + 16, sx + 14, y + 30, c);
					sx += 19;
				}
			}
			boolean click(double mx, double my, int x, int y, int w) {
				int i = (int) ((mx - (x + 2)) / 19);
				if (i < 0 || i >= colors.length || my < y + 15 || my > y + 31) return false;
				pick.accept(byIndex ? i : colors[i]); StyleConfig.save(); return true;
			}
		};
	}

	public static Row button(String label, Supplier<String> dynamicLabel, Runnable action, boolean danger) {
		return new Row() {
			{ h = 26; }
			void render(GuiGraphicsExtractor g, Font f, int x, int y, int w, int mx, int my) {
				boolean hov = Ui.inside(mx, my, x + 2, y + 2, w - 4, 22);
				int border = danger ? 0xFFF87171 : Theme.accentA(200);
				Ui.framed(g, x + 2, y + 2, w - 4, 22, hov ? (danger ? 0xFF4A1A1A : Theme.accentA(90)) : 0xFF0B0F1A, border);
				String s = dynamicLabel != null ? dynamicLabel.get() : label;
				Ui.center(g, f, s, x + w / 2, y + 9, Theme.TEXT);
			}
			boolean click(double mx, double my, int x, int y, int w) { action.run(); return true; }
		};
	}
}
