package eu.tango.webapi.api;

import eu.tango.webapi.internal.RouteRegistry;
import eu.tango.webapi.internal.WebApiConfig;
import eu.tango.webapi.internal.WebApiConfigLoader;
import eu.tango.webapi.internal.WebServerEngine;
import net.fabricmc.api.EnvType;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.atomic.AtomicBoolean;

public final class TangosWebApi {
    private static final Logger LOGGER = LoggerFactory.getLogger("tangos-webapi");
    private static final AtomicBoolean BOOTSTRAPPED = new AtomicBoolean(false);
    private static final RouteRegistry ROUTES = new RouteRegistry(LOGGER);

    private static volatile WebApiConfig config;
    private static volatile WebServerEngine serverEngine;
    private static volatile boolean shutdownHookRegistered;

    private TangosWebApi() {
    }

    public static void bootstrap() {
        if (!BOOTSTRAPPED.compareAndSet(false, true)) {
            return;
        }

        config = WebApiConfigLoader.load(LOGGER);
        ROUTES.applyConfig(config);
        startIfEnabledForEnvironment();
        registerShutdownHook();
    }

    public static RouteRegistrationResult registerRoute(
            String modId,
            HttpMethod method,
            String relativePath,
            RouteHandler handler
    ) {
        ensureBootstrap();
        if (config == null) {
            return RouteRegistrationResult.NOT_INITIALIZED;
        }
        return ROUTES.registerDynamic(modId, method, relativePath, handler);
    }

    public static RouteRegistrationResult registerStaticSite(
            String modId,
            String relativePrefix,
            StaticSiteSpec staticSiteSpec
    ) {
        ensureBootstrap();
        if (config == null) {
            return RouteRegistrationResult.NOT_INITIALIZED;
        }
        return ROUTES.registerStatic(modId, relativePrefix, staticSiteSpec);
    }

    public static boolean isBootstrapped() {
        return BOOTSTRAPPED.get();
    }

    public static boolean isRunning() {
        WebServerEngine local = serverEngine;
        return local != null && local.isRunning();
    }

    private static void startIfEnabledForEnvironment() {
        WebApiConfig loaded = config;
        if (loaded == null) {
            LOGGER.warn("Tangos WebAPI config is not loaded, webserver will not start.");
            return;
        }
        if (!loaded.enabled()) {
            LOGGER.info("Tangos WebAPI is disabled in config.");
            return;
        }
        if (!isRuntimeEnabled(loaded)) {
            LOGGER.info("Tangos WebAPI runtime mode is disabled for current environment.");
            return;
        }

        WebServerEngine existing = serverEngine;
        if (existing != null) {
            existing.stop();
        }

        WebServerEngine created = new WebServerEngine(loaded, ROUTES, LOGGER);
        created.start();
        serverEngine = created;
    }

    private static void stopServer() {
        WebServerEngine existing = serverEngine;
        if (existing != null) {
            existing.stop();
            serverEngine = null;
        }
    }

    private static boolean isRuntimeEnabled(WebApiConfig webApiConfig) {
        EnvType envType = FabricLoader.getInstance().getEnvironmentType();
        if (envType == EnvType.SERVER) {
            return webApiConfig.runtime().dedicated();
        }
        return webApiConfig.runtime().integrated();
    }

    private static synchronized void registerShutdownHook() {
        if (shutdownHookRegistered) {
            return;
        }
        Runtime.getRuntime().addShutdownHook(new Thread(TangosWebApi::stopServer, "tangos-webapi-shutdown"));
        shutdownHookRegistered = true;
    }

    private static void ensureBootstrap() {
        if (!BOOTSTRAPPED.get()) {
            bootstrap();
        }
    }
}
