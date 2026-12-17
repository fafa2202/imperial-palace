package com.imperialpalace.model;

import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import com.fasterxml.jackson.annotation.JsonIgnore;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Uma conta do Imperial Palace — equipe (cargo) ou hóspede (cliente).
 *
 * A senha NUNCA fica em texto claro: fica só o hash BCrypt. As 32 contas da
 * equipe usam a mesma senha de demonstração ("imperial123") — é demonstração
 * por cargo, não login individual por pessoa (ver README).
 */
@Entity
@Table(name = "contas")
public class Conta {

    @Id
    private String email;

    @Version
    private Long version;

    private String nome;

    /** Hash BCrypt da senha — nunca a senha em texto claro. */
    private String senhaHash;

    /** STAFF (equipe) ou GUEST (hóspede). */
    private String tipo;

    private String cargo;

    private String setor;

    private String respondeA;

    @Column(length = 2000)
    private String descricao;

    @ElementCollection(fetch = FetchType.EAGER)
    private List<String> permissoes = new ArrayList<>();

    /** Plano ATIVO do hóspede: ESSENCIAL (10%), PLUS (20%), PREMIUM (30%) ou null (sem plano, sem desconto). Conta nova começa sem plano; ativar em Planos grava aqui e o desconto vale nas reservas seguintes (§66). */
    private String plano;

    /** Legado do §58 (plano pago pendente): desde o §66 assinar ativa na hora, então isto fica sempre limpo; mantido só p/ compatibilidade do banco. */
    private String planoPendente;

    private Instant planoPendenteDesde;

    /** Saldo de pontos do Clube Imperial (usável). */
    private long pontos = 0;

    /** Pontos acumulados na vida (define o nível — nunca diminui por uso, só por estorno). */
    private long pontosVitalicios = 0;

    /** Data de nascimento — mês do aniversário dá pontos em dobro. */
    private LocalDate dataNascimento;

    /** Telefone do hóspede (só os dígitos ficam guardados, 10 ou 11). */
    private String telefone;

    /** Documento: CPF (11 dígitos) ou passaporte (6–20 alfanuméricos). */
    private String documento;

    /** CPF ou PASSAPORTE — diz como ler o campo documento. */
    private String documentoTipo;

    /** Configurações da conta (JSON): acessibilidade e privacidade. */
    @Column(length = 4000)
    private String configJson;

    /**
     * Foto de perfil (data URL image/jpeg|png|webp, redimensionada no
     * navegador para ~512px antes do envio). Null = sem foto (avatar de
     * iniciais). Não vai para o GitHub — só fica no banco de cada versão.
     * CLOB: a foto pode ter até 5 MB decodificados (~6,8M caracteres).
     */
    @Lob
    private String fotoUrl;

    /** Bio curta ("Sobre mim"), no máximo 140 caracteres. */
    @Column(length = 140)
    private String bio;

    /** Preferências do hóspede (JSON): massagens, descontos, frigobar, café, alergias. */
    @Column(length = 4000)
    private String preferenciasJson;

    /** Id do cliente no Asaas ("cus_...") — evita criar um cliente novo a cada pagamento. */
    private String asaasCustomerId;

    private Instant criadoEm;

    public Conta() {}

    public Conta(String email, String nome, String senhaHash, String tipo,
                 String cargo, String setor, String respondeA, String descricao,
                 List<String> permissoes) {
        this.email = email;
        this.nome = nome;
        this.senhaHash = senhaHash;
        this.tipo = tipo;
        this.cargo = cargo;
        this.setor = setor;
        this.respondeA = respondeA;
        this.descricao = descricao;
        this.permissoes = new ArrayList<>(permissoes);
        this.criadoEm = Instant.now();
    }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getNome() { return nome; }
    public void setNome(String nome) { this.nome = nome; }
    @JsonIgnore
    public String getSenhaHash() { return senhaHash; }
    public void setSenhaHash(String senhaHash) { this.senhaHash = senhaHash; }
    public String getTipo() { return tipo; }
    public void setTipo(String tipo) { this.tipo = tipo; }
    public String getCargo() { return cargo; }
    public void setCargo(String cargo) { this.cargo = cargo; }
    public String getSetor() { return setor; }
    public void setSetor(String setor) { this.setor = setor; }
    public String getRespondeA() { return respondeA; }
    public void setRespondeA(String respondeA) { this.respondeA = respondeA; }
    public String getDescricao() { return descricao; }
    public void setDescricao(String descricao) { this.descricao = descricao; }
    public List<String> getPermissoes() { return permissoes; }
    public void setPermissoes(List<String> permissoes) { this.permissoes = permissoes; }
    public String getPlano() { return plano; }
    public void setPlano(String plano) { this.plano = plano; }
    public long getPontos() { return pontos; }
    public void setPontos(long pontos) { this.pontos = pontos; }
    public long getPontosVitalicios() { return pontosVitalicios; }
    public void setPontosVitalicios(long pontosVitalicios) { this.pontosVitalicios = pontosVitalicios; }
    public LocalDate getDataNascimento() { return dataNascimento; }
    public void setDataNascimento(LocalDate dataNascimento) { this.dataNascimento = dataNascimento; }
    public String getTelefone() { return telefone; }
    public void setTelefone(String telefone) { this.telefone = telefone; }
    public String getDocumento() { return documento; }
    public void setDocumento(String documento) { this.documento = documento; }
    public String getDocumentoTipo() { return documentoTipo; }
    public void setDocumentoTipo(String documentoTipo) { this.documentoTipo = documentoTipo; }
    public String getConfigJson() { return configJson; }
    public void setConfigJson(String configJson) { this.configJson = configJson; }
    public String getPreferenciasJson() { return preferenciasJson; }
    public void setPreferenciasJson(String preferenciasJson) { this.preferenciasJson = preferenciasJson; }
    @JsonIgnore
    public String getAsaasCustomerId() { return asaasCustomerId; }
    public void setAsaasCustomerId(String asaasCustomerId) { this.asaasCustomerId = asaasCustomerId; }
    public String getFotoUrl() { return fotoUrl; }
    public void setFotoUrl(String fotoUrl) { this.fotoUrl = fotoUrl; }
    public String getBio() { return bio; }
    public void setBio(String bio) { this.bio = bio; }
    public Instant getCriadoEm() { return criadoEm; }
    public void setCriadoEm(Instant criadoEm) { this.criadoEm = criadoEm; }

    @JsonIgnore
    public Long getVersion() { return version; }
    public void setVersion(Long version) { this.version = version; }
    public String getPlanoPendente() { return planoPendente; }
    public void setPlanoPendente(String planoPendente) { this.planoPendente = planoPendente; }
    public Instant getPlanoPendenteDesde() { return planoPendenteDesde; }
    public void setPlanoPendenteDesde(Instant v) { this.planoPendenteDesde = v; }
    public boolean isEquipe() { return "STAFF".equals(tipo); }
}
