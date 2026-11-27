// Mock client-side da API do Imperial Palace — o site funciona SEM servidor.
//
// Intercepta globalThis.fetch e responde a todas as chamadas /api/* a partir
// do localStorage (chave versionada 'imperial-mock-v1'). Qualquer outra URL
// vai para o fetch original. Regras portadas de HotelService.java,
// AuthService.java, HotelController.java, BrCode.java e DemoPaymentProvider.java
// (preços, taxas, pontos, timers, validações). Pagamento é só demonstração:
// nenhum valor é cobrado e nenhum dado de cartão é guardado — só bandeira,
// últimos 4 dígitos, nome e validade.
//
// Auth: os 32 cargos de equipe entram como slug@imperialpalace.com (digitar
// só o slug também funciona) com a senha única de demonstração, guardada aqui
// só como hash SHA-256 — nunca em texto claro. Hóspede cria a própria conta.
import { cpfValido, luhnValido } from './api';

const DB_KEY = 'imperial-mock-v1';
const CHAVE_PIX_DEMO = 'demo@imperialpalace.com';
// SHA-256 da senha única de demonstração (verificado por teste contra o
// hash calculado no shell). A senha em si nunca aparece neste arquivo.
const SENHA_DEMO_HASH =
  '503911a0fa181a6606ee8e3c557088d972a21d0d82c03e93897e3c791416bf45';

const TRAVA_MINUTOS = 15;
const PIX_MINUTOS = 30;

/** Os 12 cargos de liderança — têm painel administrativo completo (6 abas). */
const LIDERANCAS = new Set([
  'Proprietário', 'Gerente Geral', 'Gerente de Operações', 'Gerente de Recepção',
  'Governanta', 'Encarregado de Lavanderia', 'Gerente de A&B', 'Chef de Cozinha',
  'Gerente de Spa', 'Gerente Financeiro', 'Gerente de Manutenção', 'Chefe de Segurança',
]);

/** Os 4 cargos que podem gerenciar quartos (adicionar/editar/remover). */
const GERENCIAR_QUARTOS = new Set([
  'Proprietário', 'Gerente Geral', 'Gerente de Operações', 'Gerente de Recepção',
]);

const PLANOS: Record<string, { desconto: number; mensalidade: number; nome: string }> = {
  ESSENCIAL: { desconto: 0.1, mensalidade: 0, nome: 'Essencial' },
  PLUS: { desconto: 0.2, mensalidade: 49, nome: 'Plus' },
  PREMIUM: { desconto: 0.3, mensalidade: 99, nome: 'Premium' },
};

/** Frigobar e serviço de quarto — preço de 1 unidade (HotelService.FRIGOBAR). */
const FRIGOBAR: [string, number][] = [
  ['Água — frigobar', 8],
  ['Refrigerante — frigobar', 12],
  ['Cerveja — frigobar', 18],
  ['Vinho — frigobar', 95],
  ['Suco — frigobar', 14],
  ['Snacks — frigobar', 16],
  ['Chocolate — frigobar', 15],
  ['Frutas — frigobar', 24],
  ['Café da manhã no quarto', 45],
  ['Spa — massagem 50 min', 180],
];

const STATUS_ATIVOS = ['TRAVADA', 'AGUARDANDO_PIX', 'PAGA'];

// ---------------------------------------------------------------------------
// SHA-256 puro em TypeScript (sem depender de crypto.subtle, que só existe
// em contexto seguro). Exportado para poder ser testado.
// ---------------------------------------------------------------------------
export function sha256Hex(texto: string): string {
  const K = [
    0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5, 0x3956c25b, 0x59f111f1, 0x923f82a4, 0xab1c5ed5,
    0xd807aa98, 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, 0x80deb1fe, 0x9bdc06a7, 0xc19bf174,
    0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
    0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7, 0xc6e00bf3, 0xd5a79147, 0x06ca6351, 0x14292967,
    0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85,
    0xa2bfe8a1, 0xa81a664b, 0xc24b8b70, 0xc76c51a3, 0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070,
    0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
    0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208, 0x90befffa, 0xa4506ceb, 0xbef9a3f7, 0xc67178f2,
  ];
  const rotr = (x: number, n: number): number => (x >>> n) | (x << (32 - n));
  let h0 = 0x6a09e667;
  let h1 = 0xbb67ae85;
  let h2 = 0x3c6ef372;
  let h3 = 0xa54ff53a;
  let h4 = 0x510e527f;
  let h5 = 0x9b05688c;
  let h6 = 0x1f83d9ab;
  let h7 = 0x5be0cd19;
  const bytes = new TextEncoder().encode(texto);
  const bitLen = bytes.length * 8;
  const totalLen = ((bytes.length + 9 + 63) >> 6) << 6;
  const buf = new Uint8Array(totalLen);
  buf.set(bytes);
  buf[bytes.length] = 0x80;
  const view = new DataView(buf.buffer);
  view.setUint32(totalLen - 8, Math.floor(bitLen / 0x100000000), false);
  view.setUint32(totalLen - 4, bitLen >>> 0, false);
  const w = new Array<number>(64);
  for (let off = 0; off < totalLen; off += 64) {
    for (let i = 0; i < 16; i++) w[i] = view.getUint32(off + i * 4, false);
    for (let i = 16; i < 64; i++) {
      const s0 = rotr(w[i - 15], 7) ^ rotr(w[i - 15], 18) ^ (w[i - 15] >>> 3);
      const s1 = rotr(w[i - 2], 17) ^ rotr(w[i - 2], 19) ^ (w[i - 2] >>> 10);
      w[i] = (w[i - 16] + s0 + w[i - 7] + s1) | 0;
    }
    let a = h0;
    let b = h1;
    let c = h2;
    let d = h3;
    let e = h4;
    let f = h5;
    let g = h6;
    let h = h7;
    for (let i = 0; i < 64; i++) {
      const S1 = rotr(e, 6) ^ rotr(e, 11) ^ rotr(e, 25);
      const ch = (e & f) ^ (~e & g);
      const t1 = (h + S1 + ch + K[i] + w[i]) | 0;
      const S0 = rotr(a, 2) ^ rotr(a, 13) ^ rotr(a, 22);
      const maj = (a & b) ^ (a & c) ^ (b & c);
      const t2 = (S0 + maj) | 0;
      h = g;
      g = f;
      f = e;
      e = (d + t1) | 0;
      d = c;
      c = b;
      b = a;
      a = (t1 + t2) | 0;
    }
    h0 = (h0 + a) | 0;
    h1 = (h1 + b) | 0;
    h2 = (h2 + c) | 0;
    h3 = (h3 + d) | 0;
    h4 = (h4 + e) | 0;
    h5 = (h5 + f) | 0;
    h6 = (h6 + g) | 0;
    h7 = (h7 + h) | 0;
  }
  return [h0, h1, h2, h3, h4, h5, h6, h7]
    .map((x) => (x >>> 0).toString(16).padStart(8, '0'))
    .join('');
}

// ---------------------------------------------------------------------------
// Tipos do banco local
// ---------------------------------------------------------------------------
interface ContaRec {
  email: string;
  nome: string;
  senhaHash: string;
  tipo: 'STAFF' | 'GUEST';
  cargo: string;
  setor: string;
  respondeA: string;
  descricao: string;
  permissoes: string[];
  plano: string | null;
  pontos: number;
  pontosVitalicios: number;
  dataNascimento: string | null;
  preferenciasJson: string;
}

interface QuartoRec {
  numero: number;
  tipo: string;
  nome: string;
  descricao: string;
  vista: string;
  capacidade: number;
  metragemM2: number;
  diaria: number;
  foto: string;
}

interface ConsumoRec {
  descricao: string;
  precoUnitario: number;
  quantidade: number;
  valor: number;
  quando: string;
}

interface ReservaRec {
  id: string;
  contaEmail: string | null;
  quartoNumero: number;
  hospedeNome: string;
  checkin: string;
  checkout: string;
  diaria: number;
  status: string;
  travaExpiraEm: string | null;
  pixExpiraEm: string | null;
  pixCopiaCola: string;
  chaveDigital: string;
  chaveLiberada: boolean;
  chaveLiberadaEm: string | null;
  pagoCom: string;
  motivoBloqueio: string;
  plano: string | null;
  descontoPlano: number;
  descontoPontos: number;
  pontosUsados: number;
  valorPago: number;
  checkinFeito: boolean;
  checkinFeitoEm: string | null;
  documento: string;
  documentoTipo: string;
  telefone: string;
  endereco: string;
  acompanhantesJson: string;
  pedidosEspeciais: string;
  horaChegadaPrevista: string;
  checkoutFeito: boolean;
  reciboNumero: string;
  avaliacaoNota: number | null;
  avaliacaoComentario: string;
  lateCheckout: boolean;
  pontosCreditadosBase: number;
  pontosCreditadosConsumo: number;
  criadoEm: string;
  consumos: ConsumoRec[];
}

interface NotificacaoRec {
  id: number;
  destinatario: string;
  titulo: string;
  mensagem: string;
  tipo: string;
  lida: boolean;
  criadoEm: string;
}

interface CartaoRec {
  id: number;
  contaEmail: string;
  bandeira: string;
  ultimos4: string;
  nomeTitular: string;
  validade: string;
  criadoEm: string;
}

interface AlertaRec {
  para: string;
  mensagem: string;
  quando: string;
}

interface Db {
  contas: ContaRec[];
  quartos: QuartoRec[];
  reservas: ReservaRec[];
  notificacoes: NotificacaoRec[];
  cartoes: CartaoRec[];
  alertas: AlertaRec[];
  paineis: Record<string, string>;
  sessoes: Record<string, string>;
  seqNotif: number;
  seqCartao: number;
}

// ---------------------------------------------------------------------------
// Utilidades: datas (fuso do hotel: America/Sao_Paulo), dinheiro, ids
// ---------------------------------------------------------------------------
const DIA_MS = 86400000;

function dataHoraSP(): { data: string; hora: number } {
  const partes = new Intl.DateTimeFormat('en-CA', {
    timeZone: 'America/Sao_Paulo',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    hour12: false,
  }).formatToParts(new Date());
  const pegar = (tipo: string): string => {
    const p = partes.find((x) => x.type === tipo);
    return p ? p.value : '00';
  };
  return {
    data: `${pegar('year')}-${pegar('month')}-${pegar('day')}`,
    hora: Number(pegar('hour')) % 24,
  };
}

function hojeSP(): string {
  return dataHoraSP().data;
}

function agoraISO(): string {
  return new Date().toISOString();
}

function parseData(s: string): Date {
  const [a, m, d] = s.split('-').map(Number);
  return new Date(Date.UTC(a, m - 1, d));
}

function fmtData(d: Date): string {
  return d.toISOString().slice(0, 10);
}

function somarDias(data: string, dias: number): string {
  const d = parseData(data);
  d.setUTCDate(d.getUTCDate() + dias);
  return fmtData(d);
}

function diasEntre(a: string, b: string): number {
  return Math.round((parseData(b).getTime() - parseData(a).getTime()) / DIA_MS);
}

/** Arredonda para 2 casas (como o BigDecimal HALF_UP do Java, para valores >= 0). */
function r2(v: number): number {
  return Math.round((v + Number.EPSILON) * 100) / 100;
}

function uid(n: number): string {
  const chars = 'abcdefghjkmnpqrstuvwxyz23456789';
  let s = '';
  const rnd = new Uint32Array(n);
  if (typeof crypto !== 'undefined' && crypto.getRandomValues) crypto.getRandomValues(rnd);
  else for (let i = 0; i < n; i++) rnd[i] = Math.floor(Math.random() * 0xffffffff);
  for (let i = 0; i < n; i++) s += chars[rnd[i] % chars.length];
  return s;
}

function tokenNovo(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID();
  }
  return `tok-${Date.now().toString(36)}-${uid(12)}`;
}

function brl(v: number): string {
  return `R$ ${v.toFixed(2).replace('.', ',')}`;
}

// ---------------------------------------------------------------------------
// Planos e Clube Imperial (ClubeImperial.java / Plano.java)
// ---------------------------------------------------------------------------
function planoDe(nome: string | null | undefined): string | null {
  if (!nome) return null;
  const chave = nome.trim().toUpperCase();
  return PLANOS[chave] ? chave : null;
}

function ehLideranca(cargo: string | null | undefined): boolean {
  return !!cargo && LIDERANCAS.has(cargo);
}

function podeGerenciarQuartos(cargo: string | null | undefined): boolean {
  return !!cargo && GERENCIAR_QUARTOS.has(cargo);
}

function nivelDe(pontosVitalicios: number): string {
  if (pontosVitalicios >= 15000) return 'Diamante';
  if (pontosVitalicios >= 5000) return 'Ouro';
  if (pontosVitalicios >= 1000) return 'Prata';
  return 'Bronze';
}

function multiplicadorDe(pontosVitalicios: number): number {
  const nivel = nivelDe(pontosVitalicios);
  if (nivel === 'Diamante') return 2;
  if (nivel === 'Ouro') return 1.5;
  if (nivel === 'Prata') return 1.25;
  return 1;
}

function multiplicadorStr(pontosVitalicios: number): string {
  const nivel = nivelDe(pontosVitalicios);
  if (nivel === 'Diamante') return '2';
  if (nivel === 'Ouro') return '1.5';
  if (nivel === 'Prata') return '1.25';
  return '1';
}

