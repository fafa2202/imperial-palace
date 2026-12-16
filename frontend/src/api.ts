// Cliente da API REST do Imperial Palace (ver HotelController.java).
// Autenticação por header X-Auth-Token; o token vem do login e fica em
// localStorage sob a mesma chave do frontend antigo ('imperial-sessao').
export interface Sessao {
  token: string;
  usuario: string;
  nome: string;
  cargo: string;
  setor?: string;
  respondeA?: string;
  descricao?: string;
  permissoes?: string[];
  ehLideranca?: boolean;
  podeGerenciarQuartos?: boolean;
  /** Só o Gerente Geral muda diárias e cadastra quartos. */
  podeEditarDiaria?: boolean;
  /** Foto de perfil (data URL) — vazia quando não tem. */
  foto?: string;
  /** Só Proprietário, Gerente Geral e Gerente Financeiro veem o financeiro. */
  podeVerFinanceiro?: boolean;
  plano?: string | null;
  pontos?: number;
  demonstracao?: boolean;
}

export interface Quarto {
  numero: number;
  tipo: string;
  nome: string;
  descricao: string;
  vista: string;
  capacidade: number;
  metragemM2: number;
  diaria: number;
  foto: string;
  /** Desconto manual na diária, em % (0–30). */
  descontoPercentual?: number;
  /** Diária com o desconto aplicado (a que vale no mapa e na reserva). */
  diariaEfetiva?: number;
  /** O quarto está aguardando limpeza (depois do check-out). */
  emLimpeza?: boolean;
  limpezaDesde?: string;
  limpezaReservaId?: string;
  /** O quarto está em manutenção (história 2): fora de venda. */
  emManutencao?: boolean;
  manutencaoMotivo?: string;
}

export interface QuartoMapa extends Quarto {
  ocupado: boolean;
  ocupadoAte: string;
  avisoOcupado: string;
  /** Próxima reserva (ISO, '' se nenhuma) — selo "Reserva chega dd/mm". */
  reservaChega: string;
  /** Check-out dessa reserva (ISO, '' se nenhuma) — fim da janela de conflito. */
  reservaAte: string;
  /** Diária sem desconto, para mostrar "de R$ X por R$ Y". */
  diariaBase?: number;
}

/** Quarto aguardando limpeza, com a reserva que gerou a pendência. */
export interface LimpezaPendente {
  quarto: number;
  tipo: string;
  nome: string;
  desde: string;
  reservaId: string;
  hospede: string;
  checkin: string;
  checkout: string;
}

export interface Consumo {
  descricao: string;
  precoUnitario: number;
  quantidade: number;
  valor: number;
  quando: string;
  /** Setor que lançou (Recepção, Spa ou Concierge) — lote 2, história 1. */
  setor?: string;
  /** Quem lançou (cargo + conta) — lote 2, história 1. */
  responsavel?: string;
}

/** Preço de uma noite da estadia (lote 2, história 3). */
export interface PrecoNoite {
  data: string;
  valor: number;
  fimDeSemana?: boolean;
  temporada?: string | null;
}

/** Adicional da reserva (história 2): preço calculado no servidor. */
export interface Adicional {
  codigo: 'SPA' | 'TRANSFER' | 'CAFE' | string;
  descricao: string;
  precoUnitario: number;
  quantidade: number;
  valor: number;
}

export interface Reserva {
  id: string;
  hospedeId?: string;
  contaEmail?: string;
  quartoNumero: number;
  hospedeNome: string;
  checkin: string;
  checkout: string;
  diarias: number;
  diaria: number;
  totalDiarias: number;
  /** Detalhamento do preço de cada noite (lote 2, história 3). */
  precosNoite?: PrecoNoite[];
  /** Desconto do cupom aplicado (lote 2, história 3). */
  descontoCupom?: number;
  cupomCodigo?: string;
  hospedes: number;
  adicionais: Adicional[];
  totalAdicionais: number;
  diferencaPendente: number;
  creditoAlteracao: number;
  pixDiferencaCopiaCola: string;
  pixDiferencaExpiraEm: string;
  plano?: string | null;
  descontoPlano: number;
  descontoPontos: number;
  pontosUsados: number;
  subtotalDiarias: number;
  taxaServico: number;
  totalAPagar: number;
  valorPago: number;
  saldoRestante: number;
  totalConsumos: number;
  totalGeral: number;
  status: string;
  travaExpiraEm: string;
  /** Multa do cancelamento tardio / No-Show (R$ 0 quando gratuito). */
  multaCancelamento: number;
  /** Valor líquido registrado para reembolso (total pago − multa). */
  reembolsoRegistrado: number;
  canceladoEm: string;
  noShowEm: string;
  noShowPor: string;
  pixExpiraEm: string;
  pixCopiaCola: string;
  /** QR Code do PIX em base64 (PNG, sem prefixo) — Asaas; "" quando ausente. */
  pixQrCodeImagem: string;
  /** QR Code do PIX da diferença (base64, sem prefixo) — Asaas; "" quando ausente. */
  pixDiferencaQrCodeImagem: string;
  /** Id do pagamento no provedor externo (Asaas) — "" quando ausente. */
  pagamentoExternoId: string;
  chaveDigital: string;
  chaveLiberada: boolean;
  chaveLiberadaEm: string;
  pagoCom: string;
  motivoBloqueio: string;
  checkinFeito: boolean;
  documento: string;
  documentoTipo: string;
  checkoutFeito: boolean;
  reciboNumero: string;
  lateCheckout: boolean;
  avaliacaoNota: number;
  pontosCreditadosBase: number;
  pontosCreditadosConsumo: number;
  consumos: Consumo[];
  previaPontos?: number;
  pontosGanhos?: number;
  mensagem?: string;
}

