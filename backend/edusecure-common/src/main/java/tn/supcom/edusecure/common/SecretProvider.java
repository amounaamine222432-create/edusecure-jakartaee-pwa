package tn.supcom.edusecure.common;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;
import java.security.Security;
import org.wildfly.security.password.WildFlyElytronPasswordProvider;

import org.wildfly.security.auth.server.IdentityCredentials;
import org.wildfly.security.credential.PasswordCredential;
import org.wildfly.security.credential.store.CredentialStore;
import org.wildfly.security.credential.store.WildFlyElytronCredentialStoreProvider;
import org.wildfly.security.password.interfaces.ClearPassword;

public final class SecretProvider {

    static {
        Security.addProvider(
            new WildFlyElytronPasswordProvider()
        );
    }


    private static final Path STORE_PATH =
            Path.of("/run/secrets/edusecure.cs");

    private static final Path MASTER_PATH =
            Path.of("/run/secrets/edusecure-cs-password");

    private SecretProvider() {
    }

    public static String required(String alias, String environmentName) {

        String secret = optional(alias, environmentName);

        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException(
                    "Required credential unavailable: " + alias);
        }

        return secret;
    }

    public static String optional(String alias, String environmentName) {

        boolean production = "elytron".equals(
                RuntimeConfiguration.resolve(
                    "edusecure.secret.mode",
                    "EDUSECURE_SECRET_MODE",
                    "env"
                ));

        if (production) {
            return readCredential(alias);
        }

        return System.getenv(environmentName);
    }

    private static String readCredential(String alias) {

        char[] master = null;
        char[] value = null;

        try {
            if (!Files.isRegularFile(STORE_PATH)
                    || !Files.isReadable(STORE_PATH)
                    || !Files.isRegularFile(MASTER_PATH)
                    || !Files.isReadable(MASTER_PATH)) {

                throw new IllegalStateException(
                        "Credential store configuration unavailable");
            }

            master = Files.readString(MASTER_PATH)
                    .toCharArray();

            if (master.length == 0) {
                throw new IllegalStateException(
                        "Credential store protection unavailable");
            }

            var protection =
                    new CredentialStore.CredentialSourceProtectionParameter(
                        IdentityCredentials.NONE.withCredential(
                            new PasswordCredential(
                                ClearPassword.createRaw(
                                    ClearPassword.ALGORITHM_CLEAR,
                                    master
                                )
                            )
                        )
                    );

            CredentialStore store = CredentialStore.getInstance(
                    "KeyStoreCredentialStore",
                    new WildFlyElytronCredentialStoreProvider());

            store.initialize(
                    Map.of(
                        "location", STORE_PATH.toString(),
                        "keyStoreType", "JCEKS",
                        "create", "false",
                        "modifiable", "false"
                    ),
                    protection
            );

            PasswordCredential credential =
                    store.retrieve(alias, PasswordCredential.class);

            if (credential == null) {
                throw new IllegalStateException(
                        "Required credential unavailable: " + alias);
            }

            ClearPassword password =
                    credential.getPassword(ClearPassword.class);

            if (password == null) {
                throw new IllegalStateException(
                        "Invalid credential type: " + alias);
            }

            value = password.getPassword();

            return new String(value);

        } catch (Exception exception) {

            throw new IllegalStateException(
                    "Unable to retrieve credential: " + alias);

        } finally {

            if (master != null) {
                Arrays.fill(master, '\0');
            }

            if (value != null) {
                Arrays.fill(value, '\0');
            }
        }
    }
}
