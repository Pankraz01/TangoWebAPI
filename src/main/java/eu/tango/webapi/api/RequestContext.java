package eu.tango.webapi.api;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class RequestContext {
    private final HttpExchange exchange;
    private final long maxRequestBytes;
    private volatile boolean responded;
    private byte[] cachedBody;

    public RequestContext(HttpExchange exchange, long maxRequestBytes) {
        this.exchange = exchange;
        this.maxRequestBytes = maxRequestBytes;
    }

    public String path() {
        URI uri = exchange.getRequestURI();
        return uri == null ? "/" : uri.getPath();
    }

    public HttpMethod method() {
        return HttpMethod.from(exchange.getRequestMethod());
    }

    public Map<String, List<String>> queryParameters() {
        URI uri = exchange.getRequestURI();
        if (uri == null || uri.getRawQuery() == null || uri.getRawQuery().isBlank()) {
            return Collections.emptyMap();
        }

        Map<String, List<String>> result = new LinkedHashMap<>();
        String[] pairs = uri.getRawQuery().split("&");
        for (String pair : pairs) {
            if (pair.isBlank()) {
                continue;
            }
            String[] parts = pair.split("=", 2);
            String key = urlDecode(parts[0]);
            String value = parts.length > 1 ? urlDecode(parts[1]) : "";
            result.computeIfAbsent(key, unused -> new ArrayList<>()).add(value);
        }
        return result;
    }

    public Headers requestHeaders() {
        return exchange.getRequestHeaders();
    }

    public String requestHeader(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        return exchange.getRequestHeaders().getFirst(name);
    }

    public synchronized byte[] bodyBytes() throws IOException {
        if (cachedBody != null) {
            return cachedBody.clone();
        }

        InputStream bodyStream = exchange.getRequestBody();
        if (bodyStream == null) {
            cachedBody = new byte[0];
            return cachedBody.clone();
        }

        byte[] buffer = new byte[4096];
        long total = 0;
        int read;
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        while ((read = bodyStream.read(buffer)) != -1) {
            total += read;
            if (total > maxRequestBytes) {
                throw new IOException("Request body exceeds configured maxRequestBytes=" + maxRequestBytes);
            }
            output.write(buffer, 0, read);
        }
        cachedBody = output.toByteArray();
        return cachedBody.clone();
    }

    public String body() throws IOException {
        return new String(bodyBytes(), StandardCharsets.UTF_8);
    }

    public void sendJson(int statusCode, String json) throws IOException {
        send(statusCode, "application/json; charset=utf-8", json == null ? "" : json);
    }

    public void sendText(int statusCode, String text) throws IOException {
        send(statusCode, "text/plain; charset=utf-8", text == null ? "" : text);
    }

    public void sendHtml(int statusCode, String html) throws IOException {
        send(statusCode, "text/html; charset=utf-8", html == null ? "" : html);
    }

    public void sendBytes(int statusCode, String contentType, byte[] payload) throws IOException {
        if (responded) {
            return;
        }
        byte[] body = payload == null ? new byte[0] : payload;
        exchange.getResponseHeaders().set("Content-Type", contentType == null ? "application/octet-stream" : contentType);
        exchange.sendResponseHeaders(statusCode, body.length);
        try (OutputStream response = exchange.getResponseBody()) {
            response.write(body);
        } finally {
            responded = true;
        }
    }

    public void sendStatus(int statusCode) throws IOException {
        sendBytes(statusCode, "text/plain; charset=utf-8", new byte[0]);
    }

    public boolean hasResponded() {
        return responded;
    }

    private void send(int statusCode, String contentType, String body) throws IOException {
        sendBytes(statusCode, contentType, body.getBytes(StandardCharsets.UTF_8));
    }

    private static String urlDecode(String input) {
        return URLDecoder.decode(input, StandardCharsets.UTF_8);
    }
}
