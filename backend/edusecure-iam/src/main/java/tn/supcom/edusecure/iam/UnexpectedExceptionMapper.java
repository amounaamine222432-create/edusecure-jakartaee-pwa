package tn.supcom.edusecure.iam;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;
@Provider
public class UnexpectedExceptionMapper implements ExceptionMapper<Exception> {
    public Response toResponse(Exception e) { return ProblemResponses.build(500); }
}
