package de.paras.styles.core;

import java.util.ArrayList;
import java.util.List;

/** Die Haupt-Reiter (ITEMS) und welche Dateien aus einem Texture Pack dazugehören. */
public final class Cats {
	private Cats() {}

	public enum Kind { CRYSTAL, ANCHOR, BLOCK, ITEM, GLINT, SKY, SOUND, HUD, GUI, DESTROY, SHIELD }

	/**
	 * @param files  Texturen relativ zu assets/minecraft/ (die erste vorhandene wird für die Vorschau genutzt)
	 * @param models Item-Namen, deren Modell-Dateien (models/item/x.json, items/x.json) mitkopiert werden;
	 *               mit "/" (z. B. "block/fire_floor0") ein Block-Modell
	 * @param items  Item-IDs, für die "Größe in der Hand" gilt
	 */
	public record Cat(String id, String name, String icon, Kind kind, List<String> files, List<String> models, List<String> items) {}

	private static final String T = "textures/";

	/** E-Gaps: Minecraft selbst hat dafür kein eigenes Bild (nimmt das vom Gapple), viele Packs aber schon. */
	public static final String EGAPS = "egaps";
	public static final String GAPPLE_PNG = T + "item/golden_apple.png", EGAP_PNG = T + "item/enchanted_golden_apple.png";

	/** Crystals im Inventar und in der Hand. "crystals" selbst ist nur der platzierte Crystal. */
	public static final String INF_CRYSTALS = "infcrystals";

	/** Block-Modelle vom Feuer (manche Low-Fire-Packs ändern die). Mit "/" = Block-Modell statt Item. */
	public static final List<String> FIRE_MODELS = List.of(
			"block/fire_floor0", "block/fire_floor1", "block/fire_side0", "block/fire_side1", "block/fire_side_alt0",
			"block/fire_side_alt1", "block/fire_up0", "block/fire_up1", "block/fire_up_alt0", "block/fire_up_alt1",
			"block/soul_fire_floor0", "block/soul_fire_floor1", "block/soul_fire_side0", "block/soul_fire_side1",
			"block/soul_fire_side_alt0", "block/soul_fire_side_alt1", "block/soul_fire_up0", "block/soul_fire_up1",
			"block/soul_fire_up_alt0", "block/soul_fire_up_alt1");

