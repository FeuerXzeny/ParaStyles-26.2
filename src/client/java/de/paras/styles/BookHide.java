package de.paras.styles;

import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.gui.components.ImageButton;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;

/**
 * Einstellung "Rezeptbuch unsichtbar": Der Knopf im eigenen Inventar wird nur nicht gezeichnet.
 * Außerhalb des Zeichnens ist er ganz normal da, man kann ihn also weiter anklicken.
 */
public final class BookHide {
	private BookHide() {}

	public static void register() {
		ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
			if (!(screen instanceof InventoryScreen)) return;
			ScreenEvents.beforeExtract(screen).register((s, g, mx, my, delta) -> {
				if (StyleConfig.get().hideBook) show(s, false);
			});
			ScreenEvents.afterExtract(screen).register((s, g, mx, my, delta) -> {
				if (StyleConfig.get().hideBook) show(s, true);
			});
		});
	}

	private static void show(Screen screen, boolean visible) {
		for (GuiEventListener w : screen.children()) {
			// nur der normale Minecraft-Knopf (20x18), keine Knöpfe von anderen Mods
			if (w.getClass() == ImageButton.class) {
				ImageButton b = (ImageButton) w;
				if (b.getWidth() == 20 && b.getHeight() == 18) b.visible = visible;
			}
		}
	}
}
