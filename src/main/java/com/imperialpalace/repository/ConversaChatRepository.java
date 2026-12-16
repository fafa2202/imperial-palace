package com.imperialpalace.repository;

import com.imperialpalace.model.ConversaChat;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ConversaChatRepository extends JpaRepository<ConversaChat, String> {

    Optional<ConversaChat> findByHospedeEmailAndCanal(String hospedeEmail, String canal);

    List<ConversaChat> findByCanalOrderByAtualizadoEmDesc(String canal);

    List<ConversaChat> findByCanalOrderByAtualizadoEmDesc(String canal, Pageable pageable);

    List<ConversaChat> findByHospedeEmail(String hospedeEmail);
}
