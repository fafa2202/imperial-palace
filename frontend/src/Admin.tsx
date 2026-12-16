import { Fragment, useEffect, useRef, useState } from 'react';
import {
  BRL, aplicarDesconto, atualizarCupom, atualizarQuarto, chegadasHoje, checkinRecepcao, checkoutRecepcao, concluirLimpeza,
  criarCupom, criarQuarto, encerrarManutencao, getExtrato, getKpis, getNotificacoes, getOcupacao, getPoliticaCancelamento, getPrecificacao,
  hojeMais, iniciarManutencao, lancarConsumo, listarAuditoria, listarCupons, listarQuartos, listarUsuarios, marcarNoShow, numeroSeguro, parseNumeroBR,
  meuCanalChat, meuPainel, painelAdmin, painelEquipe, quitarSaldo, realocarReserva, realocacaoOpcoes, removerCupom, removerQuarto,
  saidasHoje, salvarPainelAdmin, salvarPoliticaCancelamento, salvarPrecificacao,
  type Auditoria, type Cupom, type Kpis, type LimpezaPendente, type Manutencao, type Ocupacao, type PainelEquipeLinha,
  type PeriodoKpi, type Precificacao, type Quarto, type RealocacaoOpcao, type Reserva, type Sessao, type Temporada, type UsuarioAdmin,
} from './api';
import type { Lang } from './i18n';
import { t } from './i18n';
import { PrefsResumo, usuarioBonito } from './componentesCompartilhados';
import { ChatEquipe } from './ChatAoVivo';

type AbaAdmin = 'visao' | 'reservas' | 'alertas' | 'equipe' | 'financeiro' | 'relatorios' | 'gerencial' | 'chat';

interface Movimento {
  reservaId: string;
  hospede: string;
  quarto: number;
  checkin: string;
  checkout: string;
  status: string;
  checkinFeito: boolean;
  checkinRecepcaoFeito?: boolean;
  checkoutFeito: boolean;
  documento: string;
  telefone: string;
  horaChegada: string;
}

// ---- helpers de auditoria: cargos, setores, datas e tabelas ----
/** Normaliza cargo/setor p/ casar variantes: "Gerente de Spa" == "Gerente Spa",
 *  sem acento/caixa. (Antes o casamento literal nunca achava o Gerente de Spa.) */
function normCargo(v: string | undefined | null): string {
  return (v ?? '').toLowerCase().normalize('NFD').replace(/[\u0300-\u036f]/g, '')
    .replace(/\s+de\s+/g, ' ').replace(/\s+/g, ' ').trim();
}
function cargoEh(sessao: Sessao, ...cargos: string[]): boolean {
  const c = normCargo(sessao.cargo);
  return cargos.some((x) => normCargo(x) === c);
}
const SETOR_BONITO: Record<string, string> = {
  recepcao: 'Recepção', spa: 'Spa', concierge: 'Concierge', governanca: 'Governança',
  camareira: 'Camareira', mensageiro: 'Mensageiro', restaurante: 'Restaurante',
  financeiro: 'Financeiro', manutencao: 'Manutenção', seguranca: 'Segurança',
  direcao: 'Direção', geral: 'Geral',
};
/** Nome bonito do setor/perfil cru da API ("recepcao" -> "Recepção"). */
function nomeSetorBonito(cru: string | undefined | null): string {
  const k = normCargo(cru).replace(/\s/g, '');
  if (!k) return 'Equipe';
  return SETOR_BONITO[k] ?? (cru ?? '').trim().replace(/^\w/, (c) => c.toUpperCase());
}
/** Tira prefixo cru de setor da mensagem ("recepcao: ..." -> "..."). */
function limparPrefixoAlerta(m: string): string {
  return m.replace(/^\s*(recepcao|spa|concierge|governanca|camareira|mensageiro|restaurante|financeiro|manutencao|seguranca|direcao|geral)\s*:\s*/i, '').trim();
}
/** dd/mm/aaaa a partir de ISO (data ou datetime); '' se inválida/vazia. */
function fmtDataBR(iso: string | undefined | null): string {
  if (!iso) return '';
  const m = /^(\d{4})-(\d{2})-(\d{2})/.exec(iso);
  if (m) return `${m[3]}/${m[2]}/${m[1]}`;
  const d = new Date(iso);
  return Number.isNaN(d.getTime()) ? '' : d.toLocaleDateString('pt-BR');
}
/** dd/mm/aaaa hh:mm a partir de ISO; sem hora quando a fonte é só data. */
function fmtDataHoraBR(iso: string | undefined | null): string {
  if (!iso) return '';
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return fmtDataBR(iso);
  const data = d.toLocaleDateString('pt-BR');
  return /T\d{2}:\d{2}/.test(iso)
    ? `${data} ${d.toLocaleTimeString('pt-BR', { hour: '2-digit', minute: '2-digit' })}`
    : data;
}
/** "dd/mm/aaaa" -> ISO "aaaa-mm-dd" ('' se incompleta/inválida). */
function brParaIso(br: string): string {
  const m = /^(\d{2})\/(\d{2})\/(\d{4})$/.exec(br.trim());
  if (!m) return '';
  const d = new Date(Number(m[3]), Number(m[2]) - 1, Number(m[1]));
  if (d.getDate() !== Number(m[1]) || d.getMonth() !== Number(m[2]) - 1) return '';
  return `${m[3]}-${m[2]}-${m[1]}`;
}
/** Input de data em dd/mm/aaaa (o type=date mostra no locale do navegador). */
function CampoDataBR({ valorIso, onIso, rotulo }: {
  valorIso: string; onIso: (iso: string) => void; rotulo: string;
}) {
  const [texto, setTexto] = useState(fmtDataBR(valorIso));
  useEffect(() => { setTexto(fmtDataBR(valorIso)); }, [valorIso]);
  return (
    <input
      value={texto} inputMode="numeric" placeholder="dd/mm/aaaa" aria-label={rotulo}
      onChange={(e) => {
        const dig = e.target.value.replace(/\D/g, '').slice(0, 8);
        const fmt = dig.length > 4 ? `${dig.slice(0, 2)}/${dig.slice(2, 4)}/${dig.slice(4)}`
          : dig.length > 2 ? `${dig.slice(0, 2)}/${dig.slice(2)}` : dig;
        setTexto(fmt);
        const iso = brParaIso(fmt);
        if (iso) onIso(iso);
      }}
      onBlur={() => setTexto(fmtDataBR(valorIso))}
    />
  );
}
/** Tabela com rolagem horizontal indicada (mobile 390px): wrapper com
 *  overflow-x, borda e sombra interna na direita sinalizando que rola. */
function TabelaScroll({ children }: { children: React.ReactNode }) {
  return (
    <div style={{
      overflowX: 'auto', maxWidth: '100%', borderRadius: 14,
      border: '1px solid rgba(11,61,46,.20)',
      boxShadow: 'inset -22px 0 20px -20px rgba(11,61,46,.55)',
      WebkitOverflowScrolling: 'touch',
    }}>
      <table className="tabela" style={{ minWidth: 600 }}>{children}</table>
    </div>
  );
}
/** Dinheiro editável pt-BR: digita "1.234,56", confirma no blur/Enter;
 *  valor inválido volta ao anterior sem salvar nada. */
function CampoDinheiro({ valor, rotulo, classe, onConfirmar }: {
  valor: number; rotulo: string; classe?: string;
  onConfirmar: (n: number) => void;
}) {
  const [texto, setTexto] = useState(BRL(valor));
  const focado = useRef(false);
  useEffect(() => { if (!focado.current) setTexto(BRL(valor)); }, [valor]);
  const confirmar = () => {
    focado.current = false;
    const n = parseNumeroBR(texto);
    if (!Number.isFinite(n) || n < 0) { setTexto(BRL(valor)); return; }
    const arredondado = Math.round(n * 100) / 100;
    setTexto(BRL(arredondado));
    if (arredondado !== valor) onConfirmar(arredondado);
  };
  return (
    <input
      className={classe}
      value={texto}
      inputMode="decimal"
      aria-label={rotulo}
      onFocus={() => { focado.current = true; setTexto(valor.toLocaleString('pt-BR', { minimumFractionDigits: 2 })); }}
      onChange={(e) => setTexto(e.target.value)}
      onBlur={confirmar}
      onKeyDown={(e) => { if (e.key === 'Enter') (e.target as HTMLInputElement).blur(); }}
    />
  );
}

/** Alerta da equipe como a API devolve (api.ts não declara quando/reservaId). */
interface AlertaEquipe { para: string; mensagem: string; quando?: string; reservaId?: string }
/** Deduplica alertas pela mensagem limpa (mantém o primeiro, mais recente). */
function dedupAlertas<T extends { mensagem: string }>(lista: T[]): T[] {
  const vistos = new Set<string>();
  return lista.filter((a) => {
    const k = normCargo(limparPrefixoAlerta(a.mensagem));
    if (!k || vistos.has(k)) return false;
    vistos.add(k);
    return true;
  });
}

