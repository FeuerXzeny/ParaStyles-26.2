package de.paras.styles;

import de.paras.styles.core.Cats;
import de.paras.styles.core.PackScanner;
import de.paras.styles.core.Painted;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * Presets als Code zum Teilen. Im Code steht nur, WELCHE Styles gewählt sind (Packname + Prüfsumme) - die Packs selbst
 * muss der andere haben. Selbst gemalte Bilder stecken mit drin.
 * Codes kommen von fremden Leuten: alles wird begrenzt und geprüft, Dateipfade aus dem Code werden nie benutzt.
 */
public final class PresetCode {
	private PresetCode() {}

	public static final String PREFIX = "PARAS1-";
	private static final Pattern CODE = Pattern.compile("PARAS1-([A-Za-z0-9_-]+)");
	private static final int MAX_CODE = 400_000, MAX_RAW = 1_000_000, MAX_PAINTED = 100_000;

	/** skipped = gemalte Styles, die zu groß für den Code sind. */
	public record Made(String code, int skipped) {}

	/** missing = Packs, die hier fehlen; other = Packs, die es hier nur in einer anderen Version gibt. */
	public record Loaded(StyleConfig.Preset preset, Set<String> missing, Set<String> other) {}

	// ------------------------------------------------------------ Erstellen

	public static Made create(StyleConfig.Preset p) throws IOException {
		Map<String, String> left = new LinkedHashMap<>(p.chosen);
		ByteArrayOutputStream bo = new ByteArrayOutputStream();
		DataOutputStream o = new DataOutputStream(bo);
		o.writeUTF(p.name);

		// Gemaltes zuerst herausnehmen: die Bilder kommen direkt in den Code
		List<PackScanner.Style> painted = new ArrayList<>();
		int size = 0, skipped = 0;
		for (Map.Entry<String, String> e : p.chosen.entrySet()) {
			PackScanner.Style st = StyleStore.find(e.getKey(), e.getValue());
			if (st == null || st.paintedFile == null) continue;
			left.remove(e.getKey());
			long n = Files.size(Path.of(st.paintedFile));
			if (st.paintedExtra != null) for (String[] x : st.paintedExtra) n += Files.size(Path.of(x[1]));
			if (size + n > MAX_PAINTED) { skipped++; continue; }
			size += (int) n;
			painted.add(st);
		}

		// Ganzes Pack (fast) komplett gewählt? Dann reicht der Packname statt hunderter Einträge
		String base = null;
		int best = 3;
		for (Map.Entry<String, List<PackScanner.Style>> e : StyleStore.byPack().entrySet()) {
			int score = 0;
			for (Map.Entry<String, String> b : ids(e.getValue()).entrySet()) {
				String c = p.chosen.get(b.getKey());
				if (c == null) score--; else if (c.equals(b.getValue())) score++;
			}
			if (score > best) { best = score; base = e.getKey(); }
		}
		o.writeBoolean(base != null);
		if (base != null) {
			List<PackScanner.Style> l = StyleStore.byPack().get(base);
			List<String> removed = new ArrayList<>();
			for (Map.Entry<String, String> b : ids(l).entrySet()) {
				if (!p.chosen.containsKey(b.getKey())) removed.add(b.getKey());
				else left.remove(b.getKey(), b.getValue());
			}
			o.writeUTF(base);
			o.writeInt(fingerprint(l));
			o.writeShort(removed.size());
			for (String k : removed) o.writeUTF(k);
		}

		// Rest einzeln, nach Pack sortiert
		Map<String, Map<String, Integer>> groups = new LinkedHashMap<>();
		for (Map.Entry<String, String> e : left.entrySet()) {
			int cut = e.getValue().lastIndexOf('|');
			if (cut < 0) continue;
			try {
				int hash = (int) Long.parseLong(e.getValue().substring(cut + 1), 16);
				groups.computeIfAbsent(e.getValue().substring(0, cut), k -> new LinkedHashMap<>()).put(e.getKey(), hash);
			} catch (NumberFormatException ignored) {
			}
		}
		o.writeShort(groups.size());
		for (Map.Entry<String, Map<String, Integer>> g : groups.entrySet()) {
			o.writeUTF(g.getKey());
			o.writeShort(g.getValue().size());
			for (Map.Entry<String, Integer> e : g.getValue().entrySet()) { o.writeUTF(e.getKey()); o.writeInt(e.getValue()); }
		}

		o.writeShort(p.hand.size());
		for (Map.Entry<String, Float> e : p.hand.entrySet()) { o.writeUTF(e.getKey()); o.writeByte(Math.round(e.getValue() * 20)); }

		o.writeShort(painted.size());
		for (PackScanner.Style st : painted) {
			o.writeUTF(st.key);
			o.writeUTF(st.pack.substring(Painted.PREFIX.length()));
			o.writeBoolean(st.sym);
			int n = st.paintedExtra == null ? 0 : st.paintedExtra.size();
			o.writeShort(n + 1);
			image(o, st.preview, st.paintedFile);
			for (int i = 0; i < n; i++) image(o, st.paintedExtra.get(i)[0], st.paintedExtra.get(i)[1]);
		}

		Deflater d = new Deflater(Deflater.BEST_COMPRESSION);
		d.setInput(bo.toByteArray());
		d.finish();
		ByteArrayOutputStream z = new ByteArrayOutputStream();
		byte[] buf = new byte[8192];
		while (!d.finished()) z.write(buf, 0, d.deflate(buf));
		d.end();
		return new Made(PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(z.toByteArray()), skipped);
	}

