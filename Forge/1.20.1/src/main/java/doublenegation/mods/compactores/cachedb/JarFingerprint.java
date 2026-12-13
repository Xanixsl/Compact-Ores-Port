package doublenegation.mods.compactores.cachedb;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Cheap, deterministic content fingerprint for a mod JAR (or exploded mod
 * directory).
 * <p>
 * It hashes the central-directory metadata (entry name + CRC + size) of the
 * namespace's {@code assets/<modid>/} and {@code data/<modid>/} entries. That
 * detects a changed build without decompressing or reading every byte, and it
 * is only computed for mods whose version/JAR metadata already changed.
 */
public final class JarFingerprint {

    private JarFingerprint() {}

    public static String of(Path jar, String modId) {
        if (jar == null) return null;
        try {
            if (Files.isDirectory(jar)) return ofDirectory(jar);
            if (!Files.isRegularFile(jar)) return null;
            return ofZip(jar, modId);
        } catch (Throwable t) {
            try {
                long size = Files.size(jar);
                long mtime = Files.getLastModifiedTime(jar).toMillis();
                return "meta:" + size + ":" + mtime;
            } catch (Throwable ignored) {
                return null;
            }
        }
    }

    private static String ofZip(Path jar, String modId) throws IOException {
        List<String> namespaceLines = new ArrayList<>();
        List<String> allLines = new ArrayList<>();
        String assetPrefix = modId == null ? null : "assets/" + modId + "/";
        String dataPrefix = modId == null ? null : "data/" + modId + "/";
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry e = entries.nextElement();
                String name = e.getName();
                String line = name + "|" + e.getCrc() + "|" + e.getSize();
                allLines.add(line);
                if (assetPrefix != null && (name.startsWith(assetPrefix) || name.startsWith(dataPrefix))) {
                    namespaceLines.add(line);
                }
            }
        }
        List<String> chosen = namespaceLines.isEmpty() ? allLines : namespaceLines;
        Collections.sort(chosen);
        return "sha1:" + sha1(chosen);
    }

    private static String ofDirectory(Path dir) throws IOException {
        List<String> lines = new ArrayList<>();
        try (var stream = Files.walk(dir)) {
            stream.filter(Files::isRegularFile).forEach(p -> {
                String rel = dir.relativize(p).toString().replace('\\', '/');
                try {
                    lines.add(rel + "|" + Files.size(p) + "|" + Files.getLastModifiedTime(p).toMillis());
                } catch (IOException ignored) {
                    // unreadable entry: skip rather than abort the whole fingerprint
                }
            });
        }
        Collections.sort(lines);
        return "dir-sha1:" + sha1(lines);
    }

    private static String sha1(List<String> lines) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            for (String line : lines) md.update(line.getBytes(StandardCharsets.UTF_8));
            byte[] digest = md.digest();
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (Exception e) {
            return "fallback:" + Integer.toHexString(lines.hashCode());
        }
    }
}
