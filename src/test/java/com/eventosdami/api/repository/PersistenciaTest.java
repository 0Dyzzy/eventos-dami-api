package com.eventosdami.api.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;

import com.eventosdami.api.domain.Compra;
import com.eventosdami.api.domain.Evento;
import com.eventosdami.api.domain.ResumenCompraGuardado;

@DataJpaTest
class PersistenciaTest {

	@Autowired
	private EventoRepository eventoRepository;

	@Autowired
	private CompraRepository compraRepository;

	@Autowired
	private ResumenCompraRepository resumenCompraRepository;

	@Test
	void guardaYRecuperaEventos() {
		Evento guardado = eventoRepository.save(new Evento("Concierto de Rock",
				LocalDateTime.of(2030, 5, 20, 20, 0), new BigDecimal("15000.00"), 100));

		Evento recuperado = eventoRepository.findById(guardado.getId()).orElseThrow();

		assertThat(recuperado.getNombre()).isEqualTo("Concierto de Rock");
		assertThat(recuperado.getPrecio()).isEqualByComparingTo("15000.00");
		assertThat(recuperado.getEntradasDisponibles()).isEqualTo(100);
	}

	@Test
	void guardaCompraAsociadaAUnEvento() {
		Evento evento = eventoRepository.save(new Evento("Festival de Jazz",
				LocalDateTime.of(2030, 6, 1, 19, 30), new BigDecimal("25000.00"), 50));

		compraRepository.save(new Compra(evento, 2, new BigDecimal("25000.00"),
				new BigDecimal("50000.00"), Instant.now()));

		assertThat(compraRepository.findByEventoIdOrderByFechaCompraDesc(evento.getId()))
				.singleElement()
				.satisfies(compra -> {
					assertThat(compra.getEvento().getId()).isEqualTo(evento.getId());
					assertThat(compra.getCantidad()).isEqualTo(2);
					assertThat(compra.getPrecioTotal()).isEqualByComparingTo("50000.00");
				});
	}

	@Test
	void buscarParaActualizarDevuelveElEventoConLock() {
		Evento evento = eventoRepository.save(new Evento("Obra de Teatro",
				LocalDateTime.of(2030, 7, 10, 18, 0), new BigDecimal("8000.00"), 30));

		assertThat(eventoRepository.buscarParaActualizar(evento.getId()))
				.get()
				.extracting(Evento::getNombre)
				.isEqualTo("Obra de Teatro");
	}

	@Test
	void guardaElResumenDeUnaCompraYLoBuscaPorCompraId() {
		Evento evento = eventoRepository.save(new Evento("Concierto de Rock",
				LocalDateTime.of(2030, 5, 20, 20, 0), new BigDecimal("15000.00"), 100));
		Compra compra = compraRepository.save(new Compra(evento, 3, new BigDecimal("15000.00"),
				new BigDecimal("45000.00"), Instant.parse("2030-01-01T15:00:00Z")));

		resumenCompraRepository.save(new ResumenCompraGuardado(compra, "Concierto de Rock",
				LocalDateTime.of(2030, 5, 20, 20, 0), 3, new BigDecimal("15000.00"),
				new BigDecimal("45000.00"), Instant.parse("2030-01-01T15:00:00Z"), "resumen-compra-10.pdf",
				"application/pdf", 1024, "bucket", compra.getId() + "/resumen-compra-" + compra.getId() + ".pdf",
				"6f1c2f9e-6f4a-4f1e-9d0a-2b7c1e5a9c11"));

		assertThat(resumenCompraRepository.findByCompraId(compra.getId()))
				.get()
				.satisfies(resumen -> {
					assertThat(resumen.getCantidad()).isEqualTo(3);
					assertThat(resumen.getPrecioTotal()).isEqualByComparingTo("45000.00");
					assertThat(resumen.getBucket()).isEqualTo("bucket");
					assertThat(resumen.getClave()).endsWith("/resumen-compra-" + compra.getId() + ".pdf");
					assertThat(resumen.getFechaCreacion()).isNotNull();
				});

		assertThat(resumenCompraRepository.existsByCompraId(compra.getId())).isTrue();
	}

	@Test
	void unRedeliveryNoDuplicaElResumenDeLaCompra() {
		Evento evento = eventoRepository.save(new Evento("Festival de Jazz",
				LocalDateTime.of(2030, 6, 1, 19, 30), new BigDecimal("25000.00"), 50));
		Compra compra = compraRepository.save(new Compra(evento, 2, new BigDecimal("25000.00"),
				new BigDecimal("50000.00"), Instant.parse("2030-01-01T15:00:00Z")));

		resumenCompraRepository.save(resumen(compra));
		resumenCompraRepository.flush();

		assertThatThrownBy(() -> resumenCompraRepository.saveAndFlush(resumen(compra)))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	private ResumenCompraGuardado resumen(Compra compra) {
		return new ResumenCompraGuardado(compra, "Festival de Jazz", LocalDateTime.of(2030, 6, 1, 19, 30), 2,
				new BigDecimal("25000.00"), new BigDecimal("50000.00"), Instant.parse("2030-01-01T15:00:00Z"),
				"resumen-compra-" + compra.getId() + ".pdf", "application/pdf", 1024, "bucket",
				compra.getId() + "/resumen-compra-" + compra.getId() + ".pdf", "mensaje");
	}

}
