package com.imperialpalace.service;

import com.imperialpalace.auth.AuthService;
import com.imperialpalace.auth.Usuario;
import com.imperialpalace.model.Conta;
import com.imperialpalace.model.ConversaChat;
import com.imperialpalace.model.MensagemChat;
import com.imperialpalace.model.StoryChat;
import com.imperialpalace.repository.ContaRepository;
import com.imperialpalace.repository.ConversaChatRepository;
import com.imperialpalace.repository.MensagemChatRepository;
import com.imperialpalace.repository.StoryChatRepository;
import com.imperialpalace.web.AcessoNegadoException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Chat ao vivo do Imperial Palace (§44).
 *
 * O hóspede logado conversa com a EQUIPE, não com outros hóspedes: uma
 * conversa por canal — Recepção, Concierge, Spa e Restaurante. Cada canal
 * é respondido no painel de quem trabalha nele (ver {@link #canalDoChat});
 * os outros cargos não entram no chat. Stories: foto + legenda de um
 * hóspede, válidos por 24h, visíveis para todos os hóspedes logados.
 *
 * Nada de WebSocket: o app já usa polling (pagamento, presença) — a tela
 * do chat repete a leitura a cada poucos segundos e as mensagens novas
 * aparecem sem recarregar.
 */
@Service
public class ChatService {

    /** Os 4 canais do chat — um por área que atende o hóspede. */
    public static final List<String> CANAIS = List.of("RECEPCAO", "CONCIERGE", "SPA", "RESTAURANTE");

    /** Stories valem 24h (padrão de stories) e somem depois disso. */
    public static final Duration STORY_VALIDADE = Duration.ofHours(24);

    public static final int TEXTO_MAX = 2000;

    public static final int LEGENDA_MAX = 200;

    private final Clock clock;
    private final ConversaChatRepository conversas;
    private final MensagemChatRepository mensagens;
    private final StoryChatRepository stories;
    private final ContaRepository contas;

    /** Auditoria opcional (setter p/ manter o construtor dos testes). */
    private com.imperialpalace.repository.AuditoriaRepository auditorias;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setAuditorias(com.imperialpalace.repository.AuditoriaRepository auditorias) {
        this.auditorias = auditorias;
    }

    private void auditar(String usuario, String cargo, String acao, String alvo, String detalhes) {
        if (auditorias == null) return;
        try {
            com.imperialpalace.model.Auditoria a = new com.imperialpalace.model.Auditoria();
            a.setQuando(agora());
            a.setUsuario(usuario);
            a.setCargo(cargo);
            a.setAcao(acao);
            a.setEntidade(alvo);
            a.setValorAnterior("");
            a.setValorNovo("");
            a.setDetalhes(detalhes);
            auditorias.save(a);
        } catch (RuntimeException ignored) {
            // Auditoria nunca derruba o chat.
        }
    }

    /** Anti-spam: no máximo 30 mensagens por minuto por usuário. */
    private void exigirSemSpam(String email) {
        long recentes = mensagens.countByRemetenteEmailAndCriadoEmAfter(
                email, agora().minus(Duration.ofMinutes(1)));
        if (recentes >= 30) {
            throw new com.imperialpalace.web.RateLimiter.MuitasRequisicoesException(
                    "Muitas mensagens em pouco tempo. Aguarde um minuto.");
        }
    }

    /** Últimas 200 mensagens da conversa, em ordem cronológica. */
    private List<Map<String, Object>> ultimasMensagens(String conversaId) {
        List<MensagemChat> lista = new ArrayList<>(mensagens
                .findByConversaIdOrderByCriadoEmDescIdDesc(conversaId, PageRequest.of(0, 200)));
        java.util.Collections.reverse(lista);
        return lista.stream().map(this::mensagemParaApp).toList();
    }

    public ChatService(Clock clock, ConversaChatRepository conversas,
                       MensagemChatRepository mensagens, StoryChatRepository stories,
                       ContaRepository contas) {
        this.clock = clock;
        this.conversas = conversas;
        this.mensagens = mensagens;
        this.stories = stories;
        this.contas = contas;
    }

    private Instant agora() { return Instant.now(clock); }

    /**
     * Canal de chat de quem trabalha no hotel, a partir do cargo e do
     * setor — a mesma base do perfil do painel (AuthService.perfilEquipe).
     * Direção cai na Recepção (como no painel). Quem não é de nenhum dos
     * 4 canais (Governança, Manutenção, Financeiro, Segurança...) não tem
     * canal e não entra no chat.
     */
    public static String canalDoChat(String cargo, String setor) {
        return switch (AuthService.perfilEquipe(cargo, setor)) {
            case "recepcao" -> "RECEPCAO";
            case "concierge" -> "CONCIERGE";
            case "spa" -> "SPA";
            case "restaurante" -> "RESTAURANTE";
            default -> null;
        };
    }

    private void exigirCanal(String canal) {
        if (canal == null || !CANAIS.contains(canal)) {
            throw new IllegalArgumentException("Canal de chat inválido.");
        }
    }

    private Conta exigirConta(String email) {
        return contas.findById(email)
                .orElseThrow(() -> new IllegalArgumentException("Conta não encontrada."));
    }

    /** Texto da mensagem: vazio só vale quando vem foto junto. */
    private String validarTexto(String texto, String foto) {
        String t = texto == null ? "" : texto.trim();
        if (t.isEmpty() && (foto == null || foto.isBlank())) {
            throw new IllegalArgumentException("Escreva uma mensagem ou envie uma foto.");
        }
        if (t.length() > TEXTO_MAX) {
            throw new IllegalArgumentException("A mensagem tem no máximo " + TEXTO_MAX + " caracteres.");
        }
        return t;
    }

    private synchronized ConversaChat abrirOuCriar(String hospedeEmail, String canal) {
        exigirCanal(canal);
        return conversas.findByHospedeEmailAndCanal(hospedeEmail, canal)
                .orElseGet(() -> conversas.saveAndFlush(
                        new ConversaChat(UUID.randomUUID().toString(), hospedeEmail, canal, agora())));
    }

    private Map<String, Object> mensagemParaApp(MensagemChat m) {
        Map<String, Object> v = new LinkedHashMap<>();
        v.put("id", m.getId());
        v.put("conversaId", m.getConversaId());
        v.put("remetenteNome", m.getRemetenteNome());
        v.put("remetenteTipo", m.getRemetenteTipo());
        v.put("texto", m.getTexto() == null ? "" : m.getTexto());
        v.put("foto", m.getFotoUrl() == null ? "" : m.getFotoUrl());
        v.put("criadoEm", m.getCriadoEm().toString());
        v.put("lida", m.isLida());
        return v;
    }

    private Map<String, Object> resumoConversa(ConversaChat c, String ladoNaoLido) {
        MensagemChat ultima = mensagens.findFirstByConversaIdOrderByCriadoEmDescIdDesc(c.getId());
        Map<String, Object> v = new LinkedHashMap<>();
        v.put("conversaId", c.getId());
        v.put("canal", c.getCanal());
        v.put("hospedeEmail", c.getHospedeEmail());
        v.put("ultimaMensagem", ultima == null ? "" : (ultima.getTexto() == null || ultima.getTexto().isBlank()
                ? "📷 Foto" : ultima.getTexto()));
        v.put("ultimaHora", ultima == null ? "" : ultima.getCriadoEm().toString());
        v.put("naoLidas", mensagens.countByConversaIdAndRemetenteTipoAndLidaFalse(c.getId(), ladoNaoLido));
        return v;
    }

    // ---- lado do hóspede ----

    /** Os 4 canais, cada um com a prévia da última mensagem e as não lidas. */
    public List<Map<String, Object>> listarParaHospede(String hospedeEmail) {
        List<Map<String, Object>> lista = new ArrayList<>();
        for (String canal : CANAIS) {
            Map<String, Object> v = new LinkedHashMap<>();
            v.put("canal", canal);
            conversas.findByHospedeEmailAndCanal(hospedeEmail, canal).ifPresentOrElse(
                    c -> v.putAll(resumoConversa(c, "EQUIPE")),
                    () -> {
                        v.put("conversaId", null);
                        v.put("ultimaMensagem", "");
                        v.put("ultimaHora", "");
                        v.put("naoLidas", 0L);
                    });
            lista.add(v);
        }
        return lista;
    }

    /** Lê a conversa do hóspede com o canal (GET não cria conversa). */
    public Map<String, Object> abrirParaHospede(String hospedeEmail, String canal) {
        exigirCanal(canal);
        return conversas.findByHospedeEmailAndCanal(hospedeEmail, canal)
                .map(c -> {
                    Map<String, Object> v = resumoConversa(c, "EQUIPE");
                    v.put("mensagens", ultimasMensagens(c.getId()));
                    return v;
                })
                .orElseGet(() -> {
                    Map<String, Object> v = new LinkedHashMap<>();
                    v.put("conversaId", null);
                    v.put("canal", canal);
                    v.put("hospedeEmail", hospedeEmail);
                    v.put("ultimaMensagem", "");
                    v.put("ultimaHora", "");
                    v.put("naoLidas", 0L);
                    v.put("mensagens", List.of());
                    return v;
                });
    }

    public synchronized Map<String, Object> enviarComoHospede(String hospedeEmail, String canal, String texto, String foto) {
        Conta conta = exigirConta(hospedeEmail);
        exigirSemSpam(hospedeEmail);
        String t = validarTexto(texto, foto);
        if (foto != null && !foto.isBlank()) AuthService.validarFoto(foto, 2 * 1024 * 1024);
        ConversaChat c = abrirOuCriar(hospedeEmail, canal);
        MensagemChat m = new MensagemChat();
        m.setConversaId(c.getId());
        m.setRemetenteEmail(hospedeEmail);
        m.setRemetenteNome(conta.getNome());
        m.setRemetenteTipo("HOSPEDE");
        m.setTexto(t);
        m.setFotoUrl(foto == null || foto.isBlank() ? null : foto);
        m.setCriadoEm(agora());
        m.setLida(false);
        mensagens.save(m);
        c.setAtualizadoEm(agora());
        conversas.save(c);
        return mensagemParaApp(m);
    }

    /** Marca como lidas as mensagens da equipe na conversa do hóspede. */
    public long marcarLidaHospede(String hospedeEmail, String conversaId) {
        ConversaChat c = conversas.findById(conversaId)
                .orElseThrow(() -> new IllegalArgumentException("Conversa não encontrada."));
        if (!c.getHospedeEmail().equalsIgnoreCase(hospedeEmail)) {
            throw new AcessoNegadoException("Essa conversa não é sua.");
        }
        return marcarLida(conversaId, "EQUIPE");
    }

    // ---- lado da equipe ----

    /** Conversas do canal de quem está logado, da mais recente à mais antiga. */
    public List<Map<String, Object>> listarParaEquipe(Usuario usuario) {
        String canal = canalDoChat(usuario.cargo(), usuario.setor());
        if (canal == null) {
            throw new AcessoNegadoException("Seu cargo não atende o chat ao vivo.");
        }
        List<Map<String, Object>> lista = new ArrayList<>();
        for (ConversaChat c : conversas.findByCanalOrderByAtualizadoEmDesc(
                canal, PageRequest.of(0, 100))) {
            // Conversa vazia (hóspede abriu e nunca escreveu) não aparece
            // na fila da equipe — só conversa com mensagem.
            if (mensagens.findFirstByConversaIdOrderByCriadoEmDescIdDesc(c.getId()) == null) continue;
            Map<String, Object> v = resumoConversa(c, "HOSPEDE");
            contas.findById(c.getHospedeEmail()).ifPresent(h -> {
                v.put("hospedeNome", h.getNome());
                v.put("hospedeFoto", h.getFotoUrl() == null ? "" : h.getFotoUrl());
            });
            lista.add(v);
        }
        return lista;
    }

    /** Abre uma conversa da fila do canal (com nome e foto do hóspede). */
    public Map<String, Object> abrirParaEquipe(Usuario usuario, String conversaId) {
        ConversaChat c = exigirConversaDoCanal(usuario, conversaId);
        Map<String, Object> v = resumoConversa(c, "HOSPEDE");
        contas.findById(c.getHospedeEmail()).ifPresent(h -> {
            v.put("hospedeNome", h.getNome());
            v.put("hospedeFoto", h.getFotoUrl() == null ? "" : h.getFotoUrl());
        });
        v.put("mensagens", ultimasMensagens(c.getId()));
        return v;
    }

    public synchronized Map<String, Object> enviarComoEquipe(Usuario usuario, String conversaId, String texto, String foto) {
        ConversaChat c = exigirConversaDoCanal(usuario, conversaId);
        exigirSemSpam(usuario.usuario());
        String t = validarTexto(texto, foto);
        if (foto != null && !foto.isBlank()) AuthService.validarFoto(foto, 2 * 1024 * 1024);
        MensagemChat m = new MensagemChat();
        m.setConversaId(c.getId());
        m.setRemetenteEmail(usuario.usuario());
        m.setRemetenteNome(usuario.cargo());
        m.setRemetenteTipo("EQUIPE");
        m.setTexto(t);
        m.setFotoUrl(foto == null || foto.isBlank() ? null : foto);
        m.setCriadoEm(agora());
        m.setLida(false);
        mensagens.save(m);
        c.setAtualizadoEm(agora());
        conversas.save(c);
        return mensagemParaApp(m);
    }

    /** Marca como lidas as mensagens do hóspede na conversa do canal. */
    public long marcarLidaEquipe(Usuario usuario, String conversaId) {
        ConversaChat c = exigirConversaDoCanal(usuario, conversaId);
        return marcarLida(c.getId(), "HOSPEDE");
    }

    /**
     * Remove uma mensagem imprópria — só a equipe do canal (a mensagem some
     * para os dois lados). O hóspede não apaga mensagem.
     */
    public void removerMensagem(Usuario usuario, Long mensagemId) {
        MensagemChat m = mensagens.findById(mensagemId)
                .orElseThrow(() -> new IllegalArgumentException("Mensagem não encontrada."));
        exigirConversaDoCanal(usuario, m.getConversaId());
        mensagens.delete(m);
        auditar(usuario.usuario(), usuario.cargo(), "CHAT_MENSAGEM_REMOVIDA",
                "conversa:" + m.getConversaId(),
                "Mensagem de " + m.getRemetenteNome() + " removida pela equipe.");
    }

    private ConversaChat exigirConversaDoCanal(Usuario usuario, String conversaId) {
        String canal = canalDoChat(usuario.cargo(), usuario.setor());
        if (canal == null) {
            throw new AcessoNegadoException("Seu cargo não atende o chat ao vivo.");
        }
        ConversaChat c = conversas.findById(conversaId)
                .orElseThrow(() -> new IllegalArgumentException("Conversa não encontrada."));
        if (!canal.equals(c.getCanal())) {
            throw new AcessoNegadoException("Essa conversa é de outro canal.");
        }
        return c;
    }

    private long marcarLida(String conversaId, String remetenteTipo) {
        List<MensagemChat> pendentes =
                mensagens.findByConversaIdAndRemetenteTipoAndLidaFalse(conversaId, remetenteTipo);
        for (MensagemChat m : pendentes) {
            m.setLida(true);
            mensagens.save(m);
        }
        return pendentes.size();
    }

    // ---- stories ----

    /** Stories ativos (não expirados), do mais novo ao mais antigo. */
    public List<Map<String, Object>> listarStories(String meuEmail) {
        List<Map<String, Object>> lista = new ArrayList<>();
        for (StoryChat s : stories.findByExpiraEmAfterOrderByCriadoEmDesc(
                agora(), PageRequest.of(0, 100))) {
            Map<String, Object> v = new LinkedHashMap<>();
            v.put("id", s.getId());
            v.put("autorNome", s.getAutorNome());
            v.put("foto", s.getFotoUrl());
            v.put("legenda", s.getLegenda() == null ? "" : s.getLegenda());
            v.put("criadoEm", s.getCriadoEm().toString());
            v.put("expiraEm", s.getExpiraEm().toString());
            v.put("meu", s.getAutorEmail().equalsIgnoreCase(meuEmail));
            contas.findById(s.getAutorEmail()).ifPresent(a ->
                    v.put("autorFoto", a.getFotoUrl() == null ? "" : a.getFotoUrl()));
            lista.add(v);
        }
        return lista;
    }

    public synchronized Map<String, Object> postarStory(String autorEmail, String foto, String legenda) {
        Conta conta = exigirConta(autorEmail);
        if (foto == null || foto.isBlank()) {
            throw new IllegalArgumentException("Escolha uma foto para o story.");
        }
        AuthService.validarFoto(foto, 2 * 1024 * 1024);
        if (stories.countByAutorEmailAndExpiraEmAfter(autorEmail, agora()) >= 10) {
            throw new IllegalStateException("Você já tem 10 stories ativos. Aguarde expirarem.");
        }
        String leg = legenda == null ? "" : legenda.trim();
        if (leg.length() > LEGENDA_MAX) {
            throw new IllegalArgumentException("A legenda tem no máximo " + LEGENDA_MAX + " caracteres.");
        }
        Instant agora = agora();
        StoryChat s = new StoryChat(UUID.randomUUID().toString(), autorEmail, conta.getNome(),
                foto, leg, agora, agora.plus(STORY_VALIDADE));
        stories.save(s);
        Map<String, Object> v = new LinkedHashMap<>();
        v.put("id", s.getId());
        v.put("autorNome", s.getAutorNome());
        v.put("foto", s.getFotoUrl());
        v.put("legenda", s.getLegenda());
        v.put("criadoEm", s.getCriadoEm().toString());
        v.put("expiraEm", s.getExpiraEm().toString());
        v.put("meu", true);
        return v;
    }

    /**
     * Remove um story: o autor apaga o próprio; da equipe, só Recepção,
     * Direção ou Segurança removem story de outra pessoa.
     */
    public void removerStory(Usuario usuario, String storyId) {
        StoryChat s = stories.findById(storyId)
                .orElseThrow(() -> new IllegalArgumentException("Story não encontrado."));
        boolean autor = s.getAutorEmail().equalsIgnoreCase(usuario.usuario());
        if (!autor) {
            String perfil = AuthService.perfilEquipe(usuario.cargo(), usuario.setor());
            boolean pode = !usuario.isCliente()
                    && ("recepcao".equals(perfil) || "seguranca".equals(perfil)
                            || AuthService.ehLideranca(usuario.cargo()));
            if (!pode) {
                throw new AcessoNegadoException("Você só apaga o seu próprio story.");
            }
        }
        stories.delete(s);
        if (!autor) {
            auditar(usuario.usuario(), usuario.cargo(), "STORY_REMOVIDO",
                    "story:" + storyId, "Story de " + s.getAutorNome() + " removido pela equipe.");
        }
    }
}
