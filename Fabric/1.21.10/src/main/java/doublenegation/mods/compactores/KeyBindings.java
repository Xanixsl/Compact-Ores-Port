package doublenegation.mods.compactores;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.glfw.GLFW;

/**
 * Keybind for opening the Ore Configuration screen.
 * Default key: K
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

    /** Called from ClientTickEvents.END_CLIENT_TICK */
    public static void onClientTick(Minecraft mc) {
        if (mc.player == null) return;

        if (CompactOres.needsCreativeTabRebuild && mc.level != null) {
            try {
                CompactOres.rebuildCreativeTab();
            } catch (Exception ignored) {}
        }

        if (mc.screen != null) return;

        while (ORE_CONFIG_KEY.consumeClick()) {
            mc.setScreen(new OreConfigScreen(null));
        }
    }
}
