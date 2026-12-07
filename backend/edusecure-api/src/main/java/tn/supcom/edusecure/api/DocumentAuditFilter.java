package tn.supcom.edusecure.api;
import jakarta.inject.Inject;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerResponseContext;
import jakarta.ws.rs.container.ContainerResponseFilter;
import jakarta.ws.rs.ext.Provider;
import tn.supcom.edusecure.audit.AuditChain;
@Provider
@jakarta.enterprise.context.RequestScoped
public class DocumentAuditFilter implements ContainerResponseFilter {
    @Inject AuditRuntime runtime;
    @jakarta.ws.rs.core.Context jakarta.servlet.http.HttpServletRequest request;
    public void filter(ContainerRequestContext req, ContainerResponseContext res) {
        AuditChain.Action action = documentAction(
                req.getMethod(),
                request.getRequestURI(),
                request.getContextPath());
        if(action==null || Boolean.TRUE.equals(request.getAttribute("audit.committed"))) return;
        var security=req.getSecurityContext();
        var principal=security==null?null:security.getUserPrincipal();
        int status=res.getStatus();
        var outcome=switch(status) { case 401,403 -> AuditChain.Outcome.DENIED; case 404 -> AuditChain.Outcome.NOT_FOUND; default -> status>=400?AuditChain.Outcome.FAILURE:AuditChain.Outcome.SUCCESS; };
        if(request.getAttribute("audit.outcome") instanceof AuditChain.Outcome value && status<400) outcome=value;
        java.util.UUID resource=request.getAttribute("audit.resource") instanceof java.util.UUID id?id:null;
        try { runtime.audit().append(principal==null?null:principal.getName(),action,resource,outcome); }
        catch(RuntimeException e) {
            // Never return success when the required audit write fails.
            var problem=ProblemResponses.build(503); res.setStatus(503); res.getHeaders().remove("Content-Length"); res.getHeaders().putAll(problem.getHeaders()); res.setEntity(problem.getEntity(),new java.lang.annotation.Annotation[0],problem.getMediaType());
        }
    }

    /**
     * Resolve the document operation from the servlet request URI.
     * Do not depend on JAX-RS provider-specific relative path formatting.
     */
    static AuditChain.Action documentAction(
            String method, String uri, String contextPath) {

        if (!"POST".equals(method)
                || uri == null
                || contextPath == null
                || !uri.startsWith(contextPath)) {
            return null;
        }

        String path = uri.substring(contextPath.length());

        return switch (path) {
            case "/api/documents" ->
                AuditChain.Action.DOCUMENT_ISSUE;

            case "/api/documents/verify" ->
                AuditChain.Action.DOCUMENT_VERIFY;

            default -> null;
        };
    }
}
