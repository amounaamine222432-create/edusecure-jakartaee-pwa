package tn.supcom.edusecure.iam;

import jakarta.annotation.security.PermitAll;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.json.Json;
import jakarta.json.JsonArrayBuilder;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import tn.supcom.edusecure.common.SecretProvider;
import tn.supcom.edusecure.security.IdentityStatusProvider;
import tn.supcom.edusecure.security.PasetoTokenVerifier;
import tn.supcom.edusecure.security.InvalidPasetoTokenException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;

@Path("/internal/identity")
@RequestScoped
@Produces(MediaType.APPLICATION_JSON)
public class InternalIdentityResource {

    @Inject
    IdentityStatusProvider identities;

    @Inject
    PasetoTokenVerifier verifier;

    @GET
    @PermitAll
    public Response validate(
            @HeaderParam("X-EduSecure-Service-Token")
            String serviceToken,
            @HeaderParam("Authorization")
            String authorization) {

        String expected = SecretProvider.required(
                "iam-service-token",
                "EDUSECURE_IAM_SERVICE_TOKEN");

        if (expected.length() < 32) {
            throw new IllegalStateException(
                    "Invalid service credential configuration");
        }

        if (serviceToken == null ||
                serviceToken.length() > 512 ||
                !MessageDigest.isEqual(
                    expected.getBytes(StandardCharsets.UTF_8),
                    serviceToken.getBytes(StandardCharsets.UTF_8))) {
            return denied();
        }

        if (authorization == null ||
                !authorization.startsWith("Bearer ")) {
            return denied();
        }

        try {
            UUID userId = verifier.verify(
                    authorization.substring(7));

            var identity = identities.findActiveIdentity(
                    userId, authorization.substring(7));

            if (identity.isEmpty() ||
                    !userId.equals(identity.get().userId())) {
                return denied();
            }

            JsonArrayBuilder roles = Json.createArrayBuilder();

            identity.get().roles().stream()
                    .sorted()
                    .forEach(roles::add);

            return Response.ok(Json.createObjectBuilder()
                    .add("userId", userId.toString())
                    .add("active", true)
                    .add("roles", roles)
                    .build())
                    .header("Cache-Control", "no-store")
                    .build();

        } catch (InvalidPasetoTokenException exception) {
            return denied();
        }
    }

    private static Response denied() {
        return Response.status(Response.Status.UNAUTHORIZED)
                .header("Cache-Control", "no-store")
                .build();
    }
}
