package com.eventosdami.api.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.unit.DataSize;

import com.eventosdami.api.almacenamiento.AlmacenResumenes;
import com.eventosdami.api.almacenamiento.ResumenAlmacenado;
import com.eventosdami.api.error.ArchivoResumenInvalidoException;
import com.eventosdami.api.mensajeria.PublicadorResumenes;
import com.eventosdami.api.mensajeria.ResumenCompraMensaje;
import com.eventosdami.api.resumen.ClaveResumen;
import com.eventosdami.api.resumen.GeneradorResumenCompra;
import com.eventosdami.api.resumen.ResumenCompra;
import com.eventosdami.api.resumen.ValidadorPdf;
import com.eventosdami.api.web.dto.CompraResponse;

/**
 * Orquesta la generación del resumen de compra (semana 1) y su publicación en
 * la cola. El consumidor se encarga de subirlo a S3 y de guardarlo en la base
 * de datos.
 */
@Service
public class ResumenCompraService {

	private static final Logger log = LoggerFactory.getLogger(ResumenCompraService.class);

	private final CompraService compraService;

	private final GeneradorResumenCompra generador;

	private final AlmacenResumenes almacen;

	private final PublicadorResumenes publicador;

	private final DataSize tamanoMaximo;

	public ResumenCompraService(CompraService compraService, GeneradorResumenCompra generador,
			AlmacenResumenes almacen, PublicadorResumenes publicador,
			@Value("${app.resumen.tamano-maximo:10MB}") DataSize tamanoMaximo) {
		this.compraService = compraService;
		this.generador = generador;
		this.almacen = almacen;
		this.publicador = publicador;
		this.tamanoMaximo = tamanoMaximo;
	}

	/**
	 * Genera el PDF del resumen para que el cliente lo guarde en su computador.
	 */
	@Transactional(readOnly = true)
	public ResumenCompra generar(Long compraId) {
		CompraResponse compra = compraService.obtener(compraId);
		return generador.generar(compra);
	}

	/**
	 * Publica el resumen de la compra en la cola. Si no se recibe un archivo, se
	 * genera el PDF a partir de la compra registrada. El consumidor será quien
	 * lo suba a S3 y lo guarde en la base de datos.
	 */
	public ResumenCompraMensaje publicar(Long compraId, byte[] archivo) {
		CompraResponse compra = compraService.obtener(compraId);
		byte[] contenido = archivo == null ? generador.generar(compra).contenido() : validar(archivo);

		ResumenCompra resumen = new ResumenCompra(ClaveResumen.nombreArchivo(compraId),
				ClaveResumen.TIPO_CONTENIDO, contenido);
		ResumenCompraMensaje mensaje = ResumenCompraMensaje.desde(compra, resumen);

		publicador.publicar(mensaje);
		log.info("Resumen de la compra {} publicado en la cola (mensaje {})", compraId, mensaje.mensajeId());
		return mensaje;
	}

	/**
	 * Reemplaza el resumen ya guardado (por ejemplo, si se corrigió un error).
	 * Si no se recibe un archivo, se vuelve a generar el PDF desde la compra.
	 */
	public ResumenAlmacenado reemplazar(Long compraId, byte[] archivo) {
		CompraResponse compra = compraService.obtener(compraId);
		byte[] contenido = archivo == null ? generador.generar(compra).contenido() : validar(archivo);

		ResumenAlmacenado almacenado = almacen.reemplazar(compraId, contenido);
		log.info("Resumen de la compra {} reemplazado en {}/{}", compraId, almacenado.bucket(), almacenado.clave());
		return almacenado;
	}

	/** Metadatos del resumen guardado. */
	public ResumenAlmacenado obtener(Long compraId) {
		compraService.obtener(compraId);
		return almacen.obtener(compraId);
	}

	/** Contenido del resumen guardado. */
	public byte[] descargar(Long compraId) {
		compraService.obtener(compraId);
		return almacen.descargar(compraId);
	}

	/** Elimina el resumen guardado. */
	public void eliminar(Long compraId) {
		compraService.obtener(compraId);
		almacen.eliminar(compraId);
		log.info("Resumen de la compra {} eliminado del almacenamiento", compraId);
	}

	private byte[] validar(byte[] archivo) {
		ValidadorPdf.verificar(archivo, tamanoMaximo).ifPresent(motivo -> {
			throw new ArchivoResumenInvalidoException(motivo);
		});
		return archivo;
	}

}
