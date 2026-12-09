package com.imperialpalace.repository;

import com.imperialpalace.model.MensagemChat;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MensagemChatRepository extends JpaRepository<MensagemChat, Long> {

    List<MensagemChat> findByConversaIdOrderByCriadoEmAscIdAsc(String conversaId);

    List<MensagemChat> findByConversaId(String conversaId);

    /** Última mensagem da conversa (prévia da lista). */
    MensagemChat findFirstByConversaIdOrderByCriadoEmDescIdDesc(String conversaId);

    /** Não lidas do outro lado: EQUIPE→hóspede ou HOSPEDE→equipe. */
    long countByConversaIdAndRemetenteTipoAndLidaFalse(String conversaId, String remetenteTipo);

    List<MensagemChat> findByConversaIdAndRemetenteTipoAndLidaFalse(String conversaId, String remetenteTipo);
}
