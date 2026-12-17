package com.imperialpalace.auth;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.imperialpalace.model.CartaoSalvo;
import com.imperialpalace.model.Conta;
import com.imperialpalace.model.Reserva;
import com.imperialpalace.repository.CartaoSalvoRepository;
import com.imperialpalace.repository.ContaRepository;
import com.imperialpalace.repository.ConversaChatRepository;
import com.imperialpalace.repository.MensagemChatRepository;
import com.imperialpalace.repository.NotificacaoLeituraRepository;
import com.imperialpalace.repository.NotificacaoRepository;
import com.imperialpalace.repository.ReservaRepository;
import com.imperialpalace.repository.SessaoContaRepository;
import com.imperialpalace.repository.StoryChatRepository;
import com.imperialpalace.service.CpfValidator;
import com.imperialpalace.service.HotelService;
import jakarta.transaction.Transactional;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Login por cargo (34 cargos em 8 setores + Cliente), agora com banco de
 * verdade e senha guardada só como hash BCrypt.
 *
 * - Cada cargo tem seu acesso de demonstração por e-mail
 *   (ex.: gerente.geral@imperialpalace.com), com a senha de demonstração
 *   "imperial123" guardada como hash BCrypt. Digitar só o slug do cargo
 *   (ex.: "gerente.geral") também funciona — o domínio é completado.
 *   A tela de login NUNCA mostra a lista de cargos (não há acesso rápido).
 * - A senha de demonstração é única e compartilhada por cargo: NÃO é login
 *   individual por pessoa. Login real por pessoa exigiria uma conta por
 *   funcionário (ver README).
 * - Cliente cria a própria conta (nome/e-mail/senha mín. 6, com
 *   preferências) e a conta fica salva no banco.
 * - Sessão por token (UUID) PERSISTIDA no banco (§69): sobrevive a
 *   reinício/dormida da hospedagem; no banco fica só o SHA-256 do token.
 * - Cada cargo vê SÓ o seu painel: o filtro de valores financeiros é feito
 *   aqui, no backend — a camareira e o mensageiro nunca recebem valores,
 *   e o cliente nunca recebe o painel da equipe.
 */
@Service
public class AuthService {

    public static final String SENHA_DEMO = "imperial123";
    public static final String DOMINIO = "@imperialpalace.com";
    public static final String EMAIL_HOSPEDE_DEMO = "hospede@teste.com";

    /** Contas demo efêmeras antigas (legado; não são mais criadas). */
    public static final String PREFIXO_DEMO_EFEMERA = "demo-";
    public static final String DOMINIO_DEMO_EFEMERA = "@demo.imperialpalace.local";

    /** Conta demo PERSISTENTE do botão "Entrar como hóspede" (§69). */
    public static final String EMAIL_HOSPEDE_DEMO_PERSISTENTE =
            "hospede.demo@demo.imperialpalace.com";

    /** Login salvo (§70): sessão vale 365 dias e renova com o uso —
     *  fechou o site e voltou, entra direto na conta; só sai no logout
     *  manual ou ao excluir a conta. */
    public static final Duration SESSAO_VALIDADE = Duration.ofDays(365);

    /** Os 13 cargos de liderança — têm painel administrativo completo (6 abas). */
    public static final Set<String> LIDERANCAS = Set.of(
            "Proprietário", "Administrador", "Gerente Geral", "Gerente de Operações", "Gerente de Recepção",
            "Governanta", "Encarregado de Lavanderia", "Gerente de A&B", "Chef de Cozinha",
            "Gerente de Spa", "Gerente Financeiro", "Gerente de Manutenção", "Chefe de Segurança");

    /** Os 5 cargos que podem gerenciar quartos (adicionar/editar/remover). */
    public static final Set<String> GERENCIAR_QUARTOS = Set.of(
            "Proprietário", "Administrador", "Gerente Geral", "Gerente de Operações", "Gerente de Recepção");

    /**
     * Os cargos que veem os números financeiros (receita, lucro e
     * relatórios). Gerente de Spa, Concierge e Governança são liderança
     * e têm painel administrativo — mas NÃO veem o financeiro (a
     * Governança nunca vê valores).
     */
    public static final Set<String> FINANCEIRO = Set.of(
            "Proprietário", "Administrador", "Gerente Geral", "Gerente Financeiro", "Financeiro", "Contador");

    /** Os 4 cargos da Governança — os únicos que marcam a limpeza como concluída. */
    public static final Set<String> LIMPEZA_CARGOS = Set.of(
            "Governanta", "Camareira", "Auxiliar de Limpeza", "Encarregado de Lavanderia");

    public static boolean ehLideranca(String cargo) {
        return cargo != null && LIDERANCAS.contains(cargo);
    }

    public static boolean podeGerenciarQuartos(String cargo) {
        return cargo != null && GERENCIAR_QUARTOS.contains(cargo);
    }

    public static boolean podeVerFinanceiro(String cargo) {
        return cargo != null && FINANCEIRO.contains(cargo);
    }

    public static boolean ehGerenteGeral(String cargo) {
        return "Gerente Geral".equals(cargo);
    }

    /** KPIs consolidados por período e log de auditoria completo: Gerente Geral, Proprietário e Administrador. */
    public static boolean podeVerGerencial(String cargo) {
        return "Gerente Geral".equals(cargo) || "Proprietário".equals(cargo)
                || "Administrador".equals(cargo);
    }

    /** Direção máxima (Proprietário, Administrador, Gerente Geral): pode tudo na operação. */
    public static boolean ehDirecaoMaxima(String cargo) {
        return "Gerente Geral".equals(cargo) || "Proprietário".equals(cargo)
                || "Administrador".equals(cargo);
    }

    /** Lista de usuários (com e-mails de hóspedes): só GG, Proprietário ou
     *  liderança da Direção — Governanta e Gerente de Spa não veem. */
    public static boolean podeVerUsuarios(String cargo, String setor) {
        return podeVerGerencial(cargo) || (ehLideranca(cargo) && "Direção".equals(setor));
    }

    /** Manutenção de quarto: Manutenção executa; Governança e Recepção
     *  abrem/encerram chamado (e a direção). */
    public static boolean podeGerenciarManutencao(String cargo, String setor) {
        if (cargo == null) return false;
        if (ehDirecaoMaxima(cargo)) return true;
        String perfil = perfilEquipe(cargo, setor);
        return "manutencao".equals(perfil) || "governanca".equals(perfil)
                || "recepcao".equals(perfil);
    }

    /** Marcar No-Show: só a Recepção (e a direção). */
    public static boolean podeMarcarNoShow(String cargo, String setor) {
        if (cargo == null) return false;
        if (ehDirecaoMaxima(cargo)) return true;
        return "recepcao".equals(perfilEquipe(cargo, setor));
    }

    /** Lançar consumo no fólio: Recepção, Spa e Concierge (e a direção). */
    public static boolean podeLancarConsumo(String cargo, String setor) {
        if (cargo == null) return false;
        if (ehDirecaoMaxima(cargo)) return true;
        String perfil = perfilEquipe(cargo, setor);
        return "recepcao".equals(perfil) || "spa".equals(perfil) || "concierge".equals(perfil);
    }

    /** Realocação de quarto: só a Recepção (e a direção). */
    public static boolean podeRealocar(String cargo, String setor) {
        if (cargo == null) return false;
        if (ehDirecaoMaxima(cargo)) return true;
        return "recepcao".equals(perfilEquipe(cargo, setor));
    }

    public static boolean podeMarcarLimpeza(String cargo) {
        return cargo != null && LIMPEZA_CARGOS.contains(cargo);
    }

    /**
     * Perfil do painel da equipe a partir do cargo e do setor — quem decide
     * é o backend, nunca um parâmetro da URL que qualquer um pode trocar.
     * Um usuário do Spa não consegue pedir a fila da Recepção.
     */
    public static String perfilEquipe(String cargo, String setor) {
        if ("Camareira".equals(cargo) || "Auxiliar de Limpeza".equals(cargo)) return "camareira";
        if ("Mensageiro".equals(cargo)) return "mensageiro";
        if ("Concierge".equals(cargo)) return "concierge";
        if ("Spa e Massagem".equals(setor)) return "spa";
        if ("Governança".equals(setor)) return "governanca";
        if ("Recepção e Reservas".equals(setor)) return "recepcao";
        if ("Direção".equals(setor)) return "recepcao";
        if ("Restaurante e Cozinha".equals(setor)) return "restaurante";
        if ("Financeiro e Administrativo".equals(setor)) return "financeiro";
        if ("Manutenção".equals(setor)) return "manutencao";
        return "seguranca";
    }

    /** Todas as 30 seções da gestão nova (menu lateral). */
    public static final List<String> TODAS_SECOES_GESTAO = List.of(
            "resumo", "painel", "chegadas", "previsao", "mapa", "reservas", "risco",
            "hospedes", "balcao", "quartos", "atendimento", "agendamentos", "pacotes",
            "estoque", "escala", "governanca", "manutencao", "rh", "financeiro",
            "gerencia", "usuarios", "organograma", "alertas", "proprietario",
            "auditoria", "reservas-avancado", "quartos-governanca", "relatorios",
            "modulos", "configuracoes");

