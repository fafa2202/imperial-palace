package com.imperialpalace.repository;

import com.imperialpalace.model.StoryChat;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;

public interface StoryChatRepository extends JpaRepository<StoryChat, String> {

    /** Só os stories que ainda não expiraram (24h), do mais novo ao mais antigo. */
    List<StoryChat> findByExpiraEmAfterOrderByCriadoEmDesc(Instant agora);

    List<StoryChat> findByAutorEmail(String autorEmail);
}
