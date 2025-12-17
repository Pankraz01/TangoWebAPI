package eu.pankraz01.tangowebapi;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;
import java.nio.file.Files;
import java.nio.file.Path;

public final class TangoWebAPI {
    public static final String MOD_ID = "tango-webapi";

    private static final Logger LOGGER = Logger.getLogger("TangoWebAPI");
    private static final WebServerConfig CONFIG = WebServerConfig.load();
    private static final RouteRegistry ROUTES = new RouteRegistry();
    private static final WebServer SERVER = new WebServer(CONFIG, ROUTES);

    private TangoWebAPI() {
    }

    public static void init() {
        registerDemoRoutes();
        SERVER.start();
        Runtime.getRuntime().addShutdownHook(new Thread(SERVER::stop, "tango-webapi-shutdown"));
    }

    public static void registerRoute(String modId, HttpMethod method, String path, RouteHandler handler) {
        ROUTES.register(modId, method, path, handler);
    }

    public static void get(String modId, String path, RouteHandler handler) {
        registerRoute(modId, HttpMethod.GET, path, handler);
    }

    public static void post(String modId, String path, RouteHandler handler) {
        registerRoute(modId, HttpMethod.POST, path, handler);
    }

    public static void serveStatic(String modId, Path directory) {
        serveStatic(modId, "static", directory);
    }

    public static void serveStatic(String modId, String basePath, Path directory) {
        if (modId == null || modId.isBlank()) {
            throw new IllegalArgumentException("modId must not be blank");
        }
        if (directory == null) {
            throw new IllegalArgumentException("directory must not be null");
        }
        String normalizedPrefix = ROUTES.registerPrefix(modId, HttpMethod.GET, basePath, context -> {
            String prefix = ROUTES.normalizePath(modId, basePath);
            String requestPath = context.path();
            String relative = requestPath.length() > prefix.length() ? requestPath.substring(prefix.length()) : "";
            if (relative.startsWith("/")) {
                relative = relative.substring(1);
            }
            if (relative.isEmpty()) {
                relative = "index.html";
            }

            Path root = directory.toAbsolutePath().normalize();
            Path target = root.resolve(relative).normalize();
            if (!target.startsWith(root)) {
                context.sendText(403, "Forbidden");
                return;
            }
            if (Files.isDirectory(target)) {
                target = target.resolve("index.html");
            }
            if (!Files.exists(target) || !Files.isRegularFile(target)) {
                context.sendText(404, "Not found");
                return;
            }
            try {
                byte[] data = Files.readAllBytes(target);
                String contentType = contentTypeFor(target);
                context.sendBytes(200, contentType, data);
            } catch (Exception ex) {
                LOGGER.warning("Failed to serve static file " + target + ": " + ex.getMessage());
                context.sendText(500, "Internal server error");
            }
        });
        LOGGER.info(() -> "Static files for mod " + modId + " mounted at " + normalizedPrefix + "/* from " + directory.toAbsolutePath());
    }

    public static Logger logger() {
        return LOGGER;
    }

    private static void registerDemoRoutes() {
        get(MOD_ID, "/health", context -> {
            String json = """
                    {"status":"ok","message":"TangoWebAPI running","timestamp":%d}
                    """.formatted(Instant.now().toEpochMilli());
            context.sendJson(200, json);
        });

        get(MOD_ID, "/info", context -> {
            Map<String, Object> payload = Map.of(
                    "modId", MOD_ID,
                    "host", CONFIG.host(),
                    "port", CONFIG.port(),
                    "maxRequestBytes", CONFIG.maxRequestBytes()
            );
            StringBuilder builder = new StringBuilder("{");
            builder.append("\"modId\":\"").append(payload.get("modId")).append("\",");
            builder.append("\"host\":\"").append(payload.get("host")).append("\",");
            builder.append("\"port\":").append(payload.get("port")).append(',');
            builder.append("\"maxRequestBytes\":").append(payload.get("maxRequestBytes"));
            builder.append('}');
            context.sendJson(200, builder.toString());
        });

        get(MOD_ID, "/routes", context -> {
            var routes = ROUTES.listRoutes();
            StringBuilder builder = new StringBuilder("{\"routes\":[");
            for (int i = 0; i < routes.size(); i++) {
                var route = routes.get(i);
                builder.append("{\"modId\":\"").append(route.modId()).append("\",");
                builder.append("\"path\":\"").append(route.path()).append("\",");
                builder.append("\"methods\":[");
                List<HttpMethod> methods = route.methods();
                for (int j = 0; j < methods.size(); j++) {
                    builder.append("\"").append(methods.get(j).name()).append("\"");
                    if (j + 1 < methods.size()) {
                        builder.append(',');
                    }
                }
                builder.append("]}");
                if (i + 1 < routes.size()) {
                    builder.append(',');
                }
            }
            builder.append("]}");
            context.sendJson(200, builder.toString());
        });
    }

    private static String contentTypeFor(Path path) {
        String name = path.getFileName().toString().toLowerCase();
        if (name.endsWith(".html") || name.endsWith(".htm")) return "text/html; charset=utf-8";
        if (name.endsWith(".js")) return "application/javascript; charset=utf-8";
        if (name.endsWith(".css")) return "text/css; charset=utf-8";
        if (name.endsWith(".json")) return "application/json; charset=utf-8";
        if (name.endsWith(".png")) return "image/png";
        if (name.endsWith(".jpg") || name.endsWith(".jpeg")) return "image/jpeg";
        if (name.endsWith(".gif")) return "image/gif";
        if (name.endsWith(".svg")) return "image/svg+xml";
        if (name.endsWith(".txt") || name.endsWith(".log")) return "text/plain; charset=utf-8";
        return "application/octet-stream";
    }
}
