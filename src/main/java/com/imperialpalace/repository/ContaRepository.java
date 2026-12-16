package com.imperialpalace.repository;

import com.imperialpalace.model.Conta;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;

public interface ContaRepository extends JpaRepository<Conta, String> {
    List<Conta> findByTipo(String tipo);
    long countByTipo(String tipo);
    List<Conta> findAllByOrderByCriadoEmAsc(Pageable pageable);
    List<Conta> findAllByOrderByEmailAsc(Pageable pageable);
    List<Conta> findByEmailStartingWithAndCriadoEmBefore(String prefixo, Instant criadoEm);
}
