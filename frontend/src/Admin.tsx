import { Fragment, useEffect, useRef, useState } from 'react';
import {
  BRL, alterarDatas, aplicarDesconto, atualizarCupom, atualizarQuarto, buscarReserva, chegadasHoje, checkinRecepcao, checkoutRecepcao, concluirLimpeza,
  cpfValido, criarCupom, criarQuarto, criarReserva, encerrarManutencao, erroFotoArquivo, exportarDados, gerarPix, getExtrato, getKpis,
  getNotificacoes, getOcupacao, getPoliticaCancelamento, getPrecificacao,
  hojeMais, iniciarManutencao, lancarConsumo, listarAuditoria, listarCupons, listarFrigobar, listarQuartos, listarUsuarios,
  marcarNoShow, marcarNotificacoesLidas, numeroSeguro, papeisEquipe, parseNumeroBR, precoNoites,
  meuCanalChat, meuPainel, painelAdmin, painelEquipe, quartosLivres, quitarSaldo, realocarReserva, realocacaoOpcoes, removerCupom, removerQuarto,
  saidasHoje, salvarPainelAdmin, salvarPoliticaCancelamento, salvarPrecificacao, simularPixPago,
  type Auditoria, type Cupom, type Kpis, type LimpezaPendente, type Manutencao, type Ocupacao, type PainelEquipeLinha,
  type PapelEquipe, type PeriodoKpi, type Precificacao, type Quarto, type RealocacaoOpcao, type Reserva, type Sessao, type Temporada, type UsuarioAdmin,
} from './api';
import './gestao.css';
import type { Lang } from './i18n';
import { t } from './i18n';
import { PrefsResumo, usuarioBonito } from './componentesCompartilhados';
import { ChatEquipe } from './ChatAoVivo';

// As seções da gestão (§64) são o tipo SecaoGestao, definido abaixo.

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

// ============================================================
// §64 — Gestão nova (azul-marinho + bege, igual às referências):
// menu lateral completo, Resumo do dia, 30 seções funcionais com
// dados reais das APIs existentes. O site do hóspede não muda.
// ============================================================
type SecaoGestao =
  | 'resumo' | 'painel' | 'chegadas' | 'previsao' | 'mapa' | 'reservas' | 'risco'
  | 'hospedes' | 'balcao' | 'quartos' | 'atendimento' | 'agendamentos' | 'pacotes'
  | 'estoque' | 'escala' | 'governanca' | 'manutencao' | 'rh' | 'financeiro'
  | 'gerencia' | 'usuarios' | 'organograma' | 'alertas' | 'proprietario'
  | 'auditoria' | 'reservas-avancado' | 'quartos-governanca' | 'relatorios'
  | 'modulos' | 'configuracoes';

type IdiomaMenu = 'pt' | 'en' | 'es';

interface ItemMenu { id: SecaoGestao; pt: string; en: string; es: string; sub: string }
const MENU_GESTAO: ItemMenu[] = [
  { id: 'resumo', pt: 'Resumo do dia', en: 'Day summary', es: 'Resumen del día', sub: 'Chegadas, saídas, ocupação, receita, risco de no-show e limpeza pendente numa tela só' },
  { id: 'painel', pt: 'Painel', en: 'Dashboard', es: 'Panel', sub: 'Ocupação, distribuição e gráficos com os dados reais do hotel' },
  { id: 'chegadas', pt: 'Chegadas de hoje', en: "Today's arrivals", es: 'Llegadas de hoy', sub: 'Quem chega hoje, com as preferências do hóspede' },
  { id: 'previsao', pt: 'Previsão', en: 'Forecast', es: 'Previsión', sub: 'Ocupação e receita prevista dos próximos 30/90 dias' },
  { id: 'mapa', pt: 'Mapa de ocupação', en: 'Occupancy map', es: 'Mapa de ocupación', sub: 'Quartos × dias e blocos coloridos por andar' },
  { id: 'reservas', pt: 'Reservas', en: 'Bookings', es: 'Reservas', sub: 'Fila de reservas, movimento, limpezas e manutenções' },
  { id: 'risco', pt: 'Risco / no-show', en: 'Risk / no-show', es: 'Riesgo / no-show', sub: 'Reservas com risco de cancelamento ou no-show' },
  { id: 'hospedes', pt: 'Hóspedes', en: 'Guests', es: 'Huéspedes', sub: 'Busca por nome, CPF ou passaporte e perfil recorrente' },
  { id: 'balcao', pt: 'Balcão rápido', en: 'Quick desk', es: 'Mostrador rápido', sub: 'Check-in, check-out, nova reserva e pagamento no balcão' },
  { id: 'quartos', pt: 'Quartos', en: 'Rooms', es: 'Habitaciones', sub: 'Blocos por andar e gestão dos quartos' },
  { id: 'atendimento', pt: 'Atendimento', en: 'Guest chat', es: 'Atención', sub: 'Chat ao vivo com os hóspedes' },
  { id: 'agendamentos', pt: 'Agendamentos', en: 'Appointments', es: 'Citas', sub: 'Spa, transfer e café das reservas' },
  { id: 'pacotes', pt: 'Pacotes & cupons', en: 'Packages & coupons', es: 'Paquetes y cupones', sub: 'Cupons promocionais e precificação' },
  { id: 'estoque', pt: 'Estoque', en: 'Stock', es: 'Inventario', sub: 'Frigobar e minibar com reposição inteligente' },
  { id: 'escala', pt: 'Escala', en: 'Shifts', es: 'Turnos', sub: 'Equipe por setor e turno' },
  { id: 'governanca', pt: 'Governança', en: 'Housekeeping', es: 'Gobernanza', sub: 'Limpezas pendentes e rota inteligente de limpeza' },
  { id: 'manutencao', pt: 'Manutenção', en: 'Maintenance', es: 'Mantenimiento', sub: 'Chamados — urgente bloqueia o quarto' },
  { id: 'rh', pt: 'RH', en: 'HR', es: 'RR. HH.', sub: 'Equipe, cargos e aniversariantes' },
  { id: 'financeiro', pt: 'Financeiro & Fiscal', en: 'Finance & tax', es: 'Finanzas y fiscal', sub: 'Caixa por turno, fatura interna e night audit' },
  { id: 'gerencia', pt: 'Gerência', en: 'Management', es: 'Gerencia', sub: 'KPIs por período e auditoria' },
  { id: 'usuarios', pt: 'Usuários', en: 'Users', es: 'Usuarios', sub: 'Contas de hóspedes e da equipe' },
  { id: 'organograma', pt: 'Organograma', en: 'Org chart', es: 'Organigrama', sub: 'Hierarquia dos cargos do hotel' },
  { id: 'alertas', pt: 'Alertas', en: 'Alerts', es: 'Alertas', sub: 'Alertas automáticos e notificações' },
  { id: 'proprietario', pt: 'Proprietário', en: 'Owner', es: 'Propietario', sub: 'Visão do dono com os números-chave' },
  { id: 'auditoria', pt: 'Auditoria & Segurança', en: 'Audit & security', es: 'Auditoría y seguridad', sub: 'Log de auditoria, sessão, 2FA e LGPD' },
  { id: 'reservas-avancado', pt: 'Reservas avançado', en: 'Advanced bookings', es: 'Reservas avanzado', sub: 'Alteração com prévia, documento no check-in e achados e perdidos' },
  { id: 'quartos-governanca', pt: 'Quartos & Governança+', en: 'Rooms & housekeeping+', es: 'Habitaciones y gobernanza+', sub: 'Visão combinada de quartos e limpeza' },
  { id: 'relatorios', pt: 'Relatórios & BI', en: 'Reports & BI', es: 'Informes y BI', sub: 'Relatórios exportáveis em CSV' },
  { id: 'modulos', pt: 'Módulos de gestão', en: 'Management modules', es: 'Módulos de gestión', sub: 'Atalhos para todos os módulos e atalhos de teclado' },
  { id: 'configuracoes', pt: 'Configurações', en: 'Settings', es: 'Configuración', sub: 'Política de cancelamento, preços e regras do hotel' },
];

/**
 * §65 — cada cargo vê só a sua parte da gestão. A lista oficial vem do
 * backend na sessão (secoesGestao); este mapa é o mesmo desenho como
 * reserva para sessão antiga sem o campo. Proprietário, Administrador
 * e Gerente Geral veem as 30; o piscineiro só a parte dele.
 */
function secoesDoCargo(sessao: Sessao): SecaoGestao[] {
  const doBackend = (sessao.secoesGestao ?? [])
    .filter((s): s is SecaoGestao => MENU_GESTAO.some((m) => m.id === s));
  if (doBackend.length > 0) return doBackend;
  const c = normCargo(sessao.cargo);
  const mapa: Record<string, SecaoGestao[]> = {
    proprietario: MENU_GESTAO.map((m) => m.id),
    administrador: MENU_GESTAO.map((m) => m.id),
    'gerente geral': MENU_GESTAO.map((m) => m.id),
    'gerente operacoes': ['resumo', 'painel', 'chegadas', 'previsao', 'mapa', 'reservas', 'risco', 'hospedes', 'quartos', 'agendamentos', 'estoque', 'escala', 'governanca', 'manutencao', 'rh', 'organograma', 'alertas', 'quartos-governanca', 'relatorios', 'modulos', 'configuracoes'],
    'gerente recepcao': ['resumo', 'chegadas', 'mapa', 'reservas', 'risco', 'hospedes', 'balcao', 'quartos', 'atendimento', 'agendamentos', 'pacotes', 'escala', 'governanca', 'manutencao', 'organograma', 'alertas', 'reservas-avancado', 'quartos-governanca', 'relatorios', 'modulos'],
    recepcionista: ['resumo', 'chegadas', 'mapa', 'reservas', 'risco', 'hospedes', 'balcao', 'quartos', 'atendimento', 'agendamentos', 'pacotes', 'escala', 'governanca', 'manutencao', 'organograma', 'alertas', 'reservas-avancado', 'quartos-governanca', 'relatorios', 'modulos'],
    telefonista: ['resumo', 'chegadas', 'reservas', 'hospedes', 'atendimento', 'escala', 'organograma', 'alertas', 'modulos'],
    concierge: ['resumo', 'chegadas', 'hospedes', 'atendimento', 'agendamentos', 'escala', 'organograma', 'alertas', 'modulos'],
    mensageiro: ['chegadas', 'escala', 'organograma', 'alertas', 'modulos'],
    governanta: ['resumo', 'mapa', 'quartos', 'estoque', 'escala', 'governanca', 'manutencao', 'organograma', 'alertas', 'quartos-governanca', 'modulos'],
    camareira: ['governanca', 'quartos-governanca', 'escala', 'organograma', 'alertas', 'modulos'],
    'auxiliar limpeza': ['governanca', 'quartos-governanca', 'escala', 'organograma', 'alertas', 'modulos'],
    'encarregado lavanderia': ['governanca', 'quartos-governanca', 'escala', 'organograma', 'alertas', 'modulos'],
    'gerente a&b': ['resumo', 'atendimento', 'agendamentos', 'estoque', 'escala', 'organograma', 'alertas', 'relatorios', 'modulos'],
    'chef cozinha': ['agendamentos', 'estoque', 'escala', 'organograma', 'alertas', 'modulos'],
    cozinheiro: ['atendimento', 'agendamentos', 'estoque', 'escala', 'organograma', 'alertas', 'modulos'],
    garcom: ['atendimento', 'agendamentos', 'estoque', 'escala', 'organograma', 'alertas', 'modulos'],
    barman: ['atendimento', 'agendamentos', 'estoque', 'escala', 'organograma', 'alertas', 'modulos'],
    'gerente spa': ['resumo', 'atendimento', 'agendamentos', 'pacotes', 'estoque', 'escala', 'organograma', 'alertas', 'relatorios', 'modulos'],
    massoterapeuta: ['atendimento', 'agendamentos', 'escala', 'organograma', 'alertas', 'modulos'],
    esteticista: ['atendimento', 'agendamentos', 'escala', 'organograma', 'alertas', 'modulos'],
    'recepcionista spa': ['atendimento', 'agendamentos', 'escala', 'organograma', 'alertas', 'modulos'],
    'gerente financeiro': ['resumo', 'painel', 'previsao', 'mapa', 'reservas', 'risco', 'hospedes', 'pacotes', 'estoque', 'escala', 'organograma', 'alertas', 'financeiro', 'gerencia', 'relatorios', 'modulos', 'configuracoes'],
    financeiro: ['resumo', 'painel', 'previsao', 'reservas', 'risco', 'escala', 'organograma', 'alertas', 'financeiro', 'relatorios', 'modulos', 'configuracoes'],
    contador: ['resumo', 'painel', 'previsao', 'reservas', 'risco', 'escala', 'organograma', 'alertas', 'financeiro', 'relatorios', 'modulos', 'configuracoes'],
    'analista compras': ['estoque', 'escala', 'organograma', 'alertas', 'relatorios', 'modulos'],
    rh: ['escala', 'rh', 'organograma', 'alertas', 'relatorios', 'modulos'],
    'gerente manutencao': ['resumo', 'mapa', 'quartos', 'estoque', 'escala', 'governanca', 'manutencao', 'organograma', 'alertas', 'quartos-governanca', 'relatorios', 'modulos'],
    'tecnico manutencao': ['mapa', 'quartos', 'escala', 'manutencao', 'organograma', 'alertas', 'modulos'],
    'piscineiro / jardineiro': ['escala', 'manutencao', 'organograma', 'alertas', 'modulos'],
    piscineiro: ['escala', 'manutencao', 'organograma', 'alertas', 'modulos'],
    'chefe seguranca': ['resumo', 'mapa', 'quartos', 'escala', 'organograma', 'alertas', 'auditoria', 'relatorios', 'modulos'],
    vigilante: ['escala', 'organograma', 'alertas', 'modulos'],
    'instrutor academia': ['agendamentos', 'escala', 'organograma', 'alertas', 'modulos'],
    recreacionista: ['agendamentos', 'escala', 'organograma', 'alertas', 'modulos'],
  };
  return mapa[c] ?? ['escala', 'organograma', 'alertas', 'modulos'];
}

/** Ícones de linha do menu (mesmo traço das referências). */
function IconeGestao({ id, tamanho = 19 }: { id: string; tamanho?: number }) {
  const p = {
    fill: 'none', stroke: 'currentColor', strokeWidth: 1.8,
    strokeLinecap: 'round' as const, strokeLinejoin: 'round' as const,
  };
  const svg = (children: React.ReactNode) => (
    <svg width={tamanho} height={tamanho} viewBox="0 0 24 24" {...p} aria-hidden="true">{children}</svg>
  );
  switch (id) {
    case 'resumo': return svg(<><path d="M12 3v3M12 18v3M3 12h3M18 12h3M5.6 5.6l2.1 2.1M16.3 16.3l2.1 2.1M18.4 5.6l-2.1 2.1M7.7 16.3l-2.1 2.1" /><circle cx="12" cy="12" r="3.2" /></>);
    case 'painel': return svg(<><rect x="3" y="3" width="7" height="7" rx="1.5" /><rect x="14" y="3" width="7" height="7" rx="1.5" /><rect x="3" y="14" width="7" height="7" rx="1.5" /><rect x="14" y="14" width="7" height="7" rx="1.5" /></>);
    case 'chegadas': return svg(<><circle cx="8" cy="15" r="4.5" /><path d="M11.2 11.8 20 3M16.5 6.5l3 3M13.8 9.2l2.2 2.2" /></>);
    case 'previsao': return svg(<><path d="M3 17l5-6 4 3 6-8" /><path d="M18 6h3v3" /></>);
    case 'mapa': return svg(<><path d="M9 4 3 6v14l6-2 6 2 6-2V4l-6 2-6-2Z" /><path d="M9 4v14M15 6v14" /></>);
    case 'reservas': return svg(<><path d="M8 6h13M8 12h13M8 18h13" /><path d="M3.5 6h.01M3.5 12h.01M3.5 18h.01" strokeWidth={2.6} /></>);
    case 'risco': return svg(<><path d="M12 3.5 22 20H2Z" /><path d="M12 10v4.5M12 17.4h.01" strokeWidth={2.2} /></>);
    case 'hospedes': return svg(<><circle cx="9" cy="8" r="3.4" /><path d="M2.8 20c.8-3.2 3.3-5 6.2-5s5.4 1.8 6.2 5" /><circle cx="17" cy="9" r="2.5" /><path d="M16.2 15.3c2.5.4 4.4 1.9 5 4.2" /></>);
    case 'balcao': return svg(<><rect x="2.5" y="7" width="19" height="13" rx="2.5" /><path d="M8 7V5.5A2.5 2.5 0 0 1 10.5 3h3A2.5 2.5 0 0 1 16 5.5V7M2.5 13h19" /></>);
    case 'quartos': return svg(<><path d="M3 18v-7a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2v7" /><path d="M3 18h18M3 21v-3M21 21v-3" /><circle cx="7.5" cy="12" r="1.6" /></>);
    case 'atendimento': return svg(<><path d="M18 8a6 6 0 0 0-12 0c0 7-3 9-3 9h18s-3-2-3-9" /><path d="M13.7 21a2 2 0 0 1-3.4 0" /></>);
    case 'agendamentos': return svg(<><path d="M12 3l1.7 4.6L18 9.2l-4.3 1.6L12 15.4l-1.7-4.6L6 9.2l4.3-1.6Z" /><path d="M19 15l.8 2.2L22 18l-2.2.8L19 21l-.8-2.2L16 18l2.2-.8Z" /></>);
    case 'pacotes': return svg(<><rect x="2.5" y="7" width="19" height="13" rx="2.5" /><path d="M8 7V5.5A2.5 2.5 0 0 1 10.5 3h3A2.5 2.5 0 0 1 16 5.5V7" /></>);
    case 'estoque': return svg(<><path d="M9 6h12M9 12h12M9 18h12" /><path d="M4 6h.01M4 12h.01M4 18h.01" strokeWidth={2.6} /></>);
    case 'escala': return svg(<><rect x="3" y="4.5" width="18" height="16.5" rx="2" /><path d="M16 2.5v4M8 2.5v4M3 10h18" /></>);
    case 'governanca': return svg(<><path d="M12 3l1.7 4.6L18 9.2l-4.3 1.6L12 15.4l-1.7-4.6L6 9.2l4.3-1.6Z" /><path d="M5 16l.7 1.8L7.5 18.5l-1.8.7L5 21l-.7-1.8L2.5 18.5l1.8-.7Z" /></>);
    case 'manutencao': return svg(<path d="M14.7 6.3a4.5 4.5 0 0 0-6 6L3 18l3 3 5.7-5.7a4.5 4.5 0 0 0 6-6L14 13l-3-3 3.7-3.7Z" />);
    case 'rh': return svg(<><circle cx="9" cy="8" r="3.4" /><path d="M2.8 20c.8-3.2 3.3-5 6.2-5s5.4 1.8 6.2 5" /><path d="M17.5 11.5 19 13l3-3.5" /></>);
    case 'financeiro': return svg(<><rect x="2.5" y="6" width="19" height="13" rx="2.5" /><path d="M2.5 10h19M6 15h4" /></>);
    case 'gerencia': return svg(<><rect x="2.5" y="7" width="19" height="13" rx="2.5" /><path d="M8 7V5.5A2.5 2.5 0 0 1 10.5 3h3A2.5 2.5 0 0 1 16 5.5V7M2.5 13h19" /></>);
    case 'usuarios': return svg(<><circle cx="9" cy="8" r="3.4" /><path d="M2.8 20c.8-3.2 3.3-5 6.2-5s5.4 1.8 6.2 5" /><circle cx="17" cy="9" r="2.5" /><path d="M16.2 15.3c2.5.4 4.4 1.9 5 4.2" /></>);
    case 'organograma': return svg(<><path d="M4 21V5a2 2 0 0 1 2-2h8a2 2 0 0 1 2 2v16M2 21h20" /><path d="M8 7h2M8 11h2M8 15h2M12 7h1M12 11h1M12 15h1" /></>);
    case 'alertas': return svg(<><path d="M18 8a6 6 0 0 0-12 0c0 7-3 9-3 9h18s-3-2-3-9" /><path d="M13.7 21a2 2 0 0 1-3.4 0" /></>);
    case 'proprietario': return svg(<path d="M12 3l7 3v5c0 4.6-3 8.4-7 10-4-1.6-7-5.4-7-10V6Z" />);
    case 'auditoria': return svg(<><path d="M12 3l7 3v5c0 4.6-3 8.4-7 10-4-1.6-7-5.4-7-10V6Z" /><path d="m9 11.5 2.2 2.2L15.5 9.5" /></>);
    case 'reservas-avancado': return svg(<><circle cx="8" cy="15" r="4.5" /><path d="M11.2 11.8 20 3M16.5 6.5l3 3" /></>);
    case 'quartos-governanca': return svg(<><path d="M3 18v-7a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2v7" /><path d="M3 18h18M3 21v-3M21 21v-3" /></>);
    case 'relatorios': return svg(<><path d="M4 20V10M10 20V4M16 20v-8M22 20H2" /></>);
    case 'modulos': return svg(<><rect x="3" y="3" width="7" height="7" rx="1.5" /><rect x="14" y="3" width="7" height="7" rx="1.5" /><rect x="3" y="14" width="7" height="7" rx="1.5" /><rect x="14" y="14" width="7" height="7" rx="1.5" /></>);
    case 'configuracoes': return svg(<><circle cx="12" cy="12" r="3.2" /><path d="M12 2.8v3M12 18.2v3M2.8 12h3M18.2 12h3M5.5 5.5l2.1 2.1M16.4 16.4l2.1 2.1M18.5 5.5l-2.1 2.1M7.6 16.4l-2.1 2.1" /></>);
    case 'lua': return svg(<path d="M21 12.8A9 9 0 1 1 11.2 3a7 7 0 0 0 9.8 9.8Z" />);
    case 'sol': return svg(<><circle cx="12" cy="12" r="4" /><path d="M12 2.8v2.4M12 18.8v2.4M2.8 12h2.4M18.8 12h2.4M5.2 5.2l1.7 1.7M17.1 17.1l1.7 1.7M18.8 5.2l-1.7 1.7M6.9 17.1l-1.7 1.7" /></>);
    case 'sair': return svg(<><path d="M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4" /><path d="m16 17 5-5-5-5M21 12H9" /></>);
    case 'atualizar': return svg(<><path d="M21 12a9 9 0 1 1-2.6-6.4" /><path d="M21 3v6h-6" /></>);
    default: return svg(<circle cx="12" cy="12" r="8" />);
  }
}

/** Atalhos de teclado da gestão (documentados em Módulos de gestão). */
const ATALHOS_GESTAO: { teclas: string; secao: SecaoGestao | 'ajuda' | 'busca'; descricao: string }[] = [
  { teclas: 'g depois d', secao: 'resumo', descricao: 'Resumo do dia' },
  { teclas: 'g depois p', secao: 'painel', descricao: 'Painel' },
  { teclas: 'g depois c', secao: 'chegadas', descricao: 'Chegadas de hoje' },
  { teclas: 'g depois m', secao: 'mapa', descricao: 'Mapa de ocupação' },
  { teclas: 'g depois r', secao: 'reservas', descricao: 'Reservas' },
  { teclas: 'g depois h', secao: 'hospedes', descricao: 'Hóspedes' },
  { teclas: 'g depois b', secao: 'balcao', descricao: 'Balcão rápido' },
  { teclas: 'g depois q', secao: 'quartos', descricao: 'Quartos' },
  { teclas: 'g depois a', secao: 'atendimento', descricao: 'Atendimento (chat)' },
  { teclas: 'g depois f', secao: 'financeiro', descricao: 'Financeiro & Fiscal' },
  { teclas: 'g depois u', secao: 'usuarios', descricao: 'Usuários' },
  { teclas: '/', secao: 'busca', descricao: 'Buscar reserva ou hóspede' },
  { teclas: '?', secao: 'ajuda', descricao: 'Ajuda de atalhos' },
];

