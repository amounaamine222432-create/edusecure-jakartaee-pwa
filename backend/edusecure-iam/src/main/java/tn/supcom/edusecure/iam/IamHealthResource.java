package tn.supcom.edusecure.iam;

import jakarta.annotation.security.PermitAll;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.json.Json;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import tn.supcom.edusecure.persistence.IdentityRepository;

@Path("/iam/health")
@RequestScoped
@Produces(MediaType.APPLICATION_JSON)
public class IamHealthResource {

    @Inject
    IdentityRepository repository;

    @GET
    @PermitAll
    public Response health() {

        try {

            var roles = repository.listRoles();

            if (!roles.containsAll(
                    java.util.List.of(
                        "ADMIN", "ISSUER",
                        "TEACHER", "STUDENT"))) {

                return unavailable();
            }

            return Response.ok(
                    Json.createObjectBuilder()
                        .add("status", "UP")
                        .build())
                    .header("Cache-Control", "no-store")
                    .build();

        } catch (RuntimeException exception) {
            return unavailable();
        }
    }

    private Response unavailable() {

        return Response.status(503)
                .entity(Json.createObjectBuilder()
                    .add("status", "DOWN")
                    .build())
                .header("Cache-Control", "no-store")
                .build();
    }
}
