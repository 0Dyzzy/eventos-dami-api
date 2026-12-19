package com.eventosdami.api.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.util.unit.DataSize;

import com.eventosdami.api.almacenamiento.AlmacenResumenes;
import com.eventosdami.api.almacenamiento.ResumenAlmacenado;
import com.eventosdami.api.domain.Compra;
import com.eventosdami.api.domain.ResumenCompraGuardado;
import com.eventosdami.api.error.MensajeResumenInvalidoException;
import com.eventosdami.api.error.ResumenNoEncontradoException;
import com.eventosdami.api.mensajeria.ResumenCompraMensaje;
import com.eventosdami.api.repository.CompraRepository;
import com.eventosdami.api.repository.ResumenCompraRepository;
import com.eventosdami.api.resumen.ValidadorPdf;

/**
 * Guarda el resumen que llega por la cola: sube el PDF a S3 y registra los
 * datos de la compra en {@code resumenes_compra}.
 * <p>
 * Es idempotente: si la compra ya tiene un resumen guardado, el mensaje se
 * ignora (el reintento de una entrega no duplica la fila). S3 y la base de
 * datos no comparten transacción; si falla el {@code INSERT} el mensaje se
 * reentrega y la clave determinista de S3 se sobrescribe sin duplicar el PDF.
 */
@Service
public class ResumenCompraPersistenciaService {

	private static final Logger log = LoggerFactory.getLogger(ResumenCompraPersistenciaService.class);

	private final ResumenCompraRepository resumenRepository;

	private final CompraRepository compraRepository;

	private final AlmacenResumenes almacen;

	private final DataSize tamanoMaximo;

	public ResumenCompraPersistenciaService(ResumenCompraRepository resumenRepository,
			CompraRepository compraRepository, AlmacenResumenes almacen,
			@Value("${app.resumen.tamano-maximo:10MB}") DataSize tamanoMaximo) {
		this.resumenRepository = resumenRepository;
		this.compraRepository = compraRepository;
		this.almacen = almacen;
		this.tamanoMaximo = tamanoMaximo;
	}

	/**
	 * Guarda el resumen del mensaje: PDF en S3 y datos en la base de datos.
	 *
	 * @return el resumen guardado (el existente si el mensaje estaba repetido)
	 * @throws MensajeResumenInvalidoException si el mensaje no se puede procesar
	 */
	@Transactional
	public ResumenCompraGuardado guardar(ResumenCompraMensaje mensaje) {
		if (mensaje == null || mensaje.compraId() == null) {
			throw new MensajeResumenInvalidoException("El mensaje no indica la compra");
		}

		Long compraId = mensaje.compraId();
		ResumenCompraGuardado existente = resumenRepository.findByCompraId(compraId).orElse(null);

		if (existente != null) {
			log.info("La compra {} ya tiene resumen guardado; se ignora el mensaje {}", compraId, mensaje.mensajeId());
			return existente;
		}

		Compra compra = compraRepository.findById(compraId)
				.orElseThrow(() -> new MensajeResumenInvalidoException("No existe una compra con id " + compraId));

		byte[] contenido = validar(mensaje);
		ResumenAlmacenado referencia = subirPdf(compraId, contenido);

		ResumenCompraGuardado guardado = new ResumenCompraGuardado(compra, mensaje.compra().eventoNombre(),
				mensaje.compra().eventoFecha(), mensaje.compra().cantidad(), mensaje.compra().precioUnitario(),
				mensaje.compra().precioTotal(), mensaje.compra().fechaCompra(), mensaje.nombreArchivo(),
				mensaje.tipoContenido(), contenido.length, referencia.bucket(), referencia.clave(),
				mensaje.mensajeId());

		ResumenCompraGuardado resultado = resumenRepository.save(guardado);
		log.info("Resumen de la compra {} guardado en {}/{} (mensaje {})", compraId, referencia.bucket(),
				referencia.clave(), mensaje.mensajeId());
		return resultado;
	}

	/** Resumen ya guardado de una compra. */
	@Transactional(readOnly = true)
	public ResumenCompraGuardado obtener(Long compraId) {
		return resumenRepository.findByCompraId(compraId)
				.orElseThrow(() -> new ResumenNoEncontradoException(
						"El resumen de la compra " + compraId + " todavía no está guardado"));
	}

	/**
	 * Sube el PDF con la clave determinista de la compra. Si el objeto ya
	 * existiera (por ejemplo, un reintento anterior), se sobrescribe.
	 */
	private ResumenAlmacenado subirPdf(Long compraId, byte[] contenido) {
		if (almacen.existe(compraId)) {
			return almacen.reemplazar(compraId, contenido);
		}
		return almacen.subir(compraId, contenido);
	}

	private byte[] validar(ResumenCompraMensaje mensaje) {
		if (mensaje.compra() == null) {
			throw new MensajeResumenInvalidoException("El mensaje no trae los datos de la compra");
		}
		if (!StringUtils.hasText(mensaje.contenidoBase64())) {
			throw new MensajeResumenInvalidoException("El mensaje no trae el contenido del resumen");
		}

		byte[] contenido;
		try {
			contenido = mensaje.contenido();
		}
		catch (IllegalArgumentException ex) {
			throw new MensajeResumenInvalidoException("El contenido del resumen no es Base64 válido", ex);
		}

		if (contenido.length != mensaje.tamanio()) {
			throw new MensajeResumenInvalidoException("El tamaño del mensaje (" + mensaje.tamanio()
					+ " bytes) no coincide con el contenido recibido (" + contenido.length + " bytes)");
		}

		ValidadorPdf.verificar(contenido, tamanoMaximo)
				.ifPresent(motivo -> {
					throw new MensajeResumenInvalidoException(motivo);
				});

		return contenido;
	}

}
