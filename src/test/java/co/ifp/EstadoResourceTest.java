package co.ifp;

import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Test;

import static io.restassured.RestAssured.given;
import static org.hamcrest.CoreMatchers.is;

@QuarkusTest
class EstadoResourceTest {

    @Test
    void responde_que_el_servicio_esta_activo() {
        given()
            .when().get("/estado")
            .then()
            .statusCode(200)
            .body(is("International Fast Pay activo"));
    }
}
