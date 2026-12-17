package com.imperialpalace.web;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.imperialpalace.auth.AuthService;
import com.imperialpalace.auth.Usuario;
import com.imperialpalace.model.Alerta;
import com.imperialpalace.model.CartaoSalvo;
import com.imperialpalace.model.Conta;
import com.imperialpalace.model.Cupom;
import com.imperialpalace.model.Plano;
import com.imperialpalace.model.PoliticaCancelamento;
import com.imperialpalace.model.Quarto;
import com.imperialpalace.model.Reserva;
import com.imperialpalace.model.Temporada;
import com.imperialpalace.payment.PaymentProvider;
import com.imperialpalace.service.CpfValidator;
import com.imperialpalace.service.HotelService;
import com.imperialpalace.service.PresencaService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * API REST do Imperial Palace. Todas as respostas de erro trazem uma
 * mensagem legível para o hóspede — nunca um erro seco.
 *
 * Pagamento: DEMONSTRAÇÃO por padrão (ver DemoPaymentProvider).
 * Login: token no header X-Auth-Token. Hóspede vê só o que é seu;
 * equipe vê só o seu painel; o painel administrativo é só da liderança.
 */
@RestController
@RequestMapping("/api")
public class HotelController {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final HotelService hotel;
    private final PaymentProvider pagamento;
    private final AuthService auth;
    private final PresencaService presenca;
    private final Environment env;
    private final RateLimiter rateLimiter = new RateLimiter();

    /** Teto por minuto configurável (testes sobem; produção usa o padrão). */
    private int limite(String chave, int padrao) {
        Integer v = env.getProperty("imperial.rate-limit." + chave, Integer.class);
        return v == null ? padrao : v;
    }

    public HotelController(HotelService hotel, PaymentProvider pagamento, AuthService auth,
                           PresencaService presenca, Environment env) {
        this.hotel = hotel;
        this.pagamento = pagamento;
        this.auth = auth;
        this.presenca = presenca;
        this.env = env;
    }

    /**
     * IP do dispositivo do pagador, para o Asaas (que exige o remoteIp na
     * cobrança de cartão). Respeita o X-Forwarded-For quando há proxy.
     */
    private String ipDaRequisicao(HttpServletRequest req) {
        if (req == null) return null;
        String fwd = req.getHeader("X-Forwarded-For");
        if (fwd != null && !fwd.isBlank()) return fwd.split(",")[0].trim();
        return req.getRemoteAddr();
    }

    private Usuario exigirLogin(String token) {
        return auth.validarToken(token)
                .orElseThrow(NaoAutenticadoException::new);
    }

    private Usuario exigirEquipe(String token) {
        Usuario u = exigirLogin(token);
        if (u.isCliente()) {
            throw new AcessoNegadoException("Esta área é só para quem trabalha no hotel.");
        }
        return u;
    }

    /** Recepção ou Direção: quem mexe em reserva (check-in/out, cancelar,
     *  alterar, chave). §65: liderança de outro setor (Governanta, Spa,
     *  A&B, Manutenção, Segurança) NÃO entra — cada um na sua parte. */
    private boolean ehRecepcaoOuDirecao(Usuario u) {
        if (u.isCliente()) return false;
        return AuthService.ehDirecaoMaxima(u.cargo())
                || "Gerente de Operações".equals(u.cargo())
                || "Gerente de Recepção".equals(u.cargo())
                || "Recepcionista".equals(u.cargo());
    }

    private void exigirRecepcaoOuDirecao(Usuario u, String acao) {
        if (!ehRecepcaoOuDirecao(u)) {
            throw new AcessoNegadoException("Só a Recepção ou a Direção pode " + acao + ".");
        }
    }

    private Usuario exigirLideranca(String token) {
        Usuario u = exigirEquipe(token);
        if (!AuthService.ehLideranca(u.cargo())) {
            throw new AcessoNegadoException("Só os cargos de liderança têm painel administrativo.");
        }
        return u;
    }

    /**
     * Reserva de uma conta de hóspede: só o dono mexe nela. Sem sessão
     * válida é 401; sessão de outra conta (ou de cargo da equipe, que não
     * é dono da reserva) é 403. Reserva sem conta (criada antes de o login
     * passar a ser obrigatório) não tem dono verificável: ninguém mexe.
     */
    private Reserva exigirReservaDono(String id, Usuario u) {
        Reserva r = hotel.buscarReserva(id)
                .orElseThrow(() -> new IllegalArgumentException("Reserva " + id + " não encontrada."));
        if (r.getContaEmail() == null || !r.getContaEmail().equalsIgnoreCase(u.usuario())) {
            throw new AcessoNegadoException();
        }
        return r;
    }

    /**
     * Reserva vista por quem é dono ou trabalha no hotel (recepção,
     * gerência etc.): o hóspede só vê a dele; a equipe vê qualquer uma.
     */
    private Reserva exigirReservaDonoOuEquipe(String id, Usuario u) {
        Reserva r = hotel.buscarReserva(id)
                .orElseThrow(() -> new IllegalArgumentException("Reserva " + id + " não encontrada."));
        if (u.isCliente() && (r.getContaEmail() == null || !r.getContaEmail().equalsIgnoreCase(u.usuario()))) {
            throw new AcessoNegadoException();
        }
        return r;
    }

    // ---- login por cargo (demonstração) ----
    public record LoginReq(String usuario, String senha) {}

