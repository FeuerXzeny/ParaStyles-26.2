package de.paras.admin;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

public class AdminClient implements ClientModInitializer {
	public static final String MOD_ID = "parasadmin";
	public static KeyMapping OPEN;

	@Override
	public void onInitializeClient() {
		AdminConfig.load();
		KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
		OPEN = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.parasadmin.menu", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_U, category));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			while (OPEN.consumeClick()) {
				if (mc.gui.screen() == null) mc.gui.setScreen(new AdminScreen());
			}
		});
	}
}
