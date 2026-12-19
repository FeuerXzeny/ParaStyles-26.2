package de.paras.styles;

import com.mojang.blaze3d.platform.InputConstants;
import de.paras.styles.license.Gate;
import de.paras.styles.license.KeyScreen;
import de.paras.styles.ui.StylesScreen;
import de.paras.styles.update.UpdateScreen;
import de.paras.styles.update.Updater;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.gui.screens.TitleScreen;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

public class StylesClient implements ClientModInitializer {
	public static final String MOD_ID = "parasstyles";
	public static KeyMapping OPEN;
	/** Auswahl geändert, aber noch nicht angewendet. */
	public static volatile boolean dirty;

	@Override
	public void onInitializeClient() {
		StyleConfig.load();
		StyleStore.load();
		BookHide.register();

		KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
		OPEN = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.parasstyles.menu", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_O, category));

		// Auto-Update: beim Start suchen, im Hauptmenü fragen, beim Beenden austauschen
		ClientLifecycleEvents.CLIENT_STARTED.register(mc -> { Gate.start(); Updater.checkAsync(false); });
		ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> { Gate.leave(); Updater.installOnExit(); });

		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			// Freischaltung: Key fehlt oder Zugang gesperrt -> im Hauptmenue das Key-Fenster zeigen
			if (Gate.showPrompt && mc.gui.screen() instanceof TitleScreen keyTitle) {
				Gate.showPrompt = false;
				mc.gui.setScreen(new KeyScreen(keyTitle, false));
			} else if (!Gate.allowed() && mc.gui.screen() instanceof StylesScreen) {
				mc.gui.setScreen(null); // Zugang wurde waehrend des Spielens entzogen
			}
			if (Updater.showPrompt && mc.gui.screen() instanceof TitleScreen title) {
				Updater.showPrompt = false;
				mc.gui.setScreen(new UpdateScreen(title));
			}
			while (OPEN.consumeClick()) {
				if (mc.gui.screen() != null) continue;
				if (Gate.allowed()) mc.gui.setScreen(new StylesScreen());
				else if (!Gate.isChecking()) mc.gui.setScreen(new KeyScreen(null, true));
			}
		});
	}
}