function pontosParaProximoNivel(pontosVitalicios: number): number {
  if (pontosVitalicios >= 15000) return 0;
  if (pontosVitalicios >= 5000) return 15000 - pontosVitalicios;
  if (pontosVitalicios >= 1000) return 5000 - pontosVitalicios;
  return 1000 - pontosVitalicios;
}

function ehMesAniversario(dataNascimento: string | null, hoje: string): boolean {
  return !!dataNascimento && dataNascimento.slice(5, 7) === hoje.slice(5, 7);
}

function multiplicadorEfetivo(
  pontosVitalicios: number,
  dataNascimento: string | null,
  hoje: string,
): number {
  const mult = multiplicadorDe(pontosVitalicios);
  return ehMesAniversario(dataNascimento, hoje) ? mult * 2 : mult;
}

function pontosPorValor(valor: number, mult: number): number {
  if (valor <= 0) return 0;
  return Math.round(valor * mult);
}

// ---------------------------------------------------------------------------
// Matemática da reserva (Reserva.java): diárias com desconto do plano e de
// pontos + taxa de serviço de 10% sobre as diárias com desconto + consumos.
// ---------------------------------------------------------------------------
function diariasDe(r: ReservaRec): number {
  return Math.max(1, diasEntre(r.checkin, r.checkout));
}

function totalDiariasDe(r: ReservaRec): number {
  return r2(r.diaria * diariasDe(r));
}

function subtotalDe(r: ReservaRec): number {
  return Math.max(0, r2(totalDiariasDe(r) - r.descontoPlano - r.descontoPontos));
}

function taxaDe(r: ReservaRec): number {
  return r2(subtotalDe(r) * 0.1);
}

function totalAPagarDe(r: ReservaRec): number {
  return r2(subtotalDe(r) + taxaDe(r));
}

function totalConsumosDe(r: ReservaRec): number {
  return r2(r.consumos.reduce((s, c) => s + c.valor, 0));
}

function totalGeralDe(r: ReservaRec): number {
  return r2(totalAPagarDe(r) + totalConsumosDe(r));
}

function saldoDe(r: ReservaRec): number {
  return Math.max(0, r2(totalGeralDe(r) - r.valorPago));
}

function isPago(r: ReservaRec): boolean {
  return r.status === 'PAGA' || r.status === 'CONCLUIDA';
}

// ---------------------------------------------------------------------------
// BR Code / PIX (BrCode.java): EMV com CRC16-CCITT.
// ---------------------------------------------------------------------------
function crc16Hex(dados: string): string {
  let crc = 0xffff;
  const bytes = new TextEncoder().encode(dados);
  for (const b of bytes) {
    crc ^= b << 8;
    for (let i = 0; i < 8; i++) {
      crc = crc & 0x8000 ? ((crc << 1) ^ 0x1021) & 0xffff : (crc << 1) & 0xffff;
    }
  }
  return crc.toString(16).toUpperCase().padStart(4, '0');
}

function campoEmv(id: string, valor: string): string {
  return id + String(valor.length).padStart(2, '0') + valor;
}

function gerarBrCode(valor: number, txid: string): string {
  const limpo = txid.replace(/[^A-Za-z0-9]/g, '').slice(0, 25) || 'IMPERIALPALACE';
  const conta = campoEmv('00', 'br.gov.bcb.pix') + campoEmv('01', CHAVE_PIX_DEMO);
  const payload =
    campoEmv('00', '01') +
    campoEmv('26', conta) +
    campoEmv('52', '0000') +
    campoEmv('53', '986') +
    campoEmv('54', valor.toFixed(2)) +
    campoEmv('58', 'BR') +
    campoEmv('59', 'IMPERIAL PALACE') +
    campoEmv('60', 'SAO PAULO') +
    campoEmv('62', campoEmv('05', limpo)) +
    '6304';
  return payload + crc16Hex(payload);
}

// ---------------------------------------------------------------------------
// Armazenamento (localStorage com fallback em memória se indisponível)
// ---------------------------------------------------------------------------
const armazenamento: { get(k: string): string | null; set(k: string, v: string): void } =
  (() => {
    try {
      localStorage.setItem('__imperial_teste__', '1');
      localStorage.removeItem('__imperial_teste__');
      return {
        get: (k: string) => localStorage.getItem(k),
        set: (k: string, v: string) => localStorage.setItem(k, v),
      };
    } catch {
      const mem = new Map<string, string>();
      return {
        get: (k: string) => mem.get(k) ?? null,
        set: (k: string, v: string) => {
          mem.set(k, v);
        },
      };
    }
  })();

function carregarDb(): Db {
  try {
    const raw = armazenamento.get(DB_KEY);
    if (raw) {
      const db = JSON.parse(raw) as Db;
      if (db && Array.isArray(db.quartos) && db.quartos.length > 0) return db;
    }
  } catch {
    // Banco corrompido: recria do zero abaixo.
  }
  const db = semear();
  salvarDb(db);
  return db;
}

function salvarDb(db: Db): void {
  try {
    armazenamento.set(DB_KEY, JSON.stringify(db));
  } catch {
    // Armazenamento cheio ou indisponível: segue só em memória nesta sessão.
  }
}

// ---------------------------------------------------------------------------
// Seed (primeira carga). Datas relativas a HOJE — nunca datas fixas.
// ---------------------------------------------------------------------------
function painelPadrao(cargo: string): Record<string, unknown> {
  return {
    indicadores: {
      'Ocupação': '80%',
      'Diária média': 'R$ 500',
      RevPAR: 'R$ 400',
      'Funcionários': '50',
      Receita: 'R$ 326.400,00',
      Despesas: 'R$ 238.100,00',
      Lucro: 'R$ 88.300,00',
    },
    receita: 326400,
    despesas: 238100,
    lucro: 88300,
    tarefas: [
      { titulo: 'Revisar reservas de hoje', detalhe: 'Chegadas e saídas do dia', status: 'Pendente' },
      { titulo: 'Fechar o caixa', detalhe: 'Conferir débitos e recebimentos', status: 'Pendente' },
    ],
    equipe: [
      { nome: 'Equipe de recepção', cargo: 'Recepção', status: 'Ativa' },
      { nome: 'Equipe de governança', cargo: 'Governança', status: 'Ativa' },
    ],
    alertas: ['Quarto 402: check-out pago, pode limpar.'],
    financeiroMensal: [
      { mes: 'Jun/2026', receita: 301200, lucro: 81200 },
      { mes: 'Jul/2026', receita: 315800, lucro: 84500 },
      { mes: 'Ago/2026', receita: 326400, lucro: 88300 },
    ],
    cargo,
  };
}

// [email, nome, cargo, setor, respondeA, descricao, permissoes[]]
const EQUIPE: [string, string, string, string, string, string, string[]][] = [
  // Direção
  ['proprietario@imperialpalace.com', 'Proprietário', 'Proprietário', 'Direção', '—', 'Dono do hotel, define rumo e investimentos.', ['ver_indicadores', 'ver_financeiro', 'ver_painel_equipe', 'ver_tudo']],
  ['gerente.geral@imperialpalace.com', 'Gerente Geral', 'Gerente Geral', 'Direção', 'Proprietário', 'Comanda o hotel inteiro. Responde ao Proprietário.', ['ver_indicadores', 'ver_financeiro', 'ver_painel_equipe', 'ver_tudo']],
  ['gerente.operacoes@imperialpalace.com', 'Gerente de Operações', 'Gerente de Operações', 'Direção', 'Gerente Geral', 'Cuida do dia a dia da operação. Responde ao Gerente Geral.', ['ver_indicadores', 'ver_painel_equipe', 'ver_operacao']],
  // Recepção e Reservas
  ['gerente.recepcao@imperialpalace.com', 'Gerente de Recepção', 'Gerente de Recepção', 'Recepção e Reservas', 'Gerente Geral', 'Lidera a recepção e o atendimento. Responde ao Gerente Geral.', ['ver_painel_recepcao', 'ver_reservas', 'ver_financeiro_reservas']],
  ['recepcionista@imperialpalace.com', 'Recepcionista', 'Recepcionista', 'Recepção e Reservas', 'Gerente de Recepção', 'Check-in, check-out e atendimento. Responde ao Gerente de Recepção.', ['ver_painel_recepcao', 'ver_reservas']],
  ['concierge@imperialpalace.com', 'Concierge', 'Concierge', 'Recepção e Reservas', 'Gerente de Recepção', 'Dicas, passeios e pedidos especiais. Responde ao Gerente de Recepção.', ['ver_painel_recepcao', 'ver_pedidos_hospedes']],
  ['mensageiro@imperialpalace.com', 'Mensageiro', 'Mensageiro', 'Recepção e Reservas', 'Gerente de Recepção', 'Malas, chegada e saída do hóspede. Responde ao Gerente de Recepção.', ['ver_entregas']],
  ['telefonista@imperialpalace.com', 'Telefonista', 'Telefonista', 'Recepção e Reservas', 'Gerente de Recepção', 'Ligações e transferências. Responde ao Gerente de Recepção.', ['ver_painel_recepcao', 'ver_reservas']],
  // Governança
  ['governanta@imperialpalace.com', 'Governanta', 'Governanta', 'Governança', 'Gerente de Operações', 'Chefe da limpeza e dos quartos. Responde ao Gerente de Operações.', ['ver_limpeza', 'ver_tarefas_limpeza']],
  ['camareira@imperialpalace.com', 'Camareira', 'Camareira', 'Governança', 'Governanta', 'Limpa e arruma os quartos. Responde à Governanta.', ['ver_limpeza', 'ver_tarefas_limpeza']],
  ['auxiliar.limpeza@imperialpalace.com', 'Auxiliar de Limpeza', 'Auxiliar de Limpeza', 'Governança', 'Governanta', 'Áreas comuns e corredores. Responde à Governanta.', ['ver_limpeza', 'ver_tarefas_limpeza']],
  ['encarregado.lavanderia@imperialpalace.com', 'Encarregado de Lavanderia', 'Encarregado de Lavanderia', 'Governança', 'Governanta', 'Roupa de cama, toalhas e uniformes. Responde à Governanta.', ['ver_limpeza', 'ver_lavanderia']],
  // Restaurante e Cozinha
  ['gerente.aeb@imperialpalace.com', 'Gerente de A&B', 'Gerente de A&B', 'Restaurante e Cozinha', 'Gerente Geral', 'Restaurante, bar e café da manhã. Responde ao Gerente Geral.', ['ver_pedidos', 'ver_restaurante']],
  ['chef.cozinha@imperialpalace.com', 'Chef de Cozinha', 'Chef de Cozinha', 'Restaurante e Cozinha', 'Gerente de A&B', 'Cardápio e comando da cozinha. Responde ao Gerente de A&B.', ['ver_pedidos', 'ver_cozinha']],
  ['cozinheiro@imperialpalace.com', 'Cozinheiro', 'Cozinheiro', 'Restaurante e Cozinha', 'Chef de Cozinha', 'Prepara pratos e café da manhã. Responde ao Chef de Cozinha.', ['ver_pedidos', 'ver_cozinha']],
  ['garcom@imperialpalace.com', 'Garçom', 'Garçom', 'Restaurante e Cozinha', 'Gerente de A&B', 'Serve mesas e pedidos no quarto. Responde ao Gerente de A&B.', ['ver_pedidos', 'ver_restaurante']],
  ['barman@imperialpalace.com', 'Barman', 'Barman', 'Restaurante e Cozinha', 'Gerente de A&B', 'Drinks e bar. Responde ao Gerente de A&B.', ['ver_pedidos', 'ver_restaurante']],
  // Spa e Massagem
  ['gerente.spa@imperialpalace.com', 'Gerente de Spa', 'Gerente de Spa', 'Spa e Massagem', 'Gerente Geral', 'Agenda, equipe e serviços do spa. Responde ao Gerente Geral.', ['ver_agenda_spa', 'ver_spa']],
  ['massoterapeuta@imperialpalace.com', 'Massoterapeuta', 'Massoterapeuta', 'Spa e Massagem', 'Gerente de Spa', 'Massagens e tratamentos. Responde ao Gerente de Spa.', ['ver_agenda_spa', 'ver_spa']],
  ['esteticista@imperialpalace.com', 'Esteticista', 'Esteticista', 'Spa e Massagem', 'Gerente de Spa', 'Pele, unhas e bem-estar. Responde ao Gerente de Spa.', ['ver_agenda_spa', 'ver_spa']],
  ['recepcionista.spa@imperialpalace.com', 'Recepcionista de Spa', 'Recepcionista de Spa', 'Spa e Massagem', 'Gerente de Spa', 'Agenda e recebe o cliente do spa. Responde ao Gerente de Spa.', ['ver_agenda_spa', 'ver_spa']],
  // Financeiro e Administrativo
  ['gerente.financeiro@imperialpalace.com', 'Gerente Financeiro', 'Gerente Financeiro', 'Financeiro e Administrativo', 'Gerente Geral', 'Caixa, contas e relatórios. Responde ao Gerente Geral.', ['ver_financeiro', 'ver_caixa', 'ver_indicadores']],
  ['contador@imperialpalace.com', 'Contador', 'Contador', 'Financeiro e Administrativo', 'Gerente Financeiro', 'Contas, impostos e folha. Responde ao Gerente Financeiro.', ['ver_financeiro', 'ver_caixa']],
  ['analista.compras@imperialpalace.com', 'Analista de Compras', 'Analista de Compras', 'Financeiro e Administrativo', 'Gerente Financeiro', 'Compra tudo que o hotel precisa. Responde ao Gerente Financeiro.', ['ver_compras', 'ver_financeiro']],
  ['rh@imperialpalace.com', 'RH', 'RH', 'Financeiro e Administrativo', 'Gerente Geral', 'Contrata, treina e cuida da equipe. Responde ao Gerente Geral.', ['ver_folha', 'ver_equipe']],
  // Manutenção
  ['gerente.manutencao@imperialpalace.com', 'Gerente de Manutenção', 'Gerente de Manutenção', 'Manutenção', 'Gerente Geral', 'Luz, água, ar e elevador. Responde ao Gerente Geral.', ['ver_chamados', 'ver_manutencao']],
  ['tecnico.manutencao@imperialpalace.com', 'Técnico de Manutenção', 'Técnico de Manutenção', 'Manutenção', 'Gerente de Manutenção', 'Conserta o que quebra no quarto. Responde ao Gerente de Manutenção.', ['ver_chamados', 'ver_manutencao']],
  ['piscineiro@imperialpalace.com', 'Piscineiro / Jardineiro', 'Piscineiro / Jardineiro', 'Manutenção', 'Gerente de Manutenção', 'Piscina e áreas verdes. Responde ao Gerente de Manutenção.', ['ver_chamados', 'ver_manutencao']],
  // Segurança e Lazer
  ['chefe.seguranca@imperialpalace.com', 'Chefe de Segurança', 'Chefe de Segurança', 'Segurança e Lazer', 'Gerente Geral', 'Segurança, câmeras e rondas. Responde ao Gerente Geral.', ['ver_rondas', 'ver_seguranca']],
  ['vigilante@imperialpalace.com', 'Vigilante', 'Vigilante', 'Segurança e Lazer', 'Chefe de Segurança', 'Ronda e entrada do hotel. Responde ao Chefe de Segurança.', ['ver_rondas', 'ver_seguranca']],
  ['instrutor.academia@imperialpalace.com', 'Instrutor de Academia', 'Instrutor de Academia', 'Segurança e Lazer', 'Gerente de Operações', 'Orienta o treino dos hóspedes. Responde ao Gerente de Operações.', ['ver_agenda_academia', 'ver_lazer']],
  ['recreacionista@imperialpalace.com', 'Recreacionista', 'Recreacionista', 'Segurança e Lazer', 'Gerente de Operações', 'Atividades e animação. Responde ao Gerente de Operações.', ['ver_atividades', 'ver_lazer']],
];

