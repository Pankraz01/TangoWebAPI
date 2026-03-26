package eu.tango.webapi.internal;

import eu.tango.webapi.api.RequestContext;
import eu.tango.webapi.api.StaticSiteSpec;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

public final class StaticAssetResolver {
    private final String modId;
    private final Path overrideRoot;
    private final String jarRoot;
    private final Logger logger;

    public StaticAssetResolver(String modId, StaticSiteSpec spec, Path defaultStaticRoot, Logger logger) {
        this.modId = modId;
        this.logger = logger;
        this.overrideRoot = resolveOverrideRoot(modId, spec, defaultStaticRoot);
        this.jarRoot = resolveJarRoot(modId, spec);
    }

    public void serve(RequestContext context, String routePrefix) throws IOException {
        String requestPath = normalizePath(context.path());
        String prefix = normalizePath(routePrefix);
        String relative = "";
        if (requestPath.length() > prefix.length()) {
            relative = requestPath.substring(prefix.length());
        }
        while (relative.startsWith("/")) {
            relative = relative.substring(1);
        }
        relative = URLDecoder.decode(relative, StandardCharsets.UTF_8);
        if (relative.isBlank()) {
            relative = "index.html";
        }

        Path safeRelative = toSafeRelativePath(relative);
        if (safeRelative == null) {
            context.sendText(403, "Forbidden");
            return;
        }

        if (tryServeOverride(context, safeRelative)) {
            return;
        }

        if (tryServeJarResource(context, safeRelative)) {
            return;
        }

        context.sendText(404, "Not Found");
    }

    private boolean tryServeOverride(RequestContext context, Path safeRelative) throws IOException {
        Path root = overrideRoot.toAbsolutePath().normalize();
        if (!Files.exists(root)) {
            return false;
        }
        Path target = root.resolve(safeRelative).normalize();
        if (!target.startsWith(root)) {
            context.sendText(403, "Forbidden");
            return true;
        }
        if (Files.isDirectory(target)) {
            target = target.resolve("index.html");
        }
        if (!Files.isRegularFile(target)) {
            return false;
        }
        byte[] bytes = Files.readAllBytes(target);
        context.sendBytes(200, contentTypeFor(target.getFileName().toString()), bytes);
        return true;
    }

    private boolean tryServeJarResource(RequestContext context, Path safeRelative) throws IOException {
        String normalizedRelative = safeRelative.toString().replace('\\', '/');
        String[] candidates;
        if (normalizedRelative.endsWith("/index.html") || normalizedRelative.endsWith("index.html")) {
            candidates = new String[]{normalizedRelative};
        } else {
            candidates = new String[]{normalizedRelative, normalizedRelative + "/index.html"};
        }

        for (String candidate : candidates) {
            String resourcePath = (jarRoot + "/" + candidate).replace("//", "/");
            try (InputStream stream = StaticAssetResolver.class.getClassLoader().getResourceAsStream(resourcePath)) {
                if (stream == null) {
                    continue;
                }
                byte[] bytes = stream.readAllBytes();
                context.sendBytes(200, contentTypeFor(candidate), bytes);
                return true;
            } catch (IOException exception) {
                logger.warn("Failed to read static resource '{}' for mod '{}'", resourcePath, modId, exception);
                context.sendText(500, "Internal Server Error");
                return true;
            }
        }
        return false;
    }

    private static Path resolveOverrideRoot(String modId, StaticSiteSpec spec, Path defaultStaticRoot) {
        Path configured = spec.overrideDirectory();
        if (configured == null) {
            return defaultStaticRoot.resolve(modId);
        }
        if (configured.isAbsolute()) {
            return configured;
        }
        return defaultStaticRoot.resolve(configured);
    }

    private static String resolveJarRoot(String modId, StaticSiteSpec spec) {
        String configured = spec.jarAssetRoot();
        if (configured == null || configured.isBlank()) {
            configured = "assets/{modid}/web";
        }
        String replaced = configured.replace("{modid}", modId).replace('\\', '/');
        while (replaced.startsWith("/")) {
            replaced = replaced.substring(1);
        }
        while (replaced.endsWith("/")) {
            replaced = replaced.substring(0, replaced.length() - 1);
        }
        return replaced;
    }

    private static Path toSafeRelativePath(String relative) {
        Path path = Path.of(relative).normalize();
        if (path.isAbsolute()) {
            return null;
        }
        for (Path segment : path) {
            if ("..".equals(segment.toString())) {
                return null;
            }
        }
        return path;
    }

    private static String normalizePath(String rawPath) {
        if (rawPath == null || rawPath.isBlank()) {
            return "/";
        }
        String path = rawPath.trim().replace('\\', '/');
        if (!path.startsWith("/")) {
            path = "/" + path;
        }
        while (path.contains("//")) {
            path = path.replace("//", "/");
        }
        if (path.length() > 1 && path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        return path;
    }

    private static String contentTypeFor(String filename) {
        String name = filename.toLowerCase(Locale.ROOT);
        if (name.endsWith(".html") || name.endsWith(".htm")) return "text/html; charset=utf-8";
        if (name.endsWith(".js")) return "application/javascript; charset=utf-8";
        if (name.endsWith(".css")) return "text/css; charset=utf-8";
        if (name.endsWith(".json")) return "application/json; charset=utf-8";
        if (name.endsWith(".svg")) return "image/svg+xml";
        if (name.endsWith(".png")) return "image/png";
        if (name.endsWith(".jpg") || name.endsWith(".jpeg")) return "image/jpeg";
        if (name.endsWith(".gif")) return "image/gif";
        if (name.endsWith(".webp")) return "image/webp";
        if (name.endsWith(".txt")) return "text/plain; charset=utf-8";
        return "application/octet-stream";
    }
}
