package de.paras.admin;

import net.minecraft.client.Minecraft;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** Text in die Zwischenablage legen (ueber Minecrafts eigene Funktion). */
final class Clip {
	private Clip() {}

	static boolean copy(String text) {
		try {
			Object kh = get(Minecraft.getInstance(), "keyboardHandler", "getKeyboardHandler");
			if (kh == null) return false;
			for (Method m : kh.getClass().getMethods()) {
				if (m.getName().equals("setClipboard") && m.getParameterCount() == 1 && m.getParameterTypes()[0] == String.class) {
					m.invoke(kh, text);
					return true;
				}
			}
		} catch (Throwable ignored) {
		}
		return false;
	}

	private static Object get(Object o, String... names) {
		for (String n : names) {
			for (Method m : o.getClass().getMethods())
				if (m.getName().equals(n) && m.getParameterCount() == 0) {
					try { Object r = m.invoke(o); if (r != null) return r; } catch (Throwable ignored) {}
				}
			for (Class<?> c = o.getClass(); c != null; c = c.getSuperclass()) {
				try {
					Field f = c.getDeclaredField(n);
					f.setAccessible(true);
					Object r = f.get(o);
					if (r != null) return r;
				} catch (Throwable ignored) {}
			}
		}
		return null;
	}
}