/** Reserva ativa = não cancelada e não no-show. */
const reservaAtiva = (r: PainelEquipeLinha) => r.status !== 'CANCELADA' && r.status !== 'NO_SHOW';
/** A reserva cobre a noite da data ISO (checkin <= data < checkout). */
const cobreNoite = (r: PainelEquipeLinha, dataIso: string) =>
  reservaAtiva(r) && r.checkin <= dataIso && dataIso < r.checkout;
const andarDoQuarto = (numero: number) => Math.floor(numero / 100);
/** Andares derivados dos dados — nunca fixos (inventário muda). */
const andaresDosQuartos = (quartos: Quarto[]) =>
  [...new Set(quartos.map((q) => andarDoQuarto(q.numero)))].sort((a, b) => a - b);

interface RiscoItem { reserva: PainelEquipeLinha; nivel: 'alto' | 'medio' | 'baixo'; motivos: string[] }
/** Risco de cancelamento/no-show derivado das reservas reais. */
function calcularRisco(reservas: PainelEquipeLinha[], hoje: string): RiscoItem[] {
  const itens: RiscoItem[] = [];
  for (const r of reservas) {
    if (!reservaAtiva(r)) continue;
    const motivos: string[] = [];
    let pontos = 0;
    if (r.status === 'AGUARDANDO_PIX') { motivos.push('PIX gerado e ainda não pago (expira em 30 min e cancela sozinho)'); pontos += 3; }
    if (r.status === 'TRAVADA') { motivos.push('Quarto travado aguardando pagamento (trava de 15 min)'); pontos += 2; }
    if (r.status === 'CHECKIN_BLOQUEADO') { motivos.push('Check-in bloqueado por pagamento pendente/recusado'); pontos += 3; }
    if (r.status === 'PAGA' && !r.checkinFeito && r.checkin < hoje) { motivos.push('Check-in era antes de hoje e o hóspede não chegou — provável no-show'); pontos += 3; }
    if (r.status === 'PAGA' && !r.checkinFeito && r.checkin === hoje) { motivos.push('Chega hoje e ainda não fez check-in (check-in a partir das 14h)'); pontos += 1; }
    if (!r.pago && r.checkin <= hojeMais(1) && r.status !== 'AGUARDANDO_PIX' && r.status !== 'TRAVADA') {
      motivos.push('Chegada próxima sem pagamento confirmado'); pontos += 2;
    }
    if (motivos.length > 0) {
      itens.push({ reserva: r, nivel: pontos >= 3 ? 'alto' : pontos === 2 ? 'medio' : 'baixo', motivos });
    }
  }
  const peso = { alto: 0, medio: 1, baixo: 2 } as const;
  return itens.sort((a, b) => peso[a.nivel] - peso[b.nivel] || a.reserva.checkin.localeCompare(b.reserva.checkin));
}

/** Download real de CSV (Relatórios & BI / auditoria LGPD). */
function baixarArquivo(nome: string, conteudo: string, tipo = 'text/csv;charset=utf-8') {
  const url = URL.createObjectURL(new Blob([conteudo], { type: tipo }));
  const a = document.createElement('a');
  a.href = url;
  a.download = nome;
  document.body.appendChild(a);
  a.click();
  a.remove();
  window.setTimeout(() => URL.revokeObjectURL(url), 4000);
}
function paraCsv(cabecalho: string[], linhas: (string | number)[][]): string {
  const celula = (v: string | number) => `"${String(v ?? '').replace(/"/g, '""')}"`;
  return `\uFEFF${[cabecalho, ...linhas].map((l) => l.map(celula).join(';')).join('\r\n')}`;
}

interface NumerosDia {
  chegadas: number; chegadasPendentes: number;
  saidas: number; saidasPendentes: number;
  ocupadosNoite: number; vendaveis: number; ocupacaoPct: number;
  recebidoHoje: number; risco: number; riscoAlto: number;
  limpezaPendente: number; adr: number | null; revpar: number | null;
}

interface GestaoCtx {
  lang: Lang; sessao: Sessao; notify: (m: string) => void;
  irPara: (s: SecaoGestao) => void;
  atualizar: () => void;
  reservas: PainelEquipeLinha[]; quartos: Quarto[];
  limpezas: LimpezaPendente[]; limpezasInformadas: boolean;
  manutencoes: Manutencao[];
  chegadas: Movimento[]; saidas: Movimento[];
  ocupacao: Ocupacao | null;
  alertasEquipe: AlertaEquipe[]; alertasDoc: string[];
  notificacoes: { id: number; titulo: string; mensagem: string; lida: boolean; criadoEm: string }[];
  naoLidas: number; marcarNotifsLidas: () => void;
  doc: Record<string, unknown> | null;
  painel: Record<string, unknown> | null;
  canalChat: string | null;
  papeis: PapelEquipe[];
  frigobar: { item: string; preco: number }[];
  numeros: NumerosDia; riscoLista: RiscoItem[];
  atualizadoEm: Date | null;
  lideranca: boolean; podeVerFinanceiro: boolean; podeVerGerencial: boolean;
  podeVerEquipe: boolean; ehGG: boolean; veValores: boolean;
  secoesPermitidas: SecaoGestao[];
  podeRecepcao: boolean; podeNoShow: boolean; podeMovimento: boolean;
  financeiroMensal: { mes: string; receita: number; lucro: number }[];
  receita: number; despesas: number; lucro: number;
  indicadores: Record<string, string>;
  salvarDoc: (novo: Record<string, unknown>, silencioso?: boolean) => Promise<void>;
  lerPersistido: <T>(chave: string, padrao: T) => T;
  persistir: (chave: string, valor: unknown) => Promise<void>;
  reservaSel: string; setReservaSel: (id: string) => void;
  buscaHospede: string; setBuscaHospede: (v: string) => void;
  escuro: boolean; setEscuro: (v: boolean) => void;
  idiomaMenu: IdiomaMenu; setIdiomaMenu: (v: IdiomaMenu) => void;
  concluirLimpeza: (numero: number) => Promise<void>;
}