	private static void image(DataOutputStream o, String path, String file) throws IOException {
		byte[] b = Files.readAllBytes(Path.of(file));
		o.writeUTF(path);
		o.writeInt(b.length);
		o.write(b);
	}

	/** Reiter -> Style-ID, genau so, wie der Packs-Knopf das Pack übernimmt. */
	private static Map<String, String> ids(List<PackScanner.Style> l) {
		Map<String, String> m = new LinkedHashMap<>();
		for (PackScanner.Style st : l) m.put(st.key, st.id());
		return m;
	}

	/** Prüfsumme über den Inhalt eines ganzen Packs (der Dateiname zählt nicht). */
	private static int fingerprint(List<PackScanner.Style> l) {
		Map<String, Long> m = new TreeMap<>();
		for (PackScanner.Style st : l) m.put(st.key, st.hash);
		CRC32 crc = new CRC32();
		for (Map.Entry<String, Long> e : m.entrySet()) crc.update((e.getKey() + "=" + e.getValue() + "\n").getBytes(StandardCharsets.UTF_8));
		return (int) crc.getValue();
	}

	// ------------------------------------------------------------ Einlesen

	/** Liest einen Code. Wirft IOException, wenn keiner drinsteht oder er kaputt ist. */
	public static Loaded read(String text) throws IOException {
		if (text == null || text.length() > MAX_CODE) throw new IOException("kein Code");
		Matcher m = CODE.matcher(text);
		if (!m.find()) throw new IOException("kein Code");
		byte[] raw;
		try {
			raw = unpack(m.group(1));
		} catch (IOException e) { // vielleicht mit Zeilenumbrüchen kopiert
			Matcher m2 = CODE.matcher(text.replaceAll("\\s+", ""));
			if (!m2.find()) throw e;
			raw = unpack(m2.group(1));
		}
		try {
			return parse(new DataInputStream(new ByteArrayInputStream(raw)));
		} catch (RuntimeException e) {
			throw new IOException("kaputt", e);
		}
	}

	private static byte[] unpack(String b64) throws IOException {
		Inflater inf = new Inflater();
		try {
			inf.setInput(Base64.getUrlDecoder().decode(b64));
			ByteArrayOutputStream bo = new ByteArrayOutputStream();
			byte[] buf = new byte[8192];
			while (!inf.finished()) {
				int n = inf.inflate(buf);
				if (n == 0 && !inf.finished()) throw new IOException("unvollständig");
				bo.write(buf, 0, n);
				if (bo.size() > MAX_RAW) throw new IOException("zu groß");
			}
			return bo.toByteArray();
		} catch (IllegalArgumentException | java.util.zip.DataFormatException e) {
			throw new IOException("kaputt", e);
		} finally {
			inf.end();
		}
	}

	private record Art(String key, String name, boolean sym, List<String> paths, List<byte[]> images) {}

