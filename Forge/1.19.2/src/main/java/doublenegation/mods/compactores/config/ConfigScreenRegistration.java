package doublenegation.mods.compactores.config;

import doublenegation.mods.compactores.CompactOres;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;

/**
 * Registers the in-game config screen with Forge's mod menu.
 * When the player clicks "Config" for Compact Ores in the mod list,
 * this opens {@link CompactOresConfigScreen}.
 */
@Mod.EventBusSubscriber(modid = CompactOres.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public class ConfigScreenRegistration {

    public static void register() {
        ModLoadingContext.get().registerExtensionPoint(
                ConfigScreenHandler.ConfigScreenFactory.class,
                () -> new ConfigScreenHandler.ConfigScreenFactory(
                        (mc, parentScreen) -> new CompactOresConfigScreen(parentScreen)
                )
        );
    }
}
