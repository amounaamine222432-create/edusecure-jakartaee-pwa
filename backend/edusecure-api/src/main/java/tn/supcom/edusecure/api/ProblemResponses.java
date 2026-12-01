package tn.supcom.edusecure.api;
import jakarta.json.Json;
import jakarta.ws.rs.core.Response;
import java.util.UUID;
/** RFC 9457 responses with fixed public messages and opaque occurrence identifiers. */
public final class ProblemResponses {
    private ProblemResponses() {}
    public static Response build(int status) { return build(status,null); }
    public static Response build(int status, Response original) {
        String title=switch(status) { case 400 -> "Bad Request"; case 401 -> "Unauthorized"; case 403 -> "Forbidden"; case 404 -> "Not Found"; case 405 -> "Method Not Allowed"; case 409 -> "Conflict"; case 413 -> "Content Too Large"; case 415 -> "Unsupported Media Type"; case 429 -> "Too Many Requests"; case 503 -> "Service Unavailable"; default -> status>=500?"Server Error":"Request Failed"; };
        var standard=Response.Status.fromStatusCode(status);
        if(standard!=null) title=standard.getReasonPhrase();
        String id=UUID.randomUUID().toString();
        if(status>=500) java.util.logging.Logger.getLogger(ProblemResponses.class.getName()).warning("Request failed; incident="+tn.supcom.edusecure.audit.LogSanitizer.identifier(id)+" status="+status);
        var builder=Response.status(status).type("application/problem+json").header("Cache-Control","no-store");
        if(original!=null) for(String name:new String[]{"WWW-Authenticate","Allow","Retry-After"}) { var values=original.getStringHeaders().get(name); if(values!=null) for(String v:values) builder.header(name,v); }
        return builder.entity(Json.createObjectBuilder().add("type","about:blank").add("title",title).add("status",status).add("detail",status>=500?"The server could not complete the request.":"The request could not be completed.").add("instance","urn:uuid:"+id).build()).build();
    }
}
