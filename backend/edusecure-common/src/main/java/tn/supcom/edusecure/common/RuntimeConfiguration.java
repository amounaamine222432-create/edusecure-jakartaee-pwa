package tn.supcom.edusecure.common;

import java.util.Objects;
import java.util.Set;

/**
 * Non-confidential application settings.
 *
 * Secrets must continue to use SecretProvider.
 */
public final class RuntimeConfiguration {

    private static final Set<String> ALLOWED = Set.of(
        "edusecure.environment",
        "edusecure.storage",
        "edusecure.secret.mode",
        "edusecure.iam.internal.url",
        "edusecure.tls.protocol",
        "edusecure.api.host",
        "edusecure.iam.host",
        "edusecure.pwa.host",
        "edusecure.pwa.cache.policy"
    );

    private RuntimeConfiguration() {
    }

    public static String environment() {

        String value = System.getProperty(
            "edusecure.environment"
        );

        if (value == null) {
            return "legacy";
        }

        if (!Set.of("dev", "prod").contains(value)) {
            throw new IllegalStateException(
                "Unsupported runtime environment"
            );
        }

        return value;
    }

    public static String resolve(
            String property,
            String environmentVariable,
            String fallback) {

        return resolveValues(
            property,
            System.getProperty(property),
            System.getenv(environmentVariable),
            fallback,
            environment()
        );
    }

    static String resolveValues(
            String property,
            String configured,
            String injected,
            String fallback,
            String environment) {

        Objects.requireNonNull(property);

        if (!ALLOWED.contains(property)) {
            throw new IllegalArgumentException(
                "Unsupported runtime property"
            );
        }

        if (!Set.of("dev", "prod", "legacy")
                .contains(environment)) {

            throw new IllegalStateException(
                "Unsupported runtime environment"
            );
        }

        if ("legacy".equals(environment)) {

            return injected != null
                ? injected
                : fallback;
        }

        if (configured == null || configured.isBlank()) {

            throw new IllegalStateException(
                "Required runtime property unavailable: "
                    + property
            );
        }

        if (injected != null
                && !configured.equals(injected)) {

            throw new IllegalStateException(
                "Conflicting runtime configuration: "
                    + property
            );
        }

        if ("prod".equals(environment)) {

            switch (property) {

                case "edusecure.storage" -> require(
                    configured, "postgres"
                );

                case "edusecure.secret.mode" -> require(
                    configured, "elytron"
                );

                case "edusecure.tls.protocol" -> require(
                    configured, "TLSv1.3"
                );

                case "edusecure.iam.internal.url" -> require(
                    configured,
                    "https://iam:8443/api/internal/identity"
                );

                case "edusecure.pwa.cache.policy" -> require(
                    configured, "static-only"
                );

                default -> {
                }
            }
        }

        return configured;
    }

    private static void require(
            String actual,
            String expected) {

        if (!expected.equals(actual)) {

            throw new IllegalStateException(
                "Production configuration policy violation"
            );
        }
    }
}
