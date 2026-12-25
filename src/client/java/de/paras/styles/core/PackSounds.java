package de.paras.styles.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Sounds aus Texture Packs. Packs ersetzen entweder direkt die Sound-Datei von Minecraft (z. B. random/break.ogg für
 * den Shield-Break) oder tragen in ihrer sounds.json eigene Dateien ein. Beides wird hier zusammengeführt.
 */
public final class PackSounds {
	private PackSounds() {}

	public static final String JSON = PackScanner.MC + "sounds.json";

	/** So steht das Event in Minecraft selbst (gleich in 1.21.11 und 26.2). */
	public static JsonArray vanilla(String event) {
		JsonArray a = new JsonArray();
		String atk = "entity/player/attack/";
		switch (event) {
			case "entity.player.attack.strong" -> { add(a, atk + "strong", 1, 4, 0.6f); add(a, atk + "strong", 5, 6, 0.7f); }
			case "entity.player.attack.weak", "entity.player.attack.nodamage" -> add(a, atk + "weak", 1, 4, 0.7f);
			case "entity.player.attack.crit" -> add(a, atk + "crit", 1, 3, 0.7f);
			case "entity.player.attack.knockback" -> add(a, atk + "knockback", 1, 4, 0.7f);
			case "entity.player.attack.sweep" -> add(a, atk + "sweep", 1, 7, 0.7f);
			case "item.shield.block" -> add(a, "item/shield/block", 1, 5, 1f);
			case "item.shield.break" -> a.add(entry("random/break", 1f));
			case "item.totem.use" -> a.add(entry("item/totem/use_totem", 1f));
			case "ui.button.click" -> a.add(entry("random/click_stereo", 1f));
			default -> { }
		}
		return a;
	}

	private static void add(JsonArray a, String name, int from, int to, float volume) {
		for (int i = from; i <= to; i++) a.add(entry(name + i, volume));
	}

	private static JsonObject entry(String name, float volume) {
		JsonObject o = new JsonObject();
		o.addProperty("name", name);
		if (volume != 1f) o.addProperty("volume", volume);
		return o;
	}

	/** Event -> Sounds für alles, was dieses Pack in diesem Reiter ändert (leer = nichts). */
	public static Map<String, JsonArray> events(PackSource src, Cats.SoundCat cat) {
		Map<String, JsonArray> out = new LinkedHashMap<>();
		JsonObject json = json(src);
		for (String ev : cat.events()) {
			JsonArray list = vanilla(ev);
			boolean hit = false;
			JsonElement e = json.get(ev);
			if (e != null && e.isJsonObject() && e.getAsJsonObject().get("sounds") instanceof JsonArray raw) {
				JsonArray own = new JsonArray();
				for (JsonElement s : raw) {
					JsonObject o = s.isJsonObject() ? s.getAsJsonObject().deepCopy() : s.isJsonPrimitive() ? entry(s.getAsString(), 1f) : null;
					if (o == null || !o.has("name")) continue;
					o.addProperty("name", o.get("name").getAsString().replaceFirst("^minecraft:", ""));
					own.add(o);
				}
				JsonElement rep = e.getAsJsonObject().get("replace");
				if (rep != null && rep.isJsonPrimitive() && rep.getAsBoolean()) {
					hit = !own.equals(list);
					list = own;
				} else {
					list.addAll(own);
				}
			}
			for (JsonElement s : list) {
				String p = file(s.getAsJsonObject());
				if (p != null && src.has(p)) hit = true;
			}
			if (hit && !list.isEmpty()) out.put(ev, list);
		}
		return out;
	}

	private static JsonObject json(PackSource src) {
		if (!src.has(JSON)) return new JsonObject();
		try {
			return JsonParser.parseString(new String(src.read(JSON), StandardCharsets.UTF_8)).getAsJsonObject();
		} catch (Exception e) {
			System.err.println("[Para Styles] sounds.json nicht lesbar: " + src.name + " (" + e.getMessage() + ")");
			return new JsonObject();
		}
	}

	/** Pfad der Sound-Datei ab Pack-Wurzel; null, wenn der Eintrag auf ein anderes Event zeigt. */
	public static String file(JsonObject sound) {
		if (isEvent(sound)) return null;
		return PackScanner.refPath(sound.get("name").getAsString(), "sounds/", ".ogg");
	}

	public static boolean isEvent(JsonObject sound) {
		return sound.has("type") && "event".equals(sound.get("type").getAsString());
	}

	/** Dateien im Pack, die zu diesen Sounds gehören (dazu die sounds.json, falls das Pack eine hat). */
	static Set<String> files(PackSource src, Map<String, JsonArray> events) {
		Set<String> out = new LinkedHashSet<>();
		for (JsonArray l : events.values()) for (JsonElement s : l) {
			String p = file(s.getAsJsonObject());
			if (p != null && src.has(p)) out.add(p);
		}
		if (src.has(JSON)) out.add(JSON);
		return out;
	}

	/** Eigener Ablageort im ParasStyles-Pack: random/break.ogg würde sonst auch jedes kaputte Werkzeug ändern. */
	public static String target(Cats.SoundCat cat, String packPath) {
		String n = packPath.substring("assets/".length(), packPath.length() - ".ogg".length());
		return "paras/" + cat.id().substring(4) + "/" + n.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9/._-]", "_");
	}
}
