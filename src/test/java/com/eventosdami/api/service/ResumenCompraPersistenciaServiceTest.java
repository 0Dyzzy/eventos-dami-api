package com.eventosdami.api.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.util.unit.DataSize;

import com.eventosdami.api.almacenamiento.AlmacenResumenes;
import com.eventosdami.api.almacenamiento.ResumenAlmacenado;
import com.eventosdami.api.domain.Compra;
import com.eventosdami.api.domain.Evento;
import com.eventosdami.api.domain.ResumenCompraGuardado;
import com.eventosdami.api.error.MensajeResumenInvalidoException;
import com.eventosdami.api.error.ResumenNoEncontradoException;
import com.eventosdami.api.mensajeria.ResumenCompraMensaje;
import com.eventosdami.api.repository.CompraRepository;
import com.eventosdami.api.repository.ResumenCompraRepository;

@ExtendWith(MockitoExtension.class)
class ResumenCompraPersistenciaServiceTest {

	private static final byte[] PDF = "%PDF-1.4 resumen recibido".getBytes(StandardCharsets.US_ASCII);

	@Mock
	private ResumenCompraRepository resumenRepository;

	@Mock
	private CompraRepository compraRepository;

	@Mock
	private AlmacenResumenes almacen;

	private ResumenCompraPersistenciaService persistencia;

	@BeforeEach
	void setUp() {
		persistencia = new ResumenCompraPersistenciaService(resumenRepository, compraRepository, almacen,
				DataSize.ofMegabytes(1));
	}

	@Test
	void subeElPdfYGuardaLosDatosDeLaCompra() {
		when(resumenRepository.findByCompraId(10L)).thenReturn(Optional.empty());
		when(compraRepository.findById(10L)).thenReturn(Optional.of(compra()));
		when(almacen.existe(10L)).thenReturn(false);
		when(almacen.subir(10L, PDF)).thenReturn(almacenado());
		when(resumenRepository.save(any())).thenAnswer(invocacion -> invocacion.getArgument(0));

		ResumenCompraGuardado guardado = persistencia.guardar(mensaje(PDF));

		ArgumentCaptor<ResumenCompraGuardado> capturado = ArgumentCaptor.forClass(ResumenCompraGuardado.class);
		verify(resumenRepository).save(capturado.capture());

		assertThat(capturado.getValue()).isSameAs(guardado);
		assertThat(guardado.getEventoNombre()).isEqualTo("Concierto de Rock");
		assertThat(guardado.getEventoFecha()).isEqualTo(LocalDateTime.of(2030, 5, 20, 20, 0));
		assertThat(guardado.getCantidad()).isEqualTo(3);
		assertThat(guardado.getPrecioUnitario()).isEqualByComparingTo("15000.00");
		assertThat(guardado.getPrecioTotal()).isEqualByComparingTo("45000.00");
		assertThat(guardado.getTamanio()).isEqualTo(PDF.length);
		assertThat(guardado.getBucket()).isEqualTo("bucket");
		assertThat(guardado.getClave()).isEqualTo("10/resumen-compra-10.pdf");
		assertThat(guardado.getMensajeId()).isEqualTo("6f1c2f9e-6f4a-4f1e-9d0a-2b7c1e5a9c11");
		assertThat(guardado.getFechaCreacion()).isNotNull();
	}

	@Test
	void sobrescribeElPdfSiElObjetoYaEstabaEnS3() {
		when(resumenRepository.findByCompraId(10L)).thenReturn(Optional.empty());
		when(compraRepository.findById(10L)).thenReturn(Optional.of(compra()));
		when(almacen.existe(10L)).thenReturn(true);
		when(almacen.reemplazar(10L, PDF)).thenReturn(almacenado());
		when(resumenRepository.save(any())).thenAnswer(invocacion -> invocacion.getArgument(0));

		persistencia.guardar(mensaje(PDF));

		verify(almacen).reemplazar(10L, PDF);
		verify(almacen, never()).subir(any(), any());
	}

