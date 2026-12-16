package de.paras.styles;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.ImageButton;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.world.inventory.RecipeBookType;

/** Einstellung "Rezeptbuch unsichtbar": blendet den Rezeptbuch-Knopf im eigenen Inventar aus. */
public final class BookHide {
	private BookHide() {}

	/** Ist das Rezeptbuch gerade aufgeklappt, bleibt der Knopf da - sonst könnte man es nicht mehr schließen. */
	public static void update(Minecraft mc, Screen screen) {
		if (!StyleConfig.get().hideBook || mc.player == null || !(screen instanceof InventoryScreen)) return;
		boolean open = mc.player.getRecipeBook().isOpen(RecipeBookType.CRAFTING);
		for (GuiEventListener w : screen.children()) {
			// nur der normale Minecraft-Knopf (20x18), keine Knöpfe von anderen Mods
			if (w.getClass() == ImageButton.class) {
				ImageButton b = (ImageButton) w;
				if (b.getWidth() == 20 && b.getHeight() == 18) b.visible = open;
			}
		}
	}
}
