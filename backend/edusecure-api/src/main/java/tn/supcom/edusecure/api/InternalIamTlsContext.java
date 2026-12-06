package tn.supcom.edusecure.api;

import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;

final class InternalIamTlsContext {

    private static final Path CA_PATH =
            Path.of("/run/tls/iam-ca.pem");

    private InternalIamTlsContext() {
    }

    static SSLContext create() {

        try {

            if (!Files.isRegularFile(CA_PATH)
                    || !Files.isReadable(CA_PATH)
                    || Files.size(CA_PATH) > 65536) {

                throw new IllegalStateException(
                        "IAM CA certificate unavailable");
            }

            X509Certificate ca;

            try (InputStream input =
                         Files.newInputStream(CA_PATH)) {

                var factory =
                        CertificateFactory.getInstance("X.509");

                ca = (X509Certificate)
                        factory.generateCertificate(input);
            }

            ca.checkValidity();

            if (ca.getBasicConstraints() < 0) {

                throw new IllegalStateException(
                        "IAM trust anchor is not a CA");
            }

            boolean[] usage = ca.getKeyUsage();

            if (usage == null
                    || usage.length <= 5
                    || !usage[5]) {

                throw new IllegalStateException(
                        "IAM CA key usage is invalid");
            }

            KeyStore trustStore =
                    KeyStore.getInstance("PKCS12");

            trustStore.load(null, null);

            trustStore.setCertificateEntry(
                    "edusecure-iam-ca", ca);

            TrustManagerFactory trustFactory =
                    TrustManagerFactory.getInstance(
                            TrustManagerFactory.getDefaultAlgorithm());

            trustFactory.init(trustStore);

            SSLContext context =
                    SSLContext.getInstance("TLSv1.3");

            context.init(
                    null,
                    trustFactory.getTrustManagers(),
                    null);

            return context;

        } catch (Exception exception) {

            throw new IllegalStateException(
                    "Unable to initialize IAM TLS trust");
        }
    }
}