	@Test
	void ignoraUnMensajeRepetidoSinVolverASubirElPdf() {
		ResumenCompraGuardado existente = new ResumenCompraGuardado(compra(), "Concierto de Rock",
				LocalDateTime.of(2030, 5, 20, 20, 0), 3, new BigDecimal("15000.00"), new BigDecimal("45000.00"),
				Instant.parse("2030-01-01T15:00:00Z"), "resumen-compra-10.pdf", "application/pdf", PDF.length,
				"bucket", "10/resumen-compra-10.pdf", "otro-mensaje");

		when(resumenRepository.findByCompraId(10L)).thenReturn(Optional.of(existente));

		assertThat(persistencia.guardar(mensaje(PDF))).isSameAs(existente);
		verifyNoInteractions(almacen, compraRepository);
		verify(resumenRepository, never()).save(any());
	}

	@Test
	void rechazaUnPdfQueNoEmpiezaConLaFirma() {
		when(resumenRepository.findByCompraId(10L)).thenReturn(Optional.empty());
		when(compraRepository.findById(10L)).thenReturn(Optional.of(compra()));

		byte[] noEsPdf = "no soy un pdf".getBytes(StandardCharsets.UTF_8);

		assertThatThrownBy(() -> persistencia.guardar(mensaje(noEsPdf)))
				.isInstanceOf(MensajeResumenInvalidoException.class)
				.hasMessageContaining("PDF");

		verifyNoInteractions(almacen);
	}

	@Test
	void rechazaUnMensajeSinContenido() {
		when(resumenRepository.findByCompraId(10L)).thenReturn(Optional.empty());
		when(compraRepository.findById(10L)).thenReturn(Optional.of(compra()));

		ResumenCompraMensaje vacio = new ResumenCompraMensaje("mensaje", 10L, datosCompra(),
				"resumen-compra-10.pdf", "application/pdf", 0, "", Instant.parse("2030-01-01T15:00:00Z"));

		assertThatThrownBy(() -> persistencia.guardar(vacio))
				.isInstanceOf(MensajeResumenInvalidoException.class)
				.hasMessageContaining("no trae el contenido");

		verifyNoInteractions(almacen);
	}

	@Test
	void rechazaUnPdfQueSuperaElTamanoMaximo() {
		when(resumenRepository.findByCompraId(10L)).thenReturn(Optional.empty());
		when(compraRepository.findById(10L)).thenReturn(Optional.of(compra()));

		byte[] enorme = new byte[(int) DataSize.ofMegabytes(1).toBytes() + 1];
		System.arraycopy("%PDF".getBytes(StandardCharsets.US_ASCII), 0, enorme, 0, 4);

		assertThatThrownBy(() -> persistencia.guardar(mensaje(enorme)))
				.isInstanceOf(MensajeResumenInvalidoException.class)
				.hasMessageContaining("tamaño máximo");
	}

	@Test
	void rechazaUnMensajeCuyoTamanoNoCoincideConElContenido() {
		when(resumenRepository.findByCompraId(10L)).thenReturn(Optional.empty());
		when(compraRepository.findById(10L)).thenReturn(Optional.of(compra()));

		ResumenCompraMensaje original = mensaje(PDF);
		ResumenCompraMensaje inconsistente = new ResumenCompraMensaje(original.mensajeId(), original.compraId(),
				original.compra(), original.nombreArchivo(), original.tipoContenido(), PDF.length + 10,
				original.contenidoBase64(), original.fechaGeneracion());

		assertThatThrownBy(() -> persistencia.guardar(inconsistente))
				.isInstanceOf(MensajeResumenInvalidoException.class)
				.hasMessageContaining("no coincide");
	}

