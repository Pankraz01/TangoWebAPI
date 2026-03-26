package eu.tango.webapi.internal;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class ErrorPageService {
    private final Map<Integer, String> cache = new ConcurrentHashMap<>();

    public String htmlFor(int statusCode) {
        return cache.computeIfAbsent(statusCode, this::loadFromResources);
    }

    private String loadFromResources(int statusCode) {
        String resourcePath = "errors/" + statusCode + ".html";
        try (InputStream stream = ErrorPageService.class.getClassLoader().getResourceAsStream(resourcePath)) {
            if (stream == null) {
                return defaultHtml(statusCode);
            }
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException ignored) {
            return defaultHtml(statusCode);
        }
    }

    private static String defaultHtml(int statusCode) {
        return """
                <!doctype html>
                <html>
                <head><title>%d</title></head>
                <body><h1>%d</h1></body>
                </html>
                """.formatted(statusCode, statusCode);
    }
}
