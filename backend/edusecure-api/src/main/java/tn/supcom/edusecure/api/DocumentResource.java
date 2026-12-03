package tn.supcom.edusecure.api;

import jakarta.annotation.security.RolesAllowed;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.json.Json;
import jakarta.json.JsonObject;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.SecurityContext;

import java.util.Base64;
import java.util.UUID;

@RequestScoped
@Path("/documents")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
public class DocumentResource {

    @Inject
    AuditRuntime runtime;

    @Context
    HttpServletRequest request;

    @POST
    @RolesAllowed("ISSUER")
    public Response issue(
            JsonObject body,
            @Context SecurityContext securityContext) {

        try {
            if (body == null) {
                return ProblemResponses.build(400);
            }

            UUID ownerId = currentUserId(securityContext);

            String filename = body.getString("filename", null);
            String encoded = body.getString("contentBase64", null);
            byte[] content = decode(encoded);

            DocumentService.DocumentRecord result =
                    runtime.issue(filename, content, ownerId);

            if (runtime.issuanceAuditedTransactionally()) {
                request.setAttribute("audit.committed", Boolean.TRUE);
            }

            request.setAttribute("audit.resource", result.id());

            JsonObject response = Json.createObjectBuilder()
                    .add("id", result.id().toString())
                    .add("filename", result.filename())
                    .add("sha256", result.sha256())
                    .add("size", result.size())
                    .build();

            return Response.status(Response.Status.CREATED)
                    .entity(response)
                    .build();

        } catch (IllegalArgumentException |
                 NullPointerException |
                 ClassCastException exception) {

            return ProblemResponses.build(400);
        }
    }

    @POST
    @Path("/verify")
    @RolesAllowed({"ADMIN", "ISSUER", "TEACHER", "STUDENT"})
    public Response verify(
            JsonObject body,
            @Context SecurityContext securityContext) {

        try {
            if (body == null) {
                return ProblemResponses.build(400);
            }

            UUID requesterId = currentUserId(securityContext);

            UUID documentId = UUID.fromString(
                    body.getString("documentId", "")
            );

            byte[] content = decode(
                    body.getString("contentBase64", null)
            );

            request.setAttribute("audit.resource", documentId);

            DocumentService.VerificationStatus result =
                    runtime.documents().verify(
                            documentId,
                            content,
                            requesterId,
                            securityContext.isUserInRole("ADMIN")
                    );

            if (result == DocumentService.VerificationStatus.NOT_FOUND) {
                return ProblemResponses.build(404);
            }

            boolean valid =
                    result == DocumentService.VerificationStatus.VALID;

            if (!valid) {
                request.setAttribute(
                        "audit.outcome",
                        tn.supcom.edusecure.audit.AuditChain.Outcome.INVALID
                );
            }

            JsonObject response = Json.createObjectBuilder()
                    .add("valid", valid)
                    .build();

            return Response.ok(response).build();

        } catch (IllegalArgumentException |
                 NullPointerException |
                 ClassCastException exception) {

            return ProblemResponses.build(400);
        }
    }

    private static byte[] decode(String encoded) {

        if (encoded == null || encoded.length() > 14_000_000) {
            throw new IllegalArgumentException("Invalid Base64 content");
        }

        return Base64.getDecoder().decode(encoded);
    }

    private static UUID currentUserId(SecurityContext context) {

        if (context == null || context.getUserPrincipal() == null) {
            throw new jakarta.ws.rs.NotAuthorizedException("Bearer");
        }

        return UUID.fromString(
                context.getUserPrincipal().getName()
        );
    }
}
