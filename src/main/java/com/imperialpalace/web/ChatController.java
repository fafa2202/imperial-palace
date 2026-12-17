package com.imperialpalace.web;

import com.imperialpalace.auth.AuthService;
import com.imperialpalace.auth.Usuario;
import com.imperialpalace.service.ChatService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.util.List;
import java.util.Map;

/**
 * API do Chat ao vivo (§44). Token no header X-Auth-Token, como o resto.
 *
 * Hóspede (só logado): lista os 4 canais, abre a conversa, envia texto
 * e/ou foto, marca como lida, posta e apaga o próprio story, vê os stories.
 * Equipe: só quem tem canal de chat (Recepção, Concierge, Spa ou
 * Restaurante) lista e responde a fila do seu canal, marca como lida e
 * remove mensagem imprópria; qualquer cargo da equipe remove qualquer
 * story. Sem login é 401; conversa ou story de outra pessoa é 403.
 */
@RestController
@RequestMapping("/api/chat")
public class ChatController {

    private final ChatService chat;
    private final AuthService auth;

    public ChatController(ChatService chat, AuthService auth) {
        this.chat = chat;
        this.auth = auth;
    }

    private Usuario exigirLogin(String token) {
        return auth.validarToken(token)
                .orElseThrow(NaoAutenticadoException::new);
    }

    private Usuario exigirHospede(String token) {
        Usuario u = exigirLogin(token);
        if (!u.isCliente()) {
            throw new AcessoNegadoException("O chat ao vivo é para os hóspedes do hotel.");
        }
        return u;
    }

    private Usuario exigirEquipe(String token) {
        Usuario u = exigirLogin(token);
        if (u.isCliente()) {
            throw new AcessoNegadoException("Esta área é só para quem trabalha no hotel.");
        }
        return u;
    }

    // ---- hóspede ----

    @GetMapping("/conversas")
    public List<Map<String, Object>> listarConversas(
            @RequestHeader(value = "X-Auth-Token", required = false) String token) {
        Usuario u = exigirHospede(token);
        return chat.listarParaHospede(u.usuario());
    }

    @GetMapping("/conversas/{canal}")
    public Map<String, Object> abrirConversa(
            @RequestHeader(value = "X-Auth-Token", required = false) String token,
            @PathVariable String canal) {
        Usuario u = exigirHospede(token);
        return chat.abrirParaHospede(u.usuario(), canal.toUpperCase());
    }

    public record MensagemReq(String texto, String foto) {}

    @PostMapping("/conversas/{canal}/mensagens")
    public Map<String, Object> enviarMensagem(
            @RequestHeader(value = "X-Auth-Token", required = false) String token,
            @PathVariable String canal,
            @RequestBody(required = false) MensagemReq req) {
        Usuario u = exigirHospede(token);
        return chat.enviarComoHospede(u.usuario(), canal.toUpperCase(),
                req == null ? null : req.texto(), req == null ? null : req.foto());
    }

    @PostMapping("/conversas/{id}/ler")
    public Map<String, Object> marcarLida(
            @RequestHeader(value = "X-Auth-Token", required = false) String token,
            @PathVariable String id) {
        Usuario u = exigirHospede(token);
        return Map.of("lidas", chat.marcarLidaHospede(u.usuario(), id));
    }

    // ---- equipe ----

    /** Canal de chat de quem está logado (null = o cargo não atende o chat). */
    @GetMapping("/meu-canal")
    public Map<String, Object> meuCanal(
            @RequestHeader(value = "X-Auth-Token", required = false) String token) {
        Usuario u = exigirEquipe(token);
        String canal = ChatService.canalDoChat(u.cargo(), u.setor());
        return Map.of("canal", canal == null ? "" : canal);
    }

    @GetMapping("/equipe/conversas")
    public List<Map<String, Object>> listarConversasEquipe(
            @RequestHeader(value = "X-Auth-Token", required = false) String token) {
        return chat.listarParaEquipe(exigirEquipe(token));
    }