export interface Extrato {
  reservaId: string;
  hospede: string;
  quarto: number;
  totalDiarias: number;
  /** Detalhamento do preço de cada noite (lote 2, história 3). */
  precosNoite?: PrecoNoite[];
  /** Desconto do cupom aplicado (lote 2, história 3). */
  descontoCupom?: number;
  cupomCodigo?: string;
  hospedes: number;
  adicionais: Adicional[];
  totalAdicionais: number;
  diferencaPendente: number;
  creditoAlteracao: number;
  descontoPlano: number;
  descontoPontos: number;
  taxaServico: number;
  totalAPagar: number;
  valorPago: number;
  saldoRestante: number;
  consumos: Consumo[];
  totalConsumos: number;
  totalGeral: number;
  status: string;
  chaveDigital: string;
  chaveLiberada: boolean;
}

export interface Notificacao {
  id: number;
  destinatario: string;
  titulo: string;
  mensagem: string;
  tipo: string;
  lida: boolean;
  criadoEm: string;
}

export interface CartaoSalvo {
  id: number;
  contaEmail: string;
  bandeira: string;
  ultimos4: string;
  nomeTitular: string;
  validade: string;
  criadoEm: string;
}

export interface Clube {
  nome: string;
  nivel: string;
  multiplicador: string;
  pontos: number;
  pontosVitalicios: number;
  pontosParaProximoNivel: number;
  aniversarioEsteMes: boolean;
  dataNascimento: string;
  plano?: string | null;
}

export interface Conta {
  usuario: string;
  nome: string;
  cargo: string;
  plano?: string | null;
  pontos: number;
  pontosVitalicios: number;
  dataNascimento: string;
  telefone: string;
  documento: string;
  documentoTipo: string;
  /** Foto de perfil (data URL) — vazia quando não tem. */
  foto: string;
  /** Bio curta ("Sobre mim"), até 140 caracteres. */
  bio: string;
  preferenciasJson: string;
  config: ConfigConta;
  clube: Clube;
}

/** Configurações da conta (aba Configurações): acessibilidade, idioma e privacidade. */
export interface ConfigConta {
  fonteGrande: boolean;
  altoContraste: boolean;
  reduzirAnimacoes: boolean;
  /** Modo escuro: claro é o padrão; escuro só quando o usuário escolhe. */
  modoEscuro: boolean;
  idioma: string;
  notifEmail: boolean;
  notifSms: boolean;
  notifPush: boolean;
  marketing: boolean;
}

export const CONFIG_PADRAO: ConfigConta = {
  fonteGrande: false, altoContraste: false, reduzirAnimacoes: false, modoEscuro: false, idioma: '',
  notifEmail: true, notifSms: false, notifPush: true, marketing: false,
};

/** Tema do visitante (sem login): fica no navegador, 'claro' é o padrão. */
export const TEMA_KEY = 'imperial-tema';
/** Evento disparado sempre que o tema muda, para o cabeçalho acompanhar
 *  (o checkbox de Configurações muda o tema sem passar pelo App). */
export const TEMA_MUDOU_EVENTO = 'imperial-tema-mudou';

export function lerTemaEscuro(): boolean {
  try {
    return localStorage.getItem(TEMA_KEY) === 'escuro';
  } catch {
    return false;
  }
}

/** Aplica o tema na hora (classe no <html> + guarda no navegador) e
 *  avisa quem estiver ouvindo. Nada de detecção automática do sistema:
 *  só fica escuro quando o usuário escolhe. */
export function aplicarTemaEscuro(escuro: boolean) {
  document.documentElement.classList.toggle('tema-escuro', escuro);
  try {
    localStorage.setItem(TEMA_KEY, escuro ? 'escuro' : 'claro');
  } catch {
    // Navegador sem localStorage: o tema vale só nesta página.
  }
  window.dispatchEvent(new Event(TEMA_MUDOU_EVENTO));
}

/**
 * Aplica a acessibilidade da conta no documento, na hora: fonte grande
 * (aumenta a fonte-base, e o site é em rem), alto contraste, redução de
 * animações e modo escuro. Chamada no login e sempre que a configuração
 * muda. A config da conta vence e sobrescreve o tema do navegador.
 */
export function aplicarAcessibilidade(config: Partial<ConfigConta> | null | undefined) {
  const c = { ...CONFIG_PADRAO, ...(config ?? {}) };
  const html = document.documentElement;
  html.classList.toggle('fonte-grande', !!c.fonteGrande);
  html.classList.toggle('alto-contraste', !!c.altoContraste);
  html.classList.toggle('reduzir-animacoes', !!c.reduzirAnimacoes);
  aplicarTemaEscuro(!!c.modoEscuro);
}

const SESSAO_KEY = 'imperial-sessao';

export function lerSessao(): Sessao | null {
  try {
    const raw = localStorage.getItem(SESSAO_KEY);
    return raw ? (JSON.parse(raw) as Sessao) : null;
  } catch {
    return null;
  }
}

export function guardarSessao(s: Sessao | null) {
  if (s) localStorage.setItem(SESSAO_KEY, JSON.stringify(s));
  else localStorage.removeItem(SESSAO_KEY);
}

