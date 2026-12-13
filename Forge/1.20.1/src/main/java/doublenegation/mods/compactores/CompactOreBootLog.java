package doublenegation.mods.compactores;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.StartupMessageManager;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.fml.loading.progress.ProgressMeter;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Live, loading-screen friendly progress reporting.
 * <p>
 * Forge's early display renders the two newest {@code StartupMessageManager}
 * messages and up to two progress bars. We feed it short, ASCII-safe stage
 * lines and keep our own bar updated while the mod scans/disables/generates
 * resources. This is the supported way for a mod to show progress during the
 * Forge loading window, without mixins or an external window.
 */
public final class CompactOreBootLog {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final int TOTAL_STEPS = 8;

    private static volatile ProgressMeter bar;
    private static volatile int step;
    private static volatile boolean finished;

    private CompactOreBootLog() {}

    private static boolean client() {
        try {
            return FMLEnvironment.dist == Dist.CLIENT;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Start the dedicated progress bar and announce the first stage. */
    public static synchronized void start(String status) {
        if (!client()) return;
        finished = false;
        step = 0;
        try {
            bar = StartupMessageManager.addProgressBar("Compact Ores", TOTAL_STEPS);
            if (bar != null) {
                bar.setAbsolute(0);
                bar.label(safe(status));
            }
            message(status);
        } catch (Throwable t) {
            LOGGER.debug("Compact Ores: early display progress unavailable", t);
        }
    }

    /** Advance the progress bar and publish the new live stage. */
    public static synchronized void stage(String status) {
        if (!client()) return;
        step = Math.min(TOTAL_STEPS - 1, step + 1);
        try {
            if (bar != null) {
                bar.setAbsolute(step);
                bar.label(safe(status));
            }
            message(status);
        } catch (Throwable t) {
            LOGGER.debug("Compact Ores: early display stage update failed", t);
        }
    }

    /** Publish an extra live line without advancing the bar. */
    public static synchronized void message(String status) {
        if (!client()) return;
        try {
            StartupMessageManager.addModMessage("[Compact Ores] " + safe(status));
        } catch (Throwable t) {
            LOGGER.debug("Compact Ores: early display message failed", t);
        }
    }

    /** Mark the bar complete; the Forge window closes it automatically. */
    public static synchronized void finish(String status) {
        if (!client() || finished) return;
        finished = true;
        try {
            if (bar != null) {
                bar.setAbsolute(TOTAL_STEPS);
                bar.label(safe(status));
            }
            message(status);
        } catch (Throwable t) {
            LOGGER.debug("Compact Ores: early display finish failed", t);
        }
    }

    private static String safe(String value) {
        if (value == null || value.isBlank()) return "Starting";
        String ascii = value.replaceAll("[^\\x20-\\x7E]", "?");
        return ascii.length() > 74 ? ascii.substring(0, 73) + "~" : ascii;
    }
}
