package de.paras.styles;

import com.mojang.blaze3d.platform.InputConstants;
import de.paras.styles.ui.StylesScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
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

		KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
		OPEN = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.parasstyles.menu", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_O, category));

		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			while (OPEN.consumeClick()) {
				if (mc.gui.screen() == null) mc.gui.setScreen(new StylesScreen());
			}
		});
	}
}