export function ehHospede(s: Sessao | null): boolean {
  return !!s && (s.cargo === 'Hóspede' || s.cargo === 'Cliente' || s.cargo === 'CLIENTE');
}

export async function api<T>(path: string, opts: RequestInit = {}, token?: string | null): Promise<T> {
  const headers: Record<string, string> = { 'Content-Type': 'application/json' };
  if (opts.headers) Object.assign(headers, opts.headers as Record<string, string>);
  const t = token ?? lerSessao()?.token;
  if (t) headers['X-Auth-Token'] = t;
  const r = await fetch(path, { ...opts, headers });
  const texto = await r.text();
  let dados: unknown = {};
  try {
    dados = texto ? JSON.parse(texto) : {};
  } catch {
    dados = { erro: texto };
  }
  if (!r.ok) {
    const msg = (dados as { erro?: string }).erro || `Erro ${r.status}`;
    const err = new Error(msg) as Error & { status?: number; dados?: unknown };
    err.status = r.status;
    err.dados = dados;
    throw err;
  }
  return dados as T;
}

// ---- auth ----
// Senha pública de demonstração (mostrada na própria tela de login e em
// docs/ACESSOS.md): a assistente usa para entrar direto como um cargo da
// equipe, sem nunca mostrar a senha nas mensagens do chat.
export const SENHA_DEMO = 'imperial123';
export const loginDemo = (usuario: string) => login(usuario, SENHA_DEMO);

export const login = (usuario: string, senha: string) =>
  api<Sessao>('/api/auth/login', { method: 'POST', body: JSON.stringify({ usuario, senha }) });

/** Um clique para apresentar o site: o servidor só abre a conta demo de hóspede. */
export const loginHospedeDemo = () =>
  api<Sessao>('/api/auth/login-hospede-demo', { method: 'POST' });

export const cadastroCliente = (nome: string, email: string, senha: string, dataNascimento: string | null, preferenciasJson: string) =>
  api<Sessao>('/api/auth/cadastro-cliente', {
    method: 'POST',
    body: JSON.stringify({ nome, email, senha, dataNascimento, preferenciasJson }),
  });

export const logout = (token: string) =>
  api('/api/auth/logout', { method: 'POST', body: JSON.stringify({ token }) }).catch(() => undefined);

// ---- conta / clube / planos ----
export const getConta = () => api<Conta>('/api/conta');
export const getClube = () => api<Clube>('/api/conta/clube');
export const atualizarPerfil = (dados: {
  nome: string; telefone: string; documento: string; documentoTipo: string; dataNascimento: string | null; bio: string;
}) => api<Conta>('/api/conta/perfil', { method: 'POST', body: JSON.stringify(dados) });
export const enviarFoto = (foto: string) =>
  api<Conta>('/api/conta/foto', { method: 'POST', body: JSON.stringify({ foto }) });
export const trocarEmail = (novoEmail: string) =>
  api<{ email: string; mensagem: string }>('/api/conta/email', { method: 'POST', body: JSON.stringify({ novoEmail }) });
export const trocarSenha = (senhaAtual: string, senhaNova: string, confirmacao: string) =>
  api<{ status: string; mensagem: string }>('/api/conta/senha', {
    method: 'POST', body: JSON.stringify({ senhaAtual, senhaNova, confirmacao }),
  });
export const salvarConfig = (config: Partial<ConfigConta>) =>
  api<{ status: string; config: ConfigConta }>('/api/conta/config', { method: 'POST', body: JSON.stringify({ config }) });
export const exportarDados = () => api<Record<string, unknown>>('/api/conta/exportar');
export const excluirConta = () =>
  api<{ status: string; mensagem: string }>('/api/conta', { method: 'DELETE', body: JSON.stringify({ confirmar: true }) });
export const trocarPlano = (plano: string) =>
  api<{ plano: string; desconto: string; mensalidade: number; mensagem: string }>('/api/conta/plano', {
    method: 'POST',
    body: JSON.stringify({ plano }),
  });
export const salvarPreferencias = (preferenciasJson: string, dataNascimento?: string | null) =>
  api('/api/conta/preferencias', {
    method: 'POST',
    body: JSON.stringify({ preferenciasJson, dataNascimento: dataNascimento || null }),
  });

// ---- notificações ----
export const getNotificacoes = () =>
  api<{ notificacoes: Notificacao[]; naoLidas: number }>('/api/notificacoes');
export const marcarNotificacoesLidas = () =>
  api('/api/notificacoes/lidas', { method: 'POST', body: '{}' });

// ---- cartões ----
export const listarCartoes = () => api<CartaoSalvo[]>('/api/cartoes');
export const salvarCartao = (numeroCartao: string, nomeTitular: string, validade: string) =>
  api<CartaoSalvo>('/api/cartoes', { method: 'POST', body: JSON.stringify({ numeroCartao, nomeTitular, validade }) });
export const removerCartao = (id: number) => api(`/api/cartoes/${id}`, { method: 'DELETE' });

// ---- assistente: ocupação, próxima data livre, papéis da equipe ----
export interface Ocupacao {
  totalQuartos: number;
  ocupados: number;
  livres: number;
  taxaOcupacao: number;
  chegadasHoje: number;
  saidasHoje: number;
  reservasAtivas: number;
}
export const getOcupacao = () => api<Ocupacao>('/api/ocupacao');

