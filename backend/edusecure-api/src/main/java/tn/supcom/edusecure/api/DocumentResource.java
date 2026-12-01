
package tn.supcom.edusecure.api;

import jakarta.annotation.security.PermitAll;
import jakarta.annotation.security.RolesAllowed;

import jakarta.json.Json;
import jakarta.json.JsonObject;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;

import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import java.util.Base64;
import java.util.UUID;

@jakarta.enterprise.context.RequestScoped
@Path("/documents")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
public class DocumentResource {

    @jakarta.inject.Inject AuditRuntime runtime;
    @jakarta.ws.rs.core.Context jakarta.servlet.http.HttpServletRequest request;

    /**
     * Issues a document.
     *
     * POST /api/documents
     *
     * Access is restricted to the ISSUER role.
     */
    @POST
    @RolesAllowed("ISSUER")
    public Response issue(JsonObject body) {

        try {
            if (body == null) {
                return ProblemResponses.build(400);
            }

            String filename = body.getString("filename", null);
            String encoded = body.getString("contentBase64", null);

            byte[] content = decode(encoded);

            DocumentService.DocumentRecord result =
                    runtime.issue(filename, content, request.getUserPrincipal()==null?null:request.getUserPrincipal().getName());

            if(runtime.issuanceAuditedTransactionally()) request.setAttribute("audit.committed", Boolean.TRUE);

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
                 ClassCastException exception) {

            return ProblemResponses.build(400);
        }
    }

    /**
     * Verifies a document's integrity.
     *
     * POST /api/documents/verify
     *
     * Compares the supplied document's SHA-256 digest
     * with the digest stored in the configured repository.
     */
    @POST
    @Path("/verify")
    @PermitAll
    public Response verify(JsonObject body) {

        try {
            if (body == null) {
                return ProblemResponses.build(400);
            }

            UUID id = UUID.fromString(
                    body.getString("documentId", "")
            );

            byte[] content = decode(
                    body.getString("contentBase64", null)
            );

            request.setAttribute("audit.resource", id);
            DocumentService.VerificationStatus result =
                    runtime.documents().verify(id, content);

            if (result == DocumentService.VerificationStatus.NOT_FOUND) {
                return ProblemResponses.build(404);
            }

            boolean valid =
                    result == DocumentService.VerificationStatus.VALID;

            if (!valid) request.setAttribute("audit.outcome", tn.supcom.edusecure.audit.AuditChain.Outcome.INVALID);
            JsonObject response = Json.createObjectBuilder()
                    .add("valid", valid)
                    .build();

            return Response.ok(response).build();

        } catch (IllegalArgumentException |
                 ClassCastException exception) {

            return ProblemResponses.build(400);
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

}
