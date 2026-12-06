package tn.supcom.edusecure.common;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RuntimeConfigurationTest {

    @Test
    void validProductionStorage() {

        assertEquals(
            "postgres",
            RuntimeConfiguration.resolveValues(
                "edusecure.storage",
                "postgres", "postgres",
                "memory", "prod"
            )
        );
    }

    @Test
    void validDevelopmentSecretMode() {

        assertEquals(
            "env",
            RuntimeConfiguration.resolveValues(
                "edusecure.secret.mode",
                "env", null, null, "dev"
            )
        );
    }

    @Test
    void rejectProductionMemoryStorage() {

        assertThrows(
            IllegalStateException.class,
            () -> RuntimeConfiguration.resolveValues(
                "edusecure.storage",
                "memory", null, null, "prod"
            )
        );
    }

    @Test
    void rejectProductionEnvironmentSecrets() {

        assertThrows(
            IllegalStateException.class,
            () -> RuntimeConfiguration.resolveValues(
                "edusecure.secret.mode",
                "env", null, null, "prod"
            )
        );
    }

    @Test
    void rejectConflictingEnvironmentVariable() {

        assertThrows(
            IllegalStateException.class,
            () -> RuntimeConfiguration.resolveValues(
                "edusecure.storage",
                "postgres", "memory",
                null, "prod"
            )
        );
    }

    @Test
    void rejectMissingProfileProperty() {

        assertThrows(
            IllegalStateException.class,
            () -> RuntimeConfiguration.resolveValues(
                "edusecure.storage",
                null, "postgres",
                null, "prod"
            )
        );
    }

    @Test
    void rejectPlaintextIamUrl() {

        assertThrows(
            IllegalStateException.class,
            () -> RuntimeConfiguration.resolveValues(
                "edusecure.iam.internal.url",
                "http://iam:8080/api/internal/identity",
                null, null, "prod"
            )
        );
    }

    @Test
    void rejectTlsDowngrade() {

        assertThrows(
            IllegalStateException.class,
            () -> RuntimeConfiguration.resolveValues(
                "edusecure.tls.protocol",
                "TLSv1.2",
                null, null, "prod"
            )
        );
    }

    @Test
    void rejectConfidentialProperty() {

        assertThrows(
            IllegalArgumentException.class,
            () -> RuntimeConfiguration.resolveValues(
                "edusecure.db.password",
                "test-only",
                null, null, "dev"
            )
        );
    }

    @Test
    void preserveLegacyEnvironmentConfiguration() {

        assertEquals(
            "postgres",
            RuntimeConfiguration.resolveValues(
                "edusecure.storage",
                null, "postgres",
                "memory", "legacy"
            )
        );
    }
}
