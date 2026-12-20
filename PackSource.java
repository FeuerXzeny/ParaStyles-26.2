package de.paras.styles.core;

import java.io.Closeable;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Lesezugriff auf ein Texture Pack - egal ob ZIP oder Ordner. Pfade immer mit "/" und ab der Pack-Wurzel. */
public abstract class PackSource implements Closeable {
	public final Path path;
	public final String name;
	/** Falls das Pack in der ZIP noch in einem Unterordner liegt (z. B. "MeinPack/"). */
	protected String prefix = "";

	protected PackSource(Path path) {
		this.path = path;
		this.name = path.getFileName().toString();
	}

	public abstract Set<String> files();
	public abstract byte[] read(String rel) throws IOException;

	public boolean has(String rel) { return files().contains(rel); }

	public static PackSource open(Path p) throws IOException {
		if (Files.isDirectory(p)) return new Dir(p);
		return new Zip(p);
	}

	/** Müll-Dateien vom Mac ("__MACOSX/", "._datei.png") und andere versteckte Dateien ignorieren. */
	public static boolean junk(String f) {
		if (f.startsWith("__MACOSX/") || f.contains("/__MACOSX/")) return true;
		for (String part : f.split("/")) if (part.startsWith(".")) return true;
		return false;
	}

	/** Ist das überhaupt ein Texture Pack (pack.mcmeta vorhanden)? */
	public boolean valid() { return has("pack.mcmeta"); }

	static final class Zip extends PackSource {
		private final ZipFile zip;
		private final Set<String> files = new LinkedHashSet<>();

		Zip(Path p) throws IOException {
			super(p);
			zip = new ZipFile(p.toFile());
			List<String> all = new ArrayList<>();
			Enumeration<? extends ZipEntry> en = zip.entries();
			while (en.hasMoreElements()) {
				ZipEntry e = en.nextElement();
				if (!e.isDirectory() && !junk(e.getName().replace('\\', '/'))) all.add(e.getName().replace('\\', '/'));
			}
			// pack.mcmeta finden (ganz oben oder eine Ebene tiefer)
			String best = null;
			for (String f : all) {
				if (f.equals("pack.mcmeta")) { best = ""; break; }
				if (f.endsWith("/pack.mcmeta") && f.indexOf('/') == f.length() - "/pack.mcmeta".length()) best = f.substring(0, f.length() - "pack.mcmeta".length());
			}
			prefix = best == null ? "" : best;
			for (String f : all) if (f.startsWith(prefix)) files.add(f.substring(prefix.length()));
		}

		@Override public Set<String> files() { return files; }

		@Override public byte[] read(String rel) throws IOException {
			ZipEntry e = zip.getEntry(prefix + rel);
			if (e == null) throw new IOException("fehlt: " + rel);
			try (var in = zip.getInputStream(e)) { return in.readAllBytes(); }
		}

		@Override public void close() throws IOException { zip.close(); }
	}

	static final class Dir extends PackSource {
		private final Set<String> files = new LinkedHashSet<>();

		Dir(Path p) throws IOException {
			super(p);
			try (Stream<Path> s = Files.walk(p)) {
				s.filter(Files::isRegularFile).map(f -> p.relativize(f).toString().replace('\\', '/')).filter(f -> !junk(f)).forEach(files::add);
			}
		}

		@Override public Set<String> files() { return files; }
		@Override public byte[] read(String rel) throws IOException { return Files.readAllBytes(path.resolve(rel)); }
		@Override public void close() {}
	}
}
