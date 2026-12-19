package de.paras.styles;

import de.paras.styles.core.Cats;
import de.paras.styles.license.Gate;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.Map;

/** Welche Größe ein Item in der Hand hat (aus dem passenden Reiter). */
public final class HandSize {
	private HandSize() {}

	private static Map<String, String> itemToCat;

	public static float scaleFor(ItemStack st) {
		if (!Gate.allowed()) return 1f;
		StyleConfig c = StyleConfig.get();
		if (!c.handEnabled || st == null || st.isEmpty()) return 1f;
		if (itemToCat == null) {
			itemToCat = new HashMap<>();
			for (Cats.Cat cat : Cats.MAIN) for (String id : cat.items()) itemToCat.put(id, cat.id());
		}
		String id = BuiltInRegistries.ITEM.getKey(st.getItem()).toString();
		String cat = itemToCat.get(id);
		if (cat == null) {
			// Extras: Item-Textur "x:item/<name>" oder Block "x:block/<name>"
			String n = id.substring(id.indexOf(':') + 1);
			Float f = c.hand.get("x:item/" + n);
			if (f == null) f = c.hand.get("x:block/" + n);
			return f == null ? 1f : Math.max(0.1f, f);
		}
		return Math.max(0.1f, c.handFor(cat));
	}
}
