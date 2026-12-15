package de.paras.styles.update;

import de.paras.styles.Theme;
import de.paras.styles.ui.Ui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Kleines Fenster: "Neue Version installieren? Ja / Nein" und danach "Neu starten". */
public class UpdateScreen extends Screen {
	private final Screen parent;
	private static final int W = 300, H = 120;

	public UpdateScreen(Screen parent) {
		super(Component.literal("Paras Styles Update"));
		this.parent = parent;
	}

	@Override public boolean isPauseScreen() { return false; }

	@Override
	public void onClose() { this.minecraft.gui.setScreen(parent); }

	private String[] buttons() {
		return switch (Updater.state) {
			case AVAILABLE -> new String[]{"Ja, installieren", "Nein"};
			case READY -> new String[]{"Minecraft beenden", "Später"};
			case CHECKING, DOWNLOADING -> new String[]{"Im Hintergrund"};
			default -> new String[]{"OK"};
		};
	}

	private int bx(int i, int n) { int bw = 120, gap = 10, total = n * bw + (n - 1) * gap; return (this.width - total) / 2 + i * (bw + gap); }
	private int by() { return (this.height - H) / 2 + H - 30; }

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		g.fill(0, 0, this.width, this.height, 0xB0000000);
		int x = (this.width - W) / 2, y = (this.height - H) / 2;
		Ui.round(g, x - 1, y - 1, W + 2, H + 2, Theme.accentA(120));
		Ui.round(g, x, y, W, H, 0xF00B0F1A);
		Ui.center(g, this.font, "Paras Styles - Update", this.width / 2, y + 12, Theme.accent());
		String head = switch (Updater.state) {
			case AVAILABLE -> "Neue Version installieren?";
			case READY -> "Update fertig geladen!";
			case DOWNLOADING -> "Wird heruntergeladen ...";
			case CHECKING -> "Suche nach Updates ...";
			case ERROR -> "Hat nicht geklappt";
			default -> "Alles aktuell";
		};
		Ui.center(g, this.font, head, this.width / 2, y + 34, 0xFFFFFFFF);
		Ui.center(g, this.font, Updater.message, this.width / 2, y + 52, 0xFFB8C0D0);
		String[] b = buttons();
		for (int i = 0; i < b.length; i++) {
			int bx = bx(i, b.length), byy = by();
			boolean hov = Ui.inside(mx, my, bx, byy, 120, 20);
			boolean main = i == 0;
			Ui.round(g, bx, byy, 120, 20, main ? Theme.accentA(hov ? 255 : 200) : (hov ? 0xFF3A4152 : 0xFF2A3040));
			Ui.center(g, this.font, b[i], bx + 60, byy + 6, 0xFFFFFFFF);
		}
		super.extractRenderState(g, mx, my, delta);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent e, boolean dbl) {
		String[] b = buttons();
		for (int i = 0; i < b.length; i++) {
			if (!Ui.inside(e.x(), e.y(), bx(i, b.length), by(), 120, 20)) continue;
			switch (Updater.state) {
				case AVAILABLE -> { if (i == 0) Updater.downloadAsync(); else onClose(); }
				case READY -> { if (i == 0) this.minecraft.stop(); else onClose(); }
				default -> onClose();
			}
			return true;
		}
		return super.mouseClicked(e, dbl);
	}
}
