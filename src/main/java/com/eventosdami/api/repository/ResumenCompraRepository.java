package com.eventosdami.api.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.eventosdami.api.domain.ResumenCompraGuardado;

/**
 * Acceso a los resúmenes de compra que el consumidor guarda en la base de
 * datos. Hay a lo más un resumen por compra.
 */
public interface ResumenCompraRepository extends JpaRepository<ResumenCompraGuardado, Long> {

	Optional<ResumenCompraGuardado> findByCompraId(Long compraId);

	boolean existsByCompraId(Long compraId);

}
