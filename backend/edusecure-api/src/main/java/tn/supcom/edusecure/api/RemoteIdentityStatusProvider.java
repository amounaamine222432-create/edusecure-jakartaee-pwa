package tn.supcom.edusecure.api;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.json.Json;

import tn.supcom.edusecure.common.SecretProvider;
import tn.supcom.edusecure.security.AuthenticatedIdentity;
import tn.supcom.edusecure.security.IdentityStatusProvider;

import javax.net.ssl.SSLParameters;
import java.io.StringReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.HashSet;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@ApplicationScoped
public class RemoteIdentityStatusProvider
        implements IdentityStatusProvider {

    private final HttpClient client;

    public RemoteIdentityStatusProvider() {

        SSLParameters tls = new SSLParameters();
        tls.setProtocols(new String[]{"TLSv1.3"});
        tls.setEndpointIdentificationAlgorithm("HTTPS");

        client = HttpClient.newBuilder()
                .sslContext(InternalIamTlsContext.create())
                .sslParameters(tls)
                .connectTimeout(Duration.ofSeconds(2))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    @Override
    public Optional<AuthenticatedIdentity> findActiveIdentity(
            UUID userId, String accessToken) {

        try {
            if (userId == null || accessToken == null ||
                    accessToken.length() > 8192 ||
                    !accessToken.startsWith("v4.public.")) {
                return Optional.empty();
            }

            String configuredUrl =
                    tn.supcom.edusecure.common.RuntimeConfiguration.resolve(
                    "edusecure.iam.internal.url",
                    "EDUSECURE_IAM_INTERNAL_URL",
                    null
                );

            if (configuredUrl == null) {
                return Optional.empty();
            }

            URI endpoint = URI.create(configuredUrl);

            if (!"https".equals(endpoint.getScheme()) ||
                    endpoint.getHost() == null ||
                    endpoint.getUserInfo() != null ||
                    endpoint.getQuery() != null ||
                    endpoint.getFragment() != null ||
                    !"/api/internal/identity".equals(
                            endpoint.getPath())) {
                return Optional.empty();
            }

            String serviceToken = SecretProvider.required(
                    "iam-service-token",
                    "EDUSECURE_IAM_SERVICE_TOKEN");

            if (serviceToken.length() < 32 ||
                    serviceToken.length() > 512) {
                return Optional.empty();
            }

            HttpRequest request = HttpRequest.newBuilder(endpoint)
                    .timeout(Duration.ofSeconds(3))
                    .header("Accept", "application/json")
                    .header("Authorization",
                            "Bearer " + accessToken)
                    .header("X-EduSecure-Service-Token",
                            serviceToken)
                    .GET()
                    .build();

            var pending = client.sendAsync(
                    request,
                    info -> new BoundedBodySubscriber(8192));

            HttpResponse<String> response;

            try {
                response = pending.get(3, TimeUnit.SECONDS);
            } catch (TimeoutException exception) {
                pending.cancel(true);
                return Optional.empty();
            } catch (InterruptedException exception) {
                pending.cancel(true);
                Thread.currentThread().interrupt();
                return Optional.empty();
            }

            if (response.statusCode() != 200 ||
                    response.body().length() > 8192) {
                return Optional.empty();
            }

            try (var reader = Json.createReader(
                    new StringReader(response.body()))) {

                var body = reader.readObject();

                if (!body.getBoolean("active", false) ||
                        !userId.equals(UUID.fromString(
                                body.getString("userId")))) {
                    return Optional.empty();
                }

                var array = body.getJsonArray("roles");

                if (array == null || array.size() > 32) {
                    return Optional.empty();
                }

                var roles = new HashSet<String>();

                for (int i = 0; i < array.size(); i++) {
                    if (!roles.add(array.getString(i))) {
                        return Optional.empty();
                    }
                }

                return Optional.of(
                        new AuthenticatedIdentity(userId, roles));
            }

        } catch (Exception exception) {
            return Optional.empty();
        }
    }
}
