package com.eventosdami.api.web.dto;

import java.time.Instant;

import com.eventosdami.api.mensajeria.ResumenCompraMensaje;

/**
 * Respuesta del {@code POST /api/compras/{id}/resumen}: el resumen quedó
 * publicado en la cola y el consumidor lo guardará de forma asíncrona.
 *
 * @param compraId compra resumida
 * @param mensajeId identificador del mensaje publicado (para buscar en los logs
 * y en la cola)
 * @param estado siempre {@code EN_COLA} mientras el consumidor no lo procese
 * @param fechaGeneracion momento en que se publicó el mensaje
 */
public record ResumenEncoladoResponse(
		Long compraId,
		String mensajeId,
		String estado,
		Instant fechaGeneracion) {

	public static final String ESTADO_EN_COLA = "EN_COLA";

	public static ResumenEncoladoResponse desde(ResumenCompraMensaje mensaje) {
		return new ResumenEncoladoResponse(mensaje.compraId(), mensaje.mensajeId(), ESTADO_EN_COLA,
				mensaje.fechaGeneracion());
	}

}
