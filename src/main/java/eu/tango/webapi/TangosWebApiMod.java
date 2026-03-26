package eu.tango.webapi;

import eu.tango.webapi.api.TangosWebApi;
import net.fabricmc.api.ModInitializer;

public final class TangosWebApiMod implements ModInitializer {
    @Override
    public void onInitialize() {
        TangosWebApi.bootstrap();
    }
}
