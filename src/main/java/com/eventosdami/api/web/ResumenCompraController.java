package com.eventosdami.api.web;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.eventosdami.api.almacenamiento.ResumenAlmacenado;
import com.eventosdami.api.error.ArchivoResumenInvalidoException;
import com.eventosdami.api.mensajeria.ResumenCompraMensaje;
import com.eventosdami.api.resumen.ClaveResumen;
import com.eventosdami.api.resumen.ResumenCompra;
import com.eventosdami.api.service.ResumenCompraPersistenciaService;
import com.eventosdami.api.service.ResumenCompraService;
import com.eventosdami.api.web.dto.ResumenAlmacenadoResponse;
import com.eventosdami.api.web.dto.ResumenEncoladoResponse;
import com.eventosdami.api.web.dto.ResumenGuardadoResponse;

/**
 * Administra el archivo de resumen de una compra.
 *
 * <ul>
 * <li>{@code GET /api/compras/{id}/resumen}: genera el PDF y lo entrega como
 * archivo descargable (se puede guardar en el computador).</li>
 * <li>{@code POST /api/compras/{id}/resumen}: publica el resumen en la cola de
 * RabbitMQ; el consumidor lo sube a S3 y lo guarda en la base de datos.</li>
 * <li>{@code GET /api/compras/{id}/resumen/guardado}: resumen ya persistido por
 * el consumidor.</li>
 * <li>{@code GET /api/compras/{id}/resumen/s3}: descarga el resumen desde S3.</li>
 * <li>{@code PUT /api/compras/{id}/resumen}: reemplaza el resumen en S3.</li>
 * <li>{@code DELETE /api/compras/{id}/resumen}: elimina el resumen de S3.</li>
 * <li>{@code GET /api/compras/{id}/resumen/info}: metadatos del resumen
 * guardado en S3.</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/compras/{id}/resumen")
public class ResumenCompraController {

	private final ResumenCompraService resumenService;

	private final ResumenCompraPersistenciaService persistenciaService;

	public ResumenCompraController(ResumenCompraService resumenService,
			ResumenCompraPersistenciaService persistenciaService) {
		this.resumenService = resumenService;
		this.persistenciaService = persistenciaService;
	}

	/** Genera el resumen de la compra y lo descarga como archivo PDF. */
	@GetMapping(produces = MediaType.APPLICATION_PDF_VALUE)
	public ResponseEntity<byte[]> generar(@PathVariable Long id) {
		return archivoPdf(resumenService.generar(id));
	}

	/**
	 * Publica el resumen en la cola de RabbitMQ y responde {@code 202 Accepted}.
	 * Acepta el archivo en el campo multipart {@code archivo}; si no se envía,
	 * el PDF se genera a partir de la compra registrada.
	 */
	@PostMapping
	public ResponseEntity<ResumenEncoladoResponse> publicar(@PathVariable Long id,
			@RequestParam(value = "archivo", required = false) MultipartFile archivo) {

		ResumenCompraMensaje mensaje = resumenService.publicar(id, leer(archivo));

		return ResponseEntity
				.accepted()
				.location(URI.create("/api/compras/" + id + "/resumen/guardado"))
				.body(ResumenEncoladoResponse.desde(mensaje));
	}

	/**
	 * Resumen que el consumidor ya guardó en la base de datos. Responde
	 * {@code 404} mientras el mensaje siga en la cola.
	 */
	@GetMapping(path = "/guardado")
	public ResumenGuardadoResponse guardado(@PathVariable Long id) {
		return ResumenGuardadoResponse.desde(persistenciaService.obtener(id));
	}

	/**
	 * Reemplaza el resumen guardado en S3, por ejemplo para corregir un error.
	 * Acepta el archivo en el campo multipart {@code archivo}; si no se envía,
	 * se regenera el PDF desde la compra.
	 */
	@PutMapping
	public ResumenAlmacenadoResponse reemplazar(@PathVariable Long id,
			@RequestParam(value = "archivo", required = false) MultipartFile archivo) {

		return ResumenAlmacenadoResponse.desde(id, resumenService.reemplazar(id, leer(archivo)));
	}

	/** Descarga el resumen guardado en S3. */
	@GetMapping(path = "/s3", produces = MediaType.APPLICATION_PDF_VALUE)
	public ResponseEntity<byte[]> descargar(@PathVariable Long id) {
		byte[] contenido = resumenService.descargar(id);

		return ResponseEntity.ok()
				.contentType(MediaType.APPLICATION_PDF)
				.header(HttpHeaders.CONTENT_DISPOSITION, adjunto(ClaveResumen.nombreArchivo(id)))
				.contentLength(contenido.length)
				.body(contenido);
	}

	/** Elimina el resumen de S3. */
	@DeleteMapping
	public ResponseEntity<Void> eliminar(@PathVariable Long id) {
		resumenService.eliminar(id);
		return ResponseEntity.noContent().build();
	}

	/** Metadatos del resumen guardado en S3 (bucket, carpeta, clave, tamaño y URL). */
	@GetMapping(path = "/info")
	public ResumenAlmacenadoResponse info(@PathVariable Long id) {
		return ResumenAlmacenadoResponse.desde(id, resumenService.obtener(id));
	}

	private ResponseEntity<byte[]> archivoPdf(ResumenCompra resumen) {
		return ResponseEntity.ok()
				.contentType(MediaType.APPLICATION_PDF)
				.header(HttpHeaders.CONTENT_DISPOSITION, adjunto(resumen.nombreArchivo()))
				.contentLength(resumen.tamanio())
				.body(resumen.contenido());
	}

	private String adjunto(String nombreArchivo) {
		return ContentDisposition.attachment()
				.filename(nombreArchivo, StandardCharsets.UTF_8)
				.build()
				.toString();
	}

	private byte[] leer(MultipartFile archivo) {
		if (archivo == null) {
			return null;
		}
		try {
			return archivo.getBytes();
		}
		catch (IOException ex) {
			throw new ArchivoResumenInvalidoException("No se pudo leer el archivo enviado", ex);
		}
	}

}
