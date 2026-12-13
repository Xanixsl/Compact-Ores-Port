package doublenegation.mods.compactores.cachedb;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.function.Supplier;

/**
 * JSON read/write helpers for the ore database.
 * <ul>
 *   <li>Reads never throw: a corrupt file is quarantined and an empty value is
 *       returned so startup always continues.</li>
 *   <li>Writes are atomic (temp file in the same directory + atomic move) so a
 *       crash can never leave a half-written database behind.</li>
 * </ul>
 */
public final class CacheJson {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private CacheJson() {}

    @SuppressWarnings("unchecked")
    public static <T> T read(Path file, Type type, Supplier<T> fallback) {
        if (file == null || !Files.exists(file)) return fallback.get();
        try {
            String json = Files.readString(file, StandardCharsets.UTF_8);
            if (json.isBlank()) return fallback.get();
            Object value = GSON.fromJson(json, type);
            return value != null ? (T) value : fallback.get();
        } catch (Exception e) {
            quarantine(file, e);
            return fallback.get();
        }
    }

    public static boolean write(Path file, Object data) {
        if (file == null) return false;
        Path parent = file.toAbsolutePath().getParent();
        Path tmp = null;
        try {
            if (parent != null) Files.createDirectories(parent);
            String json = GSON.toJson(data);
            try {
                tmp = Files.createTempFile(parent, file.getFileName().toString() + ".", ".tmp");
            } catch (Exception e) {
                tmp = parent != null ? parent.resolve(file.getFileName() + ".tmp") : file.resolveSibling(file.getFileName() + ".tmp");
            }
            Files.writeString(tmp, json, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
            moveAtomically(tmp, file);
            return true;
        } catch (IOException e) {
            LOGGER.error("Failed to write {}: {}", file, e.toString());
            if (tmp != null) {
                try { Files.deleteIfExists(tmp); } catch (IOException ignored) {}
            }
            return false;
        }
    }

    private static void moveAtomically(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static void quarantine(Path file, Exception cause) {
        try {
            String backupName = file.getFileName() + ".corrupt-" + LocalDateTime.now().format(STAMP);
            Path backup = file.resolveSibling(backupName);
            Files.move(file, backup, StandardCopyOption.REPLACE_EXISTING);
            LOGGER.warn("Corrupt cache file {} ({}); backed up to {} and starting from an empty value",
                    file, cause.toString(), backup.getFileName());
        } catch (Exception e) {
            LOGGER.warn("Corrupt cache file {} ({}) and could not back it up: {}",
                    file, cause.toString(), e.toString());
        }
    }
}
