package com.eventosdami.api.error;

/**
 * Se lanza cuando el resumen no se puede publicar en RabbitMQ (broker caído,
 * mensaje no confirmado o sin cola asociada).
 */
public class PublicacionResumenException extends RuntimeException {

	public PublicacionResumenException(String mensaje) {
		super(mensaje);
	}

	public PublicacionResumenException(String mensaje, Throwable causa) {
		super(mensaje, causa);
	}

}
