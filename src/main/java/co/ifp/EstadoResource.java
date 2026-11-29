package co.ifp;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

@Path("/estado")
public class EstadoResource {

    @GET
    @Produces(MediaType.TEXT_PLAIN)
    public String estado() {
        return "International Fast Pay activo";
    }
}
