package com.eventosdami.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.eventosdami.api.config.PublicadorResumenesDePruebaConfig.PublicadorResumenesEnMemoria;
import com.eventosdami.api.domain.Evento;
import com.eventosdami.api.mensajeria.ResumenCompraMensaje;
import com.eventosdami.api.repository.EventoRepository;
import com.jayway.jsonpath.JsonPath;

/**
 * Flujo completo del resumen de compra: el {@code POST} publica el mensaje en
 * la cola y el consumidor lo guarda (PDF en S3 y datos en la base de datos).
 * RabbitMQ y el bucket se sustituyen por dobles en memoria; no llama a ningún
 * servicio externo. Todas las peticiones llevan un JWT de administrador.
 */
@SpringBootTest(properties = SeguridadDePrueba.JWKS)
@AutoConfigureMockMvc
class ResumenCompraIntegrationTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private EventoRepository eventoRepository;

	@Autowired
	private PublicadorResumenesEnMemoria publicador;

	@Autowired
	private MessageConverter converter;

	@BeforeEach
	void setUp() {
		publicador.limpiar();
	}

	@Test
	void publicaElResumenYElConsumidorLoGuarda() throws Exception {
		long compraId = registrarCompra();

		// 1. Genera el archivo PDF para guardarlo en el computador.
		MvcResult generado = mockMvc.perform(
				get("/api/compras/{id}/resumen", compraId).with(SeguridadDePrueba.admin()))
				.andExpect(status().isOk())
				.andExpect(content().contentType(MediaType.APPLICATION_PDF))
				.andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
						containsString("resumen-compra-" + compraId + ".pdf")))
				.andReturn();

		byte[] pdf = generado.getResponse().getContentAsByteArray();
		assertThat(pdf).startsWith("%PDF".getBytes(StandardCharsets.US_ASCII));

		// 2. Publica el resumen en la cola (sin enviar archivo).
		String mensajeId = mockMvc.perform(
				post("/api/compras/{id}/resumen", compraId).with(SeguridadDePrueba.admin()))
				.andExpect(status().isAccepted())
				.andExpect(header().string(HttpHeaders.LOCATION, "/api/compras/" + compraId + "/resumen/guardado"))
				.andExpect(jsonPath("$.compraId").value((int) compraId))
				.andExpect(jsonPath("$.estado").value("EN_COLA"))
				.andReturn()
				.getResponse()
				.getContentAsString()
				.transform(this::mensajeId);

		assertThat(publicador.publicados()).singleElement()
				.satisfies(mensaje -> {
					assertThat(mensaje.mensajeId()).isEqualTo(mensajeId);
					assertThat(mensaje.contenido()).startsWith("%PDF".getBytes(StandardCharsets.US_ASCII));
				});

		// 3. El consumidor ya guardó los datos de la compra y la referencia al PDF.
		mockMvc.perform(get("/api/compras/{id}/resumen/guardado", compraId)
				.with(SeguridadDePrueba.admin()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.compraId").value((int) compraId))
				.andExpect(jsonPath("$.cantidad").value(3))
				.andExpect(jsonPath("$.precioTotal").value(45000.00))
				.andExpect(jsonPath("$.clave").value(compraId + "/resumen-compra-" + compraId + ".pdf"))
				.andExpect(jsonPath("$.mensajeId").value(mensajeId));

		mockMvc.perform(get("/api/compras/{id}/resumen/info", compraId).with(SeguridadDePrueba.admin()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.carpeta").value(String.valueOf(compraId)))
				.andExpect(jsonPath("$.clave").value(compraId + "/resumen-compra-" + compraId + ".pdf"));

		// 4. Descarga el resumen almacenado en S3.
		byte[] descargado = mockMvc.perform(
				get("/api/compras/{id}/resumen/s3", compraId).with(SeguridadDePrueba.admin()))
				.andExpect(status().isOk())
				.andExpect(content().contentType(MediaType.APPLICATION_PDF))
				.andReturn()
				.getResponse()
				.getContentAsByteArray();

		assertThat(descargado).startsWith("%PDF".getBytes(StandardCharsets.US_ASCII));

		// 5. Volver a publicar no duplica el resumen guardado (idempotencia).
		mockMvc.perform(post("/api/compras/{id}/resumen", compraId).with(SeguridadDePrueba.admin()))
				.andExpect(status().isAccepted());

		assertThat(publicador.publicados()).hasSize(2);

		mockMvc.perform(get("/api/compras/{id}/resumen/guardado", compraId)
				.with(SeguridadDePrueba.admin()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.mensajeId").value(mensajeId));

		// 6. Reemplaza el PDF con una versión corregida.
		byte[] corregido = "%PDF-1.7 resumen corregido de la compra 10".getBytes(StandardCharsets.US_ASCII);
		MockMultipartFile archivo = new MockMultipartFile("archivo", "resumen-corregido.pdf",
				MediaType.APPLICATION_PDF_VALUE, corregido);

		mockMvc.perform(multipart("/api/compras/{id}/resumen", compraId)
				.file(archivo)
				.with(peticion -> {
					peticion.setMethod("PUT");
					return peticion;
				}).with(SeguridadDePrueba.admin()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.tamanio").value(corregido.length));

		assertThat(mockMvc.perform(get("/api/compras/{id}/resumen/s3", compraId).with(SeguridadDePrueba.admin()))
				.andExpect(status().isOk())
				.andReturn()
				.getResponse()
				.getContentAsByteArray()).isEqualTo(corregido);

		// 7. Elimina el PDF de S3; la fila del resumen ya guardado permanece.
		mockMvc.perform(delete("/api/compras/{id}/resumen", compraId).with(SeguridadDePrueba.admin()))
				.andExpect(status().isNoContent());

		mockMvc.perform(get("/api/compras/{id}/resumen/s3", compraId).with(SeguridadDePrueba.admin()))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.title").value("Resumen no encontrado"));

		mockMvc.perform(get("/api/compras/{id}/resumen/guardado", compraId)
				.with(SeguridadDePrueba.admin()))
				.andExpect(status().isOk());
	}

	@Test
	void responde404EnElResumenGuardadoMientrasNoSeProcesaElMensaje() throws Exception {
		Evento evento = eventoRepository.save(new Evento("Evento sin resumen " + UUID.randomUUID(),
				LocalDateTime.of(2030, 5, 20, 20, 0), new BigDecimal("15000.00"), 100));

		MvcResult compra = mockMvc.perform(post("/api/compras")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"eventoId\": %d, \"cantidad\": 1}".formatted(evento.getId()))
				.with(SeguridadDePrueba.admin()))
				.andExpect(status().isCreated())
				.andReturn();

		Number compraId = JsonPath.read(compra.getResponse().getContentAsString(), "$.id");

		mockMvc.perform(get("/api/compras/{id}/resumen/guardado", compraId.longValue())
				.with(SeguridadDePrueba.admin()))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.title").value("Resumen no encontrado"));
	}

	@Test
	void convierteElMensajeAJsonYLoRecupera() {
		ResumenCompraMensaje original = new ResumenCompraMensaje("6f1c2f9e-6f4a-4f1e-9d0a-2b7c1e5a9c11", 10L,
				new ResumenCompraMensaje.DatosCompra(1L, "Concierto de Rock",
						LocalDateTime.of(2030, 5, 20, 20, 0), 3, new BigDecimal("15000.00"),
						new BigDecimal("45000.00"), Instant.parse("2030-01-01T15:00:00Z")),
				"resumen-compra-10.pdf", "application/pdf", 25,
				Base64.getEncoder().encodeToString("%PDF-1.4 resumen".getBytes(StandardCharsets.US_ASCII)),
				Instant.parse("2030-01-01T15:05:00Z"));

		Message mensaje = converter.toMessage(original, new MessageProperties());

		assertThat(mensaje.getMessageProperties().getContentType()).isEqualTo(MessageProperties.CONTENT_TYPE_JSON);
		assertThat(new String(mensaje.getBody(), StandardCharsets.UTF_8))
				.contains("\"contenidoBase64\"")
				.contains("Concierto de Rock");

		Object recibido = converter.fromMessage(mensaje);

		assertThat(recibido).isInstanceOf(ResumenCompraMensaje.class);
		ResumenCompraMensaje recuperado = (ResumenCompraMensaje) recibido;
		assertThat(recuperado.mensajeId()).isEqualTo(original.mensajeId());
		assertThat(recuperado.compraId()).isEqualTo(10L);
		assertThat(recuperado.compra().eventoNombre()).isEqualTo("Concierto de Rock");
		assertThat(recuperado.compra().eventoFecha()).isEqualTo(LocalDateTime.of(2030, 5, 20, 20, 0));
		assertThat(recuperado.compra().precioTotal()).isEqualByComparingTo("45000.00");
		assertThat(recuperado.compra().fechaCompra()).isEqualTo(Instant.parse("2030-01-01T15:00:00Z"));
		assertThat(recuperado.fechaGeneracion()).isEqualTo(Instant.parse("2030-01-01T15:05:00Z"));
		assertThat(recuperado.contenido()).isEqualTo(original.contenido());
	}

	private long registrarCompra() throws Exception {
		Evento evento = eventoRepository.save(new Evento("Concierto Integración " + UUID.randomUUID(),
				LocalDateTime.of(2030, 5, 20, 20, 0), new BigDecimal("15000.00"), 100));

		MvcResult compra = mockMvc.perform(post("/api/compras")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"eventoId\": %d, \"cantidad\": 3}".formatted(evento.getId()))
				.with(SeguridadDePrueba.admin()))
				.andExpect(status().isCreated())
				.andReturn();

		Number id = JsonPath.read(compra.getResponse().getContentAsString(), "$.id");
		return id.longValue();
	}

	private String mensajeId(String respuesta) {
		return JsonPath.read(respuesta, "$.mensajeId");
	}

}