export interface ProximaLivre {
  quarto: number;
  livreAgora: boolean;
  proximaLivre: string;
  diaria: number;
  ocupadoAte: string;
}
export const proximaLivre = (quartoNumero: number) =>
  api<ProximaLivre>(`/api/quartos/${quartoNumero}/proxima-livre`);

export interface QuartoLivre {
  numero: number;
  tipo: string;
  nome: string;
  vista: string;
  capacidade: number;
  diaria: number;
}
export const quartosLivres = (checkin: string, checkout: string) =>
  api<QuartoLivre[]>(`/api/quartos/livres?checkin=${checkin}&checkout=${checkout}`);

export interface PapelEquipe {
  usuario: string;
  cargo: string;
  setor: string;
}
export const papeisEquipe = () =>
  api<{ total: number; papeis: PapelEquipe[] }>('/api/equipe/papeis');

// ---- quartos / mapa / frigobar / info ----
export const listarQuartos = () => api<Quarto[]>('/api/quartos');
export const mapaQuartos = () => api<QuartoMapa[]>('/api/quartos/mapa');
export const listarFrigobar = () => api<{ item: string; preco: number }[]>('/api/frigobar');
export const getInfo = () =>
  api<{ hotel: string; pagamento: string; demonstracao: boolean; aviso: string; travaMinutos: number; pixMinutos: number }>(
    '/api/info',
  );

// ---- presença: sessões reais com o site aberto (sem login) ----
export interface Presenca {
  online: number;
  porQuarto: Record<string, number>;
}
export const heartbeatPresenca = (sessaoId: string, quarto: number | null) =>
  api<Presenca>('/api/presenca/heartbeat', {
    method: 'POST',
    body: JSON.stringify({ sessaoId, quarto }),
  });
export const getPresenca = () => api<Presenca>('/api/presenca/online');

// ---- reservas ----
/** Disponibilidade de verdade para um período (mesma regra da criação). */
export const consultarDisponibilidade = (quartoNumero: number, checkin: string, checkout: string) =>
  api<{ quarto: number; disponivel: boolean; quartoSugerido: number }>(
    `/api/reservas/disponibilidade?quarto=${quartoNumero}&checkin=${checkin}&checkout=${checkout}`,
  );
export interface AdicionaisReserva {
  hospedes?: number;
  adicionalSpa?: boolean;
  adicionalTransfer?: boolean;
  adicionalCafe?: boolean;
}
export const criarReserva = (quartoNumero: number, hospedeNome: string, checkin: string, checkout: string, plano?: string | null, pontosUsados?: number, documento?: string | null, documentoTipo?: string | null, adicionais?: AdicionaisReserva, cupomCodigo?: string | null) =>
  api<Reserva>('/api/reservas', {
    method: 'POST',
    body: JSON.stringify({ quartoNumero, hospedeNome, checkin, checkout, plano: plano || null, pontosUsados: pontosUsados || 0, documento: documento || null, documentoTipo: documentoTipo || null, hospedes: adicionais?.hospedes ?? 2, adicionalSpa: !!adicionais?.adicionalSpa, adicionalTransfer: !!adicionais?.adicionalTransfer, adicionalCafe: !!adicionais?.adicionalCafe, cupomCodigo: cupomCodigo || null }),
  });
export const buscarReserva = (id: string) => api<Reserva>(`/api/reservas/${id}`);
export const cancelarReserva = (id: string) => api<Reserva>(`/api/reservas/${id}/cancelar`, { method: 'POST', body: '{}' });
/** Prévia da multa do cancelamento (multa + líquido) — antes de confirmar. */
export interface PrevisaoCancelamento {
  gratuita: boolean;
  multa: number;
  valorLiquido: number;
  totalPago: number;
  janelaHoras: number;
  modoMulta: string;
  horasAteCheckin: number;
}
export const previsaoCancelamento = (id: string) =>
  api<PrevisaoCancelamento>(`/api/reservas/${id}/previsao-cancelamento`);
export const previsaoCancelamentoConsulta = (codigo: string, email: string) =>
  api<PrevisaoCancelamento>(`/api/reservas/consultar/previsao-cancelamento?codigo=${encodeURIComponent(codigo)}&email=${encodeURIComponent(email)}`);
/** Marca uma reserva como No-Show (só a Recepção). */
export const marcarNoShow = (id: string) =>
  api<Reserva>(`/api/reservas/${id}/no-show`, { method: 'POST', body: '{}' });
export const minhasReservas = () => api<Reserva[]>('/api/minhas-reservas');

// ---- consulta pública por código + e-mail (história 3a, sem login) ----
export const consultarReserva = (codigo: string, email: string) =>
  api<Reserva>(`/api/reservas/consultar?codigo=${encodeURIComponent(codigo)}&email=${encodeURIComponent(email)}`);
export const cancelarConsulta = (codigo: string, email: string) =>
  api<Reserva>('/api/reservas/consultar/cancelar', { method: 'POST', body: JSON.stringify({ codigo, email }) });
export interface AlteracaoDatas {
  conflito: boolean;
  mensagem: string;
  quartoSugerido: number | null;
  novoTotal: number;
  diferenca: number;
  reserva: Reserva;
}
export const alterarDatas = (id: string, checkin: string, checkout: string, aceitarTrocaPara?: number | null) =>
  api<AlteracaoDatas>(`/api/reservas/${id}/alterar-datas`, {
    method: 'POST',
    body: JSON.stringify({ checkin, checkout, aceitarTrocaPara: aceitarTrocaPara ?? null }),
  });
