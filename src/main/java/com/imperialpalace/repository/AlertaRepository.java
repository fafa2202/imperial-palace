package com.imperialpalace.repository;

import com.imperialpalace.model.Alerta;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;

public interface AlertaRepository extends JpaRepository<Alerta, Long> {
    List<Alerta> findByParaOrderByQuandoDesc(String para);
    List<Alerta> findAllByOrderByQuandoDesc(Pageable pageable);
    List<Alerta> findByReservaId(String reservaId);
    boolean existsByParaAndMensagemAndQuandoAfter(String para, String mensagem, Instant quando);
}
