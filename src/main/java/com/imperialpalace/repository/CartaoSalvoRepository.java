package com.imperialpalace.repository;

import com.imperialpalace.model.CartaoSalvo;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
public interface CartaoSalvoRepository extends JpaRepository<CartaoSalvo, Long> {
    List<CartaoSalvo> findByContaEmailOrderByCriadoEmDesc(String contaEmail);
    long countByContaEmail(String contaEmail);
}