function semearQuartos(): QuartoRec[] {
  // Fotos ORIGINAIS do export (public/media/) — nada de Unsplash.
  // Mapeamento por final do número (spec §6.1): 1→deluxe, 2→piscina,
  // 3→familia, 4→imperial, 5→piscina, 6→deluxe, 7→imperial, 8→piscina.
  const B = './media/';
  const fotoDeluxe = `${B}img-2-a2cae51d7a.jpg`;
  const fotoVista = `${B}img-3-b8f03a1726.jpg`;
  const fotoFamilia = `${B}familia.jpg`;
  const fotoImperial = `${B}img-4-d1dad0b7c0.jpg`;
  const quartos: QuartoRec[] = [];
  for (const andar of [3, 4, 5]) {
    const base = andar * 100;
    quartos.push(
      { numero: base + 1, tipo: 'Deluxe', nome: 'Quarto Deluxe', descricao: 'Varanda com vista para o jardim, banheira de imersão e café da manhã incluso.', vista: 'Jardim', capacidade: 2, metragemM2: 32, diaria: 500, foto: fotoDeluxe },
      { numero: base + 2, tipo: 'Vista Piscina', nome: 'Suíte Vista Piscina', descricao: 'Varanda de frente para a piscina, sol da tarde e vista para o jardim.', vista: 'Piscina', capacidade: 3, metragemM2: 45, diaria: 780, foto: fotoVista },
      { numero: base + 3, tipo: 'Suíte Família', nome: 'Suíte Família', descricao: 'Dois ambientes, varanda ampla e espaço de sobra para toda a família.', vista: 'Jardim', capacidade: 5, metragemM2: 56, diaria: 950, foto: fotoFamilia },
      { numero: base + 4, tipo: 'Imperial', nome: 'Suíte Imperial', descricao: 'Sala de estar, piscina privativa e o pôr do sol mais disputado do hotel.', vista: 'Piscina e mar', capacidade: 4, metragemM2: 68, diaria: 1250, foto: fotoImperial },
      { numero: base + 5, tipo: 'Vista Piscina', nome: 'Suíte Vista Piscina', descricao: 'Varanda de frente para a piscina, sol da tarde e vista para o jardim. Alternativa ao 402.', vista: 'Piscina', capacidade: 3, metragemM2: 45, diaria: 780, foto: fotoVista },
      { numero: base + 6, tipo: 'Deluxe', nome: 'Quarto Deluxe', descricao: 'Varanda com vista para o jardim, banheira de imersão e café da manhã incluso.', vista: 'Jardim', capacidade: 2, metragemM2: 32, diaria: 500, foto: fotoDeluxe },
      { numero: base + 7, tipo: 'Imperial', nome: 'Suíte Imperial', descricao: 'Sala de estar, piscina privativa e o pôr do sol mais disputado do hotel.', vista: 'Piscina e mar', capacidade: 4, metragemM2: 68, diaria: 1250, foto: fotoImperial },
      { numero: base + 8, tipo: 'Vista Piscina', nome: 'Suíte Vista Piscina', descricao: 'Varanda de frente para a piscina, sol da tarde e vista para o jardim.', vista: 'Piscina', capacidade: 3, metragemM2: 45, diaria: 780, foto: fotoVista },
    );
  }
  return quartos;
}

function reservaSeed(
  quartoNumero: number,
  hospedeNome: string,
  checkin: string,
  checkout: string,
  diaria: number,
  extras: Partial<ReservaRec>,
): ReservaRec {
  const r: ReservaRec = {
    id: uid(8),
    contaEmail: null,
    quartoNumero,
    hospedeNome,
    checkin,
    checkout,
    diaria,
    status: 'PAGA',
    travaExpiraEm: null,
    pixExpiraEm: null,
    pixCopiaCola: '',
    chaveDigital: `IP-${quartoNumero}-${uid(6).toUpperCase()}`,
    chaveLiberada: false,
    chaveLiberadaEm: null,
    pagoCom: 'Cartão •••• 1111 em 1x',
    motivoBloqueio: '',
    plano: null,
    descontoPlano: 0,
    descontoPontos: 0,
    pontosUsados: 0,
    valorPago: 0,
    checkinFeito: false,
    checkinFeitoEm: null,
    documento: '',
    documentoTipo: '',
    telefone: '',
    endereco: '',
    acompanhantesJson: '[]',
    pedidosEspeciais: '',
    horaChegadaPrevista: '',
    checkoutFeito: false,
    reciboNumero: '',
    avaliacaoNota: null,
    avaliacaoComentario: '',
    lateCheckout: false,
    pontosCreditadosBase: 0,
    pontosCreditadosConsumo: 0,
    criadoEm: agoraISO(),
    consumos: [],
    ...extras,
  };
  r.valorPago = totalAPagarDe(r);
  return r;
}

function semear(): Db {
  const hoje = hojeSP();
  const contas: ContaRec[] = EQUIPE.map(([email, nome, cargo, setor, respondeA, descricao, permissoes]) => ({
    email,
    nome,
    senhaHash: SENHA_DEMO_HASH,
    tipo: 'STAFF' as const,
    cargo,
    setor,
    respondeA,
    descricao,
    permissoes,
    plano: null,
    pontos: 0,
    pontosVitalicios: 0,
    dataNascimento: null,
    preferenciasJson: '',
  }));
  // Conta pública de demonstração do hóspede (mesma senha de demonstração).
  contas.push({
    email: 'cliente@imperialpalace.com',
    nome: 'Cliente',
    senhaHash: SENHA_DEMO_HASH,
    tipo: 'GUEST',
    cargo: 'Cliente',
    setor: 'Hóspede',
    respondeA: '—',
    descricao: 'Usuário padrão do site: reserva, paga, vê a chave digital e o extrato.',
    permissoes: ['ver_minha_reserva', 'ver_chave', 'ver_extrato'],
    plano: null,
    pontos: 0,
    pontosVitalicios: 0,
    dataNascimento: null,
    preferenciasJson: '',
  });

  const quartos = semearQuartos();

  // Reservas de exemplo (relativas a hoje) + a reserva futura do 402 do Java
  // (check-in hoje+3, 2 diárias): é ela que cria o conflito na demonstração
  // de "ficar mais dias".
  const reservas: ReservaRec[] = [
    // Chegada de hoje (aparece em "Chegadas de hoje" e ocupa o 303 no mapa).
    reservaSeed(303, 'Mariana Costa', hoje, somarDias(hoje, 2), 950, {
      horaChegadaPrevista: '14:00',
      telefone: '(11) 98765-4321',
    }),
    // Hóspede já dentro do hotel (ocupa o 505 no mapa).
    reservaSeed(505, 'Ricardo Almeida', somarDias(hoje, -1), somarDias(hoje, 1), 780, {
      checkinFeito: true,
      documento: '52998224725',
      documentoTipo: 'CPF',
      chaveLiberada: true,
      chaveLiberadaEm: somarDias(hoje, -1) + 'T14:00:00.000Z',
      horaChegadaPrevista: '11:00',
    }),
    // Saída de hoje (aparece em "Saídas de hoje").
    reservaSeed(401, 'Juliana Ferreira', somarDias(hoje, -2), hoje, 500, {
      checkinFeito: true,
      documento: '52998224725',
      documentoTipo: 'CPF',
      horaChegadaPrevista: '15:00',
    }),
    // Reserva futura do 402 (seed do Java).
    reservaSeed(402, 'Reserva futura (demonstração)', somarDias(hoje, 3), somarDias(hoje, 5), 780, {
      pagoCom: 'DEMO',
    }),
  ];

  const notificacoes: NotificacaoRec[] = [
    { id: 1, destinatario: 'GERAL', titulo: 'Bem-vindo ao Imperial Palace', mensagem: 'Ganhe 10% de desconto na sua primeira reserva com o plano Essencial.', tipo: 'desconto', lida: false, criadoEm: agoraISO() },
    { id: 2, destinatario: 'GERAL', titulo: 'Spa em oferta', mensagem: 'Massagens com 20% de desconto esta semana. Agende na recepção do spa.', tipo: 'novidade', lida: false, criadoEm: agoraISO() },
    { id: 3, destinatario: 'GERAL', titulo: 'Nova Suíte Imperial', mensagem: 'Conheça a nossa suíte presidencial com vista para o mar.', tipo: 'novidade', lida: false, criadoEm: agoraISO() },
    { id: 4, destinatario: 'GERAL', titulo: 'Evento no hotel', mensagem: 'Jantar especial neste fim de semana no restaurante do hotel.', tipo: 'novidade', lida: false, criadoEm: agoraISO() },
    { id: 5, destinatario: 'GERAL', titulo: 'Oferta da semana', mensagem: 'Reserve 2 diárias e ganhe 50% na segunda diária.', tipo: 'desconto', lida: false, criadoEm: agoraISO() },
  ];

  const paineis: Record<string, string> = {};
  for (const cargo of LIDERANCAS) paineis[cargo] = JSON.stringify(painelPadrao(cargo));

  return {
    contas,
    quartos,
    reservas,
    notificacoes,
    cartoes: [],
    alertas: [],
    paineis,
    sessoes: {},
    seqNotif: 6,
    seqCartao: 1,
  };
}

// ---------------------------------------------------------------------------
// Visões (mesmo formato do HotelController.java)
// ---------------------------------------------------------------------------
function sessaoView(conta: ContaRec, token: string): Record<string, unknown> {
  return {
    token,
    usuario: conta.email,
    nome: conta.nome,
    cargo: conta.cargo,
    setor: conta.setor,
    respondeA: conta.respondeA,
    descricao: conta.descricao,
    permissoes: conta.permissoes,
    ehLideranca: ehLideranca(conta.cargo),
    podeGerenciarQuartos: podeGerenciarQuartos(conta.cargo),
    plano: conta.plano,
    pontos: conta.pontos,
    demonstracao: true,
  };
}

function reservaView(r: ReservaRec): Record<string, unknown> {
  return {
    id: r.id,
    hospedeId: r.id,
    contaEmail: r.contaEmail ?? '',
    quartoNumero: r.quartoNumero,
    hospedeNome: r.hospedeNome,
    checkin: r.checkin,
    checkout: r.checkout,
    diarias: diariasDe(r),
    diaria: r.diaria,
    totalDiarias: totalDiariasDe(r),
    plano: r.plano,
    descontoPlano: r.descontoPlano,
    descontoPontos: r.descontoPontos,
    pontosUsados: r.pontosUsados,
    subtotalDiarias: subtotalDe(r),
    taxaServico: taxaDe(r),
    totalAPagar: totalAPagarDe(r),
    valorPago: r.valorPago,
    saldoRestante: saldoDe(r),
    totalConsumos: totalConsumosDe(r),
    totalGeral: totalGeralDe(r),
    status: r.status,
    travaExpiraEm: r.travaExpiraEm ?? '',
    pixExpiraEm: r.pixExpiraEm ?? '',
    pixCopiaCola: r.pixCopiaCola,
    chaveDigital: r.chaveDigital,
    chaveLiberada: r.chaveLiberada,
    chaveLiberadaEm: r.chaveLiberadaEm ?? '',
    pagoCom: r.pagoCom,
    motivoBloqueio: r.motivoBloqueio,
    checkinFeito: r.checkinFeito,
    documento: r.documento,
    documentoTipo: r.documentoTipo,
    checkoutFeito: r.checkoutFeito,
    reciboNumero: r.reciboNumero,
    lateCheckout: r.lateCheckout,
    avaliacaoNota: r.avaliacaoNota ?? 0,
    pontosCreditadosBase: r.pontosCreditadosBase,
    pontosCreditadosConsumo: r.pontosCreditadosConsumo,
    consumos: r.consumos.map((c) => ({ ...c })),
  };
}