	@Test
	void rechazaUnContenidoQueNoEsBase64() {
		when(resumenRepository.findByCompraId(10L)).thenReturn(Optional.empty());
		when(compraRepository.findById(10L)).thenReturn(Optional.of(compra()));

		ResumenCompraMensaje invalido = new ResumenCompraMensaje("mensaje", 10L, datosCompra(),
				"resumen-compra-10.pdf", "application/pdf", PDF.length, "%%% no es base64 %%%",
				Instant.parse("2030-01-01T15:00:00Z"));

		assertThatThrownBy(() -> persistencia.guardar(invalido))
				.isInstanceOf(MensajeResumenInvalidoException.class)
				.hasMessageContaining("Base64");
	}

	@Test
	void rechazaUnMensajeDeUnaCompraInexistente() {
		when(resumenRepository.findByCompraId(99L)).thenReturn(Optional.empty());
		when(compraRepository.findById(99L)).thenReturn(Optional.empty());

		ResumenCompraMensaje invalido = new ResumenCompraMensaje("mensaje", 99L, datosCompra(),
				"resumen-compra-99.pdf", "application/pdf", PDF.length,
				Base64.getEncoder().encodeToString(PDF), Instant.parse("2030-01-01T15:00:00Z"));

		assertThatThrownBy(() -> persistencia.guardar(invalido))
				.isInstanceOf(MensajeResumenInvalidoException.class)
				.hasMessageContaining("No existe una compra");

		verifyNoInteractions(almacen);
	}

	@Test
	void rechazaUnMensajeSinCompra() {
		assertThatThrownBy(() -> persistencia.guardar(null))
				.isInstanceOf(MensajeResumenInvalidoException.class)
				.hasMessageContaining("no indica la compra");
	}

	@Test
	void devuelveElResumenGuardado() {
		ResumenCompraGuardado guardado = new ResumenCompraGuardado(compra(), "Concierto de Rock",
				LocalDateTime.of(2030, 5, 20, 20, 0), 3, new BigDecimal("15000.00"), new BigDecimal("45000.00"),
				Instant.parse("2030-01-01T15:00:00Z"), "resumen-compra-10.pdf", "application/pdf", PDF.length,
				"bucket", "10/resumen-compra-10.pdf", "mensaje");

		when(resumenRepository.findByCompraId(10L)).thenReturn(Optional.of(guardado));

		assertThat(persistencia.obtener(10L)).isSameAs(guardado);
	}

	@Test
	void fallaSiElResumenTodaviaNoEstaGuardado() {
		when(resumenRepository.findByCompraId(10L)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> persistencia.obtener(10L))
				.isInstanceOf(ResumenNoEncontradoException.class)
				.hasMessageContaining("compra 10");
	}

	private Compra compra() {
		Evento evento = new Evento("Concierto de Rock", LocalDateTime.of(2030, 5, 20, 20, 0),
				new BigDecimal("15000.00"), 97);
		return new Compra(evento, 3, new BigDecimal("15000.00"), new BigDecimal("45000.00"),
				Instant.parse("2030-01-01T15:00:00Z"));
	}

	private ResumenCompraMensaje.DatosCompra datosCompra() {
		return new ResumenCompraMensaje.DatosCompra(1L, "Concierto de Rock",
				LocalDateTime.of(2030, 5, 20, 20, 0), 3, new BigDecimal("15000.00"),
				new BigDecimal("45000.00"), Instant.parse("2030-01-01T15:00:00Z"));
	}

	private ResumenCompraMensaje mensaje(byte[] contenido) {
		return new ResumenCompraMensaje("6f1c2f9e-6f4a-4f1e-9d0a-2b7c1e5a9c11", 10L, datosCompra(),
				"resumen-compra-10.pdf", "application/pdf", contenido.length,
				Base64.getEncoder().encodeToString(contenido), Instant.parse("2030-01-01T15:00:00Z"));
	}

	private ResumenAlmacenado almacenado() {
		return new ResumenAlmacenado("bucket", "10/resumen-compra-10.pdf", PDF.length, Instant.now(),
				"https://bucket.s3.amazonaws.com/10/resumen-compra-10.pdf");
	}

}
