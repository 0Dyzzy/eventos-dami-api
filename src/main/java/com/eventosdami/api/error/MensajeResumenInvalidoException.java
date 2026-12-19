package com.eventosdami.api.error;

/**
 * Se lanza cuando un mensaje de la cola no se puede procesar (sin contenido,
 * Base64 inválido, tamaño inconsistente o compra inexistente). Estos errores no
 * se reintentan: el mensaje se envía a la cola de descartes (DLQ).
 */
public class MensajeResumenInvalidoException extends RuntimeException {

	public MensajeResumenInvalidoException(String mensaje) {
		super(mensaje);
	}

	public MensajeResumenInvalidoException(String mensaje, Throwable causa) {
		super(mensaje, causa);
	}

}