function extratoView(r: ReservaRec): Record<string, unknown> {
  return {
    reservaId: r.id,
    hospede: r.hospedeNome,
    quarto: r.quartoNumero,
    totalDiarias: totalDiariasDe(r),
    descontoPlano: r.descontoPlano,
    descontoPontos: r.descontoPontos,
    taxaServico: taxaDe(r),
    totalAPagar: totalAPagarDe(r),
    valorPago: r.valorPago,
    saldoRestante: saldoDe(r),
    consumos: r.consumos.map((c) => ({
      descricao: c.descricao,
      precoUnitario: c.precoUnitario,
      quantidade: c.quantidade,
      valor: c.valor,
      quando: c.quando,
    })),
    totalConsumos: totalConsumosDe(r),
    totalGeral: totalGeralDe(r),
    status: r.status,
    chaveDigital: r.chaveDigital,
    chaveLiberada: r.chaveLiberada,
  };
}

function clubeView(conta: ContaRec): Record<string, unknown> {
  return {
    nome: conta.nome,
    nivel: nivelDe(conta.pontosVitalicios),
    multiplicador: multiplicadorStr(conta.pontosVitalicios),
    pontos: conta.pontos,
    pontosVitalicios: conta.pontosVitalicios,
    pontosParaProximoNivel: pontosParaProximoNivel(conta.pontosVitalicios),
    aniversarioEsteMes: ehMesAniversario(conta.dataNascimento, hojeSP()),
    dataNascimento: conta.dataNascimento ?? '',
    plano: conta.plano,
  };
}

function contaView(conta: ContaRec): Record<string, unknown> {
  return {
    usuario: conta.email,
    nome: conta.nome,
    cargo: conta.cargo,
    plano: conta.plano,
    pontos: conta.pontos,
    pontosVitalicios: conta.pontosVitalicios,
    dataNascimento: conta.dataNascimento ?? '',
    preferenciasJson: conta.preferenciasJson,
    clube: clubeView(conta),
  };
}

// ---------------------------------------------------------------------------
// Regras de domínio
// ---------------------------------------------------------------------------
function notificar(
  db: Db,
  destinatario: string,
  titulo: string,
  mensagem: string,
  tipo: string,
): void {
  db.notificacoes.push({
    id: db.seqNotif++,
    destinatario,
    titulo,
    mensagem,
    tipo,
    lida: false,
    criadoEm: agoraISO(),
  });
}

function alertar(db: Db, para: string, mensagem: string): void {
  db.alertas.push({ para, mensagem, quando: agoraISO() });
}

/** O quarto está ocupado nesse período por outra reserva ativa? */
function quartoOcupado(
  db: Db,
  quartoNumero: number,
  checkin: string,
  checkout: string,
  ignorarId: string | null,
): boolean {
  return db.reservas.some(
    (r) =>
      r.quartoNumero === quartoNumero &&
      r.id !== ignorarId &&
      STATUS_ATIVOS.includes(r.status) &&
      checkin < r.checkout &&
      checkout > r.checkin,
  );
}

function quartoOcupadoHoje(db: Db, numero: number): boolean {
  const dia = hojeSP();
  return db.reservas.some(
    (r) =>
      r.quartoNumero === numero &&
      STATUS_ATIVOS.includes(r.status) &&
      dia >= r.checkin &&
      dia < r.checkout,
  );
}

/**
 * Sugestão de quarto alternativo quando o escolhido está ocupado: mesma
 * categoria e mesmo andar primeiro (402 ocupado → 405), depois mesma
 * categoria em outro andar, depois qualquer quarto livre. -1 se lotado.
 */
function sugerirAlternativo(
  db: Db,
  quarto: QuartoRec,
  checkin: string,
  checkout: string,
): number {
  const andar = Math.floor(quarto.numero / 100);
  const livres = db.quartos
    .filter((q) => q.numero !== quarto.numero && !quartoOcupado(db, q.numero, checkin, checkout, null))
    .sort((a, b) => {
      const tipoA = a.tipo === quarto.tipo ? 0 : 1;
      const tipoB = b.tipo === quarto.tipo ? 0 : 1;
      if (tipoA !== tipoB) return tipoA - tipoB;
      const andarA = Math.floor(a.numero / 100) === andar ? 0 : 1;
      const andarB = Math.floor(b.numero / 100) === andar ? 0 : 1;
      if (andarA !== andarB) return andarA - andarB;
      return a.numero - b.numero;
    });
  return livres.length > 0 ? livres[0].numero : -1;
}

/** Expiração automática: trava de 15 min e PIX de 30 min cancelam sozinhos. */
function verificarExpiracoes(db: Db): void {
  const agora = agoraISO();
  for (const r of db.reservas) {
    if (r.status === 'TRAVADA' && r.travaExpiraEm && agora > r.travaExpiraEm) {
      r.status = 'CANCELADA';
      r.motivoBloqueio = 'Trava de 15 minutos expirou sem pagamento. Quarto liberado.';
    }
    if (r.status === 'AGUARDANDO_PIX' && r.pixExpiraEm && agora > r.pixExpiraEm) {
      r.status = 'CANCELADA';
      r.motivoBloqueio = 'PIX não pago em 30 minutos. Reserva cancelada e quarto liberado.';
    }
  }
}

/** Prévia de pontos: quantos pontos esta estadia vai dar no check-in. */
function previaPontos(db: Db, r: ReservaRec): number {
  if (!r.contaEmail) return 0;
  const conta = db.contas.find((c) => c.email === r.contaEmail);
  if (!conta) return 0;
  const mult = multiplicadorEfetivo(conta.pontosVitalicios, conta.dataNascimento, hojeSP());
  return pontosPorValor(totalAPagarDe(r), mult);
}

/** Pagamento aprovado: marca PAGA, gera a chave, debita os pontos usados. */
function liberarPagamento(db: Db, r: ReservaRec, meio: string): void {
  r.status = 'PAGA';
  r.pagoCom = meio;
  r.motivoBloqueio = '';
  r.valorPago = totalAPagarDe(r);
  r.chaveDigital = `IP-${r.quartoNumero}-${uid(6).toUpperCase()}`;
  r.chaveLiberada = false;
  if (r.pontosUsados > 0 && r.contaEmail) {
    const conta = db.contas.find((c) => c.email === r.contaEmail);
    if (conta) conta.pontos = Math.max(0, conta.pontos - r.pontosUsados);
  }
  if (r.contaEmail) {
    notificar(
      db,
      r.contaEmail,
      'Pagamento confirmado',
      `Sua reserva do quarto ${r.quartoNumero} foi confirmada. Faça o check-in online para liberar a chave digital às 11h do dia da chegada.`,
      'estadia',
    );
  }
}

/** Guarda o cartão: só bandeira, últimos 4 dígitos, nome e validade. */
function salvarCartaoRec(
  db: Db,
  contaEmail: string,
  numeroCartao: string,
  nomeTitular: string,
  validade: string,
): CartaoRec {
  const digitos = (numeroCartao ?? '').replace(/\D/g, '');
  if (!luhnValido(digitos)) throw new ErroApi(400, 'Número do cartão inválido.');
  const bandeira = digitos.startsWith('4')
    ? 'Visa'
    : digitos.startsWith('5')
      ? 'Mastercard'
      : digitos.startsWith('3')
        ? 'Amex'
        : 'Cartão';
  const cartao: CartaoRec = {
    id: db.seqCartao++,
    contaEmail,
    bandeira,
    ultimos4: digitos.slice(-4),
    nomeTitular: (nomeTitular ?? '').trim(),
    validade: (validade ?? '').trim(),
    criadoEm: agoraISO(),
  };
  db.cartoes.push(cartao);
  return cartao;
}

// ---------------------------------------------------------------------------
// Painel por cargo (AuthService.meuPainel) — cada cargo vê só o seu painel.
// ---------------------------------------------------------------------------
function tarefa(titulo: string, detalhe: string, status: string): Record<string, string> {
  return { titulo, detalhe, status };
}

function linhasReservaPainel(db: Db, comValores: boolean): Record<string, unknown>[] {
  return db.reservas
    .slice()
    .sort((a, b) => (a.criadoEm < b.criadoEm ? -1 : 1))
    .map((r) => {
      const linha: Record<string, unknown> = {
        hospede: r.hospedeNome,
        quarto: r.quartoNumero,
        periodo: `${r.checkin} → ${r.checkout}`,
        status: r.status,
        pago: isPago(r),
      };
      if (comValores) {
        linha.total = brl(totalGeralDe(r));
        linha.pagoCom = r.pagoCom;
      }
      return linha;
    });
}

function indicadoresPadrao(): Record<string, string> {
  return {
    'Ocupação': '80%',
    'Diária média': 'R$ 500',
    RevPAR: 'R$ 400',
    'Funcionários': '50',
  };
}

function tarefasRecepcao(db: Db): Record<string, string>[] {
  const tarefas: Record<string, string>[] = [];
  for (const r of db.reservas) {
    if (r.status === 'PAGA') {
      tarefas.push(tarefa(`Check-in do quarto ${r.quartoNumero}`, `${r.hospedeNome} · ${r.checkin}`, 'Aguardando chegada'));
    }
  }
  for (const r of db.reservas) {
    if (r.status === 'CHECKIN_BLOQUEADO') {
      tarefas.push(tarefa(`Regularizar pagamento — quarto ${r.quartoNumero}`, `${r.hospedeNome} · ${r.motivoBloqueio}`, 'Pendente'));
    }
  }
  if (tarefas.length === 0) {
    tarefas.push(tarefa('Nenhum check-in pendente', 'Nenhuma reserva paga aguardando chegada.', 'OK'));
  }
  return tarefas;
}

function tarefasMensageiro(db: Db): Record<string, string>[] {
  const tarefas: Record<string, string>[] = [];
  for (const a of db.alertas) {
    if (a.para === 'mensageiro') tarefas.push(tarefa(a.mensagem, 'Aviso automático do sistema', 'Pendente'));
  }
  tarefas.push(tarefa('Levar malas do quarto 402 para o 405 às 11h', 'Troca de quarto por conflito — hóspede pediu +2 dias.', 'Agendado'));
  tarefas.push(tarefa('Receber hóspedes na entrada', 'Ajudar com as malas na chegada e na saída.', 'Rotina'));
  return tarefas;
}

function tarefasLimpeza(db: Db, cargo: string): Record<string, string>[] {
  const tarefas: Record<string, string>[] = [];
  for (const r of db.reservas) {
    if (r.status === 'CONCLUIDA') {
      tarefas.push(tarefa(`Limpar quarto ${r.quartoNumero}`, 'Check-out pago — quarto vazio, pode ir limpar.', 'Pendente'));
    }
  }
  if (cargo === 'Encarregado de Lavanderia') {
    tarefas.push(tarefa('Roupa de cama e toalhas', 'Recolher, lavar e repor nos quartos.', 'Rotina'));
    tarefas.push(tarefa('Uniformes da equipe', 'Lavar e organizar os uniformes.', 'Rotina'));
  } else if (cargo === 'Auxiliar de Limpeza') {
    tarefas.push(tarefa('Áreas comuns e corredores', 'Limpeza do lobby, corredores e elevadores.', 'Rotina'));
    tarefas.push(tarefa('Piscina — área externa', 'Limpeza das espreguiçadeiras e do deck.', 'Rotina'));
  } else {
    tarefas.push(tarefa('Arrumar quartos ocupados', 'Troca de toalhas e arrumação diária.', 'Rotina'));
  }
  if (tarefas.length === 0) {
    tarefas.push(tarefa('Nenhum quarto para limpar no momento', 'Os alertas de check-out aparecem aqui automaticamente.', 'OK'));
  }
  return tarefas;
}

function tarefasPedidos(db: Db): Record<string, string>[] {
  const tarefas: Record<string, string>[] = [];
  for (const r of db.reservas) {
    for (const c of r.consumos) {
      tarefas.push(tarefa(c.descricao, `Quarto ${r.quartoNumero} · ${r.hospedeNome}`, 'Pedido'));
    }
  }
  tarefas.push(tarefa('Café da manhã — buffet', 'Servir das 7h às 10h no restaurante.', 'Rotina'));
  tarefas.push(tarefa('Jantar — serviço à la carte', 'Servir das 19h às 22h.', 'Rotina'));
  return tarefas;
}

function tarefasSpa(db: Db): Record<string, string>[] {
  const tarefas: Record<string, string>[] = [
    tarefa('09:00 — Massagem relaxante', 'Quarto 402 · 50 min · Massoterapeuta', 'Agendado'),
    tarefa('11:00 — Limpeza de pele', 'Esteticista', 'Agendado'),
    tarefa('15:00 — Massagem terapêutica', 'Massoterapeuta', 'Agendado'),
  ];
  for (const r of db.reservas) {
    for (const c of r.consumos) {
      if (c.descricao.toLowerCase().includes('spa')) {
        tarefas.push(tarefa(c.descricao, 'Pedido lançado no extrato do hóspede', 'Pedido'));
      }
    }
  }
  return tarefas;
}

