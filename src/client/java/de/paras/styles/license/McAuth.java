package de.paras.styles.license;

import net.minecraft.client.Minecraft;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.UUID;

/**
 * Beweist dem Server, dass der Spieler wirklich zu seinem Minecraft-Account gehoert
 * (dieselbe Anmeldung wie beim Betreten eines Servers: "joinServer" bei Mojang).
 * Alles per Reflection, damit kleine Aenderungen der Minecraft-Klassen die Mod nicht kaputt machen.
 */
final class McAuth {
	private McAuth() {}

	record Proof(String name, String uuid, boolean joined, String error) {}

	static Proof join(String sid) {
		String name = null, uuid = null;
		try {
			Minecraft mc = Minecraft.getInstance();
			Object user = get(mc, "getUser", "user");
			if (user == null) return new Proof(null, null, false, "Spieler-Daten nicht gefunden");
			name = str(get(user, "getName", "name"));
			Object id = get(user, "getProfileId", "profileId", "getUuid", "uuid");
			String token = str(get(user, "getAccessToken", "accessToken"));
			if (name == null || id == null) return new Proof(name, null, false, "Name/UUID nicht gefunden");
			UUID u = id instanceof UUID x ? x : UUID.fromString(id.toString().replaceFirst("(\\w{8})(\\w{4})(\\w{4})(\\w{4})(\\w{12})", "$1-$2-$3-$4-$5"));
			uuid = u.toString().replace("-", "");
			if (token == null || token.isBlank()) return new Proof(name, uuid, false, "Kein Zugriffstoken (Offline-Account?)");

			Object svc = null;
			Object services = get(mc, "services", "getServices");
			if (services != null) svc = get(services, "sessionService", "getSessionService");
			if (svc == null) svc = get(mc, "getMinecraftSessionService", "minecraftSessionService", "sessionService");
			if (svc == null) return new Proof(name, uuid, false, "Session-Dienst nicht gefunden");

			for (Method m : svc.getClass().getMethods()) {
				if (!m.getName().equals("joinServer") || m.getParameterCount() != 3) continue;
				Class<?>[] p = m.getParameterTypes();
				Object a0;
				if (p[0] == UUID.class) a0 = u;
				else if (p[0].getSimpleName().equals("GameProfile")) a0 = p[0].getConstructor(UUID.class, String.class).newInstance(u, name);
				else continue;
				m.invoke(svc, a0, token, sid);
				return new Proof(name, uuid, true, null);
			}
			return new Proof(name, uuid, false, "joinServer nicht gefunden");
		} catch (Throwable t) {
			Throwable c = t.getCause() != null ? t.getCause() : t;
			return new Proof(name, uuid, false, c.getClass().getSimpleName() + ": " + c.getMessage());
		}
	}

	private static String str(Object o) { return o == null ? null : o.toString(); }

	/** Erst parameterlose Methoden, dann Felder - mit den angegebenen Namen. */
	static Object get(Object o, String... names) {
		if (o == null) return null;
		for (String n : names) {
			for (Method m : o.getClass().getMethods()) {
				if (m.getName().equals(n) && m.getParameterCount() == 0) {
					try { Object r = m.invoke(o); if (r != null) return r; } catch (Throwable ignored) {}
				}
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
