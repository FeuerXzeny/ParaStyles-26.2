package de.paras.styles;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import de.paras.styles.core.Cats;
import de.paras.styles.core.PackScanner;
import de.paras.styles.core.PackSounds;
import de.paras.styles.core.PackSource;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractSoundInstance;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.JOrbisAudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.valueproviders.ConstantFloat;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadLocalRandom;

/** Sounds im Menü anhören - auch aus Packs, die gerade gar nicht aktiv sind. */
public final class SoundPreview {
	private SoundPreview() {}

	private static SoundInstance last;

	/** Minecraft-Sound-Event (so, wie es gerade eingestellt ist). */
	public static void event(String event, float pitch) {
		try {
			start(SimpleSoundInstance.forUI(SoundEvent.createVariableRangeEvent(Identifier.parse(event)), pitch, 1.0f));
		} catch (Exception e) {
			StyleStore.status = "Sound nicht abspielbar: " + event;
		}
	}

	/** Sound aus einem Pack; pack = null: der originale von Minecraft (auch wenn gerade ein anderer angewendet ist). */
	public static void play(Cats.SoundCat cat, PackScanner.Style st) {
		Thread t = new Thread(() -> {
			Minecraft mc = Minecraft.getInstance();
			String name = st == null ? "Standard" : StyleStore.cleanName(st.pack);
			try {
				JsonObject sound;
				byte[] ogg = null;
				if (st == null) {
					sound = pick(PackSounds.vanilla(cat.events().get(0)));
				} else {
					try (PackSource src = PackSource.open(StyleStore.packsDir().resolve(st.pack))) {
						Map<String, JsonArray> events = PackSounds.events(src, cat);
						if (events.isEmpty()) throw new IOException("Pack geändert, bitte neu scannen");
						sound = pick(events.values().iterator().next());
						String f = PackSounds.file(sound);
						if (f != null && src.has(f)) ogg = src.read(f);
					}
				}
				float volume = number(sound, "volume"), pitch = number(sound, "pitch");
				if (PackSounds.isEvent(sound)) {
					String ev = sound.get("name").getAsString();
					mc.execute(() -> event(ev, pitch));
					return;
				}
				if (ogg == null) ogg = original(mc, PackSounds.file(sound));
				AudioStream stream = new JOrbisAudioStream(new ByteArrayInputStream(ogg));
				mc.execute(() -> start(new Direct(stream, volume, pitch)));
			} catch (Exception e) {
				System.err.println("[Para Styles] Sound nicht abspielbar: " + name + " (" + e + ")");
				StyleStore.status = "Sound nicht abspielbar: " + name;
			}
		}, "Para Styles Sound");
		t.setDaemon(true);
		t.start();
	}

	private static void start(SoundInstance s) {
		SoundManager m = Minecraft.getInstance().getSoundManager();
		if (last != null) m.stop(last);
		last = s;
		m.play(s);
	}

	private static JsonObject pick(JsonArray a) {
		return a.get(ThreadLocalRandom.current().nextInt(a.size())).getAsJsonObject();
	}

	private static float number(JsonObject o, String k) {
		return o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsFloat() : 1f;
	}

	/** "assets/minecraft/sounds/random/break.ogg" direkt aus Minecraft lesen. */
	private static byte[] original(Minecraft mc, String path) throws IOException {
		String[] p = path.split("/", 3);
		var res = mc.getVanillaPackResources().getResource(PackType.CLIENT_RESOURCES, Identifier.fromNamespaceAndPath(p[1], p[2]));
		if (res == null) throw new IOException("fehlt: " + path);
		try (var in = res.get()) { return in.readAllBytes(); }
	}

	/** Spielt fertige Ogg-Daten über das normale Sound-System (Lautstärke aus den Optionen gilt). */
	private static final class Direct extends AbstractSoundInstance {
		private static final Identifier ID = Identifier.fromNamespaceAndPath(StylesClient.MOD_ID, "preview");
		private final AudioStream stream;

		Direct(AudioStream stream, float volume, float pitch) {
			super(ID, SoundSource.UI, SoundInstance.createUnseededRandom());
			this.stream = stream;
			this.volume = volume;
			this.pitch = pitch;
			this.relative = true;
			this.attenuation = SoundInstance.Attenuation.NONE;
		}

		@Override
		public WeighedSoundEvents resolve(SoundManager manager) {
			this.sound = new Sound(ID, ConstantFloat.of(1f), ConstantFloat.of(1f), 1, Sound.Type.FILE, true, false, 16);
			WeighedSoundEvents w = new WeighedSoundEvents(ID, null);
			w.addSound(this.sound);
			return w;
		}

		@Override
		public CompletableFuture<AudioStream> getAudioStream(SoundBufferLibrary loader, Identifier id, boolean repeat) {
			return CompletableFuture.completedFuture(stream);
		}
	}
}
