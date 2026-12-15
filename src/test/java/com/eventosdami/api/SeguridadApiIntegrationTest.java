package com.eventosdami.api;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Contrato de seguridad de la API: sin token JWT no se puede hacer nada, excepto
 * el endpoint de salud. No prueba el negocio (eso está en FlujoCompraIntegrationTest).
 */
@SpringBootTest(properties = SeguridadDePrueba.JWKS)
@AutoConfigureMockMvc
class SeguridadApiIntegrationTest {

	@Autowired
	private MockMvc mockMvc;

	@Test
	void healthNoExigeTokenParaLosHealthChecks() throws Exception {
		mockMvc.perform(get("/health"))
				.andExpect(status().isOk());
	}

	@Test
	void leerEventosSinTokenDevuelve401ConChallengeBearer() throws Exception {
		mockMvc.perform(get("/api/eventos"))
				.andExpect(status().isUnauthorized())
				// El challenge de OAuth2 apunta al documento de recursos protegidos,
				// no a un realm: es lo que le indica a Postman que pida un token.
				.andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, startsWith("Bearer ")));
	}

	@Test
	void crearEventoSinTokenDevuelve401() throws Exception {
		mockMvc.perform(post("/api/eventos")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{ "nombre": "Sin token", "fecha": "2030-01-01T00:00:00",
						  "precio": 1000, "entradasDisponibles": 1 }
						"""))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void comprarSinTokenDevuelve401() throws Exception {
		mockMvc.perform(post("/api/compras")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{ \"eventoId\": 1, \"cantidad\": 1 }"))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void unTokenQueNoEsUnJwtValidoSeRechaza() throws Exception {
		// Aquí sí pasa por el BearerTokenAuthenticationFilter: el decoder rechaza el
		// token antes de llegar al controlador.
		mockMvc.perform(get("/api/eventos").header(HttpHeaders.AUTHORIZATION, "Bearer esto-no-es-un-jwt"))
				.andExpect(status().isUnauthorized())
				.andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, containsString("invalid_token")));
	}

	@Test
	void conTokenValidoLaApiResponde() throws Exception {
		mockMvc.perform(get("/api/eventos").with(SeguridadDePrueba.admin()))
				.andExpect(status().isOk());
	}

	@Test
	void clienteSoloPuedeDescargarElPdf() throws Exception {
		// No puede listar eventos ni crear eventos.
		mockMvc.perform(get("/api/eventos").with(SeguridadDePrueba.cliente()))
				.andExpect(status().isForbidden());
		mockMvc.perform(post("/api/eventos")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{}")
				.with(SeguridadDePrueba.cliente()))
				.andExpect(status().isForbidden());

		// El endpoint del PDF sí pasa la autorización; con una compra inexistente
		// el controlador responde 404 (no 403).
		mockMvc.perform(get("/api/compras/999999/resumen").with(SeguridadDePrueba.cliente()))
				.andExpect(status().isNotFound());
	}

	@Test
	void adminPuedeAccederAlRestoDeEndpoints() throws Exception {
		mockMvc.perform(get("/api/eventos").with(SeguridadDePrueba.admin()))
				.andExpect(status().isOk());
	}

}
