package tn.supcom.edusecure.iam;

import jakarta.annotation.security.PermitAll;
import jakarta.annotation.security.RolesAllowed;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.json.Json;
import jakarta.json.JsonArray;
import jakarta.json.JsonArrayBuilder;
import jakarta.json.JsonObject;
import jakarta.json.JsonString;
import jakarta.json.JsonValue;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.PATCH;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.SecurityContext;
import tn.supcom.edusecure.persistence.IdentityConflictException;
import tn.supcom.edusecure.persistence.UserAccount;
import tn.supcom.edusecure.security.IamService;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Path("/iam")
@RequestScoped
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
public class IamResource {

    @Inject
    IamService iamService;

    @POST
    @Path("/register")
    @PermitAll
    public Response register(JsonObject body) {
        try {
            UserAccount user = iamService.register(
                    requiredString(body, "email"),
                    requiredString(body, "displayName"),
                    requiredString(body, "password").toCharArray());
            return Response.status(Response.Status.CREATED)
                    .entity(userJson(user))
                    .build();
        } catch (IdentityConflictException exception) {
            return error(Response.Status.CONFLICT, "Account already exists");
        } catch (IllegalArgumentException exception) {
            return error(Response.Status.BAD_REQUEST, exception.getMessage());
        }
    }

    @POST
    @Path("/login")
    @PermitAll
    public Response login(JsonObject body) {
        try {
            var result = iamService.login(
                    requiredString(body, "email"),
                    requiredString(body, "password").toCharArray());
            if (result.isEmpty()) {
                return error(Response.Status.UNAUTHORIZED,
                        "Invalid email or password");
            }
            return Response.ok(Json.createObjectBuilder()
                    .add("access_token", result.get().accessToken())
                    .add("token_type", "Bearer")
                    .add("expires_in", result.get().expiresInSeconds())
                    .build())
                    .header("Cache-Control", "no-store")
                    .header("Pragma", "no-cache")
                    .build();
        } catch (IllegalArgumentException exception) {
            return error(Response.Status.UNAUTHORIZED,
                    "Invalid email or password");
        }
    }

    @GET
    @Path("/me")
    @RolesAllowed({"ADMIN", "ISSUER", "TEACHER", "STUDENT"})
    public Response currentUser(@Context SecurityContext securityContext) {
        try {
            return Response.ok(userJson(
                    iamService.requireUser(currentUserId(securityContext))))
                    .build();
        } catch (IllegalArgumentException exception) {
            return error(Response.Status.NOT_FOUND, "User not found");
        }
    }

    @PATCH
    @Path("/me")
    @RolesAllowed({"ADMIN", "ISSUER", "TEACHER", "STUDENT"})
    public Response updateProfile(JsonObject body,
                                  @Context SecurityContext securityContext) {
        try {
            UserAccount user = iamService.updateDisplayName(
                    currentUserId(securityContext),
                    requiredString(body, "displayName"));
            return Response.ok(userJson(user)).build();
        } catch (IllegalArgumentException exception) {
            return error(Response.Status.BAD_REQUEST, exception.getMessage());
        }
    }

    @PATCH
    @Path("/me/password")
    @RolesAllowed({"ADMIN", "ISSUER", "TEACHER", "STUDENT"})
    public Response changePassword(JsonObject body,
                                   @Context SecurityContext securityContext) {
        try {
            iamService.changePassword(
                    currentUserId(securityContext),
                    requiredString(body, "currentPassword").toCharArray(),
                    requiredString(body, "newPassword").toCharArray());
            return Response.noContent().build();
        } catch (IllegalArgumentException exception) {
            return error(Response.Status.BAD_REQUEST, exception.getMessage());
        }
    }

    @GET
    @Path("/users")
    @RolesAllowed("ADMIN")
    public Response listUsers(@QueryParam("limit") Integer requestedLimit) {
        int limit = requestedLimit == null ? 100 : requestedLimit;
        try {
            return Response.ok(usersJson(iamService.listUsers(limit))).build();
        } catch (IllegalArgumentException exception) {
            return error(Response.Status.BAD_REQUEST, exception.getMessage());
        }
    }

    @GET
    @Path("/users/{id}")
    @RolesAllowed("ADMIN")
    public Response getUser(@PathParam("id") String id) {
        try {
            return Response.ok(userJson(
                    iamService.requireUser(UUID.fromString(id))))
                    .build();
        } catch (IllegalArgumentException exception) {
            return error(Response.Status.NOT_FOUND, "User not found");
        }
    }

