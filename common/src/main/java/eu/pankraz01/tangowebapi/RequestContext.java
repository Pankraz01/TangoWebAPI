package eu.pankraz01.tangowebapi;

import com.sun.net.httpserver.HttpExchange;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

public final class RequestContext {
    private final HttpExchange exchange;
    private final WebServerConfig config;
    private boolean responded;

    RequestContext(HttpExchange exchange, WebServerConfig config) {
        this.exchange = exchange;
        this.config = config;
    }

    public Logger logger() {
        return TangoWebAPI.logger();
    }

    public String path() {
        URI uri = exchange.getRequestURI();
        return uri == null ? "/" : uri.getPath();
    }

    public Map<String, List<String>> queryParameters() {
        URI uri = exchange.getRequestURI();
        if (uri == null || uri.getRawQuery() == null) {
            return Collections.emptyMap();
        }

        Map<String, List<String>> result = new LinkedHashMap<>();
        String[] pairs = uri.getRawQuery().split("&");
        for (String pair : pairs) {
            if (pair.isEmpty()) {
                continue;
            }
            String[] parts = pair.split("=", 2);
            String key = decode(parts[0]);
            String value = parts.length > 1 ? decode(parts[1]) : "";
            result.computeIfAbsent(key, unused -> new java.util.ArrayList<>()).add(value);
        }
        return result;
    }

    private String decode(String value) {
        return URLDecoder.decode(value, StandardCharsets.UTF_8);
    }

    public String body() throws IOException {
        InputStream stream = exchange.getRequestBody();
        if (stream == null) {
            return "";
        }

        long maxBytes = config.maxRequestBytes();
        byte[] buffer = new byte[4096];
        long total = 0;
        int read;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        while ((read = stream.read(buffer)) != -1) {
            total += read;
            if (total > maxBytes) {
                throw new IOException("Request body exceeds maximum of " + maxBytes + " bytes");
            }
            out.write(buffer, 0, read);
        }
        return out.toString(StandardCharsets.UTF_8);
    }

    public void sendJson(int statusCode, String json) throws IOException {
        send(statusCode, "application/json; charset=utf-8", json);
    }

    public void sendText(int statusCode, String text) throws IOException {
        send(statusCode, "text/plain; charset=utf-8", text);
    }

    public void sendErrorPage(int statusCode, String html) throws IOException {
        String body = html;
        if (body == null || body.isBlank()) {
            body = """
                    <html>
                    <head><title>%d</title></head>
                    <body><h1>%d</h1></body>
                    </html>
                    """.formatted(statusCode, statusCode);
        }
        send(statusCode, "text/html; charset=utf-8", body);
    }

    public void sendBytes(int statusCode, String contentType, byte[] data) throws IOException {
        if (responded) {
            return;
        }
        byte[] payload = data == null ? new byte[0] : data;
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.sendResponseHeaders(statusCode, payload.length);
        try (OutputStream outputStream = exchange.getResponseBody()) {
            outputStream.write(payload);
        } finally {
            responded = true;
        }
    }

    private void send(int statusCode, String contentType, String body) throws IOException {
        if (responded) {
            return;
        }
        byte[] payload = body == null ? new byte[0] : body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.sendResponseHeaders(statusCode, payload.length);
        try (OutputStream outputStream = exchange.getResponseBody()) {
            outputStream.write(payload);
        } finally {
            responded = true;
        }
    }

    boolean hasResponded() {
        return responded;
    }
}
