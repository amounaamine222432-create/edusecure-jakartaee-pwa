package tn.supcom.edusecure.persistence;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class IamConcurrentMutationTest {

    private static final String TEST_HASH =
        "test-only-not-a-real-password-hash";

    @Test
    @Timeout(60)
    void concurrentMutationsPreserveLastAdministrator()
            throws Exception {

        assumeTrue(
            "true".equals(
                System.getenv("EDUSECURE_TEST_IAM_POSTGRES")),
            "Requires isolated PostgreSQL integration database"
        );

        var repository = new PostgresIdentityRepository();

        try {

            repository.initialize();

            String suffix = UUID.randomUUID().toString();

            String emailA =
                "admin-a-" + suffix + "@test.invalid";

            String emailB =
                "admin-b-" + suffix + "@test.invalid";

            repository.ensureBootstrapAdmin(
                emailA, TEST_HASH
            );

            repository.ensureBootstrapAdmin(
                emailB, TEST_HASH
            );

            UUID a = repository.findByEmail(emailA)
                .orElseThrow().id();

            UUID b = repository.findByEmail(emailB)
                .orElseThrow().id();

            // This integration test requires a fresh IAM database.
            assertEquals(
                2L,
                repository.listUsers(200).stream()
                    .filter(u -> u.active()
                        && u.roles().contains("ADMIN"))
                    .count()
            );

            var barrier = new CyclicBarrier(2);
            var executor = Executors.newFixedThreadPool(2);

            try {

                Callable<Boolean> deactivate = () -> {

                    barrier.await(10, TimeUnit.SECONDS);

                    try {

                        repository.setActive(a, false);

                        return true;

                    } catch (IdentityConflictException expected) {

                        assertEquals(
                            "The last administrator cannot be disabled or demoted",
                            expected.getMessage()
                        );

                        return false;
                    }
                };

                Callable<Boolean> demote = () -> {

                    barrier.await(10, TimeUnit.SECONDS);

                    try {

                        repository.setRoles(
                            b, Set.of("STUDENT")
                        );

                        return true;

                    } catch (IdentityConflictException expected) {

                        assertEquals(
                            "The last administrator cannot be disabled or demoted",
                            expected.getMessage()
                        );

                        return false;
                    }
                };

                var first = executor.submit(deactivate);
                var second = executor.submit(demote);

                boolean firstSucceeded =
                    first.get(20, TimeUnit.SECONDS);

                boolean secondSucceeded =
                    second.get(20, TimeUnit.SECONDS);

                assertNotEquals(
                    firstSucceeded,
                    secondSucceeded,
                    "Exactly one mutation must succeed"
                );

                var activeAdmins =
                    repository.listUsers(200).stream()
                        .filter(u -> u.active()
                            && u.roles().contains("ADMIN"))
                        .toList();

                assertEquals(1, activeAdmins.size());

                UUID remaining =
                    activeAdmins.getFirst().id();

                assertThrows(
                    IdentityConflictException.class,
                    () -> repository.setActive(
                        remaining, false
                    )
                );

                assertThrows(
                    IdentityConflictException.class,
                    () -> repository.setRoles(
                        remaining, Set.of("STUDENT")
                    )
                );

                assertTrue(
                    repository.findById(remaining)
                        .orElseThrow().active()
                );

                assertTrue(
                    repository.findById(remaining)
                        .orElseThrow().roles()
                        .contains("ADMIN")
                );

                System.out.println(
                    "IAM_CONCURRENT_MUTATION_SERIALIZATION_PASS"
                );

                System.out.println(
                    "IAM_LAST_ADMIN_DEACTIVATION_REJECTED"
                );

                System.out.println(
                    "IAM_LAST_ADMIN_DEMOTION_REJECTED"
                );

                System.out.println(
                    "IAM_LAST_ADMIN_INVARIANT_PASS"
                );

            } finally {

                executor.shutdownNow();

                executor.awaitTermination(
                    10, TimeUnit.SECONDS
                );
            }

        } finally {
            repository.close();
        }
    }
}
