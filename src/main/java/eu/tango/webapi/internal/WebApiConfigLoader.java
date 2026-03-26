package eu.tango.webapi.internal;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import eu.tango.webapi.api.HttpMethod;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class WebApiConfigLoader {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final String ROOT_DIRECTORY_NAME = "tangos-webapi";
    private static final String FILE_NAME = "webapi.json";

    private WebApiConfigLoader() {
    }

    public static WebApiConfig load(Logger logger) {
        Path gameConfigDir = FabricLoader.getInstance().getConfigDir();
        Path rootDir = gameConfigDir.resolve(ROOT_DIRECTORY_NAME);
        WebApiConfig defaults = WebApiConfig.defaults(rootDir);
        Path configFile = rootDir.resolve(FILE_NAME);

        ensureDirectories(defaults, logger);
        ensureDefaultConfigFile(configFile, defaults, logger);

        try (Reader reader = Files.newBufferedReader(configFile)) {
            RawConfig rawConfig = GSON.fromJson(reader, RawConfig.class);
            if (rawConfig == null) {
                logger.warn("Config file {} is empty, using defaults.", configFile.toAbsolutePath());
                return defaults;
            }
            return merge(defaults, rawConfig, logger);
        } catch (Exception exception) {
            logger.warn("Failed to parse {}, using defaults.", configFile.toAbsolutePath(), exception);
            return defaults;
        }
    }

    private static void ensureDirectories(WebApiConfig defaults, Logger logger) {
        try {
            Files.createDirectories(defaults.configDir());
            Files.createDirectories(defaults.sslDir());
            Files.createDirectories(defaults.staticDir());
        } catch (IOException exception) {
            logger.warn("Failed to create config directories under {}", defaults.configDir().toAbsolutePath(), exception);
        }
    }

    private static void ensureDefaultConfigFile(Path configFile, WebApiConfig defaults, Logger logger) {
        if (Files.exists(configFile)) {
            return;
        }
        try (Writer writer = Files.newBufferedWriter(configFile)) {
            GSON.toJson(toRaw(defaults), writer);
            logger.info("Created default Tangos WebAPI config at {}", configFile.toAbsolutePath());
        } catch (IOException exception) {
            logger.warn("Failed to create default config file {}", configFile.toAbsolutePath(), exception);
        }
    }

    private static WebApiConfig merge(WebApiConfig defaults, RawConfig raw, Logger logger) {
        boolean enabled = raw.enabled != null ? raw.enabled : defaults.enabled();

        WebApiConfig.Runtime runtime = defaults.runtime();
        if (raw.runtime != null) {
            runtime = new WebApiConfig.Runtime(
                    raw.runtime.dedicated != null ? raw.runtime.dedicated : defaults.runtime().dedicated(),
                    raw.runtime.integrated != null ? raw.runtime.integrated : defaults.runtime().integrated()
            );
        }

        WebApiConfig.Server server = defaults.server();
        if (raw.server != null) {
            int port = raw.server.port != null ? raw.server.port : defaults.server().port();
            if (port < 1 || port > 65535) {
                logger.warn("Configured port {} is invalid, using default {}.", port, defaults.server().port());
                port = defaults.server().port();
            }
            long maxRequestBytes = raw.server.maxRequestBytes != null ? raw.server.maxRequestBytes : defaults.server().maxRequestBytes();
            if (maxRequestBytes < 1) {
                logger.warn("Configured maxRequestBytes {} is invalid, using default {}.", maxRequestBytes, defaults.server().maxRequestBytes());
                maxRequestBytes = defaults.server().maxRequestBytes();
            }
            server = new WebApiConfig.Server(
                    nonBlank(raw.server.host, defaults.server().host()),
                    port,
                    maxRequestBytes
            );
        }

        WebApiConfig.Routing routing = defaults.routing();
        if (raw.routing != null) {
            routing = new WebApiConfig.Routing(
                    nonBlank(raw.routing.dynamicBaseTemplate, defaults.routing().dynamicBaseTemplate()),
                    nonBlank(raw.routing.staticBaseTemplate, defaults.routing().staticBaseTemplate()),
                    raw.routing.enforceWhitelist != null ? raw.routing.enforceWhitelist : defaults.routing().enforceWhitelist()
            );
        }

        WebApiConfig.Ssl ssl = defaults.ssl();
        if (raw.ssl != null) {
            WebApiConfig.Pem pem = defaults.ssl().pem();
            if (raw.ssl.pem != null) {
                pem = new WebApiConfig.Pem(
                        nonBlank(raw.ssl.pem.certFile, defaults.ssl().pem().certFile()),
                        nonBlank(raw.ssl.pem.keyFile, defaults.ssl().pem().keyFile()),
                        raw.ssl.pem.keyPassword != null ? raw.ssl.pem.keyPassword : defaults.ssl().pem().keyPassword()
                );
            }

            WebApiConfig.Keystore keystore = defaults.ssl().keystore();
            if (raw.ssl.keystore != null) {
                keystore = new WebApiConfig.Keystore(
                        nonBlank(raw.ssl.keystore.file, defaults.ssl().keystore().file()),
                        nonBlank(raw.ssl.keystore.passwordEnv, defaults.ssl().keystore().passwordEnv()),
                        nonBlank(raw.ssl.keystore.type, defaults.ssl().keystore().type()),
                        raw.ssl.keystore.alias != null ? raw.ssl.keystore.alias : defaults.ssl().keystore().alias()
                );
            }

            ssl = new WebApiConfig.Ssl(
                    raw.ssl.enabled != null ? raw.ssl.enabled : defaults.ssl().enabled(),
                    nonBlank(raw.ssl.mode, defaults.ssl().mode()),
                    raw.ssl.strict != null ? raw.ssl.strict : defaults.ssl().strict(),
                    pem,
                    keystore
            );
        }

        List<WebApiConfig.RouteDefinition> routes = new ArrayList<>();
        if (raw.routes != null) {
            for (RawRoute route : raw.routes) {
                if (route == null) {
                    continue;
                }
                WebApiConfig.RouteKind kind = WebApiConfig.RouteKind.from(route.kind);
                HttpMethod method = HttpMethod.from(route.method);
                if (kind == null || method == null || route.modId == null || route.modId.isBlank()) {
                    logger.warn("Skipping invalid route entry in config: modId='{}', kind='{}', method='{}'",
                            route.modId, route.kind, route.method);
                    continue;
                }
                String relativePath = nonBlank(route.relativePath, "/");
                boolean routeEnabled = route.enabled == null || route.enabled;
                routes.add(new WebApiConfig.RouteDefinition(route.modId.trim(), kind, method, relativePath, routeEnabled));
            }
        }
        if (routes.isEmpty()) {
            routes = defaults.routes();
        }

        return new WebApiConfig(
                enabled,
                runtime,
                server,
                routing,
                ssl,
                routes,
                defaults.configDir(),
                defaults.sslDir(),
                defaults.staticDir()
        );
    }

    private static RawConfig toRaw(WebApiConfig config) {
        RawConfig raw = new RawConfig();
        raw.enabled = config.enabled();

        raw.runtime = new RawRuntime();
        raw.runtime.dedicated = config.runtime().dedicated();
        raw.runtime.integrated = config.runtime().integrated();

        raw.server = new RawServer();
        raw.server.host = config.server().host();
        raw.server.port = config.server().port();
        raw.server.maxRequestBytes = config.server().maxRequestBytes();

        raw.routing = new RawRouting();
        raw.routing.dynamicBaseTemplate = config.routing().dynamicBaseTemplate();
        raw.routing.staticBaseTemplate = config.routing().staticBaseTemplate();
        raw.routing.enforceWhitelist = config.routing().enforceWhitelist();

        raw.ssl = new RawSsl();
        raw.ssl.enabled = config.ssl().enabled();
        raw.ssl.mode = config.ssl().mode();
        raw.ssl.strict = config.ssl().strict();

        raw.ssl.pem = new RawPem();
        raw.ssl.pem.certFile = config.ssl().pem().certFile();
        raw.ssl.pem.keyFile = config.ssl().pem().keyFile();
        raw.ssl.pem.keyPassword = config.ssl().pem().keyPassword();

        raw.ssl.keystore = new RawKeystore();
        raw.ssl.keystore.file = config.ssl().keystore().file();
        raw.ssl.keystore.passwordEnv = config.ssl().keystore().passwordEnv();
        raw.ssl.keystore.type = config.ssl().keystore().type();
        raw.ssl.keystore.alias = config.ssl().keystore().alias();

        raw.routes = new ArrayList<>();
        for (WebApiConfig.RouteDefinition route : config.routes()) {
            RawRoute rawRoute = new RawRoute();
            rawRoute.modId = route.modId();
            rawRoute.kind = route.kind().name();
            rawRoute.method = route.method().name();
            rawRoute.relativePath = route.relativePath();
            rawRoute.enabled = route.enabled();
            raw.routes.add(rawRoute);
        }
        return raw;
    }

    private static String nonBlank(String value, String fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        return value.trim();
    }

    private static final class RawConfig {
        Boolean enabled;
        RawRuntime runtime;
        RawServer server;
        RawRouting routing;
        RawSsl ssl;
        List<RawRoute> routes;
    }

    private static final class RawRuntime {
        Boolean dedicated;
        Boolean integrated;
    }

    private static final class RawServer {
        String host;
        Integer port;
        Long maxRequestBytes;
    }

    private static final class RawRouting {
        String dynamicBaseTemplate;
        String staticBaseTemplate;
        Boolean enforceWhitelist;
    }

    private static final class RawSsl {
        Boolean enabled;
        String mode;
        Boolean strict;
        RawPem pem;
        RawKeystore keystore;
    }

    private static final class RawPem {
        String certFile;
        String keyFile;
        String keyPassword;
    }

    private static final class RawKeystore {
        String file;
        String passwordEnv;
        String type;
        String alias;
    }

    private static final class RawRoute {
        String modId;
        String kind;
        String method;
        String relativePath;
        Boolean enabled;
    }
}