	public static final List<Cat> MAIN = List.of(
			new Cat("crystals", "Crystals", "minecraft:end_crystal", Kind.CRYSTAL,
					List.of(T + "entity/end_crystal/end_crystal.png", T + "entity/end_crystal/end_crystal_beam.png"),
					List.of(), List.of()),
			new Cat(INF_CRYSTALS, "Inf-Crystals", "minecraft:end_crystal", Kind.ITEM,
					List.of(T + "item/end_crystal.png"), List.of("end_crystal"), List.of("minecraft:end_crystal")),
			new Cat("pearls", "Perlen", "minecraft:ender_pearl", Kind.ITEM,
					List.of(T + "item/ender_pearl.png"), List.of("ender_pearl"), List.of("minecraft:ender_pearl")),
			new Cat("totems", "Totems", "minecraft:totem_of_undying", Kind.ITEM,
					List.of(T + "item/totem_of_undying.png"), List.of("totem_of_undying"), List.of("minecraft:totem_of_undying")),
			new Cat("gapples", "Gapples", "minecraft:golden_apple", Kind.ITEM,
					List.of(T + "item/golden_apple.png"), List.of("golden_apple"), List.of("minecraft:golden_apple")),
			new Cat(EGAPS, "E-Gaps", "minecraft:enchanted_golden_apple", Kind.ITEM,
					List.of(EGAP_PNG), List.of("enchanted_golden_apple"), List.of("minecraft:enchanted_golden_apple")),
			new Cat("xp", "XP-Flaschen", "minecraft:experience_bottle", Kind.ITEM,
					List.of(T + "item/experience_bottle.png"), List.of("experience_bottle"), List.of("minecraft:experience_bottle")),
			new Cat("obsidian", "Obsidian", "minecraft:obsidian", Kind.BLOCK,
					List.of(T + "block/obsidian.png"), List.of(), List.of("minecraft:obsidian")),
			new Cat("anchors", "Anchors", "minecraft:respawn_anchor", Kind.ANCHOR,
					List.of(T + "block/respawn_anchor_top.png", T + "block/respawn_anchor_side4.png", T + "block/respawn_anchor_top_off.png",
							T + "block/respawn_anchor_side0.png", T + "block/respawn_anchor_side1.png", T + "block/respawn_anchor_side2.png",
							T + "block/respawn_anchor_side3.png", T + "block/respawn_anchor_bottom.png"),
					// eigene Block-Modelle + Blockstate der Packs mitnehmen (viele Anchor-Packs nutzen eigene Modelle/Texturnamen)
					List.of("bs:respawn_anchor", "block/respawn_anchor_0", "block/respawn_anchor_1", "block/respawn_anchor_2",
							"block/respawn_anchor_3", "block/respawn_anchor_4", "respawn_anchor"),
					List.of("minecraft:respawn_anchor")),
			new Cat("glowstone", "Glowstone", "minecraft:glowstone", Kind.BLOCK,
					List.of(T + "block/glowstone.png"), List.of(), List.of("minecraft:glowstone")),
			new Cat("cobwebs", "Cobwebs", "minecraft:cobweb", Kind.ITEM,
					List.of(T + "block/cobweb.png"), List.of(), List.of("minecraft:cobweb")),
			new Cat("windcharges", "Wind Charges", "minecraft:wind_charge", Kind.ITEM,
					List.of(T + "item/wind_charge.png", T + "entity/projectiles/wind_charge.png"), List.of("wind_charge"), List.of("minecraft:wind_charge")),
			new Cat("maces", "Maces", "minecraft:mace", Kind.ITEM,
					List.of(T + "item/mace.png"), List.of("mace"), List.of("minecraft:mace")),
			// Schild: Entity-Texturen (neuer + alter Pfad), Item-Bilder und Modelle. Banner-Muster (entity/shield/*) kommen beim Scan dazu.
			new Cat("shield", "Schilde", "minecraft:shield", Kind.SHIELD,
					List.of(T + "entity/shield/shield_base_nopattern.png", T + "entity/shield/shield_base.png",
							T + "entity/shield_base_nopattern.png", T + "entity/shield_base.png",
							T + "item/shield.png", T + "item/shield_blocking.png"),
					List.of("shield", "shield_blocking"), List.of("minecraft:shield")),
			new Cat("fire", "Feuer", "minecraft:flint_and_steel", Kind.ITEM,
					List.of(T + "block/fire_0.png", T + "block/fire_1.png", T + "block/soul_fire_0.png", T + "block/soul_fire_1.png"),
					FIRE_MODELS, List.of()),
			new Cat("destroy", "Abbau-Animation", "minecraft:iron_pickaxe", Kind.DESTROY,
					java.util.stream.IntStream.range(0, 10).mapToObj(i -> T + "block/destroy_stage_" + i + ".png").toList(),
					List.of(), List.of())
	);

	private static final String E = T + "environment/";

	/** EXTRAS: Armor Glint und Skies (komplette Himmel; aus Packs + eigene von Para Styles). */
	public static final List<Cat> EXTRA = List.of(
			new Cat("glint", "Armor Glint", "minecraft:enchanted_book", Kind.GLINT,
					List.of(T + "misc/enchanted_glint_armor.png", T + "misc/enchanted_glint_item.png", T + "misc/enchanted_item_glint.png"),
					List.of(), List.of()),
			new Cat("hotbar", "Hotbar", "minecraft:chest", Kind.HUD,
					List.of(T + "gui/sprites/hud/hotbar.png", T + "gui/sprites/hud/hotbar_selection.png",
							T + "gui/sprites/hud/hotbar_offhand_left.png", T + "gui/sprites/hud/hotbar_offhand_right.png",
							T + "gui/sprites/hud/hotbar_attack_indicator_background.png",
							T + "gui/sprites/hud/hotbar_attack_indicator_progress.png", T + "gui/widgets.png"),
					List.of(), List.of()),
			new Cat("gui_inventory", "Inventar", "minecraft:crafting_table", Kind.GUI,
					List.of(T + "gui/container/inventory.png"), List.of(), List.of()),
			new Cat("gui_chest", "Kisten", "minecraft:chest", Kind.GUI,
					List.of(T + "gui/container/generic_54.png", T + "gui/container/shulker_box.png"), List.of(), List.of()),
			new Cat("gui_anvil", "Amboss", "minecraft:anvil", Kind.GUI,
					List.of(T + "gui/container/anvil.png", T + "gui/sprites/container/anvil/error.png",
							T + "gui/sprites/container/anvil/text_field.png", T + "gui/sprites/container/anvil/text_field_disabled.png"),
					List.of(), List.of()),
			new Cat("sky", "Skies", "minecraft:sunflower", Kind.SKY,
					List.of(E + "celestial/sun.png", E + "sun.png", E + "celestial/moon/full_moon.png", E + "celestial/moon/waning_gibbous.png",
							E + "celestial/moon/third_quarter.png", E + "celestial/moon/waning_crescent.png", E + "celestial/moon/new_moon.png",
							E + "celestial/moon/waxing_crescent.png", E + "celestial/moon/first_quarter.png", E + "celestial/moon/waxing_gibbous.png",
							E + "moon_phases.png", E + "clouds.png", E + "end_sky.png", E + "celestial/end_flash.png"),
					List.of(), List.of())
	);

