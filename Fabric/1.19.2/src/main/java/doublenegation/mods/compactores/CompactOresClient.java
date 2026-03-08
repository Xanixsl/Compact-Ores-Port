package doublenegation.mods.compactores;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;

/**
 * Client-side entrypoint for Fabric.
 */
@Environment(EnvType.CLIENT)
public class CompactOresClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        // Register key bindings
        KeyBindingHelper.registerKeyBinding(KeyBindings.ORE_CONFIG_KEY);

        // Client tick handler
        ClientTickEvents.END_CLIENT_TICK.register(KeyBindings::onClientTick);
    }
}
