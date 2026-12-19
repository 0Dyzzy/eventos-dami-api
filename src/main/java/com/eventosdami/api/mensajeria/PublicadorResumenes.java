package com.eventosdami.api.mensajeria;

/**
 * Puerto de salida para publicar los resúmenes de compra en una cola de
 * mensajes ({@link RabbitPublicadorResumenes}).
 * <p>
 * El dominio no depende de AMQP: los tests pueden sustituir esta interfaz por
 * un publicador en memoria.
 */
public interface PublicadorResumenes {

	/**
	 * Publica el resumen para que el consumidor lo guarde.
	 *
	 * @throws com.eventosdami.api.error.PublicacionResumenException si el
	 * mensaje no se puede publicar o el broker no lo confirma
	 */
	void publicar(ResumenCompraMensaje mensaje);

}
