package com.eventosdami.api.mensajeria;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import com.eventosdami.api.error.MensajeResumenInvalidoException;
import com.eventosdami.api.service.ResumenCompraPersistenciaService;

/**
 * Consumidor del resumen de compra. Escucha la cola
 * {@code resumenes.compra.guardar} y delega el guardado (S3 + base de datos) al
 * servicio de persistencia.
 * <p>
 * Manejo de errores:
 * <ul>
 * <li>mensaje inválido (no recuperable): se rechaza sin reencolar y termina en
 * la DLQ;</li>
 * <li>error recuperable (base de datos caída, timeout): se relanza para que
 * Spring AMQP reintente con espera creciente y, agotados los intentos, el
 * mensaje pase a la DLQ.</li>
 * </ul>
 */
@Component
public class ResumenCompraListener {

	private static final Logger log = LoggerFactory.getLogger(ResumenCompraListener.class);

	private final ResumenCompraPersistenciaService persistencia;

	public ResumenCompraListener(ResumenCompraPersistenciaService persistencia) {
		this.persistencia = persistencia;
	}

	@RabbitListener(queues = "${app.mq.queue}")
	public void consumir(ResumenCompraMensaje mensaje) {
		if (mensaje == null) {
			throw new AmqpRejectAndDontRequeueException("El mensaje recibido está vacío");
		}

		log.info("Mensaje {} recibido para la compra {}", mensaje.mensajeId(), mensaje.compraId());

		try {
			persistencia.guardar(mensaje);
		}
		catch (MensajeResumenInvalidoException ex) {
			log.error("El mensaje {} de la compra {} no es válido; se envía a la cola de descartes: {}",
					mensaje.mensajeId(), mensaje.compraId(), ex.getMessage());
			throw new AmqpRejectAndDontRequeueException(ex.getMessage(), ex);
		}
		catch (RuntimeException ex) {
			log.warn("Fallo al guardar el resumen de la compra {} (mensaje {}); se reintenta: {}", mensaje.compraId(),
					mensaje.mensajeId(), ex.getMessage(), ex);
			throw ex;
		}
	}

}
