package com.eventosdami.api.resumen;

import java.nio.charset.StandardCharsets;
import java.util.Optional;

import org.springframework.util.unit.DataSize;

/**
 * Reglas comunes para aceptar un archivo como resumen de compra: no vacío,
 * dentro del tamaño máximo y con la firma {@code %PDF}.
 * <p>
 * Lo usan tanto el productor (antes de publicar en la cola) como el consumidor
 * (antes de subir el PDF a S3).
 */
public final class ValidadorPdf {

	private static final byte[] FIRMA_PDF = "%PDF".getBytes(StandardCharsets.US_ASCII);

	private ValidadorPdf() {
	}

	/**
	 * Revisa el contenido del resumen.
	 *
	 * @return el motivo por el que el archivo no es válido, o vacío si es válido
	 */
	public static Optional<String> verificar(byte[] contenido, DataSize tamanoMaximo) {
		if (contenido == null || contenido.length == 0) {
			return Optional.of("El archivo del resumen está vacío");
		}
		if (contenido.length > tamanoMaximo.toBytes()) {
			return Optional.of(
					"El archivo del resumen supera el tamaño máximo de " + tamanoMaximo.toMegabytes() + " MB");
		}
		if (!esPdf(contenido)) {
			return Optional.of("El archivo del resumen debe ser un PDF");
		}
		return Optional.empty();
	}

	/** Indica si el contenido empieza con la firma {@code %PDF}. */
	public static boolean esPdf(byte[] contenido) {
		if (contenido == null || contenido.length < FIRMA_PDF.length) {
			return false;
		}
		for (int i = 0; i < FIRMA_PDF.length; i++) {
			if (contenido[i] != FIRMA_PDF[i]) {
				return false;
			}
		}
		return true;
	}

}
