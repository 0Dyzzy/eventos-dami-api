package com.eventosdami.api.mensajeria;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.UUID;

import com.eventosdami.api.resumen.ResumenCompra;
import com.eventosdami.api.web.dto.CompraResponse;

/**
 * Mensaje que viaja por RabbitMQ para que el consumidor guarde el resumen de
 * una compra.
 * <p>
 * Es autocontenido: lleva el PDF en Base64 y una copia (snapshot) de los datos
 * de la compra, de modo que el consumidor no necesita consultar la base de
 * datos para emitir el comprobante.
 *
 * @param mensajeId identificador del mensaje (UUID) para trazabilidad
 * @param compraId id de la compra resumida
 * @param compra datos de la compra al momento de emitir el resumen
 * @param nombreArchivo nombre del PDF
 * @param tipoContenido tipo MIME del PDF ({@code application/pdf})
 * @param tamanio tamaño del PDF en bytes
 * @param contenidoBase64 contenido del PDF codificado en Base64
 * @param fechaGeneracion momento en que se publicó el mensaje
 */
public record ResumenCompraMensaje(
		String mensajeId,
		Long compraId,
		DatosCompra compra,
		String nombreArchivo,
		String tipoContenido,
		long tamanio,
		String contenidoBase64,
		Instant fechaGeneracion) {

	/**
	 * Datos de la compra que se guardan junto al resumen.
	 *
	 * @param eventoId id del evento comprado
	 * @param eventoNombre nombre del evento al momento de la compra
	 * @param eventoFecha fecha y hora del evento
	 * @param cantidad cantidad de entradas compradas
	 * @param precioUnitario precio de una entrada
	 * @param precioTotal total pagado
	 * @param fechaCompra fecha y hora de la compra
	 */
	public record DatosCompra(
			Long eventoId,
			String eventoNombre,
			LocalDateTime eventoFecha,
			int cantidad,
			BigDecimal precioUnitario,
			BigDecimal precioTotal,
			Instant fechaCompra) {
	}

	/** Construye el mensaje a partir de la compra y del PDF ya generado. */
	public static ResumenCompraMensaje desde(CompraResponse compra, ResumenCompra resumen) {
		return new ResumenCompraMensaje(
				UUID.randomUUID().toString(),
				compra.id(),
				new DatosCompra(compra.evento().id(), compra.evento().nombre(), compra.evento().fecha(),
						compra.cantidad(), compra.precioUnitario(), compra.precioTotal(), compra.fechaCompra()),
				resumen.nombreArchivo(),
				resumen.tipoContenido(),
				resumen.tamanio(),
				Base64.getEncoder().encodeToString(resumen.contenido()),
				Instant.now());
	}

	/**
	 * Decodifica el PDF que viaja en el mensaje.
	 *
	 * @throws IllegalArgumentException si el contenido no es Base64 válido
	 */
	public byte[] contenido() {
		return Base64.getDecoder().decode(contenidoBase64);
	}

}
