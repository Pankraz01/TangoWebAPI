package eu.pankraz01.tangowebapi;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Properties;
import java.util.logging.Level;
import java.util.logging.Logger;

public record WebServerConfig(String host, int port, long maxRequestBytes) {
    private static final String DEFAULT_HOST = "0.0.0.0";
    private static final int DEFAULT_PORT = 8080;
    private static final long DEFAULT_MAX_BYTES = 1_000_000L;
    private static final Path CONFIG_PATH = Paths.get("config", "tango-webapi.properties");
    private static final Logger LOGGER = Logger.getLogger("TangoWebAPI");

    public static WebServerConfig load() {
        Properties properties = new Properties();
        if (Files.isRegularFile(CONFIG_PATH) && Files.isReadable(CONFIG_PATH)) {
            try (InputStream stream = Files.newInputStream(CONFIG_PATH)) {
                properties.load(stream);
            } catch (IOException ex) {
                LOGGER.log(Level.WARNING, "Could not read config file " + CONFIG_PATH + ", falling back to defaults/env", ex);
            }
        } else {
            ensureDefaultConfig();
        }

        String host = firstNonBlank(
                properties.getProperty("host"),
                System.getProperty("tango.webapi.host"),
                System.getenv("TANGO_WEBAPI_HOST"),
                DEFAULT_HOST
        );

        int port = parseInt(firstNonBlank(
                properties.getProperty("port"),
                System.getProperty("tango.webapi.port"),
                System.getenv("TANGO_WEBAPI_PORT"),
                String.valueOf(DEFAULT_PORT)
        ), DEFAULT_PORT);

        long maxBytes = parseLong(firstNonBlank(
                properties.getProperty("maxRequestBytes"),
                System.getProperty("tango.webapi.max_bytes"),
                System.getenv("TANGO_WEBAPI_MAX_BYTES"),
                String.valueOf(DEFAULT_MAX_BYTES)
        ), DEFAULT_MAX_BYTES);

        return new WebServerConfig(host, port, maxBytes);
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value.trim();
            }
        }
        return "";
    }

    private static int parseInt(String value, int fallback) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private static long parseLong(String value, long fallback) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private static void ensureDefaultConfig() {
        try {
            if (!Files.exists(CONFIG_PATH)) {
                Files.createDirectories(CONFIG_PATH.getParent());
                String defaults = """
                        # TangoWebAPI configuration
                        # host to bind (0.0.0.0 to listen on all interfaces)
                        host=%s
                        # port to bind
                        port=%d
                        # maximum request body size in bytes
                        maxRequestBytes=%d
                        """.formatted(DEFAULT_HOST, DEFAULT_PORT, DEFAULT_MAX_BYTES);
                Files.writeString(CONFIG_PATH, defaults);
                LOGGER.info(() -> "Created default config at " + CONFIG_PATH.toAbsolutePath());
            }
        } catch (IOException ex) {
            LOGGER.log(Level.WARNING, "Could not create default config at " + CONFIG_PATH, ex);
        }
    }
}