export const alterarDatasConsulta = (codigo: string, email: string, checkin: string, checkout: string, aceitarTrocaPara?: number | null) =>
  api<AlteracaoDatas>('/api/reservas/consultar/alterar-datas', {
    method: 'POST',
    body: JSON.stringify({ codigo, email, checkin, checkout, aceitarTrocaPara: aceitarTrocaPara ?? null }),
  });
/** Dados do cartão digitado — enviados ao Asaas (opcionais; o demo ignora). */
export interface DadosCartao {
  nomeTitular?: string;
  /** Validade "MM/AA". */
  validade?: string;
  cvv?: string;
}

export const pagarCartao = (id: string, numeroCartao: string | null, parcelas: number, salvar?: boolean, cartaoSalvoId?: number | null, dados?: DadosCartao) =>
  api<Reserva>(`/api/reservas/${id}/pagamento-cartao`, {
    method: 'POST',
    body: JSON.stringify({ numeroCartao, parcelas, salvarCartao: !!salvar, cartaoSalvoId: cartaoSalvoId ?? null, nomeTitular: dados?.nomeTitular ?? null, validade: dados?.validade ?? null, cvv: dados?.cvv ?? null }),
  });
export const gerarPix = (id: string) => api<Reserva>(`/api/reservas/${id}/pagamento-pix`, { method: 'POST', body: '{}' });
export const simularPixPago = (id: string) => api<Reserva>(`/api/reservas/${id}/simular-pix-pago`, { method: 'POST', body: '{}' });
/** Estado do pagamento no provedor real (Asaas): polling do PIX. */
export interface StatusPagamento {
  id: string;
  status: string;
  pago: boolean;
  saldoRestante: number;
  pixExpiraEm: string;
}
export const consultarStatusPagamento = (id: string) =>
  api<StatusPagamento>(`/api/reservas/${id}/status-pagamento`);

// ---- check-in / check-out ----
export interface CheckinReq {
  nomeCompleto: string;
  documento: string;
  documentoTipo: string;
  dataNascimento: string;
  telefone: string;
  endereco: string;
  acompanhantes: string[];
  horaChegadaPrevista: string;
  pedidosEspeciais: string;
  aceitouTermos: boolean;
}
export const checkinOnline = (id: string, req: CheckinReq) =>
  api<Reserva & { pontosGanhos: number; mensagem: string; saldoRestante: number }>(`/api/reservas/${id}/checkin-online`, {
    method: 'POST',
    body: JSON.stringify(req),
  });
export const liberarChave = (id: string) => api<Reserva>(`/api/reservas/${id}/liberar-chave`, { method: 'POST', body: '{}' });
/** Check-in de recepção (só equipe; bloqueado antes do dia da chegada). */
export const checkinRecepcao = (id: string) =>
  api<Reserva>(`/api/reservas/${id}/checkin`, { method: 'POST', body: '{}' });
/** Check-out de recepção (só equipe; o quarto entra em "Aguardando Limpeza"). */
export const checkoutRecepcao = (id: string) =>
  api<Reserva>(`/api/reservas/${id}/checkout`, { method: 'POST', body: '{}' });
/** Quita o saldo restante de uma reserva PAGA (check-in: "pagar o saldo agora"). */
export const quitarSaldo = (id: string, meioPagamento: string, numeroCartao?: string | null, cartaoSalvoId?: number | null, dados?: DadosCartao) =>
  api<Reserva>(`/api/reservas/${id}/quitar-saldo`, {
    method: 'POST',
    body: JSON.stringify({ meioPagamento, numeroCartao: numeroCartao ?? null, cartaoSalvoId: cartaoSalvoId ?? null, nomeTitular: dados?.nomeTitular ?? null, validade: dados?.validade ?? null, cvv: dados?.cvv ?? null }),
  });
export const checkoutDigital = (
  id: string,
  req: { meioPagamento: string; numeroCartao?: string | null; cartaoSalvoId?: number | null; lateCheckout: boolean; avaliacaoNota?: number | null; avaliacaoComentario?: string; nomeTitular?: string | null; validade?: string | null; cvv?: string | null },
) =>
  api<Reserva & { recibo: string; saldoPago: number; pontosComplemento: number; aguardandoPix?: boolean }>(`/api/reservas/${id}/checkout-digital`, {
    method: 'POST',
    body: JSON.stringify(req),
  });

// ---- extrato / pedidos / ficar mais dias ----
export const getExtrato = (id: string) => api<Extrato>(`/api/reservas/${id}/extrato`);
export const pedirNoQuarto = (id: string, item: string, quantidade: number) =>
  api<Reserva>(`/api/reservas/${id}/pedido`, { method: 'POST', body: JSON.stringify({ item, quantidade }) });
export const removerConsumo = (id: string, item: string) =>
  api<Reserva>(`/api/reservas/${id}/consumo-remover`, { method: 'POST', body: JSON.stringify({ item }) });
export const lancarConsumo = (id: string, descricao: string, valor: number, setor?: string | null) =>
  api<Reserva>(`/api/hospede/${id}/consumo`, { method: 'POST', body: JSON.stringify({ descricao, valor, setor: setor || null }) });
export const ficarMaisDias = (id: string, dias: number, aceitarTrocaPara?: number | null) =>
  api<{ conflito: boolean; mensagem: string; quartoSugerido: number | null; reserva: Reserva }>(
    `/api/hospede/${id}/ficar-mais-dias`,
    { method: 'POST', body: JSON.stringify({ dias, aceitarTrocaPara: aceitarTrocaPara ?? null }) },
  );

