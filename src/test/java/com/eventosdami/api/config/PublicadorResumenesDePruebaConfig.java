package com.eventosdami.api.config;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.eventosdami.api.mensajeria.PublicadorResumenes;
import com.eventosdami.api.mensajeria.ResumenCompraListener;
import com.eventosdami.api.mensajeria.ResumenCompraMensaje;

/**
 * Sustituye a RabbitMQ en los tests: guarda los mensajes publicados y los
 * entrega al consumidor en el mismo hilo, sin broker. No forma parte de la
 * aplicación.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "app.mq.publicador.rabbit", havingValue = "false")
public class PublicadorResumenesDePruebaConfig {

	@Bean
	PublicadorResumenesEnMemoria publicadorResumenesDePrueba(ResumenCompraListener listener) {
		return new PublicadorResumenesEnMemoria(listener);
	}

	/** Publicador en memoria que entrega cada mensaje al {@code @RabbitListener}. */
	public static final class PublicadorResumenesEnMemoria implements PublicadorResumenes {

		private final List<ResumenCompraMensaje> publicados = new CopyOnWriteArrayList<>();

		private final ResumenCompraListener listener;

		PublicadorResumenesEnMemoria(ResumenCompraListener listener) {
			this.listener = listener;
		}

		@Override
		public void publicar(ResumenCompraMensaje mensaje) {
			publicados.add(mensaje);
			listener.consumir(mensaje);
		}

		/** Mensajes publicados, en orden. */
		public List<ResumenCompraMensaje> publicados() {
			return List.copyOf(publicados);
		}

		/** Vacía la lista de mensajes publicados (útil entre tests). */
		public void limpiar() {
			publicados.clear();
		}

	}

}
