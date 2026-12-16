package com.imperialpalace.repository;

import com.imperialpalace.model.MensagemChat;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;

public interface MensagemChatRepository extends JpaRepository<MensagemChat, Long> {

    List<MensagemChat> findByConversaIdOrderByCriadoEmAscIdAsc(String conversaId);

    List<MensagemChat> findByConversaIdOrderByCriadoEmDescIdDesc(String conversaId, Pageable pageable);

    List<MensagemChat> findByConversaId(String conversaId);

    List<MensagemChat> findByRemetenteEmailOrderByCriadoEmAsc(String remetenteEmail);

    long countByRemetenteEmailAndCriadoEmAfter(String remetenteEmail, Instant criadoEm);

    /** Última mensagem da conversa (prévia da lista). */
    MensagemChat findFirstByConversaIdOrderByCriadoEmDescIdDesc(String conversaId);

    /** Não lidas do outro lado: EQUIPE→hóspede ou HOSPEDE→equipe. */
    long countByConversaIdAndRemetenteTipoAndLidaFalse(String conversaId, String remetenteTipo);

    List<MensagemChat> findByConversaIdAndRemetenteTipoAndLidaFalse(String conversaId, String remetenteTipo);
}
