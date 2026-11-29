package com.electromart;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPairGenerator;
import java.util.Base64;

import org.springframework.test.context.DynamicPropertyRegistry;

/** Shared integration fixtures. Never permits an application/live database. */
final class AuthTestSupport {
    static final String ORIGIN = "http://localhost:4200";

    private AuthTestSupport() { }

    static void configure(DynamicPropertyRegistry registry) {
        String url = required("ELECTROMART_TEST_DB_URL");
        URI parsed = URI.create(url.startsWith("jdbc:") ? url.substring(5) : url);
        if (!url.startsWith("jdbc:mysql://") || !"/electromart_test".equals(parsed.getPath())
                || parsed.getUserInfo() != null) {
            throw new IllegalArgumentException(
                    "Integration tests require a disposable MySQL database named electromart_test.");
        }
        String appUser = required("ELECTROMART_TEST_DB_USERNAME");
        String appPassword = required("ELECTROMART_TEST_DB_PASSWORD");
        String migrationUser = required("ELECTROMART_TEST_FLYWAY_USERNAME");
        String migrationPassword = required("ELECTROMART_TEST_FLYWAY_PASSWORD");
        registry.add("spring.datasource.url", () -> url);
        registry.add("spring.datasource.username", () -> appUser);
        registry.add("spring.datasource.password", () -> appPassword);
        registry.add("spring.flyway.url", () -> url);
        registry.add("spring.flyway.user", () -> migrationUser);
        registry.add("spring.flyway.password", () -> migrationPassword);
        registry.add("server.address", () -> "127.0.0.1");
        registry.add("electromart.auth.private-key", () -> Keys.PRIVATE.toString());
        registry.add("electromart.auth.public-key", () -> Keys.PUBLIC.toString());
        registry.add("electromart.auth.issuer", () -> "urn:electromart:integration-fixture");
        registry.add("electromart.auth.audience", () -> "electromart-api");
        registry.add("electromart.auth.allowed-origin", () -> ORIGIN);
        registry.add("electromart.auth.cookie-secure", () -> false);
    }

    private static String required(String key) {
        String value = System.getenv(key);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Missing integration-test environment variable: " + key);
        }
        return value;
    }

    private static final class Keys {
        static final Path PRIVATE;
        static final Path PUBLIC;
        static {
            try {
                Path directory = Files.createTempDirectory("electromart-auth-test-");
                directory.toFile().deleteOnExit();
                var generator = KeyPairGenerator.getInstance("RSA");
                generator.initialize(3072);
                var pair = generator.generateKeyPair();
                PRIVATE = writePem(directory.resolve("private.pem"), "PRIVATE KEY", pair.getPrivate().getEncoded());
                PUBLIC = writePem(directory.resolve("public.pem"), "PUBLIC KEY", pair.getPublic().getEncoded());
            }
            catch (Exception exception) {
                throw new ExceptionInInitializerError(exception);
            }
        }

        private static Path writePem(Path file, String label, byte[] encoded) throws Exception {
            String body = Base64.getMimeEncoder(64, new byte[] {'\n'}).encodeToString(encoded);
            Files.writeString(file, "-----BEGIN " + label + "-----\n" + body
                    + "\n-----END " + label + "-----\n", StandardCharsets.US_ASCII);
            file.toFile().deleteOnExit();
            return file;
        }
    }
}
