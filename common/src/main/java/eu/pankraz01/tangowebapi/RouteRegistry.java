package eu.pankraz01.tangowebapi;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

public final class RouteRegistry {
    private final Map<String, Map<HttpMethod, RouteHandler>> routes = new ConcurrentHashMap<>();
    private final Map<String, String> routeOwners = new ConcurrentHashMap<>();
    private final List<PrefixRoute> prefixRoutes = new CopyOnWriteArrayList<>();

    public void register(String modId, HttpMethod method, String path, RouteHandler handler) {
        if (handler == null || method == null) {
            throw new IllegalArgumentException("Route handler and method must not be null");
        }
        String normalizedPath = normalize(modId, path);
        Map<HttpMethod, RouteHandler> handlers = routes.computeIfAbsent(normalizedPath, unused -> new ConcurrentHashMap<>());
        RouteHandler existing = handlers.putIfAbsent(method, handler);
        if (existing != null) {
            throw new IllegalStateException("Route already registered for " + method + " " + normalizedPath);
        }
        routeOwners.putIfAbsent(normalizedPath, stripSlashes(modId));
        TangoWebAPI.logger().info(() -> "Registered route " + method + " " + normalizedPath);
    }

    public Optional<RouteHandler> find(HttpMethod method, String rawPath) {
        if (method == null) {
            return Optional.empty();
        }
        String normalizedPath = normalizeIncoming(rawPath);
        Map<HttpMethod, RouteHandler> handlers = routes.get(normalizedPath);
        if (handlers == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(handlers.get(method));
    }

    public String registerPrefix(String modId, HttpMethod method, String pathPrefix, RouteHandler handler) {
        if (handler == null || method == null) {
            throw new IllegalArgumentException("Route handler and method must not be null");
        }
        String normalizedPrefix = normalize(modId, pathPrefix);
        for (PrefixRoute route : prefixRoutes) {
            if (route.method == method && route.pathPrefix.equals(normalizedPrefix)) {
                throw new IllegalStateException("Prefix route already registered for " + method + " " + normalizedPrefix);
            }
        }
        prefixRoutes.add(new PrefixRoute(normalizedPrefix, method, handler, stripSlashes(modId)));
        TangoWebAPI.logger().info(() -> "Registered prefix route " + method + " " + normalizedPrefix + "/*");
        return normalizedPrefix;
    }

    public Optional<PrefixRoute> findPrefix(HttpMethod method, String rawPath) {
        String normalizedPath = normalizeIncoming(rawPath);
        PrefixRoute bestMatch = null;
        for (PrefixRoute route : prefixRoutes) {
            if (route.method != method) {
                continue;
            }
            if (normalizedPath.startsWith(route.pathPrefix)) {
                if (bestMatch == null || route.pathPrefix.length() > bestMatch.pathPrefix.length()) {
                    bestMatch = route;
                }
            }
        }
        return Optional.ofNullable(bestMatch);
    }

    public String normalizePath(String modId, String path) {
        return normalize(modId, path);
    }

    public List<RegisteredRoute> listRoutes() {
        List<RegisteredRoute> result = new ArrayList<>();
        for (Map.Entry<String, Map<HttpMethod, RouteHandler>> entry : routes.entrySet()) {
            List<HttpMethod> methods = new ArrayList<>(entry.getValue().keySet());
            methods.sort(Comparator.comparing(Enum::name));
            result.add(new RegisteredRoute(routeOwners.getOrDefault(entry.getKey(), ""), entry.getKey(), methods));
        }
        for (PrefixRoute route : prefixRoutes) {
            List<HttpMethod> methods = new ArrayList<>();
            methods.add(route.method);
            result.add(new RegisteredRoute(route.modId, route.pathPrefix + "/*", methods));
        }
        result.sort(Comparator.comparing(RegisteredRoute::path));
        return result;
    }

    public record RegisteredRoute(String modId, String path, List<HttpMethod> methods) {
    }
    public record PrefixRoute(String pathPrefix, HttpMethod method, RouteHandler handler, String modId) {
    }

    private String normalize(String modId, String path) {
        String mod = stripSlashes(modId == null ? "" : modId.trim());
        String cleanPath = stripSlashes(path == null ? "" : path.trim());

        StringBuilder builder = new StringBuilder();
        builder.append('/');
        if (!mod.isEmpty()) {
            builder.append(mod);
        }
        if (!cleanPath.isEmpty()) {
            if (builder.charAt(builder.length() - 1) != '/') {
                builder.append('/');
            }
            builder.append(cleanPath);
        }
        String normalized = builder.toString();
        if (normalized.endsWith("/") && normalized.length() > 1) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized;
    }

    private String normalizeIncoming(String rawPath) {
        String path = rawPath == null || rawPath.isEmpty() ? "/" : rawPath;
        if (path.endsWith("/") && path.length() > 1) {
            path = path.substring(0, path.length() - 1);
        }
        return path;
    }

    private String stripSlashes(String value) {
        String result = value == null ? "" : value;
        while (result.startsWith("/")) {
            result = result.substring(1);
        }
        while (result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }
}
