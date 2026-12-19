package com.eventosdami.api.mensajeria;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Base64;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.AmqpConnectException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import com.eventosdami.api.error.PublicacionResumenException;

@ExtendWith(MockitoExtension.class)
class RabbitPublicadorResumenesTest {

	private static final byte[] PDF = "%PDF-1.4 resumen".getBytes(StandardCharsets.US_ASCII);

	@Mock
	private RabbitTemplate rabbitTemplate;

	private RabbitPublicadorResumenes publicador;

	@BeforeEach
	void setUp() {
		publicador = new RabbitPublicadorResumenes(rabbitTemplate, "resumenes.exchange", "resumen.guardar",
				Duration.ofSeconds(1));
	}

	@Test
	void publicaEnElExchangeYLaClaveConfiguradosConUnMensajePersistente() {
		publicador.publicar(mensaje());

		ArgumentCaptor<MessagePostProcessor> procesador = ArgumentCaptor.forClass(MessagePostProcessor.class);
		verify(rabbitTemplate).convertAndSend(eq("resumenes.exchange"), eq("resumen.guardar"),
				eq(mensaje()), procesador.capture(), any());

		Message mensaje = new Message(new byte[0]);
		procesador.getValue().postProcessMessage(mensaje);

		assertThat(mensaje.getMessageProperties().getDeliveryMode()).isEqualTo(MessageDeliveryMode.PERSISTENT);
	}

	@Test
	void traduceUnFalloDelBrokerAUnErrorDePublicacion() {
		doThrow(new AmqpConnectException(new java.net.ConnectException("Connection refused")))
				.when(rabbitTemplate)
				.convertAndSend(anyString(), anyString(), any(), any(MessagePostProcessor.class), any());

		assertThatThrownBy(() -> publicador.publicar(mensaje()))
				.isInstanceOf(PublicacionResumenException.class)
				.hasMessageContaining("compra 10")
				.hasCauseInstanceOf(AmqpConnectException.class);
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
