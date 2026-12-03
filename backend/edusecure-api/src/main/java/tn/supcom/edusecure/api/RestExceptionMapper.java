package tn.supcom.edusecure.api;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;
@Provider
public class RestExceptionMapper implements ExceptionMapper<WebApplicationException> {
    public Response toResponse(WebApplicationException e) { return ProblemResponses.build(e.getResponse().getStatus(),e.getResponse()); }
}