    @PostMapping("/auth/login")
    public ResponseEntity<?> login(@RequestBody(required = false) LoginReq req,
                                   HttpServletRequest httpReq) {
        rateLimiter.verificar("login:" + ipDaRequisicao(httpReq), limite("login", 30), java.time.Duration.ofMinutes(1));
        if (req == null || req.usuario() == null || req.senha() == null) {
            throw new IllegalArgumentException("Informe usuário e senha.");
        }
        return auth.login(req.usuario(), req.senha())
                .map(sessao -> ResponseEntity.ok(sessaoView(sessao,
                        "Login de DEMONSTRAÇÃO — use as credenciais da equipe.")))
                .orElse(ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of(
                        "erro", "Usuário ou senha incorretos.")));
    }

    @GetMapping("/health")
    public Map<String, String> health() {
        return Map.of("status", "UP");
    }

    /**
     * Um clique para apresentar o site como hóspede. Não recebe credenciais
     * e o AuthService só abre a conta pública hospede@teste.com.
     */
    @PostMapping("/auth/login-hospede-demo")
    public ResponseEntity<?> loginHospedeDemo(HttpServletRequest httpReq) {
        rateLimiter.verificar("demo:" + ipDaRequisicao(httpReq), limite("demo", 20), java.time.Duration.ofMinutes(1));
        return ResponseEntity.ok(sessaoView(auth.loginHospedeDemo(),
                "Você entrou na conta de demonstração de hóspede."));
    }

    private Map<String, Object> sessaoView(AuthService.Sessao sessao, String aviso) {
        Usuario u = sessao.usuario();
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("token", sessao.token());
        resp.put("usuario", u.usuario());
        resp.put("nome", u.nome());
        resp.put("cargo", u.cargo());
        resp.put("setor", u.setor());
        resp.put("respondeA", u.respondeA());
        resp.put("descricao", u.descricao());
        resp.put("permissoes", u.permissoes());
        resp.put("ehLideranca", AuthService.ehLideranca(u.cargo()));
        resp.put("podeGerenciarQuartos", AuthService.podeGerenciarQuartos(u.cargo()));
        // Só o Gerente Geral muda diárias e cadastra quartos; só Proprietário,
        // Gerente Geral e Gerente Financeiro veem os números financeiros.
        resp.put("podeEditarDiaria", AuthService.ehGerenteGeral(u.cargo()));
        resp.put("podeVerFinanceiro", AuthService.podeVerFinanceiro(u.cargo()));
        resp.put("podeVerValores", AuthService.podeVerValores(u.cargo(), u.setor()));
        resp.put("secoesGestao", AuthService.secoesGestao(u.cargo(), u.setor()));
        auth.contaDe(u.usuario()).ifPresent(c -> {
            resp.put("plano", c.getPlano());
            resp.put("pontos", c.getPontos());
            resp.put("foto", c.getFotoUrl() == null ? "" : c.getFotoUrl());
        });
        resp.put("demonstracao", true);
        resp.put("aviso", aviso);
        return resp;
    }

    public record CadastroClienteReq(String nome, String email, String senha,
                                     LocalDate dataNascimento, String preferenciasJson) {}

    /** Cadastro de cliente: cria a conta (salva no banco) e já entra. */
    @PostMapping("/auth/cadastro-cliente")
    public ResponseEntity<?> cadastroCliente(@RequestBody(required = false) CadastroClienteReq req,
                                             HttpServletRequest httpReq) {
        rateLimiter.verificar("cadastro:" + ipDaRequisicao(httpReq), limite("cadastro", 10), java.time.Duration.ofMinutes(1));
        if (req == null) throw new IllegalArgumentException("Informe nome, e-mail e senha.");
        try {
            AuthService.Sessao sessao = auth.cadastroCliente(req.nome(), req.email(), req.senha(),
                    req.dataNascimento(), req.preferenciasJson());
            Usuario u = sessao.usuario();
            Map<String, Object> resp = new LinkedHashMap<>();
            resp.put("token", sessao.token());
            resp.put("usuario", u.usuario());
            resp.put("nome", u.nome());
            resp.put("cargo", u.cargo());
            resp.put("setor", u.setor());
            resp.put("respondeA", u.respondeA());
            resp.put("descricao", u.descricao());
            resp.put("permissoes", u.permissoes());
            resp.put("demonstracao", true);
            resp.put("aviso", "Conta criada e salva no banco — vale em qualquer aparelho.");
            hotel.notificar(u.usuario(), "Bem-vindo ao Imperial Palace",
                    "Sua conta foi criada. Ative o plano Essencial (grátis) em Planos para ter 10% de desconto nas diárias.",
                    "estadia");
            return ResponseEntity.status(HttpStatus.CREATED).body(resp);
        } catch (IllegalStateException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("erro", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("erro", e.getMessage()));
        }
    }

    public record EsqueciSenhaReq(String email) {}

    /**
     * "Esqueci minha senha" (§57): resposta SEMPRE genérica, exista ou não
     * a conta (sem revelar cadastro). Não há envio de e-mail nem reset
     * automático nesta demonstração: se a conta existir, a solicitação
     * fica registrada em auditoria e a recepção recebe um alerta para
     * ajudar pelo canal cadastrado. Nenhuma senha é alterada aqui.
     */
    @PostMapping("/auth/esqueci-senha")
    public Map<String, String> esqueciSenha(@RequestBody(required = false) EsqueciSenhaReq req,
                                            HttpServletRequest httpReq) {
        rateLimiter.verificar("esqueci:" + ipDaRequisicao(httpReq), limite("esqueci", 5), java.time.Duration.ofMinutes(1));
        String email = req == null || req.email() == null ? "" : req.email().trim().toLowerCase();
        if (!email.isBlank()) {
            auth.contaDe(AuthService.normalizarLogin(email))
                    .ifPresent(c -> hotel.registrarSolicitacaoSenha(c.getEmail()));
        }
        // Texto honesto: não há envio de e-mail nesta versão.
        return Map.of("mensagem",
                "Se o e-mail existir, a recepção foi avisada e vai ajudar você "
                        + "pelo canal cadastrado. Ainda não enviamos e-mail de recuperação.");
    }

    public record LogoutReq(String token) {}

    @PostMapping("/auth/logout")
    public Map<String, String> logout(@RequestBody(required = false) LogoutReq req) {
        if (req != null) {
            auth.logout(req.token());
        }
        return Map.of("status", "ok");
    }

    /** Painel filtrado pelo cargo logado (token no header X-Auth-Token). */
    @GetMapping("/meu-painel")
    public ResponseEntity<?> meuPainel(
            @RequestHeader(value = "X-Auth-Token", required = false) String token) {
        return auth.validarToken(token)
                .map(u -> ResponseEntity.ok(auth.meuPainel(u, hotel)))
                .orElse(ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of(
                        "erro", "Faça login para ver o seu painel.")));
    }

    // ---- conta do hóspede: plano, clube, preferências, cartões -----------

    @GetMapping("/conta")
    public ResponseEntity<?> conta(@RequestHeader(value = "X-Auth-Token", required = false) String token) {
        Usuario u = exigirLogin(token);
        Conta c = auth.contaDe(u.usuario())
                .orElseThrow(() -> new IllegalArgumentException("Conta não encontrada."));
        return ResponseEntity.ok(contaView(c));
    }

    /** Visão da conta (nunca inclui senha nem hash). */
    private Map<String, Object> contaView(Conta c) {
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("usuario", c.getEmail());
        resp.put("nome", c.getNome());
        resp.put("cargo", c.getCargo());
        resp.put("plano", c.getPlano());
        resp.put("planoPendente", c.getPlanoPendente() == null ? "" : c.getPlanoPendente());
        resp.put("pontos", c.getPontos());
        resp.put("pontosVitalicios", c.getPontosVitalicios());
        resp.put("dataNascimento", c.getDataNascimento() == null ? "" : c.getDataNascimento().toString());
        resp.put("telefone", c.getTelefone() == null ? "" : c.getTelefone());
        resp.put("documento", c.getDocumento() == null ? "" : c.getDocumento());
        resp.put("documentoTipo", c.getDocumentoTipo() == null ? "" : c.getDocumentoTipo());
        resp.put("foto", c.getFotoUrl() == null ? "" : c.getFotoUrl());
        resp.put("bio", c.getBio() == null ? "" : c.getBio());
        resp.put("preferenciasJson", c.getPreferenciasJson() == null ? "" : c.getPreferenciasJson());
        resp.put("config", auth.configDe(c));
        resp.put("clube", hotel.clubeDe(c.getEmail()));
        return resp;
    }

    // ---- aba Configurações: perfil, e-mail, senha, acessibilidade, privacidade ----

    public record PerfilReq(String nome, String telefone, String documento,
                            String documentoTipo, LocalDate dataNascimento, String bio) {}

    @PostMapping("/conta/perfil")
    public ResponseEntity<?> atualizarPerfil(@RequestHeader(value = "X-Auth-Token", required = false) String token,
                                            @RequestBody(required = false) PerfilReq req) {
        Usuario u = exigirLogin(token);
        if (req == null) throw new IllegalArgumentException("Informe os dados do perfil.");
        Conta c = auth.atualizarPerfil(u.usuario(), req.nome(), req.telefone(),
                req.documento(), req.documentoTipo(), req.dataNascimento(), req.bio());
        return ResponseEntity.ok(contaView(c));
    }

    public record FotoReq(String foto) {}

    /**
     * Foto de perfil: data URL image/jpeg|png|webp (o navegador já reduz
     * para ~512px). String vazia remove a foto. Só a própria conta.
     */
    @PostMapping("/conta/foto")
    public ResponseEntity<?> salvarFoto(@RequestHeader(value = "X-Auth-Token", required = false) String token,
                                        @RequestBody FotoReq req) {
        Usuario u = exigirLogin(token);
        Conta c = auth.salvarFoto(u.usuario(), req == null ? null : req.foto());
        return ResponseEntity.ok(contaView(c));
    }

    public record EmailReq(String novoEmail) {}

    @PostMapping("/conta/email")
    public ResponseEntity<?> trocarEmail(@RequestHeader(value = "X-Auth-Token", required = false) String token,
                                         @RequestBody(required = false) EmailReq req) {
        Usuario u = exigirLogin(token);
        if (req == null || req.novoEmail() == null) {
            throw new IllegalArgumentException("Informe o novo e-mail.");
        }
        String novo = auth.trocarEmail(u.usuario(), req.novoEmail());
        return ResponseEntity.ok(Map.of(
                "email", novo,
                "mensagem", "E-mail trocado — seu login agora é " + novo + "."));
    }

    public record SenhaReq(String senhaAtual, String senhaNova, String confirmacao) {}

    @PostMapping("/conta/senha")
    public ResponseEntity<?> trocarSenha(@RequestHeader(value = "X-Auth-Token", required = false) String token,
                                         @RequestBody(required = false) SenhaReq req) {
        Usuario u = exigirLogin(token);
        if (req == null) throw new IllegalArgumentException("Informe a senha atual e a nova.");
        auth.trocarSenha(u.usuario(), req.senhaAtual(), req.senhaNova(), req.confirmacao(), token);
        return ResponseEntity.ok(Map.of("status", "ok", "mensagem", "Senha trocada."));
    }

    public record ConfigReq(Map<String, Object> config) {}

    @PostMapping("/conta/config")
    public ResponseEntity<?> salvarConfig(@RequestHeader(value = "X-Auth-Token", required = false) String token,
                                          @RequestBody(required = false) ConfigReq req) {
        Usuario u = exigirLogin(token);
        Conta c = auth.salvarConfig(u.usuario(),
                req == null || req.config() == null ? Map.of() : req.config());
        return ResponseEntity.ok(Map.of("status", "ok", "config", auth.configDe(c)));
    }

    @GetMapping("/conta/exportar")
    public ResponseEntity<?> exportarDados(@RequestHeader(value = "X-Auth-Token", required = false) String token) {
        Usuario u = exigirLogin(token);
        return ResponseEntity.ok(auth.exportarDados(u.usuario()));
    }

    public record ExcluirContaReq(Boolean confirmar, String senhaAtual) {}

    @DeleteMapping("/conta")
    public ResponseEntity<?> excluirConta(@RequestHeader(value = "X-Auth-Token", required = false) String token,
                                          @RequestBody(required = false) ExcluirContaReq req) {
        Usuario u = exigirLogin(token);
        if (req == null || !Boolean.TRUE.equals(req.confirmar())) {
            throw new IllegalArgumentException("Confirme a exclusão da conta.");
        }
        auth.excluirConta(u.usuario(), req.senhaAtual());
        auth.logout(token);
        return ResponseEntity.ok(Map.of("status", "ok", "mensagem", "Conta excluída."));
    }

    public record PlanoReq(String plano) {}

    @PostMapping("/conta/plano")
    public ResponseEntity<?> trocarPlano(@RequestHeader(value = "X-Auth-Token", required = false) String token,
                                         @RequestBody(required = false) PlanoReq req) {
        Usuario u = exigirLogin(token);
        if (req == null) throw new IllegalArgumentException("Informe o plano.");
        Conta c = hotel.trocarPlano(u.usuario(), req.plano());
        // §66: assinar/trocar ativa na hora (Essencial 10%, Plus 20%,
        // Premium 30%); a resposta traz o plano ATIVO da conta, que é o
        // que a prévia de preço e a próxima reserva usam.
        Plano plano = Plano.de(c.getPlano());
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("plano", c.getPlano() == null ? "" : c.getPlano());
        resp.put("planoPendente", c.getPlanoPendente() == null ? "" : c.getPlanoPendente());
        resp.put("desconto", plano == null ? "0" : plano.getDesconto().toString());
        resp.put("mensalidade", plano == null ? 0 : plano.getMensalidade());
        resp.put("mensagem", plano == null
                ? "Sem plano ativo."
                : "Plano " + plano.getNome() + " ativo — "
                        + plano.getDesconto().multiply(new BigDecimal("100")).intValue()
                        + "% de desconto nas diárias das suas próximas reservas.");
        return ResponseEntity.ok(resp);
    }

    public record PreferenciasReq(String preferenciasJson, LocalDate dataNascimento) {}

    @PostMapping("/conta/preferencias")
    public ResponseEntity<?> salvarPreferencias(@RequestHeader(value = "X-Auth-Token", required = false) String token,
                                                @RequestBody(required = false) PreferenciasReq req) {
        Usuario u = exigirLogin(token);
        if (req == null) throw new IllegalArgumentException("Informe as preferências.");
        if (req.preferenciasJson() != null) {
            hotel.salvarPreferencias(u.usuario(), req.preferenciasJson());
        }
        if (req.dataNascimento() != null) {
            hotel.salvarDataNascimento(u.usuario(), req.dataNascimento());
        }
        return ResponseEntity.ok(Map.of("status", "ok", "mensagem", "Preferências salvas."));
    }

    @GetMapping("/conta/clube")
    public ResponseEntity<?> clube(@RequestHeader(value = "X-Auth-Token", required = false) String token) {
        Usuario u = exigirLogin(token);
        return ResponseEntity.ok(hotel.clubeDe(u.usuario()));
    }

    @GetMapping("/minhas-reservas")
    public ResponseEntity<?> minhasReservas(@RequestHeader(value = "X-Auth-Token", required = false) String token) {
        Usuario u = exigirLogin(token);
        return ResponseEntity.ok(hotel.minhasReservas(u.usuario()).stream().map(this::reservaView).toList());
    }

    // ---- sino de notificação ----------------------------------------------

    @GetMapping("/notificacoes")
    public ResponseEntity<?> notificacoes(@RequestHeader(value = "X-Auth-Token", required = false) String token) {
        Usuario u = exigirLogin(token);
        return ResponseEntity.ok(Map.of(
                "notificacoes", hotel.listarNotificacoes(u.usuario()).stream().map(n -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", n.getId());
                    m.put("titulo", n.getTitulo());
                    m.put("mensagem", n.getMensagem());
                    m.put("tipo", n.getTipo());
                    m.put("lida", n.isLida());
                    m.put("criadoEm", n.getCriadoEm() == null ? "" : n.getCriadoEm().toString());
                    return m;
                }).toList(),
                "naoLidas", hotel.contarNaoLidas(u.usuario())));
    }

    @PostMapping("/notificacoes/lidas")
    public ResponseEntity<?> marcarLidas(@RequestHeader(value = "X-Auth-Token", required = false) String token) {
        Usuario u = exigirLogin(token);
        hotel.marcarNotificacoesLidas(u.usuario());
        return ResponseEntity.ok(Map.of("status", "ok"));
    }

    // ---- cartões salvos -----------------------------------------------------

    @GetMapping("/cartoes")
    public ResponseEntity<?> listarCartoes(@RequestHeader(value = "X-Auth-Token", required = false) String token) {
        Usuario u = exigirLogin(token);
        return ResponseEntity.ok(hotel.listarCartoes(u.usuario()).stream()
                .map(HotelService::cartaoView).toList());
    }

    public record NovoCartaoReq(String numeroCartao, String nomeTitular, String validade) {}

    @PostMapping("/cartoes")
    public ResponseEntity<?> salvarCartao(@RequestHeader(value = "X-Auth-Token", required = false) String token,
                                          @RequestBody(required = false) NovoCartaoReq req) {
        Usuario u = exigirLogin(token);
        if (req == null) throw new IllegalArgumentException("Informe os dados do cartão.");
        CartaoSalvo cartao = hotel.salvarCartao(u.usuario(), req.numeroCartao(), req.nomeTitular(), req.validade());
        return ResponseEntity.status(HttpStatus.CREATED).body(HotelService.cartaoView(cartao));
    }

    @DeleteMapping("/cartoes/{id}")
    public ResponseEntity<?> removerCartao(@RequestHeader(value = "X-Auth-Token", required = false) String token,
                                           @PathVariable long id) {
        Usuario u = exigirLogin(token);
        hotel.removerCartao(id, u.usuario());
        return ResponseEntity.ok(Map.of("status", "ok"));
    }

    // ---- quartos ----
    @GetMapping("/quartos")
    public List<Map<String, Object>> quartos() {
        // Visão pública: sem motivo de manutenção, quem marcou limpeza etc.
        return hotel.listarQuartos().stream().map(q -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("numero", q.getNumero());
            m.put("tipo", q.getTipo());
            m.put("nome", q.getNome());
            m.put("descricao", q.getDescricao());
            m.put("vista", q.getVista());
            m.put("capacidade", q.getCapacidade());
            m.put("metragemM2", q.getMetragemM2());
            m.put("diaria", q.diariaEfetiva());
            m.put("diariaBase", q.getDiaria());
            m.put("descontoPercentual", q.getDescontoPercentual());
            m.put("foto", q.getFoto());
            m.put("vendavel", q.isVendavel());
            m.put("emLimpeza", q.isEmLimpeza());
            m.put("emManutencao", q.isEmManutencao());
            return m;
        }).toList();
    }

    /** Mapa do andar: quartos com "ocupado" e o aviso abaixo dos ocupados. */
    @GetMapping("/quartos/mapa")
    public List<Map<String, Object>> mapaQuartos() {
        return hotel.mapaQuartos();
    }

    /** Frigobar e serviço de quarto com preço por unidade. */
    @GetMapping("/frigobar")
    public List<Map<String, Object>> frigobar() {
        return HotelService.FRIGOBAR.entrySet().stream()
                .map(e -> Map.<String, Object>of("item", e.getKey(), "preco", e.getValue()))
                .toList();
    }

    @GetMapping("/info")
    public Map<String, Object> info() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("hotel", "Imperial Palace");
        out.put("pagamento", pagamento.nome());
        out.put("demonstracao", "DEMO".equals(pagamento.nome()));
        out.put("aviso", "DEMO".equals(pagamento.nome())
                ? "Pagamento de DEMONSTRAÇÃO — nenhum valor será cobrado e nenhum dado de cartão é guardado."
                : "ASAAS".equals(pagamento.nome())
                ? "Pagamento real via Asaas (PIX + cartão). A confirmação do PIX é por polling, até o site ter endereço público para o webhook."
                : "Pagamento real via Mercado Pago.");
        out.put("travaMinutos", 15);
        out.put("pixMinutos", 30);
        // Regras oficiais da casa (o front mostra sem hardcode):
        out.put("horaCheckin", "14:00");
        out.put("horaCheckout", "12:00");
        out.put("toleranciaCheckoutMinutos", 10);
        out.put("minimoDiarias", HotelService.MIN_NOITES);
        out.put("cancelamentoGratuitoHoras", hotel.politicaCancelamento().getJanelaGratuitaHoras());
        Map<String, Object> ocupacao = hotel.ocupacao();
        out.put("totalQuartos", ocupacao.get("totalQuartos"));
        out.put("quartosVendaveis", ocupacao.get("quartosVendaveis"));
        out.put("planos", List.of(
                Map.of("plano", "ESSENCIAL", "desconto", "10%", "mensalidade", 0),
                Map.of("plano", "PLUS", "desconto", "20%", "mensalidade", 49),
                Map.of("plano", "PREMIUM", "desconto", "30%", "mensalidade", 99)));
        return out;
    }

    // ---- reservas ----
    public record CriarReservaReq(int quartoNumero, String hospedeNome,
                                  LocalDate checkin, LocalDate checkout,
                                  String plano, Long pontosUsados,
                                  String documento, String documentoTipo,
                                  Integer hospedes, Boolean adicionalSpa,
                                  Boolean adicionalTransfer, Boolean adicionalCafe,
                                  String cupomCodigo) {}

    /** Disponibilidade de verdade para um período (a assistente usa para
     *  conferir antes de pedir o resto; a criação da reserva confirma). */
    @GetMapping("/reservas/disponibilidade")
    public ResponseEntity<?> disponibilidade(
            @RequestParam int quarto,
            @RequestParam LocalDate checkin,
            @RequestParam LocalDate checkout) {
        HotelService.Disponibilidade d = hotel.disponibilidade(quarto, checkin, checkout);
        return ResponseEntity.ok(Map.of(
                "quarto", d.quarto(), "disponivel", d.disponivel(),
                "quartoSugerido", d.quartoSugerido()));
    }

    /** Preço de cada noite de uma estadia (lote 2, história 3): público —
     *  a revisão mostra o detalhamento antes de fechar a reserva. */
    @GetMapping("/reservas/preco-noites")
    public List<Map<String, Object>> precoNoites(@RequestParam int quarto,
                                                 @RequestParam LocalDate checkin,
                                                 @RequestParam LocalDate checkout) {
        return hotel.precosNoite(quarto, checkin, checkout);
    }

    /** Validação de cupom para a revisão da reserva (lote 2, história 3):
     *  público — devolve se vale, o desconto e a mensagem de erro. */
    @GetMapping("/cupons/validar")
    public Map<String, Object> validarCupom(@RequestParam String codigo,
                                            @RequestParam int quarto,
                                            @RequestParam LocalDate checkin,
                                            @RequestParam LocalDate checkout,
                                            @RequestParam(required = false) String plano,
                                            @RequestHeader(value = "X-Auth-Token", required = false) String token) {
        // Desconto de plano só do plano ATUAL da conta logada; o parâmetro
        // "plano" do cliente é ignorado.
        String planoReal = auth.validarToken(token)
                .flatMap(u -> auth.contaDe(u.usuario()))
                .map(Conta::getPlano).orElse(null);
        HotelService.ValidacaoCupom v = hotel.validarCupomParaReserva(codigo, quarto, checkin, checkout, planoReal);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("valido", v.valido());
        out.put("codigo", v.codigo());
        out.put("tipo", v.tipo());
        out.put("valor", v.valor());
        out.put("desconto", v.desconto());
        out.put("subtotal", v.subtotal());
        out.put("mensagem", v.mensagem());
        return out;
    }

    // ---- assistente: ocupação, próxima data livre, papéis da equipe --------

    /** Ocupação de agora, só contagens (a assistente usa para "quantos hóspedes tem no hotel"). */
    @GetMapping("/ocupacao")
    public Map<String, Object> ocupacao() {
        return hotel.ocupacao();
    }

    // ---- presença: quantas sessões estão com o site aberto (dados reais) ----

    public record HeartbeatReq(String sessaoId, Integer quarto) {
    }

    /**
     * Heartbeat de presença: cada aba aberta manda o seu id de sessão e o
     * quarto que está vendo (ou null). Público — presença não é dado de
     * conta. Devolve a contagem atual, igual ao GET /presenca/online.
     */
    @PostMapping("/presenca/heartbeat")
    public Map<String, Object> heartbeat(@RequestBody(required = false) HeartbeatReq req) {
        if (req == null) throw new IllegalArgumentException("Sessão inválida.");
        presenca.heartbeat(req.sessaoId(), req.quarto());
        return presenca.online();
    }

    /**
     * Quem está on-line agora: {"online": N, "porQuarto": {"402": 2}}.
     * Sessões sem heartbeat há mais de 90 s já saíram da contagem.
     */
    @GetMapping("/presenca/online")
    public Map<String, Object> presencaOnline() {
        return presenca.online();
    }

    /** Quando o quarto fica livre (ou "livre agora"), com a diária. */
    @GetMapping("/quartos/{numero}/proxima-livre")
    public ResponseEntity<?> proximaLivre(@PathVariable int numero,
                                          @RequestParam(required = false) LocalDate aPartirDe) {
        HotelService.ProximaLivre p = hotel.proximaLivre(numero, aPartirDe);
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("quarto", p.quarto());
        resp.put("livreAgora", p.livreAgora());
        resp.put("proximaLivre", p.proximaLivre() == null ? "" : p.proximaLivre().toString());
        resp.put("diaria", p.diaria());
        resp.put("ocupadoAte", p.ocupadoAte() == null ? "" : p.ocupadoAte().toString());
        resp.put("emManutencao", p.emManutencao());
        return ResponseEntity.ok(resp);
    }

    /** Quartos livres num período, com preço (a assistente usa para "quartos livres para 03/12 a 05/12"). */
    @GetMapping("/quartos/livres")
    public ResponseEntity<?> quartosLivres(@RequestParam LocalDate checkin,
                                           @RequestParam LocalDate checkout) {
        return ResponseEntity.ok(hotel.quartosLivres(checkin, checkout));
    }

    /** Papéis da equipe (34 cargos) — só com login de equipe. */
    @GetMapping("/equipe/papeis")
    public Map<String, Object> papeisEquipe(
            @RequestHeader(value = "X-Auth-Token", required = false) String token) {
        exigirEquipe(token);
        List<Map<String, Object>> papeis = hotel.papeisEquipe();
        return Map.of("total", papeis.size(), "papeis", papeis);
    }

    @PostMapping("/reservas")
    public ResponseEntity<?> criarReserva(
            @RequestHeader(value = "X-Auth-Token", required = false) String token,
            @RequestBody(required = false) CriarReservaReq req) {
        try {
            if (req == null) throw new IllegalArgumentException("Informe os dados da reserva.");
            // Reserva exige login: a reserva fica gravada na conta logada,
            // nunca mais com conta nula (visitante não trava quarto).
            Usuario u = exigirLogin(token);
            String contaEmail = u.usuario();
            // Documento validado ANTES de criar: erro não deixa trava órfã.
            String docTipo = null;
            if (req.documento() != null && !req.documento().isBlank()) {
                docTipo = "PASSAPORTE".equalsIgnoreCase(req.documentoTipo()) ? "PASSAPORTE" : "CPF";
                if (!CpfValidator.documentoValido(req.documento(), docTipo)) {
                    throw new IllegalArgumentException("Documento inválido — confira o CPF ou o passaporte.");
                }
            }
            Reserva reserva = hotel.criarReserva(req.quartoNumero(), req.hospedeNome(),
                    req.checkin(), req.checkout(), contaEmail,
                    req.plano(),
                    req.pontosUsados() == null ? 0 : req.pontosUsados(),
                    req.hospedes() == null ? 2 : req.hospedes(),
                    Boolean.TRUE.equals(req.adicionalSpa()),
                    Boolean.TRUE.equals(req.adicionalTransfer()),
                    Boolean.TRUE.equals(req.adicionalCafe()),
                    req.cupomCodigo());
            // Documento informado na conversa com a assistente (ou em outro
            // canal): fica guardado na reserva para o check-in online já
            // vir preenchido. Validado como no check-in.
            if (docTipo != null) {
                reserva = hotel.anexarDocumento(reserva, req.documento(), docTipo);
            }
            Map<String, Object> view = reservaView(reserva);
            view.put("previaPontos", hotel.previaPontos(reserva));
            return ResponseEntity.status(HttpStatus.CREATED).body(view);
        } catch (HotelService.QuartoOcupadoException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of(
                    "erro", e.getMessage(), "quarto", e.getQuarto(),
                    "quartoSugerido", e.getAlternativo()));
        }
    }

    @GetMapping("/reservas/{id}")
    public ResponseEntity<?> buscarReserva(@PathVariable String id,
                                           @RequestHeader(value = "X-Auth-Token", required = false) String token) {
        Usuario u = exigirLogin(token);
        // §65: abrir reserva é de quem atende o hóspede (Recepção,
        // Concierge, Spa, Restaurante, Governança na limpeza, Financeiro
        // e Direção). Manutenção, Segurança, RH e Compras levam 403.
        if (!u.isCliente()) {
            String perfil = AuthService.perfilEquipe(u.cargo(), u.setor());
            boolean pode = switch (perfil) {
                case "recepcao", "concierge", "spa", "restaurante", "governanca",
                        "camareira" -> true;
                case "financeiro" -> AuthService.podeVerFinanceiro(u.cargo());
                default -> false;
            };
            if (!pode) {
                throw new AcessoNegadoException(
                        "Seu cargo não abre reservas — só quem atende o hóspede.");
            }
        }
        return ResponseEntity.ok(reservaViewEquipe(exigirReservaDonoOuEquipe(id, u), u));
    }

    // ---- consulta pública por código + e-mail (história 3a) ----
    // Sem login: a prova é código + e-mail juntos. Código errado OU e-mail
    // errado devolvem o mesmo 404, sem revelar qual dos dois falhou.

    /** Consulta pública mascarada (sem documento/chave/PIX), com rate-limit. */
    @GetMapping("/reservas/consultar")
    public ResponseEntity<?> consultarReserva(@RequestParam String codigo,
                                              @RequestParam String email,
                                              HttpServletRequest httpReq) {
        rateLimiter.verificar("consulta:" + ipDaRequisicao(httpReq), limite("consulta", 20), java.time.Duration.ofMinutes(1));
        return ResponseEntity.ok(reservaViewConsulta(hotel.consultarReserva(codigo, email)));
    }

    /** Prévia da multa do cancelamento (consulta sem login, mesmo código + e-mail). */
    @GetMapping("/reservas/consultar/previsao-cancelamento")
    public ResponseEntity<?> previsaoCancelamentoConsulta(@RequestParam String codigo,
                                                          @RequestParam String email,
                                                          HttpServletRequest httpReq) {
        rateLimiter.verificar("consulta:" + ipDaRequisicao(httpReq), limite("consulta", 20), java.time.Duration.ofMinutes(1));
        Reserva r = hotel.consultarReserva(codigo, email);
        return ResponseEntity.ok(hotel.calcularMulta(r));
    }

    public record ConsultaReq(String codigo, String email) {}

    /** Cancelamento: exige login do DONO (código+e-mail não cancelam mais). */
    @PostMapping("/reservas/consultar/cancelar")
    public ResponseEntity<?> cancelarConsulta(
            @RequestHeader(value = "X-Auth-Token", required = false) String token,
            @RequestBody(required = false) ConsultaReq req) {
        Usuario u = exigirLogin(token);
        if (req == null) throw new IllegalArgumentException("Informe código e e-mail.");
        Reserva reserva = hotel.consultarReserva(req.codigo(), req.email());
        if (reserva.getContaEmail() == null
                || !reserva.getContaEmail().equalsIgnoreCase(u.usuario())) {
            throw new AcessoNegadoException("Só o dono logado cancela a reserva.");
        }
        return ResponseEntity.ok(reservaView(hotel.cancelarReservaAutoatendimento(
                reserva.getId(), u.usuario(), u.cargo())));
    }

    public record AlterarDatasConsultaReq(String codigo, String email,
                                          LocalDate checkin, LocalDate checkout,
                                          Integer aceitarTrocaPara) {}

    /** Alteração de datas: exige login do DONO. */
    @PostMapping("/reservas/consultar/alterar-datas")
    public ResponseEntity<?> alterarDatasConsulta(
            @RequestHeader(value = "X-Auth-Token", required = false) String token,
            @RequestBody(required = false) AlterarDatasConsultaReq req) {
        Usuario u = exigirLogin(token);
        if (req == null) throw new IllegalArgumentException("Informe código, e-mail e as novas datas.");
        Reserva reserva = hotel.consultarReserva(req.codigo(), req.email());
        if (reserva.getContaEmail() == null
                || !reserva.getContaEmail().equalsIgnoreCase(u.usuario())) {
            throw new AcessoNegadoException("Só o dono logado altera as datas.");
        }
        return ResponseEntity.ok(alteracaoView(
                hotel.alterarDatas(reserva.getId(), req.checkin(), req.checkout(), req.aceitarTrocaPara())));
    }

    public record AlterarDatasReq(LocalDate checkin, LocalDate checkout,
                                  Integer aceitarTrocaPara) {}

    /** Alteração de datas em "Minha estadia" (dono ou equipe). */
    @PostMapping("/reservas/{id}/alterar-datas")
    public ResponseEntity<?> alterarDatas(@PathVariable String id,
                                         @RequestHeader(value = "X-Auth-Token", required = false) String token,
                                         @RequestBody(required = false) AlterarDatasReq req) {
        Usuario u = exigirLogin(token);
        if (req == null) throw new IllegalArgumentException("Informe as novas datas.");
        exigirReservaDonoOuEquipe(id, u);
        if (!u.isCliente()) exigirRecepcaoOuDirecao(u, "alterar datas de reserva");
        return ResponseEntity.ok(alteracaoView(
                hotel.alterarDatas(id, req.checkin(), req.checkout(), req.aceitarTrocaPara())));
    }

    /** Resposta da alteração de datas: conflito/sugestão, novo total e diferença. */
    private Map<String, Object> alteracaoView(HotelService.AlteracaoResult resultado) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("conflito", resultado.conflito());
        view.put("mensagem", resultado.mensagem());
        view.put("quartoSugerido", resultado.quartoSugerido() == null ? 0 : resultado.quartoSugerido());
        view.put("novoTotal", resultado.novoTotal());
        view.put("diferenca", resultado.diferenca());
        view.put("reserva", reservaView(resultado.reserva()));
        return view;
    }

    @PostMapping("/reservas/{id}/cancelar")
    public ResponseEntity<?> cancelarReserva(@PathVariable String id,
                                             @RequestHeader(value = "X-Auth-Token", required = false) String token) {
        Usuario u = exigirLogin(token);
        exigirReservaDonoOuEquipe(id, u);
        if (!u.isCliente()) exigirRecepcaoOuDirecao(u, "cancelar reserva");
        // Autoatendimento (hóspede): só antes do check-in. A equipe
        // (Recepção) pode cancelar depois do check-in.
        Reserva reserva = u.isCliente()
                ? hotel.cancelarReservaAutoatendimento(id, u.usuario(), u.cargo())
                : hotel.cancelarReserva(id, u.usuario(), u.cargo());
        return ResponseEntity.ok(reservaView(reserva));
    }

    /**
     * Prévia do cancelamento (história 1): multa e valor líquido pela
     * política vigente, ANTES da confirmação final. Dono ou equipe.
     */
    @GetMapping("/reservas/{id}/previsao-cancelamento")
    public Map<String, Object> previsaoCancelamento(@PathVariable String id,
                                                    @RequestHeader(value = "X-Auth-Token", required = false) String token) {
        Usuario u = exigirLogin(token);
        exigirReservaDonoOuEquipe(id, u);
        if (!u.isCliente() && !AuthService.podeVerValores(u.cargo(), u.setor())) {
            throw new AcessoNegadoException("Só a Recepção, a Direção ou o Financeiro vê a previsão de cancelamento.");
        }
        HotelService.PrevisaoCancelamento p = hotel.previsaoCancelamento(id);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("gratuita", p.gratuita());
        out.put("multa", p.multa());
        out.put("valorLiquido", p.valorLiquido());
        out.put("totalPago", p.totalPago());
        out.put("janelaHoras", p.janelaHoras());
        out.put("modoMulta", p.modoMulta());
        out.put("horasAteCheckin", p.horasAteCheckin());
        return out;
    }

    /**
     * No-Show (história 1): a Recepção marca uma reserva confirmada cuja
     * data de check-in expirou sem registro de entrada. Libera o quarto,
     * aplica a multa de cancelamento tardio e registra a ocorrência.
     */
    @PostMapping("/reservas/{id}/no-show")
    public ResponseEntity<?> marcarNoShow(@PathVariable String id,
                                          @RequestHeader(value = "X-Auth-Token", required = false) String token) {
        Usuario u = exigirEquipe(token);
        return ResponseEntity.ok(reservaView(hotel.marcarNoShow(id, u.cargo(), u.setor(), u.usuario())));
    }

    public record RealocarReq(Integer novoQuarto, Boolean isentarDiferenca, String motivo) {}

    /** Upgrade / realocação de quarto (lote 2, história 2): só a Recepção
     *  (e o Gerente Geral). A isenção da diferença é só do Gerente Geral. */
    @PostMapping("/reservas/{id}/realocar")
    public ResponseEntity<?> realocar(@PathVariable String id,
                                      @RequestHeader(value = "X-Auth-Token", required = false) String token,
                                      @RequestBody(required = false) RealocarReq req) {
        Usuario u = exigirEquipe(token);
        if (req == null) throw new IllegalArgumentException("Informe o novo quarto.");
        Reserva r = hotel.realocarReserva(id, req.novoQuarto() == null ? 0 : req.novoQuarto(),
                Boolean.TRUE.equals(req.isentarDiferenca()), req.motivo(),
                u.cargo(), u.setor(), u.usuario());
        return ResponseEntity.ok(reservaView(r));
    }

    /** Quartos livres e limpos que comportam a reserva (para a realocação). */
    @GetMapping("/reservas/{id}/realocacao-opcoes")
    public List<Map<String, Object>> realocacaoOpcoes(@PathVariable String id,
                                                      @RequestHeader(value = "X-Auth-Token", required = false) String token) {
        Usuario u = exigirEquipe(token);
        return hotel.realocacaoOpcoes(id, u.cargo(), u.setor());
    }

    public record PagamentoCartaoReq(String numeroCartao, int parcelas, Boolean salvarCartao, Long cartaoSalvoId,
                                     String nomeTitular, String validade, String cvv) {}

    @PostMapping("/reservas/{id}/pagamento-cartao")
    public ResponseEntity<?> pagarCartao(@PathVariable String id,
                                         @RequestHeader(value = "X-Auth-Token", required = false) String token,
                                         @RequestBody(required = false) PagamentoCartaoReq req,
                                         HttpServletRequest httpReq) {
        Usuario u = exigirLogin(token);
        if (req == null) throw new IllegalArgumentException("Informe os dados do cartão.");
        exigirReservaDono(id, u);
        Reserva reserva;
        if (req.cartaoSalvoId() != null) {
            reserva = hotel.pagarComCartaoSalvo(id, req.cartaoSalvoId(), req.parcelas());
        } else {
            reserva = hotel.pagarCartao(id, req.numeroCartao(), req.parcelas(), req.salvarCartao(),
                    req.nomeTitular(), req.validade(), req.cvv(), ipDaRequisicao(httpReq));
        }
        if (reserva.getStatus() == Reserva.Status.CHECKIN_BLOQUEADO) {
            return ResponseEntity.status(HttpStatus.PAYMENT_REQUIRED).body(reservaView(reserva));
        }
        return ResponseEntity.ok(reservaView(reserva));
    }

    @PostMapping("/reservas/{id}/pagamento-pix")
    public Map<String, Object> gerarPix(@PathVariable String id,
                                        @RequestHeader(value = "X-Auth-Token", required = false) String token) {
        Usuario u = exigirLogin(token);
        exigirReservaDono(id, u);
        return reservaView(hotel.gerarPix(id));
    }

    @PostMapping("/reservas/{id}/simular-pix-pago")
    public Map<String, Object> simularPixPago(@PathVariable String id,
                                              @RequestHeader(value = "X-Auth-Token", required = false) String token) {
        Usuario u = exigirLogin(token);
        exigirReservaDono(id, u);
        return reservaView(hotel.simularPixPago(id));
    }

    /**
     * Polling do PIX real (Asaas): consulta o status da cobrança e confirma
     * na hora se já foi pago (reserva, diferença ou saldo). A aba PIX chama
     * este endpoint a cada 15 s até RECEIVED/CONFIRMED ou o cancelamento
     * automático de 30 min. No modo demonstração, só devolve o estado atual.
     */
    @GetMapping("/reservas/{id}/status-pagamento")
    public Map<String, Object> statusPagamento(@PathVariable String id,
                                               @RequestHeader(value = "X-Auth-Token", required = false) String token) {
        Usuario u = exigirLogin(token);
        exigirReservaDonoOuEquipe(id, u);
        return hotel.consultarStatusPagamento(id);
    }

    /**
     * Webhook do Asaas (POST /api/asaas/webhook): confirma o pagamento
     * quando o Asaas avisa (PAYMENT_RECEIVED / PAYMENT_CONFIRMED). Público,
     * mas só aceita com o token certo no header `asaas-access-token`
     * (configuração asaas.webhook-token / ASAAS_WEBHOOK_TOKEN). Sem o token
     * configurado, recusa tudo (fail-closed). O site ainda não tem URL
     * pública — a confirmação principal, por enquanto, é o polling.
     */
    @PostMapping("/asaas/webhook")
    public ResponseEntity<?> webhookAsaas(
            @RequestHeader(value = "asaas-access-token", required = false) String token,
            @RequestBody Map<String, Object> corpo) {
        String esperado = env.getProperty("asaas.webhook-token");
        if (esperado == null || esperado.isBlank()) esperado = env.getProperty("ASAAS_WEBHOOK_TOKEN");
        if (esperado == null || esperado.isBlank() || token == null
                || !java.security.MessageDigest.isEqual(
                        token.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                        esperado.getBytes(java.nio.charset.StandardCharsets.UTF_8))) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("ok", false));
        }
        String evento = corpo == null ? "" : String.valueOf(corpo.getOrDefault("event", ""));
        if (!"PAYMENT_RECEIVED".equals(evento) && !"PAYMENT_CONFIRMED".equals(evento)) {
            return ResponseEntity.ok(Map.of("ok", true));
        }
        Object pay = corpo.get("payment");
        String pagamentoId = "";
        if (pay instanceof Map<?, ?> m && m.get("id") != null) {
            pagamentoId = String.valueOf(m.get("id"));
        }
        hotel.confirmarPagamentoAsaas(pagamentoId);
        return ResponseEntity.ok(Map.of("ok", true));
    }

    // ---- check-in online / chave digital / check-out digital ---------------

    public record CheckinOnlineReq(String nomeCompleto, String documento, String documentoTipo,
                                   LocalDate dataNascimento, String telefone, String endereco,
                                   List<String> acompanhantes, String horaChegadaPrevista,
                                   String pedidosEspeciais, boolean aceitouTermos) {}

    @PostMapping("/reservas/{id}/checkin-online")
    public ResponseEntity<?> checkinOnline(@PathVariable String id,
                                           @RequestHeader(value = "X-Auth-Token", required = false) String token,
                                           @RequestBody(required = false) CheckinOnlineReq req) {
        Usuario u = exigirLogin(token);
        if (req == null) throw new IllegalArgumentException("Informe os dados do check-in.");
        exigirReservaDono(id, u);
        HotelService.CheckinResult resultado = hotel.checkinOnline(id, req.nomeCompleto(), req.documento(),
                req.documentoTipo(), req.dataNascimento(), req.telefone(), req.endereco(),
                req.acompanhantes(), req.horaChegadaPrevista(), req.pedidosEspeciais(), req.aceitouTermos());
        hotel.registrarAuditoria(u.usuario(), u.cargo(), "CHECKIN_ONLINE", "reserva:" + id,
                "PAGA", "PAGA — check-in feito",
                "Check-in online (" + req.nomeCompleto() + "); +" + resultado.pontosGanhos() + " pontos.");
        Map<String, Object> view = reservaView(resultado.reserva());
        view.put("pontosGanhos", resultado.pontosGanhos());
        view.put("mensagem", resultado.mensagem());
        view.put("saldoRestante", resultado.saldoRestante());
        return ResponseEntity.ok(view);
    }

    public record QuitarSaldoReq(String meioPagamento, String numeroCartao, Long cartaoSalvoId,
                                 String nomeTitular, String validade, String cvv) {}

    /** Quita o saldo restante de uma reserva PAGA (check-in: "pagar o saldo agora"). */
    @PostMapping("/reservas/{id}/quitar-saldo")
    public ResponseEntity<?> quitarSaldo(@PathVariable String id,
                                        @RequestHeader(value = "X-Auth-Token", required = false) String token,
                                        @RequestBody(required = false) QuitarSaldoReq req,
                                        HttpServletRequest httpReq) {
        Usuario u = exigirLogin(token);
        if (req == null) throw new IllegalArgumentException("Informe o meio de pagamento.");
        // Dono quita como quiser; Recepção/Direção quita no balcão (PIX ou
        // cartão digitado), mas NUNCA com o cartão salvo do hóspede.
        if (u.isCliente()) {
            exigirReservaDono(id, u);
        } else {
            exigirReservaDonoOuEquipe(id, u);
            if (!AuthService.podeVerValores(u.cargo(), u.setor())) {
                throw new AcessoNegadoException("Só a Recepção, a Direção ou o Financeiro pode quitar saldo.");
            }
            if (req.cartaoSalvoId() != null) {
                throw new AcessoNegadoException(
                        "A equipe não usa o cartão salvo do hóspede.");
            }
        }
        return ResponseEntity.ok(reservaView(hotel.quitarSaldo(id,
                req.meioPagamento() == null ? "CARTAO" : req.meioPagamento(),
                req.numeroCartao(), req.cartaoSalvoId(),
                req.nomeTitular(), req.validade(), req.cvv(), ipDaRequisicao(httpReq))));
    }

    @PostMapping("/reservas/{id}/liberar-chave")
    public ResponseEntity<?> liberarChave(@PathVariable String id,
                                          @RequestHeader(value = "X-Auth-Token", required = false) String token) {
        Usuario u = exigirLogin(token);
        exigirReservaDonoOuEquipe(id, u);
        if (!u.isCliente()) exigirRecepcaoOuDirecao(u, "liberar a chave digital");
        return ResponseEntity.ok(reservaView(hotel.liberarChave(id)));
    }

    @PostMapping("/reservas/{id}/checkin")
    public Map<String, Object> checkin(@PathVariable String id,
                                       @RequestHeader(value = "X-Auth-Token", required = false) String token) {
        Usuario u = exigirEquipe(token);
        exigirRecepcaoOuDirecao(u, "fazer check-in");
        Reserva r = hotel.checkin(id);
        hotel.registrarAuditoria(u.usuario(), u.cargo(), "CHECKIN", "reserva:" + id,
                "PAGA", "PAGA — check-in feito",
                "Check-in de recepção do quarto " + r.getQuartoNumero() + " (" + r.getHospedeNome() + ").");
        return reservaView(r);
    }

    public record CheckoutDigitalReq(String meioPagamento, String numeroCartao, Long cartaoSalvoId,
                                     boolean lateCheckout, Integer avaliacaoNota,
                                     String avaliacaoComentario,
                                     String nomeTitular, String validade, String cvv) {}

    @PostMapping("/reservas/{id}/checkout-digital")
    public ResponseEntity<?> checkoutDigital(@PathVariable String id,
                                             @RequestHeader(value = "X-Auth-Token", required = false) String token,
                                             @RequestBody(required = false) CheckoutDigitalReq req,
                                             HttpServletRequest httpReq) {
        Usuario u = exigirLogin(token);
        if (req == null) throw new IllegalArgumentException("Informe os dados do check-out.");
        exigirReservaDono(id, u);
        HotelService.CheckoutResult resultado = hotel.checkoutDigital(id,
                req.meioPagamento() == null ? "CARTAO" : req.meioPagamento(),
                req.numeroCartao(), req.cartaoSalvoId(), req.lateCheckout(),
                req.avaliacaoNota(), req.avaliacaoComentario(),
                req.nomeTitular(), req.validade(), req.cvv(), ipDaRequisicao(httpReq));
        hotel.registrarAuditoria(u.usuario(), u.cargo(), "CHECKOUT_DIGITAL", "reserva:" + id,
                "PAGA", "CONCLUIDA",
                "Check-out digital do quarto " + resultado.reserva().getQuartoNumero()
                        + " (" + resultado.reserva().getHospedeNome() + "); recibo "
                        + resultado.recibo() + ".");
        Map<String, Object> view = reservaView(resultado.reserva());
        view.put("recibo", resultado.recibo());
        view.put("saldoPago", resultado.saldoPago());
        view.put("pontosComplemento", resultado.pontosComplemento());
        view.put("aguardandoPix", resultado.aguardandoPix());
        return ResponseEntity.ok(view);
    }

    @PostMapping("/reservas/{id}/checkout")
    public Map<String, Object> checkout(@PathVariable String id,
                                        @RequestHeader(value = "X-Auth-Token", required = false) String token) {
        Usuario u = exigirEquipe(token);
        exigirRecepcaoOuDirecao(u, "fazer check-out");
        Reserva r = hotel.checkout(id);
        hotel.registrarAuditoria(u.usuario(), u.cargo(), "CHECKOUT", "reserva:" + id,
                "PAGA", "CONCLUIDA",
                "Check-out de recepção do quarto " + r.getQuartoNumero() + " (" + r.getHospedeNome() + ").");
        return reservaView(r);
    }

    // ---- hóspede: extrato ao vivo, pedidos e ficar mais dias ----

    @GetMapping("/hospede/{id}/extrato")
    public ResponseEntity<?> extrato(@PathVariable String id,
                                     @RequestHeader(value = "X-Auth-Token", required = false) String token) {
        Usuario u = exigirLogin(token);
        Reserva r = exigirReservaDonoOuEquipe(id, u);
        if (!u.isCliente() && !AuthService.podeVerValores(u.cargo(), u.setor())) {
            throw new AcessoNegadoException("Só a Recepção, a Direção ou o Financeiro vê o extrato do hóspede.");
        }
        return ResponseEntity.ok(extratoView(r));
    }

    @GetMapping("/reservas/{id}/extrato")
    public ResponseEntity<?> extratoReserva(@PathVariable String id,
                                            @RequestHeader(value = "X-Auth-Token", required = false) String token) {
        return extrato(id, token);
    }

    public record ConsumoReq(String descricao, BigDecimal valor, String setor) {}

    /** Lançamento de consumo no fólio (lote 2, história 1): só a equipe
     *  (Recepção, Spa, Concierge) e só em reserva hospedada. */
    @PostMapping("/hospede/{id}/consumo")
    public Map<String, Object> lancarConsumo(@PathVariable String id,
                                             @RequestHeader(value = "X-Auth-Token", required = false) String token,
                                             @RequestBody(required = false) ConsumoReq req) {
        Usuario u = exigirEquipe(token);
        if (req == null) throw new IllegalArgumentException("Informe descrição e valor do consumo.");
        return reservaView(hotel.lancarConsumo(id, req.descricao(), req.valor(), req.setor(),
                u.cargo(), u.setor(), u.usuario()));
    }

    public record PedidoReq(String item, int quantidade) {}

    @PostMapping("/reservas/{id}/pedido")
    public ResponseEntity<?> pedirNoQuarto(@PathVariable String id,
                                           @RequestHeader(value = "X-Auth-Token", required = false) String token,
                                           @RequestBody(required = false) PedidoReq req) {
        Usuario u = exigirLogin(token);
        if (req == null) throw new IllegalArgumentException("Informe o item do pedido.");
        exigirReservaDonoOuEquipe(id, u);
        if (!u.isCliente()) exigirRecepcaoOuDirecao(u, "pedir no quarto pelo hóspede");
        return ResponseEntity.ok(reservaView(hotel.pedirNoQuarto(id, req.item(), req.quantidade())));
    }

    public record ConsumoRemoverReq(String item) {}

    @PostMapping("/reservas/{id}/consumo-remover")
    public ResponseEntity<?> removerConsumo(@PathVariable String id,
                                            @RequestHeader(value = "X-Auth-Token", required = false) String token,
                                            @RequestBody(required = false) ConsumoRemoverReq req) {
        Usuario u = exigirLogin(token);
        if (req == null || req.item() == null) throw new IllegalArgumentException("Informe o item.");
        exigirReservaDonoOuEquipe(id, u);
        if (!u.isCliente()) {
            exigirRecepcaoOuDirecao(u, "remover consumo do extrato");
            return ResponseEntity.ok(reservaView(
                    hotel.removerConsumo(id, req.item(), u.usuario(), u.cargo(), true)));
        }
        return ResponseEntity.ok(reservaView(hotel.removerConsumo(id, req.item())));
    }

    public record FicarMaisDiasReq(int dias, Integer aceitarTrocaPara) {}

    @PostMapping("/hospede/{id}/ficar-mais-dias")
    public ResponseEntity<?> ficarMaisDias(@PathVariable String id,
                                           @RequestHeader(value = "X-Auth-Token", required = false) String token,
                                           @RequestBody(required = false) FicarMaisDiasReq req) {
        Usuario u = exigirLogin(token);
        if (req == null) throw new IllegalArgumentException("Informe quantos dias a mais.");
        exigirReservaDonoOuEquipe(id, u);
        if (!u.isCliente()) exigirRecepcaoOuDirecao(u, "estender a estadia");
        HotelService.ExtensaoResult resultado =
                hotel.ficarMaisDias(id, req.dias(), req.aceitarTrocaPara());
        return ResponseEntity.ok(Map.of(
                "conflito", resultado.conflito(),
                "mensagem", resultado.mensagem(),
                "quartoSugerido", resultado.quartoSugerido() == null ? 0 : resultado.quartoSugerido(),
                "reserva", reservaView(resultado.reserva())));
    }

    // ---- equipe ----
    /**
     * Painel da equipe: exige login de quem trabalha no hotel (401 sem
     * token, 403 para hóspede). O perfil é derivado DO CARGO de quem
     * chamou — o parâmetro "perfil" da URL é ignorado: um usuário do Spa
     * não consegue pedir a fila da Recepção (com totais) só trocando o
     * seletor. Valores financeiros (total, pagoCom) só vão para a
     * Recepção e para quem vê o financeiro (Proprietário, Gerente Geral
     * e Gerente Financeiro); os demais perfis recebem só o essencial do
     * hóspede (nome e número do quarto).
     */
    @GetMapping("/equipe/painel")
    public Map<String, Object> painel(@RequestHeader(value = "X-Auth-Token", required = false) String token,
                                      @RequestParam(defaultValue = "recepcao") String perfil,
                                      @RequestParam(defaultValue = "0") int pagina,
                                      @RequestParam(defaultValue = "100") int tamanho) {
        Usuario u = exigirEquipe(token);
        String perfilReal = AuthService.perfilEquipe(u.cargo(), u.setor());
        boolean comValores = AuthService.podeVerValores(u.cargo(), u.setor());
        // Foto deduplicada por conta (não busca a mesma conta N vezes).
        Map<String, String> fotoPorConta = new java.util.HashMap<>();
        // §65: cada cargo recebe só as reservas da parte dele. Direção,
        // Recepção, Concierge e Financeiro veem a fila; Spa só quem tem
        // spa; Restaurante só pedidos/café; Mensageiro só chegadas de
        // hoje/amanhã; Governança, Manutenção, Segurança, RH e Compras
        // não recebem lista de hóspedes (têm limpezas/chamados próprios).
        java.time.LocalDate hoje = java.time.LocalDate.now(
                java.time.ZoneId.of("America/Sao_Paulo"));
        List<Map<String, Object>> linhas = hotel.listarReservas(pagina, tamanho).stream()
                .filter(r -> switch (perfilReal) {
                    case "recepcao", "concierge" -> true;
                    // RH e Compras estão no setor financeiro, mas não veem reservas.
                    case "financeiro" -> AuthService.podeVerFinanceiro(u.cargo());
                    case "mensageiro" -> !r.getCheckin().isBefore(hoje)
                            && !r.getCheckin().isAfter(hoje.plusDays(1));
                    case "spa" -> r.isAdicionalSpa() || r.getConsumos().stream()
                            .anyMatch(c -> "Spa".equals(c.getSetor()));
                    // Governança prepara/arruma o quarto de quem chega
                    // hoje ou está hospedado (preferências de quarto),
                    // sem valores e sem a fila inteira de reservas.
                    case "governanca", "camareira" -> r.isPago()
                            && !r.getCheckin().isAfter(hoje)
                            && r.getCheckout().isAfter(hoje);
                    case "restaurante" -> r.isAdicionalCafe() || r.getConsumos().stream()
                            .anyMatch(c -> "Restaurante".equals(c.getSetor())
                                    || "Concierge".equals(c.getSetor()));
                    default -> false;
                })
                .map(r -> {
            Map<String, Object> linha = new LinkedHashMap<>();
            linha.put("reservaId", r.getId());
            linha.put("hospede", r.getHospedeNome());
            // Foto de perfil do hóspede (vazia quando não tem) — aparece ao
            // lado do nome no painel da equipe.
            linha.put("foto", r.getContaEmail() == null ? ""
                    : fotoPorConta.computeIfAbsent(r.getContaEmail(), email -> auth.contaDe(email)
                            .map(c -> c.getFotoUrl() == null ? "" : c.getFotoUrl()).orElse("")));
            linha.put("quarto", r.getQuartoNumero());
            linha.put("checkin", r.getCheckin().toString());
            linha.put("checkout", r.getCheckout().toString());
            linha.put("status", r.getStatus().name());
            linha.put("pago", r.isPago());
            linha.put("checkinFeito", r.isCheckinFeito());
            linha.put("checkinRecepcaoFeito", r.isCheckinRecepcaoFeito());
            if (comValores) {
                linha.put("total", r.totalGeral());
                linha.put("pagoCom", r.getPagoCom() == null ? "" : r.getPagoCom());
            }
            Map<String, Object> prefs = preferenciasParaPerfil(
                    hotel.preferenciasJsonDe(r.getContaEmail()), perfilReal);
            if (prefs != null) linha.put("preferencias", prefs);
            return linha;
                }).toList();
        Map<String, Object> corpo = new LinkedHashMap<>();
        corpo.put("perfil", perfilReal);
        corpo.put("reservas", linhas);
        corpo.put("totalReservas", hotel.totalReservas());
        corpo.put("pagina", Math.max(0, pagina));
        corpo.put("alertas", hotel.listarAlertas(0, 100).stream()
                .filter(a -> alertaParaPerfil(a, perfilReal))
                .toList());
        corpo.put("legenda", "Verde = pago | Vermelho = devendo / bloqueado");
        if ("governanca".equals(perfilReal) || "camareira".equals(perfilReal)
                || "recepcao".equals(perfilReal) || AuthService.podeVerFinanceiro(u.cargo())) {
            corpo.put("limpezasPendentes", hotel.listarLimpezasPendentes());
        }
        if ("governanca".equals(perfilReal) || "recepcao".equals(perfilReal)
                || "manutencao".equals(perfilReal)
                || AuthService.podeVerFinanceiro(u.cargo())) {
            corpo.put("manutencoes", hotel.listarManutencoes());
        }
        return corpo;
    }

    /**
     * Preferências do hóspede filtradas pelo cargo de quem chamou (o
     * filtro vive no backend, nunca no cliente): alergias para todos os
     * perfis (segurança — quem atende o hóspede precisa saber);
     * bebidas/comidas para Concierge, Restaurante e Recepção;
     * quarto/rotina para Governança, Camareira e Recepção; lazer para
     * Spa, Concierge e Recepção; viagem e ocasião para Concierge e
     * Recepção; acessibilidade para Governança, Camareira e Recepção;
     * contato preferido só para a Recepção. A Recepção vê tudo. Devolve
     * null quando não há conta, não há JSON ou ele não abre (o campo
     * some da linha).
     */
    private Map<String, Object> preferenciasParaPerfil(String json, String perfil) {
        if (json == null || json.isBlank()) return null;
        Map<String, Object> o;
        try {
            o = JSON.readValue(json, Map.class);
        } catch (JsonProcessingException e) {
            return null;
        }
        Map<String, Object> out = new LinkedHashMap<>();
        // Alergias (dado de saúde): só perfis que atendem o hóspede.
        boolean atende = "recepcao".equals(perfil) || "concierge".equals(perfil)
                || "restaurante".equals(perfil) || "spa".equals(perfil);
        if (atende && o.get("alergias") instanceof String a && !a.isBlank()) out.put("alergias", a);
        boolean comidas = "concierge".equals(perfil) || "restaurante".equals(perfil) || "recepcao".equals(perfil);
        boolean quarto = "governanca".equals(perfil) || "camareira".equals(perfil) || "recepcao".equals(perfil);
        boolean lazer = "spa".equals(perfil) || "concierge".equals(perfil) || "recepcao".equals(perfil);
        boolean viagem = "concierge".equals(perfil) || "recepcao".equals(perfil);
        boolean acessib = "governanca".equals(perfil) || "camareira".equals(perfil) || "recepcao".equals(perfil);
        if (comidas) {
            copiarLista(o, out, "bebidas");
            copiar(o, out, "semAlcool");
            copiar(o, out, "bebidasObs");
            copiarLista(o, out, "cafeManha");
            copiarLista(o, out, "dieta");
            copiar(o, out, "comidasObs");
        }
        if (quarto) {
            copiar(o, out, "travesseiro");
            copiar(o, out, "temperatura");
            copiar(o, out, "andar");
            copiar(o, out, "silencioso");
            copiar(o, out, "cama");
            copiar(o, out, "toalhasExtras");
            copiar(o, out, "blackout");
            copiar(o, out, "acordar");
            copiar(o, out, "limpezaHora");
            copiar(o, out, "naoPerturbe");
            copiar(o, out, "earlyCheckin");
            copiar(o, out, "lateCheckout");
        }
        if (lazer) copiarLista(o, out, "lazer");
        if (viagem) {
            copiar(o, out, "motivoViagem");
            copiar(o, out, "motivoObs");
            copiarLista(o, out, "quemViaja");
            copiar(o, out, "idadesCriancas");
            copiar(o, out, "quemViajaObs");
            copiar(o, out, "ocasiao");
        }
        if (acessib) copiarLista(o, out, "acessibilidade");
        if ("recepcao".equals(perfil)) copiar(o, out, "contatoPreferido");
        return out;
    }

    private void copiar(Map<String, Object> origem, Map<String, Object> destino, String chave) {
        Object v = origem.get(chave);
        if (v == null) return;
        if (v instanceof String s && s.isBlank()) return;
        destino.put(chave, v);
    }

    private void copiarLista(Map<String, Object> origem, Map<String, Object> destino, String chave) {
        Object v = origem.get(chave);
        if (v instanceof List<?> lista && !lista.isEmpty()) destino.put(chave, lista);
    }

    /** Alerta pertence ao perfil de quem chamou? (Recepção vê todos.) */
    private boolean alertaParaPerfil(Alerta a, String perfil) {
        return switch (perfil) {
            case "camareira", "governanca" -> "camareira".equals(a.para()) || "governanca".equals(a.para());
            case "mensageiro" -> "mensageiro".equals(a.para());
            case "concierge" -> "concierge".equals(a.para());
            case "spa" -> "spa".equals(a.para());
            case "recepcao" -> true;
            default -> perfil.equals(a.para());
        };
    }

    @GetMapping("/equipe/alertas")
    public List<Alerta> alertas(@RequestHeader(value = "X-Auth-Token", required = false) String token,
                                @RequestParam(defaultValue = "0") int pagina,
                                @RequestParam(defaultValue = "100") int tamanho) {
        Usuario u = exigirEquipe(token);
        String perfil = AuthService.perfilEquipe(u.cargo(), u.setor());
        return hotel.listarAlertas(pagina, tamanho).stream()
                .filter(a -> alertaParaPerfil(a, perfil))
                .toList();
    }

    /** "Limpeza concluída" — só a Governança; o quarto volta a "Disponível". */
    @PostMapping("/equipe/limpeza/{numero}/concluir")
    public ResponseEntity<?> concluirLimpeza(@PathVariable int numero,
                                             @RequestHeader(value = "X-Auth-Token", required = false) String token) {
        Usuario u = exigirEquipe(token);
        return ResponseEntity.ok(hotel.concluirLimpeza(numero, u.cargo(), u.usuario()));
    }

    // ---- manutenção de quarto (história 2) -------------------------------

    public record ManutencaoReq(String motivo, LocalDate manutencaoAte) {}

    /** Coloca um quarto "Em Manutenção" — só Governança ou Recepção (e a direção). */
    @PostMapping("/equipe/manutencao/{numero}/iniciar")
    public ResponseEntity<?> iniciarManutencao(@PathVariable int numero,
                                               @RequestHeader(value = "X-Auth-Token", required = false) String token,
                                               @RequestBody(required = false) ManutencaoReq req) {
        Usuario u = exigirEquipe(token);
        return ResponseEntity.ok(hotel.iniciarManutencao(numero, u.cargo(), u.setor(), u.usuario(),
                req == null ? null : req.motivo(), req == null ? null : req.manutencaoAte()));
    }

    /** Encerra a manutenção — o quarto vai para "Aguardando Limpeza", nunca direto para "Disponível". */
    @PostMapping("/equipe/manutencao/{numero}/encerrar")
    public ResponseEntity<?> encerrarManutencao(@PathVariable int numero,
                                                @RequestHeader(value = "X-Auth-Token", required = false) String token) {
        Usuario u = exigirEquipe(token);
        return ResponseEntity.ok(hotel.encerrarManutencao(numero, u.cargo(), u.setor(), u.usuario()));
    }

    /** Quartos em manutenção (equipe). */
    @GetMapping("/equipe/manutencoes")
    public ResponseEntity<?> listarManutencoes(@RequestHeader(value = "X-Auth-Token", required = false) String token) {
        Usuario u = exigirEquipe(token);
        String perfil = AuthService.perfilEquipe(u.cargo(), u.setor());
        if (!"governanca".equals(perfil) && !"recepcao".equals(perfil)
                && !"manutencao".equals(perfil) && !AuthService.ehLideranca(u.cargo())) {
            throw new AcessoNegadoException("Só Governança, Recepção, Manutenção ou Direção veem as manutenções.");
        }
        return ResponseEntity.ok(hotel.listarManutencoes());
    }

    /** Movimento do dia (chegadas/saídas com nome e quarto): Recepção,
     *  Concierge, Mensageiro, Direção e Financeiro. Liderança de outro
     *  setor (Governanta, Spa, A&B, Manutenção, Segurança) não recebe
     *  nomes de hóspedes — o resumo dela usa os números do próprio setor. */
    private void exigirMovimentoDoDia(Usuario u, String acao) {
        String perfil = AuthService.perfilEquipe(u.cargo(), u.setor());
        boolean pode = "recepcao".equals(perfil) || "concierge".equals(perfil)
                || "mensageiro".equals(perfil)
                || AuthService.ehDirecaoMaxima(u.cargo())
                || "Gerente de Operações".equals(u.cargo())
                || AuthService.podeVerFinanceiro(u.cargo());
        if (!pode) {
            throw new AcessoNegadoException("Só a Recepção, a Direção ou o Financeiro pode " + acao + ".");
        }
    }

    /** Chegadas de hoje (recepção): quem chega, com check-in feito ou não. */
    @GetMapping("/equipe/chegadas-hoje")
    public ResponseEntity<?> chegadasHoje(@RequestHeader(value = "X-Auth-Token", required = false) String token) {
        Usuario u = exigirEquipe(token);
        exigirMovimentoDoDia(u, "ver as chegadas de hoje");
        return ResponseEntity.ok(hotel.chegadasHoje());
    }

    /** Saídas de hoje (recepção): quem sai, com check-out feito ou não. */
    @GetMapping("/equipe/saidas-hoje")
    public ResponseEntity<?> saidasHoje(@RequestHeader(value = "X-Auth-Token", required = false) String token) {
        Usuario u = exigirEquipe(token);
        exigirMovimentoDoDia(u, "ver as saídas de hoje");
        return ResponseEntity.ok(hotel.saidasHoje());
    }

    // ---- painel administrativo (só liderança) ------------------------------

    @GetMapping("/admin/painel")
    public ResponseEntity<?> painelAdmin(@RequestHeader(value = "X-Auth-Token", required = false) String token) {
        Usuario u = exigirLideranca(token);
        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> doc = JSON.readValue(hotel.painelAdmin(u.cargo()), Map.class);
            // Só Proprietário, Gerente Geral e Gerente Financeiro veem os
            // números: Gerente de Spa, Governanta e os demais cargos de
            // liderança recebem o documento sem receita, lucro e relatórios.
            if (!AuthService.podeVerFinanceiro(u.cargo())) {
                doc = AuthService.semFinanceiro(doc);
            }
            return ResponseEntity.ok(doc);
        } catch (JsonProcessingException e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("erro", "Não consegui ler o painel administrativo."));
        }
    }

    public record SalvarPainelReq(String conteudoJson) {}

    @PutMapping("/admin/painel")
    public ResponseEntity<?> salvarPainelAdmin(@RequestHeader(value = "X-Auth-Token", required = false) String token,
                                               @RequestBody(required = false) SalvarPainelReq req) {
        Usuario u = exigirLideranca(token);
        if (req == null) throw new IllegalArgumentException("Informe o conteúdo do painel.");
        hotel.salvarPainelAdmin(u.cargo(), req.conteudoJson());
        hotel.registrarAuditoria(u.usuario(), u.cargo(), "PAINEL_ADMIN", "painel:" + u.cargo(),
                "", "", "Painel administrativo salvo.");
        return ResponseEntity.ok(Map.of("status", "ok", "mensagem", "Painel salvo no banco."));
    }

    // ---- painel gerencial (história 3): só Gerente Geral e Proprietário ----

    private Usuario exigirGerencial(String token) {
        Usuario u = exigirLideranca(token);
        if (!AuthService.podeVerGerencial(u.cargo())) {
            throw new AcessoNegadoException(
                    "Só o Gerente Geral e o Proprietário veem os indicadores gerenciais e a auditoria.");
        }
        return u;
    }

    /** KPIs por período (hoje / 7dias / mes), com dados reais das reservas. */
    @GetMapping("/admin/kpis")
    public ResponseEntity<?> kpis(@RequestHeader(value = "X-Auth-Token", required = false) String token,
                                  @RequestParam(defaultValue = "hoje") String periodo) {
        exigirGerencial(token);
        return ResponseEntity.ok(hotel.kpis(periodo));
    }

    /** Log de auditoria completo, do mais recente para o mais antigo. */
    @GetMapping("/admin/auditoria")
    public ResponseEntity<?> auditoria(@RequestHeader(value = "X-Auth-Token", required = false) String token,
                                      @RequestParam(defaultValue = "0") int pagina,
                                      @RequestParam(defaultValue = "200") int tamanho) {
        exigirGerencial(token);
        return ResponseEntity.ok(hotel.listarAuditoria(pagina, tamanho));
    }

    /** Política de cancelamento vigente (quem vê o financeiro). */
    @GetMapping("/admin/politica-cancelamento")
    public ResponseEntity<?> politicaCancelamento(@RequestHeader(value = "X-Auth-Token", required = false) String token) {
        Usuario u = exigirLideranca(token);
        if (!AuthService.podeVerFinanceiro(u.cargo())) {
            throw new AcessoNegadoException(
                    "Só Proprietário, Gerente Geral e Gerente Financeiro veem a política de cancelamento.");
        }
        PoliticaCancelamento p = hotel.politicaCancelamento();
        return ResponseEntity.ok(Map.of(
                "janelaGratuitaHoras", p.getJanelaGratuitaHoras(),
                "modoMulta", p.getModoMulta(),
                "percentualMulta", p.getPercentualMulta()));
    }

    public record PoliticaCancelamentoReq(Integer janelaGratuitaHoras, String modoMulta,
                                          BigDecimal percentualMulta) {}

    /** Muda a política de cancelamento — só o Gerente Geral. */
    @PutMapping("/admin/politica-cancelamento")
    public ResponseEntity<?> salvarPoliticaCancelamento(
            @RequestHeader(value = "X-Auth-Token", required = false) String token,
            @RequestBody(required = false) PoliticaCancelamentoReq req) {
        Usuario u = exigirLogin(token);
        if (req == null) throw new IllegalArgumentException("Informe a política de cancelamento.");
        PoliticaCancelamento p = hotel.salvarPoliticaCancelamento(u.cargo(), u.usuario(),
                req.janelaGratuitaHoras() == null ? 48 : req.janelaGratuitaHoras(),
                req.modoMulta(), req.percentualMulta());
        return ResponseEntity.ok(Map.of(
                "janelaGratuitaHoras", p.getJanelaGratuitaHoras(),
                "modoMulta", p.getModoMulta(),
                "percentualMulta", p.getPercentualMulta()));
    }

    // ---- precificação dinâmica e cupons (lote 2, história 3) ----

    /** Precificação vigente (fim de semana + temporadas): leitura para
     *  quem vê o gerencial; a escrita é só do Gerente Geral. */
    @GetMapping("/admin/precificacao")
    public Map<String, Object> precificacao(
            @RequestHeader(value = "X-Auth-Token", required = false) String token) {
        Usuario u = exigirLogin(token);
        if (!AuthService.podeVerGerencial(u.cargo())) {
            throw new AcessoNegadoException(
                    "Só o Gerente Geral e o Proprietário veem a precificação.");
        }
        return hotel.precificacao();
    }

    public record TemporadaReq(String nome, LocalDate inicio, LocalDate fim, BigDecimal multiplicador) {}
    public record PrecificacaoReq(Boolean fimSemanaAtivo, BigDecimal multiplicadorFimSemana,
                                  List<TemporadaReq> temporadas) {}

    /** Salva a precificação — só o Gerente Geral (as temporadas enviadas
     *  substituem as vigentes por inteiro). */
    @PutMapping("/admin/precificacao")
    public Map<String, Object> salvarPrecificacao(
            @RequestHeader(value = "X-Auth-Token", required = false) String token,
            @RequestBody(required = false) PrecificacaoReq req) {
        Usuario u = exigirLogin(token);
        if (req == null) throw new IllegalArgumentException("Informe a precificação.");
        List<Temporada> temps = req.temporadas() == null ? List.of() : req.temporadas().stream().map(t -> {
            Temporada tp = new Temporada();
            tp.setNome(t.nome());
            tp.setInicio(t.inicio());
            tp.setFim(t.fim());
            tp.setMultiplicador(t.multiplicador());
            return tp;
        }).toList();
        return hotel.salvarPrecificacao(u.cargo(), u.usuario(),
                req.fimSemanaAtivo() == null || req.fimSemanaAtivo(),
                req.multiplicadorFimSemana() == null ? new BigDecimal("1.20") : req.multiplicadorFimSemana(),
                temps);
    }

    /** Cupons promocionais — CRUD só do Gerente Geral. */
    @GetMapping("/admin/cupons")
    public List<Map<String, Object>> listarCupons(
            @RequestHeader(value = "X-Auth-Token", required = false) String token) {
        Usuario u = exigirLogin(token);
        return hotel.listarCupons(u.cargo()).stream().map(this::cupomView).toList();
    }

    public record CupomReq(String codigo, String tipo, BigDecimal valor,
                           LocalDate validadeInicio, LocalDate validadeFim,
                           Integer limiteUsos, BigDecimal valorMinimo, Boolean ativo) {}

    @PostMapping("/admin/cupons")
    public ResponseEntity<?> criarCupom(
            @RequestHeader(value = "X-Auth-Token", required = false) String token,
            @RequestBody(required = false) CupomReq req) {
        Usuario u = exigirLogin(token);
        if (req == null) throw new IllegalArgumentException("Informe os dados do cupom.");
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(cupomView(hotel.criarCupom(u.cargo(), u.usuario(), cupomDe(req))));
    }

    @PutMapping("/admin/cupons/{id}")
    public Map<String, Object> atualizarCupom(
            @RequestHeader(value = "X-Auth-Token", required = false) String token,
            @PathVariable long id, @RequestBody(required = false) CupomReq req) {
        Usuario u = exigirLogin(token);
        if (req == null) throw new IllegalArgumentException("Informe os dados do cupom.");
        return cupomView(hotel.atualizarCupom(u.cargo(), u.usuario(), id, cupomDe(req)));
    }

    @DeleteMapping("/admin/cupons/{id}")
    public Map<String, String> removerCupom(
            @RequestHeader(value = "X-Auth-Token", required = false) String token,
            @PathVariable long id) {
        Usuario u = exigirLogin(token);
        hotel.removerCupom(u.cargo(), u.usuario(), id);
        return Map.of("status", "ok");
    }

    private Cupom cupomDe(CupomReq req) {
        Cupom c = new Cupom();
        c.setCodigo(req.codigo());
        c.setTipo(req.tipo() == null ? "PERCENTUAL" : req.tipo());
        c.setValor(req.valor());
        c.setValidadeInicio(req.validadeInicio());
        c.setValidadeFim(req.validadeFim());
        c.setLimiteUsos(req.limiteUsos());
        c.setValorMinimo(req.valorMinimo());
        c.setAtivo(req.ativo() == null || req.ativo());
        return c;
    }

    private Map<String, Object> cupomView(Cupom c) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("id", c.getId());
        view.put("codigo", c.getCodigo());
        view.put("tipo", c.getTipo());
        view.put("valor", c.getValor());
        view.put("validadeInicio", c.getValidadeInicio() == null ? "" : c.getValidadeInicio().toString());
        view.put("validadeFim", c.getValidadeFim() == null ? "" : c.getValidadeFim().toString());
        view.put("limiteUsos", c.getLimiteUsos());
        view.put("valorMinimo", c.getValorMinimo());
        view.put("ativo", c.isAtivo());
        view.put("usos", c.getUsos());
        return view;
    }

    @GetMapping("/admin/usuarios")
    public ResponseEntity<?> listarUsuarios(@RequestHeader(value = "X-Auth-Token", required = false) String token,
                                            @RequestParam(defaultValue = "0") int pagina,
                                            @RequestParam(defaultValue = "100") int tamanho) {
        Usuario u = exigirLideranca(token);
        // E-mails de hóspedes: só Gerente Geral, Proprietário ou liderança
        // da Direção (Governanta/Gerente de Spa ficam de fora).
        if (!AuthService.podeVerUsuarios(u.cargo(), u.setor())) {
            throw new AcessoNegadoException(
                    "Só o Gerente Geral, o Proprietário e a liderança da Direção veem a lista de usuários.");
        }
        return ResponseEntity.ok(hotel.listarUsuarios(pagina, tamanho));
    }

    public record QuartoReq(Integer numero, String tipo, String nome, String descricao,
                            String vista, Integer capacidade, Integer metragemM2,
                            BigDecimal diaria, String foto) {
        Quarto paraQuarto() {
            Quarto q = new Quarto();
            q.setNumero(numero == null ? 0 : numero);
            q.setTipo(tipo);
            q.setNome(nome);
            q.setDescricao(descricao);
            q.setVista(vista);
            q.setCapacidade(capacidade == null ? 0 : capacidade);
            q.setMetragemM2(metragemM2 == null ? 0 : metragemM2);
            q.setDiaria(diaria);
            q.setFoto(foto);
            return q;
        }
    }

    private Map<String, Object> quartoAdminView(Quarto q) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("numero", q.getNumero());
        m.put("tipo", q.getTipo());
        m.put("nome", q.getNome());
        m.put("descricao", q.getDescricao());
        m.put("vista", q.getVista());
        m.put("capacidade", q.getCapacidade());
        m.put("metragemM2", q.getMetragemM2());
        m.put("diaria", q.getDiaria());
        m.put("diariaEfetiva", q.diariaEfetiva());
        m.put("descontoPercentual", q.getDescontoPercentual());
        m.put("foto", q.getFoto());
        m.put("emLimpeza", q.isEmLimpeza());
        m.put("emManutencao", q.isEmManutencao());
        return m;
    }

    @PostMapping("/admin/quartos")
    public ResponseEntity<?> criarQuarto(@RequestHeader(value = "X-Auth-Token", required = false) String token,
                                         @RequestBody(required = false) QuartoReq req) {
        Usuario u = exigirEquipe(token);
        if (req == null) throw new IllegalArgumentException("Informe os dados do quarto.");
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(quartoAdminView(hotel.criarQuarto(u.cargo(), req.paraQuarto())));
    }

    @PutMapping("/admin/quartos/{numero}")
    public ResponseEntity<?> atualizarQuarto(@RequestHeader(value = "X-Auth-Token", required = false) String token,
                                            @PathVariable int numero,
                                            @RequestBody(required = false) QuartoReq req) {
        Usuario u = exigirEquipe(token);
        if (req == null) throw new IllegalArgumentException("Informe os dados do quarto.");
        return ResponseEntity.ok(quartoAdminView(
                hotel.atualizarQuarto(u.cargo(), u.usuario(), numero, req.paraQuarto())));
    }

    public record DescontoReq(Integer descontoPercentual) {}

    /** Desconto manual na diária (0–30% para o Gerente Geral, 0–15% para os demais cargos de liderança). */
    @PostMapping("/admin/quartos/{numero}/desconto")
    public ResponseEntity<?> aplicarDesconto(@PathVariable int numero,
                                             @RequestHeader(value = "X-Auth-Token", required = false) String token,
                                             @RequestBody(required = false) DescontoReq req) {
        Usuario u = exigirLideranca(token);
        int desconto = req == null || req.descontoPercentual() == null ? 0 : req.descontoPercentual();
        return ResponseEntity.ok(quartoAdminView(hotel.aplicarDesconto(u.cargo(), u.usuario(), numero, desconto)));
    }

    @DeleteMapping("/admin/quartos/{numero}")
    public ResponseEntity<?> removerQuarto(@RequestHeader(value = "X-Auth-Token", required = false) String token,
                                           @PathVariable int numero) {
        Usuario u = exigirEquipe(token);
        hotel.removerQuarto(u.cargo(), u.usuario(), numero);
        return ResponseEntity.ok(Map.of("status", "ok"));
    }

    /**
     * Webhook do Mercado Pago: FAIL-CLOSED. Sem segredo configurado
     * (MP_WEBHOOK_SECRET / mercadopago.webhook-secret) recusa tudo.
     * Com segredo, valida a assinatura HMAC (x-signature + x-request-id
     * + data.id), consulta a cobrança na API do provedor e só confirma
     * se estiver aprovada, com a referência e o valor certos.
     */
    @PostMapping("/webhooks/mercadopago")
    public ResponseEntity<Map<String, String>> webhookMercadoPago(
            @RequestHeader(value = "x-signature", required = false) String assinatura,
            @RequestHeader(value = "x-request-id", required = false) String requestId,
            @RequestParam(value = "data.id", required = false) String dataIdParam,
            @RequestBody(required = false) Map<String, Object> corpo) {
        String segredo = env.getProperty("mercadopago.webhook-secret");
        if (segredo == null || segredo.isBlank()) segredo = env.getProperty("MP_WEBHOOK_SECRET");
        if (segredo == null || segredo.isBlank()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("status", "webhook não configurado"));
        }
        String dataId = dataIdParam;
        if ((dataId == null || dataId.isBlank()) && corpo != null
                && corpo.get("data") instanceof Map<?, ?> dados && dados.get("id") != null) {
            dataId = String.valueOf(dados.get("id"));
        }
        if (dataId == null || dataId.isBlank()
                || !com.imperialpalace.payment.MercadoPagoPaymentProvider
                        .assinaturaValida(segredo, assinatura, requestId, dataId)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("status", "assinatura inválida"));
        }
        // Nunca confia no corpo: consulta a cobrança na API.
        var externo = pagamento.consultarPagamento(dataId);
        if (("RECEIVED".equals(externo.status()) || "CONFIRMED".equals(externo.status()))
                && externo.externalReference() != null) {
            hotel.confirmarPagamentoExterno(externo.externalReference(), dataId,
                    externo.valor(), "Mercado Pago (webhook)");
        }
        return ResponseEntity.ok(Map.of("status", "ok"));
    }

    // ---- visões ------------------------------------------------------------

    /**
     * Visão da consulta pública (código + e-mail, sem login): mascarada —
     * sem documento, chave, PIX, e-mail nem id externo.
     */
    private Map<String, Object> reservaViewConsulta(Reserva r) {
        Map<String, Object> view = reservaView(r);
        view.put("contaEmail", "");
        view.put("hospedeNome", mascararNome(r.getHospedeNome()));
        view.put("documento", HotelService.mascararDocumento(r.getDocumento()));
        view.put("chaveDigital", "");
        view.put("chaveLiberada", false);
        view.put("pixCopiaCola", "");
        view.put("pixQrCodeImagem", "");
        view.put("pixDiferencaCopiaCola", "");
        view.put("pixDiferencaQrCodeImagem", "");
        view.put("pagamentoExternoId", "");
        view.put("pagoCom", "");
        view.put("consumos", List.of());
        return view;
    }

    private static String mascararNome(String nome) {
        if (nome == null || nome.isBlank()) return "";
        String[] partes = nome.trim().split("\\s+");
        if (partes.length == 1) return partes[0];
        return partes[0] + " " + partes[partes.length - 1].charAt(0) + ".";
    }

    /**
     * Visão para equipe fora da Recepção/Direção: sem documento, chave,
     * PIX nem valores — só o operacional (quarto, datas, status).
     */
    private Map<String, Object> reservaViewEquipe(Reserva r, Usuario u) {
        // Valores completos só para o dono, a Recepção que atende, a
        // Direção máxima e o Financeiro (§65) — liderança de outro
        // setor abre a reserva sem nenhum valor.
        if (u.isCliente() || AuthService.podeVerValores(u.cargo(), u.setor())) {
            return reservaView(r);
        }
        Map<String, Object> view = reservaView(r);
        view.put("contaEmail", "");
        view.put("documento", HotelService.mascararDocumento(r.getDocumento()));
        view.put("chaveDigital", "");
        view.put("pixCopiaCola", "");
        view.put("pixQrCodeImagem", "");
        view.put("pixDiferencaCopiaCola", "");
        view.put("pixDiferencaQrCodeImagem", "");
        view.put("pagamentoExternoId", "");
        view.put("pagoCom", "");
        view.put("valorPago", null);
        view.put("totalGeral", null);
        view.put("totalAPagar", null);
        view.put("saldoRestante", null);
        view.put("consumos", List.of());
        // §65: nenhum valor vaza pelos campos vizinhos (diária, preços
        // por noite, descontos, multa, reembolso...).
        for (String campo : List.of("diaria", "totalDiarias", "descontoCupom",
                "totalAdicionais", "diferencaPendente", "creditoAlteracao",
                "descontoPlano", "descontoPontos", "subtotalDiarias", "taxaServico",
                "totalConsumos", "multaCancelamento", "reembolsoRegistrado",
                "reembolsoPendente")) {
            view.put(campo, null);
        }
        view.put("precosNoite", List.of());
        view.put("cupomCodigo", "");
        return view;
    }

    /** Visão completa da reserva (dono ou Recepção/Direção). */
    private Map<String, Object> reservaView(Reserva r) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("id", r.getId());
        view.put("hospedeId", r.getHospedeId());
        view.put("contaEmail", r.getContaEmail() == null ? "" : r.getContaEmail());
        view.put("quartoNumero", r.getQuartoNumero());
        view.put("hospedeNome", r.getHospedeNome());
        view.put("checkin", r.getCheckin().toString());
        view.put("checkout", r.getCheckout().toString());
        view.put("diarias", r.diarias());
        view.put("diaria", r.getDiaria());
        view.put("totalDiarias", r.totalDiarias());
        view.put("precosNoite", r.precosNoiteView());
        view.put("descontoCupom", r.getDescontoCupom());
        view.put("cupomCodigo", r.getCupomCodigo() == null ? "" : r.getCupomCodigo());
        view.put("hospedes", r.getHospedes());
        view.put("adicionais", r.adicionais());
        view.put("totalAdicionais", r.totalAdicionais());
        view.put("diferencaPendente", r.getDiferencaPendente() == null ? BigDecimal.ZERO : r.getDiferencaPendente());
        view.put("creditoAlteracao", r.getCreditoAlteracao() == null ? BigDecimal.ZERO : r.getCreditoAlteracao());
        view.put("pixDiferencaCopiaCola", r.getPixDiferencaCopiaCola() == null ? "" : r.getPixDiferencaCopiaCola());
        view.put("pixDiferencaQrCodeImagem", r.getPixDiferencaQrCodeImagem() == null ? "" : r.getPixDiferencaQrCodeImagem());
        view.put("pixDiferencaExpiraEm", r.getPixDiferencaExpiraEm() == null ? "" : r.getPixDiferencaExpiraEm().toString());
        view.put("pixQrCodeImagem", r.getPixQrCodeImagem() == null ? "" : r.getPixQrCodeImagem());
        view.put("pagamentoExternoId", r.getPagamentoExternoId() == null ? "" : r.getPagamentoExternoId());
        view.put("plano", r.getPlano());
        view.put("descontoPlano", r.getDescontoPlano());
        view.put("descontoPontos", r.getDescontoPontos());
        view.put("pontosUsados", r.getPontosUsados());
        view.put("subtotalDiarias", r.subtotalDiarias());
        view.put("taxaServico", r.taxaServico());
        view.put("totalAPagar", r.totalAPagar());
        view.put("valorPago", r.getValorPago());
        view.put("saldoRestante", r.saldoRestante());
        view.put("totalConsumos", r.totalConsumos());
        view.put("totalGeral", r.totalGeral());
        view.put("status", r.getStatus().name());
        view.put("multaCancelamento", r.getMultaCancelamento());
        view.put("reembolsoRegistrado", r.getReembolsoRegistrado());
        view.put("canceladoEm", r.getCanceladoEm() == null ? "" : r.getCanceladoEm().toString());
        view.put("noShowEm", r.getNoShowEm() == null ? "" : r.getNoShowEm().toString());
        view.put("noShowPor", r.getNoShowPor() == null ? "" : r.getNoShowPor());
        view.put("travaExpiraEm", r.getTravaExpiraEm() == null ? "" : r.getTravaExpiraEm().toString());
        view.put("pixExpiraEm", r.getPixExpiraEm() == null ? "" : r.getPixExpiraEm().toString());
        view.put("pixCopiaCola", r.getPixCopiaCola() == null ? "" : r.getPixCopiaCola());
        boolean terminal = r.getStatus() == Reserva.Status.CANCELADA
                || r.getStatus() == Reserva.Status.CONCLUIDA
                || r.getStatus() == Reserva.Status.NO_SHOW;
        view.put("chaveDigital", terminal || r.getChaveDigital() == null ? "" : r.getChaveDigital());
        view.put("chaveLiberada", !terminal && r.isChaveLiberada());
        view.put("chaveExpiraEm", r.getChaveExpiraEm() == null ? "" : r.getChaveExpiraEm().toString());
        view.put("reembolsoPendente", r.getReembolsoPendente());
        view.put("chaveLiberadaEm", r.getChaveLiberadaEm() == null ? "" : r.getChaveLiberadaEm().toString());
        view.put("pagoCom", r.getPagoCom() == null ? "" : r.getPagoCom());
        view.put("motivoBloqueio", r.getMotivoBloqueio() == null ? "" : r.getMotivoBloqueio());
        view.put("checkinFeito", r.isCheckinFeito());
        view.put("checkinRecepcaoFeito", r.isCheckinRecepcaoFeito());
        view.put("documento", r.getDocumento() == null ? "" : r.getDocumento());
        view.put("documentoTipo", r.getDocumentoTipo() == null ? "" : r.getDocumentoTipo());
        view.put("checkoutFeito", r.isCheckoutFeito());
        view.put("reciboNumero", r.getReciboNumero() == null ? "" : r.getReciboNumero());
        view.put("lateCheckout", r.isLateCheckout());
        view.put("avaliacaoNota", r.getAvaliacaoNota() == null ? 0 : r.getAvaliacaoNota());
        view.put("pontosCreditadosBase", r.getPontosCreditadosBase());
        view.put("pontosCreditadosConsumo", r.getPontosCreditadosConsumo());
        view.put("consumos", r.getConsumos());
        return view;
    }

    /** Extrato ao vivo: linhas com preço unitário, quantidade e total da linha. */
    private Map<String, Object> extratoView(Reserva r) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("reservaId", r.getId());
        view.put("hospede", r.getHospedeNome());
        view.put("quarto", r.getQuartoNumero());
        view.put("totalDiarias", r.totalDiarias());
        view.put("precosNoite", r.precosNoiteView());
        view.put("descontoCupom", r.getDescontoCupom());
        view.put("cupomCodigo", r.getCupomCodigo() == null ? "" : r.getCupomCodigo());
        view.put("hospedes", r.getHospedes());
        view.put("adicionais", r.adicionais());
        view.put("totalAdicionais", r.totalAdicionais());
        view.put("diferencaPendente", r.getDiferencaPendente() == null ? BigDecimal.ZERO : r.getDiferencaPendente());
        view.put("creditoAlteracao", r.getCreditoAlteracao() == null ? BigDecimal.ZERO : r.getCreditoAlteracao());
        view.put("descontoPlano", r.getDescontoPlano());
        view.put("descontoPontos", r.getDescontoPontos());
        view.put("taxaServico", r.taxaServico());
        view.put("totalAPagar", r.totalAPagar());
        view.put("valorPago", r.getValorPago());
        view.put("saldoRestante", r.saldoRestante());
        view.put("consumos", r.getConsumos().stream().map(c -> {
            Map<String, Object> linha = new LinkedHashMap<>();
            linha.put("descricao", c.getDescricao());
            linha.put("precoUnitario", c.getPrecoUnitario());
            linha.put("quantidade", c.getQuantidade());
            linha.put("valor", c.valor());
            linha.put("quando", c.getQuando() == null ? "" : c.getQuando().toString());
            linha.put("setor", c.getSetor() == null ? "" : c.getSetor());
            linha.put("responsavel", c.getResponsavel() == null ? "" : c.getResponsavel());
            return linha;
        }).toList());
        view.put("totalConsumos", r.totalConsumos());
        view.put("totalGeral", r.totalGeral());
        view.put("status", r.getStatus().name());
        boolean terminal = r.getStatus() == Reserva.Status.CANCELADA
                || r.getStatus() == Reserva.Status.CONCLUIDA
                || r.getStatus() == Reserva.Status.NO_SHOW;
        view.put("chaveDigital", terminal || r.getChaveDigital() == null ? "" : r.getChaveDigital());
        view.put("chaveLiberada", !terminal && r.isChaveLiberada());
        return view;
    }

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
