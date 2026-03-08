package doublenegation.mods.compactores;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Client-side setup.
 *
 * Texture generation is now handled by {@link CompactOreResourceGen}, which
 * writes PNG files into the on-disk resource pack during mod construction.
 * The block atlas picks them up automatically during resource loading —
 * no dynamic texture registration is needed.
 */
@OnlyIn(Dist.CLIENT)
public class CompactOreClientSetup {

    private static final Logger LOGGER = LogManager.getLogger();

    /**
     * Called during resource reload; currently a no-op because textures are
     * served by the on-disk resource pack.
     */
    public static void registerTextures() {
        LOGGER.info("Compact Ores Port: Textures are provided by the generated resource pack");
    }

    public static void onResourceReload(RegisterClientReloadListenersEvent event) {
        // Nothing to do — textures live in the resource pack on disk.
    }
}
