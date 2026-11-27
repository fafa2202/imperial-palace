package com.imperialpalace.repository;

import com.imperialpalace.model.Notificacao;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
public interface NotificacaoRepository extends JpaRepository<Notificacao, Long> {
    List<Notificacao> findByDestinatarioInOrderByCriadoEmDesc(List<String> destinatarios);
    long countByDestinatarioInAndLidaFalse(List<String> destinatarios);
}