// ---- precificação por noite e cupons (lote 2, história 3) ----
/** Preço de cada noite de uma estadia (público — a revisão mostra antes de fechar). */
export const precoNoites = (quartoNumero: number, checkin: string, checkout: string) =>
  api<PrecoNoite[]>(`/api/reservas/preco-noites?quarto=${quartoNumero}&checkin=${checkin}&checkout=${checkout}`);
export interface ValidacaoCupom {
  valido: boolean;
  codigo: string;
  tipo: string;
  valor: number;
  desconto: number;
  subtotal: number;
  mensagem: string;
}
export const validarCupom = (codigo: string, quartoNumero: number, checkin: string, checkout: string, plano?: string | null) =>
  api<ValidacaoCupom>(`/api/cupons/validar?codigo=${encodeURIComponent(codigo)}&quarto=${quartoNumero}&checkin=${checkin}&checkout=${checkout}${plano ? `&plano=${encodeURIComponent(plano)}` : ''}`);

// ---- realocação de quarto (lote 2, história 2) ----
export interface RealocacaoOpcao {
  numero: number;
  tipo: string;
  nome: string;
  capacidade: number;
  diaria: number;
  diariaEfetiva: number;
}
export const realocacaoOpcoes = (id: string) =>
  api<RealocacaoOpcao[]>(`/api/reservas/${id}/realocacao-opcoes`);
export const realocarReserva = (id: string, novoQuarto: number, isentarDiferenca?: boolean, motivo?: string | null) =>
  api<Reserva>(`/api/reservas/${id}/realocar`, {
    method: 'POST',
    body: JSON.stringify({ novoQuarto, isentarDiferenca: !!isentarDiferenca, motivo: motivo || null }),
  });

// ---- precificação e cupons (só o Gerente Geral) ----
export interface Temporada {
  id?: number;
  nome: string;
  inicio: string;
  fim: string;
  multiplicador: number;
}
export interface Precificacao {
  fimSemanaAtivo: boolean;
  multiplicadorFimSemana: number;
  temporadas: Temporada[];
}
export const getPrecificacao = () => api<Precificacao>('/api/admin/precificacao');
export const salvarPrecificacao = (fimSemanaAtivo: boolean, multiplicadorFimSemana: number, temporadas: Temporada[]) =>
  api<Precificacao>('/api/admin/precificacao', {
    method: 'PUT',
    body: JSON.stringify({ fimSemanaAtivo, multiplicadorFimSemana, temporadas }),
  });
export interface Cupom {
  id?: number;
  codigo: string;
  tipo: 'PERCENTUAL' | 'FIXO';
  valor: number;
  validadeInicio: string;
  validadeFim: string;
  limiteUsos?: number | null;
  valorMinimo: number;
  ativo: boolean;
  usos?: number;
}
export const listarCupons = () => api<Cupom[]>('/api/admin/cupons');
export const criarCupom = (c: Cupom) =>
  api<Cupom>('/api/admin/cupons', { method: 'POST', body: JSON.stringify(c) });
export const atualizarCupom = (id: number, c: Cupom) =>
  api<Cupom>(`/api/admin/cupons/${id}`, { method: 'PUT', body: JSON.stringify(c) });
export const removerCupom = (id: number) => api(`/api/admin/cupons/${id}`, { method: 'DELETE' });

// ---- equipe / admin ----
/**
 * Preferências do hóspede vistas no painel da equipe — o servidor já
 * filtra as seções por cargo (o filtro vive no backend): alergias para
 * todos os perfis (segurança); bebidas/comidas para Concierge,
 * Restaurante e Recepção; quarto/rotina para Governança, Camareira e
 * Recepção; lazer para Spa, Concierge e Recepção. Campos ausentes =
 * seção não visível para aquele cargo.
 */
export interface PreferenciasEquipe {
  alergias?: string;
  bebidas?: string[];
  semAlcool?: boolean;
  bebidasObs?: string;
  cafeManha?: string[];
  dieta?: string[];
  comidasObs?: string;
  travesseiro?: string;
  temperatura?: string;
  andar?: string;
  cama?: string;
  silencioso?: boolean;
  toalhasExtras?: boolean;
  blackout?: boolean;
  acordar?: string;
  limpezaHora?: string;
  naoPerturbe?: boolean;
  earlyCheckin?: boolean;
  lateCheckout?: boolean;
  lazer?: string[];
  // Etapas 7 e 8 — viagem, ocasião, acessibilidade e contato.
  motivoViagem?: string;
  motivoObs?: string;
  quemViaja?: string[];
  idadesCriancas?: string;
  quemViajaObs?: string;
  ocasiao?: string;
  acessibilidade?: string[];
  contatoPreferido?: string;
}

export interface PainelEquipeLinha {
  reservaId: string;
  hospede: string;
  /** Foto de perfil do hóspede (data URL) — vazia quando não tem. */
  foto?: string;
  quarto: number;
  checkin: string;
  checkout: string;
  status: string;
  pago: boolean;
  /** Check-in já registrado (para o botão de No-Show não aparecer). */
  checkinFeito?: boolean;
  total?: number;
  pagoCom?: string;
  preferencias?: PreferenciasEquipe;
}
/**
 * Painel da equipe: o perfil vem DO CARGO de quem chamou (o backend
 * decide) — não há mais parâmetro "perfil" para trocar. Valores
 * financeiros (total) só vêm para a Recepção e para quem vê o financeiro.
 */
