package com.eventosdami.api.mensajeria;

import java.time.Duration;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import com.eventosdami.api.error.PublicacionResumenException;

/**
 * Publica los resúmenes de compra en RabbitMQ usando {@link RabbitTemplate}.
 * <p>
 * El mensaje se envía como <strong>persistente</strong> y se espera la
 * confirmación del broker. Si el broker no responde, rechaza el mensaje o la
 * clave de enrutamiento no tiene cola asociada, se lanza
 * {@link PublicacionResumenException} para que la API responda {@code 503}.
 */
public class RabbitPublicadorResumenes implements PublicadorResumenes {

	private static final Logger log = LoggerFactory.getLogger(RabbitPublicadorResumenes.class);

	private final RabbitTemplate rabbitTemplate;

	private final String exchange;

	private final String routingKey;

	private final Duration timeout;

	public RabbitPublicadorResumenes(RabbitTemplate rabbitTemplate, String exchange, String routingKey,
			Duration timeout) {
		this.rabbitTemplate = rabbitTemplate;
		this.exchange = exchange;
		this.routingKey = routingKey;
		this.timeout = timeout;
	}

	@Override
	public void publicar(ResumenCompraMensaje mensaje) {
		CorrelationData correlacion = new CorrelationData(mensaje.mensajeId());

		try {
			rabbitTemplate.convertAndSend(exchange, routingKey, mensaje, persistente(), correlacion);
			esperarConfirmacion(correlacion);
			log.info("Resumen de la compra {} publicado en '{}' con la clave '{}' (mensaje {})",
					mensaje.compraId(), exchange, routingKey, mensaje.mensajeId());
		}
		catch (AmqpException ex) {
			throw new PublicacionResumenException("No se pudo publicar el resumen de la compra "
					+ mensaje.compraId() + " en RabbitMQ", ex);
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new PublicacionResumenException("Se interrumpió la publicación del resumen de la compra "
					+ mensaje.compraId(), ex);
		}
		catch (ExecutionException | TimeoutException ex) {
			throw new PublicacionResumenException("RabbitMQ no confirmó el resumen de la compra "
					+ mensaje.compraId(), ex);
		}
	}

	private MessagePostProcessor persistente() {
		return mensaje -> {
			mensaje.getMessageProperties().setDeliveryMode(MessageDeliveryMode.PERSISTENT);
			return mensaje;
		};
	}

	/**
	 * Espera la confirmación del broker solo si las confirmaciones están
	 * habilitadas ({@code spring.rabbitmq.publisher-confirm-type}).
	 */
	private void esperarConfirmacion(CorrelationData correlacion)
			throws ExecutionException, InterruptedException, TimeoutException {

		if (!(rabbitTemplate.getConnectionFactory() instanceof CachingConnectionFactory conexion)
				|| !conexion.isPublisherConfirms()) {
			return;
		}

		CorrelationData.Confirm confirmacion = correlacion.getFuture().get(timeout.toMillis(), TimeUnit.MILLISECONDS);

		if (!confirmacion.ack()) {
			throw new PublicacionResumenException("RabbitMQ rechazó el mensaje " + correlacion.getId() + ": "
					+ confirmacion.reason());
		}
		if (correlacion.getReturned() != null) {
			throw new PublicacionResumenException("El mensaje " + correlacion.getId() + " llegó al exchange '"
					+ exchange + "' pero ninguna cola escucha la clave '" + routingKey + "'");
		}
	}

}