    @PATCH
    @Path("/users/{id}/active")
    @RolesAllowed("ADMIN")
    public Response setUserActive(@PathParam("id") String id,
                                  JsonObject body) {
        try {
            UUID userId = UUID.fromString(id);
            JsonValue.ValueType activeType =
                    requiredValue(body, "active").getValueType();
            if (activeType != JsonValue.ValueType.TRUE
                    && activeType != JsonValue.ValueType.FALSE) {
                throw new IllegalArgumentException("Active must be a boolean");
            }
            iamService.setUserActive(
                    userId, activeType == JsonValue.ValueType.TRUE);
            return Response.noContent().build();
        } catch (IdentityConflictException exception) {
            return error(Response.Status.CONFLICT, exception.getMessage());
        } catch (IllegalArgumentException exception) {
            return error(Response.Status.BAD_REQUEST, exception.getMessage());
        }
    }

    @PUT
    @Path("/users/{id}/roles")
    @RolesAllowed("ADMIN")
    public Response setUserRoles(@PathParam("id") String id,
                                 JsonObject body) {
        try {
            return Response.ok(userJson(iamService.setUserRoles(
                    UUID.fromString(id), requiredRoles(body))))
                    .build();
        } catch (IdentityConflictException exception) {
            return error(Response.Status.CONFLICT, exception.getMessage());
        } catch (IllegalArgumentException exception) {
            return error(Response.Status.BAD_REQUEST, exception.getMessage());
        }
    }

    @GET
    @Path("/roles")
    @RolesAllowed("ADMIN")
    public Response listRoles() {
        JsonArrayBuilder result = Json.createArrayBuilder();
        iamService.listRoles().forEach(result::add);
        return Response.ok(Json.createObjectBuilder()
                .add("roles", result)
                .build()).build();
    }

    @POST
    @Path("/roles")
    @RolesAllowed("ADMIN")
    public Response createRole(JsonObject body) {
        try {
            String name = requiredString(body, "name").strip();
            iamService.createRole(name, requiredString(body, "description"));
            return Response.status(Response.Status.CREATED)
                    .entity(Json.createObjectBuilder().add("name", name).build())
                    .build();
        } catch (IdentityConflictException exception) {
            return error(Response.Status.CONFLICT, "Role already exists");
        } catch (IllegalArgumentException exception) {
            return error(Response.Status.BAD_REQUEST, exception.getMessage());
        }
    }

    @DELETE
    @Path("/roles/{name}")
    @RolesAllowed("ADMIN")
    public Response deleteRole(@PathParam("name") String name) {
        try {
            iamService.deleteRole(name);
            return Response.noContent().build();
        } catch (IdentityConflictException exception) {
            return error(Response.Status.CONFLICT, exception.getMessage());
        } catch (IllegalArgumentException exception) {
            return error(Response.Status.BAD_REQUEST, exception.getMessage());
        }
    }

    private static UUID currentUserId(SecurityContext securityContext) {
        if (securityContext.getUserPrincipal() == null) {
            throw new IllegalArgumentException("Authenticated user is required");
        }
        return UUID.fromString(
                securityContext.getUserPrincipal().getName());
    }

    private static String requiredString(JsonObject body, String name) {
        JsonValue value = requiredValue(body, name);
        if (value.getValueType() != JsonValue.ValueType.STRING) {
            throw new IllegalArgumentException(name + " must be a string");
        }
        return body.getString(name);
    }

    private static JsonValue requiredValue(JsonObject body, String name) {
        if (body == null || !body.containsKey(name)
                || body.isNull(name)) {
            throw new IllegalArgumentException(name + " is required");
        }
        return body.get(name);
    }

    private static Set<String> requiredRoles(JsonObject body) {
        JsonValue value = requiredValue(body, "roles");
        if (value.getValueType() != JsonValue.ValueType.ARRAY) {
            throw new IllegalArgumentException("roles must be an array");
        }
        JsonArray array = body.getJsonArray("roles");
        Set<String> roles = new HashSet<>();
        for (JsonValue item : array) {
            if (item.getValueType() != JsonValue.ValueType.STRING
                    || !roles.add(((JsonString) item).getString())) {
                throw new IllegalArgumentException("Invalid role list");
            }
        }
        return Set.copyOf(roles);
    }

    private static JsonObject userJson(UserAccount user) {
        JsonArrayBuilder roles = Json.createArrayBuilder();
        user.roles().stream().sorted().forEach(roles::add);
        return Json.createObjectBuilder()
                .add("id", user.id().toString())
                .add("email", user.email())
                .add("displayName", user.displayName())
                .add("active", user.active())
                .add("roles", roles)
                .build();
    }

    private static JsonArray usersJson(List<UserAccount> users) {
        JsonArrayBuilder result = Json.createArrayBuilder();
        users.forEach(user -> result.add(userJson(user)));
        return result.build();
    }

    private static Response error(Response.Status status, String message) {
        return Response.status(status)
                .entity(Json.createObjectBuilder()
                        .add("error", message)
                        .build())
                .build();
    }
}
