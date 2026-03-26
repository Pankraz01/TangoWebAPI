package eu.tango.webapi.internal;

import eu.tango.webapi.api.HttpMethod;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public record WebApiConfig(
        boolean enabled,
        Runtime runtime,
        Server server,
        Routing routing,
        Ssl ssl,
        List<RouteDefinition> routes,
        Path configDir,
        Path sslDir,
        Path staticDir
) {
    public WebApiConfig {
        routes = Collections.unmodifiableList(new ArrayList<>(routes));
    }

    public static WebApiConfig defaults(Path configDir) {
        Path sslDir = configDir.resolve("ssl");
        Path staticDir = configDir.resolve("static");
        return new WebApiConfig(
                true,
                new Runtime(true, false),
                new Server("127.0.0.1", 8080, 1_048_576L),
                new Routing("/api/{modid}", "/web/{modid}", true),
                new Ssl(
                        false,
                        "PEM",
                        false,
                        new Pem("ssl/cert.pem", "ssl/key.pem", ""),
                        new Keystore("ssl/server.p12", "TANGOS_WEBAPI_KEYSTORE_PASSWORD", "PKCS12", "")
                ),
                defaultRoutes(),
                configDir,
                sslDir,
                staticDir
        );
    }

    private static List<RouteDefinition> defaultRoutes() {
        List<RouteDefinition> routes = new ArrayList<>();
        routes.add(new RouteDefinition("examplemod", RouteKind.DYNAMIC, HttpMethod.GET, "/status", true));
        routes.add(new RouteDefinition("examplemod", RouteKind.STATIC, HttpMethod.GET, "/", true));
        return routes;
    }

    public record Runtime(boolean dedicated, boolean integrated) {
    }

    public record Server(String host, int port, long maxRequestBytes) {
    }

    public record Routing(String dynamicBaseTemplate, String staticBaseTemplate, boolean enforceWhitelist) {
    }

    public record Ssl(boolean enabled, String mode, boolean strict, Pem pem, Keystore keystore) {
    }

    public record Pem(String certFile, String keyFile, String keyPassword) {
    }

    public record Keystore(String file, String passwordEnv, String type, String alias) {
    }

    public record RouteDefinition(String modId, RouteKind kind, HttpMethod method, String relativePath, boolean enabled) {
    }

    public enum RouteKind {
        DYNAMIC,
        STATIC;

        public static RouteKind from(String raw) {
            if (raw == null || raw.isBlank()) {
                return null;
            }
            try {
                return RouteKind.valueOf(raw.trim().toUpperCase());
            } catch (IllegalArgumentException ignored) {
                return null;
            }
        }
    }
}