export function AdminPanel({
  lang, sessao, abaInicial, onVoltar, notify,
}: {
  lang: Lang;
  sessao: Sessao;
  abaInicial?: AbaAdmin;
  onVoltar: () => void;
  notify: (m: string) => void;
}) {
  const [aba, setAba] = useState<AbaAdmin>(abaInicial ?? 'visao');
  /** Aba inicial pode mudar com o painel já aberto (ex.: menu "Chat ao vivo"
   *  clicado duas vezes) — acompanha a prop, não só a montagem. */
  useEffect(() => { if (abaInicial) setAba(abaInicial); }, [abaInicial]);
  /** Canal de chat do cargo logado ('' = o cargo não atende o chat). */
  const [canalChat, setCanalChat] = useState<string | null>(null);
  const [doc, setDoc] = useState<Record<string, unknown> | null>(null);
  const [painel, setPainel] = useState<Record<string, unknown> | null>(null);
  const [erro, setErro] = useState('');
  const [carregando, setCarregando] = useState(true);
  const [busca, setBusca] = useState('');
  const [naoLidas, setNaoLidas] = useState(0);
  const [reservasLista, setReservasLista] = useState<PainelEquipeLinha[]>([]);
  const [alertasEquipe, setAlertasEquipe] = useState<AlertaEquipe[]>([]);
  /** A API só manda limpezas p/ Governança/Recepção/financeiro; sem o campo,
   *  não dá p/ afirmar "nenhuma limpeza" (ex.: Concierge). */
  const [limpezasInformadas, setLimpezasInformadas] = useState(false);
  const [limpezas, setLimpezas] = useState<LimpezaPendente[]>([]);
  const [quartos, setQuartos] = useState<Quarto[]>([]);
  const [ocupacaoReal, setOcupacaoReal] = useState<Ocupacao | null>(null);
  const [filtroPizza, setFiltroPizza] = useState<'todas' | 'atual' | 'anterior'>('todas');
  const lideranca = !!sessao.ehLideranca;
  /** Só Proprietário, Gerente Geral e Gerente Financeiro veem os números. */
  const podeVerFinanceiro = !!sessao.podeVerFinanceiro;
  /** KPIs por período e auditoria completa: só Gerente Geral e Proprietário. */
  const podeVerGerencial = cargoEh(sessao, 'Gerente Geral', 'Proprietário');
  /** Aba Equipe (com e-mails de hóspedes) e "+ Salvar painel": só GG,
   *  Proprietário ou liderança da Direção — Governanta/Gerente de Spa não. */
  const podeVerEquipe = podeVerGerencial
    || (lideranca && normCargo(sessao.setor) === 'direcao');

  useEffect(() => {
    setCarregando(true);
    const tarefas: Promise<unknown>[] = [meuPainel()];
    if (lideranca) tarefas.push(painelAdmin());
    Promise.allSettled(tarefas).then(([p, d]) => {
      if (p.status === 'fulfilled') setPainel(p.value as Record<string, unknown>);
      if (d && d.status === 'fulfilled') setDoc(d.value as Record<string, unknown>);
      if (p.status === 'rejected') setErro('Não consegui carregar o painel.');
      setCarregando(false);
    });
    getNotificacoes().then((n) => setNaoLidas(n.naoLidas)).catch(() => undefined);
    meuCanalChat().then((r) => setCanalChat(r.canal || null)).catch(() => setCanalChat(null));
    // O perfil vem do cargo de quem chamou — não há mais seletor de perfil
    // (um usuário do Spa não pode pedir a fila da Recepção).
    painelEquipe().then((p) => {
      setReservasLista(p.reservas);
      setLimpezas(p.limpezasPendentes ?? []);
      setLimpezasInformadas(p.limpezasPendentes != null);
      setAlertasEquipe(dedupAlertas((p.alertas ?? []) as AlertaEquipe[]));
    }).catch(() => undefined);
    listarQuartos().then(setQuartos).catch(() => undefined);
    // Ocupação de verdade, das reservas reais do banco — nunca do
    // indicador editável (antes mostrava o "80%" semeado no painel).
    getOcupacao().then(setOcupacaoReal).catch(() => undefined);
  }, [lideranca]);

  // Busca do topo: salta para a aba certa conforme a palavra.
  function buscarAdmin(q: string) {
    setBusca(q);
    const n = q.toLowerCase().normalize('NFD').replace(/[\u0300-\u036f]/g, '');
    if (!n.trim()) return;
    if (/reserva|quarto|hospede|chegada|saida|movimento/.test(n)) setAba('reservas');
    else if (/alerta/.test(n)) setAba('alertas');
    else if (/chat|conversa|mensagem|story/.test(n)) setAba(canalChat ? 'chat' : 'visao');
    else if (/equipe|funcionario|cargo|usuario|pessoa/.test(n)) setAba(podeVerEquipe ? 'equipe' : 'visao');
    else if (/finan|lucro|receita|despesa/.test(n)) setAba('financeiro');
    else if (/relatorio/.test(n)) setAba('relatorios');
    else if (/gerencial|auditoria|kpi|indicador|ocupacao|multa|politica/.test(n)) setAba(podeVerGerencial ? 'gerencial' : 'financeiro');
    else setAba('visao');
  }

  // As abas de financeiro só existem para quem vê os números (Proprietário,
  // Gerente Geral e Gerente Financeiro) — os demais da liderança não as veem.
  const abas: { id: AbaAdmin; label: string }[] = [
    { id: 'visao', label: t(lang, 'visaoGeral') },
    { id: 'reservas', label: t(lang, 'reservasMovimento') },
    { id: 'alertas', label: t(lang, 'alertas') },
    ...(canalChat ? [{ id: 'chat', label: t(lang, 'chatAoVivo') } as const] : []),
    ...(podeVerEquipe ? [{ id: 'equipe', label: t(lang, 'equipe') } as const] : []),
    ...(podeVerFinanceiro
      ? [
          { id: 'financeiro', label: t(lang, 'financeiro') } as const,
          { id: 'relatorios', label: t(lang, 'relatorios') } as const,
        ]
      : []),
    ...(podeVerGerencial ? [{ id: 'gerencial', label: t(lang, 'gerencial') } as const] : []),
  ];

  const indicadores = (doc?.indicadores && typeof doc.indicadores === 'object' && !Array.isArray(doc.indicadores)
    ? doc.indicadores : {}) as Record<string, string>;
  const alertasDocBrutos = (Array.isArray(doc?.alertas) ? doc.alertas : []) as string[];
  // Alertas do documento sem duplicar os alertas reais da equipe.
  const alertasDoc = [...new Set(alertasDocBrutos.map(limparPrefixoAlerta))]
    .filter((a) => a && !alertasEquipe.some(
      (e) => normCargo(limparPrefixoAlerta(e.mensagem)) === normCargo(a)));
  const equipeDoc = (Array.isArray(doc?.equipe) ? doc.equipe : []) as { nome: string; cargo: string; status: string }[];
  // Sem fallback fixo: se o servidor não devolver os números (cargo sem
  // acesso ao financeiro), mostra "—" em vez de inventar R$ 326.400.
  const financeiroMensalBruto = (Array.isArray(doc?.financeiroMensal) ? doc.financeiroMensal
    : Array.isArray(painel?.financeiroMensal) ? painel.financeiroMensal : []) as { mes: string; receita: number; lucro: number }[];
  const financeiroMensal = financeiroMensalBruto.map((f) => ({
    mes: String(f?.mes ?? ''), receita: numeroSeguro(f?.receita), lucro: numeroSeguro(f?.lucro),
  }));
  const receita = numeroSeguro((doc?.receita ?? painel?.receita) as number);
  const despesas = numeroSeguro((doc?.despesas ?? painel?.despesas) as number);
  const lucro = numeroSeguro((doc?.lucro ?? painel?.lucro ?? receita - despesas) as number);

  // Ocupação real do banco (GET /api/ocupacao). Não é editável: o
  // indicador "Ocupação" do documento do painel não é mais usado aqui.
  const ocupacaoPct = ocupacaoReal?.taxaOcupacao ?? 0;
  const ocupacaoTxt = ocupacaoReal === null ? '–' : `${ocupacaoPct}%`;

  // ---- Relatório de Vendas (visão geral): tudo calculado dos dados reais ----
  // Variação mês a mês (último mês do financeiroMensal vs o anterior).
  const ultMes = financeiroMensal[financeiroMensal.length - 1];
  const penultMes = financeiroMensal[financeiroMensal.length - 2];
  const variacao = (atual: number, anterior: number) => (anterior > 0 ? ((atual - anterior) / anterior) * 100 : 0);
  const variacaoReceita = ultMes && penultMes ? variacao(ultMes.receita, penultMes.receita) : 0;
  const variacaoLucro = ultMes && penultMes ? variacao(ultMes.lucro, penultMes.lucro) : 0;
  // Ocupação vs a meta de 80%: desvio em pontos percentuais (antes era
  // variação relativa e ocupação 0% virava selo "-100,0%").
  const desvioOcupacaoPp = ocupacaoPct - 80;

  // Diária média real (média das diárias vigentes dos quartos) e RevPAR
  // real = ocupação real × diária média. Sem fallback fixo R$ 500/R$ 400.
  const diariaMediaReal = quartos.length > 0
    ? quartos.reduce((a, q) => a + (q.diariaEfetiva ?? q.diaria), 0) / quartos.length : null;
  const revparReal = diariaMediaReal != null && ocupacaoReal !== null
    ? (ocupacaoPct / 100) * diariaMediaReal : null;

  // Reservas ativas (cancelada e No-Show não são venda) e os meses de check-in.
  const reservasAtivas = reservasLista.filter((r) => r.status !== 'CANCELADA' && r.status !== 'NO_SHOW');
  const mesesCheckin = [...new Set(reservasAtivas.map((r) => r.checkin.slice(0, 7)))].sort();
  const ultimoMesCheckin = mesesCheckin[mesesCheckin.length - 1];
  const penultimoMesCheckin = mesesCheckin[mesesCheckin.length - 2];
  const reservasUltimoMes = ultimoMesCheckin ? reservasAtivas.filter((r) => r.checkin.startsWith(ultimoMesCheckin)).length : 0;
  const reservasPenultimoMes = penultimoMesCheckin ? reservasAtivas.filter((r) => r.checkin.startsWith(penultimoMesCheckin)).length : 0;
  const variacaoReservas = variacao(reservasUltimoMes, reservasPenultimoMes);

  // Vendas por tipo de quarto (valor total da reserva: diárias + taxa + consumos).
  const tipoDoQuarto = new Map(quartos.map((q) => [q.numero, q.tipo]));
  const mesFiltroPizza = filtroPizza === 'atual' ? ultimoMesCheckin : filtroPizza === 'anterior' ? penultimoMesCheckin : undefined;
  const reservasPizza = filtroPizza === 'todas' || !mesFiltroPizza
    ? reservasAtivas
    : reservasAtivas.filter((r) => r.checkin.startsWith(mesFiltroPizza));
  const vendasPorTipo = new Map<string, number>();
  reservasPizza.forEach((r) => {
    const tipo = tipoDoQuarto.get(r.quarto) ?? 'Quarto';
    vendasPorTipo.set(tipo, (vendasPorTipo.get(tipo) ?? 0) + (r.total ?? 0));
  });
  const totalPizza = [...vendasPorTipo.values()].reduce((a, b) => a + b, 0);
  const fatiasPizza = [...vendasPorTipo.entries()]
    .map(([tipo, valor]) => ({ tipo, valor, parte: totalPizza > 0 ? (valor / totalPizza) * 100 : 0, cor: COR_TIPO_QUARTO[tipo] ?? '#8fceaa' }))
    .sort((a, b) => b.valor - a.valor);
  let anguloPizza = -Math.PI / 2;
  const fatiasComCaminho = fatiasPizza.map((f) => {
    const a0 = anguloPizza;
    const a1 = anguloPizza + (f.parte / 100) * Math.PI * 2;
    anguloPizza = a1;
    return { ...f, d: f.parte >= 99.9 ? '' : fatiaPizza(110, 110, 104, a0, a1) };
  });

  // Crescimento de hóspedes: reservas por tipo de quarto (os 4 tipos do hotel).
  const reservasPorTipo = new Map<string, number>();
  reservasAtivas.forEach((r) => {
    const tipo = tipoDoQuarto.get(r.quarto) ?? 'Quarto';
    reservasPorTipo.set(tipo, (reservasPorTipo.get(tipo) ?? 0) + 1);
  });
  const crescimento = TIPOS_QUARTO.map((tipo) => {
    const n = reservasPorTipo.get(tipo) ?? 0;
    return { tipo, n, parte: reservasAtivas.length > 0 ? (n / reservasAtivas.length) * 100 : 0, cor: COR_TIPO_QUARTO[tipo] ?? '#8fceaa' };
  });
  const bolhas = crescimento.filter((c) => c.parte > 0).sort((a, b) => b.parte - a.parte);

  // Data de hoje no formato da referência ("terça-feira, 1 de dezembro de 2026").
  const dataHoje = new Date().toLocaleDateString(LOCALE_POR_LANG[lang], { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' });

  // Salva a Receita editada no cartão (mesmo padrão da aba Financeiro).
  const salvarReceita = (receitaNum: number) => {
    if (!doc) return;
    salvarDoc({ ...doc, receita: receitaNum, lucro: receitaNum - despesas });
  };

  async function salvarDoc(novo: Record<string, unknown>) {
    const anterior = doc;
    setDoc(novo);
    try {
      await salvarPainelAdmin(JSON.stringify(novo));
      notify('Painel salvo no banco.');
    } catch (e) {
      setDoc(anterior); // rollback: a tela volta ao valor que está no banco
      setErro(`${e instanceof Error ? e.message : 'Não consegui salvar o painel.'} O valor anterior foi restaurado.`);
    }
  }

  // Marca a limpeza concluída (Governança) e recarrega a lista de pendências.
  async function concluirLimpezaPainel(numero: number) {
    try {
      await concluirLimpeza(numero);
      notify(`Limpeza do quarto ${numero} concluída — o quarto voltou a ficar disponível.`);
      painelEquipe().then((p) => {
        setLimpezas(p.limpezasPendentes ?? []);
        setReservasLista(p.reservas);
      }).catch(() => undefined);
    } catch (e) {
      setErro(e instanceof Error ? e.message : 'Não consegui marcar a limpeza.');
    }
  }

  const setIndicador = (chave: string, valor: string) => {
    if (!doc) return;
    salvarDoc({ ...doc, indicadores: { ...indicadores, [chave]: valor } });
  };

  const totalAlertas = alertasEquipe.length + alertasDoc.length;

  // Botão de uma aba do menu lateral (seções MENU / FINANCEIRO / FERRAMENTAS).
  const botaoAba = (a: { id: AbaAdmin; label: string }) => (
    <button key={a.id} className={aba === a.id ? 'ativo' : ''} onClick={() => setAba(a.id)}>
      <IconeAdmin id={a.id} />
      <span className="dz-menu-label">{a.label}</span>
      {a.id === 'alertas' && totalAlertas > 0 && <span className="dash-badge">{totalAlertas}</span>}
    </button>
  );

  return (
    <div className="admin">
      <aside className="admin-menu">
        <a className="logo" href="#" onClick={(e) => e.preventDefault()}
          style={{ flexShrink: 0, whiteSpace: 'nowrap', fontSize: 'clamp(.82rem, 4vw, 1.05rem)' }}>
          ✦ IMPERIAL <span>PALACE</span>
        </a>
        <p className="admin-secao">Menu</p>
        {abas.filter((a) => a.id === 'visao' || a.id === 'reservas' || a.id === 'alertas' || a.id === 'chat' || a.id === 'equipe').map(botaoAba)}
        {podeVerFinanceiro && (
          <>
            <p className="admin-secao">Financeiro</p>
            {abas.filter((a) => a.id === 'financeiro' || a.id === 'relatorios' || a.id === 'gerencial').map(botaoAba)}
          </>
        )}
        <p className="admin-secao">Ferramentas</p>
        <button className="voltar" onClick={onVoltar}>
          <IconeAdmin id="voltar" />
          {t(lang, 'voltarSite')}
        </button>
        <div className="admin-ocupacao">
          <span className="admin-ocupacao-logo" aria-hidden="true">✦</span>
          <small>Ocupação agora</small>
          <b>{ocupacaoTxt}</b>
          {podeVerFinanceiro && (
            <>
              <span>Diária média {diariaMediaReal != null ? BRL(diariaMediaReal) : '—'}</span>
              <span>RevPAR {revparReal != null ? BRL(revparReal) : '—'}</span>
            </>
          )}
        </div>
      </aside>
      <main className="admin-conteudo">
        <div className="admin-topo">
          <div className="admin-busca" style={{ minWidth: 0, flex: '1 1 auto' }}>
            <svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" aria-hidden="true"><circle cx="11" cy="11" r="7" /><path d="m20 20-3.8-3.8" /></svg>
            <input
              value={busca}
              onChange={(e) => buscarAdmin(e.target.value)}
              placeholder="Buscar no painel…"
              aria-label="Buscar no painel"
            />
            <span className="cmd-chip" style={{ flexShrink: 0 }}>⌘F</span>
          </div>
          <button className="admin-sino" aria-label={t(lang, 'alertas')} onClick={() => setAba('alertas')}>
            <svg width="19" height="19" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><rect x="2.5" y="4.5" width="19" height="15" rx="2" /><path d="M3.5 6.5 12 13l8.5-6.5" /></svg>
          </button>
          <button className="admin-sino" aria-label={t(lang, 'notificacoes')} onClick={() => setAba('alertas')}>
            <svg width="19" height="19" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><path d="M18 8a6 6 0 0 0-12 0c0 7-3 9-3 9h18s-3-2-3-9" /><path d="M13.7 21a2 2 0 0 1-3.4 0" /></svg>
            {naoLidas > 0 && <span className="bolinha">{naoLidas}</span>}
          </button>
          {sessao.foto ? (
            <img className="admin-avatar admin-avatar-foto" src={sessao.foto} alt="" />
          ) : (
            <span className="admin-avatar" aria-hidden="true">{iniciais(sessao.nome)}</span>
          )}
          <span className="admin-usuario-topo">
            <b>{sessao.nome}</b>
            <small>{usuarioBonito(sessao.usuario)}</small>
          </span>
        </div>
        <div className="admin-cabecalho">
          <div>
            <h2 style={{ fontFamily: "'Playfair Display', serif" }}>
              {aba === 'visao'
                ? (podeVerFinanceiro ? 'Relatório de Vendas' : String(painel?.titulo ?? t(lang, 'visaoGeral')))
                : abas.find((a) => a.id === aba)?.label}
            </h2>
            {aba === 'visao' && <p className="muted">{podeVerFinanceiro ? dataHoje : String(painel?.subtitulo ?? '')}</p>}
          </div>
          {aba === 'visao' && (
            <div className="admin-acoes">
              {podeVerEquipe && doc && (
                <button className="dz-btn-verde" onClick={() => salvarDoc(doc)}>
                  + {t(lang, 'salvarPainel')}
                </button>
              )}
              <button className="dz-btn-outline" onClick={() => setAba('reservas')}>
                {t(lang, 'reservas')}
              </button>
            </div>
          )}
        </div>
        {carregando && <p className="muted">{t(lang, 'carregando')}</p>}
        {erro && <p className="msg erro">{erro}</p>}

        {aba === 'visao' && podeVerFinanceiro && (
          <div className="sr-visao">
            <div className="sr-linha">
              <div className="sr-kpis">
                <div className="sr-kpi cheio">
                  <span className="sr-icone"><IconeSr id="receita" /></span>
                  <span className={classeVariacao(variacaoReceita)}>{fmtVariacao(variacaoReceita)}</span>
                  <small>Receita total</small>
                  {lideranca ? (
                    <CampoDinheiro classe="sr-valor-input" valor={receita} rotulo="Receita total" onConfirmar={salvarReceita} />
                  ) : (
                    <b className="sr-valor">{BRL(receita)}</b>
                  )}
                  <span className="sr-nota">Indicador de apresentação (editável) · vs mês anterior</span>
                </div>
                <div className="sr-kpi">
                  <span className="sr-icone"><IconeSr id="lucro" /></span>
                  <span className={classeVariacao(variacaoLucro)}>{fmtVariacao(variacaoLucro)}</span>
                  <small>Lucro</small>
                  <b className="sr-valor">{BRL(lucro)}</b>
                  <span className="sr-nota">Indicador de apresentação · vs mês anterior</span>
                </div>
                <div className="sr-kpi">
                  <span className="sr-icone"><IconeSr id="ocupacao" /></span>
                  <span className={classeVariacao(desvioOcupacaoPp)}>
                    {ocupacaoReal === null ? '—' : `${desvioOcupacaoPp > 0 ? '+' : ''}${desvioOcupacaoPp} p.p.`}
                  </span>
                  <small>Ocupação</small>
                  {/* Ocupação real do banco — não editável (os demais indicadores continuam editáveis). */}
                  <b className="sr-valor">{ocupacaoTxt}</b>
                  <span className="sr-nota">Ocupação-alvo 80%</span>
                </div>
                <div className="sr-kpi">
                  <span className="sr-icone"><IconeSr id="reservas" /></span>
                  <span className={classeVariacao(variacaoReservas)}>{fmtVariacao(variacaoReservas)}</span>
                  <small>Reservas ativas</small>
                  <b className="sr-valor">{reservasAtivas.length}</b>
                  <span className="sr-nota">Check-ins em {nomeMesCurto(ultimoMesCheckin)}{penultimoMesCheckin ? ` vs ${nomeMesCurto(penultimoMesCheckin)}` : ''}</span>
                </div>
              </div>
              <div className="sr-card sr-pizza">
                <div className="sr-card-head">
                  <div>
                    <h3>Estatística de vendas</h3>
                    <p className="muted">Vendas por tipo de quarto</p>
                  </div>
                  <select
                    className="sr-select"
                    value={filtroPizza}
                    onChange={(e) => setFiltroPizza(e.target.value as 'todas' | 'atual' | 'anterior')}
                    aria-label="Período das vendas"
                  >
                    <option value="todas">Todas as reservas</option>
                    {ultimoMesCheckin && <option value="atual">Check-in em {nomeMesCurto(ultimoMesCheckin)}</option>}
                    {penultimoMesCheckin && <option value="anterior">Check-in em {nomeMesCurto(penultimoMesCheckin)}</option>}
                  </select>
                </div>
                {totalPizza > 0 ? (
                  <>
                    <svg className="sr-pizza-svg" viewBox="0 0 220 220" role="img" aria-label="Vendas por tipo de quarto">
                      {fatiasComCaminho.map((f) =>
                        f.d ? (
                          <path key={f.tipo} d={f.d} fill={f.cor} stroke="#fff" strokeWidth="2" />
                        ) : (
                          <circle key={f.tipo} cx="110" cy="110" r="104" fill={f.cor} />
                        ),
                      )}
                    </svg>
                    <div className="sr-legenda-pizza">
                      {fatiasComCaminho.map((f) => (
                        <div className="sr-leg-linha" key={f.tipo}>
                          <span className="sr-leg-dot" style={{ background: f.cor }} />
                          <span className="sr-leg-nome">{f.tipo}</span>
                          <b>{BRL(f.valor)}</b>
                          <span className="sr-badge">{fmtPctInteiro(f.parte)}</span>
                        </div>
                      ))}
                    </div>
                  </>
                ) : (
                  <p className="muted">Nenhuma venda no período.</p>
                )}
              </div>
            </div>
            <div className="sr-linha">
              <div className="sr-card">
                <div className="sr-card-head">
                  <div>
                    <h3>Hábitos dos hóspedes</h3>
                    <p className="muted">Receita e lucro por mês</p>
                  </div>
                  <span className="sr-chip">{new Date().getFullYear()}</span>
                </div>
                {financeiroMensal.length > 0 && (
                  <>
                    <p className="sr-legenda-barras">
                      <span><i style={{ background: '#22c55e' }} /> Receita</span>
                      <span><i style={{ background: '#0b3d2e' }} /> Lucro</span>
                    </p>
                    {(() => {
                      const teto = Math.max(1, ...financeiroMensal.map((f) => Math.max(f.receita, f.lucro, Math.abs(f.lucro))));
                      return (
                    <div className="sr-grafico">
                      <div className="sr-eixo-y" aria-hidden="true">
                        <span>{BRL(teto)}</span>
                        <span>{BRL(teto * 0.75)}</span>
                        <span>{BRL(teto * 0.5)}</span>
                        <span>{BRL(teto * 0.25)}</span>
                        <span>R$ 0</span>
                      </div>
                      <div className="sr-barras">
                        {financeiroMensal.map((f) => (
                          <div className="sr-grupo" key={f.mes}>
                            <div className="sr-par-barras">
                              <div className="sr-barra rec" style={{ height: `${Math.max(6, (f.receita / teto) * 160)}px` }} />
                              <div className="sr-barra luc" style={{ height: `${Math.max(6, (f.lucro / teto) * 160)}px` }} />
                            </div>
                            <small>{f.mes.split('/')[0]}</small>
                          </div>
                        ))}
                      </div>
                    </div>
                      );
                    })()}
                  </>
                )}
              </div>
              <div className="sr-card">
                <div className="sr-card-head">
                  <div>
                    <h3>Crescimento de hóspedes</h3>
                    <p className="muted">Reservas por tipo de quarto</p>
                  </div>
                  <span className="sr-chip">Todas</span>
                </div>
                <div className="sr-bolhas" aria-hidden="true">
                  {bolhas.map((b, i) => (
                    <span
                      key={b.tipo}
                      className="sr-bolha"
                      style={{ width: `${[82, 68, 52][i] ?? 52}px`, height: `${[82, 68, 52][i] ?? 52}px`, background: b.cor, left: `${[4, 68, 44][i] ?? 44}px`, top: `${[26, 40, 0][i] ?? 0}px` }}
                    >
                      {fmtPctInteiro(b.parte)}
                    </span>
                  ))}
                </div>
                <div className="sr-origens">
                  {crescimento.map((c) => (
                    <div className="sr-origem" key={c.tipo}>
                      <span className="sr-leg-dot" style={{ background: c.cor }} />
                      <span className="sr-origem-nome">{c.tipo}</span>
                      <span className="sr-origem-barra"><i style={{ width: `${c.parte}%`, background: c.cor }} /></span>
                      <b>{fmtPctInteiro(c.parte)}</b>
                    </div>
                  ))}
                </div>
              </div>
            </div>
          </div>
        )}

        {aba === 'visao' && !podeVerFinanceiro && (
          <PainelOperacional
            lang={lang} sessao={sessao} painel={painel} limpezas={limpezas}
            limpezasInformadas={limpezasInformadas}
            onConcluirLimpeza={concluirLimpezaPainel}
          />
        )}

        {aba === 'reservas' && <ReservasMovimento lang={lang} sessao={sessao} notify={notify} />}

        {aba === 'chat' && canalChat && (
          <>
            {/* Chat vazio: a mesma frase vinha nas duas colunas — fica só na
                lista; a coluna da conversa mostra texto próprio via ::after.
                "Stories ativos" vazio já tem texto próprio no componente. */}
            <style>{`
              .chat-equipe-paineis:has(.chat-equipe-lista > p.muted) .chat-equipe-conversa .chat-vazio{font-size:0}
              .chat-equipe-paineis:has(.chat-equipe-lista > p.muted) .chat-equipe-conversa .chat-vazio::after{
                content:'Selecione uma conversa para responder.';font-size:.95rem}
            `}</style>
            <ChatEquipe lang={lang} notify={notify} />
          </>
        )}

        {aba === 'alertas' && (
          <div>
            {totalAlertas === 0 && <p className="muted">Nenhum alerta automático ainda.</p>}
            {alertasEquipe.map((a, i) => (
              <div className="alerta" key={`eq-${i}`}>
                <strong>{nomeSetorBonito(a.para)}:</strong> {limparPrefixoAlerta(a.mensagem)}
                {a.quando ? <small className="muted"> · {fmtDataHoraBR(a.quando)}</small> : null}
              </div>
            ))}
            {alertasDoc.map((a, i) => (
              <div className="alerta" key={`doc-${i}`}>{a}</div>
            ))}
          </div>
        )}

        {aba === 'equipe' && podeVerEquipe && (
          <div>
            {equipeDoc.map((e, i) => (
              <div className="tarefa" key={i}>
                <span className="status">{e.status}</span>
                <b>{e.nome}</b>
                <small>{e.cargo}</small>
              </div>
            ))}
            <p className="muted" style={{ marginTop: '.8rem' }}>
              32 cargos · 8 setores · cada pessoa vê só o seu painel e responde a um chefe só.
            </p>
            <ListaUsuarios lang={lang} />
          </div>
        )}

        {aba === 'financeiro' && podeVerFinanceiro && (
          <div>
            <div className="indicadores kpis-3">
              <div className="indicador">
                <small>{t(lang, 'receita')}</small>
                <CampoDinheiro valor={receita} rotulo={t(lang, 'receita')} onConfirmar={salvarReceita} />
              </div>
              <div className="indicador">
                <small>{t(lang, 'despesas')}</small>
                <CampoDinheiro valor={despesas} rotulo={t(lang, 'despesas')} onConfirmar={(n) => doc && salvarDoc({ ...doc, despesas: n, lucro: receita - n })} />
              </div>
              <div className="indicador">
                <small>{t(lang, 'lucro')}</small>
                <input
                  value={BRL(receita - despesas)}
                  readOnly
                  aria-label={`${t(lang, 'lucro')} — ${BRL(receita - despesas)}`}
                />
              </div>
            </div>
            <p className="muted">
              {BRL(receita)} − {BRL(despesas)} = <strong>{BRL(lucro)}</strong>
            </p>
            <p className="muted" style={{ marginTop: '.9rem' }}>
              Receita, despesas e lucro acima são indicadores de apresentação
              editáveis (salvos no banco) — não são a receita apurada das
              reservas. Diária média e RevPAR são calculados dos dados reais.
            </p>
            <div className="indicadores" style={{ marginTop: '.6rem' }}>
              <div className="indicador">
                <small>Diária média (calculada)</small>
                <input value={diariaMediaReal != null ? BRL(diariaMediaReal) : '—'} readOnly aria-label="Diária média calculada" />
              </div>
              <div className="indicador">
                <small>RevPAR (ocupação × diária média)</small>
                <input value={revparReal != null ? BRL(revparReal) : '—'} readOnly aria-label="RevPAR calculado" />
              </div>
              <div className="indicador">
                <small>Funcionários (indicador de apresentação)</small>
                <input
                  value={indicadores['Funcionários'] ?? ''}
                  onChange={(e) => setDoc({ ...doc, indicadores: { ...indicadores, Funcionários: e.target.value } })}
                  onBlur={(e) => setIndicador('Funcionários', e.target.value)}
                  aria-label="Funcionários"
                />
              </div>
            </div>
            {financeiroMensal.length > 0 && (
              <div className="card" style={{ marginTop: '1rem' }}>
                <h3>Receita e lucro por mês</h3>
                <div className="barra-grafico">
                  {financeiroMensal.map((f) => {
                    const max = Math.max(1, ...financeiroMensal.map((x) => Math.max(x.receita, Math.abs(x.lucro))));
                    return (
                      <div className="col" key={f.mes}>
                        <span style={{ fontSize: '.8rem', fontWeight: 700 }}>{BRL(f.receita)}</span>
                        <div className="barra" style={{ height: `${Math.max(8, (f.receita / max) * 110)}px` }} />
                        <div className="barra lucro" style={{ height: `${Math.max(6, (f.lucro / max) * 110)}px` }} />
                        <small>{f.mes}</small>
                      </div>
                    );
                  })}
                </div>
                <p className="muted" style={{ marginTop: '.5rem' }}>
                  <span style={{ color: 'var(--dz-green)' }}>■</span> Receita ·{' '}
                  <span style={{ color: 'var(--dz-green-lt)' }}>■</span> Lucro
                </p>
              </div>
            )}
            <DescontoDiaria lang={lang} sessao={sessao} notify={notify} />
            <PoliticaCancelamentoForm lang={lang} sessao={sessao} notify={notify} />
          </div>
        )}

        {aba === 'gerencial' && podeVerGerencial && (
          <GerencialTab lang={lang} sessao={sessao} />
        )}

        {aba === 'relatorios' && podeVerFinanceiro && (
          <div>
            <p className="muted">
              Ocupação real {ocupacaoTxt} (meta 80%) · Diária média{' '}
              {diariaMediaReal != null ? BRL(diariaMediaReal) : '—'} · RevPAR{' '}
              {revparReal != null ? BRL(revparReal) : '—'} · Reservas ativas{' '}
              {reservasAtivas.length} (sem canceladas/No-Show)
              {indicadores['Funcionários'] ? ` · Funcionários ${indicadores['Funcionários']} (indicador de apresentação)` : ''}.
            </p>
            <div className="card" style={{ marginTop: '1rem' }}>
              <h3>Resumo do mês</h3>
              <p>
                Receita {BRL(receita)} · Despesas {BRL(despesas)} · Lucro {BRL(lucro)}.
              </p>
              <p className="muted">
                Indicadores de apresentação editáveis, salvos no painel — não
                são a receita apurada das reservas. Ocupação, diária média,
                RevPAR e reservas acima são calculados dos dados reais.
              </p>
            </div>
          </div>
        )}
      </main>
    </div>
  );
}

// Painel operacional (quem não vê financeiro): tarefas do setor, alertas
// e as limpezas pendentes — o Relatório de Vendas fica só para quem vê os números.
function PainelOperacional({
  lang, sessao, painel, limpezas, limpezasInformadas, onConcluirLimpeza,
}: {
  lang: Lang;
  sessao: Sessao;
  painel: Record<string, unknown> | null;
  limpezas: LimpezaPendente[];
  limpezasInformadas: boolean;
  onConcluirLimpeza: (numero: number) => void;
}) {
  const tarefas = (Array.isArray(painel?.tarefas) ? painel.tarefas : []) as { titulo: string; detalhe?: string; status?: string }[];
  const alertas = [...new Set(((Array.isArray(painel?.alertas) ? painel.alertas : []) as string[]).map(limparPrefixoAlerta))].filter(Boolean);
  const podeLimpar = normCargo(sessao.setor) === 'governanca';
  const ehSpa = normCargo(sessao.setor) === 'spa e massagem';
  // Detalhe de tarefa sem ISO cru nem separadores vazios ("· ·"):
  // troca datetimes ISO por dd/mm/aaaa hh:mm e limpa "·" órfãos.
  const detalheBonito = (d: string) => d
    .replace(/\d{4}-\d{2}-\d{2}T\d{2}:\d{2}(:\d{2}(\.\d+)?)?(Z|[+-]\d{2}:?\d{2})?/g,
      (iso) => fmtDataHoraBR(iso))
    .replace(/\d{4}-\d{2}-\d{2}/g, (iso) => fmtDataBR(iso))
    .replace(/(·\s*){2,}/g, '· ').replace(/\s·\s*\./g, '.').replace(/^\s*·\s*/, '').trim();
  return (
    <div>
      {tarefas.map((tf, i) => (
        <div className="tarefa" key={i}>
          <span className="status">{tf.status ?? '—'}</span>
          <b>{tf.titulo}</b>
          {tf.detalhe && detalheBonito(tf.detalhe) ? <small>{detalheBonito(tf.detalhe)}</small> : null}
        </div>
      ))}
      {tarefas.length === 0 && (
        <p className="muted">{ehSpa ? 'Nenhum atendimento de spa hoje.' : 'Nenhuma tarefa pendente.'}</p>
      )}
      {/* Sem limpezas na resposta da API (ex.: Concierge), não afirmar que
          não há limpeza — o bloco some. Recepção vê a lista, sem botão. */}
      {limpezasInformadas && (<>
      <h3 style={{ marginTop: '1.6rem' }}>{t(lang, 'limpezasPendentes')}</h3>
      {limpezas.length === 0 ? (
        <p className="muted">Nenhum quarto aguardando limpeza.</p>
      ) : (
        <TabelaScroll>
          <thead>
            <tr><th>Quarto</th><th>Hóspede</th><th>Desde</th><th></th></tr>
          </thead>
          <tbody>
            {limpezas.map((l) => (
              <tr key={l.quarto}>
                <td><strong>{l.quarto}</strong> · {l.tipo}</td>
                <td>{l.hospede}</td>
                <td>{fmtDataHoraBR(l.desde) || '—'}</td>
                <td>
                  {podeLimpar && (
                    <button
                      className="btn btn-gold btn-sm"
                      onClick={() => onConcluirLimpeza(l.quarto)}
                    >
                      {t(lang, 'limpezaConcluida')}
                    </button>
                  )}
                </td>
              </tr>
            ))}
          </tbody>
        </TabelaScroll>
      )}
      {!podeLimpar && limpezas.length > 0 && (
        <p className="muted">Só a Governança marca a limpeza concluída.</p>
      )}
      </>)}
      {alertas.length > 0 && (
        <>
          <h3 style={{ marginTop: '1.6rem' }}>{t(lang, 'alertas')}</h3>
          {alertas.map((a, i) => (
            <div className="alerta" key={i}>{a}</div>
          ))}
        </>
      )}
    </div>
  );
}

// Desconto manual na diária (aba financeiro, só liderança): o Gerente
// Geral aplica 0–30%; os outros cargos da liderança, no máximo 15%.
// O preço com desconto aparece na hora no mapa e na reserva.
function DescontoDiaria({ lang, sessao, notify }: { lang: Lang; sessao: Sessao; notify: (m: string) => void }) {
  const [quartos, setQuartos] = useState<Quarto[]>([]);
  const [numero, setNumero] = useState(402);
  const [pct, setPct] = useState(0);
  const [erro, setErro] = useState('');
  const [ok, setOk] = useState('');
  const max = sessao.podeEditarDiaria ? 30 : 15;
  const carregar = () => listarQuartos().then(setQuartos).catch(() => undefined);
  useEffect(() => { carregar(); }, []); // eslint-disable-line react-hooks/exhaustive-deps
  const quarto = quartos.find((q) => q.numero === numero);
  const [ocupado, setOcupado] = useState(false);
  async function aplicar(e: React.FormEvent) {
    e.preventDefault();
    if (ocupado) return;
    setErro('');
    setOk('');
    if (!quartos.some((q) => q.numero === numero)) { setErro('Escolha um quarto válido.'); return; }
    setOcupado(true);
    try {
      const r = await aplicarDesconto(numero, pct);
      setOk(`Desconto de ${r.descontoPercentual}% aplicado no quarto ${numero} — diária ${BRL(r.diariaEfetiva ?? r.diaria)}.`);
      notify(`Desconto de ${r.descontoPercentual}% aplicado no quarto ${numero}.`);
      carregar();
    } catch (err) {
      setErro(err instanceof Error ? err.message : 'Não consegui aplicar o desconto.');
    } finally { setOcupado(false); }
  }
  return (
    <div className="card" style={{ marginTop: '1rem' }}>
      <h3>{t(lang, 'descontoDiaria')}</h3>
      <p className="muted">
        {sessao.podeEditarDiaria
          ? 'Gerente Geral: de 0 a 30% na diária do quarto.'
          : 'Liderança: no máximo 15% na diária do quarto (acima disso, só o Gerente Geral).'}
      </p>
      <form onSubmit={aplicar} className="campo-row">
        <div className="campo">
          <label>Quarto</label>
          <select value={numero} onChange={(e) => setNumero(+e.target.value)}>
            {quartos.map((q) => (
              <option key={q.numero} value={q.numero}>
                {q.numero} — {q.nome} ({BRL(q.diariaEfetiva ?? q.diaria)})
              </option>
            ))}
          </select>
        </div>
        <div className="campo">
          <label>Desconto (%)</label>
          <input type="number" min={0} max={max} value={pct} onChange={(e) => setPct(Math.max(0, Math.min(max, +e.target.value || 0)))} />
        </div>
        <button className="btn btn-gold btn-sm" type="submit" disabled={ocupado} style={{ alignSelf: 'end' }}>{t(lang, 'aplicarDesconto')}</button>
      </form>
      {quarto && quarto.descontoPercentual ? (
        <p className="muted" style={{ marginTop: '.5rem' }}>
          {t(lang, 'descontoAplicado').replace('{n}', String(quarto.descontoPercentual))} —{' '}
          <s>{BRL(quarto.diaria)}</s> {BRL(quarto.diariaEfetiva ?? quarto.diaria)}/noite
        </p>
      ) : null}
      {erro && <p className="msg erro">{erro}</p>}
      {ok && <p className="msg ok">{ok}</p>}
    </div>
  );
}

// Política de cancelamento (aba Financeiro): janela gratuita e multa.
// Só o Gerente Geral edita — os demais que veem o financeiro só leem.
function PoliticaCancelamentoForm({ lang, sessao, notify }: { lang: Lang; sessao: Sessao; notify: (m: string) => void }) {
  const [janela, setJanela] = useState(48);
  const [modo, setModo] = useState('DIARIA');
  const [percentual, setPercentual] = useState(50);
  const [erro, setErro] = useState('');
  const [ok, setOk] = useState('');
  const [carregou, setCarregou] = useState(false);
  const podeEditar = sessao.cargo === 'Gerente Geral';
  useEffect(() => {
    getPoliticaCancelamento()
      .then((p) => { setJanela(p.janelaGratuitaHoras); setModo(p.modoMulta); setPercentual(p.percentualMulta); setCarregou(true); })
      .catch(() => setErro('Não consegui carregar a política de cancelamento.'));
  }, []); // eslint-disable-line react-hooks/exhaustive-deps
  const [ocupado, setOcupado] = useState(false);
  async function salvar(e: React.FormEvent) {
    e.preventDefault();
    if (ocupado) return;
    setErro(''); setOk('');
    setOcupado(true);
    try {
      const p = await salvarPoliticaCancelamento(janela, modo, percentual);
      setJanela(p.janelaGratuitaHoras); setModo(p.modoMulta); setPercentual(p.percentualMulta);
      setOk(t(lang, 'politicaSalva'));
      notify(t(lang, 'politicaSalva'));
    } catch (err) {
      setErro(err instanceof Error ? err.message : 'Não consegui salvar a política.');
    } finally { setOcupado(false); }
  }
  return (
    <div className="card" style={{ marginTop: '1rem' }}>
      <h3>{t(lang, 'politicaCancelamento')}</h3>
      {!podeEditar && <p className="muted">{t(lang, 'somenteGG')}</p>}
      {carregou && (
        <form onSubmit={salvar} className="campo-row">
          <div className="campo">
            <label>{t(lang, 'janelaGratuitaHoras')}</label>
            <input type="number" min={0} max={720} value={janela} disabled={!podeEditar}
              onChange={(e) => setJanela(Math.max(0, Math.min(720, +e.target.value || 0)))} />
          </div>
          <div className="campo">
            <label>{t(lang, 'modoMulta')}</label>
            <select value={modo} disabled={!podeEditar} onChange={(e) => setModo(e.target.value)}>
              <option value="DIARIA">{t(lang, 'modoMultaDiaria')}</option>
              <option value="PERCENTUAL">{t(lang, 'modoMultaPercentual')}</option>
            </select>
          </div>
          {modo === 'PERCENTUAL' && (
            <div className="campo">
              <label>{t(lang, 'percentualMulta')}</label>
              <input type="number" min={1} max={100} value={percentual} disabled={!podeEditar}
                onChange={(e) => setPercentual(Math.max(1, Math.min(100, +e.target.value || 0)))} />
            </div>
          )}
          {podeEditar && (
            <button className="btn btn-gold btn-sm" type="submit" style={{ alignSelf: 'end' }}>{t(lang, 'salvar')}</button>
          )}
        </form>
      )}
      {erro && <p className="msg erro">{erro}</p>}
      {ok && <p className="msg ok">{ok}</p>}
    </div>
  );
}

// ---- Painel gerencial (história 3): KPIs por período com dados reais ----
// ---- das reservas + trilha de auditoria. Só Gerente Geral e Proprietário.
function GerencialTab({ lang, sessao }: { lang: Lang; sessao: Sessao }) {
  const [periodo, setPeriodo] = useState<PeriodoKpi>('hoje');
  const [kpis, setKpis] = useState<Kpis | null>(null);
  const [auditoria, setAuditoria] = useState<Auditoria[]>([]);
  const [erro, setErro] = useState('');
  /** Precificação e cupons: só o Gerente Geral (o Proprietário vê os KPIs e a auditoria). */
  const ehGG = sessao.cargo === 'Gerente Geral';
  const [tentativa, setTentativa] = useState(0);
  const [erroAuditoria, setErroAuditoria] = useState('');
  useEffect(() => {
    let vivo = true;
    setErro('');
    getKpis(periodo).then((k) => { if (vivo) setKpis(k); }).catch((e) => { if (vivo) setErro(e instanceof Error ? e.message : 'Não consegui carregar os KPIs.'); });
    return () => { vivo = false; };
  }, [periodo, tentativa]);
  useEffect(() => {
    listarAuditoria().then(setAuditoria).catch((e) => setErroAuditoria(e instanceof Error ? e.message : 'Não consegui carregar a auditoria.'));
  }, [tentativa]);
  const periodos: { id: PeriodoKpi; label: string }[] = [
    { id: 'hoje', label: t(lang, 'periodoHoje') },
    { id: '7dias', label: t(lang, 'periodo7dias') },
    { id: 'mes', label: t(lang, 'periodoMes') },
  ];
  return (
    <div>
      <div className="filtros" style={{ marginBottom: '1rem' }}>
        {periodos.map((p) => (
          <button key={p.id} className={`chip${periodo === p.id ? ' ativo' : ''}`} onClick={() => setPeriodo(p.id)}>
            {p.label}
          </button>
        ))}
      </div>
      {erro && (
        <p className="msg erro" role="alert">
          {erro}{' '}
          <button type="button" className="link-btn" onClick={() => setTentativa((v) => v + 1)}>Tentar de novo</button>
        </p>
      )}
      {!kpis && !erro && <p className="muted" role="status">{t(lang, 'carregando')}</p>}
      {kpis && (
        <div className="indicadores kpis-3">
          <div className="indicador">
            <small>{t(lang, 'kpiOcupacao')}</small>
            <strong>{kpis.taxaOcupacao}%</strong>
            <span className="muted" style={{ fontSize: '.8rem' }}>
              {kpis.diariasOcupadas}/{kpis.diariasPossiveis} diárias
            </span>
          </div>
          <div className="indicador">
            <small>{t(lang, 'kpiReservasAtivas')}</small>
            <strong>{kpis.reservasAtivas}</strong>
          </div>
          <div className="indicador">
            <small>{t(lang, 'kpiReservasCanceladas')}</small>
            <strong>{kpis.reservasCanceladas}</strong>
          </div>
          <div className="indicador">
            <small>Reservas No-Show</small>
            <strong>{(kpis as Kpis & { reservasNoShow?: number }).reservasNoShow ?? 0}</strong>
          </div>
          <div className="indicador">
            <small>{t(lang, 'kpiReceita')}</small>
            <strong>{BRL(kpis.receita)}</strong>
          </div>
          <div className="indicador">
            <small>{t(lang, 'kpiMultas')}</small>
            <strong>{BRL(kpis.multas)}</strong>
          </div>
          <div className="indicador">
            <small>{t(lang, 'kpiReembolsos')}</small>
            <strong>{BRL(kpis.reembolsos)}</strong>
          </div>
        </div>
      )}
      {ehGG && (
        <section aria-label="Preços e cupons" style={{
          marginTop: '1.6rem', border: '1px solid rgba(11,61,46,.25)', borderRadius: 16,
          padding: '1rem 1.1rem', background: 'rgba(11,61,46,.04)',
        }}>
          <h3 style={{ marginTop: 0, fontFamily: "'Playfair Display', serif" }}>Preços e cupons</h3>
          <PrecificacaoForm lang={lang} />
          <CuponsForm lang={lang} />
        </section>
      )}
      <h3 style={{ marginTop: '1.6rem' }}>{t(lang, 'auditoria')}</h3>
      {erroAuditoria && (
        <p className="msg erro" role="alert">
          {erroAuditoria}{' '}
          <button type="button" className="link-btn" onClick={() => setTentativa((v) => v + 1)}>Tentar de novo</button>
        </p>
      )}
      {!erroAuditoria && auditoria.length === 0 ? (
        <p className="muted">{t(lang, 'auditoriaVazia')}</p>
      ) : (
        <TabelaScroll>
          <thead>
            <tr><th>Data/hora</th><th>Responsável</th><th>Cargo</th><th>Ação</th><th>Entidade</th><th>Antes → Depois</th><th>Detalhes</th></tr>
          </thead>
          <tbody>
            {auditoria.map((a) => (
              <tr key={a.id}>
                <td>{fmtDataHoraBR(a.quando) || '—'}</td>
                <td>{usuarioBonito(a.usuario)}</td>
                <td>{a.cargo}</td>
                <td>{a.acao}</td>
                <td>{a.entidade}</td>
                <td>{a.valorAnterior ? `${a.valorAnterior} → ${a.valorNovo}` : a.valorNovo || '—'}</td>
                <td>{a.detalhes}</td>
              </tr>
            ))}
          </tbody>
        </TabelaScroll>
      )}
    </div>
  );
}

// ---- Precificação dinâmica (lote 2, história 3): só o Gerente Geral ----
function PrecificacaoForm({ lang }: { lang: Lang }) {
  const [prec, setPrec] = useState<Precificacao | null>(null);
  const [ativo, setAtivo] = useState(true);
  const [mult, setMult] = useState('1.20');
  const [temps, setTemps] = useState<Temporada[]>([]);
  const [erro, setErro] = useState('');
  const [msg, setMsg] = useState('');
  const [tentativa, setTentativa] = useState(0);
  const [ocupado, setOcupado] = useState(false);
  useEffect(() => {
    let vivo = true;
    setErro('');
    getPrecificacao().then((p) => {
      if (!vivo) return;
      setPrec(p);
      setAtivo(p.fimSemanaAtivo);
      setMult(String(p.multiplicadorFimSemana).replace('.', ','));
      setTemps(p.temporadas ?? []);
    }).catch((e) => { if (vivo) setErro(e instanceof Error ? e.message : 'Não consegui carregar a precificação.'); });
    return () => { vivo = false; };
  }, [tentativa]);
  async function salvar() {
    if (ocupado) return;
    setErro(''); setMsg('');
    const multNum = parseNumeroBR(mult);
    if (!Number.isFinite(multNum) || multNum < 1 || multNum > 3) { setErro('O multiplicador de fim de semana precisa ficar entre 1 e 3 (ex.: 1,20).'); return; }
    for (const tp of temps) {
      if (!tp.nome.trim()) { setErro('Toda temporada precisa de um nome.'); return; }
      if (!tp.inicio || !tp.fim || tp.fim < tp.inicio) { setErro(`Temporada "${tp.nome}": o fim precisa ser depois do início.`); return; }
      if (!(tp.multiplicador >= 1 && tp.multiplicador <= 3)) { setErro(`Temporada "${tp.nome}": multiplicador entre 1 e 3.`); return; }
    }
    for (let i = 0; i < temps.length; i++) {
      for (let j = i + 1; j < temps.length; j++) {
        if (temps[i].inicio <= temps[j].fim && temps[j].inicio <= temps[i].fim) {
          setErro(`As temporadas "${temps[i].nome}" e "${temps[j].nome}" se sobrepõem — ajuste as datas.`);
          return;
        }
      }
    }
    setOcupado(true);
    try {
      const p = await salvarPrecificacao(ativo, multNum, temps);
      setPrec(p);
      setMsg(t(lang, 'precificacaoSalva'));
    } catch (e) {
      setErro(e instanceof Error ? e.message : 'Não consegui salvar a precificação.');
    } finally { setOcupado(false); }
  }
  function mudarTemp(i: number, campo: keyof Temporada, valor: string | number) {
    setTemps((ts) => ts.map((tp, j) => (j === i ? { ...tp, [campo]: valor } : tp)));
  }
  if (!prec) return erro ? (
    <div role="alert">
      <p className="msg erro">{erro}</p>
      <button type="button" className="btn btn-gold btn-sm" onClick={() => setTentativa((v) => v + 1)}>Tentar de novo</button>
    </div>
  ) : <p className="muted" role="status">{t(lang, 'carregando')}</p>;
  return (
    <div style={{ marginTop: '1.6rem' }}>
      <h3>{t(lang, 'precificacao')}</h3>
      {erro && <p className="msg erro">{erro}</p>}
      {msg && <p className="msg ok">{msg}</p>}
      <div className="campo-row">
        <label className="check-list">
          <input type="checkbox" checked={ativo} onChange={(e) => setAtivo(e.target.checked)} />
          {t(lang, 'fimSemanaAtivo')}
        </label>
        <div className="campo">
          <label>{t(lang, 'multiplicadorFimSemana')}</label>
          <input inputMode="decimal" value={mult} onChange={(e) => setMult(e.target.value)} placeholder="1,20" aria-label={t(lang, 'multiplicadorFimSemana')} />
        </div>
      </div>
      <h4 style={{ marginTop: '1rem' }}>{t(lang, 'temporadas')}</h4>
      {temps.length === 0 && <p className="muted">{t(lang, 'nenhumaTemporada')}</p>}
      {temps.map((tp, i) => (
        <div className="campo-row" key={tp.id ?? `nova-${i}`}>
          <div className="campo">
            <label>{t(lang, 'nomeTemporada')}</label>
            <input value={tp.nome} onChange={(e) => mudarTemp(i, 'nome', e.target.value)} />
          </div>
          <div className="campo">
            <label>{t(lang, 'inicio')} (dd/mm/aaaa)</label>
            <CampoDataBR valorIso={tp.inicio} rotulo={t(lang, 'inicio')} onIso={(iso) => mudarTemp(i, 'inicio', iso)} />
          </div>
          <div className="campo">
            <label>{t(lang, 'fim')} (dd/mm/aaaa)</label>
            <CampoDataBR valorIso={tp.fim} rotulo={t(lang, 'fim')} onIso={(iso) => mudarTemp(i, 'fim', iso)} />
          </div>
          <div className="campo">
            <label>{t(lang, 'multiplicador')}</label>
            <input type="number" min={1} max={3} step={0.05} value={tp.multiplicador} onChange={(e) => mudarTemp(i, 'multiplicador', parseNumeroBR(e.target.value))} />
          </div>
          <button className="btn btn-outline btn-sm" style={{ alignSelf: 'end' }} onClick={() => setTemps((ts) => ts.filter((_, j) => j !== i))}>
            {t(lang, 'remover')}
          </button>
        </div>
      ))}
      <div className="linha" style={{ marginTop: '.6rem' }}>
        <button className="btn btn-outline btn-sm" onClick={() => setTemps((ts) => [...ts, { nome: '', inicio: hojeMais(0), fim: hojeMais(7), multiplicador: 1.5 }])}>
          + {t(lang, 'adicionarTemporada')}
        </button>
        <button className="btn btn-gold btn-sm" disabled={ocupado} onClick={() => void salvar()}>{t(lang, 'salvarPrecificacao')}</button>
      </div>
    </div>
  );
}

// ---- Cupons promocionais (lote 2, história 3): só o Gerente Geral ----
function CuponsForm({ lang }: { lang: Lang }) {
  const [cupons, setCupons] = useState<Cupom[]>([]);
  const [codigo, setCodigo] = useState('');
  const [tipo, setTipo] = useState<'PERCENTUAL' | 'FIXO'>('PERCENTUAL');
  const [valor, setValor] = useState('10');
  const [ini, setIni] = useState(hojeMais(0));
  const [fim, setFim] = useState(hojeMais(30));
  const [limite, setLimite] = useState('');
  const [minimo, setMinimo] = useState('0');
  const [erro, setErro] = useState('');
  const [msg, setMsg] = useState('');
  const carregar = () => listarCupons().then(setCupons).catch((e) => setErro(e instanceof Error ? e.message : ''));
  useEffect(() => { carregar(); }, []); // eslint-disable-line react-hooks/exhaustive-deps
  const [ocupado, setOcupado] = useState(false);
  async function criar() {
    if (ocupado) return;
    setErro(''); setMsg('');
    const valorNum = parseNumeroBR(valor);
    const minimoNum = parseNumeroBR(minimo);
    const limiteNum = limite.trim() ? Number(limite) : null;
    if (!/^[A-Z0-9_-]{3,30}$/.test(codigo.trim().toUpperCase())) { setErro('Código do cupom: 3 a 30 letras/números, sem espaço.'); return; }
    if (!Number.isFinite(valorNum) || valorNum <= 0) { setErro('O valor do cupom precisa ser maior que zero.'); return; }
    if (tipo === 'PERCENTUAL' && valorNum > 100) { setErro('Cupom percentual não pode passar de 100%.'); return; }
    if (!ini || !fim || fim < ini) { setErro('A validade do cupom precisa terminar depois de começar.'); return; }
    if (limiteNum !== null && (!Number.isInteger(limiteNum) || limiteNum < 1)) { setErro('O limite de usos precisa ser 1 ou mais (ou vazio para ilimitado).'); return; }
    if (!Number.isFinite(minimoNum) || minimoNum < 0) { setErro('O valor mínimo não pode ser negativo.'); return; }
    setOcupado(true);
    try {
      await criarCupom({
        codigo: codigo.trim().toUpperCase(), tipo, valor: valorNum,
        validadeInicio: ini, validadeFim: fim,
        limiteUsos: limiteNum, valorMinimo: minimoNum, ativo: true,
      });
      setMsg(t(lang, 'cupomCriado'));
      setCodigo(''); setValor('10'); setLimite(''); setMinimo('0');
      carregar();
    } catch (e) {
      setErro(e instanceof Error ? e.message : 'Não consegui criar o cupom.');
    } finally { setOcupado(false); }
  }
  async function alternar(c: Cupom) {
    setErro('');
    try {
      await atualizarCupom(c.id!, { ...c, ativo: !c.ativo });
      carregar();
    } catch (e) {
      setErro(e instanceof Error ? e.message : 'Não consegui mudar o cupom.');
    }
  }
  async function remover(c: Cupom) {
    setErro('');
    if (!window.confirm(`${t(lang, 'removerCupom')} ${c.codigo}?`)) return;
    try {
      await removerCupom(c.id!);
      carregar();
    } catch (e) {
      setErro(e instanceof Error ? e.message : 'Não consegui remover o cupom.');
    }
  }
  return (
    <div style={{ marginTop: '1.6rem' }}>
      <h3>{t(lang, 'cupons')}</h3>
      {erro && <p className="msg erro">{erro}</p>}
      {msg && <p className="msg ok">{msg}</p>}
      {cupons.length === 0 ? (
        <p className="muted">{t(lang, 'nenhumCupom')}</p>
      ) : (
        <TabelaScroll>
          <thead>
            <tr><th>{t(lang, 'codigo')}</th><th>{t(lang, 'tipo')}</th><th>{t(lang, 'valor')}</th><th>{t(lang, 'validade')}</th><th>{t(lang, 'usos')}</th><th>{t(lang, 'ativo')}</th><th></th></tr>
          </thead>
          <tbody>
            {cupons.map((c) => (
              <tr key={c.id}>
                <td><strong>{c.codigo}</strong></td>
                <td>{c.tipo === 'PERCENTUAL' ? t(lang, 'cupomPercentual') : t(lang, 'cupomFixo')}</td>
                <td>{c.tipo === 'PERCENTUAL' ? `${c.valor}%` : BRL(c.valor)}</td>
                <td>{fmtDataBR(c.validadeInicio)} → {fmtDataBR(c.validadeFim)}</td>
                <td>{c.usos ?? 0}{c.limiteUsos ? ` / ${c.limiteUsos}` : ''}</td>
                <td>{c.ativo ? t(lang, 'sim') : t(lang, 'nao')}</td>
                <td>
                  <button className="btn btn-outline btn-sm" onClick={() => void alternar(c)}>
                    {c.ativo ? t(lang, 'desativar') : t(lang, 'ativar')}
                  </button>{' '}
                  <button className="btn btn-outline btn-sm" onClick={() => void remover(c)}>{t(lang, 'remover')}</button>
                </td>
              </tr>
            ))}
          </tbody>
        </TabelaScroll>
      )}
      <div className="campo-row" style={{ marginTop: '.8rem' }}>
        <div className="campo">
          <label>{t(lang, 'codigo')}</label>
          <input value={codigo} onChange={(e) => setCodigo(e.target.value.toUpperCase())} placeholder="Ex.: BEMVINDO10" />
        </div>
        <div className="campo">
          <label>{t(lang, 'tipo')}</label>
          <select value={tipo} onChange={(e) => setTipo(e.target.value as 'PERCENTUAL' | 'FIXO')}>
            <option value="PERCENTUAL">{t(lang, 'cupomPercentual')}</option>
            <option value="FIXO">{t(lang, 'cupomFixo')}</option>
          </select>
        </div>
        <div className="campo">
          <label>{t(lang, 'valor')}</label>
          <input inputMode="decimal" value={valor} onChange={(e) => setValor(e.target.value)} aria-label={t(lang, 'valor')} />
        </div>
        <div className="campo">
          <label>{t(lang, 'valorMinimo')}</label>
          <input inputMode="decimal" value={minimo} onChange={(e) => setMinimo(e.target.value)} aria-label={t(lang, 'valorMinimo')} />
        </div>
      </div>
      <div className="campo-row">
        <div className="campo">
          <label>{t(lang, 'validadeInicio')} (dd/mm/aaaa)</label>
          <CampoDataBR valorIso={ini} rotulo={t(lang, 'validadeInicio')} onIso={setIni} />
        </div>
        <div className="campo">
          <label>{t(lang, 'validadeFim')} (dd/mm/aaaa)</label>
          <CampoDataBR valorIso={fim} rotulo={t(lang, 'validadeFim')} onIso={setFim} />
        </div>
        <div className="campo">
          <label>{t(lang, 'limiteUsos')}</label>
          <input type="number" min={0} value={limite} onChange={(e) => setLimite(e.target.value)} placeholder="Ilimitado" />
        </div>
        <button className="btn btn-gold btn-sm" style={{ alignSelf: 'end' }} onClick={() => void criar()} disabled={!codigo.trim() || ocupado}>
          {t(lang, 'criarCupom')}
        </button>
      </div>
    </div>
  );
}

// ---- Relatório de Vendas: constantes e helpers (só a visão geral usa) ----

// Cor fixa por tipo de quarto — a mesma na pizza, nas bolhas e nas barras.
const COR_TIPO_QUARTO: Record<string, string> = {
  'Suíte Vista Piscina': '#0b3d2e',
  'Quarto Deluxe': '#22c55e',
  'Suíte Imperial': '#2f9e5f',
  'Suíte Família': '#8fceaa',
};
const TIPOS_QUARTO = ['Suíte Vista Piscina', 'Quarto Deluxe', 'Suíte Imperial', 'Suíte Família'];

const LOCALE_POR_LANG: Record<Lang, string> = { pt: 'pt-BR', en: 'en-US', es: 'es-ES', fr: 'fr-FR', de: 'de-DE' };

const MESES_CURTO = ['jan', 'fev', 'mar', 'abr', 'mai', 'jun', 'jul', 'ago', 'set', 'out', 'nov', 'dez'];
function nomeMesCurto(isoMes: string | undefined) {
  if (!isoMes) return '';
  const m = Number(isoMes.slice(5, 7));
  return MESES_CURTO[m - 1] ?? '';
}

// "+3,4%" / "-2,8%" / "0,0%".
function fmtVariacao(v: number) {
  const s = v.toLocaleString('pt-BR', { minimumFractionDigits: 1, maximumFractionDigits: 1 });
  return v > 0 ? `+${s}%` : `${s}%`;
}
function classeVariacao(v: number) {
  return v > 0.05 ? 'sr-badge alta' : v < -0.05 ? 'sr-badge queda' : 'sr-badge neutro';
}
function fmtPctInteiro(v: number) {
  return `${Math.round(v).toLocaleString('pt-BR')}%`;
}

// Caminho SVG de uma fatia da pizza (centro cx,cy, raio r, ângulos em radianos).
function fatiaPizza(cx: number, cy: number, r: number, a0: number, a1: number) {
  const ponto = (a: number): [number, number] => [cx + r * Math.cos(a), cy + r * Math.sin(a)];
  const [x0, y0] = ponto(a0);
  const [x1, y1] = ponto(a1);
  const grande = a1 - a0 > Math.PI ? 1 : 0;
  return `M ${cx} ${cy} L ${x0.toFixed(2)} ${y0.toFixed(2)} A ${r} ${r} 0 ${grande} 1 ${x1.toFixed(2)} ${y1.toFixed(2)} Z`;
}

// Ícones dos 4 cartões de números (círculo cinza/branco, como na referência).
function IconeSr({ id }: { id: string }) {
  const p = {
    fill: 'none',
    stroke: 'currentColor',
    strokeWidth: 1.8,
    strokeLinecap: 'round' as const,
    strokeLinejoin: 'round' as const,
  };
  const svg = (children: React.ReactNode) => (
    <svg width="20" height="20" viewBox="0 0 24 24" {...p} aria-hidden="true">
      {children}
    </svg>
  );
  switch (id) {
    case 'receita':
      return svg(
        <>
          <rect x="6" y="3" width="12" height="18" rx="2" />
          <path d="M9.5 8h5M9.5 12h5M9.5 16h3" />
        </>,
      );
    case 'lucro':
      return svg(
        <>
          <path d="M4 20V11M10 20V5M16 20v-6" />
          <path d="M2.5 20h19" />
        </>,
      );
    case 'ocupacao':
      return svg(
        <>
          <circle cx="10" cy="8" r="3.4" />
          <path d="M3.5 20c.8-3.2 3.3-5 6.5-5s5.7 1.8 6.5 5" />
          <path d="M18.5 8v5M16 10.5h5" />
        </>,
      );
    case 'reservas':
      return svg(
        <>
          <rect x="3" y="4" width="18" height="17" rx="2" />
          <path d="M16 2v4M8 2v4M3 9.5h18" />
        </>,
      );
    default:
      return null;
  }
}

function iniciais(nome: string) {
  return nome
    .split(' ')
    .filter(Boolean)
    .map((p) => p[0])
    .slice(0, 2)
    .join('')
    .toUpperCase();
}

function IconeAdmin({ id }: { id: string }) {
  const p = {
    fill: 'none',
    stroke: 'currentColor',
    strokeWidth: 1.8,
    strokeLinecap: 'round' as const,
    strokeLinejoin: 'round' as const,
  };
  const svg = (children: React.ReactNode) => (
    <svg width="18" height="18" viewBox="0 0 24 24" {...p} aria-hidden="true">
      {children}
    </svg>
  );
  switch (id) {
    case 'visao':
      return svg(
        <>
          <rect x="3" y="3" width="7" height="7" rx="1.5" />
          <rect x="14" y="3" width="7" height="7" rx="1.5" />
          <rect x="3" y="14" width="7" height="7" rx="1.5" />
          <rect x="14" y="14" width="7" height="7" rx="1.5" />
        </>,
      );
    case 'reservas':
      return svg(
        <>
          <rect x="3" y="4" width="18" height="17" rx="2" />
          <path d="M16 2v4M8 2v4M3 9.5h18" />
        </>,
      );
    case 'alertas':
      return svg(
        <>
          <path d="M18 8a6 6 0 0 0-12 0c0 7-3 9-3 9h18s-3-2-3-9" />
          <path d="M13.7 21a2 2 0 0 1-3.4 0" />
        </>,
      );
    case 'equipe':
      return svg(
        <>
          <circle cx="9" cy="8" r="3.4" />
          <path d="M2.8 20c.8-3.2 3.3-5 6.2-5s5.4 1.8 6.2 5" />
          <circle cx="17" cy="9" r="2.5" />
          <path d="M16.2 15.3c2.5.4 4.4 1.9 5 4.2" />
        </>,
      );
    case 'financeiro':
      return svg(
        <>
          <path d="M4 20V11M10 20V5M16 20v-6" />
          <path d="M2.5 20h19" />
        </>,
      );
    case 'relatorios':
      return svg(
        <>
          <path d="M6 2.5h8l5 5V21.5H6z" />
          <path d="M14 2.5v5.5h5M9 13h6M9 17h6" />
        </>,
      );
    case 'gerencial':
      return svg(
        <>
          <path d="M3 17l5-6 4 3 6-8" />
          <path d="M18 6h3v3" />
        </>,
      );
    case 'chat':
      return svg(
        <path d="M21 11.5a8.38 8.38 0 0 1-.9 3.8 8.5 8.5 0 0 1-7.6 4.7 8.38 8.38 0 0 1-3.8-.9L3 21l1.9-5.7a8.38 8.38 0 0 1-.9-3.8 8.5 8.5 0 0 1 4.7-7.6 8.38 8.38 0 0 1 3.8-.9h.5a8.48 8.48 0 0 1 8 8v.5z" />,
      );
    case 'voltar':
      return svg(<path d="M15 5l-7 7 7 7" />);
    default:
      return null;
  }
}

function ListaUsuarios({ lang }: { lang: Lang }) {
  const [usuarios, setUsuarios] = useState<UsuarioAdmin[]>([]);
  const [filtro, setFiltro] = useState<string>('todos');
  const [erro, setErro] = useState('');
  useEffect(() => {
    listarUsuarios().then(setUsuarios).catch(() => setErro('Não consegui carregar os usuários.'));
  }, []);
  const hospedes = usuarios.filter((u) => u.tipo === 'Hóspede');
  const equipe = usuarios.filter((u) => u.tipo === 'Equipe');
  const cargos = [...new Set(equipe.map((u) => u.cargo))];
  const filtros: { id: string; label: string; n: number }[] = [
    { id: 'todos', label: t(lang, 'todos'), n: usuarios.length },
    { id: 'hospedes', label: t(lang, 'hospedes'), n: hospedes.length },
    { id: 'equipe', label: t(lang, 'equipe'), n: equipe.length },
    ...cargos.map((c) => ({ id: `cargo:${c}`, label: c, n: equipe.filter((u) => u.cargo === c).length })),
  ];
  const visiveis =
    filtro === 'todos' ? usuarios
    : filtro === 'hospedes' ? hospedes
    : filtro === 'equipe' ? equipe
    : usuarios.filter((u) => u.cargo === filtro.slice(6));
  return (
    <div style={{ marginTop: '1.8rem' }}>
      <h3>{t(lang, 'usuarios')}</h3>
      <p className="muted">
        {usuarios.length} contas · {hospedes.length} hóspedes · {equipe.length} da equipe
      </p>
      {erro && <p className="msg erro">{erro}</p>}
      <div className="filtros" style={{ marginTop: '.6rem' }}>
        {filtros.map((f) => (
          <button key={f.id} className={`chip${filtro === f.id ? ' ativo' : ''}`} onClick={() => setFiltro(f.id)}>
            {f.label} ({f.n})
          </button>
        ))}
      </div>
      <TabelaScroll>
        <thead>
          <tr>
            <th>{t(lang, 'nome')}</th><th>{t(lang, 'usuario')}</th><th>{t(lang, 'tipo')}</th>
            <th>{t(lang, 'cargo')}</th><th>{t(lang, 'detalhes')}</th>
          </tr>
        </thead>
        <tbody>
          {visiveis.map((u) => (
            <tr key={u.usuario}>
              <td>{u.nome}</td>
              <td>{usuarioBonito(u.usuario)}</td>
              <td>{u.tipo}</td>
              <td>{u.cargo}</td>
              <td>{u.tipo === 'Equipe' ? u.setor : (u.plano ?? t(lang, 'semPlano'))}</td>
            </tr>
          ))}
          {visiveis.length === 0 && <tr><td colSpan={5} className="muted">Nenhum usuário neste filtro.</td></tr>}
        </tbody>
      </TabelaScroll>
    </div>
  );
}

function ReservasMovimento({ lang, sessao, notify }: { lang: Lang; sessao: Sessao; notify: (m: string) => void }) {
  // O perfil vem do cargo de quem chamou — não há mais seletor de perfil
  // (um usuário do Spa não pode pedir a fila da Recepção).
  const [perfil, setPerfil] = useState('');
  const [linhas, setLinhas] = useState<PainelEquipeLinha[]>([]);
  const [limpezas, setLimpezas] = useState<LimpezaPendente[]>([]);
  const [manutencoes, setManutencoes] = useState<Manutencao[]>([]);
  const [quartoManutencao, setQuartoManutencao] = useState(403);
  const [motivoManutencao, setMotivoManutencao] = useState('');
  const [chegadas, setChegadas] = useState<Movimento[]>([]);
  const [saidas, setSaidas] = useState<Movimento[]>([]);
  const [expandido, setExpandido] = useState<string | null>(null);
  const [erro, setErro] = useState('');
  const [msg, setMsg] = useState('');
  /** Lançamento de consumo e realocação (lote 2, histórias 1 e 2). */
  const [consumoReserva, setConsumoReserva] = useState<PainelEquipeLinha | null>(null);
  const [realocarLinha, setRealocarLinha] = useState<PainelEquipeLinha | null>(null);
  /** Check-out bloqueado por saldo: guarda a reserva para o "Pagar agora". */
  const [saldoBloqueado, setSaldoBloqueado] = useState<{ id: string; mensagem: string } | null>(null);
  const [ocupado, setOcupado] = useState<string | null>(null);

  const carregar = () => {
    painelEquipe().then((p) => {
      setPerfil(p.perfil);
      setLinhas(p.reservas);
      setLimpezas(p.limpezasPendentes ?? []);
      setManutencoes(p.manutencoes ?? []);
    }).catch(() => setErro('Não consegui carregar as reservas.'));
  };
  useEffect(() => { carregar(); }, []); // eslint-disable-line react-hooks/exhaustive-deps
  useEffect(() => {
    chegadasHoje().then(setChegadas).catch(() => undefined);
    saidasHoje().then(setSaidas).catch(() => undefined);
  }, []);

  // A coluna Total só aparece quando o servidor devolve valores — a
  // Camareira e o Spa não veem totais (o backend omite o campo).
  const mostrarTotal = linhas.some((r) => r.total != null);

  const STATUS_ROTULO: Record<string, string> = {
    PAGA: 'Paga', CONCLUIDA: 'Concluída', CANCELADA: 'Cancelada', NO_SHOW: 'No-Show',
    AGUARDANDO_PIX: 'Aguardando Pix', TRAVADA: 'Travada', CHECKIN_BLOQUEADO: 'Check-in bloqueado',
  };
  const badge = (r: PainelEquipeLinha) =>
    r.status === 'PAGA' || r.status === 'CONCLUIDA' ? 'pago'
    : r.status === 'AGUARDANDO_PIX' || r.status === 'TRAVADA' ? 'aguardando'
    : r.status === 'CANCELADA' || r.status === 'NO_SHOW' ? 'info' : 'devendo';
  const label = (r: PainelEquipeLinha) => STATUS_ROTULO[r.status] ?? r.status;

  async function fazerCheckin(id: string) {
    if (ocupado) return;
    if (!window.confirm('Confirmar o check-in desta reserva na recepção?')) return;
    setOcupado(id);
    setErro(''); setMsg('');
    try {
      const r = await checkinRecepcao(id);
      // Alerta de saldo pendente: o valor aparece aqui (o hóspede quita no
      // app ou paga no check-out — o check-out digital cobra o saldo).
      const alertaSaldo = r.saldoRestante > 0
        ? ` Atenção: saldo pendente de ${BRL(r.saldoRestante)} (consumos/pedidos) — quite no app ou pague no check-out.`
        : '';
      setMsg(`Check-in feito.${alertaSaldo}`);
      notify(`Check-in feito.${alertaSaldo}`);
      carregar();
      chegadasHoje().then(setChegadas).catch(() => undefined);
    } catch (e) {
      setErro(e instanceof Error ? e.message : 'Não consegui fazer o check-in.');
    } finally { setOcupado(null); }
  }
  async function fazerCheckout(id: string) {
    if (ocupado) return;
    if (!window.confirm('Confirmar o check-out? O quarto entra em limpeza.')) return;
    setOcupado(id);
    setErro(''); setMsg(''); setSaldoBloqueado(null);
    try {
      // Saldo conferido no extrato (dado), nunca por texto do erro.
      const extrato = await getExtrato(id).catch(() => null);
      if (extrato && extrato.saldoRestante > 0) {
        setSaldoBloqueado({ id, mensagem: `Saldo pendente de ${BRL(extrato.saldoRestante)} — quite antes do check-out.` });
        return;
      }
      await checkoutRecepcao(id);
      setMsg('Check-out feito — o quarto entrou em limpeza.');
      notify('Check-out feito — o quarto entrou em limpeza.');
      carregar();
      saidasHoje().then(setSaidas).catch(() => undefined);
    } catch (e) {
      setErro(e instanceof Error ? e.message : 'Não consegui fazer o check-out.');
    } finally { setOcupado(null); }
  }
  /** Quita o saldo (PIX) e conclui o check-out que estava bloqueado. */
  async function pagarSaldoEConcluir(id: string) {
    if (ocupado) return;
    if (!window.confirm('Gerar/quitar o saldo por PIX e concluir o check-out? Só conclui se o pagamento confirmar.')) return;
    setOcupado(id);
    setErro(''); setMsg('');
    try {
      const r = await quitarSaldo(id, 'PIX');
      // PIX real pendente NÃO é pagamento: não conclui o check-out.
      if (r.saldoRestante > 0 || r.pixCopiaCola) {
        setErro('PIX gerado e aguardando pagamento — o check-out NÃO foi concluído. Peça ao hóspede para pagar e confirme de novo quando o saldo zerar.');
        return;
      }
      await checkoutRecepcao(id);
      setMsg('Saldo quitado e check-out feito — o quarto entrou em limpeza.');
      notify('Saldo quitado e check-out feito.');
      setSaldoBloqueado(null);
      carregar();
      saidasHoje().then(setSaidas).catch(() => undefined);
    } catch (e) {
      setErro(e instanceof Error ? e.message : 'Não consegui quitar o saldo.');
    } finally { setOcupado(null); }
  }
  async function concluir(id: number) {
    if (ocupado) return;
    setOcupado(`limpeza-${id}`);
    setErro(''); setMsg('');
    try {
      await concluirLimpeza(id);
      setMsg(`Limpeza do quarto ${id} concluída.`);
      notify(`Limpeza do quarto ${id} concluída — o quarto voltou a ficar disponível.`);
      carregar();
    } catch (e) {
      setErro(e instanceof Error ? e.message : 'Não consegui marcar a limpeza.');
    } finally { setOcupado(null); }
  }

  /** Quem pode mexer em manutenção: Governança, Recepção e a direção. */
  const setorNorm = normCargo(sessao.setor);
  const ehDirecao = cargoEh(sessao, 'Gerente Geral', 'Proprietário');
  const ehRecepcao = setorNorm === 'recepcao e reservas' || cargoEh(sessao, 'Recepcionista', 'Gerente de Recepção');
  const podeManutencao = setorNorm === 'governanca' || ehRecepcao || ehDirecao;
  /** Quem pode marcar No-Show: Recepção e a direção. */
  const podeNoShow = ehRecepcao || ehDirecao;
  /** Quem pode lançar consumo no fólio: Recepção, Spa, Concierge e a direção.
   *  Casamento normalizado de cargo/setor — "Gerente de Spa" (cargo real)
   *  casa com "Gerente Spa", e todo o setor Spa e Massagem entra. */
  const podeConsumo = ehRecepcao || ehDirecao
    || setorNorm === 'spa e massagem'
    || cargoEh(sessao, 'Concierge', 'Massoterapeuta', 'Gerente Spa', 'Gerente de Spa');
  /** Quem pode realocar hóspede: Recepção e a direção. */
  const podeRealocar = ehRecepcao || ehDirecao;
  const mostrarAcoes = podeNoShow || podeConsumo || podeRealocar;
  const hoje = hojeMais(0);

  async function iniciarManutencaoQuarto() {
    if (ocupado) return;
    if (!quartoManutencao) { setErro('Informe o número do quarto.'); return; }
    if (!motivoManutencao.trim()) { setErro('Informe o motivo da manutenção.'); return; }
    if (!window.confirm(`Colocar o quarto ${quartoManutencao} em manutenção? Ele sai de venda.`)) return;
    setOcupado('manutencao');
    setErro(''); setMsg('');
    try {
      await iniciarManutencao(quartoManutencao, motivoManutencao);
      setMsg(`Quarto ${quartoManutencao} em manutenção — fora de venda.`);
      notify(`Quarto ${quartoManutencao} em manutenção.`);
      setMotivoManutencao('');
      carregar();
    } catch (e) {
      setErro(e instanceof Error ? e.message : 'Não consegui colocar o quarto em manutenção.');
    } finally { setOcupado(null); }
  }
  async function encerrarManutencaoQuarto(numero: number) {
    if (ocupado) return;
    if (!window.confirm(`Encerrar a manutenção do quarto ${numero}? Ele vai para limpeza.`)) return;
    setOcupado(`manut-${numero}`);
    setErro(''); setMsg('');
    try {
      await encerrarManutencao(numero);
      setMsg(`Manutenção do quarto ${numero} encerrada — foi para "Aguardando Limpeza".`);
      notify(`Manutenção do quarto ${numero} encerrada — aguardando limpeza.`);
      carregar();
    } catch (e) {
      setErro(e instanceof Error ? e.message : 'Não consegui encerrar a manutenção.');
    } finally { setOcupado(null); }
  }
  async function fazerNoShow(id: string) {
    if (ocupado) return;
    setErro(''); setMsg('');
    if (!window.confirm(t(lang, 'noShowConfirmar'))) return;
    setOcupado(id);
    try {
      const r = await marcarNoShow(id);
      setMsg(`No-Show registrado — multa de ${BRL(r.multaCancelamento)}, quarto livre.`);
      notify(`No-Show registrado — quarto ${r.quartoNumero} livre.`);
      carregar();
      chegadasHoje().then(setChegadas).catch(() => undefined);
    } catch (e) {
      setErro(e instanceof Error ? e.message : 'Não consegui marcar o No-Show.');
    } finally { setOcupado(null); }
  }

  return (
    <div>
      <p className="muted">Sua fila: <strong>{perfil ? nomeSetorBonito(perfil) : '—'}</strong></p>
      {erro && <p className="msg erro">{erro}</p>}
      {msg && <p className="msg ok">{msg}</p>}
      {saldoBloqueado && (
        <div className="msg erro" style={{ display: 'flex', gap: '.6rem', alignItems: 'center', flexWrap: 'wrap' }}>
          <span>{saldoBloqueado.mensagem}</span>
          <button className="btn btn-gold btn-sm" disabled={!!ocupado} onClick={() => void pagarSaldoEConcluir(saldoBloqueado.id)}>
            {t(lang, 'pagarAgora')}
          </button>
        </div>
      )}
      <TabelaScroll>
        <thead>
          <tr><th>Hóspede</th><th>Quarto</th><th>Período</th><th>Status</th>{mostrarTotal && <th>Total</th>}<th>{t(lang, 'preferencias')}</th>{mostrarAcoes && <th>Ações</th>}</tr>
        </thead>
        <tbody>
          {linhas.map((r) => (
            <Fragment key={r.reservaId}>
              <tr>
                <td><span className="hospede-cel">{r.foto ? <img className="foto-mini" src={r.foto} alt="" /> : null}{r.hospede}</span></td>
                <td>{r.quarto}</td>
                <td>{fmtDataBR(r.checkin)} → {fmtDataBR(r.checkout)}</td>
                <td><span className={`badge ${badge(r)}`}>{label(r)}</span></td>
                {mostrarTotal && <td>{r.total != null ? BRL(r.total) : '—'}</td>}
                <td>
                  {r.preferencias ? (
                    <button
                      className="btn btn-sm btn-outline"
                      onClick={() => setExpandido(expandido === r.reservaId ? null : r.reservaId)}
                    >
                      {expandido === r.reservaId ? t(lang, 'prefsOcultar') : t(lang, 'prefsVer')}
                    </button>
                  ) : (
                    <span className="muted">—</span>
                  )}
                </td>
                {mostrarAcoes && (
                  <td>
                    {r.status === 'PAGA' && !r.checkinFeito
                      && !(r as PainelEquipeLinha & { checkinRecepcaoFeito?: boolean }).checkinRecepcaoFeito
                      && r.checkin < hoje && podeNoShow && (
                      <button className="btn btn-outline btn-sm" disabled={!!ocupado} onClick={() => void fazerNoShow(r.reservaId)}>
                        {t(lang, 'noShow')}
                      </button>
                    )}
                    {podeConsumo && r.pago && (r.checkinFeito
                      || (r as PainelEquipeLinha & { checkinRecepcaoFeito?: boolean }).checkinRecepcaoFeito) && (
                      <button className="btn btn-outline btn-sm" onClick={() => setConsumoReserva(r)}>
                        {t(lang, 'lancarConsumo')}
                      </button>
                    )}
                    {podeRealocar && r.status === 'PAGA' && (
                      <button className="btn btn-outline btn-sm" onClick={() => setRealocarLinha(r)}>
                        {t(lang, 'realocar')}
                      </button>
                    )}
                  </td>
                )}
              </tr>
              {expandido === r.reservaId && r.preferencias && (
                <tr>
                  <td colSpan={(mostrarTotal ? 6 : 5) + (mostrarAcoes ? 1 : 0)}>
                    <PrefsResumo prefs={r.preferencias} lang={lang} />
                  </td>
                </tr>
              )}
            </Fragment>
          ))}
          {linhas.length === 0 && <tr><td colSpan={6 + (mostrarAcoes ? 1 : 0)} className="muted">Nenhuma reserva.</td></tr>}
        </tbody>
      </TabelaScroll>
      <p className="muted" style={{ marginTop: '.5rem' }}>
        Status real da reserva: Paga/Concluída (verde) · Aguardando Pix/Travada (amarelo) ·
        Check-in bloqueado (vermelho) · Cancelada/No-Show (azul).
        {perfil === 'camareira' ? ' Camareira não vê valores financeiros — só os alertas de limpeza.' : ''}
      </p>

      {limpezas.length > 0 && (
        <>
          <h3 style={{ marginTop: '1.6rem' }}>{t(lang, 'limpezasPendentes')}</h3>
          <TabelaScroll>
            <tbody>
              {limpezas.map((l) => (
                <tr key={l.quarto}>
                  <td><strong>Quarto {l.quarto}</strong> · {l.tipo}</td>
                  <td>{l.hospede}</td>
                  <td>{fmtDataHoraBR(l.desde) || '—'}</td>
                  <td>
                    {setorNorm === 'governanca' && (
                      <button className="btn btn-gold btn-sm" disabled={!!ocupado} onClick={() => concluir(l.quarto)}>
                        {t(lang, 'limpezaConcluida')}
                      </button>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </TabelaScroll>
          {setorNorm !== 'governanca' && (
            <p className="muted">Só a Governança marca a limpeza concluída.</p>
          )}
        </>
      )}

      {(manutencoes.length > 0 || podeManutencao) && (
        <>
          <h3 style={{ marginTop: '1.6rem' }}>{t(lang, 'manutencoes')}</h3>
          {manutencoes.length === 0 ? (
            <p className="muted">Nenhum quarto em manutenção.</p>
          ) : (
            <TabelaScroll>
              <tbody>
                {manutencoes.map((m) => (
                  <tr key={m.quarto}>
                    <td><strong>Quarto {m.quarto}</strong> · {m.tipo}</td>
                    <td>{m.motivo || '—'}</td>
                    <td>{fmtDataHoraBR(m.desde) || '—'}</td>
                    <td>{m.por || ''}</td>
                    <td>
                      {podeManutencao && (
                        <button className="btn btn-gold btn-sm" disabled={!!ocupado} onClick={() => void encerrarManutencaoQuarto(m.quarto)}>
                          {t(lang, 'encerrarManutencao')}
                        </button>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </TabelaScroll>
          )}
          {podeManutencao && (
            <div className="campo-row" style={{ marginTop: '.6rem' }}>
              <div className="campo">
                <label>Quarto</label>
                <input type="number" min={301} max={508} value={quartoManutencao}
                  onChange={(e) => setQuartoManutencao(+e.target.value || 0)} />
              </div>
              <div className="campo">
                <label>{t(lang, 'motivoManutencao')}</label>
                <input value={motivoManutencao} onChange={(e) => setMotivoManutencao(e.target.value)}
                  placeholder="Ex.: ar-condicionado" />
              </div>
              <button className="btn btn-gold btn-sm" style={{ alignSelf: 'end' }} onClick={() => void iniciarManutencaoQuarto()}>
                {t(lang, 'iniciarManutencao')}
              </button>
            </div>
          )}
        </>
      )}

      <div className="mov-lado">
        <div>
          <h3 style={{ marginTop: '1.6rem' }}>{t(lang, 'chegadasHoje')}</h3>
          {chegadas.length === 0 ? <p className="muted">Nenhuma chegada hoje.</p> : (
            <TabelaScroll>
              <tbody>
                {chegadas.map((c) => (
                  <tr key={c.reservaId}>
                    <td><strong>{c.hospede}</strong></td>
                    <td>Quarto {c.quarto}</td>
                    <td>{c.horaChegada ? `Chegada prevista ${c.horaChegada}` : ''}</td>
                    <td>{c.checkinFeito || c.checkinRecepcaoFeito ? <span className="badge pago">Check-in feito</span> : (
                      <button className="btn btn-gold btn-sm" disabled={!!ocupado} onClick={() => fazerCheckin(c.reservaId)}>Check-in</button>
                    )}</td>
                  </tr>
                ))}
              </tbody>
            </TabelaScroll>
          )}
        </div>
        <div>
          <h3 style={{ marginTop: '1.6rem' }}>{t(lang, 'saidasHoje')}</h3>
          {saidas.length === 0 ? <p className="muted">Nenhuma saída hoje.</p> : (
            <TabelaScroll>
              <tbody>
                {saidas.map((c) => (
                  <tr key={c.reservaId}>
                    <td><strong>{c.hospede}</strong></td>
                    <td>Quarto {c.quarto}</td>
                    <td>{c.checkoutFeito ? <span className="badge pago">Check-out feito</span> : (
                      <button className="btn btn-gold btn-sm" disabled={!!ocupado} onClick={() => fazerCheckout(c.reservaId)}>Check-out</button>
                    )}</td>
                  </tr>
                ))}
              </tbody>
            </TabelaScroll>
          )}
        </div>
      </div>

      {sessao.podeGerenciarQuartos && <GestaoQuartos lang={lang} sessao={sessao} notify={notify} />}
      {consumoReserva && (
        <ConsumoModal
          lang={lang} sessao={sessao} linha={consumoReserva}
          onFechar={() => setConsumoReserva(null)}
          onFeito={(r) => {
            setConsumoReserva(null);
            setMsg(`${t(lang, 'consumoLancado')} — ${t(lang, 'saldoRestante')}: ${BRL(r.saldoRestante)}`);
            notify(t(lang, 'consumoLancado'));
            carregar();
          }}
        />
      )}
      {realocarLinha && (
        <RealocarModal
          lang={lang} sessao={sessao} linha={realocarLinha}
          onFechar={() => setRealocarLinha(null)}
          onFeito={(r, isenta) => {
            setRealocarLinha(null);
            setMsg(isenta
              ? `${t(lang, 'realocacaoFeita')} — ${t(lang, 'diferencaIsenta')}`
              : `${t(lang, 'realocacaoFeita')} — ${t(lang, 'diferencaPagar')}: ${BRL(r.diferencaPendente)}`);
            notify(t(lang, 'realocacaoFeita'));
            carregar();
          }}
        />
      )}
    </div>
  );
}

// ---- Lançar consumo no fólio (lote 2, história 1): só em reserva hospedada ----
function ConsumoModal({ lang, sessao, linha, onFechar, onFeito }: {
  lang: Lang; sessao: Sessao; linha: PainelEquipeLinha;
  onFechar: () => void; onFeito: (r: Reserva) => void;
}) {
  const setorPadrao = normCargo(sessao.setor) === 'spa e massagem'
    || cargoEh(sessao, 'Massoterapeuta', 'Gerente de Spa', 'Gerente Spa') ? 'Spa'
    : cargoEh(sessao, 'Concierge') ? 'Concierge' : 'Recepção';
  const [descricao, setDescricao] = useState('');
  const [valor, setValor] = useState('');
  const [setor, setSetor] = useState(setorPadrao);
  const [erro, setErro] = useState('');
  const [carregando, setCarregando] = useState(false);
  async function salvar() {
    setErro('');
    const v = parseNumeroBR(valor);
    if (!descricao.trim() || !(v > 0)) { setErro(t(lang, 'consumoInvalido')); return; }
    setCarregando(true);
    try {
      const r = await lancarConsumo(linha.reservaId, descricao.trim(), v, setor);
      onFeito(r);
    } catch (e) {
      setErro(e instanceof Error ? e.message : 'Não consegui lançar o consumo.');
    } finally {
      setCarregando(false);
    }
  }
  return (
    <div className="modal-fundo" onClick={onFechar}>
      <div className="modal" onClick={(e) => e.stopPropagation()} role="dialog" aria-modal="true">
        <h3>{t(lang, 'lancarConsumo')} — {linha.hospede} · Quarto {linha.quarto}</h3>
        <div className="campo">
          <label>{t(lang, 'descricao')}</label>
          <input value={descricao} onChange={(e) => setDescricao(e.target.value)} placeholder="Ex.: Massagem relaxante" />
        </div>
        <div className="campo-row">
          <div className="campo">
            <label>{t(lang, 'valor')}</label>
            <input inputMode="decimal" value={valor} onChange={(e) => setValor(e.target.value)} placeholder="0,00" aria-label={t(lang, 'valor')} />
          </div>
          <div className="campo">
            <label>{t(lang, 'setor')}</label>
            <select value={setor} onChange={(e) => setSetor(e.target.value)}>
              <option value="Recepção">Recepção</option>
              <option value="Spa">Spa</option>
              <option value="Concierge">Concierge</option>
            </select>
          </div>
        </div>
        {erro && <p className="msg erro">{erro}</p>}
        <div className="linha">
          <button className="btn btn-gold" onClick={() => void salvar()} disabled={carregando}>{t(lang, 'lancarConsumo')}</button>
          <button className="btn btn-outline" onClick={onFechar}>{t(lang, 'cancelar')}</button>
        </div>
      </div>
    </div>
  );
}

// ---- Realocar hóspede (lote 2, história 2): só quartos livres e limpos ----
function RealocarModal({ lang, sessao, linha, onFechar, onFeito }: {
  lang: Lang; sessao: Sessao; linha: PainelEquipeLinha;
  onFechar: () => void; onFeito: (r: Reserva, isenta: boolean) => void;
}) {
  const [opcoes, setOpcoes] = useState<RealocacaoOpcao[] | null>(null);
  const [novoQuarto, setNovoQuarto] = useState(0);
  const [isentar, setIsentar] = useState(false);
  const [motivo, setMotivo] = useState('');
  const [erro, setErro] = useState('');
  const [carregando, setCarregando] = useState(false);
  const ehGG = sessao.cargo === 'Gerente Geral';
  useEffect(() => {
    realocacaoOpcoes(linha.reservaId)
      .then((o) => { setOpcoes(o); if (o.length > 0) setNovoQuarto(o[0].numero); })
      .catch((e) => setErro(e instanceof Error ? e.message : ''));
  }, [linha.reservaId]);
  async function confirmar() {
    if (carregando) return;
    setErro('');
    if (!novoQuarto) return;
    if (isentar && !motivo.trim()) { setErro('Para isentar a diferença, informe o motivo.'); return; }
    if (!window.confirm(`Realocar ${linha.hospede} do quarto ${linha.quarto} para o ${novoQuarto}${isentar ? ', isentando a diferença' : ''}?`)) return;
    setCarregando(true);
    try {
      const r = await realocarReserva(linha.reservaId, novoQuarto, isentar, isentar ? motivo : null);
      onFeito(r, isentar);
    } catch (e) {
      setErro(e instanceof Error ? e.message : 'Não consegui realocar.');
    } finally {
      setCarregando(false);
    }
  }
  return (
    <div className="modal-fundo" onClick={onFechar}>
      <div className="modal" onClick={(e) => e.stopPropagation()} role="dialog" aria-modal="true">
        <h3>{t(lang, 'realocar')} — {linha.hospede} · Quarto {linha.quarto} → ?</h3>
        {erro && <p className="msg erro">{erro}</p>}
        {opcoes === null && !erro && <p className="muted">{t(lang, 'carregando')}</p>}
        {opcoes && opcoes.length === 0 && <p className="muted">{t(lang, 'nenhumQuartoLivre')}</p>}
        {opcoes && opcoes.length > 0 && (
          <>
            <div className="campo">
              <label>{t(lang, 'novoQuarto')}</label>
              <select value={novoQuarto} onChange={(e) => setNovoQuarto(+e.target.value)}>
                {opcoes.map((o) => (
                  <option key={o.numero} value={o.numero}>
                    Quarto {o.numero} — {o.nome} · {o.capacidade} hóspedes · {BRL(o.diariaEfetiva ?? o.diaria)}/noite
                  </option>
                ))}
              </select>
            </div>
            <p className="muted">{t(lang, 'realocarAviso')}</p>
            {ehGG && (
              <>
                <label className="check-list">
                  <input type="checkbox" checked={isentar} onChange={(e) => setIsentar(e.target.checked)} />
                  {t(lang, 'isentarDiferenca')}
                </label>
                {isentar && (
                  <div className="campo">
                    <label>{t(lang, 'motivo')}</label>
                    <input value={motivo} onChange={(e) => setMotivo(e.target.value)} placeholder="Ex.: ar-condicionado quebrou" />
                  </div>
                )}
              </>
            )}
            <div className="linha">
              <button className="btn btn-gold" onClick={() => void confirmar()} disabled={carregando || (isentar && !motivo.trim())}>{t(lang, 'confirmarRealocacao')}</button>
              <button className="btn btn-outline" onClick={onFechar}>{t(lang, 'cancelar')}</button>
            </div>
          </>
        )}
      </div>
    </div>
  );
}

function GestaoQuartos({ lang, sessao, notify }: { lang: Lang; sessao: Sessao; notify: (m: string) => void }) {
  const [quartos, setQuartos] = useState<Quarto[]>([]);
  const [erro, setErro] = useState('');
  const [editando, setEditando] = useState<Quarto | null>(null);
  const [novo, setNovo] = useState<Partial<Quarto>>({ numero: 0, tipo: 'Quarto Deluxe', nome: 'Quarto Deluxe', descricao: '', vista: 'Jardim', capacidade: 2, metragemM2: 32, diaria: 500, foto: '' });
  // Só o Gerente Geral cria quarto e muda a diária; os outros 3 cargos
  // que gerenciam quartos editam só nome, tipo, vista e descrição.
  const podeEditarDiaria = !!sessao.podeEditarDiaria;
  const carregar = () => listarQuartos().then(setQuartos).catch(() => undefined);
  useEffect(() => { carregar(); }, []); // eslint-disable-line react-hooks/exhaustive-deps

  const [ocupado, setOcupado] = useState(false);
  const validarQuarto = (q: Partial<Quarto>): string | null => {
    if (!q.numero || !Number.isInteger(q.numero) || q.numero < 100 || q.numero > 9999) return 'Número do quarto inválido (ex.: 402).';
    if (!q.tipo?.trim() || !q.nome?.trim()) return 'Informe tipo e nome do quarto.';
    if (!q.capacidade || q.capacidade < 1 || q.capacidade > 20) return 'Capacidade precisa ficar entre 1 e 20 hóspedes.';
    if (!q.metragemM2 || q.metragemM2 <= 0) return 'Metragem precisa ser maior que zero.';
    if (!q.diaria || !(q.diaria > 0)) return 'A diária precisa ser maior que zero.';
    return null;
  };
  async function salvarNovo(e: React.FormEvent) {
    e.preventDefault();
    if (ocupado) return;
    setErro('');
    const problema = validarQuarto(novo);
    if (problema) { setErro(problema); return; }
    if (quartos.some((q) => q.numero === novo.numero)) { setErro(`Já existe o quarto ${novo.numero}.`); return; }
    setOcupado(true);
    try {
      await criarQuarto(novo);
      notify(`Quarto ${novo.numero} adicionado.`);
      carregar();
    } catch (err) {
      setErro(err instanceof Error ? err.message : 'Não consegui adicionar o quarto.');
    } finally { setOcupado(false); }
  }
  async function salvarEdicao(e: React.FormEvent) {
    e.preventDefault();
    if (!editando || ocupado) return;
    setErro('');
    const problema = validarQuarto(editando);
    if (problema) { setErro(problema); return; }
    setOcupado(true);
    try {
      await atualizarQuarto(editando.numero, editando);
      notify(`Quarto ${editando.numero} atualizado.`);
      setEditando(null);
      carregar();
    } catch (err) {
      setErro(err instanceof Error ? err.message : 'Não consegui salvar o quarto.');
    } finally { setOcupado(false); }
  }

  return (
    <div style={{ marginTop: '1.8rem' }}>
      <h3>{t(lang, 'quartosDoHotel')}</h3>
      <div className="quartos-lado">
        <div>
          <TabelaScroll>
            <thead><tr><th>Nº</th><th>Tipo</th><th>Vista</th><th>Diária</th><th></th></tr></thead>
            <tbody>
              {quartos.map((q) => (
                <tr key={q.numero}>
                  <td>{q.numero}</td><td>{q.tipo}</td><td>{q.vista}</td>
                  <td>
                    {q.descontoPercentual ? (
                      <><s className="muted">{BRL(q.diaria)}</s> {BRL(q.diariaEfetiva ?? q.diaria)}</>
                    ) : BRL(q.diariaEfetiva ?? q.diaria)}
                  </td>
                  <td style={{ whiteSpace: 'nowrap' }}>
                    <button className="btn btn-outline btn-sm" onClick={() => setEditando(q)}>{t(lang, 'editar')}</button>{' '}
                    <button
                      className="btn btn-outline btn-sm"
                      onClick={async () => {
                        if (!window.confirm(`Remover o quarto ${q.numero}?`)) return;
                        try { await removerQuarto(q.numero); notify(`Quarto ${q.numero} removido.`); carregar(); }
                        catch (err) { setErro(err instanceof Error ? err.message : 'Não consegui remover.'); }
                      }}
                    >
                      {t(lang, 'remover')}
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </TabelaScroll>
        </div>

        {podeEditarDiaria ? (
          <form onSubmit={salvarNovo} className="card" style={{ marginTop: 0 }}>
            <h3>{t(lang, 'adicionarQuarto')}</h3>
            <div className="campo-row">
              <div className="campo"><label>Número</label><input type="number" value={novo.numero || ''} onChange={(e) => setNovo({ ...novo, numero: +e.target.value })} required /></div>
              <div className="campo"><label>Tipo</label><input value={novo.tipo} onChange={(e) => setNovo({ ...novo, tipo: e.target.value })} /></div>
            </div>
            <div className="campo-row">
              <div className="campo"><label>Nome</label><input value={novo.nome} onChange={(e) => setNovo({ ...novo, nome: e.target.value })} /></div>
              <div className="campo"><label>Vista</label><input value={novo.vista} onChange={(e) => setNovo({ ...novo, vista: e.target.value })} /></div>
            </div>
            <div className="campo-row">
              <div className="campo"><label>Capacidade</label><input type="number" value={novo.capacidade} onChange={(e) => setNovo({ ...novo, capacidade: +e.target.value })} /></div>
              <div className="campo"><label>Metragem (m²)</label><input type="number" value={novo.metragemM2} onChange={(e) => setNovo({ ...novo, metragemM2: +e.target.value })} /></div>
            </div>
            <div className="campo-row">
              <div className="campo"><label>Diária (R$)</label><input type="number" value={novo.diaria} onChange={(e) => setNovo({ ...novo, diaria: +e.target.value })} /></div>
              <div className="campo"><label>Foto (URL)</label><input value={novo.foto} onChange={(e) => setNovo({ ...novo, foto: e.target.value })} placeholder="https://…" /></div>
            </div>
            <button className="btn btn-gold btn-sm" type="submit" disabled={ocupado}>{t(lang, 'adicionarQuarto')}</button>
            {erro && <p className="msg erro">{erro}</p>}
          </form>
        ) : (
          <p className="muted">Só o Gerente Geral adiciona quartos novos.</p>
        )}
      </div>

      {editando && (
        <form onSubmit={salvarEdicao} className="card" style={{ marginTop: '1rem' }}>
          <h3>Editar quarto {editando.numero}</h3>
          <div className="campo-row">
            <div className="campo"><label>Tipo</label><input value={editando.tipo} onChange={(e) => setEditando({ ...editando, tipo: e.target.value })} /></div>
            <div className="campo"><label>Nome</label><input value={editando.nome} onChange={(e) => setEditando({ ...editando, nome: e.target.value })} /></div>
          </div>
          <div className="campo"><label>Descrição</label><input value={editando.descricao} onChange={(e) => setEditando({ ...editando, descricao: e.target.value })} /></div>
          <div className="campo-row">
            <div className="campo"><label>Vista</label><input value={editando.vista} onChange={(e) => setEditando({ ...editando, vista: e.target.value })} /></div>
            <div className="campo">
              <label>Diária (R$){podeEditarDiaria ? '' : ' — só o Gerente Geral muda'}</label>
              <input
                type="number" value={editando.diaria}
                disabled={!podeEditarDiaria}
                onChange={(e) => setEditando({ ...editando, diaria: +e.target.value })}
              />
            </div>
          </div>
          <div className="linha">
            <button className="btn btn-gold btn-sm" type="submit" disabled={ocupado}>{t(lang, 'salvar')}</button>
            <button className="btn btn-outline btn-sm" type="button" onClick={() => setEditando(null)}>{t(lang, 'cancelar')}</button>
          </div>
        </form>
      )}
    </div>
  );
}
