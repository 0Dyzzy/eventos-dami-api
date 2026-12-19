package com.eventosdami.api.web.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;

import com.eventosdami.api.domain.ResumenCompraGuardado;

/**
 * Resumen de compra que el consumidor ya guardó en la base de datos, con la
 * referencia al PDF en S3.
 */
public record ResumenGuardadoResponse(
		Long compraId,
		String eventoNombre,
		LocalDateTime eventoFecha,
		int cantidad,
		BigDecimal precioUnitario,
		BigDecimal precioTotal,
		Instant fechaCompra,
		String nombreArchivo,
		String tipoContenido,
		long tamanio,
		String bucket,
		String clave,
		String mensajeId,
		Instant fechaCreacion) {

	public static ResumenGuardadoResponse desde(ResumenCompraGuardado resumen) {
		return new ResumenGuardadoResponse(
				resumen.getCompra().getId(),
				resumen.getEventoNombre(),
				resumen.getEventoFecha(),
				resumen.getCantidad(),
				resumen.getPrecioUnitario(),
				resumen.getPrecioTotal(),
				resumen.getFechaCompra(),
				resumen.getNombreArchivo(),
				resumen.getTipoContenido(),
				resumen.getTamanio(),
				resumen.getBucket(),
				resumen.getClave(),
				resumen.getMensajeId(),
				resumen.getFechaCreacion());
	}

}
