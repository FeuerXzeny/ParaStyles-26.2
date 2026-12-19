package de.paras.styles.license;

import de.paras.styles.Theme;
import de.paras.styles.ui.StylesScreen;
import de.paras.styles.ui.Ui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/** Fenster "Para Styles freischalten": Key einfuegen, Weiter oder Abbrechen. */
public class KeyScreen extends Screen {
	private final Screen parent;
	private final boolean openMenuAfter;
	private EditBox box;
	private String text = "";
	private long closeAt;
	private static final int W = 380, H = 196;

	public KeyScreen(Screen parent, boolean openMenuAfter) {
		super(Component.literal("Para Styles freischalten"));
		this.parent = parent;
		this.openMenuAfter = openMenuAfter;
	}

	@Override public boolean isPauseScreen() { return false; }

	@Override
	public void onClose() { this.minecraft.gui.setScreen(parent); }

	@Override
	protected void init() {
		box = new EditBox(this.font, 0, 0, W - 40, 18, Component.literal("Key"));
		box.setMaxLength(600);
		box.setValue(text);
		box.setResponder(s -> text = s);
		this.addRenderableWidget(box);
		this.setInitialFocus(box);
	}

	private int x() { return (this.width - W) / 2; }
	private int y() { return (this.height - H) / 2; }
	private int bx(int i) { return x() + 20 + i * 180; }
	private int by() { return y() + H - 32; }

	private void submit() {
		if (Gate.isChecking() || Gate.allowed()) return;
		Gate.submit(text);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		g.fill(0, 0, this.width, this.height, 0xC0000000);
		int x = x(), y = y();
		Ui.round(g, x - 1, y - 1, W + 2, H + 2, Theme.accentA(120));
		Ui.round(g, x, y, W, H, 0xF00B0F1A);
		Ui.center(g, font, "Para Styles freischalten" + (LicenseConfig.testMode() ? "  (TESTMODUS)" : ""), this.width / 2, y + 12, Theme.accent());
		Ui.center(g, font, "Diese Mod ist nicht frei verfügbar.", this.width / 2, y + 32, Theme.TEXT);
		Ui.center(g, font, "Füge den Key ein, den du bekommen hast. Das geht nur einmal –", this.width / 2, y + 46, Theme.MUTED);
		Ui.center(g, font, "danach merkt sich die Mod ihn.", this.width / 2, y + 58, Theme.MUTED);

		box.setX(x + 20); box.setY(y + 78); box.setWidth(W - 40);
		String clean = text.replaceAll("\\s+", "");
		Ui.text(g, font, "Länge: " + clean.length() + " Zeichen", x + 20, y + 100, Theme.MUTED);

		String msg; int col;
		if (Gate.allowed()) {
			msg = "Freigeschaltet ✓"; col = Theme.GREEN;
			if (closeAt == 0) closeAt = System.currentTimeMillis() + 900;
		} else if (Gate.isChecking()) {
			msg = "Prüfe" + ".".repeat((int) (System.currentTimeMillis() / 350 % 4)); col = Theme.TEXT;
		} else {
			msg = Gate.message; col = Theme.RED;
		}
		if (msg != null && !msg.isEmpty()) {
			while (font.width(msg) > W - 40 && msg.length() > 4) msg = msg.substring(0, msg.length() - 4) + "...";
			Ui.text(g, font, msg, x + 20, y + 116, col);
		}
		Ui.text(g, font, "Dabei gehen dein Minecraft-Name und dein Online-Status an den Server des Mod-Besitzers.", x + 20, y + 138, 0xFF64748B);

		String[] labels = {"Weiter", "Abbrechen"};
		for (int i = 0; i < 2; i++) {
			int bxx = bx(i), byy = by();
			boolean enabled = i == 1 || (!Gate.isChecking() && !Gate.allowed() && !clean.isEmpty());
			boolean hov = enabled && Ui.inside(mx, my, bxx, byy, 160, 20);
			int fill = i == 0 ? (enabled ? Theme.accentA(hov ? 255 : 200) : 0xFF1A2233) : (hov ? 0xFF3A4152 : 0xFF2A3040);
			Ui.round(g, bxx, byy, 160, 20, fill);
			Ui.center(g, font, labels[i], bxx + 80, byy + 6, enabled ? 0xFFFFFFFF : Theme.MUTED);
		}
		super.extractRenderState(g, mx, my, delta);

		if (closeAt != 0 && System.currentTimeMillis() >= closeAt) {
			closeAt = 0;
			if (openMenuAfter) this.minecraft.gui.setScreen(new StylesScreen());
			else onClose();
		}
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent e, boolean dbl) {
		if (super.mouseClicked(e, dbl)) return true;
		if (Ui.inside(e.x(), e.y(), bx(0), by(), 160, 20)) { submit(); return true; }
		if (Ui.inside(e.x(), e.y(), bx(1), by(), 160, 20)) { onClose(); return true; }
		return false;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.key() == GLFW.GLFW_KEY_ENTER || event.key() == GLFW.GLFW_KEY_KP_ENTER) { submit(); return true; }
		return super.keyPressed(event);
	}
}
