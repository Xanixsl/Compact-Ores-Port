package doublenegation.mods.compactores;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.event.TickEvent;
import org.lwjgl.glfw.GLFW;

/**
 * Registers a keybind ("Ore Configuration") in Minecraft's Controls menu.
 * When pressed, opens the {@link OreConfigScreen}.
 *
 * Default key: K  (under category "Compact Ores Port")
 */
public class KeyBindings {

    public static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(
            ResourceLocation.fromNamespaceAndPath(CompactOres.MOD_ID, "compactores"));
    public static final String KEY_ORE_CONFIG = "key.compactores.ore_config";

    public static final KeyMapping ORE_CONFIG_KEY = new KeyMapping(
            KEY_ORE_CONFIG,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_K,
            CATEGORY
    );

    /** Register the keybind on the MOD bus. */
    public static void registerKeyMappings(RegisterKeyMappingsEvent event) {
        event.register(ORE_CONFIG_KEY);
    }

    /** Client tick handler — check for key press (registered on Post bus). */
    public static void onClientTick(TickEvent.ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;

        // Deferred creative tab rebuild (after hot-reload, when level is ready)
        if (CompactOres.needsCreativeTabRebuild && mc.level != null) {
            try {
                CompactOres.rebuildCreativeTab();
            } catch (Exception ignored) {}
        }

        if (mc.screen != null) return; // Don't open if another screen is active

        while (ORE_CONFIG_KEY.consumeClick()) {
            mc.setScreen(new OreConfigScreen(null));
        }
    }
}
