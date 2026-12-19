package com.eventosdami.api.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/**
 * Resumen de compra que el consumidor guarda después de recibir el mensaje de
 * RabbitMQ.
 * <p>
 * La fila guarda el <em>snapshot</em> de los datos de la compra y la referencia
 * al PDF en S3 ({@code bucket} + {@code clave}). El binario no se duplica en la
 * base de datos. Hay un único resumen por compra (índice único en
 * {@code compra_id}), por lo que un mensaje reentregado no inserta otra fila.
 */
@Entity
@Table(name = "resumenes_compra",
		uniqueConstraints = @UniqueConstraint(name = "uk_resumenes_compra_compra", columnNames = "compra_id"))
public class ResumenCompraGuardado {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "compra_id", nullable = false)
	private Compra compra;

	@Column(name = "evento_nombre", nullable = false, length = 150)
	private String eventoNombre;

	@Column(name = "evento_fecha", nullable = false)
	private LocalDateTime eventoFecha;

	@Column(nullable = false)
	private int cantidad;

	@Column(name = "precio_unitario", nullable = false, precision = 12, scale = 2)
	private BigDecimal precioUnitario;

	@Column(name = "precio_total", nullable = false, precision = 12, scale = 2)
	private BigDecimal precioTotal;

	@Column(name = "fecha_compra", nullable = false)
	private Instant fechaCompra;

	@Column(name = "nombre_archivo", nullable = false, length = 120)
	private String nombreArchivo;

	@Column(name = "tipo_contenido", nullable = false, length = 100)
	private String tipoContenido;

	@Column(nullable = false)
	private long tamanio;

	@Column(nullable = false, length = 120)
	private String bucket;

	@Column(nullable = false, length = 255)
	private String clave;

	@Column(name = "mensaje_id", length = 64)
	private String mensajeId;

	@Column(name = "fecha_creacion", nullable = false)
	private Instant fechaCreacion;

	/** Requerido por JPA. */
	protected ResumenCompraGuardado() {
	}

	public ResumenCompraGuardado(Compra compra, String eventoNombre, LocalDateTime eventoFecha, int cantidad,
			BigDecimal precioUnitario, BigDecimal precioTotal, Instant fechaCompra, String nombreArchivo,
			String tipoContenido, long tamanio, String bucket, String clave, String mensajeId) {
		this.compra = compra;
		this.eventoNombre = eventoNombre;
		this.eventoFecha = eventoFecha;
		this.cantidad = cantidad;
		this.precioUnitario = precioUnitario;
		this.precioTotal = precioTotal;
		this.fechaCompra = fechaCompra;
		this.nombreArchivo = nombreArchivo;
		this.tipoContenido = tipoContenido;
		this.tamanio = tamanio;
		this.bucket = bucket;
		this.clave = clave;
		this.mensajeId = mensajeId;
		this.fechaCreacion = Instant.now();
	}

	public Long getId() {
		return id;
	}

	public Compra getCompra() {
		return compra;
	}

	public String getEventoNombre() {
		return eventoNombre;
	}

	public LocalDateTime getEventoFecha() {
		return eventoFecha;
	}

	public int getCantidad() {
		return cantidad;
	}

	public BigDecimal getPrecioUnitario() {
		return precioUnitario;
	}

	public BigDecimal getPrecioTotal() {
		return precioTotal;
	}

	public Instant getFechaCompra() {
		return fechaCompra;
	}

	public String getNombreArchivo() {
		return nombreArchivo;
	}

	public String getTipoContenido() {
		return tipoContenido;
	}

	public long getTamanio() {
		return tamanio;
	}

	public String getBucket() {
		return bucket;
	}

	public String getClave() {
		return clave;
	}

	public String getMensajeId() {
		return mensajeId;
	}

	public Instant getFechaCreacion() {
		return fechaCreacion;
	}

}