export interface Manutencao {
  quarto: number;
  tipo: string;
  nome: string;
  motivo: string;
  desde: string;
  por: string;
}
export const painelEquipe = () =>
  api<{ perfil: string; reservas: PainelEquipeLinha[]; alertas: { para: string; mensagem: string }[]; legenda: string; limpezasPendentes?: LimpezaPendente[]; manutencoes?: Manutencao[] }>(
    '/api/equipe/painel',
  );
/** "Limpeza concluída" — só a Governança; o quarto volta a "Disponível". */
export const concluirLimpeza = (numero: number) =>
  api<{ quarto: number; emLimpeza: boolean; limpezaMarcadaPor: string; limpezaConcluidaEm: string }>(
    `/api/equipe/limpeza/${numero}/concluir`, { method: 'POST', body: '{}' },
  );
/** Manutenção de quarto (história 2): Governança e Recepção colocam e encerram. */
export const iniciarManutencao = (numero: number, motivo: string) =>
  api<{ quarto: number; emManutencao: boolean; emLimpeza: boolean; manutencaoMotivo: string }>(
    `/api/equipe/manutencao/${numero}/iniciar`, { method: 'POST', body: JSON.stringify({ motivo }) },
  );
export const encerrarManutencao = (numero: number) =>
  api<{ quarto: number; emManutencao: boolean; emLimpeza: boolean }>(
    `/api/equipe/manutencao/${numero}/encerrar`, { method: 'POST', body: '{}' },
  );
export const listarManutencoes = () => api<Manutencao[]>('/api/equipe/manutencoes');

// ---- painel gerencial (história 3): só Gerente Geral e Proprietário ----
export type PeriodoKpi = 'hoje' | '7dias' | 'mes';
export interface Kpis {
  periodo: string;
  inicio: string;
  fim: string;
  taxaOcupacao: number;
  diariasOcupadas: number;
  diariasPossiveis: number;
  reservasAtivas: number;
  reservasCanceladas: number;
  receita: number;
  multas: number;
  reembolsos: number;
}
export const getKpis = (periodo: PeriodoKpi) => api<Kpis>(`/api/admin/kpis?periodo=${periodo}`);
export interface Auditoria {
  id: number;
  quando: string;
  usuario: string;
  cargo: string;
  acao: string;
  entidade: string;
  valorAnterior: string;
  valorNovo: string;
  detalhes: string;
}
export const listarAuditoria = () => api<Auditoria[]>('/api/admin/auditoria');
export interface PoliticaCancelamento {
  janelaGratuitaHoras: number;
  modoMulta: string;
  percentualMulta: number;
}
export const getPoliticaCancelamento = () => api<PoliticaCancelamento>('/api/admin/politica-cancelamento');
export const salvarPoliticaCancelamento = (janelaGratuitaHoras: number, modoMulta: string, percentualMulta: number) =>
  api<PoliticaCancelamento>('/api/admin/politica-cancelamento', {
    method: 'PUT',
    body: JSON.stringify({ janelaGratuitaHoras, modoMulta, percentualMulta }),
  });
export const chegadasHoje = () => api<{ reservaId: string; hospede: string; quarto: number; checkin: string; checkout: string; status: string; checkinFeito: boolean; checkoutFeito: boolean; documento: string; telefone: string; horaChegada: string }[]>('/api/equipe/chegadas-hoje');
export const saidasHoje = () => api<{ reservaId: string; hospede: string; quarto: number; checkin: string; checkout: string; status: string; checkinFeito: boolean; checkoutFeito: boolean; documento: string; telefone: string; horaChegada: string }[]>('/api/equipe/saidas-hoje');
export const meuPainel = () => api<Record<string, unknown>>('/api/meu-painel');
export const painelAdmin = () => api<Record<string, unknown>>('/api/admin/painel');
export interface UsuarioAdmin {
  usuario: string;
  nome: string;
  cargo: string;
  setor: string;
  tipo: 'Hóspede' | 'Equipe';
  plano: string | null;
  pontos: number;
  dataNascimento: string;
}
export const listarUsuarios = () => api<UsuarioAdmin[]>('/api/admin/usuarios');
export const salvarPainelAdmin = (conteudoJson: string) =>
  api('/api/admin/painel', { method: 'PUT', body: JSON.stringify({ conteudoJson }) });
export const criarQuarto = (q: Partial<Quarto>) =>
  api<Quarto>('/api/admin/quartos', { method: 'POST', body: JSON.stringify(q) });
export const atualizarQuarto = (numero: number, q: Partial<Quarto>) =>
  api<Quarto>(`/api/admin/quartos/${numero}`, { method: 'PUT', body: JSON.stringify(q) });
export const removerQuarto = (numero: number) => api(`/api/admin/quartos/${numero}`, { method: 'DELETE' });
/** Desconto manual na diária (Gerente Geral 0–30%, demais lideranças 0–15%). */
export const aplicarDesconto = (numero: number, descontoPercentual: number) =>
  api<Quarto>(`/api/admin/quartos/${numero}/desconto`, {
    method: 'POST',
    body: JSON.stringify({ descontoPercentual }),
  });

/**
 * Texto que o QR Code do comprovante codifica: código da reserva, quarto,
 * hóspede, datas e chave digital — o que a recepção precisa para conferir
 * o check-in ao escanear. Só texto, sem dado de cartão.
 */