function tarefasFinanceiro(cargo: string): Record<string, string>[] {
  if (cargo === 'RH') {
    return [
      tarefa('Folha de pagamento — 50 funcionários', 'Fechar a folha do mês.', 'Pendente'),
      tarefa('Treinamento da equipe', 'Treinar novos recepcionistas.', 'Agendado'),
    ];
  }
  if (cargo === 'Analista de Compras') {
    return [
      tarefa('Comprar 1.536 sabonetes', 'Pedido em compras — repor o estoque.', 'Pendente'),
      tarefa('Repor toalhas e roupa de cama', 'Pedido ao fornecedor.', 'Pendente'),
    ];
  }
  if (cargo === 'Contador') {
    return [
      tarefa('Impostos do mês', 'Apurar e classificar as receitas.', 'Pendente'),
      tarefa('Créditos tributários', 'Conferir a quantidade de créditos.', 'Pendente'),
    ];
  }
  return [
    tarefa('Fechar o caixa do dia', 'Conferir débitos, recebimentos e fluxo de caixa.', 'Pendente'),
    tarefa('Painel de resultado', 'Lucro, despesas e indicadores de receita.', 'Rotina'),
  ];
}

function tarefasManutencao(): Record<string, string>[] {
  return [
    tarefa('Ar-condicionado do quarto 403', 'Não está gelando — verificar o aparelho.', 'Pendente'),
    tarefa('Piscina — tratamento da água', 'Medir o cloro e limpar o filtro.', 'Rotina'),
    tarefa('Jardim — rega e poda', 'Cuidar das áreas verdes do hotel.', 'Rotina'),
  ];
}

function tarefasSeguranca(cargo: string): Record<string, string>[] {
  if (cargo === 'Instrutor de Academia') {
    return [
      tarefa('07:00 — Treino funcional', 'Orientar os hóspedes na academia.', 'Agendado'),
      tarefa('17:00 — Aula de alongamento', 'Turma da tarde.', 'Agendado'),
    ];
  }
  if (cargo === 'Recreacionista') {
    return [
      tarefa('10:00 — Atividades na piscina', 'Jogos e animação para os hóspedes.', 'Agendado'),
      tarefa('16:00 — Recreação infantil', 'Atividades com as crianças.', 'Agendado'),
    ];
  }
  return [
    tarefa('Ronda 22h — entrada e estacionamento', 'Ronda e câmeras do hotel.', 'Agendado'),
    tarefa('Ronda 02h — corredores e andares', 'Verificar portas e áreas comuns.', 'Agendado'),
  ];
}

function montarPainel(db: Db, conta: ContaRec): Record<string, unknown> {
  const painel: Record<string, unknown> = {
    usuario: conta.email,
    nome: conta.nome,
    cargo: conta.cargo,
    setor: conta.setor,
    respondeA: conta.respondeA,
    descricao: conta.descricao,
    permissoes: conta.permissoes,
    ehLideranca: ehLideranca(conta.cargo),
    podeGerenciarQuartos: podeGerenciarQuartos(conta.cargo),
  };
  const alertasDe = (para: string | null): string[] =>
    db.alertas.filter((a) => !para || a.para === para).map((a) => a.mensagem);

  const painelCliente = (): void => {
    painel.tipo = 'cliente';
    painel.titulo = 'Minha estadia';
    painel.subtitulo = 'Sua reserva, sua chave digital e seu extrato — só o que é seu.';
    painel.mensagem =
      'Use o código da sua reserva na Área do hóspede para ver a chave digital ' +
      'e o extrato ao vivo, lançar um consumo ou ficar mais dias.';
  };

  switch (conta.setor) {
    case 'Hóspede':
      painelCliente();
      break;
    case 'Direção':
      painel.tipo = 'direcao';
      painel.titulo = 'Painel da Direção';
      painel.subtitulo = 'Indicadores do hotel e situação das reservas.';
      painel.indicadores = indicadoresPadrao();
      painel.reservas = linhasReservaPainel(db, true);
      painel.alertas = alertasDe(null);
      break;
    case 'Recepção e Reservas':
      if (conta.cargo === 'Mensageiro') {
        painel.tipo = 'mensageiro';
        painel.titulo = 'Entregas de malas';
        painel.subtitulo = 'Só as suas entregas — sem valores financeiros.';
        painel.tarefas = tarefasMensageiro(db);
        painel.alertas = alertasDe('mensageiro');
      } else {
        painel.tipo = 'recepcao';
        painel.titulo = 'Painel da Recepção';
        painel.subtitulo = 'Verde = pago · Vermelho = devendo / bloqueado.';
        painel.reservas = linhasReservaPainel(db, true);
        painel.chegadasHoje = movimentoHoje(db, 'chegadas');
        painel.saidasHoje = movimentoHoje(db, 'saidas');
        painel.tarefas = tarefasRecepcao(db);
        painel.alertas = alertasDe(null);
      }
      break;
    case 'Governança':
      painel.tipo = 'governanca';
      painel.titulo = 'Tarefas de limpeza';
      painel.subtitulo = 'Só tarefas de limpeza — sem valores financeiros.';
      painel.tarefas = tarefasLimpeza(db, conta.cargo);
      painel.alertas = alertasDe('camareira');
      break;
    case 'Restaurante e Cozinha':
      painel.tipo = 'restaurante';
      painel.titulo = 'Pedidos da cozinha';
      painel.subtitulo = 'Pedidos dos quartos e do restaurante.';
      painel.tarefas = tarefasPedidos(db);
      break;
    case 'Spa e Massagem':
      painel.tipo = 'spa';
      painel.titulo = 'Agenda do spa';
      painel.subtitulo = 'Atendimentos de hoje.';
      painel.tarefas = tarefasSpa(db);
      break;
    case 'Financeiro e Administrativo': {
      painel.tipo = 'financeiro';
      painel.titulo = 'Painel Financeiro';
      painel.subtitulo = 'Caixa, relatórios e folha.';
      painel.indicadores = indicadoresPadrao();
      const diarias = db.reservas.filter(isPago).reduce((s, r) => s + totalDiariasDe(r), 0);
      const consumos = db.reservas.reduce((s, r) => s + totalConsumosDe(r), 0);
      painel.caixa = {
        'Receita de diárias (reservas pagas)': brl(r2(diarias)),
        'Receita de consumos': brl(r2(consumos)),
        'Receita total': brl(r2(diarias + consumos)),
      };
      painel.tarefas = tarefasFinanceiro(conta.cargo);
      break;
    }
    case 'Manutenção':
      painel.tipo = 'manutencao';
      painel.titulo = 'Chamados de manutenção';
      painel.subtitulo = 'O que precisa de conserto no hotel.';
      painel.tarefas = tarefasManutencao();
      break;
    case 'Segurança e Lazer':
      painel.tipo = 'seguranca';
      painel.titulo =
        conta.cargo === 'Instrutor de Academia'
          ? 'Agenda da academia'
          : conta.cargo === 'Recreacionista'
            ? 'Atividades e animação'
            : 'Rondas e segurança';
      painel.subtitulo = 'Rondas, academia e atividades.';
      painel.tarefas = tarefasSeguranca(conta.cargo);
      break;
    default:
      painelCliente();
  }
  // Liderança: painel administrativo completo (6 abas), editável, salvo no banco.
  if (ehLideranca(conta.cargo)) {
    try {
      painel.admin = JSON.parse(
        db.paineis[conta.cargo] ?? JSON.stringify(painelPadrao(conta.cargo)),
      ) as Record<string, unknown>;
    } catch {
      painel.admin = painelPadrao(conta.cargo);
    }
  }
  return painel;
}

function linhaMovimento(r: ReservaRec): Record<string, unknown> {
  return {
    reservaId: r.id,
    hospede: r.hospedeNome,
    quarto: r.quartoNumero,
    checkin: r.checkin,
    checkout: r.checkout,
    status: r.status,
    checkinFeito: r.checkinFeito,
    checkoutFeito: r.checkoutFeito,
    documento: r.documento,
    telefone: r.telefone,
    horaChegada: r.horaChegadaPrevista,
  };
}

function movimentoHoje(db: Db, qual: 'chegadas' | 'saidas'): Record<string, unknown>[] {
  const dia = hojeSP();
  verificarExpiracoes(db);
  const lista = db.reservas.filter((r) => {
    if (qual === 'chegadas') return r.checkin === dia && r.status === 'PAGA';
    return (
      r.checkout === dia && (r.status === 'PAGA' || r.status === 'CONCLUIDA')
    );
  });
  lista.sort((a, b) => (a.hospedeNome < b.hospedeNome ? -1 : 1));
  return lista.map(linhaMovimento);
}

// ---------------------------------------------------------------------------
// Roteador
// ---------------------------------------------------------------------------
class ErroApi extends Error {
  status: number;
  extra: Record<string, unknown>;
  constructor(status: number, mensagem: string, extra: Record<string, unknown> = {}) {
    super(mensagem);
    this.status = status;
    this.extra = extra;
  }
}

function json(dados: unknown, status = 200): Response {
  return new Response(JSON.stringify(dados), {
    status,
    headers: { 'Content-Type': 'application/json' },
  });
}

function normalizarLogin(usuario: string | null | undefined): string {
  const limpo = (usuario ?? '').trim().toLowerCase();
  if (!limpo) return '';
  return limpo.includes('@') ? limpo : limpo + '@imperialpalace.com';
}