    @GetMapping("/equipe/conversas/{id}")
    public Map<String, Object> abrirConversaEquipe(
            @RequestHeader(value = "X-Auth-Token", required = false) String token,
            @PathVariable String id) {
        return chat.abrirParaEquipe(exigirEquipe(token), id);
    }

    @PostMapping("/equipe/conversas/{id}/mensagens")
    public Map<String, Object> enviarMensagemEquipe(
            @RequestHeader(value = "X-Auth-Token", required = false) String token,
            @PathVariable String id,
            @RequestBody(required = false) MensagemReq req) {
        Usuario u = exigirEquipe(token);
        return chat.enviarComoEquipe(u, id,
                req == null ? null : req.texto(), req == null ? null : req.foto());
    }

    @PostMapping("/equipe/conversas/{id}/ler")
    public Map<String, Object> marcarLidaEquipe(
            @RequestHeader(value = "X-Auth-Token", required = false) String token,
            @PathVariable String id) {
        Usuario u = exigirEquipe(token);
        return Map.of("lidas", chat.marcarLidaEquipe(u, id));
    }

    @DeleteMapping("/mensagens/{id}")
    public Map<String, String> removerMensagem(
            @RequestHeader(value = "X-Auth-Token", required = false) String token,
            @PathVariable Long id) {
        Usuario u = exigirEquipe(token);
        chat.removerMensagem(u, id);
        return Map.of("status", "ok");
    }

    // ---- stories (hóspede e equipe) ----

    @GetMapping("/stories")
    public List<Map<String, Object>> listarStories(
            @RequestHeader(value = "X-Auth-Token", required = false) String token) {
        Usuario u = exigirLogin(token);
        return chat.listarStories(u.usuario());
    }

    public record StoryReq(String foto, String legenda) {}

    @PostMapping("/stories")
    public ResponseEntity<Map<String, Object>> postarStory(
            @RequestHeader(value = "X-Auth-Token", required = false) String token,
            @RequestBody(required = false) StoryReq req) {
        Usuario u = exigirHospede(token);
        Map<String, Object> story = chat.postarStory(u.usuario(),
                req == null ? null : req.foto(), req == null ? null : req.legenda());
        return ResponseEntity.status(HttpStatus.CREATED).body(story);
    }

    @DeleteMapping("/stories/{id}")
    public Map<String, String> removerStory(
            @RequestHeader(value = "X-Auth-Token", required = false) String token,
            @PathVariable String id) {
        Usuario u = exigirLogin(token);
        chat.removerStory(u, id);
        return Map.of("status", "ok");
    }

    // Mesmo mapa de erros do HotelController: 401 sem login, 403 sem
    // acesso, 409 conflito, 400 erro de regra.
    /** Parâmetro com formato inválido (ex.: data "abc"): mensagem amigável,
     *  sem vazar o detalhe interno do Spring em inglês para o hóspede. */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<Map<String, String>> parametroInvalido(MethodArgumentTypeMismatchException e) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(Map.of("erro", "Requisição inválida — confira os dados enviados."));
    }

    @ExceptionHandler({IllegalArgumentException.class, IllegalStateException.class,
            NaoAutenticadoException.class, AcessoNegadoException.class,
            ReservaNaoEncontradaException.class})
    public ResponseEntity<Map<String, String>> errosDeRegra(RuntimeException e) {
        HttpStatus status;
        if (e instanceof NaoAutenticadoException) {
            status = HttpStatus.UNAUTHORIZED;
        } else if (e instanceof AcessoNegadoException) {
            status = HttpStatus.FORBIDDEN;
        } else if (e instanceof ReservaNaoEncontradaException) {
            status = HttpStatus.NOT_FOUND;
        } else if (e instanceof IllegalStateException) {
            status = HttpStatus.CONFLICT;
        } else {
            status = HttpStatus.BAD_REQUEST;
        }
        String msg = e.getMessage();
        return ResponseEntity.status(status)
                .body(Map.of("erro", msg == null || msg.isBlank()
                        ? "Requisição inválida — confira os dados enviados." : msg));
    }
}
