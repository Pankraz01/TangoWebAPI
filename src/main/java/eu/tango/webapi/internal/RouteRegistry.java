package eu.tango.webapi.internal;

import eu.tango.webapi.api.HttpMethod;
import eu.tango.webapi.api.RouteHandler;
import eu.tango.webapi.api.RouteRegistrationResult;
import eu.tango.webapi.api.StaticSiteSpec;
import org.slf4j.Logger;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class RouteRegistry {
    private final Logger logger;
    private final Map<RuntimeRouteKey, RouteHandler> dynamicRoutes = new ConcurrentHashMap<>();
    private final Map<RuntimeRouteKey, RouteHandler> staticRoutes = new ConcurrentHashMap<>();
    private final Set<ConfigRouteKey> enabledConfiguredRoutes = ConcurrentHashMap.newKeySet();
    private final Set<ConfigRouteKey> disabledConfiguredRoutes = ConcurrentHashMap.newKeySet();

    private volatile WebApiConfig config;

    public RouteRegistry(Logger logger) {
        this.logger = logger;
    }

    public synchronized void applyConfig(WebApiConfig config) {
        this.config = config;
        enabledConfiguredRoutes.clear();
        disabledConfiguredRoutes.clear();

        for (WebApiConfig.RouteDefinition route : config.routes()) {
            String modId = normalizeModId(route.modId());
            if (modId.isEmpty() || route.method() == null || route.kind() == null) {
                continue;
            }
            String fullPath = route.kind() == WebApiConfig.RouteKind.DYNAMIC
                    ? buildDynamicPath(modId, route.relativePath())
                    : buildStaticPath(modId, route.relativePath());
            ConfigRouteKey key = new ConfigRouteKey(modId, route.kind(), route.method(), fullPath);
            if (route.enabled()) {
                enabledConfiguredRoutes.add(key);
                disabledConfiguredRoutes.remove(key);
            } else {
                disabledConfiguredRoutes.add(key);
                enabledConfiguredRoutes.remove(key);
            }
        }
    }

    public RouteRegistrationResult registerDynamic(String modId, HttpMethod method, String relativePath, RouteHandler handler) {
        WebApiConfig localConfig = config;
        if (localConfig == null) {
            return RouteRegistrationResult.NOT_INITIALIZED;
        }
        if (modId == null || modId.isBlank()) {
            return RouteRegistrationResult.INVALID_MOD_ID;
        }
        if (method == null) {
            return RouteRegistrationResult.INVALID_METHOD;
        }
        if (relativePath == null || relativePath.isBlank()) {
            return RouteRegistrationResult.INVALID_PATH;
        }
        if (handler == null) {
            return RouteRegistrationResult.NULL_HANDLER;
        }

        String normalizedModId = normalizeModId(modId);
        String fullPath = buildDynamicPath(normalizedModId, relativePath);
        ConfigRouteKey configKey = new ConfigRouteKey(normalizedModId, WebApiConfig.RouteKind.DYNAMIC, method, fullPath);
        RuntimeRouteKey runtimeKey = new RuntimeRouteKey(method, fullPath);

        if (localConfig.routing().enforceWhitelist()) {
            if (disabledConfiguredRoutes.contains(configKey)) {
                return RouteRegistrationResult.ROUTE_DISABLED;
            }
            if (!enabledConfiguredRoutes.contains(configKey)) {
                return RouteRegistrationResult.ROUTE_NOT_WHITELISTED;
            }
        }

        RouteHandler existing = dynamicRoutes.putIfAbsent(runtimeKey, handler);
        if (existing != null) {
            return RouteRegistrationResult.DUPLICATE_ROUTE;
        }

        logger.info("Registered dynamic route {} {}", method, fullPath);
        return RouteRegistrationResult.SUCCESS;
    }

    public RouteRegistrationResult registerStatic(String modId, String relativePrefix, StaticSiteSpec staticSiteSpec) {
        WebApiConfig localConfig = config;
        if (localConfig == null) {
            return RouteRegistrationResult.NOT_INITIALIZED;
        }
        if (modId == null || modId.isBlank()) {
            return RouteRegistrationResult.INVALID_MOD_ID;
        }
        if (relativePrefix == null || relativePrefix.isBlank()) {
            return RouteRegistrationResult.INVALID_PATH;
        }
        if (staticSiteSpec == null) {
            return RouteRegistrationResult.NULL_STATIC_SPEC;
        }

        String normalizedModId = normalizeModId(modId);
        String fullPrefix = buildStaticPath(normalizedModId, relativePrefix);
        ConfigRouteKey configKey = new ConfigRouteKey(normalizedModId, WebApiConfig.RouteKind.STATIC, HttpMethod.GET, fullPrefix);
        RuntimeRouteKey runtimeKey = new RuntimeRouteKey(HttpMethod.GET, fullPrefix);

        if (localConfig.routing().enforceWhitelist()) {
            if (disabledConfiguredRoutes.contains(configKey)) {
                return RouteRegistrationResult.ROUTE_DISABLED;
            }
            if (!enabledConfiguredRoutes.contains(configKey)) {
                return RouteRegistrationResult.ROUTE_NOT_WHITELISTED;
            }
        }

        StaticAssetResolver resolver = new StaticAssetResolver(
                normalizedModId,
                staticSiteSpec,
                localConfig.staticDir(),
                logger
        );
        RouteHandler handler = context -> resolver.serve(context, fullPrefix);
        RouteHandler existing = staticRoutes.putIfAbsent(runtimeKey, handler);
        if (existing != null) {
            return RouteRegistrationResult.DUPLICATE_ROUTE;
        }

        logger.info("Registered static route GET {}/*", fullPrefix);
        return RouteRegistrationResult.SUCCESS;
    }

    public DispatchResult find(HttpMethod method, String requestPath) {
        if (method == null) {
            return DispatchResult.notFound();
        }
        String normalizedPath = normalizeAbsolutePath(requestPath);
        RuntimeRouteKey key = new RuntimeRouteKey(method, normalizedPath);

        RouteHandler dynamicHandler = dynamicRoutes.get(key);
        if (dynamicHandler != null) {
            return DispatchResult.handler(dynamicHandler);
        }
        if (isConfiguredButUnboundDynamic(method, normalizedPath)) {
            return DispatchResult.configuredButUnbound();
        }

        RouteHandler staticHandler = findStaticHandler(method, normalizedPath);
        if (staticHandler != null) {
            return DispatchResult.handler(staticHandler);
        }
        if (isConfiguredButUnboundStatic(method, normalizedPath)) {
            return DispatchResult.configuredButUnbound();
        }

        return DispatchResult.notFound();
    }

    private RouteHandler findStaticHandler(HttpMethod method, String requestPath) {
        RuntimeRouteKey bestMatch = null;
        for (RuntimeRouteKey candidate : staticRoutes.keySet()) {
            if (candidate.method != method) {
                continue;
            }
            if (!isPrefixMatch(candidate.path, requestPath)) {
                continue;
            }
            if (bestMatch == null || candidate.path.length() > bestMatch.path.length()) {
                bestMatch = candidate;
            }
        }
        if (bestMatch == null) {
            return null;
        }
        return staticRoutes.get(bestMatch);
    }

    private boolean isConfiguredButUnboundDynamic(HttpMethod method, String requestPath) {
        for (ConfigRouteKey configured : enabledConfiguredRoutes) {
            if (configured.kind != WebApiConfig.RouteKind.DYNAMIC) {
                continue;
            }
            if (configured.method == method && configured.path.equals(requestPath)) {
                RuntimeRouteKey runtimeKey = new RuntimeRouteKey(method, requestPath);
                return !dynamicRoutes.containsKey(runtimeKey);
            }
        }
        return false;
    }

    private boolean isConfiguredButUnboundStatic(HttpMethod method, String requestPath) {
        for (ConfigRouteKey configured : enabledConfiguredRoutes) {
            if (configured.kind != WebApiConfig.RouteKind.STATIC) {
                continue;
            }
            if (configured.method != method) {
                continue;
            }
            if (isPrefixMatch(configured.path, requestPath)) {
                RuntimeRouteKey runtimeKey = new RuntimeRouteKey(method, configured.path);
                return !staticRoutes.containsKey(runtimeKey);
            }
        }
        return false;
    }

    private String buildDynamicPath(String modId, String relativePath) {
        WebApiConfig localConfig = config;
        String baseTemplate = localConfig == null ? "/api/{modid}" : localConfig.routing().dynamicBaseTemplate();
        return buildPath(baseTemplate, modId, relativePath);
    }

    private String buildStaticPath(String modId, String relativePath) {
        WebApiConfig localConfig = config;
        String baseTemplate = localConfig == null ? "/web/{modid}" : localConfig.routing().staticBaseTemplate();
        return buildPath(baseTemplate, modId, relativePath);
    }

    private static String buildPath(String baseTemplate, String modId, String relativePath) {
        String normalizedModId = normalizeModId(modId);
        String base = baseTemplate == null || baseTemplate.isBlank() ? "/{modid}" : baseTemplate;
        base = normalizeAbsolutePath(base.replace("{modid}", normalizedModId));
        String normalizedRelative = normalizeAbsolutePath(relativePath);
        if ("/".equals(normalizedRelative)) {
            return base;
        }
        return normalizeAbsolutePath(base + "/" + normalizedRelative.substring(1));
    }

    private static boolean isPrefixMatch(String prefix, String path) {
        if (prefix.equals(path)) {
            return true;
        }
        if ("/".equals(prefix)) {
            return true;
        }
        return path.startsWith(prefix + "/");
    }

    private static String normalizeModId(String modId) {
        if (modId == null) {
            return "";
        }
        String normalized = modId.trim().toLowerCase();
        while (normalized.startsWith("/")) {
            normalized = normalized.substring(1);
        }
        while (normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized;
    }

    private static String normalizeAbsolutePath(String rawPath) {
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

    private record RuntimeRouteKey(HttpMethod method, String path) {
    }

    private record ConfigRouteKey(String modId, WebApiConfig.RouteKind kind, HttpMethod method, String path) {
    }

    public record DispatchResult(DispatchType type, RouteHandler handler) {
        static DispatchResult handler(RouteHandler handler) {
            return new DispatchResult(DispatchType.HANDLER, handler);
        }

        static DispatchResult configuredButUnbound() {
            return new DispatchResult(DispatchType.CONFIGURED_BUT_UNBOUND, null);
        }

        static DispatchResult notFound() {
            return new DispatchResult(DispatchType.NOT_FOUND, null);
        }
    }

    public enum DispatchType {
        HANDLER,
        CONFIGURED_BUT_UNBOUND,
        NOT_FOUND
    }
}
