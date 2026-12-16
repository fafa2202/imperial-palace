package com.imperialpalace.repository;

import com.imperialpalace.model.Reserva;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ReservaRepository extends JpaRepository<Reserva, String> {
    List<Reserva> findByContaEmailOrderByCriadoEmDesc(String contaEmail);
    List<Reserva> findByContaEmailOrderByCriadoEmDesc(String contaEmail, Pageable pageable);
    List<Reserva> findByCheckin(LocalDate checkin);
    List<Reserva> findByCheckout(LocalDate checkout);
    List<Reserva> findByQuartoNumeroAndStatusIn(int quartoNumero, List<Reserva.Status> status);
    long countByStatus(Reserva.Status status);
    long countByStatusIn(Collection<Reserva.Status> status);
    boolean existsByReciboNumero(String reciboNumero);
    Optional<Reserva> findByPagamentoExternoId(String pagamentoExternoId);
    Optional<Reserva> findByPixDiferencaExternoId(String pixDiferencaExternoId);
    Optional<Reserva> findByPagamentoSaldoExternoId(String pagamentoSaldoExternoId);
    List<Reserva> findAllByOrderByCriadoEmAsc(Pageable pageable);
    List<Reserva> findByStatusInAndCheckoutAfter(Collection<Reserva.Status> status, LocalDate checkout);
    List<Reserva> findByQuartoNumeroAndStatusInAndCheckoutAfterOrderByCheckinAsc(
            int quartoNumero, Collection<Reserva.Status> status, LocalDate checkout);

    /** Conflito de período num quarto (só reservas ativas), sem carregar a tabela toda. */
    @Query("select count(r) from Reserva r where r.quartoNumero = :quarto and r.status in :status "
            + "and (:ignorarId is null or r.id <> :ignorarId) "
            + "and r.checkin < :checkout and r.checkout > :checkin")
    long contarConflitos(@Param("quarto") int quarto, @Param("status") Collection<Reserva.Status> status,
                         @Param("ignorarId") String ignorarId,
                         @Param("checkin") LocalDate checkin, @Param("checkout") LocalDate checkout);

    /** Travas/PIX vencidos (para a expiração automática). */
    @Query("select r from Reserva r where "
            + "(r.status in :travaStatus and r.travaExpiraEm is not null and r.travaExpiraEm < :agora) "
            + "or (r.status = :pixStatus and r.pixExpiraEm is not null and r.pixExpiraEm < :agora)")
    List<Reserva> findExpiradas(@Param("travaStatus") Collection<Reserva.Status> travaStatus,
                                @Param("pixStatus") Reserva.Status pixStatus,
                                @Param("agora") Instant agora);

    /** Reservas que se sobrepõem a um período (KPIs), sem findAll. */
    @Query("select r from Reserva r where r.checkin <= :fim and r.checkout >= :inicio")
    List<Reserva> findSobrepostas(@Param("inicio") LocalDate inicio, @Param("fim") LocalDate fim);

    @Query("select r from Reserva r where r.status in :status and r.canceladoEm >= :inicio and r.canceladoEm < :fimExclusivo")
    List<Reserva> findCanceladasEntre(@Param("status") Collection<Reserva.Status> status,
                                      @Param("inicio") Instant inicio, @Param("fimExclusivo") Instant fimExclusivo);

    boolean existsByQuartoNumeroAndStatusInAndCheckoutGreaterThanEqual(
            int quartoNumero, Collection<Reserva.Status> status, LocalDate checkout);

    /** Reservas PAGA com PIX de diferença/saldo vencido (limpeza/confirmação). */
    @Query("select r from Reserva r where r.status = com.imperialpalace.model.Reserva.Status.PAGA "
            + "and ((r.pixDiferencaExpiraEm is not null and r.pixDiferencaExpiraEm < :agora "
            + "and r.pixDiferencaCopiaCola is not null) "
            + "or (r.pagamentoSaldoExternoId is not null and r.pixExpiraEm is not null "
            + "and r.pixExpiraEm < :agora))")
    List<Reserva> findPagasComPixVencido(@Param("agora") Instant agora);
}