export function AdminPanel({
  lang, sessao, abaInicial, onVoltar, onSair, notify,
}: {
  lang: Lang;
  sessao: Sessao;
  abaInicial?: string;
  onVoltar: () => void;
  onSair?: () => void;
  notify: (m: string) => void;
}) {
  const setorNorm = normCargo(sessao.setor);
  const secoesPermitidas = secoesDoCargo(sessao);
  const secaoInicial: SecaoGestao = abaInicial === 'chat'
      && secoesPermitidas.includes('atendimento') ? 'atendimento'
    : secoesPermitidas.includes('resumo') ? 'resumo'
    : (secoesPermitidas[0] ?? 'organograma');
  const [secao, setSecao] = useState<SecaoGestao>(secaoInicial);
  useEffect(() => {
    if (abaInicial === 'chat' && secoesPermitidas.includes('atendimento')) {
      setSecao('atendimento');
    }
  }, [abaInicial]); // eslint-disable-line react-hooks/exhaustive-deps
  const [escuro, setEscuroState] = useState<boolean>(() => {
    try { return localStorage.getItem('imperial-gestao-tema') === 'escuro'; } catch { return false; }
  });
  const setEscuro = (v: boolean) => {
    setEscuroState(v);
    try { localStorage.setItem('imperial-gestao-tema', v ? 'escuro' : 'claro'); } catch { /* sem storage */ }
  };
  const [idiomaMenu, setIdiomaMenu] = useState<IdiomaMenu>(() => {
    try {
      const v = localStorage.getItem('imperial-gestao-idioma');
      return v === 'en' || v === 'es' ? v : 'pt';
    } catch { return 'pt'; }
  });
  const trocarIdiomaMenu = (v: IdiomaMenu) => {
    setIdiomaMenu(v);
    try { localStorage.setItem('imperial-gestao-idioma', v); } catch { /* sem storage */ }
  };
  const [doc, setDoc] = useState<Record<string, unknown> | null>(null);
  const docRef = useRef<Record<string, unknown> | null>(null);
  useEffect(() => { docRef.current = doc; }, [doc]);
  const [painel, setPainel] = useState<Record<string, unknown> | null>(null);
  const [erro, setErro] = useState('');
  const [carregando, setCarregando] = useState(true);
  const [canalChat, setCanalChat] = useState<string | null>(null);
  const [reservasLista, setReservasLista] = useState<PainelEquipeLinha[]>([]);
  const [alertasEquipe, setAlertasEquipe] = useState<AlertaEquipe[]>([]);
  const [limpezasInformadas, setLimpezasInformadas] = useState(false);
  const [limpezas, setLimpezas] = useState<LimpezaPendente[]>([]);
  const [manutencoes, setManutencoes] = useState<Manutencao[]>([]);
  const [quartos, setQuartos] = useState<Quarto[]>([]);
  const [ocupacaoReal, setOcupacaoReal] = useState<Ocupacao | null>(null);
  const [chegadas, setChegadas] = useState<Movimento[]>([]);
  const [saidas, setSaidas] = useState<Movimento[]>([]);
  const [papeis, setPapeis] = useState<PapelEquipe[]>([]);
  const [frigobar, setFrigobar] = useState<{ item: string; preco: number }[]>([]);
  const [notificacoes, setNotificacoes] = useState<GestaoCtx['notificacoes']>([]);
  const [naoLidas, setNaoLidas] = useState(0);
  const [atualizadoEm, setAtualizadoEm] = useState<Date | null>(null);
  const [reservaSel, setReservaSel] = useState('');
  const [buscaHospede, setBuscaHospede] = useState('');
  const [termoBusca, setTermoBusca] = useState('');
  const [buscaAberta, setBuscaAberta] = useState(false);
  const [ajudaAberta, setAjudaAberta] = useState(false);
  const buscaRef = useRef<HTMLInputElement>(null);
  const conteudoRef = useRef<HTMLElement>(null);

  const lideranca = !!sessao.ehLideranca;
  const podeVerFinanceiro = !!sessao.podeVerFinanceiro;
  const podeVerGerencial = cargoEh(sessao, 'Gerente Geral', 'Proprietário', 'Administrador');
  const ehGG = sessao.cargo === 'Gerente Geral';
  const podeVerEquipe = podeVerGerencial || (lideranca && setorNorm === 'direcao');
  /** Valores do hotel só para Direção máxima, Financeiro e Recepção que
   *  atende o hóspede (§65) — governança, spa, A&B, manutenção e
   *  segurança não veem recebido/ADR/totais (backend também omite). */
  const veValores = sessao.podeVerValores
    ?? (podeVerFinanceiro || cargoEh(sessao, 'Gerente de Recepção', 'Recepcionista'));
  const podeRecepcao = cargoEh(sessao, 'Recepcionista', 'Gerente de Recepção',
    'Gerente Geral', 'Proprietário', 'Administrador', 'Gerente de Operações');
  const podeNoShow = podeRecepcao;
  /** Chegadas/saídas de hoje: mesma regra do backend (exigirMovimentoDoDia)
   *  — Recepção, Concierge, Mensageiro, direção e Financeiro. Cargo fora
   *  da lista nem chama a API: sem 403 no console ao abrir a gestão. */
  const podeMovimento = podeVerFinanceiro || cargoEh(sessao,
    'Proprietário', 'Administrador', 'Gerente Geral', 'Gerente de Operações',
    'Gerente de Recepção', 'Recepcionista', 'Concierge', 'Mensageiro',
    'Telefonista');

  const carregarTudo = () => {
    setCarregando(true);
    const tarefas: Promise<unknown>[] = [meuPainel()];
    if (lideranca) tarefas.push(painelAdmin());
    Promise.allSettled(tarefas).then(([p, d]) => {
      if (p.status === 'fulfilled') setPainel(p.value as Record<string, unknown>);
      if (d && d.status === 'fulfilled') setDoc(d.value as Record<string, unknown>);
      if (p.status === 'rejected') setErro('Não consegui carregar o painel.');
      setCarregando(false);
    });
    getNotificacoes().then((n) => { setNotificacoes(n.notificacoes); setNaoLidas(n.naoLidas); }).catch(() => undefined);
    meuCanalChat().then((r) => setCanalChat(r.canal || null)).catch(() => setCanalChat(null));
    painelEquipe().then((p) => {
      setReservasLista(p.reservas);
      setLimpezas(p.limpezasPendentes ?? []);
      setLimpezasInformadas(p.limpezasPendentes != null);
      setManutencoes(p.manutencoes ?? []);
      setAlertasEquipe(dedupAlertas((p.alertas ?? []) as AlertaEquipe[]));
    }).catch(() => undefined);
    listarQuartos().then(setQuartos).catch(() => undefined);
    getOcupacao().then(setOcupacaoReal).catch(() => undefined);
    if (podeMovimento) {
      chegadasHoje().then(setChegadas).catch(() => undefined);
      saidasHoje().then(setSaidas).catch(() => undefined);
    }
    papeisEquipe().then((r) => setPapeis(r.papeis)).catch(() => undefined);
    listarFrigobar().then(setFrigobar).catch(() => undefined);
    setAtualizadoEm(new Date());
  };
  useEffect(() => { carregarTudo(); }, [lideranca]); // eslint-disable-line react-hooks/exhaustive-deps

  const irPara = (s: SecaoGestao) => {
    if (!secoesPermitidas.includes(s)) return;
    setSecao(s);
    setBuscaAberta(false);
    conteudoRef.current?.scrollTo({ top: 0 });
  };

  // Atalhos de teclado: "g" + letra navega, "/" busca, "?" ajuda.
  const gPendente = useRef(0);
  useEffect(() => {
    const aoTeclar = (e: KeyboardEvent) => {
      const alvo = e.target as HTMLElement | null;
      const digitando = !!alvo && (alvo.tagName === 'INPUT' || alvo.tagName === 'TEXTAREA'
        || alvo.tagName === 'SELECT' || alvo.isContentEditable);
      if (e.key === 'Escape') { setAjudaAberta(false); setBuscaAberta(false); return; }
      if (digitando || e.metaKey || e.ctrlKey || e.altKey) return;
      if (e.key === '?') { e.preventDefault(); setAjudaAberta(true); return; }
      if (e.key === '/') { e.preventDefault(); buscaRef.current?.focus(); return; }
      const agora = Date.now();
      if (e.key.toLowerCase() === 'g') { gPendente.current = agora; return; }
      if (agora - gPendente.current < 1200) {
        const mapa: Record<string, SecaoGestao> = {
          d: 'resumo', p: 'painel', c: 'chegadas', m: 'mapa', r: 'reservas',
          h: 'hospedes', b: 'balcao', q: 'quartos', a: 'atendimento',
          f: 'financeiro', u: 'usuarios',
        };
        const destino = mapa[e.key.toLowerCase()];
        if (destino) { e.preventDefault(); irPara(destino); }
        gPendente.current = 0;
      }
    };
    window.addEventListener('keydown', aoTeclar);
    return () => window.removeEventListener('keydown', aoTeclar);
  }, []); // eslint-disable-line react-hooks/exhaustive-deps

  async function salvarDoc(novo: Record<string, unknown>, silencioso = false) {
    const anterior = docRef.current;
    setDoc(novo);
    docRef.current = novo;
    try {
      await salvarPainelAdmin(JSON.stringify(novo));
      if (!silencioso) notify('Painel salvo no banco.');
    } catch (e) {
      setDoc(anterior);
      docRef.current = anterior;
      setErro(`${e instanceof Error ? e.message : 'Não consegui salvar o painel.'} O valor anterior foi restaurado.`);
      throw e;
    }
  }
  /** Estado da gestão (estoque, caixa, achados...): painel doc quando a
   *  liderança tem acesso; senão, navegador (rotulado na tela). */
  function lerPersistido<T>(chave: string, padrao: T): T {
    const doDoc = docRef.current?.[chave];
    if (doDoc !== undefined && doDoc !== null) return doDoc as T;
    try {
      const bruto = localStorage.getItem(`imperial-gestao-${chave}`);
      if (bruto) return JSON.parse(bruto) as T;
    } catch { /* sem storage */ }
    return padrao;
  }
  async function persistir(chave: string, valor: unknown) {
    if (docRef.current && lideranca) {
      await salvarDoc({ ...docRef.current, [chave]: valor }, true).catch(() => undefined);
    } else {
      try { localStorage.setItem(`imperial-gestao-${chave}`, JSON.stringify(valor)); } catch { /* sem storage */ }
    }
  }

  async function concluirLimpezaGestao(numero: number) {
    await concluirLimpeza(numero);
    notify(`Limpeza do quarto ${numero} concluída — o quarto voltou a ficar disponível.`);
    carregarTudo();
  }
  const marcarNotifsLidas = () => {
    marcarNotificacoesLidas().then(() => {
      setNaoLidas(0);
      setNotificacoes((ns) => ns.map((n) => ({ ...n, lida: true })));
    }).catch(() => undefined);
  };

  // ---- números reais do dia ----
  const hoje = hojeMais(0);
  const vendaveis = quartos.filter((q) => !q.emManutencao).length;
  const ocupadosDerivados = new Set(
    reservasLista.filter((r) => cobreNoite(r, hoje) && (r.status === 'PAGA' || r.status === 'CONCLUIDA'))
      .map((r) => r.quarto),
  ).size;
  const ocupadosNoite = ocupacaoReal?.ocupados ?? ocupadosDerivados;
  const baseVendaveis = vendaveis > 0 ? vendaveis : (ocupacaoReal?.totalQuartos ?? 0);
  const ocupacaoPct = baseVendaveis > 0 ? Math.round((ocupadosNoite / baseVendaveis) * 100) : 0;
  const recebidoHoje = reservasLista
    .filter((r) => r.pago && r.checkin === hoje && reservaAtiva(r))
    .reduce((a, r) => a + (r.total ?? 0), 0);
  const riscoLista = calcularRisco(reservasLista, hoje);
  const limpezaPendente = limpezasInformadas
    ? limpezas.length
    : quartos.filter((q) => q.emLimpeza).length;
  const diariaMedia = vendaveis > 0
    ? quartos.filter((q) => !q.emManutencao)
      .reduce((a, q) => a + (q.diariaEfetiva ?? q.diaria), 0) / vendaveis
    : null;
  const adr = ocupadosNoite > 0 && recebidoHoje > 0 ? recebidoHoje / ocupadosNoite : diariaMedia;
  const numeros: NumerosDia = {
    chegadas: chegadas.length,
    chegadasPendentes: chegadas.filter((c) => !c.checkinFeito && !c.checkinRecepcaoFeito).length,
    saidas: saidas.length,
    saidasPendentes: saidas.filter((c) => !c.checkoutFeito).length,
    ocupadosNoite, vendaveis: baseVendaveis, ocupacaoPct,
    recebidoHoje,
    risco: riscoLista.length,
    riscoAlto: riscoLista.filter((r) => r.nivel === 'alto').length,
    limpezaPendente,
    adr,
    revpar: adr != null ? adr * (ocupacaoPct / 100) : null,
  };

  const indicadores = (doc?.indicadores && typeof doc.indicadores === 'object' && !Array.isArray(doc.indicadores)
    ? doc.indicadores : {}) as Record<string, string>;
  const alertasDocBrutos = (Array.isArray(doc?.alertas) ? doc.alertas : []) as string[];
  const alertasDoc = [...new Set(alertasDocBrutos.map(limparPrefixoAlerta))]
    .filter((a) => a && !alertasEquipe.some(
      (e) => normCargo(limparPrefixoAlerta(e.mensagem)) === normCargo(a)));
  const financeiroMensalBruto = (Array.isArray(doc?.financeiroMensal) ? doc.financeiroMensal
    : Array.isArray(painel?.financeiroMensal) ? painel.financeiroMensal : []) as { mes: string; receita: number; lucro: number }[];
  const financeiroMensal = financeiroMensalBruto.map((f) => ({
    mes: String(f?.mes ?? ''), receita: numeroSeguro(f?.receita), lucro: numeroSeguro(f?.lucro),
  }));
  const receita = numeroSeguro((doc?.receita ?? painel?.receita) as number);
  const despesas = numeroSeguro((doc?.despesas ?? painel?.despesas) as number);
  const lucro = numeroSeguro((doc?.lucro ?? painel?.lucro ?? receita - despesas) as number);
  const totalAlertas = alertasEquipe.length + alertasDoc.length;

  const ctx: GestaoCtx = {
    lang, sessao, notify, irPara, atualizar: carregarTudo,
    reservas: reservasLista, quartos, limpezas, limpezasInformadas, manutencoes,
    chegadas, saidas, ocupacao: ocupacaoReal, alertasEquipe, alertasDoc,
    notificacoes, naoLidas, marcarNotifsLidas,
    doc, painel, canalChat, papeis, frigobar, numeros, riscoLista, atualizadoEm,
    lideranca, podeVerFinanceiro, podeVerGerencial, podeVerEquipe, ehGG,
    veValores, secoesPermitidas, podeRecepcao, podeNoShow, podeMovimento,
    financeiroMensal, receita, despesas, lucro, indicadores,
    salvarDoc, lerPersistido, persistir,
    reservaSel, setReservaSel, buscaHospede, setBuscaHospede,
    escuro, setEscuro, idiomaMenu, setIdiomaMenu: trocarIdiomaMenu,
    concluirLimpeza: concluirLimpezaGestao,
  };

  // Busca global: filtra reservas e hóspedes reais e navega.
  const termoNorm = normCargo(termoBusca);
  const podeBuscar = secoesPermitidas.includes('reservas')
    || secoesPermitidas.includes('hospedes');
  const resultadosBusca = !podeBuscar || termoNorm.length < 2 ? [] : [
    ...reservasLista
      .filter((r) => normCargo(r.hospede).includes(termoNorm)
        || normCargo(r.reservaId).includes(termoNorm)
        || String(r.quarto) === termoBusca.trim())
      .slice(0, 6)
      .map((r) => ({
        chave: `res-${r.reservaId}`, titulo: `${r.hospede} · Quarto ${r.quarto}`,
        detalhe: `${fmtDataBR(r.checkin)} → ${fmtDataBR(r.checkout)} · ${r.reservaId}`,
        tipo: 'Reserva',
        acao: () => { setReservaSel(r.reservaId); irPara('reservas-avancado'); },
      })),
    ...[...new Map(reservasLista.map((r) => [normCargo(r.hospede), r])).values()]
      .filter((r) => normCargo(r.hospede).includes(termoNorm))
      .slice(0, 4)
      .map((r) => ({
        chave: `hos-${r.reservaId}`, titulo: r.hospede,
        detalhe: 'Ver histórico e perfil do hóspede', tipo: 'Hóspede',
        acao: () => { setBuscaHospede(r.hospede); irPara('hospedes'); },
      })),
  ];

  const itemAtual = MENU_GESTAO.find((m) => m.id === secao) ?? MENU_GESTAO[0];
  const rotulo = (m: ItemMenu) => m[idiomaMenu];
  const badgeMenu = (id: SecaoGestao): number =>
    id === 'alertas' ? totalAlertas
    : id === 'risco' ? numeros.riscoAlto
    : id === 'governanca' ? numeros.limpezaPendente
    : id === 'chegadas' ? numeros.chegadasPendentes
    : 0;

  return (
    <div className={`admin gst${escuro ? ' gst-escuro' : ''}`}>
      <aside className="admin-menu">
        <div className="gst-logo">
          <b>Imperial Palace</b>
          <span>Painel de gestão</span>
        </div>
        <nav className="gst-menu-lista" aria-label="Menu da gestão">
          {MENU_GESTAO.filter((m) => secoesPermitidas.includes(m.id)).map((m) => (
            <button key={m.id} className={secao === m.id ? 'ativo' : ''} onClick={() => irPara(m.id)}>
              <IconeGestao id={m.id} />
              <span className="gst-menu-label">{rotulo(m)}</span>
              {badgeMenu(m.id) > 0 && <span className="gst-menu-badge">{badgeMenu(m.id)}</span>}
            </button>
          ))}
        </nav>
        <div className="gst-menu-rodape">
          <div className="gst-diretas">
            <img src={`${import.meta.env.BASE_URL}media/hero.jpg`} alt="" />
            <div className="gst-diretas-conteudo">
              <b>Reservas diretas</b>
              <small>Venda pelo app e economize a comissão dos canais.</small>
              <button className="gst-btn-laranja" onClick={() => irPara('painel')}>Ver insights</button>
            </div>
          </div>
          <div className="gst-usuario">
            <b>{sessao.nome}</b>
            <small>{sessao.cargo}</small>
          </div>
          <div className="gst-rodape-botoes">
            <button onClick={onVoltar}>Ver site do hotel</button>
            <button onClick={() => { if (onSair) onSair(); else onVoltar(); }}>
              <IconeGestao id="sair" tamanho={15} /> Sair
            </button>
          </div>
        </div>
      </aside>
      <main className="admin-conteudo" ref={conteudoRef}>
        <div className="admin-topo">
          <div className="admin-busca">
            <svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" aria-hidden="true"><circle cx="11" cy="11" r="7" /><path d="m20 20-3.8-3.8" /></svg>
            <input
              ref={buscaRef}
              value={termoBusca}
              onChange={(e) => { setTermoBusca(e.target.value); setBuscaAberta(true); }}
              onFocus={() => setBuscaAberta(true)}
              onBlur={() => window.setTimeout(() => setBuscaAberta(false), 180)}
              placeholder="Buscar reserva, hóspede..."
              aria-label="Buscar reserva ou hóspede"
            />
          </div>
          {buscaAberta && termoNorm.length >= 2 && (
            <div className="gst-busca-resultados" role="listbox" aria-label="Resultados da busca">
              {resultadosBusca.length === 0 && (
                <p className="muted" style={{ padding: '.5rem .65rem' }}>Nada encontrado para “{termoBusca}”.</p>
              )}
              {resultadosBusca.map((r) => (
                <button key={r.chave} onMouseDown={(e) => { e.preventDefault(); r.acao(); setTermoBusca(''); }}>
                  <span>
                    <b>{r.titulo}</b><br /><small>{r.detalhe}</small>
                  </span>
                  <span className="gst-busca-tipo">{r.tipo}</span>
                </button>
              ))}
            </div>
          )}
          <label className="gst-pill" aria-label="Idioma do menu">
            <select value={idiomaMenu} onChange={(e) => trocarIdiomaMenu(e.target.value as IdiomaMenu)} aria-label="Idioma do menu">
              <option value="pt">PT</option>
              <option value="en">EN</option>
              <option value="es">ES</option>
            </select>
          </label>
          <button className="gst-pill" onClick={() => setEscuro(!escuro)} aria-pressed={escuro}>
            <IconeGestao id={escuro ? 'sol' : 'lua'} tamanho={16} />
            <span className="gst-pill-txt">{escuro ? 'Claro' : 'Escuro'}</span>
          </button>
          <button className="gst-sino" aria-label="Alertas" onClick={() => irPara('alertas')}>
            <IconeGestao id="atendimento" tamanho={19} />
            {(naoLidas > 0 || totalAlertas > 0) && (
              <span className="bolinha">{naoLidas > 0 ? naoLidas : totalAlertas}</span>
            )}
          </button>
          {sessao.foto
            ? <img className="admin-avatar" src={sessao.foto} alt="" />
            : <span className="admin-avatar" aria-hidden="true" title={`${sessao.nome} · ${sessao.cargo}`}>{iniciais(sessao.nome)}</span>}
        </div>
        <div className="gst-cabecalho">
          <h2>{rotulo(itemAtual)}</h2>
          <p>{itemAtual.sub}</p>
        </div>
        {carregando && <p className="muted">{t(lang, 'carregando')}</p>}
        {erro && <p className="msg erro">{erro}</p>}
        <SecaoGestaoAtual g={ctx} secao={secao} />
      </main>
      {ajudaAberta && (
        <div className="gst-ajuda-fundo" onClick={() => setAjudaAberta(false)}>
          <div className="gst-ajuda" role="dialog" aria-modal="true" aria-label="Atalhos de teclado"
            onClick={(e) => e.stopPropagation()}>
            <h3 style={{ marginTop: 0 }}>Atalhos de teclado</h3>
            <TabelaScroll>
              <tbody>
                {ATALHOS_GESTAO.map((a) => (
                  <tr key={a.teclas}><td><kbd className="gst-tecla">{a.teclas}</kbd></td><td>{a.descricao}</td></tr>
                ))}
              </tbody>
            </TabelaScroll>
            <div className="gst-acoes">
              <button className="btn btn-gold btn-sm" onClick={() => setAjudaAberta(false)}>Fechar (Esc)</button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}

function SecaoGestaoAtual({ g, secao }: { g: GestaoCtx; secao: SecaoGestao }) {
  if (!g.secoesPermitidas.includes(secao)) {
    return <p className="gst-aviso">Esta parte da gestão não é do seu cargo — cada cargo vê só a sua área. Use o menu lateral.</p>;
  }
  switch (secao) {
    case 'resumo': return <SecaoResumo g={g} />;
    case 'painel': return <SecaoPainel g={g} />;
    case 'chegadas': return <SecaoChegadas g={g} />;
    case 'previsao': return <SecaoPrevisao g={g} />;
    case 'mapa': return <SecaoMapa g={g} />;
    case 'reservas': return <ReservasMovimento lang={g.lang} sessao={g.sessao} notify={g.notify} />;
    case 'risco': return <SecaoRisco g={g} />;
    case 'hospedes': return <SecaoHospedes g={g} />;
    case 'balcao': return <SecaoBalcao g={g} />;
    case 'quartos': return <SecaoQuartos g={g} />;
    case 'atendimento': return <SecaoAtendimento g={g} />;
    case 'agendamentos': return <SecaoAgendamentos g={g} />;
    case 'pacotes': return <SecaoPacotes g={g} />;
    case 'estoque': return <SecaoEstoque g={g} />;
    case 'escala': return <SecaoEscala g={g} />;
    case 'governanca': return <SecaoGovernanca g={g} />;
    case 'manutencao': return <SecaoManutencao g={g} />;
    case 'rh': return <SecaoRh g={g} />;
    case 'financeiro': return <SecaoFinanceiro g={g} />;
    case 'gerencia': return <SecaoGerencia g={g} />;
    case 'usuarios': return g.podeVerEquipe
      ? <ListaUsuarios lang={g.lang} />
      : <p className="gst-aviso">A lista de usuários (com e-mails de hóspedes) é restrita à direção. Seu cargo vê a equipe em Escala e RH.</p>;
    case 'organograma': return <SecaoOrganograma g={g} />;
    case 'alertas': return <SecaoAlertas g={g} />;
    case 'proprietario': return <SecaoProprietario g={g} />;
    case 'auditoria': return <SecaoAuditoria g={g} />;
    case 'reservas-avancado': return <SecaoReservasAvancado g={g} />;
    case 'quartos-governanca': return <SecaoQuartosGovernanca g={g} />;
    case 'relatorios': return <SecaoRelatorios g={g} />;
    case 'modulos': return <SecaoModulos g={g} />;
    case 'configuracoes': return <SecaoConfiguracoes g={g} />;
    default: return <SecaoResumo g={g} />;
  }
}

/** Blocos de quartos coloridos com número, agrupados por andar. */
function BlocosQuartos({ g, selecionado, onSelecionar }: {
  g: GestaoCtx; selecionado?: number; onSelecionar?: (q: Quarto) => void;
}) {
  const hoje = hojeMais(0);
  const ocupados = new Set(g.reservas
    .filter((r) => cobreNoite(r, hoje) && (r.status === 'PAGA' || r.status === 'CONCLUIDA'))
    .map((r) => r.quarto));
  const estado = (q: Quarto) => q.emManutencao ? 'manutencao'
    : q.emLimpeza ? 'limpeza'
    : ocupados.has(q.numero) ? 'ocupado' : 'livre';
  const rotuloEstado: Record<string, string> = {
    livre: 'Livre', ocupado: 'Ocupado', limpeza: 'Limpeza', manutencao: 'Manut.',
  };
  if (g.quartos.length === 0) return <p className="muted">Carregando quartos…</p>;
  return (
    <div>
      <div className="gst-legenda-mapa">
        <span><i style={{ background: '#cdeeda' }} />Livre</span>
        <span><i style={{ background: '#0d3550' }} />Ocupado</span>
        <span><i style={{ background: '#f6c97b' }} />Aguardando limpeza</span>
        <span><i style={{ background: '#ef9a8a' }} />Manutenção</span>
      </div>
      {andaresDosQuartos(g.quartos).map((andar) => (
        <div className="gst-andar" key={andar}>
          <h4>{andar}º andar</h4>
          <div className="gst-blocos">
            {g.quartos.filter((q) => andarDoQuarto(q.numero) === andar)
              .sort((a, b) => a.numero - b.numero)
              .map((q) => (
                <button key={q.numero} type="button"
                  className={`gst-bloco ${estado(q)}${selecionado === q.numero ? ' sel' : ''}`}
                  title={`${q.numero} · ${q.tipo} · ${rotuloEstado[estado(q)]}${g.veValores ? ` · ${BRL(q.diariaEfetiva ?? q.diaria)}/noite` : ''}`}
                  onClick={() => onSelecionar?.(q)}>
                  <b>{q.numero}</b>
                  <small>{rotuloEstado[estado(q)]}</small>
                </button>
              ))}
          </div>
        </div>
      ))}
    </div>
  );
}


// ---- Resumo do dia: igual à referência, números reais e clicáveis ----
function SecaoResumo({ g }: { g: GestaoCtx }) {
  const n = g.numeros;
  const agora = g.atualizadoEm ?? new Date();
  const dataTxt = agora.toLocaleDateString('pt-BR', { weekday: 'long', day: 'numeric', month: 'long' })
    .replace('-feira', '-feira').toUpperCase();
  const horaTxt = agora.toLocaleTimeString('pt-BR', { hour: '2-digit', minute: '2-digit' });
  const plural = (v: number, um: string, muitos: string) => (v === 1 ? um : muitos);
  const frase = g.veValores
    ? `${n.chegadas} ${plural(n.chegadas, 'chegada', 'chegadas')}, ${n.saidas} ${plural(n.saidas, 'saída', 'saídas')} e a noite a ${n.ocupacaoPct}% de ocupação — ${BRL(n.recebidoHoje)} já entraram hoje.`
    : `${n.chegadas} ${plural(n.chegadas, 'chegada', 'chegadas')}, ${n.saidas} ${plural(n.saidas, 'saída', 'saídas')} e a noite a ${n.ocupacaoPct}% de ocupação — ${n.limpezaPendente} ${plural(n.limpezaPendente, 'limpeza pendente', 'limpezas pendentes')}.`;
  const temAlertaCritico = n.riscoAlto > 0 || (n.limpezaPendente > 0 && n.chegadasPendentes > 0);
  const cartoes: { rotulo: string; valor: string; sub: string; secao: SecaoGestao; icone: string }[] = [
    {
      rotulo: 'Chegadas hoje', valor: String(n.chegadas), icone: 'chegadas', secao: 'chegadas',
      sub: n.chegadas === 0 ? 'nenhuma chegada prevista'
        : n.chegadasPendentes > 0 ? `${n.chegadasPendentes} aguardando check-in (a partir das 14h)` : 'todas com check-in feito',
    },
    {
      rotulo: 'Saídas hoje', valor: String(n.saidas), icone: 'sair', secao: 'chegadas',
      sub: n.saidas === 0 ? 'nenhuma saída prevista'
        : n.saidasPendentes > 0 ? `${n.saidasPendentes} aguardando check-out (até as 12h)` : 'todas com check-out feito',
    },
    {
      rotulo: 'Ocupação da noite', valor: `${n.ocupacaoPct}%`, icone: 'quartos', secao: 'mapa',
      sub: `${n.ocupadosNoite} de ${n.vendaveis} quartos vendáveis`,
    },
    ...(g.veValores ? [{
      rotulo: 'Recebido hoje', valor: BRL(n.recebidoHoje), icone: 'financeiro', secao: 'financeiro' as SecaoGestao,
      sub: 'reservas de hoje já pagas',
    }] : [{
      rotulo: 'Quartos prontos', valor: String(Math.max(0, n.vendaveis - n.limpezaPendente - g.manutencoes.length)),
      icone: 'governanca', secao: 'governanca' as SecaoGestao, sub: 'limpos e fora de manutenção',
    }]),
    {
      rotulo: 'Risco de no-show', valor: String(n.risco), icone: 'risco', secao: 'risco',
      sub: n.risco === 0 ? 'nenhuma reserva em risco'
        : n.riscoAlto > 0 ? `${n.riscoAlto} em risco alto — agir agora` : 'acompanhar as pendentes',
    },
    {
      rotulo: 'Limpeza pendente', valor: String(n.limpezaPendente), icone: 'governanca', secao: 'governanca',
      sub: n.limpezaPendente === 0 ? 'nenhum quarto aguardando limpeza' : 'ver a rota inteligente de limpeza',
    },
  ];
  const tarefas = (Array.isArray(g.painel?.tarefas) ? g.painel.tarefas : []) as unknown[];
  return (
    <div>
      <section className="gst-hero">
        <div className="gst-hero-topo">
          <p className="gst-hero-data">{dataTxt} · Atualizado às {horaTxt}</p>
          <button className="gst-btn-atualizar" onClick={g.atualizar}>
            <IconeGestao id="atualizar" tamanho={16} /> Atualizar
          </button>
        </div>
        <p className="gst-hero-frase">{frase}</p>
        <span className={`gst-hero-pill${temAlertaCritico ? ' critico' : ''}`}>
          {temAlertaCritico
            ? `⚠ Atenção: ${n.riscoAlto > 0 ? `${n.riscoAlto} reserva(s) em risco alto` : 'limpeza pendente com chegadas aguardando'} — toque nos cartões abaixo.`
            : '✓ Sem alertas críticos agora — risco, limpeza e saldos sob controle.'}
        </span>
      </section>
      <div className="gst-cards">
        {cartoes.map((c) => (
          <button key={c.rotulo} type="button" className="gst-card-num" onClick={() => g.irPara(c.secao)}>
            <span className="rotulo">{c.rotulo}<IconeGestao id={c.icone} tamanho={17} /></span>
            <span className="valor">{c.valor}</span>
            <span className="sub">{c.sub}</span>
          </button>
        ))}
      </div>
      {g.veValores && (
        <div className="gst-grade2" style={{ marginBottom: '1rem' }}>
          <button type="button" className="gst-card-num" onClick={() => g.irPara('painel')}>
            <span className="rotulo">ADR · diária média<IconeGestao id="previsao" tamanho={17} /></span>
            <span className="valor">{n.adr != null ? BRL(n.adr) : '—'}</span>
            <span className="sub">{n.ocupadosNoite > 0 && n.recebidoHoje > 0 ? 'recebido hoje ÷ quartos ocupados' : 'média das diárias vigentes'}</span>
          </button>
          <button type="button" className="gst-card-num" onClick={() => g.irPara('painel')}>
            <span className="rotulo">RevPAR<IconeGestao id="relatorios" tamanho={17} /></span>
            <span className="valor">{n.revpar != null ? BRL(n.revpar) : '—'}</span>
            <span className="sub">ADR × ocupação da noite ({n.ocupacaoPct}%)</span>
          </button>
        </div>
      )}
      <div className="gst-grade2">
        <section className="gst-painel">
          <h3>Próximas chegadas</h3>
          <p className="sub">Check-in a partir das 14h · documento obrigatório</p>
          {g.chegadas.length === 0 && <p className="muted">Nenhuma chegada hoje.</p>}
          {g.chegadas.slice(0, 5).map((c) => (
            <div className="gst-linha-item" key={c.reservaId}>
              <span className="cresce"><b>{c.hospede}</b> · Quarto {c.quarto}
                {c.horaChegada ? <small className="muted"> · prevista {c.horaChegada}</small> : null}</span>
              {c.checkinFeito || c.checkinRecepcaoFeito
                ? <span className="gst-selo verde">Check-in feito</span>
                : <span className="gst-selo ambar">Aguardando</span>}
            </div>
          ))}
          <div className="gst-acoes">
            <button className="btn btn-outline btn-sm" onClick={() => g.irPara('chegadas')}>Ver chegadas de hoje</button>
            <button className="btn btn-outline btn-sm" onClick={() => g.irPara('balcao')}>Balcão rápido</button>
          </div>
        </section>
        <section className="gst-painel">
          <h3>Alertas recentes</h3>
          <p className="sub">Automáticos, das reservas e da operação</p>
          {g.alertasEquipe.length === 0 && g.alertasDoc.length === 0 && (
            <p className="muted">Nenhum alerta automático agora.</p>
          )}
          {g.alertasEquipe.slice(0, 4).map((a, i) => (
            <div className="gst-linha-item" key={`eq-${i}`}>
              <span className="cresce"><b>{nomeSetorBonito(a.para)}:</b> {limparPrefixoAlerta(a.mensagem)}</span>
            </div>
          ))}
          {g.alertasDoc.slice(0, 2).map((a, i) => (
            <div className="gst-linha-item" key={`doc-${i}`}><span className="cresce">{a}</span></div>
          ))}
          <div className="gst-acoes">
            <button className="btn btn-outline btn-sm" onClick={() => g.irPara('alertas')}>Ver todos os alertas</button>
          </div>
        </section>
      </div>
      {tarefas.length > 0 && (
        <section className="gst-painel" style={{ marginTop: '1rem' }}>
          <h3>Suas tarefas ({nomeSetorBonito(g.sessao.setor)})</h3>
          <PainelOperacional
            lang={g.lang} sessao={g.sessao} painel={g.painel}
            limpezas={g.limpezas} limpezasInformadas={g.limpezasInformadas}
            onConcluirLimpeza={(numero) => { void g.concluirLimpeza(numero).catch((e) => g.notify(e instanceof Error ? e.message : 'Não consegui marcar a limpeza.')); }}
          />
        </section>
      )}
    </div>
  );
}

/** Donut clicável (SVG) com legenda. */
function DonutGestao({ titulo, sub, fatias, centro, onClick }: {
  titulo: string; sub: string;
  fatias: { rotulo: string; valor: number; cor: string }[];
  centro: string; onClick: () => void;
}) {
  const total = fatias.reduce((a, f) => a + f.valor, 0);
  let angulo = -Math.PI / 2;
  const caminhos = fatias.filter((f) => f.valor > 0).map((f) => {
    const parte = total > 0 ? f.valor / total : 0;
    const a0 = angulo;
    const a1 = angulo + parte * Math.PI * 2;
    angulo = a1;
    return { ...f, parte, d: parte >= 0.999 ? '' : fatiaPizza(80, 80, 72, a0, a1) };
  });
  return (
    <section className="gst-painel gst-donut" onClick={onClick} role="button" tabIndex={0}
      onKeyDown={(e) => { if (e.key === 'Enter') onClick(); }} aria-label={`${titulo} — abrir`}>
      <h3>{titulo}</h3>
      <p className="sub">{sub}</p>
      <svg viewBox="0 0 160 160" role="img" aria-label={titulo}>
        {total === 0 && <circle cx="80" cy="80" r="72" fill="none" stroke="#d8cfb8" strokeWidth="16" />}
        {caminhos.map((f) => f.d
          ? <path key={f.rotulo} d={f.d} fill={f.cor} stroke="var(--gst-card)" strokeWidth="2" />
          : <circle key={f.rotulo} cx="80" cy="80" r="72" fill={f.cor} />)}
        <circle cx="80" cy="80" r="46" fill="var(--gst-card)" />
        <text x="80" y="86" textAnchor="middle" fontSize="19" fontWeight="700" fill="var(--gst-ink)">{centro}</text>
      </svg>
      <div className="gst-legenda">
        {fatias.map((f) => (
          <span className="item" key={f.rotulo}>
            <span className="ponto" style={{ background: f.cor }} />{f.rotulo}
            <b>{total > 0 ? `${Math.round((f.valor / total) * 100)}%` : '—'}</b>
          </span>
        ))}
      </div>
    </section>
  );
}

/** Série diária derivada das reservas reais (ocupação e receita). */
function serieDiaria(g: GestaoCtx, dias: number) {
  const vendaveis = Math.max(1, g.numeros.vendaveis);
  return Array.from({ length: dias }, (_, i) => {
    const data = hojeMais(i);
    const ocupados = new Set(g.reservas
      .filter((r) => cobreNoite(r, data) && (r.status === 'PAGA' || r.status === 'CONCLUIDA'))
      .map((r) => r.quarto)).size;
    const receitaCheckin = g.reservas
      .filter((r) => reservaAtiva(r) && r.checkin === data)
      .reduce((a, r) => a + (r.total ?? 0), 0);
    return { data, ocupados, pct: Math.round((ocupados / vendaveis) * 100), receitaCheckin };
  });
}

function SecaoPainel({ g }: { g: GestaoCtx }) {
  const n = g.numeros;
  const hoje = hojeMais(0);
  const ocupados = n.ocupadosNoite;
  const livres = Math.max(0, n.vendaveis - ocupados - n.limpezaPendente);
  const tipoDoQuarto = new Map(g.quartos.map((q) => [q.numero, q.tipo]));
  const coresTipo = ['#0d3550', '#1d6fd1', '#7fb3e8', '#f0a22e', '#5f7488', '#166534'];
  const porTipo = new Map<string, number>();
  g.reservas.filter((r) => reservaAtiva(r) && r.checkout >= hoje).forEach((r) => {
    const tipo = tipoDoQuarto.get(r.quarto) ?? 'Quarto';
    porTipo.set(tipo, (porTipo.get(tipo) ?? 0) + (g.veValores ? (r.total ?? 0) : 1));
  });
  const fatiasTipo = [...porTipo.entries()]
    .map(([rotulo, valor], i) => ({ rotulo, valor, cor: coresTipo[i % coresTipo.length] }))
    .sort((a, b) => b.valor - a.valor);
  const statusContagem = (s: string) => g.reservas.filter((r) => r.status === s).length;
  const serie = serieDiaria(g, 30);
  const maxPct = Math.max(10, ...serie.map((d) => d.pct));
  const pontos = serie.map((d, i) => {
    const x = 30 + (i / Math.max(1, serie.length - 1)) * 640;
    const y = 190 - (d.pct / maxPct) * 160;
    return { ...d, x, y };
  });
  const linha = pontos.map((p) => `${p.x.toFixed(1)},${p.y.toFixed(1)}`).join(' ');
  const area = `30,190 ${linha} 670,190`;
  const proximos14 = serie.slice(0, 14);
  const maxReceita = Math.max(1, ...proximos14.map((d) => d.receitaCheckin));
  const ultMes = g.financeiroMensal[g.financeiroMensal.length - 1];
  const penultMes = g.financeiroMensal[g.financeiroMensal.length - 2];
  const variacaoReceita = ultMes && penultMes && penultMes.receita > 0
    ? ((ultMes.receita - penultMes.receita) / penultMes.receita) * 100 : 0;
  return (
    <div>
      <div className="gst-donuts">
        <DonutGestao titulo="Ocupação da noite" sub="Toque para abrir o mapa de ocupação"
          centro={`${n.ocupacaoPct}%`} onClick={() => g.irPara('mapa')}
          fatias={[
            { rotulo: `Ocupados (${ocupados})`, valor: ocupados, cor: '#0d3550' },
            { rotulo: `Livres (${livres})`, valor: livres, cor: '#7fb3e8' },
            { rotulo: `Limpeza (${n.limpezaPendente})`, valor: n.limpezaPendente, cor: '#f0a22e' },
            { rotulo: `Manutenção (${g.manutencoes.length})`, valor: g.manutencoes.length, cor: '#b3402e' },
          ]} />
        <DonutGestao titulo={g.veValores ? 'Vendas por tipo de quarto' : 'Reservas por tipo de quarto'}
          sub="Reservas ativas · toque para ver os quartos"
          centro={String(g.reservas.filter(reservaAtiva).length)} onClick={() => g.irPara('quartos')}
          fatias={fatiasTipo.length > 0 ? fatiasTipo : [{ rotulo: 'Sem reservas ativas', valor: 0, cor: '#d8cfb8' }]} />
        <DonutGestao titulo="Status das reservas" sub="Toque para abrir as reservas"
          centro={String(g.reservas.length)} onClick={() => g.irPara('reservas')}
          fatias={[
            { rotulo: 'Pagas', valor: statusContagem('PAGA'), cor: '#166534' },
            { rotulo: 'Concluídas', valor: statusContagem('CONCLUIDA'), cor: '#1d6fd1' },
            { rotulo: 'Aguardando PIX/trava', valor: statusContagem('AGUARDANDO_PIX') + statusContagem('TRAVADA'), cor: '#f0a22e' },
            { rotulo: 'Canceladas/no-show', valor: statusContagem('CANCELADA') + statusContagem('NO_SHOW'), cor: '#b3402e' },
          ]} />
      </div>
      <section className="gst-painel" style={{ marginBottom: '1rem' }}>
        <h3>Ocupação prevista — próximos 30 dias</h3>
        <p className="sub">Das reservas reais já feitas · pico de {Math.max(0, ...serie.map((d) => d.pct))}% no período</p>
        <svg className="gst-grafico" viewBox="0 0 700 220" role="img" aria-label="Gráfico de linha da ocupação prevista">
          {[0.25, 0.5, 0.75, 1].map((f) => (
            <g key={f}>
              <line x1="30" x2="670" y1={190 - f * 160} y2={190 - f * 160} stroke="var(--gst-line)" strokeDasharray="3 4" />
              <text x="24" y={194 - f * 160} textAnchor="end" fontSize="10" fill="var(--gst-mut)">{Math.round(maxPct * f)}%</text>
            </g>
          ))}
          <polygon points={area} fill="rgba(29,111,209,.16)" />
          <polyline points={linha} fill="none" stroke="#1d6fd1" strokeWidth="3" strokeLinejoin="round" strokeLinecap="round" />
          {pontos.filter((_, i) => i % 3 === 0 || i === pontos.length - 1).map((p) => (
            <circle key={p.data} cx={p.x} cy={p.y} r="4" fill="#1d6fd1" stroke="#fff" strokeWidth="1.6">
              <title>{fmtDataBR(p.data)} · {p.pct}% ({p.ocupados} quartos)</title>
            </circle>
          ))}
          {pontos.filter((_, i) => i % 7 === 0).map((p) => (
            <text key={`t-${p.data}`} x={p.x} y="212" textAnchor="middle" fontSize="10" fill="var(--gst-mut)">
              {fmtDataBR(p.data).slice(0, 5)}
            </text>
          ))}
        </svg>
      </section>
      <div className="gst-grade2">
        <section className="gst-painel">
          <h3>{g.veValores ? 'Receita prevista por dia de check-in' : 'Chegadas previstas por dia'}</h3>
          <p className="sub">Próximos 14 dias, das reservas reais</p>
          <div className="gst-barras">
            {proximos14.map((d) => {
              const chegadasDia = g.reservas.filter((r) => reservaAtiva(r) && r.checkin === d.data).length;
              const valor = g.veValores ? d.receitaCheckin : chegadasDia;
              const teto = g.veValores ? maxReceita : Math.max(1, ...proximos14.map((x) =>
                g.reservas.filter((r) => reservaAtiva(r) && r.checkin === x.data).length));
              return (
                <div className="gst-barra-col" key={d.data}
                  title={`${fmtDataBR(d.data)} · ${g.veValores ? BRL(d.receitaCheckin) : `${chegadasDia} chegada(s)`}`}>
                  <div className="gst-barra" style={{ height: `${Math.max(2, (valor / teto) * 78)}%` }} />
                  <small>{fmtDataBR(d.data).slice(0, 5)}</small>
                </div>
              );
            })}
          </div>
        </section>
        <section className="gst-painel">
          <h3>Indicadores</h3>
          <p className="sub">Calculados dos dados reais{g.podeVerFinanceiro ? ' · receita/lucro são indicadores de apresentação' : ''}</p>
          <div className="gst-legenda">
            <span className="item">Ocupação da noite<b>{n.ocupacaoPct}%</b></span>
            {g.veValores && <span className="item">ADR (diária média)<b>{n.adr != null ? BRL(n.adr) : '—'}</b></span>}
            {g.veValores && <span className="item">RevPAR<b>{n.revpar != null ? BRL(n.revpar) : '—'}</b></span>}
            <span className="item">Reservas ativas<b>{g.reservas.filter(reservaAtiva).length}</b></span>
            <span className="item">Quartos vendáveis<b>{n.vendaveis}</b></span>
            {g.podeVerFinanceiro && (
              <span className="item">Receita (apresentação)
                <b>{BRL(g.receita)} <span className={classeVariacao(variacaoReceita)} style={{ position: 'static' }}>{fmtVariacao(variacaoReceita)}</span></b>
              </span>
            )}
            {g.podeVerFinanceiro && <span className="item">Lucro (apresentação)<b>{BRL(g.lucro)}</b></span>}
          </div>
          <div className="gst-acoes">
            <button className="btn btn-outline btn-sm" onClick={() => g.irPara('previsao')}>Ver previsão 30/90 dias</button>
            {g.podeVerGerencial && (
              <button className="btn btn-outline btn-sm" onClick={() => g.irPara('gerencia')}>KPIs da gerência</button>
            )}
          </div>
        </section>
      </div>
    </div>
  );
}

// ---- Chegadas de hoje, com preferências do hóspede ----
function SecaoChegadas({ g }: { g: GestaoCtx }) {
  const [expandido, setExpandido] = useState<string | null>(null);
  const [ocupado, setOcupado] = useState('');
  const [msg, setMsg] = useState('');
  const [erro, setErro] = useState('');
  const linhaDe = (id: string) => g.reservas.find((r) => r.reservaId === id);
  async function checkin(c: Movimento) {
    if (!c.documento?.trim()) {
      setErro(`Documento obrigatório no check-in: ${c.hospede} ainda não informou CPF/passaporte. Peça o documento e registre em Reservas avançado.`);
      return;
    }
    if (!window.confirm(`Confirmar o check-in de ${c.hospede} (quarto ${c.quarto})? Check-in a partir das 14h.`)) return;
    setOcupado(c.reservaId); setErro(''); setMsg('');
    try {
      await checkinRecepcao(c.reservaId);
      setMsg(`Check-in de ${c.hospede} feito — chave digital liberada no celular.`);
      g.notify(`Check-in de ${c.hospede} feito.`);
      g.atualizar();
    } catch (e) {
      setErro(e instanceof Error ? e.message : 'Não consegui fazer o check-in.');
    } finally { setOcupado(''); }
  }
  async function checkout(c: Movimento) {
    if (!window.confirm(`Confirmar o check-out de ${c.hospede} (quarto ${c.quarto})? O quarto entra em limpeza.`)) return;
    setOcupado(c.reservaId); setErro(''); setMsg('');
    try {
      const extrato = await getExtrato(c.reservaId).catch(() => null);
      if (extrato && extrato.saldoRestante > 0 && g.veValores) {
        setErro(`Saldo pendente de ${BRL(extrato.saldoRestante)} — quite no Balcão rápido antes do check-out.`);
        return;
      }
      await checkoutRecepcao(c.reservaId);
      setMsg(`Check-out de ${c.hospede} feito — quarto em limpeza.`);
      g.notify(`Check-out de ${c.hospede} feito.`);
      g.atualizar();
    } catch (e) {
      setErro(e instanceof Error ? e.message : 'Não consegui fazer o check-out.');
    } finally { setOcupado(''); }
  }
  return (
    <div>
      {erro && <p className="msg erro">{erro}</p>}
      {msg && <p className="msg ok">{msg}</p>}
      <div className="gst-grade2">
        <section className="gst-painel">
          <h3>Chegadas de hoje ({g.chegadas.length})</h3>
          <p className="sub">Check-in a partir das 14h · documento obrigatório</p>
          {g.chegadas.length === 0 && <p className="muted">Nenhuma chegada hoje.</p>}
          {g.chegadas.map((c) => {
            const linha = linhaDe(c.reservaId);
            const feito = c.checkinFeito || c.checkinRecepcaoFeito;
            return (
              <div key={c.reservaId} style={{ borderTop: '1px solid var(--gst-line)', padding: '.6rem 0' }}>
                <div className="gst-linha-item" style={{ borderTop: 'none', padding: 0 }}>
                  {linha?.foto ? <img className="foto-mini" src={linha.foto} alt="" /> : null}
                  <span className="cresce">
                    <b>{c.hospede}</b> · Quarto {c.quarto}
                    <br /><small className="muted">
                      {c.horaChegada ? `Chegada prevista ${c.horaChegada} · ` : ''}
                      {c.documento ? 'Documento registrado' : '⚠ Sem documento'}
                      {g.veValores && linha?.total != null ? ` · ${BRL(linha.total)}` : ''}
                    </small>
                  </span>
                  {linha?.preferencias && (
                    <button className="btn btn-outline btn-sm"
                      onClick={() => setExpandido(expandido === c.reservaId ? null : c.reservaId)}>
                      {expandido === c.reservaId ? 'Ocultar preferências' : 'Preferências'}
                    </button>
                  )}
                  {feito
                    ? <span className="gst-selo verde">Check-in feito</span>
                    : g.podeRecepcao && (
                      <button className="btn btn-gold btn-sm" disabled={ocupado === c.reservaId}
                        onClick={() => void checkin(c)}>Check-in</button>
                    )}
                </div>
                {expandido === c.reservaId && linha?.preferencias && (
                  <div style={{ marginTop: '.5rem' }}>
                    <PrefsResumo prefs={linha.preferencias} lang={g.lang} />
                  </div>
                )}
              </div>
            );
          })}
        </section>
        <section className="gst-painel">
          <h3>Saídas de hoje ({g.saidas.length})</h3>
          <p className="sub">Check-out até as 12h · trava de 10 min para concluir pelo app</p>
          {g.saidas.length === 0 && <p className="muted">Nenhuma saída hoje.</p>}
          {g.saidas.map((c) => (
            <div className="gst-linha-item" key={c.reservaId}>
              <span className="cresce"><b>{c.hospede}</b> · Quarto {c.quarto}
                <br /><small className="muted">Desde {fmtDataBR(c.checkin)}</small></span>
              {c.checkoutFeito
                ? <span className="gst-selo verde">Check-out feito</span>
                : g.podeRecepcao && (
                  <button className="btn btn-gold btn-sm" disabled={ocupado === c.reservaId}
                    onClick={() => void checkout(c)}>Check-out</button>
                )}
            </div>
          ))}
        </section>
      </div>
    </div>
  );
}

// ---- Previsão 30/90 dias das reservas futuras reais ----
function SecaoPrevisao({ g }: { g: GestaoCtx }) {
  const [dias, setDias] = useState<30 | 90>(30);
  const serie = serieDiaria(g, dias);
  const pico = serie.reduce((a, d) => (d.pct > a.pct ? d : a), serie[0]);
  const lotados = serie.filter((d) => d.pct >= 90);
  const receitaPrevista = g.reservas
    .filter((r) => reservaAtiva(r) && r.checkin >= hojeMais(0) && r.checkin < hojeMais(dias))
    .reduce((a, r) => a + (r.total ?? 0), 0);
  const media = Math.round(serie.reduce((a, d) => a + d.pct, 0) / Math.max(1, serie.length));
  const maxPct = Math.max(10, ...serie.map((d) => d.pct));
  return (
    <div>
      <div className="filtros" style={{ marginBottom: '1rem', display: 'flex', gap: '.5rem' }}>
        {([30, 90] as const).map((d) => (
          <button key={d} className={`chip${dias === d ? ' ativo' : ''}`} onClick={() => setDias(d)}>
            Próximos {d} dias
          </button>
        ))}
      </div>
      <div className="gst-cards">
        <div className="gst-card-num">
          <span className="rotulo">Ocupação média</span>
          <span className="valor">{media}%</span>
          <span className="sub">nos próximos {dias} dias</span>
        </div>
        <div className="gst-card-num">
          <span className="rotulo">Dia de pico</span>
          <span className="valor">{pico ? `${pico.pct}%` : '—'}</span>
          <span className="sub">{pico ? `${fmtDataBR(pico.data)} · ${pico.ocupados} quartos` : ''}</span>
        </div>
        <div className="gst-card-num">
          <span className="rotulo">{g.veValores ? 'Receita prevista' : 'Dias lotados'}</span>
          <span className="valor">{g.veValores ? BRL(receitaPrevista) : String(lotados.length)}</span>
          <span className="sub">
            {g.veValores
              ? `check-ins dos próximos ${dias} dias · ${lotados.length} dia(s) com 90%+`
              : 'dias com 90% ou mais de ocupação'}
          </span>
        </div>
      </div>
      <section className="gst-painel">
        <h3>Ocupação dia a dia</h3>
        <p className="sub">Barras azul-marinho · passe o mouse para ver o dia</p>
        <div className="gst-barras" style={{ gap: dias === 90 ? 2 : 6 }}>
          {serie.map((d) => (
            <div className="gst-barra-col" key={d.data}
              title={`${fmtDataBR(d.data)} · ${d.pct}% (${d.ocupados}/${g.numeros.vendaveis} quartos)${g.veValores ? ` · ${BRL(d.receitaCheckin)} em check-ins` : ''}`}>
              <div className={`gst-barra${d.pct >= 90 ? '' : ' clara'}`}
                style={{ height: `${Math.max(2, (d.pct / maxPct) * 78)}%` }} />
              {(dias === 30 ? true : Number(d.data.slice(8, 10)) % 7 === 1) && (
                <small>{fmtDataBR(d.data).slice(0, 5)}</small>
              )}
            </div>
          ))}
        </div>
        {lotados.length > 0 && (
          <p style={{ marginTop: '.8rem' }}>
            <b>Dias lotados (90%+):</b>{' '}
            {lotados.map((d) => `${fmtDataBR(d.data)} (${d.pct}%)`).join(' · ')}
          </p>
        )}
        <p className="muted" style={{ marginTop: '.6rem' }}>
          Previsão só das reservas já feitas no app/balcão — sem sincronização automática
          com Booking/Airbnb.
        </p>
      </section>
    </div>
  );
}

// ---- Mapa de ocupação: grade quartos × dias + blocos por andar ----
function SecaoMapa({ g }: { g: GestaoCtx }) {
  const [dias, setDias] = useState(14);
  const [sel, setSel] = useState<Quarto | null>(null);
  const datas = Array.from({ length: dias }, (_, i) => hojeMais(i));
  const reservaDoQuartoDia = (quarto: number, data: string) =>
    g.reservas.find((r) => r.quarto === quarto && cobreNoite(r, data));
  return (
    <div>
      <section className="gst-painel" style={{ marginBottom: '1rem' }}>
        <h3>Quartos hoje, por andar</h3>
        <p className="sub">{g.quartos.length} quartos no inventário · {g.numeros.vendaveis} vendáveis hoje</p>
        <BlocosQuartos g={g} selecionado={sel?.numero} onSelecionar={setSel} />
        {sel && (
          <p className="gst-aviso" style={{ marginTop: '.6rem' }}>
            <b>Quarto {sel.numero}</b> · {sel.tipo} · {sel.vista} · até {sel.capacidade} hóspedes
            {g.veValores ? ` · ${BRL(sel.diariaEfetiva ?? sel.diaria)}/noite` : ''}
            {sel.emManutencao ? ` · em manutenção${sel.manutencaoMotivo ? `: ${sel.manutencaoMotivo}` : ''}` : ''}
            {sel.emLimpeza ? ' · aguardando limpeza' : ''}
          </p>
        )}
      </section>
      <section className="gst-painel">
        <h3>Grade quartos × dias</h3>
        <p className="sub">Cada célula é uma noite do quarto</p>
        <div className="filtros" style={{ display: 'flex', gap: '.5rem', marginBottom: '.8rem' }}>
          {[7, 14, 30].map((d) => (
            <button key={d} className={`chip${dias === d ? ' ativo' : ''}`} onClick={() => setDias(d)}>{d} dias</button>
          ))}
        </div>
        <div className="gst-legenda-mapa">
          <span><i style={{ background: '#0d3550' }} />Ocupado</span>
          <span><i style={{ background: '#cdeeda' }} />Livre</span>
          <span><i style={{ background: '#f6c97b' }} />Limpeza (hoje)</span>
          <span><i style={{ background: '#ef9a8a' }} />Manutenção</span>
        </div>
        <div className="gst-mapa-grade">
          <table>
            <thead>
              <tr>
                <th style={{ textAlign: 'left' }}>Quarto</th>
                {datas.map((d) => <th key={d}>{fmtDataBR(d).slice(0, 5)}</th>)}
              </tr>
            </thead>
            <tbody>
              {[...g.quartos].sort((a, b) => a.numero - b.numero).map((q) => (
                <tr key={q.numero}>
                  <td className="q">{q.numero}</td>
                  {datas.map((d, i) => {
                    const r = reservaDoQuartoDia(q.numero, d);
                    const estado = q.emManutencao ? 'manutencao'
                      : i === 0 && q.emLimpeza ? 'limpeza'
                      : r ? 'ocupado' : 'livre';
                    return (
                      <td key={d} title={`${q.numero} · ${fmtDataBR(d)}${r ? ` · ${r.hospede}` : ''}`}>
                        <span className={`gst-celula ${estado}`} />
                      </td>
                    );
                  })}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </section>
    </div>
  );
}

// ---- Risco / no-show derivado das reservas ----
function SecaoRisco({ g }: { g: GestaoCtx }) {
  const [ocupado, setOcupado] = useState('');
  const [msg, setMsg] = useState('');
  const [erro, setErro] = useState('');
  async function noShow(r: PainelEquipeLinha) {
    if (!window.confirm(`Marcar a reserva de ${r.hospede} (quarto ${r.quarto}) como no-show? A multa de 1ª diária é aplicada e o quarto fica livre.`)) return;
    setOcupado(r.reservaId); setErro(''); setMsg('');
    try {
      const feita = await marcarNoShow(r.reservaId);
      setMsg(`No-show registrado — multa de ${BRL(feita.multaCancelamento)}, quarto ${feita.quartoNumero} livre.`);
      g.notify('No-show registrado.');
      g.atualizar();
    } catch (e) {
      setErro(e instanceof Error ? e.message : 'Não consegui marcar o no-show.');
    } finally { setOcupado(''); }
  }
  const selo = { alto: 'vermelho', medio: 'ambar', baixo: 'azul' } as const;
  return (
    <div>
      {erro && <p className="msg erro">{erro}</p>}
      {msg && <p className="msg ok">{msg}</p>}
      <section className="gst-painel">
        <h3>Reservas em risco ({g.riscoLista.length})</h3>
        <p className="sub">
          Alerta derivado das reservas reais: PIX pendente (30 min), trava de pagamento (15 min),
          check-in bloqueado e hóspede que não chegou. Reembolso: gratuito até 48h antes;
          dentro da janela, multa de 1 diária.
        </p>
        {g.riscoLista.length === 0 && <p className="muted">Nenhuma reserva em risco agora. ✓</p>}
        {g.riscoLista.map(({ reserva: r, nivel, motivos }) => (
          <div className="gst-linha-item" key={r.reservaId}>
            <span className={`gst-selo ${selo[nivel]}`}>Risco {nivel}</span>
            <span className="cresce">
              <b>{r.hospede}</b> · Quarto {r.quarto} · {fmtDataBR(r.checkin)} → {fmtDataBR(r.checkout)}
              {g.veValores && r.total != null ? ` · ${BRL(r.total)}` : ''}
              <br /><small className="muted">{motivos.join(' · ')}</small>
            </span>
            <button className="btn btn-outline btn-sm"
              onClick={() => { g.setReservaSel(r.reservaId); g.irPara('reservas-avancado'); }}>
              Abrir reserva
            </button>
            {g.podeNoShow && r.status === 'PAGA' && !r.checkinFeito && r.checkin < hojeMais(0) && (
              <button className="btn btn-gold btn-sm" disabled={ocupado === r.reservaId}
                onClick={() => void noShow(r)}>Marcar no-show</button>
            )}
          </div>
        ))}
      </section>
    </div>
  );
}


// ---- Hóspedes: busca nome/CPF/passaporte + perfil recorrente ----
function SecaoHospedes({ g }: { g: GestaoCtx }) {
  const [termo, setTermo] = useState(g.buscaHospede);
  useEffect(() => { setTermo(g.buscaHospede); }, [g.buscaHospede]);
  const [usuarios, setUsuarios] = useState<UsuarioAdmin[] | null>(null);
  const [semAcessoUsuarios, setSemAcessoUsuarios] = useState(false);
  const [selNome, setSelNome] = useState('');
  useEffect(() => {
    // Lista de usuários é restrita à direção: cargo sem acesso nem chama
    // a API (sem 403 no console); a tela usa só as reservas do painel.
    if (!g.podeVerEquipe) { setSemAcessoUsuarios(true); return; }
    listarUsuarios()
      .then(setUsuarios)
      .catch(() => setSemAcessoUsuarios(true));
  }, [g.podeVerEquipe]);
  // Documento conhecido: chegadas/saídas de hoje trazem CPF/passaporte.
  const documentoPorReserva = new Map(
    [...g.chegadas, ...g.saidas].map((m) => [m.reservaId, m.documento]),
  );
  const documentoPorNome = new Map<string, string>();
  g.reservas.forEach((r) => {
    const doc = documentoPorReserva.get(r.reservaId);
    if (doc) documentoPorNome.set(normCargo(r.hospede), doc);
  });
  interface PerfilHospede {
    nome: string; reservas: PainelEquipeLinha[]; pontos: number | null;
    plano: string | null; email: string; documento: string;
  }
  const perfis = new Map<string, PerfilHospede>();
  g.reservas.forEach((r) => {
    const chave = normCargo(r.hospede);
    const atual = perfis.get(chave) ?? {
      nome: r.hospede, reservas: [], pontos: null, plano: null, email: '',
      documento: documentoPorNome.get(chave) ?? '',
    };
    atual.reservas.push(r);
    perfis.set(chave, atual);
  });
  (usuarios ?? []).filter((u) => u.tipo === 'Hóspede').forEach((u) => {
    const chave = normCargo(u.nome);
    const atual = perfis.get(chave) ?? {
      nome: u.nome, reservas: [], pontos: null, plano: null, email: '',
      documento: documentoPorNome.get(chave) ?? '',
    };
    atual.pontos = u.pontos;
    atual.plano = u.plano;
    atual.email = u.usuario;
    perfis.set(chave, atual);
  });
  const termoNorm = normCargo(termo);
  const termoDigitos = termo.replace(/\D/g, '');
  const lista = [...perfis.values()]
    .filter((p) => !termoNorm
      || normCargo(p.nome).includes(termoNorm)
      || normCargo(p.email).includes(termoNorm)
      || (termoDigitos.length >= 3 && p.documento.replace(/\D/g, '').includes(termoDigitos))
      || normCargo(p.documento).includes(termoNorm))
    .sort((a, b) => b.reservas.length - a.reservas.length || a.nome.localeCompare(b.nome));
  const sel = lista.find((p) => normCargo(p.nome) === normCargo(selNome)) ?? null;
  return (
    <div>
      <section className="gst-painel" style={{ marginBottom: '1rem' }}>
        <h3>Buscar hóspede</h3>
        <p className="sub">Por nome, e-mail, CPF ou passaporte</p>
        <input type="search" value={termo} onChange={(e) => setTermo(e.target.value)}
          placeholder="Ex.: Maria, 123.456.789-00, passaporte…" aria-label="Buscar hóspede"
          style={{ width: '100%', maxWidth: 520 }} />
        {semAcessoUsuarios && (
          <p className="muted" style={{ marginTop: '.5rem' }}>
            Pontos e plano vêm da lista de usuários (restrita à direção) — mostrando o
            histórico das reservas do seu painel.
          </p>
        )}
      </section>
      <div className="gst-grade2">
        <section className="gst-painel">
          <h3>Hóspedes ({lista.length})</h3>
          {lista.length === 0 && <p className="muted">Nenhum hóspede encontrado.</p>}
          {lista.slice(0, 40).map((p) => (
            <div className="gst-linha-item" key={p.nome}>
              <span className="cresce">
                <b>{p.nome}</b>
                {p.reservas.length >= 2 && <> <span className="gst-selo azul">Recorrente</span></>}
                <br /><small className="muted">
                  {p.reservas.length} reserva(s)
                  {p.pontos != null ? ` · ${p.pontos} pontos` : ''}
                  {p.plano ? ` · plano ${p.plano}` : ''}
                  {p.documento ? ` · doc. ${p.documento}` : ''}
                </small>
              </span>
              <button className="btn btn-outline btn-sm" onClick={() => setSelNome(p.nome)}>Perfil</button>
            </div>
          ))}
        </section>
        <section className="gst-painel">
          <h3>{sel ? sel.nome : 'Perfil do hóspede'}</h3>
          {!sel && <p className="muted">Toque em “Perfil” para ver histórico, pontos e preferências.</p>}
          {sel && (
            <div>
              <div className="gst-legenda" style={{ marginBottom: '.7rem' }}>
                <span className="item">Reservas no histórico<b>{sel.reservas.length}</b></span>
                <span className="item">Pontos do clube<b>{sel.pontos ?? '—'}</b></span>
                <span className="item">Plano<b>{sel.plano ?? 'Sem plano'}</b></span>
                {g.veValores && (
                  <span className="item">Total em reservas
                    <b>{BRL(sel.reservas.reduce((a, r) => a + (r.total ?? 0), 0))}</b></span>
                )}
                {sel.documento && <span className="item">Documento<b>{sel.documento}</b></span>}
              </div>
              {[...sel.reservas].sort((a, b) => b.checkin.localeCompare(a.checkin)).map((r) => (
                <div className="gst-linha-item" key={r.reservaId}>
                  <span className="cresce">
                    Quarto {r.quarto} · {fmtDataBR(r.checkin)} → {fmtDataBR(r.checkout)}
                    <br /><small className="muted">{r.status}{g.veValores && r.total != null ? ` · ${BRL(r.total)}` : ''}</small>
                  </span>
                  {r.preferencias && <span className="gst-selo verde">Tem preferências</span>}
                </div>
              ))}
              {sel.reservas.find((r) => r.preferencias)?.preferencias && (
                <div style={{ marginTop: '.7rem' }}>
                  <h4>Preferências registradas</h4>
                  <PrefsResumo
                    prefs={sel.reservas.find((r) => r.preferencias)!.preferencias!}
                    lang={g.lang} />
                </div>
              )}
            </div>
          )}
        </section>
      </div>
    </div>
  );
}

// ---- Balcão rápido: check-in/out, nova reserva e pagamento ----
interface RegistroCaixa {
  id: string; quando: string; tipo: string; descricao: string; valor: number; por: string;
}
function SecaoBalcao({ g }: { g: GestaoCtx }) {
  const [busca, setBusca] = useState('');
  const [selId, setSelId] = useState(g.reservaSel);
  const [detalhe, setDetalhe] = useState<Reserva | null>(null);
  const [valorPagamento, setValorPagamento] = useState('');
  const [meio, setMeio] = useState<'PIX' | 'CARTAO' | 'DINHEIRO'>('PIX');
  const [tipoPagamento, setTipoPagamento] = useState<'sinal' | 'parcial' | 'total'>('total');
  const [ocupado, setOcupado] = useState(false);
  const [msg, setMsg] = useState('');
  const [erro, setErro] = useState('');
  // Nova reserva no balcão
  const [nomeNovo, setNomeNovo] = useState('');
  const [docNovo, setDocNovo] = useState('');
  const [ciNovo, setCiNovo] = useState(hojeMais(0));
  const [coNovo, setCoNovo] = useState(hojeMais(1));
  const [quartoNovo, setQuartoNovo] = useState(0);
  const [livres, setLivres] = useState<{ numero: number; tipo: string; diaria: number }[]>([]);

  const candidatas = g.reservas.filter((r) => reservaAtiva(r)
    && (!busca.trim() || normCargo(r.hospede).includes(normCargo(busca))
      || String(r.quarto) === busca.trim() || normCargo(r.reservaId).includes(normCargo(busca))))
    .slice(0, 12);
  const sel = g.reservas.find((r) => r.reservaId === selId) ?? null;

  useEffect(() => {
    if (!selId) { setDetalhe(null); return; }
    buscarReserva(selId).then(setDetalhe).catch(() => setDetalhe(null));
  }, [selId]);
  useEffect(() => {
    if (coNovo > ciNovo) {
      quartosLivres(ciNovo, coNovo).then((l) => {
        setLivres(l);
        if (l.length > 0 && !l.some((q) => q.numero === quartoNovo)) setQuartoNovo(l[0].numero);
      }).catch(() => setLivres([]));
    } else setLivres([]);
  }, [ciNovo, coNovo]); // eslint-disable-line react-hooks/exhaustive-deps

  async function acao(fn: () => Promise<string>) {
    if (ocupado) return;
    setOcupado(true); setErro(''); setMsg('');
    try {
      const texto = await fn();
      setMsg(texto);
      g.notify(texto);
      g.atualizar();
      if (selId) buscarReserva(selId).then(setDetalhe).catch(() => undefined);
    } catch (e) {
      setErro(e instanceof Error ? e.message : 'Não consegui concluir a ação.');
    } finally { setOcupado(false); }
  }
  const saldo = detalhe?.saldoRestante ?? null;

  async function pagar() {
    if (!sel) return;
    const valor = parseNumeroBR(valorPagamento);
    if (tipoPagamento !== 'total' && !(valor > 0)) {
      setErro('Informe o valor do sinal/parcial.');
      return;
    }
    if (tipoPagamento === 'total') {
      await acao(async () => {
        if (meio === 'PIX' && detalhe && !detalhe.pagoCom && detalhe.status !== 'PAGA') {
          await gerarPix(sel.reservaId);
          const r = await simularPixPago(sel.reservaId);
          return `Pagamento total via PIX confirmado (simulado) — reserva ${r.id} paga.`;
        }
        const r = await quitarSaldo(sel.reservaId, meio === 'DINHEIRO' ? 'PIX' : meio);
        if (r.saldoRestante > 0 || r.pixCopiaCola) {
          return 'PIX gerado e aguardando pagamento — o saldo ainda não baixou. Confirme quando o hóspede pagar.';
        }
        return `Saldo quitado no balcão (${meio.toLowerCase()}) — reserva ${r.id} sem saldo.`;
      });
      return;
    }
    // Sinal/parcial: o backend não tem endpoint de valor parcial — o
    // recebimento fica registrado no caixa da gestão e o saldo da
    // reserva só baixa na quitação total (endpoint existente).
    await acao(async () => {
      const registros = g.lerPersistido<RegistroCaixa[]>('caixaGestao', []);
      const novo: RegistroCaixa = {
        id: `${Date.now()}`, quando: new Date().toISOString(),
        tipo: tipoPagamento === 'sinal' ? 'Sinal' : 'Parcial',
        descricao: `${tipoPagamento === 'sinal' ? 'Sinal' : 'Pagamento parcial'} · ${sel.hospede} · quarto ${sel.quarto} · ${meio}`,
        valor, por: g.sessao.nome,
      };
      await g.persistir('caixaGestao', [novo, ...registros].slice(0, 200));
      return `${novo.tipo} de ${BRL(valor)} registrado no caixa. O saldo da reserva baixa na quitação total (o servidor não tem pagamento parcial).`;
    });
  }

  async function novaReserva() {
    if (!nomeNovo.trim()) { setErro('Informe o nome do hóspede.'); return; }
    if (coNovo <= ciNovo) { setErro('O check-out precisa ser depois do check-in (mínimo de 1 diária).'); return; }
    if (!quartoNovo) { setErro('Nenhum quarto livre nessas datas.'); return; }
    await acao(async () => {
      const r = await criarReserva(quartoNovo, nomeNovo.trim(), ciNovo, coNovo,
        null, 0, docNovo.trim() || null, docNovo.trim() ? 'CPF' : null);
      setSelId(r.id);
      g.setReservaSel(r.id);
      return `Reserva ${r.id} criada no balcão — quarto ${r.quartoNumero}, ${fmtDataBR(r.checkin)} → ${fmtDataBR(r.checkout)}. Trava de 15 min para pagar.`;
    });
  }

  if (!g.podeRecepcao) {
    return <p className="gst-aviso">O balcão rápido é da Recepção e da direção. Seu cargo acompanha as chegadas em “Chegadas de hoje”.</p>;
  }
  return (
    <div>
      {erro && <p className="msg erro">{erro}</p>}
      {msg && <p className="msg ok">{msg}</p>}
      <div className="gst-grade2">
        <section className="gst-painel">
          <h3>Reserva no balcão</h3>
          <p className="sub">Busque pelo nome, quarto ou código</p>
          <input type="search" value={busca} onChange={(e) => setBusca(e.target.value)}
            placeholder="Buscar reserva…" aria-label="Buscar reserva no balcão"
            style={{ width: '100%', marginBottom: '.6rem' }} />
          {candidatas.map((r) => (
            <div className="gst-linha-item" key={r.reservaId}>
              <span className="cresce"><b>{r.hospede}</b> · Quarto {r.quarto}
                <br /><small className="muted">{fmtDataBR(r.checkin)} → {fmtDataBR(r.checkout)} · {r.status}</small></span>
              <button className={`btn btn-sm ${selId === r.reservaId ? 'btn-gold' : 'btn-outline'}`}
                onClick={() => { setSelId(r.reservaId); g.setReservaSel(r.reservaId); }}>
                {selId === r.reservaId ? 'Selecionada' : 'Selecionar'}
              </button>
            </div>
          ))}
          {candidatas.length === 0 && <p className="muted">Nenhuma reserva ativa encontrada.</p>}
        </section>
        <section className="gst-painel">
          <h3>Ações rápidas</h3>
          {!sel && <p className="muted">Selecione uma reserva ao lado.</p>}
          {sel && (
            <div>
              <p>
                <b>{sel.hospede}</b> · Quarto {sel.quarto} · {fmtDataBR(sel.checkin)} → {fmtDataBR(sel.checkout)}
                <br /><small className="muted">
                  Status {sel.status}
                  {g.veValores && detalhe ? ` · total ${BRL(detalhe.totalGeral)} · pago ${BRL(detalhe.valorPago)} · saldo ${BRL(detalhe.saldoRestante)}` : ''}
                </small>
              </p>
              <div className="gst-acoes">
                <button className="btn btn-gold btn-sm" disabled={ocupado || !!sel.checkinFeito}
                  onClick={() => void acao(async () => {
                    if (detalhe && !detalhe.documento?.trim()) {
                      throw new Error('Documento obrigatório no check-in: registre CPF/passaporte em Reservas avançado antes.');
                    }
                    await checkinRecepcao(sel.reservaId);
                    return `Check-in de ${sel.hospede} feito.`;
                  })}>Check-in (14h)</button>
                <button className="btn btn-gold btn-sm" disabled={ocupado}
                  onClick={() => void acao(async () => {
                    if (saldo != null && saldo > 0) throw new Error(`Saldo pendente de ${BRL(saldo)} — quite antes do check-out.`);
                    await checkoutRecepcao(sel.reservaId);
                    return `Check-out de ${sel.hospede} feito — quarto em limpeza.`;
                  })}>Check-out (12h)</button>
                <button className="btn btn-outline btn-sm"
                  onClick={() => { g.setReservaSel(sel.reservaId); g.irPara('reservas-avancado'); }}>
                  Alterar / realocar
                </button>
              </div>
              <h4 style={{ marginTop: '1rem' }}>Pagamento no balcão</h4>
              <div className="campo-row">
                <div className="campo">
                  <label>Tipo</label>
                  <select value={tipoPagamento} onChange={(e) => setTipoPagamento(e.target.value as typeof tipoPagamento)}>
                    <option value="sinal">Sinal (valor escolhido)</option>
                    <option value="parcial">Parcial (valor escolhido)</option>
                    <option value="total">Total / quitar saldo</option>
                  </select>
                </div>
                <div className="campo">
                  <label>Meio</label>
                  <select value={meio} onChange={(e) => setMeio(e.target.value as typeof meio)}>
                    <option value="PIX">PIX</option>
                    <option value="CARTAO">Cartão</option>
                    <option value="DINHEIRO">Dinheiro</option>
                  </select>
                </div>
                {tipoPagamento !== 'total' && (
                  <div className="campo">
                    <label>Valor (R$)</label>
                    <input inputMode="decimal" value={valorPagamento}
                      onChange={(e) => setValorPagamento(e.target.value)} placeholder="0,00" />
                  </div>
                )}
              </div>
              <div className="gst-acoes">
                <button className="btn btn-gold btn-sm" disabled={ocupado} onClick={() => void pagar()}>
                  {tipoPagamento === 'total' ? 'Quitar total' : 'Registrar recebimento'}
                </button>
              </div>
              <p className="muted" style={{ fontSize: '.85rem' }}>
                Pagamento simulado nesta versão. Sinal/parcial fica registrado no caixa da
                gestão; o saldo da reserva baixa na quitação total.
              </p>
            </div>
          )}
        </section>
      </div>
      <section className="gst-painel" style={{ marginTop: '1rem' }}>
        <h3>Nova reserva no balcão</h3>
        <p className="sub">Mínimo de 1 diária · trava de 15 min para pagar · PIX expira em 30 min</p>
        <div className="campo-row">
          <div className="campo"><label>Nome do hóspede</label>
            <input value={nomeNovo} onChange={(e) => setNomeNovo(e.target.value)} placeholder="Nome completo" /></div>
          <div className="campo"><label>Documento (CPF/passaporte)</label>
            <input value={docNovo} onChange={(e) => setDocNovo(e.target.value)} placeholder="Obrigatório no check-in" /></div>
          <div className="campo"><label>Check-in (dd/mm/aaaa)</label>
            <CampoDataBR valorIso={ciNovo} onIso={setCiNovo} rotulo="Check-in" /></div>
          <div className="campo"><label>Check-out (dd/mm/aaaa)</label>
            <CampoDataBR valorIso={coNovo} onIso={setCoNovo} rotulo="Check-out" /></div>
          <div className="campo"><label>Quarto livre</label>
            <select value={quartoNovo} onChange={(e) => setQuartoNovo(+e.target.value)}>
              {livres.length === 0 && <option value={0}>Nenhum livre</option>}
              {livres.map((q) => (
                <option key={q.numero} value={q.numero}>
                  {q.numero} — {q.tipo}{g.veValores ? ` · ${BRL(q.diaria)}/noite` : ''}
                </option>
              ))}
            </select></div>
        </div>
        <div className="gst-acoes">
          <button className="btn btn-gold btn-sm" disabled={ocupado} onClick={() => void novaReserva()}>
            Criar reserva
          </button>
          <span className="muted">{livres.length} quarto(s) livre(s) no período</span>
        </div>
      </section>
    </div>
  );
}

// ---- Quartos: blocos por andar + gestão existente ----
function SecaoQuartos({ g }: { g: GestaoCtx }) {
  const [sel, setSel] = useState<Quarto | null>(null);
  return (
    <div>
      <section className="gst-painel" style={{ marginBottom: '1rem' }}>
        <h3>Quartos por andar</h3>
        <p className="sub">{g.quartos.length} quartos · andares derivados do inventário</p>
        <BlocosQuartos g={g} selecionado={sel?.numero} onSelecionar={setSel} />
        {sel && (
          <p className="gst-aviso" style={{ marginTop: '.6rem' }}>
            <b>Quarto {sel.numero}</b> · {sel.nome} · {sel.vista} · {sel.metragemM2} m² · até {sel.capacidade} hóspedes
            {g.veValores ? ` · diária ${BRL(sel.diariaEfetiva ?? sel.diaria)}${sel.descontoPercentual ? ` (desconto de ${sel.descontoPercentual}%)` : ''}` : ''}
            <br />{sel.descricao}
          </p>
        )}
      </section>
      {g.sessao.podeGerenciarQuartos
        ? <GestaoQuartos lang={g.lang} sessao={g.sessao} notify={g.notify} />
        : <p className="gst-aviso">A edição de quartos (tipo, diária, novo quarto) é da direção — seu cargo acompanha os blocos acima.</p>}
      {g.lideranca && g.veValores && <DescontoDiaria lang={g.lang} sessao={g.sessao} notify={g.notify} />}
    </div>
  );
}

// ---- Atendimento: chat ao vivo existente ----
function SecaoAtendimento({ g }: { g: GestaoCtx }) {
  if (!g.canalChat) {
    return (
      <div>
        <p className="gst-aviso">
          Seu cargo não atende um canal do chat ao vivo (Recepção, Concierge, Spa e
          Restaurante atendem). As conversas dos hóspedes chegam para esses setores.
        </p>
        <section className="gst-painel" style={{ marginTop: '1rem' }}>
          <h3>Alertas do atendimento</h3>
          {g.alertasEquipe.length === 0 && <p className="muted">Nenhum alerta agora.</p>}
          {g.alertasEquipe.slice(0, 6).map((a, i) => (
            <div className="alerta" key={i}><strong>{nomeSetorBonito(a.para)}:</strong> {limparPrefixoAlerta(a.mensagem)}</div>
          ))}
        </section>
      </div>
    );
  }
  return (
    <div>
      <style>{`
        .chat-equipe-paineis:has(.chat-equipe-lista > p.muted) .chat-equipe-conversa .chat-vazio{font-size:0}
        .chat-equipe-paineis:has(.chat-equipe-lista > p.muted) .chat-equipe-conversa .chat-vazio::after{
          content:'Selecione uma conversa para responder.';font-size:.95rem}
      `}</style>
      <ChatEquipe lang={g.lang} notify={g.notify} />
    </div>
  );
}

// ---- Agendamentos: extras/spa das reservas reais ----
function SecaoAgendamentos({ g }: { g: GestaoCtx }) {
  const [itens, setItens] = useState<{ reserva: PainelEquipeLinha; rotulo: string; detalhe: string; valor: number }[] | null>(null);
  const [erro, setErro] = useState('');
  useEffect(() => {
    const hoje = hojeMais(0);
    const candidatas = g.reservas
      .filter((r) => reservaAtiva(r) && r.checkout >= hoje && r.checkin <= hojeMais(14))
      .slice(0, 40);
    let vivo = true;
    Promise.allSettled(candidatas.map((r) => buscarReserva(r.reservaId))).then((resultados) => {
      if (!vivo) return;
      const lista: { reserva: PainelEquipeLinha; rotulo: string; detalhe: string; valor: number }[] = [];
      resultados.forEach((res, i) => {
        if (res.status !== 'fulfilled') return;
        const detalhe = res.value;
        (detalhe.adicionais ?? []).forEach((a) => lista.push({
          reserva: candidatas[i], rotulo: a.descricao,
          detalhe: `${a.quantidade}× · estadia ${fmtDataBR(detalhe.checkin)} → ${fmtDataBR(detalhe.checkout)}`,
          valor: a.valor,
        }));
        (detalhe.consumos ?? [])
          .filter((c) => normCargo(c.setor) === 'spa')
          .forEach((c) => lista.push({
            reserva: candidatas[i], rotulo: `Spa · ${c.descricao}`,
            detalhe: fmtDataHoraBR(c.quando) || 'lançado no fólio', valor: c.valor,
          }));
      });
      setItens(lista);
    }).catch(() => { if (vivo) setErro('Não consegui carregar os agendamentos.'); });
    return () => { vivo = false; };
  }, [g.reservas]);
  return (
    <section className="gst-painel">
      <h3>Spa, transfer e café agendados</h3>
      <p className="sub">Extras das reservas dos próximos 14 dias e consumos de spa no fólio</p>
      {erro && <p className="msg erro">{erro}</p>}
      {itens === null && !erro && <p className="muted">Carregando agendamentos…</p>}
      {itens !== null && itens.length === 0 && <p className="muted">Nenhum agendamento nas reservas próximas.</p>}
      {(itens ?? []).map((item, i) => (
        <div className="gst-linha-item" key={i}>
          <span className="gst-selo azul">{item.rotulo.split('·')[0].trim()}</span>
          <span className="cresce">
            <b>{item.reserva.hospede}</b> · Quarto {item.reserva.quarto}
            <br /><small className="muted">{item.rotulo} · {item.detalhe}</small>
          </span>
          {g.veValores && <b>{BRL(item.valor)}</b>}
        </div>
      ))}
      <div className="gst-acoes">
        <button className="btn btn-outline btn-sm" onClick={() => g.irPara('atendimento')}>Falar com o hóspede no chat</button>
        <button className="btn btn-outline btn-sm" onClick={() => g.irPara('reservas')}>Lançar consumo no fólio</button>
      </div>
    </section>
  );
}

// ---- Pacotes & cupons: cupons + precificação existentes ----
function SecaoPacotes({ g }: { g: GestaoCtx }) {
  return (
    <div>
      <div className="gst-grade3" style={{ marginBottom: '1rem' }}>
        {[
          { nome: 'Spa', texto: 'Massagem e tratamentos lançados no fólio do hóspede.' },
          { nome: 'Transfer', texto: 'Aeroporto ↔ hotel, agendado na reserva.' },
          { nome: 'Café da manhã', texto: 'Das 6h30 às 11h, incluso nos planos Plus e Premium.' },
        ].map((p) => (
          <section className="gst-painel" key={p.nome}>
            <h3>{p.nome}</h3>
            <p className="muted">{p.texto}</p>
            <div className="gst-acoes">
              <button className="btn btn-outline btn-sm" onClick={() => g.irPara('agendamentos')}>Ver agendamentos</button>
            </div>
          </section>
        ))}
      </div>
      {g.ehGG ? (
        <section className="gst-painel">
          <h3>Cupons e precificação</h3>
          <p className="sub">Só o Gerente Geral edita — vale na hora no site do hóspede</p>
          <PrecificacaoForm lang={g.lang} />
          <CuponsForm lang={g.lang} />
        </section>
      ) : (
        <p className="gst-aviso">
          Cupons promocionais e precificação dinâmica (fim de semana e temporadas) são
          editados pelo Gerente Geral. Seu cargo vê os pacotes acima e os agendamentos.
        </p>
      )}
    </div>
  );
}

// ---- Estoque frigobar/minibar com reposição inteligente ----
interface ItemEstoque { qtd: number; minimo: number }
function SecaoEstoque({ g }: { g: GestaoCtx }) {
  const podeEditarEstoque = g.veValores || g.lideranca
    || cargoEh(g.sessao, 'Analista de Compras', 'Governanta', 'Gerente de A&B',
      'Chef de Cozinha', 'Gerente de Spa', 'Gerente de Manutenção');
  const vePrecoEstoque = g.veValores
    || cargoEh(g.sessao, 'Analista de Compras', 'Gerente de A&B', 'Chef de Cozinha');
  const [estoque, setEstoque] = useState<Record<string, ItemEstoque>>(
    () => g.lerPersistido<Record<string, ItemEstoque>>('estoqueGestao', {}),
  );
  const [msg, setMsg] = useState('');
  const itens = g.frigobar.length > 0 ? g.frigobar : [];
  const estadoDe = (item: string): ItemEstoque => estoque[item] ?? { qtd: 12, minimo: 4 };
  async function salvar(novo: Record<string, ItemEstoque>, texto: string) {
    setEstoque(novo);
    await g.persistir('estoqueGestao', novo);
    setMsg(texto);
  }
  const baixos = itens.filter((i) => estadoDe(i.item).qtd <= estadoDe(i.item).minimo);
  return (
    <section className="gst-painel">
      <h3>Frigobar e minibar</h3>
      <p className="sub">
        Estoque {g.doc && g.lideranca ? 'salvo no painel do hotel (banco)' : 'salvo neste navegador'} ·
        alerta automático quando bate o mínimo
      </p>
      {msg && <p className="msg ok">{msg}</p>}
      {baixos.length > 0 && (
        <p className="alerta">
          <strong>Estoque baixo:</strong> {baixos.map((i) => i.item).join(', ')} — reposição sugerida abaixo.
        </p>
      )}
      {itens.length === 0 && <p className="muted">Carregando itens do frigobar…</p>}
      {itens.map(({ item, preco }) => {
        const e = estadoDe(item);
        const baixo = e.qtd <= e.minimo;
        const sugestao = Math.max(0, e.minimo * 2 - e.qtd);
        return (
          <div className="gst-linha-item" key={item}>
            <span className="cresce">
              <b>{item}</b>{vePrecoEstoque ? ` · ${BRL(preco)}` : ''}
              <br /><small className="muted">
                {e.qtd} em estoque · mínimo {e.minimo}
                {baixo ? ` · repor ${sugestao} un.` : ''}
              </small>
            </span>
            {baixo && <span className="gst-selo ambar">Estoque baixo</span>}
            {podeEditarEstoque && (<>
            <button className="btn btn-outline btn-sm" aria-label={`Baixar 1 ${item}`}
              onClick={() => void salvar({ ...estoque, [item]: { ...e, qtd: Math.max(0, e.qtd - 1) } }, `Baixa de 1× ${item} registrada.`)}>
              −1
            </button>
            <button className="btn btn-outline btn-sm" aria-label={`Repor ${item}`}
              onClick={() => void salvar({ ...estoque, [item]: { ...e, qtd: e.qtd + Math.max(1, sugestao) } }, `Reposição de ${item} registrada (+${Math.max(1, sugestao)}).`)}>
              Repor{sugestao > 0 ? ` +${sugestao}` : ''}
            </button>
            <label className="muted" style={{ fontSize: '.82rem' }}>
              Mínimo{' '}
              <input type="number" min={0} max={99} value={e.minimo} style={{ width: 58 }}
                aria-label={`Estoque mínimo de ${item}`}
                onChange={(ev) => setEstoque({ ...estoque, [item]: { ...e, minimo: Math.max(0, +ev.target.value || 0) } })}
                onBlur={() => void g.persistir('estoqueGestao', estoque)} />
            </label>
            </>)}
          </div>
        );
      })}
    </section>
  );
}

// ---- Escala: equipe por setor e turno ----
function SecaoEscala({ g }: { g: GestaoCtx }) {
  const podeEditarTurno = cargoEh(g.sessao, 'RH', 'Proprietário', 'Administrador',
    'Gerente Geral', 'Gerente de Operações');
  const [turnos, setTurnos] = useState<Record<string, string>>(
    () => g.lerPersistido<Record<string, string>>('escalaGestao', {}),
  );
  const porSetor = new Map<string, PapelEquipe[]>();
  g.papeis.forEach((p) => {
    const setor = p.setor || 'Equipe';
    porSetor.set(setor, [...(porSetor.get(setor) ?? []), p]);
  });
  async function trocarTurno(usuario: string, turno: string) {
    const novo = { ...turnos, [usuario]: turno };
    setTurnos(novo);
    await g.persistir('escalaGestao', novo);
  }
  if (g.papeis.length === 0) {
    return <p className="gst-aviso">Carregando a equipe… Se não aparecer, seu cargo pode não ter acesso à lista de papéis.</p>;
  }
  return (
    <div>
      <p className="muted" style={{ marginBottom: '1rem' }}>
        {g.papeis.length} cargos em {porSetor.size} setores · turno editável
        ({g.doc && g.lideranca ? 'salvo no painel do hotel' : 'salvo neste navegador'})
      </p>
      <div className="gst-grade2">
        {[...porSetor.entries()].sort((a, b) => a[0].localeCompare(b[0])).map(([setor, pessoas]) => (
          <section className="gst-painel" key={setor}>
            <h3>{setor} ({pessoas.length})</h3>
            {pessoas.map((p) => (
              <div className="gst-linha-item" key={p.usuario}>
                <span className="cresce"><b>{p.cargo}</b>
                  <br /><small className="muted">{usuarioBonito(p.usuario)}</small></span>
                <select value={turnos[p.usuario] ?? ''} aria-label={`Turno de ${p.cargo}`}
                  disabled={!podeEditarTurno}
                  onChange={(e) => void trocarTurno(p.usuario, e.target.value)}>
                  <option value="">Turno…</option>
                  <option value="Manhã">Manhã</option>
                  <option value="Tarde">Tarde</option>
                  <option value="Noite">Noite</option>
                  <option value="Folga">Folga</option>
                </select>
              </div>
            ))}
          </section>
        ))}
      </div>
    </div>
  );
}

// ---- Governança: limpezas + rota inteligente (sem valores) ----
function SecaoGovernanca({ g }: { g: GestaoCtx }) {
  const [ocupado, setOcupado] = useState(0);
  const [msg, setMsg] = useState('');
  const [erro, setErro] = useState('');
  const quartosChegadaHoje = new Set(g.chegadas.map((c) => c.quarto));
  // Rota inteligente: primeiro quem recebe hóspede hoje, depois a
  // pendência mais antiga, agrupando por andar para andar menos.
  const rota = [...g.limpezas].sort((a, b) => {
    const pa = quartosChegadaHoje.has(a.quarto) ? 0 : 1;
    const pb = quartosChegadaHoje.has(b.quarto) ? 0 : 1;
    if (pa !== pb) return pa - pb;
    const desde = String(a.desde).localeCompare(String(b.desde));
    if (desde !== 0) return desde;
    return andarDoQuarto(a.quarto) - andarDoQuarto(b.quarto) || a.quarto - b.quarto;
  });
  const ehGovernanca = normCargo(g.sessao.setor) === 'governanca';
  async function concluir(numero: number) {
    setOcupado(numero); setErro(''); setMsg('');
    try {
      await g.concluirLimpeza(numero);
      setMsg(`Limpeza do quarto ${numero} concluída — quarto disponível.`);
    } catch (e) {
      setErro(e instanceof Error ? e.message : 'Não consegui marcar a limpeza.');
    } finally { setOcupado(0); }
  }
  return (
    <div>
      {erro && <p className="msg erro">{erro}</p>}
      {msg && <p className="msg ok">{msg}</p>}
      <section className="gst-painel" style={{ marginBottom: '1rem' }}>
        <h3>Rota inteligente de limpeza ({rota.length})</h3>
        <p className="sub">
          Ordem sugerida: quartos com chegada hoje primeiro, depois os que esperam há
          mais tempo, agrupados por andar. Sem valores financeiros nesta tela.
        </p>
        {!g.limpezasInformadas && (
          <p className="muted">Seu cargo não recebe a lista de limpezas da API — os blocos abaixo mostram os quartos em limpeza.</p>
        )}
        {g.limpezasInformadas && rota.length === 0 && <p className="muted">Nenhum quarto aguardando limpeza. ✓</p>}
        {rota.map((l, i) => (
          <div className="gst-linha-item" key={l.quarto}>
            <span className="gst-selo azul">{i + 1}º</span>
            <span className="cresce">
              <b>Quarto {l.quarto}</b> · {l.tipo} · {andarDoQuarto(l.quarto)}º andar
              {quartosChegadaHoje.has(l.quarto) && <> <span className="gst-selo ambar">Chegada hoje</span></>}
              <br /><small className="muted">
                Saiu {l.hospede} · aguardando desde {fmtDataHoraBR(l.desde) || '—'}
              </small>
            </span>
            {ehGovernanca && (
              <button className="btn btn-gold btn-sm" disabled={ocupado === l.quarto}
                onClick={() => void concluir(l.quarto)}>Limpeza concluída</button>
            )}
          </div>
        ))}
        {!ehGovernanca && rota.length > 0 && (
          <p className="muted">Só a Governança marca a limpeza concluída.</p>
        )}
      </section>
      <section className="gst-painel">
        <h3>Quartos por andar</h3>
        <BlocosQuartos g={g} />
      </section>
    </div>
  );
}

// ---- Manutenção: chamados; urgente bloqueia o quarto ----
function SecaoManutencao({ g }: { g: GestaoCtx }) {
  const [quarto, setQuarto] = useState(0);
  const [motivo, setMotivo] = useState('');
  const [urgente, setUrgente] = useState(false);
  const [ocupado, setOcupado] = useState('');
  const [msg, setMsg] = useState('');
  const [erro, setErro] = useState('');
  const setorNorm = normCargo(g.sessao.setor);
  const pode = setorNorm === 'governanca' || setorNorm === 'manutencao' || g.podeRecepcao || g.lideranca;
  async function iniciar() {
    if (!quarto) { setErro('Escolha o quarto.'); return; }
    if (!motivo.trim()) { setErro('Informe o motivo do chamado.'); return; }
    const texto = urgente ? `[URGENTE] ${motivo.trim()}` : motivo.trim();
    if (!window.confirm(`Colocar o quarto ${quarto} em manutenção${urgente ? ' URGENTE' : ''}? Ele sai de venda (bloqueado) até encerrar.`)) return;
    setOcupado('iniciar'); setErro(''); setMsg('');
    try {
      await iniciarManutencao(quarto, texto);
      setMsg(`Quarto ${quarto} bloqueado para manutenção${urgente ? ' urgente' : ''} — fora de venda.`);
      g.notify(`Quarto ${quarto} em manutenção.`);
      setMotivo(''); setUrgente(false);
      g.atualizar();
    } catch (e) {
      setErro(e instanceof Error ? e.message : 'Não consegui abrir o chamado.');
    } finally { setOcupado(''); }
  }
  async function encerrar(numero: number) {
    if (!window.confirm(`Encerrar a manutenção do quarto ${numero}? Ele vai para limpeza.`)) return;
    setOcupado(`fim-${numero}`); setErro(''); setMsg('');
    try {
      await encerrarManutencao(numero);
      setMsg(`Manutenção do quarto ${numero} encerrada — aguardando limpeza.`);
      g.atualizar();
    } catch (e) {
      setErro(e instanceof Error ? e.message : 'Não consegui encerrar a manutenção.');
    } finally { setOcupado(''); }
  }
  return (
    <div>
      {erro && <p className="msg erro">{erro}</p>}
      {msg && <p className="msg ok">{msg}</p>}
      <section className="gst-painel" style={{ marginBottom: '1rem' }}>
        <h3>Chamados abertos ({g.manutencoes.length})</h3>
        <p className="sub">Quarto em manutenção fica bloqueado, fora de venda</p>
        {g.manutencoes.length === 0 && <p className="muted">Nenhum quarto em manutenção. ✓</p>}
        {g.manutencoes.map((m) => (
          <div className="gst-linha-item" key={m.quarto}>
            {m.motivo?.includes('[URGENTE]')
              ? <span className="gst-selo vermelho">Urgente</span>
              : <span className="gst-selo ambar">Manutenção</span>}
            <span className="cresce">
              <b>Quarto {m.quarto}</b> · {m.tipo}
              <br /><small className="muted">
                {m.motivo || 'Sem motivo'} · desde {fmtDataHoraBR(m.desde) || '—'}{m.por ? ` · por ${m.por}` : ''}
              </small>
            </span>
            {pode && (
              <button className="btn btn-gold btn-sm" disabled={ocupado === `fim-${m.quarto}`}
                onClick={() => void encerrar(m.quarto)}>Encerrar</button>
            )}
          </div>
        ))}
      </section>
      {pode ? (
        <section className="gst-painel">
          <h3>Abrir chamado</h3>
          <div className="campo-row">
            <div className="campo"><label>Quarto</label>
              <select value={quarto} onChange={(e) => setQuarto(+e.target.value)}>
                <option value={0}>Escolha…</option>
                {[...g.quartos].sort((a, b) => a.numero - b.numero).map((q) => (
                  <option key={q.numero} value={q.numero}>{q.numero} — {q.tipo}</option>
                ))}
              </select></div>
            <div className="campo"><label>Motivo</label>
              <input value={motivo} onChange={(e) => setMotivo(e.target.value)}
                placeholder="Ex.: ar-condicionado não gela" /></div>
            <label className="check-list" style={{ alignSelf: 'end' }}>
              <input type="checkbox" checked={urgente} onChange={(e) => setUrgente(e.target.checked)} />
              Urgente (bloqueia o quarto já)
            </label>
          </div>
          <div className="gst-acoes">
            <button className="btn btn-gold btn-sm" disabled={ocupado === 'iniciar'}
              onClick={() => void iniciar()}>Abrir chamado e bloquear quarto</button>
          </div>
        </section>
      ) : (
        <p className="gst-aviso">Abrir/encerrar chamados é da Manutenção, Governança, Recepção e direção.</p>
      )}
    </div>
  );
}


// ---- RH: equipe, cargos e aniversariantes ----
function SecaoRh({ g }: { g: GestaoCtx }) {
  const [usuarios, setUsuarios] = useState<UsuarioAdmin[] | null>(null);
  useEffect(() => {
    if (!g.podeVerEquipe) { setUsuarios(null); return; }
    listarUsuarios().then(setUsuarios).catch(() => setUsuarios(null));
  }, [g.podeVerEquipe]);
  const porSetor = new Map<string, number>();
  g.papeis.forEach((p) => porSetor.set(p.setor || 'Equipe', (porSetor.get(p.setor || 'Equipe') ?? 0) + 1));
  const mesAtual = new Date().getMonth() + 1;
  const aniversariantes = (usuarios ?? [])
    .filter((u) => u.dataNascimento && Number(u.dataNascimento.slice(5, 7)) === mesAtual)
    .sort((a, b) => a.dataNascimento.localeCompare(b.dataNascimento));
  return (
    <div>
      <div className="gst-cards">
        <div className="gst-card-num">
          <span className="rotulo">Cargos da equipe</span>
          <span className="valor">{g.papeis.length}</span>
          <span className="sub">em {porSetor.size} setores</span>
        </div>
        <div className="gst-card-num">
          <span className="rotulo">Setores</span>
          <span className="valor">{porSetor.size}</span>
          <span className="sub">{[...porSetor.keys()].slice(0, 3).join(' · ')}</span>
        </div>
        <button type="button" className="gst-card-num" onClick={() => g.irPara('escala')}>
          <span className="rotulo">Escala de turnos</span>
          <span className="valor">→</span>
          <span className="sub">manhã, tarde, noite e folga por cargo</span>
        </button>
      </div>
      <div className="gst-grade2">
        <section className="gst-painel">
          <h3>Equipe por setor</h3>
          {[...porSetor.entries()].sort((a, b) => b[1] - a[1]).map(([setor, n]) => (
            <div className="gst-linha-item" key={setor}>
              <span className="cresce">{setor}</span><b>{n}</b>
            </div>
          ))}
          {g.papeis.length === 0 && <p className="muted">Carregando a equipe…</p>}
          <div className="gst-acoes">
            <button className="btn btn-outline btn-sm" onClick={() => g.irPara('organograma')}>Ver organograma</button>
            {g.podeVerEquipe && (
              <button className="btn btn-outline btn-sm" onClick={() => g.irPara('usuarios')}>Ver usuários</button>
            )}
          </div>
        </section>
        <section className="gst-painel">
          <h3>Aniversariantes do mês</h3>
          {usuarios === null && (
            <p className="muted">Datas de nascimento vêm da lista de usuários (restrita à direção).</p>
          )}
          {usuarios !== null && aniversariantes.length === 0 && (
            <p className="muted">Ninguém faz aniversário este mês.</p>
          )}
          {aniversariantes.map((u) => (
            <div className="gst-linha-item" key={u.usuario}>
              <span className="cresce"><b>{u.nome}</b>
                <br /><small className="muted">{u.cargo} · {u.tipo}</small></span>
              <span className="gst-selo azul">{fmtDataBR(u.dataNascimento).slice(0, 5)}</span>
            </div>
          ))}
        </section>
      </div>
    </div>
  );
}

// ---- Financeiro & Fiscal: caixa, fatura interna, night audit ----
function SecaoFinanceiro({ g }: { g: GestaoCtx }) {
  const [registros, setRegistros] = useState<RegistroCaixa[]>(
    () => g.lerPersistido<RegistroCaixa[]>('caixaGestao', []),
  );
  const [turno, setTurno] = useState('Manhã');
  const [abertura, setAbertura] = useState('');
  const [sangria, setSangria] = useState('');
  const [contado, setContado] = useState('');
  const [faturaId, setFaturaId] = useState('');
  const [fatura, setFatura] = useState<Reserva | null>(null);
  const [ocupado, setOcupado] = useState('');
  const [msg, setMsg] = useState('');
  const [erro, setErro] = useState('');
  const hoje = hojeMais(0);
  const recebimentosHoje = registros.filter((r) => r.quando.slice(0, 10) === hoje);
  const totalRegistradoHoje = recebimentosHoje.reduce((a, r) => a + r.valor, 0);
  const esperado = parseNumeroBR(abertura || '0') + g.numeros.recebidoHoje
    + totalRegistradoHoje - parseNumeroBR(sangria || '0');
  const diferenca = contado.trim() ? parseNumeroBR(contado) - esperado : null;
  const candidatosNoShow = g.reservas.filter((r) =>
    r.status === 'PAGA' && !r.checkinFeito && r.checkin < hoje);
  const concluidas = g.reservas.filter((r) =>
    r.status === 'CONCLUIDA' || (r.checkout === hoje && r.pago));

  async function fecharCaixa() {
    if (!contado.trim()) { setErro('Informe o valor contado no caixa.'); return; }
    const novo: RegistroCaixa = {
      id: `${Date.now()}`, quando: new Date().toISOString(), tipo: 'Fechamento',
      descricao: `Fechamento ${turno} · abertura ${BRL(parseNumeroBR(abertura || '0'))} · sistema ${BRL(g.numeros.recebidoHoje + totalRegistradoHoje)} · sangria ${BRL(parseNumeroBR(sangria || '0'))} · contado ${BRL(parseNumeroBR(contado))} · diferença ${BRL(diferenca ?? 0)}`,
      valor: parseNumeroBR(contado), por: g.sessao.nome,
    };
    const lista = [novo, ...registros].slice(0, 200);
    setRegistros(lista);
    await g.persistir('caixaGestao', lista);
    setMsg(`Caixa do turno ${turno} fechado — diferença de ${BRL(diferenca ?? 0)}.`);
    g.notify(`Caixa ${turno} fechado.`);
    setContado(''); setSangria('');
  }
  async function gerarFatura() {
    if (!faturaId) { setErro('Escolha a reserva do check-out.'); return; }
    setOcupado('fatura'); setErro('');
    try {
      setFatura(await buscarReserva(faturaId));
    } catch (e) {
      setErro(e instanceof Error ? e.message : 'Não consegui carregar a reserva.');
    } finally { setOcupado(''); }
  }
  async function nightAudit() {
    if (candidatosNoShow.length === 0) return;
    if (!window.confirm(`Night audit: marcar ${candidatosNoShow.length} reserva(s) como no-show, cobrando a 1ª diária de multa?`)) return;
    setOcupado('audit'); setErro(''); setMsg('');
    const feitos: string[] = [];
    for (const r of candidatosNoShow) {
      try {
        const feita = await marcarNoShow(r.reservaId);
        feitos.push(`${r.hospede} (quarto ${r.quarto}, multa ${BRL(feita.multaCancelamento)})`);
      } catch { /* segue para o próximo */ }
    }
    setOcupado('');
    setMsg(feitos.length > 0
      ? `Night audit concluído: ${feitos.join(' · ')}.`
      : 'Night audit: nenhuma reserva pôde ser marcada (verifique permissões).');
    g.atualizar();
  }

  if (!g.veValores) {
    return <p className="gst-aviso">O caixa e o fiscal ficam com a Recepção, o Financeiro e a direção — seu cargo não vê valores do hotel.</p>;
  }
  return (
    <div>
      {erro && <p className="msg erro">{erro}</p>}
      {msg && <p className="msg ok">{msg}</p>}
      {g.podeVerFinanceiro && g.doc && (
        <section className="gst-painel" style={{ marginBottom: '1rem' }}>
          <h3>Indicadores do mês (apresentação)</h3>
          <p className="sub">Editáveis e salvos no banco — não são a receita apurada das reservas</p>
          <div className="indicadores kpis-3">
            <div className="indicador">
              <small>{t(g.lang, 'receita')}</small>
              <CampoDinheiro valor={g.receita} rotulo={t(g.lang, 'receita')}
                onConfirmar={(n) => { void g.salvarDoc({ ...g.doc!, receita: n, lucro: n - g.despesas }); }} />
            </div>
            <div className="indicador">
              <small>{t(g.lang, 'despesas')}</small>
              <CampoDinheiro valor={g.despesas} rotulo={t(g.lang, 'despesas')}
                onConfirmar={(n) => { void g.salvarDoc({ ...g.doc!, despesas: n, lucro: g.receita - n }); }} />
            </div>
            <div className="indicador">
              <small>{t(g.lang, 'lucro')}</small>
              <strong>{BRL(g.receita - g.despesas)}</strong>
            </div>
          </div>
          {g.financeiroMensal.length > 0 && (
            <>
              <h4 style={{ marginTop: '1rem' }}>Receita e lucro por mês</h4>
              <div className="barra-grafico">
                {g.financeiroMensal.map((f) => {
                  const max = Math.max(1, ...g.financeiroMensal.map((x) => Math.max(x.receita, Math.abs(x.lucro))));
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
              <p className="muted"><span style={{ color: '#0d3550' }}>■</span> Receita · <span style={{ color: '#7fb3e8' }}>■</span> Lucro</p>
            </>
          )}
        </section>
      )}
      <div className="gst-grade2">
        <section className="gst-painel">
          <h3>Fechamento de caixa por turno</h3>
          <p className="sub">
            Sistema hoje: {BRL(g.numeros.recebidoHoje)} em reservas pagas
            {totalRegistradoHoje > 0 ? ` + ${BRL(totalRegistradoHoje)} registrados no balcão` : ''}
          </p>
          <div className="campo-row">
            <div className="campo"><label>Turno</label>
              <select value={turno} onChange={(e) => setTurno(e.target.value)}>
                <option>Manhã</option><option>Tarde</option><option>Noite</option>
              </select></div>
            <div className="campo"><label>Abertura (R$)</label>
              <input inputMode="decimal" value={abertura} onChange={(e) => setAbertura(e.target.value)} placeholder="0,00" /></div>
            <div className="campo"><label>Sangria (R$)</label>
              <input inputMode="decimal" value={sangria} onChange={(e) => setSangria(e.target.value)} placeholder="0,00" /></div>
            <div className="campo"><label>Contado (R$)</label>
              <input inputMode="decimal" value={contado} onChange={(e) => setContado(e.target.value)} placeholder="0,00" /></div>
          </div>
          <p>
            Esperado no caixa: <b>{BRL(esperado)}</b>
            {diferenca !== null && (
              <> · Diferença: <b style={{ color: Math.abs(diferenca) < 0.01 ? 'var(--gst-verde)' : 'var(--gst-vermelho)' }}>
                {BRL(diferenca)}</b></>
            )}
          </p>
          <div className="gst-acoes">
            <button className="btn btn-gold btn-sm" onClick={() => void fecharCaixa()}>Fechar caixa do turno</button>
          </div>
          {registros.slice(0, 6).map((r) => (
            <div className="gst-linha-item" key={r.id}>
              <span className="gst-selo cinza">{r.tipo}</span>
              <span className="cresce">{r.descricao}
                <br /><small className="muted">{fmtDataHoraBR(r.quando)} · {r.por}</small></span>
              <b>{BRL(r.valor)}</b>
            </div>
          ))}
        </section>
        <div>
          <section className="gst-painel" style={{ marginBottom: '1rem' }}>
            <h3>NFS-e / fatura interna no check-out</h3>
            <p className="sub">
              Documento interno do hotel — <b>não transmite à prefeitura</b> nesta versão.
            </p>
            <div className="campo-row">
              <div className="campo"><label>Reserva concluída / saída de hoje</label>
                <select value={faturaId} onChange={(e) => setFaturaId(e.target.value)}>
                  <option value="">Escolha…</option>
                  {concluidas.map((r) => (
                    <option key={r.reservaId} value={r.reservaId}>
                      {r.hospede} · quarto {r.quarto} · {fmtDataBR(r.checkout)}
                    </option>
                  ))}
                </select></div>
              <button className="btn btn-gold btn-sm" style={{ alignSelf: 'end' }}
                disabled={ocupado === 'fatura'} onClick={() => void gerarFatura()}>
                Gerar documento
              </button>
            </div>
            {concluidas.length === 0 && <p className="muted">Nenhuma reserva concluída para faturar agora.</p>}
            {fatura && (
              <div className="gst-doc-interno" style={{ marginTop: '.8rem' }}>
                <h4>Imperial Palace — fatura interna nº {fatura.reciboNumero || fatura.id}</h4>
                <p>
                  Hóspede: <b>{fatura.hospedeNome}</b> · Quarto {fatura.quartoNumero}<br />
                  Estadia: {fmtDataBR(fatura.checkin)} (check-in 14h) → {fmtDataBR(fatura.checkout)} (check-out 12h) · {fatura.diarias} diária(s)<br />
                  Diárias: {BRL(fatura.totalDiarias)} · Adicionais: {BRL(fatura.totalAdicionais)} ·
                  Consumos: {BRL(fatura.totalConsumos)} · Taxa de serviço: {BRL(fatura.taxaServico)}<br />
                  <b>Total: {BRL(fatura.totalGeral)}</b> · Pago: {BRL(fatura.valorPago)} · Saldo: {BRL(fatura.saldoRestante)}
                </p>
                <p className="muted" style={{ fontSize: '.82rem' }}>
                  Documento interno de conferência. A NFS-e oficial depende da integração
                  com a prefeitura, que não está ativa nesta versão.
                </p>
                <div className="gst-acoes">
                  <button className="btn btn-outline btn-sm" onClick={() => window.print()}>Imprimir</button>
                </div>
              </div>
            )}
          </section>
          <section className="gst-painel">
            <h3>Night audit</h3>
            <p className="sub">
              No-show automático de quem não chegou: cobra a 1ª diária de multa e libera o quarto.
            </p>
            {candidatosNoShow.length === 0
              ? <p className="muted">Nenhuma reserva paga vencida sem check-in. ✓</p>
              : candidatosNoShow.map((r) => (
                <div className="gst-linha-item" key={r.reservaId}>
                  <span className="gst-selo vermelho">No-show provável</span>
                  <span className="cresce"><b>{r.hospede}</b> · Quarto {r.quarto}
                    <br /><small className="muted">Check-in era {fmtDataBR(r.checkin)}</small></span>
                </div>
              ))}
            {candidatosNoShow.length > 0 && g.podeNoShow && (
              <div className="gst-acoes">
                <button className="btn btn-gold btn-sm" disabled={ocupado === 'audit'}
                  onClick={() => void nightAudit()}>
                  Executar night audit ({candidatosNoShow.length})
                </button>
              </div>
            )}
          </section>
        </div>
      </div>
      {g.lideranca && <DescontoDiaria lang={g.lang} sessao={g.sessao} notify={g.notify} />}
      <PoliticaCancelamentoForm lang={g.lang} sessao={g.sessao} notify={g.notify} />
    </div>
  );
}

// ---- Gerência: KPIs existentes ou derivados ----
function SecaoGerencia({ g }: { g: GestaoCtx }) {
  if (g.podeVerGerencial) return <GerencialTab lang={g.lang} sessao={g.sessao} />;
  const n = g.numeros;
  return (
    <div>
      <p className="gst-aviso" style={{ marginBottom: '1rem' }}>
        KPIs por período e auditoria completa são do Gerente Geral e do Proprietário.
        Abaixo, os indicadores derivados dos dados reais do seu painel.
      </p>
      <div className="gst-cards">
        <div className="gst-card-num"><span className="rotulo">Ocupação da noite</span>
          <span className="valor">{n.ocupacaoPct}%</span>
          <span className="sub">{n.ocupadosNoite} de {n.vendaveis} vendáveis</span></div>
        <div className="gst-card-num"><span className="rotulo">Reservas ativas</span>
          <span className="valor">{g.reservas.filter(reservaAtiva).length}</span>
          <span className="sub">{n.chegadas} chegadas · {n.saidas} saídas hoje</span></div>
        <div className="gst-card-num"><span className="rotulo">Risco / limpeza</span>
          <span className="valor">{n.risco} / {n.limpezaPendente}</span>
          <span className="sub">reservas em risco · limpezas pendentes</span></div>
      </div>
    </div>
  );
}

// ---- Organograma derivado dos cargos reais ----
function SecaoOrganograma({ g }: { g: GestaoCtx }) {
  const ehLider = (cargo: string) => /gerente|governanta|chef|propriet/i.test(cargo);
  const proprietario = g.papeis.filter((p) => normCargo(p.cargo) === 'proprietario');
  const gerenteGeral = g.papeis.filter((p) => normCargo(p.cargo) === 'gerente geral');
  const setores = new Map<string, PapelEquipe[]>();
  g.papeis
    .filter((p) => !proprietario.includes(p) && !gerenteGeral.includes(p))
    .forEach((p) => setores.set(p.setor || 'Equipe', [...(setores.get(p.setor || 'Equipe') ?? []), p]));
  if (g.papeis.length === 0) return <p className="gst-aviso">Carregando a equipe…</p>;
  return (
    <div className="gst-org">
      <div className="gst-org-nivel">
        {(proprietario.length > 0 ? proprietario : [{ usuario: '', cargo: 'Proprietário', setor: 'Direção' }]).map((p) => (
          <div className="gst-org-caixa topo" key={p.cargo}>
            <b>{p.cargo}</b><small>Roger Kecler · dono do hotel</small>
          </div>
        ))}
      </div>
      <div className="gst-org-nivel">
        {(gerenteGeral.length > 0 ? gerenteGeral : [{ usuario: '', cargo: 'Gerente Geral', setor: 'Direção' }]).map((p) => (
          <div className="gst-org-caixa" key={p.cargo}>
            <b>{p.cargo}</b><small>Responde ao proprietário · comanda os setores</small>
          </div>
        ))}
      </div>
      <div className="gst-org-nivel">
        {[...setores.entries()].sort((a, b) => a[0].localeCompare(b[0])).map(([setor, pessoas]) => {
          const lideres = pessoas.filter((p) => ehLider(p.cargo));
          const equipe = pessoas.filter((p) => !ehLider(p.cargo));
          return (
            <div className="gst-org-caixa" key={setor} style={{ textAlign: 'left', minWidth: 210 }}>
              <b>{setor}</b>
              <small>
                {lideres.length > 0 && <><b>Liderança:</b> {lideres.map((p) => p.cargo).join(', ')}<br /></>}
                {equipe.length > 0 ? equipe.map((p) => p.cargo).join(' · ') : 'Sem equipe abaixo da liderança'}
              </small>
            </div>
          );
        })}
      </div>
      <p className="muted" style={{ textAlign: 'center' }}>
        Cada cargo vê só o seu painel e responde a um chefe só.
      </p>
    </div>
  );
}

// ---- Alertas + notificações ----
function SecaoAlertas({ g }: { g: GestaoCtx }) {
  return (
    <div className="gst-grade2">
      <section className="gst-painel">
        <h3>Alertas automáticos</h3>
        <p className="sub">Da operação e do painel do hotel</p>
        {g.alertasEquipe.length === 0 && g.alertasDoc.length === 0 && (
          <p className="muted">Nenhum alerta automático ainda.</p>
        )}
        {g.alertasEquipe.map((a, i) => (
          <div className="alerta" key={`eq-${i}`}>
            <strong>{nomeSetorBonito(a.para)}:</strong> {limparPrefixoAlerta(a.mensagem)}
            {a.quando ? <small className="muted"> · {fmtDataHoraBR(a.quando)}</small> : null}
          </div>
        ))}
        {g.alertasDoc.map((a, i) => <div className="alerta" key={`doc-${i}`}>{a}</div>)}
        {g.riscoLista.length > 0 && (
          <div className="gst-acoes">
            <button className="btn btn-outline btn-sm" onClick={() => g.irPara('risco')}>
              {g.riscoLista.length} reserva(s) em risco — ver
            </button>
          </div>
        )}
      </section>
      <section className="gst-painel">
        <h3>Suas notificações {g.naoLidas > 0 ? `(${g.naoLidas} não lidas)` : ''}</h3>
        <p className="sub">Avisos enviados para a sua conta</p>
        {g.notificacoes.length === 0 && <p className="muted">Nenhuma notificação.</p>}
        {g.notificacoes.slice(0, 12).map((n) => (
          <div className="gst-linha-item" key={n.id}>
            <span className="cresce">
              <b>{n.titulo}</b>{!n.lida && <> <span className="gst-selo azul">Nova</span></>}
              <br /><small className="muted">{n.mensagem} · {fmtDataHoraBR(n.criadoEm)}</small>
            </span>
          </div>
        ))}
        {g.naoLidas > 0 && (
          <div className="gst-acoes">
            <button className="btn btn-gold btn-sm" onClick={g.marcarNotifsLidas}>Marcar todas como lidas</button>
          </div>
        )}
      </section>
    </div>
  );
}

// ---- Proprietário: visão do dono ----
function SecaoProprietario({ g }: { g: GestaoCtx }) {
  const n = g.numeros;
  if (!cargoEh(g.sessao, 'Proprietário', 'Administrador', 'Gerente Geral')) {
    return <p className="gst-aviso">A visão do proprietário é só do dono e da direção máxima.</p>;
  }
  const maxMes = Math.max(1, ...g.financeiroMensal.map((f) => f.receita));
  return (
    <div>
      <section className="gst-hero">
        <p className="gst-hero-data">Visão do proprietário</p>
        <p className="gst-hero-frase">
          Roger Kecler, o hotel está a {n.ocupacaoPct}% de ocupação esta noite
          {g.veValores ? `, com ${BRL(n.recebidoHoje)} já recebidos hoje` : ''}.
        </p>
        <span className={`gst-hero-pill${n.riscoAlto > 0 ? ' critico' : ''}`}>
          {n.riscoAlto > 0
            ? `⚠ ${n.riscoAlto} reserva(s) em risco alto pedem atenção da equipe.`
            : '✓ Sem alertas críticos — operação sob controle.'}
        </span>
      </section>
      <div className="gst-cards">
        <button type="button" className="gst-card-num" onClick={() => g.irPara('mapa')}>
          <span className="rotulo">Ocupação da noite</span>
          <span className="valor">{n.ocupacaoPct}%</span>
          <span className="sub">{n.ocupadosNoite} de {n.vendaveis} quartos vendáveis</span>
        </button>
        {g.veValores && (
          <button type="button" className="gst-card-num" onClick={() => g.irPara('financeiro')}>
            <span className="rotulo">Receita / lucro (mês)</span>
            <span className="valor" style={{ fontSize: '1.5rem' }}>{BRL(g.receita)}</span>
            <span className="sub">lucro de {BRL(g.lucro)} · indicador de apresentação</span>
          </button>
        )}
        {g.veValores && (
          <button type="button" className="gst-card-num" onClick={() => g.irPara('painel')}>
            <span className="rotulo">ADR / RevPAR</span>
            <span className="valor" style={{ fontSize: '1.5rem' }}>{n.adr != null ? BRL(n.adr) : '—'}</span>
            <span className="sub">RevPAR {n.revpar != null ? BRL(n.revpar) : '—'}</span>
          </button>
        )}
        <button type="button" className="gst-card-num" onClick={() => g.irPara('reservas')}>
          <span className="rotulo">Reservas ativas</span>
          <span className="valor">{g.reservas.filter(reservaAtiva).length}</span>
          <span className="sub">{n.chegadas} chegadas · {n.saidas} saídas hoje</span>
        </button>
        <button type="button" className="gst-card-num" onClick={() => g.irPara('risco')}>
          <span className="rotulo">Risco de no-show</span>
          <span className="valor">{n.risco}</span>
          <span className="sub">{n.riscoAlto} em risco alto</span>
        </button>
        <button type="button" className="gst-card-num" onClick={() => g.irPara('manutencao')}>
          <span className="rotulo">Manutenção / limpeza</span>
          <span className="valor">{g.manutencoes.length} / {n.limpezaPendente}</span>
          <span className="sub">quartos bloqueados · limpezas pendentes</span>
        </button>
      </div>
      {g.podeVerFinanceiro && g.financeiroMensal.length > 0 && (
        <section className="gst-painel">
          <h3>Receita por mês</h3>
          <p className="sub">Indicador de apresentação salvo no painel</p>
          <div className="gst-barras">
            {g.financeiroMensal.map((f) => (
              <div className="gst-barra-col" key={f.mes} title={`${f.mes} · ${BRL(f.receita)} · lucro ${BRL(f.lucro)}`}>
                <div className="gst-barra" style={{ height: `${Math.max(2, (f.receita / maxMes) * 78)}%` }} />
                <small>{f.mes}</small>
              </div>
            ))}
          </div>
        </section>
      )}
    </div>
  );
}

// ---- Auditoria & Segurança ----
function SecaoAuditoria({ g }: { g: GestaoCtx }) {
  const [auditoria, setAuditoria] = useState<Auditoria[]>([]);
  const [erroAud, setErroAud] = useState('');
  const [msg, setMsg] = useState('');
  useEffect(() => {
    if (!g.podeVerGerencial) return;
    listarAuditoria().then(setAuditoria)
      .catch((e) => setErroAud(e instanceof Error ? e.message : 'Não consegui carregar a auditoria.'));
  }, [g.podeVerGerencial]);
  async function exportarMeusDados() {
    try {
      const dados = await exportarDados();
      baixarArquivo('meus-dados-imperial-palace.json', JSON.stringify(dados, null, 2), 'application/json');
      setMsg('Arquivo com os seus dados baixado (LGPD).');
    } catch (e) {
      setMsg(e instanceof Error ? e.message : 'Não consegui exportar os dados.');
    }
  }
  const expira = g.sessao.expiraEm ? new Date(g.sessao.expiraEm) : null;
  return (
    <div>
      <div className="gst-grade2" style={{ marginBottom: '1rem' }}>
        <section className="gst-painel">
          <h3>Sua sessão</h3>
          <div className="gst-legenda">
            <span className="item">Usuário<b>{usuarioBonito(g.sessao.usuario)}</b></span>
            <span className="item">Cargo<b>{g.sessao.cargo}</b></span>
            <span className="item">Setor<b>{g.sessao.setor ?? '—'}</b></span>
            <span className="item">Sessão expira<b>{expira ? expira.toLocaleString('pt-BR') : '—'}</b></span>
            <span className="item">Verificação em 2 etapas (2FA)
              <b>Não disponível nesta versão</b></span>
          </div>
          <p className="muted" style={{ marginTop: '.6rem' }}>
            Cada cargo entra com o próprio login e vê só o seu painel — a permissão é
            conferida no servidor, não só escondida na tela.
          </p>
        </section>
        <section className="gst-painel">
          <h3>LGPD</h3>
          <p className="muted">
            Você pode baixar os dados da sua conta a qualquer momento. Dados de hóspedes
            (documento, preferências) só aparecem para os cargos que precisam deles.
          </p>
          <div className="gst-acoes">
            <button className="btn btn-gold btn-sm" onClick={() => void exportarMeusDados()}>
              Baixar meus dados (JSON)
            </button>
          </div>
          {msg && <p className="msg ok">{msg}</p>}
        </section>
      </div>
      <section className="gst-painel">
        <h3>Log de auditoria</h3>
        <p className="sub">Quem fez o quê, com valor antes → depois</p>
        {!g.podeVerGerencial && (
          <p className="muted">O log completo é do Gerente Geral e do Proprietário.</p>
        )}
        {erroAud && <p className="msg erro">{erroAud}</p>}
        {g.podeVerGerencial && auditoria.length === 0 && !erroAud && (
          <p className="muted">Nenhum registro de auditoria ainda.</p>
        )}
        {g.podeVerGerencial && auditoria.length > 0 && (
          <TabelaScroll>
            <thead>
              <tr><th>Data/hora</th><th>Responsável</th><th>Cargo</th><th>Ação</th><th>Entidade</th><th>Antes → Depois</th><th>Detalhes</th></tr>
            </thead>
            <tbody>
              {auditoria.slice(0, 80).map((a) => (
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
      </section>
    </div>
  );
}

// ---- Reservas avançado: prévia ao vivo, documento, achados e perdidos ----
interface AchadoPerdido {
  id: string; item: string; local: string; quando: string; foto: string; devolvido: boolean;
}
function SecaoReservasAvancado({ g }: { g: GestaoCtx }) {
  const [selId, setSelId] = useState(g.reservaSel);
  useEffect(() => { if (g.reservaSel) setSelId(g.reservaSel); }, [g.reservaSel]);
  const [detalhe, setDetalhe] = useState<Reserva | null>(null);
  const [novoCi, setNovoCi] = useState('');
  const [novoCo, setNovoCo] = useState('');
  const [previaNoites, setPreviaNoites] = useState<{ data: string; valor: number }[]>([]);
  const [documento, setDocumento] = useState('');
  const [opcoesRealoc, setOpcoesRealoc] = useState<RealocacaoOpcao[]>([]);
  const [novoQuarto, setNovoQuarto] = useState(0);
  const [achados, setAchados] = useState<AchadoPerdido[]>(
    () => g.lerPersistido<AchadoPerdido[]>('achadosPerdidos', []),
  );
  const [achadoItem, setAchadoItem] = useState('');
  const [achadoLocal, setAchadoLocal] = useState('');
  const [achadoFoto, setAchadoFoto] = useState('');
  const [ocupado, setOcupado] = useState('');
  const [msg, setMsg] = useState('');
  const [erro, setErro] = useState('');
  const sel = g.reservas.find((r) => r.reservaId === selId) ?? null;

  useEffect(() => {
    if (!selId) { setDetalhe(null); return; }
    buscarReserva(selId).then((r) => {
      setDetalhe(r);
      setNovoCi(r.checkin);
      setNovoCo(r.checkout);
      setDocumento(r.documento ?? '');
    }).catch(() => setDetalhe(null));
    realocacaoOpcoes(selId).then((o) => {
      setOpcoesRealoc(o);
      if (o.length > 0) setNovoQuarto(o[0].numero);
    }).catch(() => setOpcoesRealoc([]));
  }, [selId]);
  // Prévia ao vivo: preço de cada noite nas datas novas, a cada mudança.
  useEffect(() => {
    if (!detalhe || !novoCi || !novoCo || novoCo <= novoCi) { setPreviaNoites([]); return; }
    let vivo = true;
    precoNoites(detalhe.quartoNumero, novoCi, novoCo)
      .then((n) => { if (vivo) setPreviaNoites(n); })
      .catch(() => { if (vivo) setPreviaNoites([]); });
    return () => { vivo = false; };
  }, [detalhe, novoCi, novoCo]);
  const previaTotal = previaNoites.reduce((a, n) => a + n.valor, 0);
  const previaDiferenca = detalhe ? previaTotal - detalhe.totalDiarias : 0;

  async function acao(rotulo: string, fn: () => Promise<string>) {
    setOcupado(rotulo); setErro(''); setMsg('');
    try {
      const texto = await fn();
      setMsg(texto);
      g.notify(texto);
      g.atualizar();
      if (selId) buscarReserva(selId).then(setDetalhe).catch(() => undefined);
    } catch (e) {
      setErro(e instanceof Error ? e.message : 'Não consegui concluir.');
    } finally { setOcupado(''); }
  }
  function fotoAchado(arquivo: File | undefined) {
    if (!arquivo) return;
    const problema = erroFotoArquivo(arquivo);
    if (problema) { setErro(problema); return; }
    const img = new Image();
    const url = URL.createObjectURL(arquivo);
    img.onload = () => {
      const escala = Math.min(1, 400 / Math.max(img.width, img.height));
      const canvas = document.createElement('canvas');
      canvas.width = Math.round(img.width * escala);
      canvas.height = Math.round(img.height * escala);
      canvas.getContext('2d')?.drawImage(img, 0, 0, canvas.width, canvas.height);
      setAchadoFoto(canvas.toDataURL('image/jpeg', 0.72));
      URL.revokeObjectURL(url);
    };
    img.src = url;
  }
  async function salvarAchados(lista: AchadoPerdido[]) {
    setAchados(lista);
    await g.persistir('achadosPerdidos', lista);
  }

  return (
    <div>
      {erro && <p className="msg erro">{erro}</p>}
      {msg && <p className="msg ok">{msg}</p>}
      <section className="gst-painel" style={{ marginBottom: '1rem' }}>
        <h3>Reserva</h3>
        <div className="campo" style={{ maxWidth: 560 }}>
          <label>Escolha a reserva ativa</label>
          <select value={selId} onChange={(e) => { setSelId(e.target.value); g.setReservaSel(e.target.value); }}>
            <option value="">Escolha…</option>
            {g.reservas.filter(reservaAtiva).map((r) => (
              <option key={r.reservaId} value={r.reservaId}>
                {r.hospede} · quarto {r.quarto} · {fmtDataBR(r.checkin)} → {fmtDataBR(r.checkout)}
              </option>
            ))}
          </select>
        </div>
        {detalhe && (
          <p style={{ marginTop: '.6rem' }}>
            <b>{detalhe.hospedeNome}</b> · Quarto {detalhe.quartoNumero} · {detalhe.status}
            {g.veValores ? ` · total ${BRL(detalhe.totalGeral)} · saldo ${BRL(detalhe.saldoRestante)}` : ''}
            <br /><small className="muted">
              Documento: {detalhe.documento ? `${detalhe.documentoTipo || 'Doc.'} ${detalhe.documento}` : 'não registrado'}
              {' · '}Check-in 14h · check-out 12h · mínimo de 1 diária
            </small>
          </p>
        )}
      </section>
      {sel && detalhe && (
        <div className="gst-grade2" style={{ marginBottom: '1rem' }}>
          <section className="gst-painel">
            <h3>Alterar datas com prévia ao vivo</h3>
            <div className="campo-row">
              <div className="campo"><label>Novo check-in</label>
                <CampoDataBR valorIso={novoCi} onIso={setNovoCi} rotulo="Novo check-in" /></div>
              <div className="campo"><label>Novo check-out</label>
                <CampoDataBR valorIso={novoCo} onIso={setNovoCo} rotulo="Novo check-out" /></div>
            </div>
            {novoCo <= novoCi && novoCi && novoCo && (
              <p className="msg erro">O check-out precisa ser depois do check-in (mínimo de 1 diária).</p>
            )}
            {previaNoites.length > 0 && g.veValores && (
              <div className="gst-legenda" style={{ margin: '.6rem 0' }}>
                {previaNoites.map((n) => (
                  <span className="item" key={n.data}>Noite de {fmtDataBR(n.data)}<b>{BRL(n.valor)}</b></span>
                ))}
                <span className="item"><b>Novo total de diárias</b><b>{BRL(previaTotal)}</b></span>
                <span className="item">Diferença para o atual
                  <b>{previaDiferenca === 0 ? 'sem diferença' : `${previaDiferenca > 0 ? '+' : ''}${BRL(previaDiferenca)}`}</b></span>
              </div>
            )}
            <div className="gst-acoes">
              <button className="btn btn-gold btn-sm" disabled={ocupado === 'datas' || novoCo <= novoCi}
                onClick={() => void acao('datas', async () => {
                  const r = await alterarDatas(sel.reservaId, novoCi, novoCo);
                  if (r.conflito) {
                    return `Conflito: ${r.mensagem}${r.quartoSugerido ? ` Quarto sugerido: ${r.quartoSugerido}.` : ''}`;
                  }
                  return `Datas alteradas para ${fmtDataBR(novoCi)} → ${fmtDataBR(novoCo)}${g.veValores ? ` · diferença de ${BRL(r.diferenca)}` : ''}.`;
                })}>Aplicar alteração</button>
            </div>
            <h4 style={{ marginTop: '1rem' }}>Realocar de quarto</h4>
            {opcoesRealoc.length === 0
              ? <p className="muted">Nenhum quarto livre e limpo para realocar agora.</p>
              : (
                <div className="campo-row">
                  <div className="campo"><label>Novo quarto</label>
                    <select value={novoQuarto} onChange={(e) => setNovoQuarto(+e.target.value)}>
                      {opcoesRealoc.map((o) => (
                        <option key={o.numero} value={o.numero}>
                          {o.numero} — {o.nome}{g.veValores ? ` · ${BRL(o.diariaEfetiva ?? o.diaria)}/noite` : ''}
                        </option>
                      ))}
                    </select></div>
                  <button className="btn btn-outline btn-sm" style={{ alignSelf: 'end' }}
                    disabled={ocupado === 'realocar'}
                    onClick={() => void acao('realocar', async () => {
                      const r = await realocarReserva(sel.reservaId, novoQuarto);
                      return `Hóspede realocado para o quarto ${r.quartoNumero}${g.veValores && r.diferencaPendente > 0 ? ` · diferença de ${BRL(r.diferencaPendente)} a pagar` : ''}.`;
                    })}>Realocar</button>
                </div>
              )}
          </section>
          <section className="gst-painel">
            <h3>Documento obrigatório no check-in</h3>
            <p className="sub">Sem CPF ou passaporte válido, o check-in não é liberado</p>
            <div className="campo">
              <label>CPF ou passaporte do hóspede</label>
              <input value={documento} onChange={(e) => setDocumento(e.target.value)}
                placeholder="Ex.: 123.456.789-00 ou AB123456" />
            </div>
            <p className="muted" style={{ marginTop: '.4rem' }}>
              {documento.trim()
                ? (cpfValido(documento) || documento.replace(/\W/g, '').length >= 6
                  ? '✓ Documento com formato válido.'
                  : '⚠ Confira o documento — formato curto demais.')
                : '⚠ Nenhum documento informado.'}
            </p>
            <div className="gst-acoes">
              <button className="btn btn-gold btn-sm" disabled={ocupado === 'checkin' || !!detalhe.checkinFeito}
                onClick={() => void acao('checkin', async () => {
                  if (!documento.trim() || !(cpfValido(documento) || documento.replace(/\W/g, '').length >= 6)) {
                    throw new Error('Documento obrigatório: informe um CPF ou passaporte válido antes do check-in.');
                  }
                  await checkinRecepcao(sel.reservaId);
                  return `Check-in de ${sel.hospede} feito com documento conferido.`;
                })}>
                {detalhe.checkinFeito ? 'Check-in já feito' : 'Fazer check-in'}
              </button>
            </div>
          </section>
        </div>
      )}
      <section className="gst-painel">
        <h3>Achados e perdidos</h3>
        <p className="sub">
          Registro {g.doc && g.lideranca ? 'salvo no painel do hotel (banco)' : 'salvo neste navegador'} · foto pequena (reduzida na hora)
        </p>
        <div className="campo-row">
          <div className="campo"><label>Item</label>
            <input value={achadoItem} onChange={(e) => setAchadoItem(e.target.value)} placeholder="Ex.: óculos de sol" /></div>
          <div className="campo"><label>Onde foi achado</label>
            <input value={achadoLocal} onChange={(e) => setAchadoLocal(e.target.value)} placeholder="Ex.: quarto 402, piscina…" /></div>
          <div className="campo"><label>Foto</label>
            <input type="file" accept="image/jpeg,image/png,image/webp"
              onChange={(e) => fotoAchado(e.target.files?.[0])} /></div>
          {achadoFoto && <img className="gst-foto-perdido" src={achadoFoto} alt="Foto do item" />}
        </div>
        <div className="gst-acoes">
          <button className="btn btn-gold btn-sm" onClick={() => {
            if (!achadoItem.trim()) { setErro('Informe o item achado.'); return; }
            void salvarAchados([{
              id: `${Date.now()}`, item: achadoItem.trim(), local: achadoLocal.trim(),
              quando: new Date().toISOString(), foto: achadoFoto, devolvido: false,
            }, ...achados]);
            setAchadoItem(''); setAchadoLocal(''); setAchadoFoto('');
            setMsg('Item registrado em achados e perdidos.');
          }}>Registrar item</button>
        </div>
        {achados.length === 0 && <p className="muted">Nenhum item registrado.</p>}
        {achados.map((a) => (
          <div className="gst-linha-item" key={a.id}>
            {a.foto && <img className="gst-foto-perdido" src={a.foto} alt="" />}
            <span className="cresce">
              <b>{a.item}</b>{a.devolvido && <> <span className="gst-selo verde">Devolvido</span></>}
              <br /><small className="muted">{a.local || 'Local não informado'} · {fmtDataHoraBR(a.quando)}</small>
            </span>
            {!a.devolvido && (
              <button className="btn btn-outline btn-sm"
                onClick={() => void salvarAchados(achados.map((x) => x.id === a.id ? { ...x, devolvido: true } : x))}>
                Marcar devolvido
              </button>
            )}
            <button className="btn btn-outline btn-sm"
              onClick={() => void salvarAchados(achados.filter((x) => x.id !== a.id))}>
              Remover
            </button>
          </div>
        ))}
      </section>
    </div>
  );
}

// ---- Quartos & Governança+: visão combinada ----
function SecaoQuartosGovernanca({ g }: { g: GestaoCtx }) {
  const [msg, setMsg] = useState('');
  const ehGovernanca = normCargo(g.sessao.setor) === 'governanca';
  return (
    <div>
      {msg && <p className="msg ok">{msg}</p>}
      <div className="gst-cards">
        <div className="gst-card-num"><span className="rotulo">Ocupados</span>
          <span className="valor">{g.numeros.ocupadosNoite}</span>
          <span className="sub">de {g.numeros.vendaveis} vendáveis</span></div>
        <div className="gst-card-num"><span className="rotulo">Aguardando limpeza</span>
          <span className="valor">{g.numeros.limpezaPendente}</span>
          <span className="sub">rota inteligente em Governança</span></div>
        <div className="gst-card-num"><span className="rotulo">Em manutenção</span>
          <span className="valor">{g.manutencoes.length}</span>
          <span className="sub">bloqueados, fora de venda</span></div>
      </div>
      <section className="gst-painel" style={{ marginBottom: '1rem' }}>
        <h3>Quartos por andar</h3>
        <BlocosQuartos g={g} />
      </section>
      <section className="gst-painel">
        <h3>Limpezas pendentes</h3>
        {g.limpezas.length === 0 && <p className="muted">Nenhuma limpeza pendente. ✓</p>}
        {g.limpezas.map((l) => (
          <div className="gst-linha-item" key={l.quarto}>
            <span className="cresce"><b>Quarto {l.quarto}</b> · {l.tipo}
              <br /><small className="muted">Desde {fmtDataHoraBR(l.desde) || '—'}</small></span>
            {ehGovernanca && (
              <button className="btn btn-gold btn-sm" onClick={() => {
                void g.concluirLimpeza(l.quarto)
                  .then(() => setMsg(`Limpeza do quarto ${l.quarto} concluída.`))
                  .catch((e) => setMsg(e instanceof Error ? e.message : 'Não consegui marcar.'));
              }}>Limpeza concluída</button>
            )}
          </div>
        ))}
        <div className="gst-acoes">
          <button className="btn btn-outline btn-sm" onClick={() => g.irPara('governanca')}>Rota inteligente</button>
          <button className="btn btn-outline btn-sm" onClick={() => g.irPara('manutencao')}>Manutenção</button>
          <button className="btn btn-outline btn-sm" onClick={() => g.irPara('mapa')}>Mapa de ocupação</button>
        </div>
      </section>
    </div>
  );
}

// ---- Relatórios & BI: CSV real ----
function SecaoRelatorios({ g }: { g: GestaoCtx }) {
  const hoje = hojeMais(0);
  const relatorios: { nome: string; descricao: string; gerar: () => void }[] = [
    {
      nome: 'Reservas', descricao: `${g.reservas.length} reservas do painel`,
      gerar: () => baixarArquivo(`reservas-${hoje}.csv`, paraCsv(
        ['Código', 'Hóspede', 'Quarto', 'Check-in', 'Check-out', 'Status', 'Pago', ...(g.veValores ? ['Total (R$)'] : [])],
        g.reservas.map((r) => [r.reservaId, r.hospede, r.quarto, r.checkin, r.checkout, r.status,
          r.pago ? 'Sim' : 'Não', ...(g.veValores ? [String(r.total ?? '').replace('.', ',')] : [])]),
      )),
    },
    {
      nome: 'Quartos', descricao: `${g.quartos.length} quartos do inventário`,
      gerar: () => baixarArquivo(`quartos-${hoje}.csv`, paraCsv(
        ['Número', 'Andar', 'Tipo', 'Vista', 'Capacidade', 'Metragem (m²)', ...(g.veValores ? ['Diária (R$)'] : []), 'Estado'],
        [...g.quartos].sort((a, b) => a.numero - b.numero).map((q) => [
          q.numero, andarDoQuarto(q.numero), q.tipo, q.vista, q.capacidade, q.metragemM2,
          ...(g.veValores ? [String(q.diariaEfetiva ?? q.diaria).replace('.', ',')] : []),
          q.emManutencao ? 'Manutenção' : q.emLimpeza ? 'Limpeza' : 'Disponível',
        ]),
      )),
    },
    {
      nome: 'Movimento de hoje', descricao: `${g.chegadas.length} chegadas · ${g.saidas.length} saídas`,
      gerar: () => baixarArquivo(`movimento-${hoje}.csv`, paraCsv(
        ['Tipo', 'Hóspede', 'Quarto', 'Check-in', 'Check-out', 'Feito'],
        [
          ...g.chegadas.map((c) => ['Chegada', c.hospede, c.quarto, c.checkin, c.checkout, c.checkinFeito ? 'Sim' : 'Não']),
          ...g.saidas.map((c) => ['Saída', c.hospede, c.quarto, c.checkin, c.checkout, c.checkoutFeito ? 'Sim' : 'Não']),
        ],
      )),
    },
    {
      nome: 'Previsão 30 dias', descricao: 'Ocupação dia a dia das reservas reais',
      gerar: () => baixarArquivo(`previsao-30-dias-${hoje}.csv`, paraCsv(
        ['Data', 'Quartos ocupados', 'Ocupação (%)', ...(g.veValores ? ['Receita de check-ins (R$)'] : [])],
        serieDiaria(g, 30).map((d) => [d.data, d.ocupados, d.pct,
          ...(g.veValores ? [String(d.receitaCheckin).replace('.', ',')] : [])]),
      )),
    },
    ...(g.podeVerFinanceiro ? [{
      nome: 'Financeiro mensal', descricao: 'Receita e lucro por mês (apresentação)',
      gerar: () => baixarArquivo(`financeiro-mensal-${hoje}.csv`, paraCsv(
        ['Mês', 'Receita (R$)', 'Lucro (R$)'],
        g.financeiroMensal.map((f) => [f.mes,
          String(f.receita).replace('.', ','), String(f.lucro).replace('.', ',')]),
      )),
    }] : []),
    ...(g.podeVerGerencial ? [{
      nome: 'Auditoria', descricao: 'Log completo de auditoria',
      gerar: () => {
        void listarAuditoria().then((lista) => baixarArquivo(`auditoria-${hoje}.csv`, paraCsv(
          ['Quando', 'Usuário', 'Cargo', 'Ação', 'Entidade', 'Antes', 'Depois', 'Detalhes'],
          lista.map((a) => [a.quando, a.usuario, a.cargo, a.acao, a.entidade, a.valorAnterior, a.valorNovo, a.detalhes]),
        ))).catch(() => g.notify('Não consegui gerar o relatório de auditoria.'));
      },
    }] : []),
  ];
  return (
    <div>
      <section className="gst-painel" style={{ marginBottom: '1rem' }}>
        <h3>Resumo para BI</h3>
        <div className="gst-legenda">
          <span className="item">Ocupação da noite<b>{g.numeros.ocupacaoPct}%</b></span>
          {g.veValores && <span className="item">ADR<b>{g.numeros.adr != null ? BRL(g.numeros.adr) : '—'}</b></span>}
          {g.veValores && <span className="item">RevPAR<b>{g.numeros.revpar != null ? BRL(g.numeros.revpar) : '—'}</b></span>}
          <span className="item">Reservas ativas<b>{g.reservas.filter(reservaAtiva).length}</b></span>
          <span className="item">Canceladas / no-show
            <b>{g.reservas.filter((r) => r.status === 'CANCELADA').length} / {g.reservas.filter((r) => r.status === 'NO_SHOW').length}</b></span>
        </div>
      </section>
      <div className="gst-modulos">
        {relatorios.map((r) => (
          <button key={r.nome} type="button" className="gst-modulo" onClick={r.gerar}>
            <span className="ico"><IconeGestao id="relatorios" /></span>
            <b>{r.nome} (CSV)</b>
            <small>{r.descricao} · baixa na hora, abre no Excel</small>
          </button>
        ))}
      </div>
    </div>
  );
}

// ---- Módulos de gestão + atalhos documentados ----
function SecaoModulos({ g }: { g: GestaoCtx }) {
  return (
    <div>
      <div className="gst-modulos" style={{ marginBottom: '1rem' }}>
        {MENU_GESTAO.filter((m) => m.id !== 'modulos' && g.secoesPermitidas.includes(m.id)).map((m) => (
          <button key={m.id} type="button" className="gst-modulo" onClick={() => g.irPara(m.id)}>
            <span className="ico"><IconeGestao id={m.id} /></span>
            <b>{m[g.idiomaMenu]}</b>
            <small>{m.sub}</small>
          </button>
        ))}
      </div>
      <section className="gst-painel">
        <h3>Atalhos de teclado</h3>
        <p className="sub">Funcionam em qualquer tela da gestão (fora de campos de texto)</p>
        <TabelaScroll>
          <thead><tr><th>Teclas</th><th>Vai para</th></tr></thead>
          <tbody>
            {ATALHOS_GESTAO.map((a) => (
              <tr key={a.teclas} className="gst-atalhos">
                <td><kbd className="gst-tecla">{a.teclas}</kbd></td>
                <td>{a.descricao}</td>
              </tr>
            ))}
          </tbody>
        </TabelaScroll>
      </section>
    </div>
  );
}

// ---- Configurações: política, preços, tema, idioma e regras ----
function SecaoConfiguracoes({ g }: { g: GestaoCtx }) {
  return (
    <div>
      <div className="gst-grade2" style={{ marginBottom: '1rem' }}>
        <section className="gst-painel">
          <h3>Aparência da gestão</h3>
          <p className="sub">Só muda o painel de gestão — o site do hóspede continua igual</p>
          <div className="gst-acoes">
            <button className={`chip${!g.escuro ? ' ativo' : ''}`} onClick={() => g.setEscuro(false)}>Claro (bege)</button>
            <button className={`chip${g.escuro ? ' ativo' : ''}`} onClick={() => g.setEscuro(true)}>Escuro</button>
          </div>
          <div className="campo" style={{ maxWidth: 260 }}>
            <label>Idioma do menu</label>
            <select value={g.idiomaMenu} onChange={(e) => g.setIdiomaMenu(e.target.value as IdiomaMenu)}>
              <option value="pt">Português (PT)</option>
              <option value="en">English (EN)</option>
              <option value="es">Español (ES)</option>
            </select>
          </div>
        </section>
        <section className="gst-painel">
          <h3>Regras do hotel</h3>
          <div className="gst-legenda">
            <span className="item">Check-in<b>a partir das 14h</b></span>
            <span className="item">Check-out<b>até as 12h</b></span>
            <span className="item">Estadia mínima<b>1 diária</b></span>
            <span className="item">Trava para pagar<b>15 minutos</b></span>
            <span className="item">PIX sem pagar<b>cancela em 30 min</b></span>
            <span className="item">Trava do check-out no app<b>10 minutos</b></span>
            <span className="item">Cancelamento gratuito<b>até 48h antes</b></span>
            <span className="item">Dentro da janela / no-show<b>multa de 1 diária</b></span>
            <span className="item">Documento no check-in<b>obrigatório</b></span>
          </div>
        </section>
      </div>
      <PoliticaCancelamentoForm lang={g.lang} sessao={g.sessao} notify={g.notify} />
      {g.ehGG
        ? (
          <section className="gst-painel" style={{ marginTop: '1rem' }}>
            <h3>Precificação</h3>
            <PrecificacaoForm lang={g.lang} />
          </section>
        )
        : <p className="gst-aviso" style={{ marginTop: '1rem' }}>Precificação dinâmica e cupons são editados pelo Gerente Geral em Pacotes & cupons.</p>}
    </div>
  );
}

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




// "+3,4%" / "-2,8%" / "0,0%".
function fmtVariacao(v: number) {
  const s = v.toLocaleString('pt-BR', { minimumFractionDigits: 1, maximumFractionDigits: 1 });
  return v > 0 ? `+${s}%` : `${s}%`;
}
function classeVariacao(v: number) {
  return v > 0.05 ? 'sr-badge alta' : v < -0.05 ? 'sr-badge queda' : 'sr-badge neutro';
}

// Caminho SVG de uma fatia da pizza (centro cx,cy, raio r, ângulos em radianos).
function fatiaPizza(cx: number, cy: number, r: number, a0: number, a1: number) {
  const ponto = (a: number): [number, number] => [cx + r * Math.cos(a), cy + r * Math.sin(a)];
  const [x0, y0] = ponto(a0);
  const [x1, y1] = ponto(a1);
  const grande = a1 - a0 > Math.PI ? 1 : 0;
  return `M ${cx} ${cy} L ${x0.toFixed(2)} ${y0.toFixed(2)} A ${r} ${r} 0 ${grande} 1 ${x1.toFixed(2)} ${y1.toFixed(2)} Z`;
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
    // Mesma regra do backend: cargo sem acesso ao movimento do dia nem
    // chama a API (sem 403 no console).
    const podeMovimento = !!sessao.podeVerFinanceiro || cargoEh(sessao,
      'Proprietário', 'Administrador', 'Gerente Geral', 'Gerente de Operações',
      'Gerente de Recepção', 'Recepcionista', 'Concierge', 'Mensageiro',
      'Telefonista');
    if (!podeMovimento) return;
    chegadasHoje().then(setChegadas).catch(() => undefined);
    saidasHoje().then(setSaidas).catch(() => undefined);
  }, [sessao]);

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