async function rotear(
  db: Db,
  url: URL,
  metodo: string,
  headers: Headers,
  corpoTexto: string,
): Promise<Response> {
  const seg = url.pathname.split('/').filter(Boolean);
  let corpo: Record<string, unknown> = {};
  if (corpoTexto) {
    try {
      corpo = JSON.parse(corpoTexto) as Record<string, unknown>;
    } catch {
      throw new ErroApi(400, 'Corpo da requisição inválido.');
    }
  }
  const str = (v: unknown): string => (v == null ? '' : String(v));
  const num = (v: unknown): number => Number(v) || 0;

  const contaDoToken = (): ContaRec | null => {
    const tok = headers.get('X-Auth-Token');
    if (!tok) return null;
    const email = db.sessoes[tok.trim()];
    if (!email) return null;
    return db.contas.find((c) => c.email === email) ?? null;
  };
  const exigirLogin = (): ContaRec => {
    const c = contaDoToken();
    if (!c) throw new ErroApi(401, 'Faça login para continuar.');
    return c;
  };
  const exigirEquipe = (): ContaRec => {
    const c = exigirLogin();
    if (c.tipo === 'GUEST') throw new ErroApi(403, 'Esta área é só para quem trabalha no hotel.');
    return c;
  };
  const exigirLideranca = (): ContaRec => {
    const c = exigirEquipe();
    if (!ehLideranca(c.cargo)) {
      throw new ErroApi(403, 'Só os cargos de liderança têm painel administrativo.');
    }
    return c;
  };
  const buscarReservaOuErro = (id: string): ReservaRec => {
    verificarExpiracoes(db);
    const r = db.reservas.find((x) => x.id === id);
    if (!r) throw new ErroApi(404, `Reserva ${id} não encontrada.`);
    return r;
  };

  // ---- auth ----
  if (seg[0] === 'api' && seg[1] === 'auth' && seg[2] === 'login' && metodo === 'POST') {
    const email = normalizarLogin(str(corpo.usuario));
    const conta = db.contas.find((c) => c.email === email);
    if (!conta || sha256Hex(str(corpo.senha)) !== conta.senhaHash) {
      throw new ErroApi(401, 'Usuário ou senha incorretos.');
    }
    const token = tokenNovo();
    db.sessoes[token] = conta.email;
    return json(sessaoView(conta, token));
  }
  if (seg[0] === 'api' && seg[1] === 'auth' && seg[2] === 'cadastro-cliente' && metodo === 'POST') {
    const nome = str(corpo.nome).trim();
    const email = str(corpo.email).trim().toLowerCase();
    const senha = str(corpo.senha);
    if (!nome) throw new ErroApi(400, 'Informe o seu nome.');
    if (!/[^@\s]+@[^@\s]+\.[^@\s]+/.test(email)) {
      throw new ErroApi(400, 'Informe um e-mail válido, ex.: voce@email.com.');
    }
    if (senha.length < 6) throw new ErroApi(400, 'A senha precisa ter pelo menos 6 caracteres.');
    if (db.contas.some((c) => c.email === email)) {
      throw new ErroApi(409, 'Já existe uma conta com este e-mail. Faça login.');
    }
    const conta: ContaRec = {
      email,
      nome,
      senhaHash: sha256Hex(senha),
      tipo: 'GUEST',
      cargo: 'Cliente',
      setor: 'Hóspede',
      respondeA: '—',
      descricao: 'Conta criada pelo cliente: reserva, paga, vê a chave digital e o extrato.',
      permissoes: ['ver_minha_reserva', 'ver_chave', 'ver_extrato'],
      plano: null,
      pontos: 0,
      pontosVitalicios: 0,
      dataNascimento: corpo.dataNascimento ? str(corpo.dataNascimento) : null,
      preferenciasJson: str(corpo.preferenciasJson),
    };
    db.contas.push(conta);
    const token = tokenNovo();
    db.sessoes[token] = conta.email;
    notificar(
      db,
      email,
      'Bem-vindo ao Imperial Palace',
      'Sua conta foi criada. Você ganhou 10% de desconto na primeira reserva com o plano Essencial.',
      'estadia',
    );
    return json(sessaoView(conta, token), 201);
  }
  if (seg[0] === 'api' && seg[1] === 'auth' && seg[2] === 'logout' && metodo === 'POST') {
    const tok = str(corpo.token) || headers.get('X-Auth-Token') || '';
    if (tok) delete db.sessoes[tok.trim()];
    return json({ status: 'ok' });
  }

  // ---- conta / clube / planos ----
  if (seg[0] === 'api' && seg[1] === 'conta' && seg.length === 2 && metodo === 'GET') {
    return json(contaView(exigirLogin()));
  }
  if (seg[0] === 'api' && seg[1] === 'conta' && seg[2] === 'clube' && metodo === 'GET') {
    return json(clubeView(exigirLogin()));
  }
  if (seg[0] === 'api' && seg[1] === 'conta' && seg[2] === 'plano' && metodo === 'POST') {
    const conta = exigirLogin();
    const plano = planoDe(str(corpo.plano));
    conta.plano = plano;
    if (!plano) {
      return json({
        plano: '',
        desconto: '0',
        mensalidade: 0,
        mensagem: 'Plano cancelado — suas próximas reservas voltam ao valor cheio.',
      });
    }
    return json({
      plano,
      desconto: String(PLANOS[plano].desconto),
      mensalidade: PLANOS[plano].mensalidade,
      mensagem: `Plano ${PLANOS[plano].nome} ativo — ${Math.round(PLANOS[plano].desconto * 100)}% de desconto nas diárias.`,
    });
  }
  if (seg[0] === 'api' && seg[1] === 'conta' && seg[2] === 'preferencias' && metodo === 'POST') {
    const conta = exigirLogin();
    if (corpo.preferenciasJson != null) conta.preferenciasJson = str(corpo.preferenciasJson);
    if (corpo.dataNascimento) conta.dataNascimento = str(corpo.dataNascimento);
    return json({ status: 'ok', mensagem: 'Preferências salvas.' });
  }

  // ---- notificações (sino) ----
  if (seg[0] === 'api' && seg[1] === 'notificacoes' && seg.length === 2 && metodo === 'GET') {
    const email = contaDoToken()?.email ?? null;
    const dest = email ? ['GERAL', email] : ['GERAL'];
    const lista = db.notificacoes
      .filter((n) => dest.includes(n.destinatario))
      .sort((a, b) => (a.criadoEm > b.criadoEm ? -1 : a.criadoEm < b.criadoEm ? 1 : b.id - a.id));
    return json({ notificacoes: lista, naoLidas: lista.filter((n) => !n.lida).length });
  }
  if (seg[0] === 'api' && seg[1] === 'notificacoes' && seg[2] === 'lidas' && metodo === 'POST') {
    const email = contaDoToken()?.email ?? null;
    const dest = email ? ['GERAL', email] : ['GERAL'];
    for (const n of db.notificacoes) {
      if (dest.includes(n.destinatario)) n.lida = true;
    }
    return json({ status: 'ok' });
  }

  // ---- cartões salvos ----
  if (seg[0] === 'api' && seg[1] === 'cartoes' && seg.length === 2 && metodo === 'GET') {
    const conta = exigirLogin();
    const lista = db.cartoes
      .filter((c) => c.contaEmail === conta.email)
      .sort((a, b) => (a.criadoEm > b.criadoEm ? -1 : 1));
    return json(lista);
  }
  if (seg[0] === 'api' && seg[1] === 'cartoes' && seg.length === 2 && metodo === 'POST') {
    const conta = exigirLogin();
    const cartao = salvarCartaoRec(
      db,
      conta.email,
      str(corpo.numeroCartao),
      str(corpo.nomeTitular),
      str(corpo.validade),
    );
    return json(cartao, 201);
  }
  if (seg[0] === 'api' && seg[1] === 'cartoes' && seg.length === 3 && metodo === 'DELETE') {
    const conta = exigirLogin();
    const id = num(seg[2]);
    const cartao = db.cartoes.find((c) => c.id === id);
    if (!cartao) throw new ErroApi(404, 'Cartão não encontrado.');
    if (cartao.contaEmail !== conta.email) {
      throw new ErroApi(403, 'Este cartão não pertence a esta conta.');
    }
    db.cartoes = db.cartoes.filter((c) => c.id !== id);
    return json({ status: 'ok' });
  }

  // ---- quartos / mapa / frigobar / info ----
  if (seg[0] === 'api' && seg[1] === 'quartos' && seg.length === 2 && metodo === 'GET') {
    return json(db.quartos.slice().sort((a, b) => a.numero - b.numero));
  }
  if (seg[0] === 'api' && seg[1] === 'quartos' && seg[2] === 'mapa' && metodo === 'GET') {
    verificarExpiracoes(db);
    const dia = hojeSP();
    const mapa = db.quartos
      .slice()
      .sort((a, b) => a.numero - b.numero)
      .map((q) => {
        const ocupacao = db.reservas.find(
          (r) =>
            r.quartoNumero === q.numero &&
            STATUS_ATIVOS.includes(r.status) &&
            dia >= r.checkin &&
            dia < r.checkout,
        );
        return {
          ...q,
          ocupado: !!ocupacao,
          ocupadoAte: ocupacao ? ocupacao.checkout : '',
          avisoOcupado: ocupacao ? 'Quarto ocupado no momento' : '',
        };
      });
    return json(mapa);
  }
  if (seg[0] === 'api' && seg[1] === 'frigobar' && metodo === 'GET') {
    return json(FRIGOBAR.map(([item, preco]) => ({ item, preco })));
  }
  if (seg[0] === 'api' && seg[1] === 'info' && metodo === 'GET') {
    return json({
      hotel: 'Imperial Palace',
      pagamento: 'DEMO',
      demonstracao: true,
      aviso: 'Pagamento de DEMONSTRAÇÃO — nenhum valor será cobrado e nenhum dado de cartão é guardado.',
      travaMinutos: TRAVA_MINUTOS,
      pixMinutos: PIX_MINUTOS,
      planos: [
        { plano: 'ESSENCIAL', desconto: '10%', mensalidade: 0 },
        { plano: 'PLUS', desconto: '20%', mensalidade: 49 },
        { plano: 'PREMIUM', desconto: '30%', mensalidade: 99 },
      ],
    });
  }

  // ---- reservas: criar / buscar / cancelar / minhas ----
  if (seg[0] === 'api' && seg[1] === 'reservas' && seg.length === 2 && metodo === 'POST') {
    const conta = contaDoToken();
    const quartoNumero = num(corpo.quartoNumero);
    const hospedeNome = str(corpo.hospedeNome).trim();
    const checkin = str(corpo.checkin);
    const checkout = str(corpo.checkout);
    const quarto = db.quartos.find((q) => q.numero === quartoNumero);
    if (!quarto) throw new ErroApi(400, `Quarto ${quartoNumero} não existe.`);
    if (!hospedeNome) throw new ErroApi(400, 'Informe o nome do hóspede.');
    if (!checkin || !checkout || !(checkout > checkin)) {
      throw new ErroApi(400, 'Check-out precisa ser depois do check-in.');
    }
    let plano = planoDe(corpo.plano != null ? str(corpo.plano) : null);
    if (!plano && conta) plano = planoDe(conta.plano);
    const pontosUsados = Math.max(0, Math.floor(num(corpo.pontosUsados)));
    if (pontosUsados > 0) {
      if (!conta) {
        throw new ErroApi(400, 'Para usar pontos do Clube Imperial, faça login na sua conta.');
      }
      if (pontosUsados % 1000 !== 0) {
        throw new ErroApi(400, 'Os pontos são usados em blocos de 1.000 (R$ 50 de desconto cada).');
      }
      if (pontosUsados > conta.pontos) {
        throw new ErroApi(400, `Você tem ${conta.pontos} pontos — não dá para usar ${pontosUsados}.`);
      }
    }
    verificarExpiracoes(db);
    if (quartoOcupado(db, quartoNumero, checkin, checkout, null)) {
      const alt = sugerirAlternativo(db, quarto, checkin, checkout);
      throw new ErroApi(
        409,
        `O quarto ${quartoNumero} já está ocupado nesse período.${alt > 0 ? ` Que tal o quarto ${alt}?` : ''}`,
        { quarto: quartoNumero, quartoSugerido: alt > 0 ? alt : null },
      );
    }
    const r: ReservaRec = {
      id: uid(8),
      contaEmail: conta ? conta.email : null,
      quartoNumero,
      hospedeNome,
      checkin,
      checkout,
      diaria: quarto.diaria,
      status: 'TRAVADA',
      travaExpiraEm: new Date(Date.now() + TRAVA_MINUTOS * 60 * 1000).toISOString(),
      pixExpiraEm: null,
      pixCopiaCola: '',
      chaveDigital: '',
      chaveLiberada: false,
      chaveLiberadaEm: null,
      pagoCom: '',
      motivoBloqueio: '',
      plano,
      descontoPlano: 0,
      descontoPontos: 0,
      pontosUsados,
      valorPago: 0,
      checkinFeito: false,
      checkinFeitoEm: null,
      documento: '',
      documentoTipo: '',
      telefone: '',
      endereco: '',
      acompanhantesJson: '[]',
      pedidosEspeciais: '',
      horaChegadaPrevista: '',
      checkoutFeito: false,
      reciboNumero: '',
      avaliacaoNota: null,
      avaliacaoComentario: '',
      lateCheckout: false,
      pontosCreditadosBase: 0,
      pontosCreditadosConsumo: 0,
      criadoEm: agoraISO(),
      consumos: [],
    };
    r.descontoPlano = plano ? r2(totalDiariasDe(r) * PLANOS[plano].desconto) : 0;
    r.descontoPontos = Math.floor(pontosUsados / 1000) * 50;
    db.reservas.push(r);
    if (conta) {
      notificar(
        db,
        conta.email,
        'Reserva criada',
        `Sua reserva do quarto ${quartoNumero} foi criada. Você tem 15 minutos para pagar e garantir o quarto.`,
        'estadia',
      );
    }
    const view = reservaView(r);
    view.previaPontos = previaPontos(db, r);
    return json(view, 201);
  }
  if (seg[0] === 'api' && seg[1] === 'reservas' && seg.length === 3 && metodo === 'GET') {
    return json(reservaView(buscarReservaOuErro(seg[2])));
  }
  if (seg[0] === 'api' && seg[1] === 'reservas' && seg[3] === 'cancelar' && metodo === 'POST') {
    const r = buscarReservaOuErro(seg[2]);
    if (r.status === 'CONCLUIDA') {
      throw new ErroApi(409, 'Esta estadia já foi concluída — não pode ser cancelada.');
    }
    if (r.status !== 'CANCELADA') {
      // Estorna os pontos creditados no check-in / check-out.
      const creditados = r.pontosCreditadosBase + r.pontosCreditadosConsumo;
      if (creditados > 0 && r.contaEmail) {
        const conta = db.contas.find((c) => c.email === r.contaEmail);
        if (conta) {
          conta.pontos = Math.max(0, conta.pontos - creditados);
          conta.pontosVitalicios = Math.max(0, conta.pontosVitalicios - creditados);
        }
      }
      // Devolve os pontos usados no pagamento (só se o pagamento aconteceu).
      if (r.pontosUsados > 0 && r.valorPago > 0 && r.contaEmail) {
        const conta = db.contas.find((c) => c.email === r.contaEmail);
        if (conta) conta.pontos += r.pontosUsados;
      }
      r.pontosCreditadosBase = 0;
      r.pontosCreditadosConsumo = 0;
      r.status = 'CANCELADA';
      r.motivoBloqueio = 'Reserva cancelada pelo hóspede.';
    }
    return json(reservaView(r));
  }
  if (seg[0] === 'api' && seg[1] === 'minhas-reservas' && metodo === 'GET') {
    const conta = exigirLogin();
    verificarExpiracoes(db);
    const lista = db.reservas
      .filter((r) => r.contaEmail === conta.email)
      .sort((a, b) => (a.criadoEm > b.criadoEm ? -1 : 1));
    return json(lista.map(reservaView));
  }

  // ---- pagamento ----
  if (seg[0] === 'api' && seg[1] === 'reservas' && seg[3] === 'pagamento-cartao' && metodo === 'POST') {
    const r = buscarReservaOuErro(seg[2]);
    if (r.status === 'CANCELADA' || r.status === 'CONCLUIDA') {
      throw new ErroApi(409, `Reserva ${r.status} — não é possível pagar.`);
    }
    const parcelas = Math.max(1, num(corpo.parcelas) || 1);
    const cartaoSalvoId = corpo.cartaoSalvoId != null ? num(corpo.cartaoSalvoId) : null;
    if (cartaoSalvoId != null) {
      const cartao = db.cartoes.find((c) => c.id === cartaoSalvoId);
      if (!cartao) throw new ErroApi(400, 'Cartão salvo não encontrado.');
      if (!r.contaEmail || r.contaEmail !== cartao.contaEmail) {
        throw new ErroApi(409, 'Este cartão não pertence a esta reserva.');
      }
      if (cartao.ultimos4 === '0002') {
        r.status = 'CHECKIN_BLOQUEADO';
        r.motivoBloqueio =
          'Cartão recusado (demonstração). Check-in e chave digital bloqueados até regularizar pelo app ou na recepção.';
        return json(reservaView(r), 402);
      }
      liberarPagamento(db, r, `${cartao.bandeira} •••• ${cartao.ultimos4} em ${parcelas}x`);
      return json(reservaView(r));
    }
    const digitos = str(corpo.numeroCartao).replace(/\D/g, '');
    if (!luhnValido(digitos)) {
      throw new ErroApi(400, 'Número do cartão de teste inválido. Use um cartão de teste válido (ex.: 4111 1111 1111 1111); cartões terminados em 0002 são recusados.');
    }
    const ultimos4 = digitos.slice(-4);
    if (ultimos4 === '0002') {
      // Trava de calote: cartão recusado bloqueia check-in e chave digital.
      r.status = 'CHECKIN_BLOQUEADO';
      r.motivoBloqueio =
        'Cartão recusado (demonstração). Check-in e chave digital bloqueados até regularizar pelo app ou na recepção.';
      return json(reservaView(r), 402);
    }
    if (corpo.salvarCartao === true && r.contaEmail) {
      salvarCartaoRec(db, r.contaEmail, str(corpo.numeroCartao), r.hospedeNome, '');
    }
    liberarPagamento(db, r, `Cartão •••• ${ultimos4} em ${parcelas}x`);
    return json(reservaView(r));
  }
  if (seg[0] === 'api' && seg[1] === 'reservas' && seg[3] === 'pagamento-pix' && metodo === 'POST') {
    const r = buscarReservaOuErro(seg[2]);
    if (r.status === 'CANCELADA' || r.status === 'CONCLUIDA') {
      throw new ErroApi(409, `Reserva ${r.status} — não é possível gerar PIX.`);
    }
    r.status = 'AGUARDANDO_PIX';
    r.pixCopiaCola = gerarBrCode(totalAPagarDe(r), `IP${r.id}`);
    r.pixExpiraEm = new Date(Date.now() + PIX_MINUTOS * 60 * 1000).toISOString();
    r.pagoCom = 'PIX (aguardando pagamento)';
    return json(reservaView(r));
  }
  if (seg[0] === 'api' && seg[1] === 'reservas' && seg[3] === 'simular-pix-pago' && metodo === 'POST') {
    const r = buscarReservaOuErro(seg[2]);
    if (r.status === 'CANCELADA') {
      throw new ErroApi(409, 'PIX expirou (30 min). A reserva foi cancelada — gere uma nova reserva.');
    }
    if (r.status !== 'AGUARDANDO_PIX') {
      throw new ErroApi(409, 'Não há PIX aguardando pagamento para esta reserva.');
    }
    liberarPagamento(db, r, 'PIX (demonstração)');
    return json(reservaView(r));
  }

  // ---- check-in online / chave digital / check-out digital ----
  if (seg[0] === 'api' && seg[1] === 'reservas' && seg[3] === 'checkin-online' && metodo === 'POST') {
    const r = buscarReservaOuErro(seg[2]);
    if (!isPago(r)) throw new ErroApi(409, 'Check-in online só depois do pagamento confirmado.');
    if (r.checkinFeito) throw new ErroApi(409, 'O check-in online desta reserva já foi feito.');
    if (corpo.aceitouTermos !== true) {
      throw new ErroApi(400, 'É preciso aceitar os termos da estadia para fazer o check-in online.');
    }
    const nomeCompleto = str(corpo.nomeCompleto).trim();
    if (!nomeCompleto) throw new ErroApi(400, 'Informe o nome completo.');
    const documento = str(corpo.documento).trim();
    const documentoTipo =
      str(corpo.documentoTipo).toUpperCase() === 'PASSAPORTE' ? 'PASSAPORTE' : 'CPF';
    if (documentoTipo === 'PASSAPORTE') {
      if (!/^[A-Za-z0-9]{6,20}$/.test(documento)) {
        throw new ErroApi(400, 'Passaporte inválido — informe de 6 a 20 caracteres alfanuméricos.');
      }
    } else if (!cpfValido(documento)) {
      throw new ErroApi(400, 'CPF inválido — confira os 11 dígitos (ex.: 529.982.247-25).');
    }
    const dataNascimento = corpo.dataNascimento ? str(corpo.dataNascimento) : null;
    r.hospedeNome = nomeCompleto;
    r.documento = documento.replace(/\s+/g, '');
    r.documentoTipo = documentoTipo;
    r.telefone = str(corpo.telefone);
    r.endereco = str(corpo.endereco);
    r.acompanhantesJson = JSON.stringify(Array.isArray(corpo.acompanhantes) ? corpo.acompanhantes : []);
    r.horaChegadaPrevista = str(corpo.horaChegadaPrevista);
    r.pedidosEspeciais = str(corpo.pedidosEspeciais);
    r.checkinFeito = true;
    r.checkinFeitoEm = agoraISO();
    let pontosGanhos = 0;
    if (r.contaEmail) {
      const conta = db.contas.find((c) => c.email === r.contaEmail);
      if (conta) {
        if (dataNascimento && !conta.dataNascimento) conta.dataNascimento = dataNascimento;
        const mult = multiplicadorEfetivo(conta.pontosVitalicios, conta.dataNascimento, hojeSP());
        pontosGanhos = pontosPorValor(r.valorPago, mult);
        conta.pontos += pontosGanhos;
        conta.pontosVitalicios += pontosGanhos;
        r.pontosCreditadosBase = pontosGanhos;
      }
    }
    alertar(
      db,
      'recepcao',
      `Check-in online feito — quarto ${r.quartoNumero} (${r.hospedeNome}), chegada ${r.checkin} às ${r.horaChegadaPrevista || '11h'}.`,
    );
    notificar(
      db,
      'gerente.recepcao@imperialpalace.com',
      'Check-in online feito',
      `O hóspede ${r.hospedeNome} fez o check-in online do quarto ${r.quartoNumero}.`,
      'checkin',
    );
    if (r.contaEmail) {
      notificar(
        db,
        r.contaEmail,
        'Check-in online feito',
        pontosGanhos > 0
          ? `Check-in feito! Você ganhou ${pontosGanhos} pontos do Clube Imperial.`
          : 'Check-in feito! A chave digital será liberada às 11h do dia da chegada.',
        'estadia',
      );
    }
    const view = reservaView(r);
    view.pontosGanhos = pontosGanhos;
    view.mensagem =
      pontosGanhos > 0
        ? `Check-in feito! Você ganhou ${pontosGanhos} pontos do Clube Imperial.`
        : 'Check-in feito! A chave digital será liberada às 11h do dia da chegada.';
    return json(view);
  }
  if (seg[0] === 'api' && seg[1] === 'reservas' && seg[3] === 'liberar-chave' && metodo === 'POST') {
    const r = buscarReservaOuErro(seg[2]);
    if (!isPago(r)) {
      throw new ErroApi(409, 'A chave digital só é liberada após a confirmação do pagamento.');
    }
    if (!r.checkinFeito) {
      throw new ErroApi(409, 'Faça o check-in online primeiro — a chave só é liberada para quem fez o check-in.');
    }
    const hoje = hojeSP();
    if (hoje < r.checkin) {
      throw new ErroApi(409, `A chave só abre no dia da chegada (${r.checkin}), às 11h.`);
    }
    if (hoje === r.checkin && dataHoraSP().hora < 11) {
      throw new ErroApi(409, `A chave será liberada às 11h de hoje (${r.checkin}).`);
    }
    r.chaveLiberada = true;
    r.chaveLiberadaEm = agoraISO();
    if (r.contaEmail) {
      notificar(
        db,
        r.contaEmail,
        'Chave digital liberada',
        `Sua chave digital do quarto ${r.quartoNumero} está liberada: ${r.chaveDigital}`,
        'chave',
      );
    }
    return json(reservaView(r));
  }
  if (seg[0] === 'api' && seg[1] === 'reservas' && seg[3] === 'checkin' && metodo === 'POST') {
    const r = buscarReservaOuErro(seg[2]);
    if (!isPago(r)) {
      throw new ErroApi(
        409,
        'Check-in bloqueado: ' +
          (r.motivoBloqueio ||
            'pagamento ainda não confirmado. Regularize pelo app ou na recepção.'),
      );
    }
    return json(reservaView(r));
  }
  if (seg[0] === 'api' && seg[1] === 'reservas' && seg[3] === 'checkout-digital' && metodo === 'POST') {
    const r = buscarReservaOuErro(seg[2]);
    if (!isPago(r)) {
      throw new ErroApi(409, 'Check-out só pode ser feito após o pagamento da reserva.');
    }
    if (r.checkoutFeito) throw new ErroApi(409, 'O check-out desta reserva já foi feito.');
    const meio = str(corpo.meioPagamento || 'CARTAO').toUpperCase();
    const saldo = saldoDe(r);
    const valorPagoAntes = r.valorPago;
    if (saldo > 0) {
      if (meio === 'PIX') {
        r.pixCopiaCola = gerarBrCode(saldo, `IP${r.id}`);
        r.pagoCom = `${r.pagoCom ? r.pagoCom + ' + ' : ''}PIX (demonstração)`;
      } else {
        let ultimos: string;
        const cartaoSalvoId = corpo.cartaoSalvoId != null ? num(corpo.cartaoSalvoId) : null;
        if (cartaoSalvoId != null) {
          const cartao = db.cartoes.find((c) => c.id === cartaoSalvoId);
          if (!cartao) throw new ErroApi(400, 'Cartão salvo não encontrado.');
          ultimos = cartao.ultimos4;
        } else {
          const digitos = str(corpo.numeroCartao).replace(/\D/g, '');
          if (!luhnValido(digitos)) {
            throw new ErroApi(400, 'Número do cartão de teste inválido. Use um cartão de teste válido (ex.: 4111 1111 1111 1111); cartões terminados em 0002 são recusados.');
          }
          ultimos = digitos.slice(-4);
        }
        if (ultimos === '0002') {
          throw new ErroApi(409, 'Pagamento do saldo recusado: Cartão recusado (demonstração).');
        }
        r.pagoCom = `${r.pagoCom ? r.pagoCom + ' + ' : ''}Cartão •••• ${ultimos}`;
      }
      r.valorPago = r2(r.valorPago + saldo);
    }
    // Complemento de pontos: só o que ainda não foi creditado (consumo +
    // extensão). A base já creditada no check-in não conta duas vezes.
    let pontosComplemento = 0;
    if (r.contaEmail) {
      const conta = db.contas.find((c) => c.email === r.contaEmail);
      if (conta) {
        const mult = multiplicadorEfetivo(conta.pontosVitalicios, conta.dataNascimento, hojeSP());
        const restante = Math.max(0, r2(totalGeralDe(r) - valorPagoAntes));
        pontosComplemento = pontosPorValor(restante, mult);
        if (pontosComplemento > 0) {
          conta.pontos += pontosComplemento;
          conta.pontosVitalicios += pontosComplemento;
          r.pontosCreditadosConsumo = pontosComplemento;
        }
      }
    }
    const concluidas = db.reservas.filter((x) => x.status === 'CONCLUIDA').length;
    r.reciboNumero = `REC-${concluidas + 1}-${new Date().getFullYear()}`;
    r.lateCheckout = corpo.lateCheckout === true;
    r.avaliacaoNota = corpo.avaliacaoNota != null ? num(corpo.avaliacaoNota) : null;
    r.avaliacaoComentario = str(corpo.avaliacaoComentario);
    r.checkoutFeito = true;
    r.chaveLiberada = false;
    r.status = 'CONCLUIDA';
    alertar(db, 'camareira', `O quarto ${r.quartoNumero} foi pago e está vazio, pode ir limpar!`);
    alertar(db, 'mensageiro', `Check-out do quarto ${r.quartoNumero} — recolher as malas se o hóspede pedir.`);
    alertar(
      db,
      'recepcao',
      `Check-out digital concluído — quarto ${r.quartoNumero} (${r.hospedeNome}). Recibo ${r.reciboNumero}.`,
    );
    if (r.contaEmail) {
      notificar(
        db,
        r.contaEmail,
        'Check-out concluído',
        `Obrigado pela estadia! Recibo ${r.reciboNumero}` +
          (pontosComplemento > 0 ? ` Você ganhou mais ${pontosComplemento} pontos do Clube Imperial.` : ''),
        'checkout',
      );
    }
    const view = reservaView(r);
    view.recibo = r.reciboNumero;
    view.saldoPago = saldo;
    view.pontosComplemento = pontosComplemento;
    return json(view);
  }
  if (seg[0] === 'api' && seg[1] === 'reservas' && seg[3] === 'checkout' && metodo === 'POST') {
    const r = buscarReservaOuErro(seg[2]);
    if (!isPago(r)) {
      throw new ErroApi(409, 'Check-out só pode ser pago após o pagamento da reserva.');
    }
    r.status = 'CONCLUIDA';
    r.checkoutFeito = true;
    alertar(db, 'camareira', `O quarto ${r.quartoNumero} foi pago e está vazio, pode ir limpar!`);
    return json(reservaView(r));
  }

  // ---- extrato / pedidos / ficar mais dias ----
  if (
    seg[0] === 'api' &&
    ((seg[1] === 'reservas' && seg[3] === 'extrato') ||
      (seg[1] === 'hospede' && seg[3] === 'extrato')) &&
    metodo === 'GET'
  ) {
    return json(extratoView(buscarReservaOuErro(seg[2])));
  }
  if (seg[0] === 'api' && seg[1] === 'reservas' && seg[3] === 'pedido' && metodo === 'POST') {
    const r = buscarReservaOuErro(seg[2]);
    if (!isPago(r)) {
      throw new ErroApi(409, 'Faça o pagamento da reserva antes de pedir no quarto.');
    }
    const item = str(corpo.item);
    const achado = FRIGOBAR.find(([nome]) => nome === item);
    if (!achado) {
      throw new ErroApi(
        400,
        `Item indisponível: ${item}. Itens: ${FRIGOBAR.map(([n]) => n).join(', ')}`,
      );
    }
    const quantidade = num(corpo.quantidade);
    if (quantidade < 1 || quantidade > 20) throw new ErroApi(400, 'Quantidade de 1 a 20.');
    r.consumos.push({
      descricao: item,
      precoUnitario: achado[1],
      quantidade,
      valor: r2(achado[1] * quantidade),
      quando: agoraISO(),
    });
    return json(reservaView(r));
  }
  if (seg[0] === 'api' && seg[1] === 'hospede' && seg[3] === 'consumo' && metodo === 'POST') {
    const r = buscarReservaOuErro(seg[2]);
    const descricao = str(corpo.descricao).trim();
    const valor = num(corpo.valor);
    if (!descricao || !(valor > 0)) {
      throw new ErroApi(400, 'Informe descrição e valor maior que zero.');
    }
    r.consumos.push({
      descricao,
      precoUnitario: r2(valor),
      quantidade: 1,
      valor: r2(valor),
      quando: agoraISO(),
    });
    return json(reservaView(r));
  }
  if (seg[0] === 'api' && seg[1] === 'hospede' && seg[3] === 'ficar-mais-dias' && metodo === 'POST') {
    const r = buscarReservaOuErro(seg[2]);
    if (!isPago(r)) {
      throw new ErroApi(409, 'Só é possível ficar mais dias após o pagamento da reserva.');
    }
    const dias = num(corpo.dias);
    if (dias < 1) throw new ErroApi(400, 'Informe pelo menos 1 dia a mais.');
    const novoCheckout = somarDias(r.checkout, dias);
    const aceitar = corpo.aceitarTrocaPara != null ? num(corpo.aceitarTrocaPara) : null;
    const quartoAlvo = aceitar ?? r.quartoNumero;
    if (aceitar != null && !db.quartos.some((q) => q.numero === aceitar)) {
      throw new ErroApi(400, `Quarto ${aceitar} não existe.`);
    }
    if (quartoOcupado(db, quartoAlvo, r.checkout, novoCheckout, r.id)) {
      if (aceitar == null) {
        const sugerido = quartoOcupado(db, 405, r.checkout, novoCheckout, r.id) ? null : 405;
        return json({
          conflito: true,
          mensagem: sugerido
            ? `O ${r.quartoNumero} está ocupado amanhã. Quer mudar para o ${sugerido}?`
            : `O ${r.quartoNumero} está ocupado amanhã e o 405 também. Fale com a recepção.`,
          quartoSugerido: sugerido,
          reserva: reservaView(r),
        });
      }
      throw new ErroApi(409, `O quarto ${aceitar} também está ocupado nesse período.`);
    }
    if (aceitar != null && aceitar !== r.quartoNumero) {
      const antigo = r.quartoNumero;
      r.quartoNumero = aceitar;
      r.checkout = novoCheckout;
      alertar(
        db,
        'mensageiro',
        `Vá ao quarto ${antigo} às 11h ajudar o cliente a levar as malas para o quarto ${aceitar}.`,
      );
    } else {
      r.checkout = novoCheckout;
    }
    const plano = planoDe(r.plano);
    r.descontoPlano = plano ? r2(totalDiariasDe(r) * PLANOS[plano].desconto) : 0;
    return json({
      conflito: false,
      mensagem: `Estadia estendida até ${novoCheckout}. A diferença entra no extrato e é paga no check-out.`,
      quartoSugerido: null,
      reserva: reservaView(r),
    });
  }

  // ---- equipe ----
  if (seg[0] === 'api' && seg[1] === 'equipe' && seg[2] === 'painel' && metodo === 'GET') {
    const perfil = url.searchParams.get('perfil') ?? 'recepcao';
    const camareira = perfil.toLowerCase() === 'camareira';
    const mensageiro = perfil.toLowerCase() === 'mensageiro';
    verificarExpiracoes(db);
    const linhas = db.reservas
      .slice()
      .sort((a, b) => (a.criadoEm < b.criadoEm ? -1 : 1))
      .map((r) => {
        const linha: Record<string, unknown> = {
          reservaId: r.id,
          hospede: r.hospedeNome,
          quarto: r.quartoNumero,
          checkin: r.checkin,
          checkout: r.checkout,
          status: r.status,
          pago: isPago(r),
        };
        // Camareira: sem acesso a valores financeiros (regra do quadro).
        if (!camareira) {
          linha.total = totalGeralDe(r);
          linha.pagoCom = r.pagoCom;
        }
        return linha;
      });
    const alertas = db.alertas
      .filter((a) =>
        camareira ? a.para === 'camareira' : mensageiro ? a.para === 'mensageiro' : true,
      )
      .map((a) => ({ para: a.para, mensagem: a.mensagem }));
    return json({
      perfil,
      reservas: linhas,
      alertas,
      legenda: 'Verde = pago | Vermelho = devendo / bloqueado',
    });
  }
  if (seg[0] === 'api' && seg[1] === 'equipe' && seg[2] === 'alertas' && metodo === 'GET') {
    const lista = db.alertas
      .slice()
      .sort((a, b) => (a.quando > b.quando ? -1 : 1))
      .map((a) => ({ para: a.para, mensagem: a.mensagem, quando: a.quando }));
    return json(lista);
  }
  if (seg[0] === 'api' && seg[1] === 'equipe' && seg[2] === 'chegadas-hoje' && metodo === 'GET') {
    exigirEquipe();
    return json(movimentoHoje(db, 'chegadas'));
  }
  if (seg[0] === 'api' && seg[1] === 'equipe' && seg[2] === 'saidas-hoje' && metodo === 'GET') {
    exigirEquipe();
    return json(movimentoHoje(db, 'saidas'));
  }

  // ---- painel do usuário logado ----
  if (seg[0] === 'api' && seg[1] === 'meu-painel' && metodo === 'GET') {
    return json(montarPainel(db, exigirLogin()));
  }

  // ---- painel administrativo (só liderança) ----
  if (seg[0] === 'api' && seg[1] === 'admin' && seg[2] === 'painel' && metodo === 'GET') {
    const conta = exigirLideranca();
    try {
      return json(JSON.parse(db.paineis[conta.cargo] ?? JSON.stringify(painelPadrao(conta.cargo))) as Record<string, unknown>);
    } catch {
      return json(painelPadrao(conta.cargo));
    }
  }
  if (seg[0] === 'api' && seg[1] === 'admin' && seg[2] === 'painel' && metodo === 'PUT') {
    const conta = exigirLideranca();
    if (typeof corpo.conteudoJson !== 'string') {
      throw new ErroApi(400, 'Informe o conteúdo do painel (conteudoJson).');
    }
    try {
      JSON.parse(corpo.conteudoJson);
    } catch {
      throw new ErroApi(400, 'O conteúdo do painel não é um JSON válido.');
    }
    db.paineis[conta.cargo] = corpo.conteudoJson;
    return json({ status: 'ok', mensagem: 'Painel salvo no banco.' });
  }
  if (seg[0] === 'api' && seg[1] === 'admin' && seg[2] === 'usuarios' && metodo === 'GET') {
    exigirLideranca();
    return json(
      db.contas.map((c) => ({
        usuario: c.email,
        nome: c.nome,
        cargo: c.cargo,
        setor: c.setor,
        tipo: c.tipo === 'GUEST' ? 'Hóspede' : 'Equipe',
        plano: c.plano,
        pontos: c.pontos,
        dataNascimento: c.dataNascimento ?? '',
      })),
    );
  }
  if (seg[0] === 'api' && seg[1] === 'admin' && seg[2] === 'quartos' && seg.length === 3 && metodo === 'POST') {
    const conta = exigirEquipe();
    if (!podeGerenciarQuartos(conta.cargo)) {
      throw new ErroApi(403, 'Só Proprietário, Gerente Geral, Gerente de Operações e Gerente de Recepção podem adicionar quartos.');
    }
    const numero = num(corpo.numero);
    if (!numero) throw new ErroApi(400, 'Informe o número do quarto.');
    if (db.quartos.some((q) => q.numero === numero)) {
      throw new ErroApi(409, `O quarto ${numero} já existe.`);
    }
    const quarto: QuartoRec = {
      numero,
      tipo: str(corpo.tipo) || 'Deluxe',
      nome: str(corpo.nome) || 'Deluxe Room',
      descricao: str(corpo.descricao),
      vista: str(corpo.vista) || 'Jardim',
      capacidade: num(corpo.capacidade) || 2,
      metragemM2: num(corpo.metragemM2) || 32,
      diaria: num(corpo.diaria) || 500,
      foto: str(corpo.foto),
    };
    db.quartos.push(quarto);
    return json(quarto, 201);
  }
  if (seg[0] === 'api' && seg[1] === 'admin' && seg[2] === 'quartos' && seg.length === 4 && metodo === 'PUT') {
    const conta = exigirEquipe();
    if (!podeGerenciarQuartos(conta.cargo)) {
      throw new ErroApi(403, 'Só Proprietário, Gerente Geral, Gerente de Operações e Gerente de Recepção podem editar quartos.');
    }
    const numero = num(seg[3]);
    const quarto = db.quartos.find((q) => q.numero === numero);
    if (!quarto) throw new ErroApi(404, `Quarto ${numero} não existe.`);
    if (corpo.tipo != null) quarto.tipo = str(corpo.tipo);
    if (corpo.nome != null) quarto.nome = str(corpo.nome);
    if (corpo.descricao != null) quarto.descricao = str(corpo.descricao);
    if (corpo.vista != null) quarto.vista = str(corpo.vista);
    if (corpo.capacidade != null) quarto.capacidade = num(corpo.capacidade);
    if (corpo.metragemM2 != null) quarto.metragemM2 = num(corpo.metragemM2);
    if (corpo.diaria != null) quarto.diaria = num(corpo.diaria);
    if (corpo.foto != null) quarto.foto = str(corpo.foto);
    return json(quarto);
  }
  if (seg[0] === 'api' && seg[1] === 'admin' && seg[2] === 'quartos' && seg.length === 4 && metodo === 'DELETE') {
    const conta = exigirEquipe();
    if (!podeGerenciarQuartos(conta.cargo)) {
      throw new ErroApi(403, 'Só Proprietário, Gerente Geral, Gerente de Operações e Gerente de Recepção podem remover quartos.');
    }
    const numero = num(seg[3]);
    if (quartoOcupadoHoje(db, numero)) {
      throw new ErroApi(409, `O quarto ${numero} está ocupado — não pode ser removido agora.`);
    }
    db.quartos = db.quartos.filter((q) => q.numero !== numero);
    return json({ status: 'ok' });
  }

  // ---- webhook Mercado Pago (modo real; aqui só confirma a reserva) ----
  if (seg[0] === 'api' && seg[1] === 'webhooks' && seg[2] === 'mercadopago' && metodo === 'POST') {
    const ref = str(corpo.external_reference);
    if (ref) {
      const r = db.reservas.find((x) => x.id === ref);
      if (r && (r.status === 'AGUARDANDO_PIX' || r.status === 'TRAVADA')) {
        liberarPagamento(db, r, 'Mercado Pago (webhook)');
      }
    }
    return json({ status: 'ok' });
  }

  throw new ErroApi(404, `Rota não encontrada: ${metodo} ${url.pathname}`);
}

