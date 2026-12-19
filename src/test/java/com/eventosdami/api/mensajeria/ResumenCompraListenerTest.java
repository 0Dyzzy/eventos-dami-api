package com.eventosdami.api.mensajeria;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Base64;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;

import com.eventosdami.api.domain.ResumenCompraGuardado;
import com.eventosdami.api.error.MensajeResumenInvalidoException;
import com.eventosdami.api.service.ResumenCompraPersistenciaService;

@ExtendWith(MockitoExtension.class)
class ResumenCompraListenerTest {

	private static final byte[] PDF = "%PDF-1.4 resumen".getBytes(StandardCharsets.US_ASCII);

	@Mock
	private ResumenCompraPersistenciaService persistencia;

	private ResumenCompraListener listener;

	@BeforeEach
	void setUp() {
		listener = new ResumenCompraListener(persistencia);
	}

	@Test
	void guardaElResumenCuandoElMensajeEsValido() {
		when(persistencia.guardar(mensaje())).thenReturn((ResumenCompraGuardado) null);

		assertThatCode(() -> listener.consumir(mensaje())).doesNotThrowAnyException();

		verify(persistencia).guardar(mensaje());
	}

	@Test
	void rechazaElMensajeInvalidoSinReencolarloParaQueVayaALaDlq() {
		when(persistencia.guardar(any()))
				.thenThrow(new MensajeResumenInvalidoException("El archivo del resumen debe ser un PDF"));

		assertThatThrownBy(() -> listener.consumir(mensaje()))
				.isInstanceOf(AmqpRejectAndDontRequeueException.class)
				.hasMessageContaining("PDF");
	}

	@Test
	void relanzaLosErroresRecuperablesParaQueSeReintenten() {
		when(persistencia.guardar(any())).thenThrow(new IllegalStateException("Base de datos no disponible"));

		assertThatThrownBy(() -> listener.consumir(mensaje()))
				.isInstanceOf(IllegalStateException.class);
	}

	@Test
	void rechazaUnMensajeVacio() {
		assertThatThrownBy(() -> listener.consumir(null))
				.isInstanceOf(AmqpRejectAndDontRequeueException.class);

		verify(persistencia, never()).guardar(any());
	}

	@Test
	void elMensajeViajaConElPdfEnBase64YSusMetadatos() {
		ResumenCompraMensaje mensaje = mensaje();

		assertThat(mensaje.contenido()).isEqualTo(PDF);
		assertThat(mensaje.tamanio()).isEqualTo(PDF.length);
		assertThat(mensaje.compra().eventoNombre()).isEqualTo("Concierto de Rock");
	}

	private ResumenCompraMensaje mensaje() {
		return new ResumenCompraMensaje("6f1c2f9e-6f4a-4f1e-9d0a-2b7c1e5a9c11", 10L,
				new ResumenCompraMensaje.DatosCompra(1L, "Concierto de Rock",
						LocalDateTime.of(2030, 5, 20, 20, 0), 3, new BigDecimal("15000.00"),
						new BigDecimal("45000.00"), Instant.parse("2030-01-01T15:00:00Z")),
				"resumen-compra-10.pdf", "application/pdf", PDF.length, Base64.getEncoder().encodeToString(PDF),
				Instant.parse("2030-01-01T15:00:00Z"));
	}

}