    /**
     * Seções da gestão que cada cargo enxerga (§65): cada um vê só a sua
     * parte — o Proprietário (e Administrador/Gerente Geral) tem a visão
     * geral das 30; o piscineiro só manutenção/escala/organograma/alertas/
     * módulos; a Governança nunca vê valores nem hóspedes/documentos.
     * O menu do frontend usa esta lista (vem na sessão) e os dados por
     * trás continuam filtrados nos endpoints.
     */
    public static List<String> secoesGestao(String cargo, String setor) {
        if (cargo == null) return List.of();
        if (ehDirecaoMaxima(cargo)) return TODAS_SECOES_GESTAO;
        return switch (cargo) {
            case "Gerente de Operações" -> List.of("resumo", "painel", "chegadas", "previsao",
                    "mapa", "reservas", "risco", "hospedes", "quartos", "agendamentos",
                    "estoque", "escala", "governanca", "manutencao", "rh", "organograma",
                    "alertas", "quartos-governanca", "relatorios", "modulos", "configuracoes");
            case "Gerente de Recepção", "Recepcionista" -> List.of("resumo", "chegadas",
                    "mapa", "reservas", "risco", "hospedes", "balcao", "quartos",
                    "atendimento", "agendamentos", "pacotes", "escala", "governanca",
                    "manutencao", "organograma", "alertas", "reservas-avancado",
                    "quartos-governanca", "relatorios", "modulos");
            case "Telefonista" -> List.of("resumo", "chegadas", "reservas", "hospedes",
                    "atendimento", "escala", "organograma", "alertas", "modulos");
            case "Concierge" -> List.of("resumo", "chegadas", "hospedes", "atendimento",
                    "agendamentos", "escala", "organograma", "alertas", "modulos");
            case "Mensageiro" -> List.of("chegadas", "escala", "organograma", "alertas",
                    "modulos");
            case "Governanta" -> List.of("resumo", "mapa", "quartos", "estoque", "escala",
                    "governanca", "manutencao", "organograma", "alertas",
                    "quartos-governanca", "modulos");
            case "Camareira", "Auxiliar de Limpeza", "Encarregado de Lavanderia" -> List.of(
                    "governanca", "quartos-governanca", "escala", "organograma", "alertas",
                    "modulos");
            case "Gerente de A&B" -> List.of("resumo", "atendimento", "agendamentos",
                    "estoque", "escala", "organograma", "alertas", "relatorios", "modulos");
            case "Chef de Cozinha" -> List.of("agendamentos", "estoque", "escala",
                    "organograma", "alertas", "modulos");
            case "Cozinheiro", "Garçom", "Barman" -> List.of("atendimento", "agendamentos",
                    "estoque", "escala", "organograma", "alertas", "modulos");
            case "Gerente de Spa" -> List.of("resumo", "atendimento", "agendamentos",
                    "pacotes", "estoque", "escala", "organograma", "alertas", "relatorios",
                    "modulos");
            case "Massoterapeuta", "Esteticista", "Recepcionista de Spa" -> List.of(
                    "atendimento", "agendamentos", "escala", "organograma", "alertas",
                    "modulos");
            case "Gerente Financeiro" -> List.of("resumo", "painel", "previsao", "mapa",
                    "reservas", "risco", "hospedes", "pacotes", "estoque", "escala",
                    "organograma", "alertas", "financeiro", "gerencia", "relatorios",
                    "modulos", "configuracoes");
            case "Financeiro", "Contador" -> List.of("resumo", "painel", "previsao",
                    "reservas", "risco", "escala", "organograma", "alertas", "financeiro",
                    "relatorios", "modulos", "configuracoes");
            case "Analista de Compras" -> List.of("estoque", "escala", "organograma",
                    "alertas", "relatorios", "modulos");
            case "RH" -> List.of("escala", "rh", "organograma", "alertas", "relatorios",
                    "modulos");
            case "Gerente de Manutenção" -> List.of("resumo", "mapa", "quartos", "estoque",
                    "escala", "governanca", "manutencao", "organograma", "alertas",
                    "quartos-governanca", "relatorios", "modulos");
            case "Técnico de Manutenção" -> List.of("mapa", "quartos", "escala",
                    "manutencao", "organograma", "alertas", "modulos");
            case "Piscineiro / Jardineiro" -> List.of("escala", "manutencao",
                    "organograma", "alertas", "modulos");
            case "Chefe de Segurança" -> List.of("resumo", "mapa", "quartos", "escala",
                    "organograma", "alertas", "auditoria", "relatorios", "modulos");
            case "Vigilante" -> List.of("escala", "organograma", "alertas", "modulos");
            case "Instrutor de Academia", "Recreacionista" -> List.of("agendamentos",
                    "escala", "organograma", "alertas", "modulos");
            default -> List.of("escala", "organograma", "alertas", "modulos");
        };
    }

    /** Quem vê valores do hotel (recebido, ADR, totais de reserva):
     *  direção máxima, financeiro e a recepção que atende o hóspede. */
    public static boolean podeVerValores(String cargo, String setor) {
        if (cargo == null) return false;
        if (podeVerFinanceiro(cargo)) return true;
        return "Gerente de Recepção".equals(cargo) || "Recepcionista".equals(cargo);
    }

    private static final ObjectMapper JSON = new ObjectMapper();

    private final ContaRepository contas;
    private final ReservaRepository reservas;
    private final CartaoSalvoRepository cartoes;
    private final NotificacaoRepository notificacoes;
    private final NotificacaoLeituraRepository notificacaoLeituras;
    private final ConversaChatRepository conversasChat;
    private final MensagemChatRepository mensagensChat;
    private final StoryChatRepository storiesChat;
    private final PasswordEncoder senhas;
    private record SessaoInfo(Usuario usuario, Instant expiraEm) {}

    private final Map<String, SessaoInfo> sessoes = new ConcurrentHashMap<>();

    /** Sessões persistidas (§69); injetado pelo Spring. Null = só memória (teste manual). */
    private SessaoContaRepository sessoesPersistidas;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setSessoesPersistidas(SessaoContaRepository sessoesPersistidas) {
        this.sessoesPersistidas = sessoesPersistidas;
    }