// ---------------------------------------------------------------------------
// Instalação do interceptor (uma única vez)
// ---------------------------------------------------------------------------
const INSTALADO = '__imperialMockApiInstalado';

export function instalarMockApi(): void {
  const g = globalThis as unknown as Record<string, unknown>;
  if (g[INSTALADO] || typeof globalThis.fetch !== 'function') return;
  g[INSTALADO] = true;
  const fetchOriginal = globalThis.fetch.bind(globalThis);
  globalThis.fetch = async (input: RequestInfo | URL, init?: RequestInit): Promise<Response> => {
    const urlStr =
      typeof input === 'string' ? input : input instanceof URL ? input.href : input.url;
    let url: URL;
    try {
      url = new URL(
        urlStr,
        typeof window !== 'undefined' ? window.location.href : 'http://localhost/',
      );
    } catch {
      return fetchOriginal(input, init);
    }
    if (!url.pathname.startsWith('/api/')) {
      return fetchOriginal(input, init);
    }
    const req =
      input instanceof Request ? input : new Request(url.href, init);
    const metodo = (req.method || 'GET').toUpperCase();
    let corpoTexto = '';
    try {
      corpoTexto = await req.text();
    } catch {
      corpoTexto = '';
    }
    const db = carregarDb();
    try {
      const resposta = await rotear(db, url, metodo, req.headers, corpoTexto);
      salvarDb(db);
      return resposta;
    } catch (e) {
      salvarDb(db);
      if (e instanceof ErroApi) {
        return json({ erro: e.message, ...e.extra }, e.status);
      }
      return json({ erro: e instanceof Error ? e.message : 'Erro interno.' }, 400);
    }
  };
}

instalarMockApi();
