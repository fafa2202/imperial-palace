package com.imperialpalace.repository;

import com.imperialpalace.model.SessaoConta;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

public interface SessaoContaRepository extends JpaRepository<SessaoConta, String> {

    List<SessaoConta> findByContaEmail(String contaEmail);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Transactional
    @Query("delete from SessaoConta s where s.contaEmail = :email")
    void deleteByContaEmail(@Param("email") String email);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Transactional
    @Query("delete from SessaoConta s where s.contaEmail = :email and s.id <> :excetoId")
    void deleteByContaEmailExceto(@Param("email") String email, @Param("excetoId") String excetoId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Transactional
    @Query("delete from SessaoConta s where s.expiraEm < :agora")
    void deleteExpiradas(@Param("agora") Instant agora);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Transactional
    @Query("update SessaoConta s set s.contaEmail = :novo where s.contaEmail = :atual")
    void trocarEmail(@Param("atual") String atual, @Param("novo") String novo);
}