    /** SHA-256 hex do token — é isso que fica no banco, nunca o token. */
    static String hashToken(String token) {
        try {
            byte[] d = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(token.trim().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(d);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
    /** Falhas de login recentes por conta (trava temporária anti força-bruta). */
    private final Map<String, java.util.Deque<Instant>> falhasLogin = new ConcurrentHashMap<>();

    public AuthService(ContaRepository contas, ReservaRepository reservas,
                       CartaoSalvoRepository cartoes, NotificacaoRepository notificacoes,
                       NotificacaoLeituraRepository notificacaoLeituras,
                       ConversaChatRepository conversasChat, MensagemChatRepository mensagensChat,
                       StoryChatRepository storiesChat, PasswordEncoder senhas) {
        this.contas = contas;
        this.reservas = reservas;
        this.cartoes = cartoes;
        this.notificacoes = notificacoes;
        this.notificacaoLeituras = notificacaoLeituras;
        this.conversasChat = conversasChat;
        this.mensagensChat = mensagensChat;
        this.storiesChat = storiesChat;
        this.senhas = senhas;
        // Seed/migração das contas no @PostConstruct, em transação de
        // verdade (atualizar o nome do proprietário num banco antigo fora
        // de transação vira INSERT duplicado e derruba a subida).
    }

    private org.springframework.transaction.PlatformTransactionManager txManager;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setTxManager(org.springframework.transaction.PlatformTransactionManager txManager) {
        this.txManager = txManager;
    }

    private org.springframework.jdbc.core.JdbcTemplate jdbc;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setJdbc(org.springframework.jdbc.core.JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @jakarta.annotation.PostConstruct
    void inicializar() {
        if (txManager != null) {
            new org.springframework.transaction.support.TransactionTemplate(txManager)
                    .executeWithoutResult(status -> {
                        // Banco antigo: version NULL quebra o update pelo
                        // Hibernate — normaliza antes de migrar qualquer linha.
                        com.imperialpalace.web.ReparoBanco.normalizarVersoes(jdbc);
                        semearContasEquipe();
                    });
        } else {
            semearContasEquipe();
        }
    }

    /** Conta pública (sem senha) a partir da entidade. */
    public static Usuario usuarioDe(Conta conta) {
        return new Usuario(conta.getEmail(), conta.getNome(), conta.getCargo(),
                conta.getSetor(), conta.getRespondeA(), conta.getDescricao(),
                conta.getPermissoes());
    }

    /** E-mail normalizado: minúsculas, sem espaços; slug vira e-mail do hotel. */
    public static String normalizarLogin(String usuario) {
        if (usuario == null) return "";
        String limpo = usuario.trim().toLowerCase();
        if (!limpo.isBlank() && !limpo.contains("@")) {
            limpo = limpo + DOMINIO;
        }
        return limpo;
    }

    public Optional<Conta> contaDe(String email) {
        if (email == null) return Optional.empty();
        return contas.findById(email.trim().toLowerCase());
    }

    public Optional<Usuario> buscarConta(String usuario) {
        return contaDe(normalizarLogin(usuario)).map(AuthService::usuarioDe);
    }

    /**
     * Cadastro de cliente: cria a conta na hora e já devolve a sessão logada.
     * Valida nome, e-mail e senha mínima. A senha fica só como hash BCrypt
     * no banco — nunca em texto claro — e a conta sobrevive ao reinício.
     */

    /**
     * Maioridade: a tela de cadastro já exige 18 anos ou mais — o backend
     * confere a mesma regra (a API não pode aceitar o que a tela recusa).
     * Data ausente não bloqueia (o cadastro pode vir sem nascimento).
     */
    public static void validarMaioridade(LocalDate dataNascimento) {
        if (dataNascimento == null) return;
        LocalDate hoje = LocalDate.now(ZoneId.of("America/Sao_Paulo"));
        if (dataNascimento.isAfter(hoje) || dataNascimento.getYear() < 1900) {
            throw new IllegalArgumentException("Data de nascimento inválida.");
        }
        if (Period.between(dataNascimento, hoje).getYears() < 18) {
            throw new IllegalArgumentException(
                    "É preciso ter 18 anos ou mais para criar a conta e reservar.");
        }
    }

    public Sessao cadastroCliente(String nome, String email, String senha) {
        return cadastroCliente(nome, email, senha, null, null);
    }

    public Sessao cadastroCliente(String nome, String email, String senha,
                                  LocalDate dataNascimento, String preferenciasJson) {
        if (nome == null || nome.isBlank() || nome.trim().length() > 120) {
            throw new IllegalArgumentException("Informe o seu nome (até 120 caracteres).");
        }
        String emailNormalizado = email == null ? "" : email.trim().toLowerCase();
        if (emailNormalizado.length() > 254
                || !emailNormalizado.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) {
            throw new IllegalArgumentException("Informe um e-mail válido, ex.: voce@email.com.");
        }
        if (emailNormalizado.endsWith(DOMINIO) || emailNormalizado.endsWith(DOMINIO_DEMO_EFEMERA)
                || emailNormalizado.equals(EMAIL_HOSPEDE_DEMO_PERSISTENTE)) {
            throw new IllegalArgumentException(
                    "Este domínio é reservado à equipe do hotel. Use o seu e-mail pessoal.");
        }
        if (senha == null || senha.length() < 6 || senha.length() > 72) {
            throw new IllegalArgumentException("A senha precisa ter de 6 a 72 caracteres.");
        }
        validarMaioridade(dataNascimento);
        if (preferenciasJson != null && preferenciasJson.length() > 4000) {
            throw new IllegalArgumentException("Preferências muito longas.");
        }
        if (contas.existsById(emailNormalizado)) {
            throw new IllegalStateException("Já existe uma conta com este e-mail. Faça login.");
        }
        Conta cliente = new Conta(emailNormalizado, nome.trim(), senhas.encode(senha),
                "GUEST", "Cliente", "Hóspede", "—",
                "Conta criada pelo cliente: reserva, paga, vê a chave digital e o extrato.",
                List.of("ver_minha_reserva", "ver_chave", "ver_extrato"));
        cliente.setDataNascimento(dataNascimento);
        cliente.setPreferenciasJson(preferenciasJson);
        contas.saveAndFlush(cliente);
        Usuario usuario = usuarioDe(cliente);
        return new Sessao(criarSessao(usuario), usuario);
    }

    /**
     * Login rápido de demonstração de hóspede: UMA conta demo persistente,
     * reutilizada a cada clique (§69). Antes cada clique criava uma conta
     * efêmera nova com senha aleatória: ao sair, não havia como voltar e a
     * reserva paga ficava órfã ("login some, reserva some"). Agora sair e
     * clicar de novo volta para a mesma conta, com as reservas dela.
     * Trade-off: os dados da demo acumulam e são visíveis para quem clicar
     * no botão — dado real vai na conta criada em "Criar conta".
     */
    @Transactional
    public Sessao loginHospedeDemo() {
        limparDemosAntigas();
        Conta demo = contas.findById(EMAIL_HOSPEDE_DEMO_PERSISTENTE).orElseGet(() ->
                contas.saveAndFlush(new Conta(
                        EMAIL_HOSPEDE_DEMO_PERSISTENTE, "Hóspede de demonstração",
                        senhas.encode(UUID.randomUUID().toString()),
                        "GUEST", "Cliente", "Hóspede", "—",
                        "Conta de demonstração do botão Entrar como hóspede.",
                        List.of("ver_minha_reserva", "ver_chave", "ver_extrato"))));
        Usuario usuario = usuarioDe(demo);
        return new Sessao(criarSessao(usuario), usuario);
    }

    /** Conta demo (persistente ou efêmera antiga): restrições de demo valem. */
    public static boolean ehContaDemoEfemera(String email) {
        return email != null && (email.equals(EMAIL_HOSPEDE_DEMO_PERSISTENTE)
                || (email.startsWith(PREFIXO_DEMO_EFEMERA)
                && email.endsWith(DOMINIO_DEMO_EFEMERA)));
    }

    /** Remove contas demo efêmeras com mais de 24h (best-effort). */
    private void limparDemosAntigas() {
        try {
            contas.findByEmailStartingWithAndCriadoEmBefore(
                            PREFIXO_DEMO_EFEMERA, Instant.now().minus(Duration.ofHours(24)))
                    .stream().filter(c -> ehContaDemoEfemera(c.getEmail()))
                    .forEach(c -> {
                        try {
                            excluirContaInterno(c.getEmail(), true);
                        } catch (RuntimeException ignorado) {
                            // Limpeza é best-effort; nunca bloqueia o login demo.
                        }
                    });
        } catch (RuntimeException ignorado) {
            // idem
        }
    }

    private String criarSessao(Usuario usuario) {
        String token = UUID.randomUUID().toString();
        Instant agora = Instant.now();
        sessoes.put(token, new SessaoInfo(usuario, agora.plus(SESSAO_VALIDADE)));
        if (sessoesPersistidas != null) {
            try {
                sessoesPersistidas.deleteExpiradas(agora);
                sessoesPersistidas.saveAndFlush(new com.imperialpalace.model.SessaoConta(
                        hashToken(token), usuario.usuario(), agora, agora.plus(SESSAO_VALIDADE)));
            } catch (RuntimeException ignorado) {
                // Sessão em memória continua valendo nesta instância.
            }
        }
        return token;
    }

    /** Revoga todas as sessões de uma conta (exceto, opcionalmente, a atual). */
    public void revogarSessoes(String email, String excetoToken) {
        sessoes.entrySet().removeIf(e -> e.getValue().usuario().usuario().equalsIgnoreCase(email)
                && (excetoToken == null || !e.getKey().equals(excetoToken)));
        if (sessoesPersistidas != null) {
            try {
                if (excetoToken == null) {
                    sessoesPersistidas.deleteByContaEmail(email.toLowerCase());
                } else {
                    sessoesPersistidas.deleteByContaEmailExceto(
                            email.toLowerCase(), hashToken(excetoToken));
                }
            } catch (RuntimeException ignorado) { /* memória já revogou */ }
        }
    }

    /**
     * Login. Devolve a sessão (token) ou vazio se usuário/senha errados.
     * Anti força-bruta: 5 falhas em 15 min travam novas tentativas da
     * conta até a janela passar (a resposta continua genérica).
     */
    public Optional<Sessao> login(String usuario, String senha) {
        if (senha == null || usuario == null) {
            return Optional.empty();
        }
        String login = normalizarLogin(usuario);
        Instant agora = Instant.now();
        java.util.Deque<Instant> falhas = falhasLogin.get(login);
        if (falhas != null) {
            synchronized (falhas) {
                falhas.removeIf(t -> t.isBefore(agora.minus(Duration.ofMinutes(15))));
                if (falhas.size() >= 5) return Optional.empty();
            }
        }
        Optional<Conta> conta = contaDe(login)
                .filter(c -> senhas.matches(senha, c.getSenhaHash()));
        if (conta.isEmpty()) {
            java.util.Deque<Instant> fila = falhasLogin.computeIfAbsent(login,
                    k -> new java.util.ArrayDeque<>());
            synchronized (fila) {
                fila.addLast(agora);
            }
            return Optional.empty();
        }
        falhasLogin.remove(login);
        Usuario u = usuarioDe(conta.get());
        return Optional.of(new Sessao(criarSessao(u), u));
    }

    public Optional<Usuario> validarToken(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        String limpo = token.trim();
        Instant agora = Instant.now();
        SessaoInfo info = sessoes.get(limpo);
        if (info != null && !agora.isAfter(info.expiraEm())) {
            return Optional.of(info.usuario());
        }
        if (info != null) sessoes.remove(limpo);
        // §69: depois de reinício/dormida da hospedagem a memória zera,
        // mas a sessão persistida continua — é aqui que o login "volta".
        if (sessoesPersistidas == null) return Optional.empty();
        try {
            var persistida = sessoesPersistidas.findById(hashToken(limpo));
            if (persistida.isEmpty()) return Optional.empty();
            var sessao = persistida.get();
            if (agora.isAfter(sessao.getExpiraEm())) {
                sessoesPersistidas.delete(sessao);
                return Optional.empty();
            }
            Optional<Conta> conta = contaDe(sessao.getContaEmail());
            if (conta.isEmpty()) {
                sessoesPersistidas.delete(sessao);
                return Optional.empty();
            }
            Usuario usuario = usuarioDe(conta.get());
            // Renovação deslizante: faltando menos de 180 dias, estende p/ 365.
            if (sessao.getExpiraEm().isBefore(agora.plus(Duration.ofDays(180)))) {
                sessao.setExpiraEm(agora.plus(SESSAO_VALIDADE));
                sessao.setUltimoUsoEm(agora);
                sessoesPersistidas.save(sessao);
            }
            sessoes.put(limpo, new SessaoInfo(usuario, sessao.getExpiraEm()));
            return Optional.of(usuario);
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    public void logout(String token) {
        if (token != null) {
            sessoes.remove(token.trim());
            if (sessoesPersistidas != null) {
                try {
                    sessoesPersistidas.deleteById(hashToken(token));
                } catch (RuntimeException ignorado) { /* já saiu da memória */ }
            }
        }
    }

    public record Sessao(String token, Usuario usuario) {}

    // ---- configurações da conta (aba Configurações) ----------------------

    /** Chaves de configuração aceitas (acessibilidade + privacidade + idioma). */
    public static final Set<String> CONFIG_CHAVES = Set.of(
            "fonteGrande", "altoContraste", "reduzirAnimacoes", "modoEscuro", "idioma",
            "notifEmail", "notifSms", "notifPush", "marketing");

    /** Configuração padrão: tudo desligado, notificações por e-mail e push ligadas. */
    public static Map<String, Object> configPadrao() {
        Map<String, Object> padrao = new LinkedHashMap<>();
        padrao.put("fonteGrande", false);
        padrao.put("altoContraste", false);
        padrao.put("reduzirAnimacoes", false);
        padrao.put("modoEscuro", false);
        padrao.put("idioma", "");
        padrao.put("notifEmail", true);
        padrao.put("notifSms", false);
        padrao.put("notifPush", true);
        padrao.put("marketing", false);
        return padrao;
    }

    /** Configuração da conta: o JSON guardado por cima dos padrões. */
    public Map<String, Object> configDe(Conta conta) {
        Map<String, Object> config = configPadrao();
        String json = conta.getConfigJson();
        if (json != null && !json.isBlank()) {
            try {
                @SuppressWarnings("unchecked")
                Map<String, Object> guardado = JSON.readValue(json, Map.class);
                guardado.forEach((k, v) -> {
                    if (CONFIG_CHAVES.contains(k)) config.put(k, v);
                });
            } catch (JsonProcessingException e) {
                // JSON corrompido: volta ao padrão, sem quebrar a conta.
            }
        }
        return config;
    }

    /** Salva a configuração (só as chaves conhecidas; valores fora do tipo são ignorados). */
    public Conta salvarConfig(String email, Map<String, Object> nova) {
        Conta conta = contas.findById(email)
                .orElseThrow(() -> new IllegalArgumentException("Conta não encontrada."));
        Map<String, Object> config = configDe(conta);
        if (nova != null) {
            nova.forEach((k, v) -> {
                if (!CONFIG_CHAVES.contains(k)) return;
                if ("idioma".equals(k)) {
                    String idioma = v == null ? "" : String.valueOf(v).trim().toLowerCase();
                    if (idioma.isEmpty() || Set.of("pt", "en", "es", "fr", "de").contains(idioma)) {
                        config.put(k, idioma);
                    }
                    return;
                }
                if (v instanceof Boolean b) config.put(k, b);
            });
        }
        try {
            conta.setConfigJson(JSON.writeValueAsString(config));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Não consegui guardar as configurações.");
        }
        return contas.save(conta);
    }

    /**
     * Atualiza o perfil: nome, telefone, documento e data de nascimento.
     * Valida CPF (dígitos verificadores) ou passaporte (6–20 alfanuméricos)
     * e telefone (10 ou 11 dígitos). A data de nascimento não pode ser futura
     * — o mês de aniversário dá pontos em dobro no Clube Imperial.
     */
    public Conta atualizarPerfil(String email, String nome, String telefone,
                                 String documento, String documentoTipo,
                                 LocalDate dataNascimento, String bio) {
        Conta conta = contas.findById(email)
                .orElseThrow(() -> new IllegalArgumentException("Conta não encontrada."));
        if (nome == null || nome.isBlank() || nome.trim().length() > 120) {
            throw new IllegalArgumentException("Informe o seu nome (até 120 caracteres).");
        }
        if (bio != null && bio.length() > 140) {
            throw new IllegalArgumentException("O campo \"Sobre mim\" tem no máximo 140 caracteres.");
        }
        if (!conta.isEquipe()) validarMaioridade(dataNascimento);
        String tel = telefone == null ? "" : telefone.replaceAll("\\D", "");
        // Aceita o +55 do Brasil na frente: guarda só DDD + número.
        if ((tel.length() == 12 || tel.length() == 13) && tel.startsWith("55")) {
            tel = tel.substring(2);
        }
        if (!tel.isEmpty() && tel.length() != 10 && tel.length() != 11) {
            throw new IllegalArgumentException("Informe um telefone com DDD, com 10 ou 11 dígitos.");
        }
        String doc = documento == null ? "" : documento.trim();
        String tipo = documentoTipo == null ? "" : documentoTipo.trim().toUpperCase();
        if (!doc.isEmpty()) {
            if (!"CPF".equals(tipo) && !"PASSAPORTE".equals(tipo)) {
                throw new IllegalArgumentException("Escolha o tipo do documento: CPF ou passaporte.");
            }
            if (!CpfValidator.documentoValido(doc, tipo)) {
                throw new IllegalArgumentException("CPF".equals(tipo)
                        ? "CPF inválido — confira os 11 dígitos."
                        : "Passaporte inválido — informe de 6 a 20 caracteres alfanuméricos.");
            }
            doc = "CPF".equals(tipo) ? doc.replaceAll("\\D", "") : doc.toUpperCase();
        } else {
            tipo = "";
        }
        if (conta.isEquipe()) {
            // Conta de cargo é compartilhada pela equipe: perfil só muda
            // telefone e bio — nome do cargo, documento e nascimento não.
            conta.setTelefone(tel.isEmpty() ? null : tel);
            conta.setBio(bio == null || bio.isBlank() ? null : bio.trim());
            return contas.save(conta);
        }
        conta.setNome(nome.trim());
        conta.setTelefone(tel.isEmpty() ? null : tel);
        conta.setDocumento(doc.isEmpty() ? null : doc);
        conta.setDocumentoTipo(tipo.isEmpty() ? null : tipo);
        conta.setDataNascimento(dataNascimento);
        conta.setBio(bio == null || bio.isBlank() ? null : bio.trim());
        return contas.save(conta);
    }

    /**
     * Foto de perfil: recebe a data URL (o navegador já redimensiona para
     * ~512px antes de enviar). String vazia remove a foto. Só aceita
     * image/jpeg, image/png ou image/webp, com no máximo 5 MB decodificados.
     */
    /**
     * Valida uma foto em data URL (JPG, PNG ou WebP, até 5 MB decodificados,
     * pelo menos 100 bytes) — a mesma regra da foto de perfil e das fotos
     * do Chat ao vivo. Devolve os bytes decodificados; null/vazia devolve
     * null (sem foto). Erro de regra é IllegalArgumentException (400).
     */
    public static byte[] validarFoto(String foto) {
        return validarFoto(foto, 5 * 1024 * 1024);
    }

    public static byte[] validarFoto(String foto, int maxBytes) {
        if (foto == null || foto.isBlank()) {
            return null;
        }
        String prefixo = null;
        for (String p : new String[]{"data:image/jpeg;base64,", "data:image/png;base64,", "data:image/webp;base64,"}) {
            if (foto.startsWith(p)) { prefixo = p; break; }
        }
        if (prefixo == null) {
            throw new IllegalArgumentException("Escolha uma imagem JPG, PNG ou WebP.");
        }
        byte[] bytes;
        try {
            bytes = java.util.Base64.getDecoder().decode(foto.substring(prefixo.length()));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Imagem inválida — escolha outra foto.");
        }
        if (bytes.length > maxBytes) {
            throw new IllegalArgumentException("A foto tem no máximo "
                    + (maxBytes / (1024 * 1024)) + " MB.");
        }
        if (bytes.length < 100) {
            throw new IllegalArgumentException("Imagem inválida — escolha outra foto.");
        }
        // Magic bytes: o conteúdo precisa ser mesmo do tipo declarado no
        // prefixo (não basta renomear um arquivo qualquer para .jpg).
        boolean jpeg = bytes.length > 3
                && (bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8 && (bytes[2] & 0xFF) == 0xFF;
        boolean png = bytes.length > 8
                && (bytes[0] & 0xFF) == 0x89 && bytes[1] == 'P' && bytes[2] == 'N' && bytes[3] == 'G';
        boolean webp = bytes.length > 12
                && bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
                && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P';
        boolean confere = prefixo.contains("jpeg") ? jpeg : prefixo.contains("png") ? png : webp;
        if (!confere) {
            throw new IllegalArgumentException("Imagem inválida — escolha outra foto.");
        }
        return bytes;
    }

    public Conta salvarFoto(String email, String foto) {
        Conta conta = contas.findById(email)
                .orElseThrow(() -> new IllegalArgumentException("Conta não encontrada."));
        if (foto == null || foto.isBlank()) {
            conta.setFotoUrl(null);
            return contas.save(conta);
        }
        validarFoto(foto);
        conta.setFotoUrl(foto);
        return contas.save(conta);
    }

    /**
     * Troca o e-mail da conta. O e-mail é a chave da conta — por isso a troca
     * cria a conta nova, migra reservas, cartões e notificações, apaga a
     * antiga e atualiza as sessões abertas. O login passa a ser o novo e-mail.
     */
    @Transactional
    public String trocarEmail(String emailAtual, String novoEmail) {
        String atual = emailAtual == null ? "" : emailAtual.trim().toLowerCase();
        String novo = novoEmail == null ? "" : novoEmail.trim().toLowerCase();
        if (novo.length() > 254 || !novo.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) {
            throw new IllegalArgumentException("Informe um e-mail válido, ex.: voce@email.com.");
        }
        if (novo.endsWith(DOMINIO) || novo.endsWith(DOMINIO_DEMO_EFEMERA)) {
            throw new IllegalArgumentException(
                    "Este domínio é reservado à equipe do hotel. Use o seu e-mail pessoal.");
        }
        if (novo.equals(atual)) {
            throw new IllegalArgumentException("O novo e-mail é igual ao atual.");
        }
        if (contas.existsById(novo)) {
            throw new IllegalStateException("Já existe uma conta com este e-mail.");
        }
        Conta antiga = contas.findById(atual)
                .orElseThrow(() -> new IllegalArgumentException("Conta não encontrada."));
        if (antiga.isEquipe()) {
            throw new com.imperialpalace.web.AcessoNegadoException(
                    "Conta de cargo da equipe não troca de e-mail — o login é o do cargo.");
        }
        if (ehContaDemoEfemera(atual)) {
            throw new com.imperialpalace.web.AcessoNegadoException(
                    "Conta de demonstração não troca de e-mail. Crie a sua conta para guardar os dados.");
        }
        Conta nova = new Conta(novo, antiga.getNome(), antiga.getSenhaHash(),
                antiga.getTipo(), antiga.getCargo(), antiga.getSetor(),
                antiga.getRespondeA(), antiga.getDescricao(), antiga.getPermissoes());
        nova.setPlano(antiga.getPlano());
        nova.setPlanoPendente(antiga.getPlanoPendente());
        nova.setPlanoPendenteDesde(antiga.getPlanoPendenteDesde());
        nova.setPontos(antiga.getPontos());
        nova.setPontosVitalicios(antiga.getPontosVitalicios());
        nova.setDataNascimento(antiga.getDataNascimento());
        nova.setTelefone(antiga.getTelefone());
        nova.setDocumento(antiga.getDocumento());
        nova.setDocumentoTipo(antiga.getDocumentoTipo());
        nova.setConfigJson(antiga.getConfigJson());
        nova.setPreferenciasJson(antiga.getPreferenciasJson());
        nova.setFotoUrl(antiga.getFotoUrl());
        nova.setBio(antiga.getBio());
        nova.setAsaasCustomerId(antiga.getAsaasCustomerId());
        nova.setCriadoEm(antiga.getCriadoEm());
        contas.saveAndFlush(nova);
        reservas.findByContaEmailOrderByCriadoEmDesc(atual).forEach(r -> {
            r.setContaEmail(novo);
            reservas.save(r);
        });
        cartoes.findByContaEmailOrderByCriadoEmDesc(atual).forEach(c -> {
            c.setContaEmail(novo);
            cartoes.save(c);
        });
        notificacoes.findByDestinatarioInOrderByCriadoEmDesc(List.of(atual)).forEach(n -> {
            n.setDestinatario(novo);
            notificacoes.save(n);
        });
        // Chat ao vivo e stories acompanham o e-mail novo (nada fica órfão).
        conversasChat.findByHospedeEmail(atual).forEach(c -> {
            c.setHospedeEmail(novo);
            conversasChat.save(c);
        });
        mensagensChat.findByRemetenteEmailOrderByCriadoEmAsc(atual).forEach(m -> {
            m.setRemetenteEmail(novo);
            mensagensChat.save(m);
        });
        storiesChat.findByAutorEmail(atual).forEach(st -> {
            st.setAutorEmail(novo);
            storiesChat.save(st);
        });
        notificacaoLeituras.findByContaEmail(atual).forEach(l -> {
            notificacaoLeituras.delete(l);
            notificacaoLeituras.save(new com.imperialpalace.model.NotificacaoLeitura(
                    novo, l.getNotificacaoId(), l.getLidaEm()));
        });
        contas.delete(antiga);
        Usuario novoUsuario = usuarioDe(nova);
        sessoes.replaceAll((token, info) -> info.usuario().usuario().equals(atual)
                ? new SessaoInfo(novoUsuario, info.expiraEm()) : info);
        if (sessoesPersistidas != null) {
            try { sessoesPersistidas.trocarEmail(atual, novo); }
            catch (RuntimeException ignorado) { /* memória já trocou */ }
        }
        return novo;
    }

    /**
     * Troca a senha: exige a senha atual correta, mínimo de 6 caracteres,
     * confirmação igual e senha nova diferente da atual. O hash é BCrypt,
     * o mesmo da criação de conta. A senha nunca é devolvida em resposta.
     */
    public void trocarSenha(String email, String senhaAtual, String senhaNova, String confirmacao) {
        trocarSenha(email, senhaAtual, senhaNova, confirmacao, null);
    }

    public void trocarSenha(String email, String senhaAtual, String senhaNova, String confirmacao,
                            String tokenAtual) {
        Conta conta = contas.findById(email)
                .orElseThrow(() -> new IllegalArgumentException("Conta não encontrada."));
        if (conta.isEquipe()) {
            throw new com.imperialpalace.web.AcessoNegadoException(
                    "Conta de cargo da equipe não troca a senha por aqui — fale com a direção.");
        }
        if (ehContaDemoEfemera(email)) {
            throw new com.imperialpalace.web.AcessoNegadoException(
                    "Conta de demonstração não troca a senha. Crie a sua conta.");
        }
        if (senhaAtual == null || !senhas.matches(senhaAtual, conta.getSenhaHash())) {
            throw new IllegalArgumentException("A senha atual está incorreta.");
        }
        if (senhaNova == null || senhaNova.length() < 6 || senhaNova.length() > 72) {
            throw new IllegalArgumentException("A senha nova precisa ter de 6 a 72 caracteres.");
        }
        if (!senhaNova.equals(confirmacao)) {
            throw new IllegalArgumentException("A confirmação não bate com a senha nova.");
        }
        if (senhas.matches(senhaNova, conta.getSenhaHash())) {
            throw new IllegalArgumentException("A senha nova precisa ser diferente da atual.");
        }
        conta.setSenhaHash(senhas.encode(senhaNova));
        contas.save(conta);
        // Senha trocada: as outras sessões caem (só a atual continua).
        revogarSessoes(email, tokenAtual);
    }

    /**
     * Exporta os dados da conta (LGPD): perfil, plano e pontos, reservas com
     * consumos, cartões (só bandeira e últimos 4 dígitos) e configurações.
     * Nunca inclui a senha nem o hash dela.
     */
    public Map<String, Object> exportarDados(String email) {
        Conta conta = contas.findById(email)
                .orElseThrow(() -> new IllegalArgumentException("Conta não encontrada."));
        Map<String, Object> dados = new LinkedHashMap<>();
        Map<String, Object> perfil = new LinkedHashMap<>();
        perfil.put("nome", conta.getNome());
        perfil.put("email", conta.getEmail());
        perfil.put("telefone", conta.getTelefone());
        perfil.put("documento", conta.getDocumento());
        perfil.put("documentoTipo", conta.getDocumentoTipo());
        perfil.put("dataNascimento", conta.getDataNascimento() == null ? "" : conta.getDataNascimento().toString());
        perfil.put("bio", conta.getBio() == null ? "" : conta.getBio());
        perfil.put("foto", conta.getFotoUrl() == null ? "" : conta.getFotoUrl());
        perfil.put("cargo", conta.getCargo());
        perfil.put("plano", conta.getPlano());
        perfil.put("pontos", conta.getPontos());
        perfil.put("pontosVitalicios", conta.getPontosVitalicios());
        perfil.put("criadoEm", conta.getCriadoEm() == null ? "" : conta.getCriadoEm().toString());
        dados.put("perfil", perfil);
        dados.put("configuracoes", configDe(conta));
        dados.put("preferencias", conta.getPreferenciasJson() == null ? "" : conta.getPreferenciasJson());
        List<Map<String, Object>> listaReservas = reservas.findByContaEmailOrderByCriadoEmDesc(email).stream().map(r -> {
            Map<String, Object> v = new LinkedHashMap<>();
            v.put("codigo", r.getId());
            v.put("quarto", r.getQuartoNumero());
            v.put("hospede", r.getHospedeNome());
            v.put("checkin", r.getCheckin() == null ? "" : r.getCheckin().toString());
            v.put("checkout", r.getCheckout() == null ? "" : r.getCheckout().toString());
            v.put("status", r.getStatus().name());
            v.put("total", r.totalGeral().toPlainString());
            v.put("valorPago", r.getValorPago() == null ? "0" : r.getValorPago().toPlainString());
            v.put("chaveDigital", r.getChaveDigital() == null ? "" : r.getChaveDigital());
            v.put("consumos", r.getConsumos().stream().map(c -> Map.of(
                    "descricao", c.getDescricao(),
                    "quantidade", c.getQuantidade(),
                    "valor", c.getValor().toPlainString())).toList());
            return v;
        }).toList();
        dados.put("reservas", listaReservas);
        List<Map<String, Object>> listaCartoes = cartoes.findByContaEmailOrderByCriadoEmDesc(email).stream().map(c -> {
            Map<String, Object> v = new LinkedHashMap<>();
            v.put("bandeira", c.getBandeira());
            v.put("ultimos4", c.getUltimos4());
            v.put("nomeTitular", c.getNomeTitular());
            v.put("validade", c.getValidade());
            return v;
        }).toList();
        dados.put("cartoesSalvos", listaCartoes);
        // LGPD completo: chat ao vivo, stories e notificações também são
        // dados da conta e entram na exportação.
        List<Map<String, Object>> listaChat = new ArrayList<>();
        conversasChat.findByHospedeEmail(email).forEach(c -> {
            Map<String, Object> v = new LinkedHashMap<>();
            v.put("canal", c.getCanal());
            v.put("mensagens", mensagensChat.findByConversaIdOrderByCriadoEmAscIdAsc(c.getId())
                    .stream().map(m -> {
                        Map<String, Object> mv = new LinkedHashMap<>();
                        mv.put("remetente", m.getRemetenteTipo());
                        mv.put("texto", m.getTexto() == null ? "" : m.getTexto());
                        mv.put("temFoto", m.getFotoUrl() != null);
                        mv.put("criadoEm", m.getCriadoEm() == null ? "" : m.getCriadoEm().toString());
                        return mv;
                    }).toList());
            listaChat.add(v);
        });
        dados.put("chatAoVivo", listaChat);
        dados.put("stories", storiesChat.findByAutorEmail(email).stream().map(st -> {
            Map<String, Object> v = new LinkedHashMap<>();
            v.put("legenda", st.getLegenda() == null ? "" : st.getLegenda());
            v.put("criadoEm", st.getCriadoEm() == null ? "" : st.getCriadoEm().toString());
            v.put("expiraEm", st.getExpiraEm() == null ? "" : st.getExpiraEm().toString());
            return v;
        }).toList());
        dados.put("notificacoes", notificacoes
                .findByDestinatarioInOrderByCriadoEmDesc(List.of(email)).stream().map(n -> {
                    Map<String, Object> v = new LinkedHashMap<>();
                    v.put("titulo", n.getTitulo());
                    v.put("mensagem", n.getMensagem());
                    v.put("criadoEm", n.getCriadoEm() == null ? "" : n.getCriadoEm().toString());
                    return v;
                }).toList());
        perfil.put("planoPendente", conta.getPlanoPendente());
        return dados;
    }

    /**
     * Exclui a conta e os dados ligados a ela (reservas, cartões,
     * notificações, conversas e stories do Chat ao vivo) e invalida as
     * sessões. Regra: bloqueia se houver reserva ativa — TRAVADA,
     * AGUARDANDO_PIX, PAGA ou CHECKIN_BLOQUEADO — e diz qual é, para o
     * hóspede cancelar antes. Reservas CANCELADA, CONCLUIDA e NO_SHOW são
     * terminais (o No-Show já liberou o quarto e aplicou a multa) e não
     * bloqueiam — são apagadas junto com a conta.
     */
    @Transactional
    public void excluirConta(String email) {
        excluirContaInterno(email, false);
    }

    /** Exclusão pedida pelo próprio hóspede: exige a senha atual. */
    @Transactional
    public void excluirConta(String email, String senhaAtual) {
        Conta conta = contas.findById(email)
                .orElseThrow(() -> new IllegalArgumentException("Conta não encontrada."));
        if (senhaAtual == null || !senhas.matches(senhaAtual, conta.getSenhaHash())) {
            throw new IllegalArgumentException("Informe a senha atual para excluir a conta.");
        }
        excluirContaInterno(email, false);
    }

    /**
     * Exclui a conta: cartões, notificações, chat e stories somem; as
     * reservas terminais NÃO são apagadas (são o histórico financeiro do
     * hotel) — ficam anonimizadas, sem nome, documento, contato nem chave.
     * Conta de cargo da equipe não se exclui por aqui. Reserva ativa
     * bloqueia (exceto na limpeza de conta demo efêmera antiga, que
     * cancela a trava e anonimiza).
     */
    private void excluirContaInterno(String email, boolean limpezaDemo) {
        Conta conta = contas.findById(email)
                .orElseThrow(() -> new IllegalArgumentException("Conta não encontrada."));
        if (conta.isEquipe()) {
            throw new com.imperialpalace.web.AcessoNegadoException(
                    "Conta de cargo da equipe não pode ser excluída por aqui.");
        }
        List<Reserva> todas = reservas.findByContaEmailOrderByCriadoEmDesc(email);
        List<Reserva> ativas = todas.stream()
                .filter(r -> r.getStatus() != Reserva.Status.CANCELADA
                        && r.getStatus() != Reserva.Status.CONCLUIDA
                        && r.getStatus() != Reserva.Status.NO_SHOW)
                .toList();
        if (!ativas.isEmpty() && !limpezaDemo) {
            Reserva r = ativas.get(0);
            throw new IllegalStateException("Você ainda tem uma reserva ativa (quarto "
                    + r.getQuartoNumero() + ", " + r.getCheckin() + " → " + r.getCheckout()
                    + "). Cancele a reserva antes de excluir a conta.");
        }
        cartoes.findByContaEmailOrderByCriadoEmDesc(email).forEach(cartoes::delete);
        notificacoes.findByDestinatarioInOrderByCriadoEmDesc(List.of(email)).forEach(notificacoes::delete);
        conversasChat.findByHospedeEmail(email).forEach(c -> {
            mensagensChat.findByConversaId(c.getId()).forEach(mensagensChat::delete);
            conversasChat.delete(c);
        });
        storiesChat.findByAutorEmail(email).forEach(storiesChat::delete);
        notificacaoLeituras.deleteByContaEmail(email);
        todas.forEach(r -> {
            if (limpezaDemo && r.getStatus() != Reserva.Status.CONCLUIDA
                    && r.getStatus() != Reserva.Status.CANCELADA
                    && r.getStatus() != Reserva.Status.NO_SHOW) {
                r.setStatus(Reserva.Status.CANCELADA);
                r.setMotivoBloqueio("Conta de demonstração expirada.");
            }
            r.setContaEmail(null);
            r.setHospedeNome("Hóspede removido");
            r.setDocumento(null);
            r.setDocumentoTipo(null);
            r.setTelefone(null);
            r.setEndereco(null);
            r.setAcompanhantesJson(null);
            r.setPedidosEspeciais(null);
            r.setChaveDigital(null);
            r.setChaveLiberada(false);
            reservas.save(r);
        });
        contas.delete(conta);
        sessoes.entrySet().removeIf(e -> e.getValue().usuario().usuario().equals(email));
        if (sessoesPersistidas != null) {
            try { sessoesPersistidas.deleteByContaEmail(email.toLowerCase()); }
            catch (RuntimeException ignorado) { /* conta já apagada */ }
        }
    }

    // ---- contas da equipe (demonstração, semeadas no banco) --------------

    private void semearContasEquipe() {
        // ---- Direção ----
        add("proprietario@imperialpalace.com", "Roger Kecler", "Proprietário", "Direção", "—",
                "Proprietário do hotel, define rumo e investimentos.",
                List.of("ver_indicadores", "ver_financeiro", "ver_painel_equipe", "ver_tudo"));
        // Banco antigo: a conta do proprietário nasceu com nome "Proprietário";
        // passa a ser Roger Kecler (só troca o nome padrão, sem mexer em senha).
        contas.findById("proprietario@imperialpalace.com").ifPresent(c -> {
            if ("Proprietário".equals(c.getNome())) {
                c.setNome("Roger Kecler");
                contas.save(c);
            }
        });
        add("administrador@imperialpalace.com", "Administrador", "Administrador", "Direção", "Proprietário",
                "Administra o sistema e a operação do hotel. Responde ao Proprietário.",
                List.of("ver_indicadores", "ver_financeiro", "ver_painel_equipe", "ver_tudo"));
        add("gerente.geral@imperialpalace.com", "Gerente Geral", "Gerente Geral", "Direção", "Proprietário",
                "Comanda o hotel inteiro. Responde ao Proprietário.",
                List.of("ver_indicadores", "ver_financeiro", "ver_painel_equipe", "ver_tudo"));
        add("gerente.operacoes@imperialpalace.com", "Gerente de Operações", "Gerente de Operações", "Direção", "Gerente Geral",
                "Cuida do dia a dia da operação. Responde ao Gerente Geral.",
                List.of("ver_indicadores", "ver_painel_equipe", "ver_operacao"));
        // ---- Recepção e Reservas ----
        add("gerente.recepcao@imperialpalace.com", "Gerente de Recepção", "Gerente de Recepção", "Recepção e Reservas", "Gerente Geral",
                "Lidera a recepção e o atendimento. Responde ao Gerente Geral.",
                List.of("ver_painel_recepcao", "ver_reservas", "ver_financeiro_reservas"));
        add("recepcionista@imperialpalace.com", "Recepcionista", "Recepcionista", "Recepção e Reservas", "Gerente de Recepção",
                "Check-in, check-out e atendimento. Responde ao Gerente de Recepção.",
                List.of("ver_painel_recepcao", "ver_reservas"));
        add("concierge@imperialpalace.com", "Concierge", "Concierge", "Recepção e Reservas", "Gerente de Recepção",
                "Dicas, passeios e pedidos especiais. Responde ao Gerente de Recepção.",
                List.of("ver_painel_recepcao", "ver_pedidos_hospedes"));
        add("mensageiro@imperialpalace.com", "Mensageiro", "Mensageiro", "Recepção e Reservas", "Gerente de Recepção",
                "Malas, chegada e saída do hóspede. Responde ao Gerente de Recepção.",
                List.of("ver_entregas"));
        add("telefonista@imperialpalace.com", "Telefonista", "Telefonista", "Recepção e Reservas", "Gerente de Recepção",
                "Ligações e transferências. Responde ao Gerente de Recepção.",
                List.of("ver_painel_recepcao", "ver_reservas"));
        // ---- Governança ----
        add("governanta@imperialpalace.com", "Governanta", "Governanta", "Governança", "Gerente de Operações",
                "Chefe da limpeza e dos quartos. Responde ao Gerente de Operações.",
                List.of("ver_limpeza", "ver_tarefas_limpeza"));
        add("camareira@imperialpalace.com", "Camareira", "Camareira", "Governança", "Governanta",
                "Limpa e arruma os quartos. Responde à Governanta.",
                List.of("ver_limpeza", "ver_tarefas_limpeza"));
        add("auxiliar.limpeza@imperialpalace.com", "Auxiliar de Limpeza", "Auxiliar de Limpeza", "Governança", "Governanta",
                "Áreas comuns e corredores. Responde à Governanta.",
                List.of("ver_limpeza", "ver_tarefas_limpeza"));
        add("encarregado.lavanderia@imperialpalace.com", "Encarregado de Lavanderia", "Encarregado de Lavanderia", "Governança", "Governanta",
                "Roupa de cama, toalhas e uniformes. Responde à Governanta.",
                List.of("ver_limpeza", "ver_lavanderia"));
        // ---- Restaurante e Cozinha ----
        add("gerente.aeb@imperialpalace.com", "Gerente de A&B", "Gerente de A&B", "Restaurante e Cozinha", "Gerente Geral",
                "Restaurante, bar e café da manhã. Responde ao Gerente Geral.",
                List.of("ver_pedidos", "ver_restaurante"));
        add("chef.cozinha@imperialpalace.com", "Chef de Cozinha", "Chef de Cozinha", "Restaurante e Cozinha", "Gerente de A&B",
                "Cardápio e comando da cozinha. Responde ao Gerente de A&B.",
                List.of("ver_pedidos", "ver_cozinha"));
        add("cozinheiro@imperialpalace.com", "Cozinheiro", "Cozinheiro", "Restaurante e Cozinha", "Chef de Cozinha",
                "Prepara pratos e café da manhã. Responde ao Chef de Cozinha.",
                List.of("ver_pedidos", "ver_cozinha"));
        add("garcom@imperialpalace.com", "Garçom", "Garçom", "Restaurante e Cozinha", "Gerente de A&B",
                "Serve mesas e pedidos no quarto. Responde ao Gerente de A&B.",
                List.of("ver_pedidos", "ver_restaurante"));
        add("barman@imperialpalace.com", "Barman", "Barman", "Restaurante e Cozinha", "Gerente de A&B",
                "Drinks e bar. Responde ao Gerente de A&B.",
                List.of("ver_pedidos", "ver_restaurante"));
        // ---- Spa e Massagem ----
        add("gerente.spa@imperialpalace.com", "Gerente de Spa", "Gerente de Spa", "Spa e Massagem", "Gerente Geral",
                "Agenda, equipe e serviços do spa. Responde ao Gerente Geral.",
                List.of("ver_agenda_spa", "ver_spa"));
        add("massoterapeuta@imperialpalace.com", "Massoterapeuta", "Massoterapeuta", "Spa e Massagem", "Gerente de Spa",
                "Massagens e tratamentos. Responde ao Gerente de Spa.",
                List.of("ver_agenda_spa", "ver_spa"));
        add("esteticista@imperialpalace.com", "Esteticista", "Esteticista", "Spa e Massagem", "Gerente de Spa",
                "Pele, unhas e bem-estar. Responde ao Gerente de Spa.",
                List.of("ver_agenda_spa", "ver_spa"));
        add("recepcionista.spa@imperialpalace.com", "Recepcionista de Spa", "Recepcionista de Spa", "Spa e Massagem", "Gerente de Spa",
                "Agenda e recebe o cliente do spa. Responde ao Gerente de Spa.",
                List.of("ver_agenda_spa", "ver_spa"));
        // ---- Financeiro e Administrativo ----
        add("gerente.financeiro@imperialpalace.com", "Gerente Financeiro", "Gerente Financeiro", "Financeiro e Administrativo", "Gerente Geral",
                "Caixa, contas e relatórios. Responde ao Gerente Geral.",
                List.of("ver_financeiro", "ver_caixa", "ver_indicadores"));
        add("financeiro@imperialpalace.com", "Financeiro", "Financeiro", "Financeiro e Administrativo", "Gerente Financeiro",
                "Caixa, recebimentos e relatórios financeiros. Responde ao Gerente Financeiro.",
                List.of("ver_financeiro", "ver_caixa"));
        add("contador@imperialpalace.com", "Contador", "Contador", "Financeiro e Administrativo", "Gerente Financeiro",
                "Contas, impostos e folha. Responde ao Gerente Financeiro.",
                List.of("ver_financeiro", "ver_caixa"));
        add("analista.compras@imperialpalace.com", "Analista de Compras", "Analista de Compras", "Financeiro e Administrativo", "Gerente Financeiro",
                "Compra tudo que o hotel precisa. Responde ao Gerente Financeiro.",
                List.of("ver_compras", "ver_financeiro"));
        add("rh@imperialpalace.com", "RH", "RH", "Financeiro e Administrativo", "Gerente Geral",
                "Contrata, treina e cuida da equipe. Responde ao Gerente Geral.",
                List.of("ver_folha", "ver_equipe"));
        // ---- Manutenção ----
        add("gerente.manutencao@imperialpalace.com", "Gerente de Manutenção", "Gerente de Manutenção", "Manutenção", "Gerente Geral",
                "Luz, água, ar e elevador. Responde ao Gerente Geral.",
                List.of("ver_chamados", "ver_manutencao"));
        add("tecnico.manutencao@imperialpalace.com", "Técnico de Manutenção", "Técnico de Manutenção", "Manutenção", "Gerente de Manutenção",
                "Conserta o que quebra no quarto. Responde ao Gerente de Manutenção.",
                List.of("ver_chamados", "ver_manutencao"));
        add("piscineiro@imperialpalace.com", "Piscineiro / Jardineiro", "Piscineiro / Jardineiro", "Manutenção", "Gerente de Manutenção",
                "Piscina e áreas verdes. Responde ao Gerente de Manutenção.",
                List.of("ver_chamados", "ver_manutencao"));
        // ---- Segurança e Lazer ----
        add("chefe.seguranca@imperialpalace.com", "Chefe de Segurança", "Chefe de Segurança", "Segurança e Lazer", "Gerente Geral",
                "Segurança, câmeras e rondas. Responde ao Gerente Geral.",
                List.of("ver_rondas", "ver_seguranca"));
        add("vigilante@imperialpalace.com", "Vigilante", "Vigilante", "Segurança e Lazer", "Chefe de Segurança",
                "Ronda e entrada do hotel. Responde ao Chefe de Segurança.",
                List.of("ver_rondas", "ver_seguranca"));
        add("instrutor.academia@imperialpalace.com", "Instrutor de Academia", "Instrutor de Academia", "Segurança e Lazer", "Gerente de Operações",
                "Orienta o treino dos hóspedes. Responde ao Gerente de Operações.",
                List.of("ver_agenda_academia", "ver_lazer"));
        add("recreacionista@imperialpalace.com", "Recreacionista", "Recreacionista", "Segurança e Lazer", "Gerente de Operações",
                "Atividades e animação. Responde ao Gerente de Operações.",
                List.of("ver_atividades", "ver_lazer"));
        // ---- Fim das contas da equipe ----
    }

    private void add(String usuario, String nome, String cargo, String setor,
                     String respondeA, String descricao, List<String> permissoes) {
        if (contas.existsById(usuario)) {
            return;
        }
        Conta conta = new Conta(usuario, nome, senhas.encode(SENHA_DEMO),
                "STAFF", cargo, setor, respondeA, descricao, permissoes);
        if ("Cliente".equals(cargo)) {
            conta.setTipo("GUEST");
        }
        contas.save(conta);
    }

    // ---- painel por cargo ------------------------------------------------

    /**
     * Painel filtrado pelo cargo. O filtro acontece aqui, no backend:
     * nenhum campo financeiro é sequer colocado no mapa de quem não pode ver.
     * Cargos de liderança recebem ainda o painel administrativo (6 abas).
     */
    public Map<String, Object> meuPainel(Usuario usuario, HotelService hotel) {
        Map<String, Object> painel = new LinkedHashMap<>();
        painel.put("usuario", usuario.usuario());
        painel.put("nome", usuario.nome());
        painel.put("cargo", usuario.cargo());
        painel.put("setor", usuario.setor());
        painel.put("respondeA", usuario.respondeA());
        painel.put("descricao", usuario.descricao());
        painel.put("permissoes", usuario.permissoes());
        painel.put("ehLideranca", ehLideranca(usuario.cargo()));
        painel.put("podeGerenciarQuartos", podeGerenciarQuartos(usuario.cargo()));
        painel.put("secoesGestao", secoesGestao(usuario.cargo(), usuario.setor()));

        String cargo = usuario.cargo();
        List<Reserva> reservas = hotel.listarReservas();

        switch (usuario.setor()) {
            case "Hóspede" -> painelCliente(painel);
            case "Direção" -> {
                painel.put("tipo", "direcao");
                painel.put("titulo", "Painel da Direção");
                painel.put("subtitulo", "Indicadores do hotel e situação das reservas.");
                // Gerente de Operações comanda a operação, sem receita:
                // indicadores e reservas sem valores para ele.
                boolean valores = podeVerValores(cargo, usuario.setor());
                Map<String, Object> ind = indicadores(hotel);
                if (!valores) ind.remove("Receita no mês");
                painel.put("indicadores", ind);
                painel.put("reservas", linhasReserva(reservas, valores));
                painel.put("alertas", mensagensAlerta(hotel, null));
            }
            case "Recepção e Reservas" -> {
                if ("Mensageiro".equals(cargo)) {
                    painel.put("tipo", "mensageiro");
                    painel.put("titulo", "Entregas de malas");
                    painel.put("subtitulo", "Só as suas entregas — sem valores financeiros.");
                    painel.put("tarefas", tarefasMensageiro(hotel));
                    painel.put("alertas", mensagensAlerta(hotel, "mensageiro"));
                } else if ("Concierge".equals(cargo)) {
                    painel.put("tipo", "concierge");
                    painel.put("titulo", "Painel do Concierge");
                    painel.put("subtitulo", "Transfers, cafés da manhã no quarto e pedidos especiais.");
                    // Concierge: sem valores financeiros — só o essencial do hóspede.
                    painel.put("reservas", linhasReserva(reservas, false));
                    painel.put("chegadasHoje", hotel.chegadasHoje());
                    painel.put("saidasHoje", hotel.saidasHoje());
                    painel.put("tarefas", tarefasConcierge(hotel));
                    painel.put("alertas", mensagensAlerta(hotel, "concierge"));
                } else {
                    painel.put("tipo", "recepcao");
                    painel.put("titulo", "Painel da Recepção");
                    painel.put("subtitulo", "Verde = pago · Vermelho = devendo / bloqueado.");
                    // Telefonista atende ligações: reservas sem valores.
                    painel.put("reservas", linhasReserva(reservas,
                            podeVerValores(cargo, usuario.setor())));
                    painel.put("chegadasHoje", hotel.chegadasHoje());
                    painel.put("saidasHoje", hotel.saidasHoje());
                    painel.put("tarefas", tarefasRecepcao(reservas));
                    painel.put("alertas", mensagensAlerta(hotel, null));
                }
            }
            case "Governança" -> {
                painel.put("tipo", "governanca");
                painel.put("titulo", "Tarefas de limpeza");
                painel.put("subtitulo", "Só tarefas de limpeza — sem valores financeiros.");
                painel.put("tarefas", tarefasLimpeza(hotel, cargo));
                // Limpezas pendentes de verdade, com quarto e reserva, para o
                // botão "Limpeza concluída" do painel.
                painel.put("limpezasPendentes", hotel.listarLimpezasPendentes());
                painel.put("alertas", mensagensAlerta(hotel, "camareira"));
            }
            case "Restaurante e Cozinha" -> {
                painel.put("tipo", "restaurante");
                painel.put("titulo", "Pedidos da cozinha");
                painel.put("subtitulo", "Pedidos dos quartos e do restaurante.");
                painel.put("tarefas", tarefasPedidos(hotel));
            }
            case "Spa e Massagem" -> {
                painel.put("tipo", "spa");
                painel.put("titulo", "Agenda do spa");
                painel.put("subtitulo", "Atendimentos de hoje.");
                painel.put("tarefas", tarefasSpa(hotel));
            }
            case "Financeiro e Administrativo" -> {
                // RH e Compras ficam no mesmo setor, mas NÃO veem caixa
                // nem receita — só a parte deles (equipe / estoque).
                if ("RH".equals(cargo) || "Analista de Compras".equals(cargo)) {
                    painel.put("tipo", "RH".equals(cargo) ? "rh" : "compras");
                    painel.put("titulo", "RH".equals(cargo) ? "Painel de RH" : "Painel de Compras");
                    painel.put("subtitulo", "RH".equals(cargo)
                            ? "Equipe, escala e treinamento — sem valores financeiros."
                            : "Estoque e reposição — sem o caixa do hotel.");
                    painel.put("tarefas", tarefasFinanceiro(cargo));
                } else {
                    painel.put("tipo", "financeiro");
                    painel.put("titulo", "Painel Financeiro");
                    painel.put("subtitulo", "Caixa, relatórios e folha.");
                    painel.put("indicadores", indicadores(hotel));
                    painel.put("caixa", caixa(hotel));
                    painel.put("tarefas", tarefasFinanceiro(cargo));
                }
            }
            case "Manutenção" -> {
                painel.put("tipo", "manutencao");
                painel.put("titulo", "Chamados de manutenção");
                painel.put("subtitulo", "O que precisa de conserto no hotel.");
                painel.put("tarefas", tarefasManutencao(hotel));
            }
            case "Segurança e Lazer" -> {
                painel.put("tipo", "seguranca");
                painel.put("titulo", tituloSeguranca(cargo));
                painel.put("subtitulo", "Rondas, academia e atividades.");
                painel.put("tarefas", tarefasSeguranca(cargo));
            }
            default -> painelCliente(painel);
        }
        // Liderança: painel administrativo completo (6 abas), editável, salvo no banco.
        if (ehLideranca(cargo)) {
            painel.put("admin", painelAdminJson(hotel, cargo));
        }
        return painel;
    }

    private Map<String, Object> painelAdminJson(HotelService hotel, String cargo) {
        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> doc = JSON.readValue(hotel.painelAdmin(cargo), Map.class);
            // Só Proprietário, Gerente Geral e Gerente Financeiro veem os
            // números: os outros cargos de liderança recebem o documento
            // sem receita, lucro e relatórios.
            return podeVerFinanceiro(cargo) ? doc : semFinanceiro(doc);
        } catch (JsonProcessingException e) {
            return Map.of("erro", "Não consegui ler o painel administrativo.");
        }
    }

    /**
     * Tira os números financeiros de um documento de painel (receita,
     * despesas, lucro e o relatório mensal, no topo e nos indicadores).
     * Devolve uma cópia — o documento guardado no banco não muda.
     */
    public static Map<String, Object> semFinanceiro(Map<String, Object> doc) {
        Map<String, Object> copia = new LinkedHashMap<>(doc);
        copia.remove("receita");
        copia.remove("despesas");
        copia.remove("lucro");
        copia.remove("financeiroMensal");
        Object ind = copia.get("indicadores");
        if (ind instanceof Map<?, ?> mapa) {
            Map<String, Object> indCopia = new LinkedHashMap<>();
            mapa.forEach((k, v) -> indCopia.put(String.valueOf(k), v));
            indCopia.remove("Receita");
            indCopia.remove("Despesas");
            indCopia.remove("Lucro");
            // Diária média e RevPAR também são valores do hotel: quem não
            // vê o financeiro não recebe nem os indicadores de exemplo.
            indCopia.remove("Diária média");
            indCopia.remove("RevPAR");
            copia.put("indicadores", indCopia);
        }
        return copia;
    }

    private void painelCliente(Map<String, Object> painel) {
        painel.put("tipo", "cliente");
        painel.put("titulo", "Minha estadia");
        painel.put("subtitulo", "Sua reserva, sua chave digital e seu extrato — só o que é seu.");
        painel.put("mensagem", "Use o código da sua reserva na Área do hóspede para ver a chave digital "
                + "e o extrato ao vivo, lançar um consumo ou ficar mais dias.");
    }

    /** Indicadores REAIS do mês (KPIs das reservas) — nada inventado. */
    private Map<String, Object> indicadores(HotelService hotel) {
        Map<String, Object> kpis = hotel.kpis("mes");
        Map<String, Object> ocupacao = hotel.ocupacao();
        Map<String, Object> ind = new LinkedHashMap<>();
        ind.put("Ocupação hoje", ocupacao.get("taxaOcupacao") + "%");
        ind.put("Ocupação no mês", kpis.get("taxaOcupacao") + "%");
        ind.put("Receita no mês", brl((BigDecimal) kpis.get("receita")));
        ind.put("Reservas ativas", String.valueOf(kpis.get("reservasAtivas")));
        ind.put("Funcionários (cargos)", String.valueOf(contas.countByTipo("STAFF")));
        return ind;
    }

    /** Caixa real: valor efetivamente pago + multas − reembolsos registrados. */
    private Map<String, Object> caixa(HotelService hotel) {
        List<Reserva> todas = hotel.listarReservas();
        BigDecimal recebido = todas.stream()
                .filter(r -> r.getStatus() == Reserva.Status.PAGA
                        || r.getStatus() == Reserva.Status.CONCLUIDA)
                .map(r -> r.getValorPago() == null ? BigDecimal.ZERO : r.getValorPago())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal multas = todas.stream()
                .map(Reserva::getMultaCancelamento).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal reembolsos = todas.stream()
                .map(Reserva::getReembolsoRegistrado).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal pendente = todas.stream()
                .map(Reserva::getReembolsoPendente).reduce(BigDecimal.ZERO, BigDecimal::add);
        Map<String, Object> caixa = new LinkedHashMap<>();
        caixa.put("Recebido (reservas pagas/concluídas)", brl(recebido));
        caixa.put("Multas de cancelamento/no-show", brl(multas));
        caixa.put("Reembolsos registrados", brl(reembolsos));
        caixa.put("Reembolsos pendentes", brl(pendente));
        caixa.put("Saldo (recebido + multas − reembolsos)", brl(recebido.add(multas).subtract(reembolsos)));
        return caixa;
    }

    /** Linhas de reserva; comValores=false omite qualquer valor financeiro. */
    private List<Map<String, Object>> linhasReserva(List<Reserva> reservas, boolean comValores) {
        return reservas.stream().limit(100).map(r -> {
            Map<String, Object> linha = new LinkedHashMap<>();
            linha.put("hospede", r.getHospedeNome());
            // Foto de perfil do hóspede (vazia quando não tem) — aparece ao
            // lado do nome no painel da equipe.
            String foto = "";
            if (r.getContaEmail() != null && !r.getContaEmail().isBlank()) {
                foto = contas.findById(r.getContaEmail())
                        .map(c -> c.getFotoUrl() == null ? "" : c.getFotoUrl())
                        .orElse("");
            }
            linha.put("foto", foto);
            linha.put("quarto", r.getQuartoNumero());
            linha.put("periodo", r.getCheckin() + " → " + r.getCheckout());
            linha.put("status", r.getStatus().name());
            linha.put("pago", r.isPago());
            if (comValores) {
                linha.put("total", brl(r.totalGeral()));
                linha.put("pagoCom", r.getPagoCom() == null ? "" : r.getPagoCom());
            }
            return linha;
        }).toList();
    }

    private List<String> mensagensAlerta(HotelService hotel, String para) {
        return hotel.listarAlertas().stream()
                .filter(a -> para == null || para.equals(a.para()))
                .map(a -> a.mensagem())
                .toList();
    }

    private List<Map<String, String>> tarefasRecepcao(List<Reserva> reservas) {
        List<Map<String, String>> tarefas = new ArrayList<>();
        reservas.stream()
                .filter(r -> r.getStatus() == Reserva.Status.PAGA)
                .forEach(r -> tarefas.add(tarefa("Check-in do quarto " + r.getQuartoNumero(),
                        r.getHospedeNome() + " · " + r.getCheckin(), "Aguardando chegada")));
        reservas.stream()
                .filter(r -> r.getStatus() == Reserva.Status.CHECKIN_BLOQUEADO)
                .forEach(r -> tarefas.add(tarefa("Regularizar pagamento — quarto " + r.getQuartoNumero(),
                        r.getHospedeNome() + " · " + (r.getMotivoBloqueio() == null ? "" : r.getMotivoBloqueio()),
                        "Pendente")));
        if (tarefas.isEmpty()) {
            tarefas.add(tarefa("Nenhum check-in pendente", "Nenhuma reserva paga aguardando chegada.", "OK"));
        }
        return tarefas;
    }

    private List<Map<String, String>> tarefasMensageiro(HotelService hotel) {
        List<Map<String, String>> tarefas = new ArrayList<>();
        hotel.listarAlertas().stream()
                .filter(a -> "mensageiro".equals(a.para()))
                .forEach(a -> tarefas.add(tarefa(a.mensagem(), "Aviso automático do sistema", "Pendente")));
        tarefas.add(tarefa("Receber hóspedes na entrada",
                "Ajudar com as malas na chegada e na saída.", "Rotina"));
        return tarefas;
    }

    private List<Map<String, String>> tarefasLimpeza(HotelService hotel, String cargo) {
        List<Map<String, String>> tarefas = new ArrayList<>();
        // Quartos aguardando limpeza de verdade (check-out concluído e a
        // limpeza ainda não marcada como feita) — não mais toda reserva
        // concluída da história do hotel.
        List<Map<String, Object>> pendentes = hotel.listarLimpezasPendentes();
        pendentes.forEach(l -> {
            // Sem separadores vazios nem ISO cru: só entra o que existe,
            // e a data vai em dd/mm/aaaa hh:mm.
            List<String> partes = new ArrayList<>();
            Object reservaId = l.get("reservaId");
            if (reservaId != null && !String.valueOf(reservaId).isBlank()) {
                partes.add("Check-out da reserva " + reservaId);
            } else {
                partes.add("Check-out concluído");
            }
            Object hospede = l.get("hospede");
            if (hospede != null && !String.valueOf(hospede).isBlank()) partes.add(String.valueOf(hospede));
            Object desde = l.get("desde");
            if (desde != null && !String.valueOf(desde).isBlank()) {
                partes.add("aguardando desde " + formatarDataHora(String.valueOf(desde)));
            }
            tarefas.add(tarefa("Limpar quarto " + l.get("quarto"),
                    String.join(" · ", partes) + ".", "Pendente"));
        });
        if (pendentes.isEmpty()) {
            tarefas.add(tarefa("Nenhum quarto para limpar no momento",
                    "Os alertas de check-out aparecem aqui automaticamente.", "OK"));
        }
        if ("Encarregado de Lavanderia".equals(cargo)) {
            tarefas.add(tarefa("Roupa de cama e toalhas", "Recolher, lavar e repor nos quartos.", "Rotina"));
            tarefas.add(tarefa("Uniformes da equipe", "Lavar e organizar os uniformes.", "Rotina"));
        } else if ("Auxiliar de Limpeza".equals(cargo)) {
            tarefas.add(tarefa("Áreas comuns e corredores", "Limpeza do lobby, corredores e elevadores.", "Rotina"));
            tarefas.add(tarefa("Piscina — área externa", "Limpeza das espreguiçadeiras e do deck.", "Rotina"));
        } else {
            tarefas.add(tarefa("Arrumar quartos ocupados", "Troca de toalhas e arrumação diária.", "Rotina"));
        }
        return tarefas;
    }

    private List<Map<String, String>> tarefasPedidos(HotelService hotel) {
        List<Map<String, String>> tarefas = new ArrayList<>();
        hotel.listarReservas().stream()
                .flatMap(r -> r.getConsumos().stream()
                        .map(c -> Map.entry(r, c)))
                .forEach(e -> tarefas.add(tarefa(e.getValue().descricao(),
                        "Quarto " + e.getKey().getQuartoNumero() + " · " + e.getKey().getHospedeNome(), "Pedido")));
        tarefas.add(tarefa("Café da manhã — buffet", "Servir das 7h às 10h no restaurante.", "Rotina"));
        tarefas.add(tarefa("Jantar — serviço à la carte", "Servir das 19h às 22h.", "Rotina"));
        return tarefas;
    }

    /** Agenda do Spa derivada dos dados reais: adicional de spa pago em
     *  estadia vigente/hoje e consumos de spa lançados no fólio. Sem
     *  atendimento real, estado vazio honesto — nada de agenda inventada. */
    private List<Map<String, String>> tarefasSpa(HotelService hotel) {
        List<Map<String, String>> tarefas = new ArrayList<>();
        // Adicional pago na reserva (história 2) ainda ativa (vigente ou futura).
        hotel.listarReservas().stream()
                .filter(r -> r.isAdicionalSpa() && r.isPago()
                        && r.getStatus() == Reserva.Status.PAGA)
                .forEach(r -> tarefas.add(tarefa("Massagem / sessão de spa (50 min)",
                        "Quarto " + r.getQuartoNumero() + " · " + r.getHospedeNome()
                                + " · " + formatarData(r.getCheckin()) + " → " + formatarData(r.getCheckout())
                                + " · Reserva " + r.getId() + " · R$ 150,00",
                        "Agendado")));
        // Consumos de spa lançados no fólio de hóspedes hospedados.
        hotel.listarReservas().stream()
                .filter(r -> r.getStatus() == Reserva.Status.PAGA)
                .flatMap(r -> r.getConsumos().stream().map(c -> Map.entry(r, c)))
                .filter(e -> e.getValue().descricao().toLowerCase().contains("spa")
                        || "Spa".equals(e.getValue().getSetor()))
                .forEach(e -> tarefas.add(tarefa(e.getValue().descricao(),
                        "Quarto " + e.getKey().getQuartoNumero() + " · " + e.getKey().getHospedeNome()
                                + " · lançado no extrato do hóspede",
                        "Pedido")));
        if (tarefas.isEmpty()) {
            tarefas.add(tarefa("Nenhum atendimento de spa hoje",
                    "Adicionais de spa pagos e consumos de spa do fólio aparecem aqui automaticamente.",
                    "OK"));
        }
        return tarefas;
    }

    private static String formatarData(LocalDate d) {
        return d == null ? "" : d.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"));
    }

    /** ISO (Instant) -> dd/mm/aaaa hh:mm no fuso do hotel; devolve o cru se não abrir. */
    private static String formatarDataHora(String iso) {
        try {
            return java.time.Instant.parse(iso)
                    .atZone(java.time.ZoneId.of("America/Sao_Paulo"))
                    .format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"));
        } catch (RuntimeException e) {
            return iso;
        }
    }

    /** Tarefas do Concierge: transfers e cafés da manhã pagos como adicional. */
    private List<Map<String, String>> tarefasConcierge(HotelService hotel) {
        List<Map<String, String>> tarefas = new ArrayList<>();
        hotel.listarAlertas().stream()
                .filter(a -> "concierge".equals(a.para()))
                .forEach(a -> tarefas.add(tarefa(a.mensagem(), "Adicional pago na reserva", "Pendente")));
        if (tarefas.isEmpty()) {
            tarefas.add(tarefa("Nenhum transfer ou café agendado",
                    "Os adicionais pagos nas reservas aparecem aqui automaticamente.", "OK"));
        }
        return tarefas;
    }

    private List<Map<String, String>> tarefasFinanceiro(String cargo) {
        return switch (cargo) {
            case "RH" -> List.of(
                    tarefa("Equipe do hotel", contas.countByTipo("STAFF") + " cargos cadastrados.", "Rotina"),
                    tarefa("Treinamento da equipe", "Treinar novos recepcionistas.", "Rotina"));
            case "Analista de Compras" -> List.of(
                    tarefa("Repor estoque", "Conferir itens de governança e frigobar.", "Rotina"));
            case "Contador" -> List.of(
                    tarefa("Impostos do mês", "Apurar e classificar as receitas.", "Rotina"));
            default -> List.of(
                    tarefa("Fechar o caixa do dia", "Conferir débitos, recebimentos e fluxo de caixa.", "Rotina"),
                    tarefa("Painel de resultado", "Lucro, despesas e indicadores de receita.", "Rotina"));
        };
    }

    /** Manutenção: só quartos em manutenção de verdade + rotina. */
    private List<Map<String, String>> tarefasManutencao(HotelService hotel) {
        List<Map<String, String>> tarefas = new ArrayList<>();
        hotel.listarManutencoes().forEach(m -> tarefas.add(tarefa(
                "Quarto " + m.get("quarto") + " em manutenção",
                (m.get("motivo") == null || String.valueOf(m.get("motivo")).isBlank()
                        ? "Sem motivo registrado." : String.valueOf(m.get("motivo"))),
                "Pendente")));
        if (tarefas.isEmpty()) {
            tarefas.add(tarefa("Nenhum quarto em manutenção",
                    "Os bloqueios de manutenção aparecem aqui automaticamente.", "OK"));
        }
        tarefas.add(tarefa("Piscina — tratamento da água", "Medir o cloro e limpar o filtro.", "Rotina"));
        tarefas.add(tarefa("Jardim — rega e poda", "Cuidar das áreas verdes do hotel.", "Rotina"));
        return tarefas;
    }

    private String tituloSeguranca(String cargo) {
        return switch (cargo) {
            case "Instrutor de Academia" -> "Agenda da academia";
            case "Recreacionista" -> "Atividades e animação";
            default -> "Rondas e segurança";
        };
    }

    private List<Map<String, String>> tarefasSeguranca(String cargo) {
        return switch (cargo) {
            case "Instrutor de Academia" -> List.of(
                    tarefa("07:00 — Treino funcional", "Orientar os hóspedes na academia.", "Agendado"),
                    tarefa("17:00 — Aula de alongamento", "Turma da tarde.", "Agendado"));
            case "Recreacionista" -> List.of(
                    tarefa("10:00 — Atividades na piscina", "Jogos e animação para os hóspedes.", "Agendado"),
                    tarefa("16:00 — Recreação infantil", "Atividades com as crianças.", "Agendado"));
            default -> List.of(
                    tarefa("Ronda 22h — entrada e estacionamento", "Ronda e câmeras do hotel.", "Agendado"),
                    tarefa("Ronda 02h — corredores e andares", "Verificar portas e áreas comuns.", "Agendado"));
        };
    }

    private Map<String, String> tarefa(String titulo, String detalhe, String status) {
        Map<String, String> t = new LinkedHashMap<>();
        t.put("titulo", titulo);
        t.put("detalhe", detalhe);
        t.put("status", status);
        return t;
    }

    private String brl(BigDecimal valor) {
        return "R$ " + valor.setScale(2, java.math.RoundingMode.HALF_UP)
                .toPlainString().replace(".", ",");
    }
}
