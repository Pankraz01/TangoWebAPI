package eu.pankraz01.tangowebapi.fabric;

import net.fabricmc.api.ModInitializer;

import eu.pankraz01.tangowebapi.TangoWebAPI;

public final class TangoWebAPIFabric implements ModInitializer {
    @Override
    public void onInitialize() {
        // This code runs as soon as Minecraft is in a mod-load-ready state.
        // However, some things (like resources) may still be uninitialized.
        // Proceed with mild caution.

        // Run our common setup.
        TangoWebAPI.init();
    }
}
