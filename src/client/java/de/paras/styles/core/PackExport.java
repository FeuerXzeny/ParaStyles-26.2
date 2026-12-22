package de.paras.styles.core;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Preset-Export: Zielordner (Desktop/Downloads) finden und ein fertiges Texture Pack als ZIP schreiben. */
public final class PackExport {
	private PackExport() {}

	public static final String FOLDER = "Para Styles Export";

	/** Desktop oder Downloads - auch wenn der Ordner verschoben wurde oder in OneDrive liegt. */
	public static Path userDir(boolean downloads) {
		Path home = Path.of(System.getProperty("user.home"));
		String name = downloads ? "Downloads" : "Desktop";
		if (System.getProperty("os.name", "").toLowerCase().contains("win")) {
			Path reg = fromRegistry(downloads ? "{374DE290-123F-4565-9164-39C4925E467B}" : "Desktop");
			if (reg != null && Files.isDirectory(reg)) return reg;
			String one = System.getenv("OneDrive");
			if (one != null && Files.isDirectory(Path.of(one, name))) return Path.of(one, name);
		}
		Path p = home.resolve(name);
		return Files.isDirectory(p) ? p : home;
	}

	private static Path fromRegistry(String value) {
		try {
			Process pr = new ProcessBuilder("reg", "query",
					"HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Explorer\\User Shell Folders", "/v", value)
					.redirectErrorStream(true).start();
			pr.getOutputStream().close();
			String cs = System.getProperty("stdout.encoding", System.getProperty("native.encoding", "UTF-8"));
			String out = new String(pr.getInputStream().readAllBytes(), java.nio.charset.Charset.forName(cs));
			for (String line : out.split("\\R")) {
				int i = line.indexOf("_SZ");
				if (i < 0 || !line.contains(value)) continue;
				String v = line.substring(i + 3).trim();
				java.util.regex.Matcher m = java.util.regex.Pattern.compile("%([^%]+)%").matcher(v);
				v = m.replaceAll(r -> java.util.regex.Matcher.quoteReplacement(String.valueOf(System.getenv(r.group(1)))));
				return Path.of(v);
			}
		} catch (Exception ignored) { // dann die üblichen Ordner probieren
		}
		return null;
	}

	/** Preset-Name -> Dateiname, den Windows erlaubt. */
	public static String fileName(String name) {
		String n = name.replaceAll("§.", "").replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").trim().replaceAll("[. ]+$", "");
		if (n.isEmpty()) n = "Preset";
		if (n.matches("(?i)(con|prn|aux|nul|com\\d|lpt\\d)(\\..*)?")) n = "_" + n;
		return n;
	}

	/** Packt den Ordner als ZIP. Vorhandene Dateien werden nie überschrieben ("Name (2).zip"). */
	public static Path zip(Path dir, Path targetDir, String name) throws IOException {
		Files.createDirectories(targetDir);
		Path tmp = Files.createTempFile(targetDir, "export", ".tmp");
		try {
			try (OutputStream os = Files.newOutputStream(tmp);
					ZipOutputStream zip = new ZipOutputStream(os, StandardCharsets.UTF_8); Stream<Path> s = Files.walk(dir)) {
				List<Path> files = s.filter(Files::isRegularFile).sorted().toList();
				for (Path f : files) {
					zip.putNextEntry(new ZipEntry(dir.relativize(f).toString().replace('\\', '/')));
					Files.copy(f, zip);
					zip.closeEntry();
				}
			}
			Path out = targetDir.resolve(name + ".zip");
			for (int i = 2; Files.exists(out); i++) out = targetDir.resolve(name + " (" + i + ").zip");
			return Files.move(tmp, out, StandardCopyOption.ATOMIC_MOVE);
		} finally {
			Files.deleteIfExists(tmp);
		}
	}
}