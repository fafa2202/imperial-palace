package com.imperialpalace.repository;

import com.imperialpalace.model.Notificacao;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface NotificacaoRepository extends JpaRepository<Notificacao, Long> {
    List<Notificacao> findByDestinatarioInOrderByCriadoEmDesc(List<String> destinatarios);
    List<Notificacao> findByDestinatarioInOrderByCriadoEmDesc(List<String> destinatarios, Pageable pageable);
    long countByDestinatarioInAndLidaFalse(List<String> destinatarios);
    long countByDestinatarioAndLidaFalse(String destinatario);
}