export function comprovanteQrTexto(r: Reserva): string {
  return [
    'IMPERIAL PALACE',
    `RESERVA:${r.id}`,
    `QUARTO:${r.quartoNumero}`,
    `HOSPEDE:${r.hospedeNome}`,
    `CHECKIN:${r.checkin}`,
    `CHECKOUT:${r.checkout}`,
    `TOTAL:${r.totalGeral}`,
    `CHAVE:${r.chaveDigital || ''}`,
  ].join('|');
}

// ---- util ----
export const BRL = (v: number | string | null | undefined) =>
  Number(v ?? 0).toLocaleString('pt-BR', { style: 'currency', currency: 'BRL' });

export function hojeMais(dias: number): string {
  // Data LOCAL (não UTC): toISOString() devolvia a data de UTC, então à noite
  // no Brasil (quando UTC já virou o dia) o padrão pulava um dia (04/12 em
  // vez de 03/12). Monta a string com os campos locais.
  const d = new Date();
  d.setDate(d.getDate() + dias);
  const ano = d.getFullYear();
  const mes = String(d.getMonth() + 1).padStart(2, '0');
  const dia = String(d.getDate()).padStart(2, '0');
  return `${ano}-${mes}-${dia}`;
}

export function luhnValido(n: string): boolean {
  const s = n.replace(/\D/g, '');
  let soma = 0;
  let dobrar = false;
  for (let i = s.length - 1; i >= 0; i--) {
    let d = +s[i];
    if (dobrar) {
      d *= 2;
      if (d > 9) d -= 9;
    }
    soma += d;
    dobrar = !dobrar;
  }
  return s.length >= 13 && soma % 10 === 0;
}

/** Validação de CPF (dígitos verificadores). Aceita com ou sem formatação. */
export function cpfValido(cpf: string): boolean {
  const s = cpf.replace(/\D/g, '');
  if (s.length !== 11 || /^(\d)\1+$/.test(s)) return false;
  const dig = (base: string, peso: number) => {
    let soma = 0;
    for (let i = 0; i < base.length; i++) soma += +base[i] * (peso - i);
    const r = (soma * 10) % 11;
    return r === 10 ? 0 : r;
  };
  return dig(s.slice(0, 9), 10) === +s[9] && dig(s.slice(0, 10), 11) === +s[10];
}

// ---- Chat ao vivo (§44) ----
// O hóspede conversa com a equipe (Recepção, Concierge, Spa, Restaurante),
// uma conversa por canal; a equipe responde pela fila do seu canal.
// Polling curto (a tela repete a leitura) — sem WebSocket, como o resto.

export type CanalChat = 'RECEPCAO' | 'CONCIERGE' | 'SPA' | 'RESTAURANTE';

export interface ConversaChatResumo {
  conversaId: string | null;
  canal: CanalChat;
  hospedeEmail?: string;
  hospedeNome?: string;
  hospedeFoto?: string;
  ultimaMensagem: string;
  ultimaHora: string;
  naoLidas: number;
}

export interface MensagemChat {
  id: number;
  conversaId: string;
  remetenteNome: string;
  remetenteTipo: 'HOSPEDE' | 'EQUIPE';
  texto: string;
  foto: string;
  criadoEm: string;
  lida: boolean;
}

export interface ConversaChatDetalhe extends ConversaChatResumo {
  mensagens: MensagemChat[];
}

export interface StoryChat {
  id: string;
  autorEmail: string;
  autorNome: string;
  autorFoto?: string;
  foto: string;
  legenda: string;
  criadoEm: string;
  expiraEm: string;
  meu: boolean;
}

export const listarConversasChat = () => api<ConversaChatResumo[]>('/api/chat/conversas');
export const abrirConversaChat = (canal: CanalChat) => api<ConversaChatDetalhe>(`/api/chat/conversas/${canal}`);
export const enviarMensagemChat = (canal: CanalChat, texto: string, foto: string) =>
  api<MensagemChat>(`/api/chat/conversas/${canal}/mensagens`, { method: 'POST', body: JSON.stringify({ texto, foto }) });
export const marcarChatLido = (conversaId: string) =>
  api<{ lidas: number }>(`/api/chat/conversas/${conversaId}/ler`, { method: 'POST', body: '{}' });
export const meuCanalChat = () => api<{ canal: string }>('/api/chat/meu-canal');
export const listarConversasEquipe = () => api<ConversaChatResumo[]>('/api/chat/equipe/conversas');
export const abrirConversaEquipe = (conversaId: string) =>
  api<ConversaChatDetalhe>(`/api/chat/equipe/conversas/${conversaId}`);
export const enviarMensagemEquipe = (conversaId: string, texto: string, foto: string) =>
  api<MensagemChat>(`/api/chat/equipe/conversas/${conversaId}/mensagens`, { method: 'POST', body: JSON.stringify({ texto, foto }) });
export const marcarChatLidoEquipe = (conversaId: string) =>
  api<{ lidas: number }>(`/api/chat/equipe/conversas/${conversaId}/ler`, { method: 'POST', body: '{}' });
export const removerMensagemChat = (mensagemId: number) =>
  api(`/api/chat/mensagens/${mensagemId}`, { method: 'DELETE' });
export const listarStories = () => api<StoryChat[]>('/api/chat/stories');
export const postarStory = (foto: string, legenda: string) =>
  api<StoryChat>('/api/chat/stories', { method: 'POST', body: JSON.stringify({ foto, legenda }) });
export const removerStory = (storyId: string) =>
  api(`/api/chat/stories/${storyId}`, { method: 'DELETE' });