	private static Loaded parse(DataInputStream in) throws IOException {
		StyleConfig.Preset p = new StyleConfig.Preset();
		Set<String> missing = new LinkedHashSet<>(), other = new LinkedHashSet<>();
		p.name = clean(in.readUTF());
		p.time = System.currentTimeMillis();
		if (in.readBoolean()) {
			String pack = in.readUTF();
			int fp = in.readInt();
			Set<String> removed = new LinkedHashSet<>();
			for (int i = in.readUnsignedShort(); i > 0; i--) removed.add(in.readUTF());
			List<PackScanner.Style> l = StyleStore.byPack().get(pack);
			if (l == null || fingerprint(l) != fp) {
				List<PackScanner.Style> same = null;
				for (List<PackScanner.Style> x : StyleStore.byPack().values()) if (fingerprint(x) == fp) { same = x; break; }
				if (same != null) l = same;                               // gleiches Pack, anderer Dateiname
				else if (l != null) other.add(StyleStore.cleanName(pack)); // gleicher Name, anderer Inhalt
			}
			if (l == null) missing.add(StyleStore.cleanName(pack));
			else for (Map.Entry<String, String> e : ids(l).entrySet()) if (!removed.contains(e.getKey())) p.chosen.put(e.getKey(), e.getValue());
		}
		for (int g = in.readUnsignedShort(); g > 0; g--) {
			String pack = in.readUTF();
			for (int i = in.readUnsignedShort(); i > 0; i--) {
				String key = in.readUTF();
				long hash = in.readInt() & 0xFFFFFFFFL;
				PackScanner.Style st = StyleStore.match(key, pack, hash);
				if (key.equals("crystals") && (st == null || st.hash != hash)) { // Code von vor 1.7.15: das Inf-Bild steckte mit drin
					PackScanner.Style inf = StyleStore.match(Cats.INF_CRYSTALS, pack, hash);
					if (inf != null) {
						p.chosen.putIfAbsent(Cats.INF_CRYSTALS, inf.id());
						if (st == null) continue;
					}
				}
				if (st == null) missing.add(StyleStore.cleanName(pack));
				else if (st.hash != hash) other.add(StyleStore.cleanName(pack));
				// Fehlt es, bleibt die ID stehen: mit dem Pack im Ordner (und neuem Scan) klappt es dann
				p.chosen.put(key, st != null ? st.id() : pack + "|" + Long.toHexString(hash));
			}
		}
		for (int i = in.readUnsignedShort(); i > 0; i--) {
			String key = in.readUTF();
			if (key.equals("crystals")) key = Cats.INF_CRYSTALS; // Code von vor 1.7.15
			p.hand.put(key, Math.max(0.3f, Math.min(2f, in.readUnsignedByte() / 20f)));
		}
		// Erst alles lesen und prüfen, dann speichern: ein kaputter Code soll keine halben Dateien hinterlassen
		List<Art> art = new ArrayList<>();
		for (int i = in.readUnsignedShort(); i > 0; i--) {
			Art a = new Art(in.readUTF(), in.readUTF(), in.readBoolean(), new ArrayList<>(), new ArrayList<>());
			if (Cats.byId(a.key) == null && !a.key.matches("x:(block|item)/[a-z0-9_.-]+")) throw new IOException("kaputt");
			int n = in.readUnsignedShort();
			if (n < 1 || n > 64) throw new IOException("kaputt");
			for (int j = 0; j < n; j++) {
				String path = in.readUTF();
				int len = in.readInt();
				if (len < 0 || len > MAX_PAINTED) throw new IOException("kaputt");
				byte[] b = in.readNBytes(len);
				if (b.length != len || path.contains("..") || !path.matches("assets/[a-z0-9_.-]+/textures/[a-z0-9_./-]+\\.png") || !Painted.validPng(b))
					throw new IOException("kaputt");
				a.paths.add(path);
				a.images.add(b);
			}
			art.add(a);
		}
		for (Art a : art) {
			long hash = Painted.hash(a.images);
			PackScanner.Style st = own(a.key, hash);
			if (st == null) {
				Painted.importRaw(a.key, a.name, a.paths, a.images, a.sym);
				StyleStore.refreshOwn(a.key);
				st = own(a.key, hash);
			}
			if (st != null) p.chosen.put(a.key, st.id());
		}
		return new Loaded(p, missing, other);
	}

	/** Schon vorhandener gemalter Style mit genau diesem Inhalt (denselben Code zweimal laden macht nichts doppelt). */
	private static PackScanner.Style own(String key, long hash) {
		for (PackScanner.Style st : StyleStore.forKey(key)) if (st.paintedFile != null && st.hash == hash) return st;
		return null;
	}

	private static String clean(String name) {
		String n = name.replaceAll("§.?|\\p{Cntrl}", "").trim();
		if (n.length() > 24) n = n.substring(0, 24).trim();
		return n.isEmpty() ? "Preset" : n;
	}
}
