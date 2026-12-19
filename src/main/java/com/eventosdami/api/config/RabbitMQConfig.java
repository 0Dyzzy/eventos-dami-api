package com.eventosdami.api.config;

import java.time.Duration;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.DefaultJacksonJavaTypeMapper;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.eventosdami.api.mensajeria.PublicadorResumenes;
import com.eventosdami.api.mensajeria.RabbitPublicadorResumenes;

import tools.jackson.databind.json.JsonMapper;

/**
 * Conecta la aplicación con RabbitMQ y declara la topología del resumen de
 * compra con un solo exchange y dos bindings:
 *
 * <pre>
 * exchange (direct)              cola
 * resumenes.exchange  ──►  resumenes.compra.guardar      (routing key: resumen.guardar)
 *                     └─►  resumenes.compra.guardar.dlq  (routing key: resumen.guardar.dlq)
 * </pre>
 *
 * La cola principal reenvía a la DLQ los mensajes que fallan tras los
 * reintentos configurados en {@code spring.rabbitmq.listener.simple.retry.*}.
 * El descarte usa el mismo exchange con otra routing key, así que el mensaje
 * muerto no vuelve a la cola de trabajo (no hay bucle). Los nombres se toman de
 * {@code app.mq.*} para poder cambiarlos sin tocar el código.
 */
@Configuration(proxyBeanMethods = false)
public class RabbitMQConfig {

	@Bean
	DirectExchange resumenesExchange(@Value("${app.mq.exchange}") String exchange) {
		return new DirectExchange(exchange, true, false);
	}

	@Bean
	Queue resumenesCola(@Value("${app.mq.queue}") String cola, @Value("${app.mq.exchange}") String exchange,
			@Value("${app.mq.dlq-routing-key}") String claveDlq) {
		return QueueBuilder.durable(cola)
				.deadLetterExchange(exchange)
				.deadLetterRoutingKey(claveDlq)
				.build();
	}

	@Bean
	Queue resumenesColaDlq(@Value("${app.mq.dlq}") String dlq) {
		return QueueBuilder.durable(dlq).build();
	}

	@Bean
	Binding resumenesBinding(Queue resumenesCola, DirectExchange resumenesExchange,
			@Value("${app.mq.routing-key}") String routingKey) {
		return BindingBuilder.bind(resumenesCola).to(resumenesExchange).with(routingKey);
	}

	@Bean
	Binding resumenesDlqBinding(Queue resumenesColaDlq, DirectExchange resumenesExchange,
			@Value("${app.mq.dlq-routing-key}") String claveDlq) {
		return BindingBuilder.bind(resumenesColaDlq).to(resumenesExchange).with(claveDlq);
	}

	/**
	 * Convierte los mensajes a JSON con el mismo {@link JsonMapper} que usa la
	 * API, de modo que las fechas y los {@code BigDecimal} viajan igual que en
	 * las respuestas HTTP. Solo se aceptan clases de los paquetes indicados al
	 * deserializar.
	 */
	@Bean
	MessageConverter converterDeMensajes(JsonMapper jsonMapper) {
		DefaultJacksonJavaTypeMapper mapper = new DefaultJacksonJavaTypeMapper();
		mapper.setTrustedPackages("com.eventosdami.api.mensajeria", "java.util", "java.lang");

		JacksonJsonMessageConverter converter = new JacksonJsonMessageConverter(jsonMapper);
		converter.setJavaTypeMapper(mapper);
		return converter;
	}

	@Bean
	@ConditionalOnProperty(name = "app.mq.publicador.rabbit", havingValue = "true", matchIfMissing = true)
	PublicadorResumenes rabbitPublicadorResumenes(RabbitTemplate rabbitTemplate,
			@Value("${app.mq.exchange}") String exchange, @Value("${app.mq.routing-key}") String routingKey,
			@Value("${app.mq.confirm-timeout:5s}") Duration timeout) {
		return new RabbitPublicadorResumenes(rabbitTemplate, exchange, routingKey, timeout);
	}

}
