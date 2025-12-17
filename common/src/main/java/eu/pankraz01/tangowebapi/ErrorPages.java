package eu.pankraz01.tangowebapi;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

final class ErrorPages {
    private static final Map<Integer, String> CACHE = new ConcurrentHashMap<>();
    private static final int[] KNOWN = new int[]{404, 405, 503};

    private ErrorPages() {
    }

    public static String htmlFor(int code) {
        return CACHE.computeIfAbsent(code, ErrorPages::loadFromResources);
    }

    private static String loadFromResources(int code) {
        if (!isKnown(code)) {
            return null;
        }
        String resourcePath = "errors/" + code + ".html";
        try (InputStream stream = ErrorPages.class.getClassLoader().getResourceAsStream(resourcePath)) {
            if (stream == null) {
                return null;
            }
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            return null;
        }
    }

    private static boolean isKnown(int code) {
        for (int value : KNOWN) {
            if (value == code) {
                return true;
            }
        }
        return false;
    }
}
