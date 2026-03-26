package eu.tango.webapi.internal;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class TlsContextFactory {
    private static final Pattern PEM_BLOCK_PATTERN =
            Pattern.compile("-----BEGIN ([A-Z0-9 ]+)-----(.*?)-----END \\1-----", Pattern.DOTALL);

    private TlsContextFactory() {
    }

    public static SSLContext create(WebApiConfig config) throws Exception {
        String mode = config.ssl().mode();
        if (mode == null || mode.isBlank()) {
            mode = "PEM";
        }
        String normalizedMode = mode.trim().toUpperCase(Locale.ROOT);
        return switch (normalizedMode) {
            case "PEM" -> fromPem(config);
            case "PKCS12", "JKS", "KEYSTORE" -> fromKeystore(config);
            default -> throw new IllegalArgumentException("Unsupported SSL mode: " + mode);
        };
    }

    private static SSLContext fromPem(WebApiConfig config) throws Exception {
        Path certPath = resolveConfigPath(config, config.ssl().pem().certFile());
        Path keyPath = resolveConfigPath(config, config.ssl().pem().keyFile());

        if (!Files.isRegularFile(certPath)) {
            throw new IllegalStateException("PEM certificate file not found: " + certPath);
        }
        if (!Files.isRegularFile(keyPath)) {
            throw new IllegalStateException("PEM private key file not found: " + keyPath);
        }

        Collection<? extends Certificate> certificateChain;
        CertificateFactory certificateFactory = CertificateFactory.getInstance("X.509");
        try (InputStream certInput = Files.newInputStream(certPath)) {
            certificateChain = certificateFactory.generateCertificates(certInput);
        }
        if (certificateChain.isEmpty()) {
            throw new IllegalStateException("No X.509 certificates found in " + certPath);
        }

        PrivateKey privateKey = parsePrivateKey(Files.readString(keyPath, StandardCharsets.UTF_8));
        char[] password = config.ssl().pem().keyPassword() == null
                ? new char[0]
                : config.ssl().pem().keyPassword().toCharArray();

        KeyStore keyStore = KeyStore.getInstance("PKCS12");
        keyStore.load(null, null);
        keyStore.setKeyEntry("tangos-webapi", privateKey, password, certificateChain.toArray(new Certificate[0]));
        return fromKeyStore(keyStore, password);
    }

    private static SSLContext fromKeystore(WebApiConfig config) throws Exception {
        WebApiConfig.Keystore keystoreConfig = config.ssl().keystore();
        Path keystorePath = resolveConfigPath(config, keystoreConfig.file());
        if (!Files.isRegularFile(keystorePath)) {
            throw new IllegalStateException("Keystore file not found: " + keystorePath);
        }

        String type = keystoreConfig.type() == null || keystoreConfig.type().isBlank()
                ? "PKCS12"
                : keystoreConfig.type().trim();
        String passwordEnv = keystoreConfig.passwordEnv() == null ? "" : keystoreConfig.passwordEnv().trim();
        String passwordValue = passwordEnv.isBlank() ? "" : System.getenv(passwordEnv);
        if (passwordValue == null) {
            passwordValue = "";
        }
        char[] password = passwordValue.toCharArray();

        KeyStore keyStore = KeyStore.getInstance(type);
        try (InputStream input = Files.newInputStream(keystorePath)) {
            keyStore.load(input, password);
        }

        String alias = keystoreConfig.alias() == null ? "" : keystoreConfig.alias().trim();
        if (!alias.isBlank() && !keyStore.containsAlias(alias)) {
            throw new IllegalStateException("Configured keystore alias not found: " + alias);
        }
        return fromKeyStore(keyStore, password);
    }

    private static SSLContext fromKeyStore(KeyStore keyStore, char[] password) throws Exception {
        KeyManagerFactory keyManagerFactory = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        keyManagerFactory.init(keyStore, password);

        TrustManagerFactory trustManagerFactory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        trustManagerFactory.init(keyStore);

        SSLContext sslContext = SSLContext.getInstance("TLS");
        sslContext.init(keyManagerFactory.getKeyManagers(), trustManagerFactory.getTrustManagers(), new SecureRandom());
        return sslContext;
    }

    private static Path resolveConfigPath(WebApiConfig config, String configuredPath) {
        if (configuredPath == null || configuredPath.isBlank()) {
            throw new IllegalArgumentException("SSL path must not be blank");
        }
        Path path = Path.of(configuredPath);
        if (path.isAbsolute()) {
            return path.normalize();
        }
        return config.configDir().resolve(path).normalize();
    }

    private static PrivateKey parsePrivateKey(String pemText) throws Exception {
        PemBlock block = firstPemBlock(pemText);
        if (block == null) {
            throw new IllegalStateException("No supported private key block found in PEM file");
        }

        byte[] encoded;
        if ("PRIVATE KEY".equals(block.type)) {
            encoded = block.data;
        } else if ("RSA PRIVATE KEY".equals(block.type)) {
            encoded = wrapPkcs1RsaInPkcs8(block.data);
        } else {
            throw new IllegalStateException("Unsupported key format: " + block.type + ". Use PKCS#8 or PKCS#1 RSA.");
        }

        List<String> algorithms = List.of("RSA", "EC", "DSA");
        for (String algorithm : algorithms) {
            try {
                return KeyFactory.getInstance(algorithm).generatePrivate(new PKCS8EncodedKeySpec(encoded));
            } catch (Exception ignored) {
                // Try the next algorithm.
            }
        }
        throw new IllegalStateException("Could not parse private key using RSA/EC/DSA key factories");
    }

    private static PemBlock firstPemBlock(String pemText) {
        Matcher matcher = PEM_BLOCK_PATTERN.matcher(pemText);
        while (matcher.find()) {
            String type = matcher.group(1).trim();
            if (!"PRIVATE KEY".equals(type) && !"RSA PRIVATE KEY".equals(type)) {
                continue;
            }
            String base64 = matcher.group(2).replaceAll("\\s+", "");
            byte[] data = Base64.getDecoder().decode(base64);
            return new PemBlock(type, data);
        }
        return null;
    }

    private static byte[] wrapPkcs1RsaInPkcs8(byte[] pkcs1) {
        byte[] version = derEncode(0x02, new byte[]{0x00});
        byte[] oidRsa = new byte[]{
                0x06, 0x09,
                0x2A, (byte) 0x86, 0x48, (byte) 0x86, (byte) 0xF7, 0x0D, 0x01, 0x01, 0x01
        };
        byte[] nullValue = new byte[]{0x05, 0x00};
        byte[] algorithmIdentifier = derSequence(concat(oidRsa, nullValue));
        byte[] privateKeyOctetString = derEncode(0x04, pkcs1);
        return derSequence(concat(version, algorithmIdentifier, privateKeyOctetString));
    }

    private static byte[] derSequence(byte[] value) {
        return derEncode(0x30, value);
    }

    private static byte[] derEncode(int tag, byte[] value) {
        try {
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            output.write(tag);
            writeDerLength(output, value.length);
            output.write(value);
            return output.toByteArray();
        } catch (Exception exception) {
            throw new IllegalStateException("Could not DER-encode key structure", exception);
        }
    }

    private static void writeDerLength(ByteArrayOutputStream output, int length) {
        if (length < 128) {
            output.write(length);
            return;
        }
        List<Integer> bytes = new ArrayList<>();
        int remaining = length;
        while (remaining > 0) {
            bytes.add(0, remaining & 0xFF);
            remaining >>= 8;
        }
        output.write(0x80 | bytes.size());
        for (int value : bytes) {
            output.write(value);
        }
    }

    private static byte[] concat(byte[]... arrays) {
        int length = 0;
        for (byte[] array : arrays) {
            length += array.length;
        }
        byte[] joined = new byte[length];
        int offset = 0;
        for (byte[] array : arrays) {
            System.arraycopy(array, 0, joined, offset, array.length);
            offset += array.length;
        }
        return joined;
    }

    private record PemBlock(String type, byte[] data) {
    }
}
