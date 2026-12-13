package doublenegation.mods.compactores.compat.jade;

import doublenegation.mods.compactores.CompactOreBlock;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;

/**
 * Jade plugin entry point.
 * <p>
 * Registered only for {@link CompactOreBlock}; the provider is optional and only loaded
 * when Jade is present. Nothing in the mod core references Jade.
 */
@WailaPlugin
public final class CompactOresJadePlugin implements IWailaPlugin {

    @Override
    public void registerClient(IWailaClientRegistration registration) {
        registration.registerBlockComponent(CompactOreJadeProvider.INSTANCE, CompactOreBlock.class);
    }
}
