package com.imperialpalace.repository;

import com.imperialpalace.model.NotificacaoLeitura;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface NotificacaoLeituraRepository extends JpaRepository<NotificacaoLeitura, Long> {
    List<NotificacaoLeitura> findByContaEmail(String contaEmail);
    boolean existsByContaEmailAndNotificacaoId(String contaEmail, Long notificacaoId);
    void deleteByContaEmail(String contaEmail);
}
