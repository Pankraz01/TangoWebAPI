package eu.pankraz01.tangowebapi.neoforge;

import net.neoforged.fml.common.Mod;

import eu.pankraz01.tangowebapi.TangoWebAPI;

@Mod(TangoWebAPI.MOD_ID)
public final class TangoWebAPINeoForge {
    public TangoWebAPINeoForge() {
        // Run our common setup.
        TangoWebAPI.init();
    }
}
