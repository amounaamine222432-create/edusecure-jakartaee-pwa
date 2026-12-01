
package tn.supcom.edusecure.api;

import jakarta.annotation.security.RolesAllowed;

import jakarta.json.Json;
import jakarta.json.JsonObject;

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

@Path("/documents")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
public class DocumentResource {

    private static final DocumentService SERVICE =
            new DocumentService();

    /**
     * Issues a document.
     *
     * POST /api/documents
     *
     * Access is restricted to the ISSUER role.
     */
    @POST
    @RolesAllowed("ISSUER")
    public Response issue(JsonObject body,
                          @Context SecurityContext securityContext) {

        try {
            if (body == null) {
                return error(400, "Missing JSON body");
            }

            String filename = body.getString("filename");
            String encoded = body.getString("contentBase64");

            byte[] content = decode(encoded);

            DocumentService.DocumentRecord result =
                    SERVICE.issue(filename, content, currentUserId(securityContext));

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

            return error(400, "Invalid document or data");
        }
    }

    /**
     * Verifies a document's integrity.
     *
     * POST /api/documents/verify
     *
     * Compares the supplied document's SHA-256 digest
     * with the digest stored in memory.
     */
    @POST
    @Path("/verify")
    @RolesAllowed({"ADMIN", "ISSUER", "TEACHER", "STUDENT"})
    public Response verify(JsonObject body,
                           @Context SecurityContext securityContext) {

        try {
            if (body == null) {
                return error(400, "Missing JSON body");
            }

            UUID id = UUID.fromString(
                    body.getString("documentId")
            );

            byte[] content = decode(
                    body.getString("contentBase64")
            );

            DocumentService.VerificationStatus result =
                    SERVICE.verify(
                            id,
                            content,
                            currentUserId(securityContext),
                            securityContext.isUserInRole("ADMIN"));

            if (result == DocumentService.VerificationStatus.NOT_FOUND) {
                return error(404, "Document not found");
            }

            boolean valid =
                    result == DocumentService.VerificationStatus.VALID;

            JsonObject response = Json.createObjectBuilder()
                    .add("valid", valid)
                    .build();

            return Response.ok(response).build();

        } catch (IllegalArgumentException |
                 NullPointerException |
                 ClassCastException exception) {

            return error(400, "Invalid verification request");
        }
    }

    /**
     * Decodes Base64 content.
     *
     * The maximum size is checked before decoding
     * to limit memory allocation.
     * DocumentService then validates the decoded size.
     */
    private static byte[] decode(String encoded) {

        if (encoded == null
                || encoded.length() > 14_000_000) {

            throw new IllegalArgumentException(
                    "Invalid Base64 content");
        }

        return Base64.getDecoder().decode(encoded);
    }

    /**
     * Builds a JSON error response.
     */
    private static Response error(int status, String message) {

        JsonObject response = Json.createObjectBuilder()
                .add("error", message)
                .build();

        return Response.status(status)
                .entity(response)
                .build();
    }

    private static UUID currentUserId(SecurityContext securityContext) {
        if (securityContext.getUserPrincipal() == null) {
            throw new IllegalArgumentException("Authenticated user is required");
        }
        return UUID.fromString(
                securityContext.getUserPrincipal().getName());
    }
}
