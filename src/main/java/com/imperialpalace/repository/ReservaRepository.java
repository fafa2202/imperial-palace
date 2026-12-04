package com.imperialpalace.repository;

import com.imperialpalace.model.Reserva;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface ReservaRepository extends JpaRepository<Reserva, String> {
    List<Reserva> findByContaEmailOrderByCriadoEmDesc(String contaEmail);
    List<Reserva> findByCheckin(LocalDate checkin);
    List<Reserva> findByCheckout(LocalDate checkout);
    List<Reserva> findByQuartoNumeroAndStatusIn(int quartoNumero, List<Reserva.Status> status);
    long countByStatus(Reserva.Status status);
    Optional<Reserva> findByPagamentoExternoId(String pagamentoExternoId);
    Optional<Reserva> findByPixDiferencaExternoId(String pixDiferencaExternoId);
    Optional<Reserva> findByPagamentoSaldoExternoId(String pagamentoSaldoExternoId);
}