	/** Ordner für komplette Skyboxen (OptiFine/MCPatcher, FabricSkyBoxes, Nuit). Laufen mit Nuit (+ Nuit Interop). */
	public static final List<String> SKYBOX_DIRS = List.of("assets/minecraft/optifine/sky/", "assets/minecraft/mcpatcher/sky/",
			"assets/fabricskyboxes/", "assets/nuit/");

	/** Sounds: welcher Reiter welche Minecraft-Sound-Events ersetzt. */
	public record SoundCat(String id, String name, String icon, List<String> events) {}

	public static final List<SoundCat> SOUNDS = List.of(
			new SoundCat("snd:hit", "Hit-Sounds", "minecraft:iron_sword", List.of("entity.player.attack.strong",
					"entity.player.attack.weak", "entity.player.attack.crit", "entity.player.attack.knockback",
					"entity.player.attack.sweep", "entity.player.attack.nodamage")),
			new SoundCat("snd:shield_break", "Shield-Break", "minecraft:shield", List.of("item.shield.break")),
			new SoundCat("snd:shield_block", "Shield-Block", "minecraft:shield", List.of("item.shield.block")),
			new SoundCat("snd:totem", "Totem-Pop", "minecraft:totem_of_undying", List.of("item.totem.use")),
			new SoundCat("snd:click", "GUI-Klick", "minecraft:stone_button", List.of("ui.button.click"))
	);

	public static SoundCat sound(String id) {
		for (SoundCat c : SOUNDS) if (c.id().equals(id)) return c;
		return null;
	}

	/** Alle Dateien (relativ zu assets/minecraft/), die schon zu einem festen Reiter gehören. */
	public static List<String> claimed() {
		List<String> l = new ArrayList<>();
		for (Cat c : MAIN) l.addAll(c.files());
		for (Cat c : EXTRA) l.addAll(c.files());
		return l;
	}

	public static List<Cat> all() {
		List<Cat> l = new ArrayList<>(MAIN);
		l.addAll(EXTRA);
		return l;
	}

	public static Cat byId(String id) {
		for (Cat c : MAIN) if (c.id().equals(id)) return c;
		for (Cat c : EXTRA) if (c.id().equals(id)) return c;
		return null;
	}

	/** Anzeigename eines Reiters (auch für Sounds und Extras-Blöcke). */
	public static String name(String key) {
		if (key.equals(PackScanner.REST)) return "Rest vom Pack";
		if (key.equals("x:item/enchanted_book")) return "Verzauberte Bücher";
		if (key.startsWith("x:")) return pretty(key.substring(2));
		Cat c = byId(key);
		if (c != null) return c.name();
		SoundCat sc = sound(key);
		return sc != null ? sc.name() : key;
	}

	public static String icon(String key) {
		Cat c = byId(key);
		if (c != null) return c.icon();
		SoundCat sc = sound(key);
		return sc != null ? sc.icon() : "";
	}

	/** "block/diamond_ore" -> "Diamond Ore" */
	public static String pretty(String key) {
		String n = key.substring(key.lastIndexOf('/') + 1);
		StringBuilder sb = new StringBuilder();
		for (String p : n.split("_")) {
			if (p.isEmpty()) continue;
			if (sb.length() > 0) sb.append(' ');
			sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1));
		}
		return sb.toString();
	}
}
