// Assistente Imperial — IA do hotel no canto inferior direito.
// Responde com dados reais do site (api.ts / data.ts), em 5 idiomas.
import { useEffect, useRef, useState } from 'react';
import {
  BRL, buscarReserva, chegadasHoje, consultarDisponibilidade, cpfValido, criarReserva, ehHospede, getClube, getExtrato, getInfo,
  listarFrigobar, mapaQuartos, minhasReservas, saidasHoje,
  type QuartoMapa, type Reserva, type Sessao,
} from './api';
import { FRIGOBAR_FALLBACK, GALERIA, PLANOS } from './data';
import { t, type Lang } from './i18n';

type AcaoTipo = 'mapa' | 'estadia' | 'planos' | 'admin' | 'galeria' | 'pagamento';

interface Msg {
  id: number;
  autor: 'ia' | 'eu';
  texto: string;
  acao?: AcaoTipo;
  /** Respostas rápidas (botões) abaixo da mensagem da assistente. */
  opcoes?: string[];
}

interface AssistenteProps {
  lang: Lang;
  sessao: Sessao | null;
  onAbrirEstadia: () => void;
  onAbrirMapa: () => void;
  onAbrirAdmin: () => void;
  onAbrirGaleria: () => void;
  onAbrirPlanos: () => void;
  /** Abre o pagamento de uma reserva já travada pela conversa. */
  onAbrirPagamento: (reserva: Reserva, aba: 'resumo' | 'cartao' | 'pix') => void;
  /** Reserva paga pelo modal (quando a reserva veio da conversa). */
  reservaPaga: Reserva | null;
  onReservaPagaLida: () => void;
}

const FOTO = `${import.meta.env.BASE_URL}assistente.png`;
const FOTO_CORPO_INTEIRO = `${import.meta.env.BASE_URL}assistente-corpo-inteiro.png`;

const SUGESTOES: { chave: string; icone: string }[] = [
  { chave: 'iaSug1', icone: 'cama' },
  { chave: 'iaSug2', icone: 'cartao' },
  { chave: 'iaSug3', icone: 'coroa' },
  { chave: 'iaSug4', icone: 'plano' },
  { chave: 'iaSug5', icone: 'chave' },
  { chave: 'iaSug6', icone: 'galeria' },
];

// Ícones dourados (traço) do menu da assistente — sem emoji.
function IconeDourado({ nome }: { nome: string }) {
  const comum = {
    width: 18, height: 18, viewBox: '0 0 24 24', fill: 'none',
    stroke: '#c07f1d', strokeWidth: 1.8, strokeLinecap: 'round' as const, strokeLinejoin: 'round' as const,
  };
  switch (nome) {
    case 'cama': return (<svg {...comum}><path d="M3 18v-6a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2v6" /><path d="M3 18h18" /><path d="M3 14h18" /><path d="M6 10V6h12v4" /></svg>);
    case 'cartao': return (<svg {...comum}><rect x="2" y="5" width="20" height="14" rx="2" /><path d="M2 10h20" /><path d="M6 15h4" /></svg>);
    case 'coroa': return (<svg {...comum}><path d="M3 8l4 4 5-6 5 6 4-4-1.5 10h-15L3 8z" /></svg>);
    case 'plano': return (<svg {...comum}><rect x="3" y="6" width="18" height="13" rx="2" /><path d="M8 12l3 3 5-6" /></svg>);
    case 'chave': return (<svg {...comum}><circle cx="8" cy="14" r="4" /><path d="M11 11l9-9" /><path d="M17 4l3 3" /></svg>);
    default: return (<svg {...comum}><rect x="3" y="4" width="18" height="16" rx="2" /><circle cx="9" cy="10" r="2" /><path d="M3 17l5-4 4 3 4-3 5 4" /></svg>);
  }
}

function norm(s: string): string {
  return s.toLowerCase().normalize('NFD').replace(/[\u0300-\u036f]/g, '');
}

/** O hóspede está pedindo para a assistente FAZER a hospedagem/reserva
 *  (não só perguntar sobre ela): "reserva o 402 pra mim", "quero que você
 *  faça a hospedagem do quarto 402", "book room 402", "ich möchte das
 *  Zimmer 402 buchen". "Minha reserva" / "my booking" NÃO entram aqui —
 *  isso é ver a estadia (intenção 'estadia'). */
function ehPedidoReserva(texto: string): boolean {
  const n = ` ${norm(texto).replace(/[^a-z0-9 ]/g, ' ').replace(/\s+/g, ' ')} `;
  const tem = (...ps: string[]) => ps.some((p) => n.includes(p));
  const quarto = /\b\d{3}\b/.test(n);
  if (tem(' reservar ', ' reserve ', ' book ', ' buchen ', ' reserver ')) return true;
  if (tem(' hospedagem ', ' hospedar ', ' hospedaje ', ' hebergement ', ' unterkunft ')) return true;
  if (tem(' reserva ') && (quarto || tem(' pra mim ', ' para mim ', ' for me ', ' pour moi ', ' fur mich '))) return true;
  if (quarto && tem(' quero ', ' want ', ' quiero ', ' veux ', ' mochte ', ' gostaria ', ' preciso ', ' need ', ' necesito ', ' ich will ')) return true;
  return false;
}

// ---------- Leitura de datas, quarto e pessoas (5 idiomas) ----------
const MESES: Record<string, number> = {
  janeiro: 1, jan: 1, january: 1, enero: 1, janvier: 1, januar: 1,
  fevereiro: 2, fev: 2, feb: 2, february: 2, febrero: 2, fevrier: 2, februar: 2,
  marco: 3, mar: 3, march: 3, marzo: 3, mars: 3, marz: 3,
  abril: 4, abr: 4, apr: 4, april: 4, avril: 4,
  maio: 5, mai: 5, may: 5, mayo: 5,
  junho: 6, jun: 6, june: 6, junio: 6, juin: 6, juni: 6,
  julho: 7, jul: 7, july: 7, julio: 7, juillet: 7, juli: 7,
  agosto: 8, ago: 8, aug: 8, august: 8, aout: 8,
  setembro: 9, set: 9, sep: 9, september: 9, septiembre: 9, septembre: 9,
  outubro: 10, out: 10, oct: 10, october: 10, octubre: 10, octobre: 10, oktober: 10,
  novembro: 11, nov: 11, november: 11, noviembre: 11, novembre: 11,
  dezembro: 12, dez: 12, dec: 12, december: 12, diciembre: 12, decembre: 12, dezember: 12,
};

function isoDe(y: number, m: number, d: number): string | null {
  const dt = new Date(y, m - 1, d);
  if (dt.getFullYear() !== y || dt.getMonth() !== m - 1 || dt.getDate() !== d) return null;
  return `${y}-${String(m).padStart(2, '0')}-${String(d).padStart(2, '0')}`;
}

function hojeISO(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

function somarDias(iso: string, dias: number): string {
  const [y, m, d] = iso.split('-').map(Number);
  const dt = new Date(y, m - 1, d + dias);
  return `${dt.getFullYear()}-${String(dt.getMonth() + 1).padStart(2, '0')}-${String(dt.getDate()).padStart(2, '0')}`;
}

function noitesEntreIa(ci: string, co: string): number {
  return Math.max(1, Math.round((new Date(`${co}T12:00:00`).getTime() - new Date(`${ci}T12:00:00`).getTime()) / 86400000));
}

function fmtData(iso: string): string {
  const [y, m, d] = iso.split('-');
  return `${d}/${m}/${y}`;
}

/** Extrai check-in e check-out de uma frase: ISO (2026-12-03), 03/12,
 *  03.12. (DE), "3 de dezembro", "December 3", "hoje/amanhã" e
 *  equivalentes em EN/ES/FR/DE. Devolve as datas em ordem de aparição. */
function extrairDatas(texto: string): { checkin?: string; checkout?: string } {
  const s = ` ${norm(texto).replace(/[^a-z0-9/\-. ]/g, ' ').replace(/\s+/g, ' ')} `;
  const achadas: { idx: number; iso: string }[] = [];
  const ano = new Date().getFullYear();
  const nomes = Object.keys(MESES).sort((a, b) => b.length - a.length).join('|');
  const porOrdem = (re: RegExp, fn: (m: RegExpExecArray) => string | null) => {
    let m: RegExpExecArray | null;
    re.lastIndex = 0;
    while ((m = re.exec(s)) !== null) {
      const iso = fn(m);
      if (iso) achadas.push({ idx: m.index, iso });
      if (m[0].length === 0) re.lastIndex++;
    }
  };
  porOrdem(/(\d{4})-(\d{2})-(\d{2})/g, (m) => isoDe(+m[1], +m[2], +m[3]));
  porOrdem(/(\d{1,2})\/(\d{1,2})(?:\/(\d{2,4}))?/g, (m) => {
    const y = m[3] ? (+m[3] < 100 ? 2000 + +m[3] : +m[3]) : ano;
    return isoDe(y, +m[2], +m[1]);
  });
  porOrdem(/(\d{1,2})\.(\d{1,2})\.(?:(\d{2,4}))?/g, (m) => {
    const y = m[3] ? (+m[3] < 100 ? 2000 + +m[3] : +m[3]) : ano;
    return isoDe(y, +m[2], +m[1]);
  });
  // "de 3 a 5 de dezembro" / "from Dec 3 to Dec 5" / "du 3 au 5 décembre".
  porOrdem(new RegExp(`(\\d{1,2})\\.?\\s+(?:a|au|to|bis|al|ate)\\s+(\\d{1,2})\\.?\\s*(?:de\\s+)?(${nomes})(?:\\s*(?:de\\s+)?(\\d{4}))?`, 'g'), (m) => {
    const mes = MESES[m[3]];
    return mes ? isoDe(m[4] ? +m[4] : ano, mes, +m[1]) : null;
  });
  porOrdem(new RegExp(`(\\d{1,2})\\.?\\s*(?:de\\s+)?(${nomes})(?:\\s*(?:de\\s+)?(\\d{4}))?`, 'g'), (m) => {
    const mes = MESES[m[2]];
    return mes ? isoDe(m[3] ? +m[3] : ano, mes, +m[1]) : null;
  });
  porOrdem(new RegExp(`(${nomes})\\s+(\\d{1,2})(?:\\s*(?:de\\s+)?(\\d{4}))?`, 'g'), (m) => {
    const mes = MESES[m[1]];
    return mes ? isoDe(m[3] ? +m[3] : ano, mes, +m[2]) : null;
  });
  const relativos: Record<string, number> = {
    hoje: 0, today: 0, hoy: 0, 'aujourd hui': 0, heute: 0,
    amanha: 1, tomorrow: 1, manana: 1, demain: 1, morgen: 1,
  };
  for (const [palavra, dias] of Object.entries(relativos)) {
    const idx = s.indexOf(` ${palavra} `);
    if (idx >= 0) achadas.push({ idx, iso: somarDias(hojeISO(), dias) });
  }
  achadas.sort((a, b) => a.idx - b.idx);
  const unicas = [...new Map(achadas.map((a) => [a.iso, a])).values()];
  if (unicas.length === 0) return {};
  if (unicas.length === 1) return { checkin: unicas[0].iso };
  return { checkin: unicas[0].iso, checkout: unicas[1].iso };
}

function extrairQuarto(texto: string): number | null {
  const m = norm(texto).match(/\b(\d{3})\b/);
  return m ? +m[1] : null;
}

const NUMERO_PALAVRA: Record<string, number> = {
  um: 1, uma: 1, one: 1, uno: 1, un: 1, eins: 1,
  dois: 2, duas: 2, two: 2, dos: 2, deux: 2, zwei: 2,
  tres: 3, three: 3, trois: 3, drei: 3,
  quatro: 4, four: 4, cuatro: 4, quatre: 4, vier: 4,
  cinco: 5, five: 5, cinq: 5, funf: 5,
  seis: 6, six: 6, sechs: 6,
};

/** Quantidade de pessoas: "2 pessoas", "somos 3", "dois" (no passo certo). */
function extrairPessoas(texto: string, soNumero = false): number | null {
  const n = ` ${norm(texto).replace(/[^a-z0-9 ]/g, ' ').replace(/\s+/g, ' ')} `;
  const m = n.match(/(\d{1,2})\s*(?:pessoas?|people|personas?|personnes?|personen|hospedes?|gaste|gast)\b/);
  if (m) return +m[1];
  const comPalavraPessoa = /(?:pessoas?|people|personas?|personnes?|personen|hospedes?|gaste|gast)/.test(n);
  for (const [palavra, valor] of Object.entries(NUMERO_PALAVRA)) {
    if (n.includes(` ${palavra} `) && (comPalavraPessoa || soNumero)) return valor;
  }
  if (soNumero) {
    const d = n.match(/\b(\d{1,2})\b/);
    if (d) return +d[1];
  }
  return null;
}

function ehSim(texto: string): boolean {
  const n = norm(texto).replace(/[^a-z0-9 ]/g, ' ').replace(/\s+/g, ' ').trim();
  return ['sim', 'yes', 'si', 'oui', 'ja', 'claro', 'pode', 'ok', 'certo', 'perfeito', 'isso', 'confirmo', 'confirmar', 'fechado', 'beleza', 'quero'].some((p) => n === p || n.startsWith(`${p} `));
}

function ehNao(texto: string): boolean {
  const n = norm(texto).replace(/[^a-z0-9 ]/g, ' ').replace(/\s+/g, ' ').trim();
  return ['nao', 'no', 'non', 'nein'].some((p) => n === p || n.startsWith(`${p} `));
}

function metodoPagamento(texto: string): 'cartao' | 'pix' | null {
  const n = ` ${norm(texto).replace(/[^a-z0-9 ]/g, ' ').replace(/\s+/g, ' ')} `;
  if (n.includes(' pix ')) return 'pix';
  if (/\b(cartao|card|tarjeta|carte|karte|kreditkarte)\b/.test(n)) return 'cartao';
  return null;
}

/** Documento do hóspede: CPF com dígitos válidos ou passaporte (6 a 20
 *  letras e números, como no check-in online). */
function extrairDocumento(texto: string): { documento: string; tipo: 'CPF' | 'PASSAPORTE' } | null {
  const limpo = texto.trim().replace(/\s+/g, '');
  const digitos = limpo.replace(/\D/g, '');
  if (digitos.length === 11 && cpfValido(digitos)) return { documento: digitos, tipo: 'CPF' };
  if (/^[A-Za-z0-9]{6,20}$/.test(limpo) && !/^\d+$/.test(limpo)) return { documento: limpo.toUpperCase(), tipo: 'PASSAPORTE' };
  return null;
}

function querPular(texto: string): boolean {
  const n = ` ${norm(texto).replace(/[^a-z0-9 ]/g, ' ').replace(/\s+/g, ' ')} `;
  return [' pular ', ' skip ', ' depois ', ' later ', ' plus tard ', ' spater ', ' nao tenho ', ' sem documento '].some((p) => n.includes(p));
}

/** Conferência de verdade com os dados do servidor: o quarto está livre
 *  nas datas? Se não, procura o equivalente (mesmo tipo e vista, livre).
 *  Cai para a janela do mapa se o endpoint falhar. */
async function verificarDisponibilidade(quarto: number, ci: string, co: string): Promise<{ livre: boolean; sugerido: number | null }> {
  try {
    const d = await consultarDisponibilidade(quarto, ci, co);
    return { livre: d.disponivel, sugerido: d.quartoSugerido > 0 ? d.quartoSugerido : null };
  } catch {
    const mapa = await mapaQuartos();
    const q = mapa.find((x) => x.numero === quarto);
    if (!q) return { livre: false, sugerido: null };
    const conflito = (x: QuartoMapa) =>
      x.reservaChega !== '' && x.reservaAte !== '' && ci < x.reservaAte && co > x.reservaChega;
    if (!conflito(q)) return { livre: true, sugerido: null };
    const alt = mapa
      .filter((x) => x.numero !== quarto && x.tipo === q.tipo && x.vista === q.vista && !conflito(x))
      .sort((a, b) => a.numero - b.numero)[0];
    return { livre: false, sugerido: alt ? alt.numero : null };
  }
}

/** Prévia de pontos do Clube Imperial para o total (x1 base; com conta,
 *  aplica o multiplicador do nível — o valor exato é creditado no check-in). */
async function pontosPrevistos(total: number, sessao: Sessao | null): Promise<number> {
  if (!sessao) return Math.round(total);
  try {
    const c = await getClube();
    const mult = parseFloat(c.multiplicador.replace(/[^\d,.\-]/g, '').replace(',', '.')) || 1;
    return Math.round(total * mult);
  } catch {
    return Math.round(total);
  }
}

// ---------- Reserva por conversa ----------
type EtapaReserva =
  | 'quarto' | 'datas' | 'troca' | 'pessoas' | 'capacidade'
  | 'nome' | 'documento' | 'confirmar' | 'pagamento'
  | 'aguardandoPagamento' | 'concluido';

interface FluxoReserva {
  etapa: EtapaReserva;
  quarto: number | null;
  checkin: string;
  checkout: string;
  soCheckout: boolean;
  pessoas: number | null;
  nome: string;
  documento: string;
  documentoTipo: 'CPF' | 'PASSAPORTE';
  sugerido: number | null;
  reserva: Reserva | null;
  pontos: number;
}

type RespostaIA = { texto: string; acao?: AcaoTipo; opcoes?: string[]; abrirPagamento?: { reserva: Reserva; aba: 'cartao' | 'pix' } };

/** Entendimento simples por palavras-chave (pt/en/es/fr/de). */
function detectarIntencao(texto: string): string {
  const n = ` ${norm(texto).replace(/[^a-z0-9 ]/g, ' ')} `;
  const tem = (...ps: string[]) => ps.some((p) => n.includes(p));
  if (tem('cancelar', 'cancel', 'annuler', 'stornieren')) return 'cancelar';
  if (ehPedidoReserva(texto)) return 'reservar';
  if (tem('preco', 'diaria', 'price', 'rates', 'rate', 'daily', 'precio', 'prix', 'preis', 'nacht', 'nuit')) return 'precos';
  if (tem('plano', 'plan', 'forfait', 'tarif', 'tarife')) return 'planos';
  if (tem('ponto', 'clube', 'club', 'fidelidade', 'punkte')) return 'clube';
  if (tem('check in', 'checkin', 'chave', 'key', 'schlussel', 'llave', 'cle')) return 'checkin';
  if (tem('pagamento', 'pagar', 'pix', 'cartao', 'payment', 'pay', 'tarjeta', 'payer', 'carte', 'zahlung', 'bezahlen')) return 'pagamento';
  if (tem('quarto', 'livre', 'disponivel', 'vago', 'room', 'free', 'available', 'habitacion', 'chambre', 'zimmer', 'frei')) return 'quartos';
  if (tem('galeria', 'gallery', 'galerie', 'foto', 'photo', 'fotos')) return 'galeria';
  if (tem('cafe', 'breakfast', 'desayuno', 'petit dejeuner', 'fruhstuck', 'manha')) return 'cafe';
  if (tem('spa', 'massagem', 'massage', 'masaje')) return 'spa';
  if (tem('restaurante', 'restaurant')) return 'restaurante';
  if (tem('check out', 'checkout', 'horario', 'saida', 'abreise', 'depart', 'heure', 'uhrzeit')) return 'horarios';
  if (tem('estadia', 'extrato', 'reserva', 'minha', 'stay', 'folio', 'buchung', 'sejour')) return 'estadia';
  if (tem('movimento', 'chegada', 'saidas', 'hoje', 'today', 'hoy', "aujourd'hui", 'heute', 'ankunft')) return 'movimento';
  if (tem(' ola ', ' oi ', 'bom dia', 'boa tarde', 'boa noite', 'hello', ' hi ', 'hola', 'bonjour', 'hallo')) return 'ola';
  return 'naoEntendi';
}

/** Monta a resposta com dados reais do site (nunca inventa números). */
async function construirResposta(
  lang: Lang,
  sessao: Sessao | null,
  pergunta: string,
): Promise<RespostaIA> {
  const intencao = detectarIntencao(pergunta);
  const hospede = !!sessao && ehHospede(sessao);
  const equipe = !!sessao && !hospede;
  try {
    switch (intencao) {
      case 'quartos': {
        const mapa = await mapaQuartos();
        const livres = mapa.filter((q) => !q.ocupado);
        if (livres.length === 0) return { texto: t(lang, 'iaRespQuartosNenhum') };
        const lista = livres.slice(0, 6)
          .map((q) => `${q.numero} (${q.vista}, ${BRL(q.diaria)}${t(lang, 'porNoite')})`)
          .join(' · ');
        return {
          texto: t(lang, 'iaRespQuartos').replace('{n}', String(livres.length)).replace('{lista}', lista),
          acao: 'mapa',
        };
      }
      case 'pagamento': {
        const info = await getInfo().catch(() => ({ travaMinutos: 15, pixMinutos: 30 }));
        return {
          texto: t(lang, 'iaRespPagamento')
            .replace('{trava}', String(info.travaMinutos))
            .replace('{pix}', String(info.pixMinutos)),
        };
      }
      case 'precos': {
        const mapa = await mapaQuartos();
        const vistos = new Map<string, number>();
        for (const q of mapa) if (!vistos.has(q.tipo)) vistos.set(q.tipo, q.diaria);
        const lista = [...vistos.entries()]
          .sort((a, b) => a[1] - b[1])
          .map(([tipo, diaria]) => `${tipo} — ${BRL(diaria)}${t(lang, 'porNoite')}`)
          .join(' · ');
        return {
          texto: t(lang, 'iaRespPrecos').replace('{lista}', lista),
          acao: 'mapa',
        };
      }
      case 'clube': {
        if (hospede) {
          const clube = await getClube();
          const falta = clube.pontosParaProximoNivel;
          const base = {
            pontos: String(clube.pontos),
            nivel: clube.nivel,
            mult: clube.multiplicador,
          };
          if (falta <= 0) {
            return {
              texto: t(lang, 'iaRespClubeHospedeMax')
                .replace('{pontos}', base.pontos).replace('{nivel}', base.nivel).replace('{mult}', base.mult),
              acao: 'estadia',
            };
          }
          return {
            texto: t(lang, 'iaRespClubeHospede')
              .replace('{pontos}', base.pontos).replace('{nivel}', base.nivel)
              .replace('{mult}', base.mult).replace('{falta}', String(falta)),
            acao: 'estadia',
          };
        }
        return { texto: t(lang, 'iaRespClubeVisitante') };
      }
      case 'planos': {
        const linhas = PLANOS.map((p) => {
          const preco = p.mensalidade === 0 ? t(lang, 'gratis') : `${BRL(p.mensalidade)}${t(lang, 'porMes')}`;
          const ben = p.id === 'ESSENCIAL'
            ? t(lang, 'iaPlanoEss')
            : p.id === 'PLUS' ? t(lang, 'iaPlanoPlus') : t(lang, 'iaPlanoPremium');
          return `• ${p.nome} — ${preco}, ${p.desconto} ${t(lang, 'offDiarias')}. ${ben}`;
        });
        let texto = `${t(lang, 'iaRespPlanosIntro')}\n${linhas.join('\n')}`;
        if (sessao?.plano) {
          const nome = PLANOS.find((p) => p.id === sessao.plano?.toUpperCase())?.nome ?? sessao.plano;
          texto += `\n${t(lang, 'iaRespSeuPlano').replace('{plano}', nome)}`;
        }
        return { texto, acao: 'planos' };
      }
      case 'checkin': {
        let texto = t(lang, 'iaRespCheckin');
        if (hospede) {
          const reservas = await minhasReservas().catch(() => []);
          const ativa = reservas.find((r) => !/cancel/i.test(r.status) && r.chaveLiberada);
          if (ativa) {
            texto += `\n${t(lang, 'iaRespCheckinChave')
              .replace('{quarto}', String(ativa.quartoNumero))
              .replace('{chave}', ativa.chaveDigital)}`;
          }
        }
        return { texto, acao: 'estadia' };
      }
      case 'galeria':
        return {
          texto: t(lang, 'iaRespGaleria').replace('{n}', String(GALERIA.length)),
          acao: 'galeria',
        };
      case 'cancelar':
        return { texto: t(lang, 'iaRespCancelar'), acao: 'estadia' };
      case 'cafe': {
        const itens = await listarFrigobar().catch(() => FRIGOBAR_FALLBACK);
        const item = itens.find((i) => /caf/i.test(i.item));
        return {
          texto: t(lang, 'iaRespCafe').replace('{preco}', BRL(item ? item.preco : 45)),
          acao: 'estadia',
        };
      }
      case 'spa': {
        const itens = await listarFrigobar().catch(() => FRIGOBAR_FALLBACK);
        const item = itens.find((i) => /spa|massagem/i.test(i.item));
        return { texto: t(lang, 'iaRespSpa').replace('{preco}', BRL(item ? item.preco : 180)) };
      }
      case 'restaurante':
        return { texto: t(lang, 'iaRespRestaurante') };
      case 'horarios':
        return { texto: t(lang, 'iaRespHorarios') };
      case 'estadia': {
        if (!hospede) return { texto: t(lang, 'iaRespEstadiaVisitante') };
        const reservas = await minhasReservas();
        const ativa = reservas.find((r) => !/cancel/i.test(r.status)) ?? reservas[0];
        if (!ativa) return { texto: t(lang, 'iaRespEstadiaNenhuma'), acao: 'mapa' };
        const ex = await getExtrato(ativa.id);
        return {
          texto: t(lang, 'iaRespEstadia')
            .replace('{quarto}', String(ex.quarto))
            .replace('{total}', BRL(ex.totalGeral))
            .replace('{pago}', BRL(ex.valorPago))
            .replace('{saldo}', BRL(ex.saldoRestante)),
          acao: 'estadia',
        };
      }
      case 'movimento': {
        if (!equipe) return { texto: t(lang, 'iaNaoEntendi') };
        const [ch, sa] = await Promise.all([chegadasHoje(), saidasHoje()]);
        if (ch.length === 0 && sa.length === 0) {
          return { texto: t(lang, 'iaRespMovimentoNenhum'), acao: 'admin' };
        }
        const detalhe = ch.slice(0, 3).map((c) => `${c.quarto} — ${c.hospede}`).join(' · ');
        return {
          texto: t(lang, 'iaRespMovimento')
            .replace('{chegadas}', String(ch.length))
            .replace('{saidas}', String(sa.length))
            .replace('{detalhe}', detalhe),
          acao: 'admin',
        };
      }
      case 'ola':
        return { texto: t(lang, 'iaRespOla') };
      default:
        return { texto: t(lang, 'iaNaoEntendi') };
    }
  } catch {
    return { texto: t(lang, 'iaErro') };
  }
}

export function Assistente({ lang, sessao, onAbrirEstadia, onAbrirMapa, onAbrirAdmin, onAbrirGaleria, onAbrirPlanos, onAbrirPagamento, reservaPaga, onReservaPagaLida }: AssistenteProps) {
  const [aberto, setAberto] = useState(false);
  const [msgs, setMsgs] = useState<Msg[]>([]);
  const [digitando, setDigitando] = useState(false);
  const [input, setInput] = useState('');
  const [mostrarBalao, setMostrarBalao] = useState(false);
  /** Reserva por conversa: o que o hóspede já disse (quarto, datas,
   *  pessoas, nome, documento) — nunca se pergunta duas vezes. */
  const [, setFluxoState] = useState<FluxoReserva | null>(null);
  const fluxoRef = useRef<FluxoReserva | null>(null);
  const idRef = useRef(0);
  const inputRef = useRef<HTMLInputElement | null>(null);
  const fimRef = useRef<HTMLDivElement | null>(null);

  function setFluxo(f: FluxoReserva | null) {
    fluxoRef.current = f;
    setFluxoState(f);
  }

  function novoFluxo(base: Partial<FluxoReserva>): FluxoReserva {
    return {
      etapa: 'quarto', quarto: null, checkin: '', checkout: '', soCheckout: false,
      pessoas: null, nome: sessao?.nome ?? '', documento: '', documentoTipo: 'CPF',
      sugerido: null, reserva: null, pontos: 0, ...base,
    };
  }

  /** Próxima pergunta do fluxo, conforme o que ainda falta. */
  function perguntaDoFluxo(f: FluxoReserva): RespostaIA {
    if (f.quarto == null) return { texto: t(lang, 'iaResSemQuarto') };
    if (!f.checkin || !f.checkout) {
      return f.soCheckout
        ? { texto: t(lang, 'iaResPergCheckout').replace('{ci}', fmtData(f.checkin)) }
        : { texto: t(lang, 'iaResPergDatas').replace('{quarto}', String(f.quarto)) };
    }
    if (f.pessoas == null) return { texto: t(lang, 'iaResPergPessoas') };
    if (!f.nome.trim()) return { texto: t(lang, 'iaResPergNome') };
    if (!f.documento) return { texto: t(lang, 'iaResPergDoc') };
    return { texto: t(lang, 'iaResPergPagamento'), opcoes: [t(lang, 'iaResCartao'), t(lang, 'iaResPix')] };
  }

  /** Depois de saber quantas pessoas: capacidade, nome, documento. */
  async function aposPessoas(f: FluxoReserva): Promise<RespostaIA> {
    const mapa = await mapaQuartos().catch(() => [] as QuartoMapa[]);
    const q = mapa.find((x) => x.numero === f.quarto);
    if (q && (f.pessoas ?? 0) > q.capacidade) {
      const nf = { ...f, etapa: 'capacidade' as const };
      setFluxo(nf);
      return {
        texto: t(lang, 'iaResCapacidade')
          .replace('{quarto}', String(f.quarto))
          .replace(/\{cap\}/g, String(q.capacidade)),
        opcoes: [
          t(lang, 'iaResCapOk').replace('{cap}', String(q.capacidade)),
          t(lang, 'iaResOutroQuarto'),
        ],
      };
    }
    const nf = { ...f, etapa: (f.nome.trim() ? 'documento' : 'nome') as EtapaReserva };
    setFluxo(nf);
    return perguntaDoFluxo(nf);
  }

  /** Começa a reserva a partir da primeira mensagem do hóspede,
   *  aproveitando o que ele já disse (quarto, datas, pessoas). */
  async function iniciarFluxo(pergunta: string): Promise<RespostaIA> {
    const quarto = extrairQuarto(pergunta);
    const datas = extrairDatas(pergunta);
    const pessoas = extrairPessoas(pergunta);
    const f = novoFluxo({ quarto, pessoas });
    if (datas.checkin) f.checkin = datas.checkin;
    if (datas.checkout) f.checkout = datas.checkout;
    if (quarto != null) {
      const mapa = await mapaQuartos().catch(() => [] as QuartoMapa[]);
      if (!mapa.some((q) => q.numero === quarto)) {
        f.quarto = null;
        f.etapa = 'quarto';
        setFluxo(f);
        return { texto: t(lang, 'iaResQuartoNaoExiste').replace('{quarto}', String(quarto)) };
      }
      f.etapa = 'datas';
    } else {
      f.etapa = 'quarto';
    }
    setFluxo(f);
    if (f.quarto != null && f.checkin && f.checkout) {
      if (f.checkin < hojeISO()) return { texto: t(lang, 'iaResDatasPassado') };
      if (f.checkout <= f.checkin) return { texto: t(lang, 'iaResDatasInvalidas') };
      const disp = await verificarDisponibilidade(f.quarto, f.checkin, f.checkout);
      if (!disp.livre) {
        if (disp.sugerido) {
          const nt = { ...f, etapa: 'troca' as const, sugerido: disp.sugerido };
          setFluxo(nt);
          return {
            texto: t(lang, 'iaResOcupado')
              .replace('{quarto}', String(f.quarto))
              .replace('{sugerido}', String(disp.sugerido)),
            opcoes: [
              t(lang, 'iaResSimTroca').replace('{sugerido}', String(disp.sugerido)),
              t(lang, 'iaResNaoTroca'),
            ],
          };
        }
        const nt = { ...f, etapa: 'datas' as const, checkin: '', checkout: '' };
        setFluxo(nt);
        return { texto: t(lang, 'iaResOcupadoSemAlt').replace('{quarto}', String(f.quarto)) };
      }
      if (f.pessoas != null) return aposPessoas(f);
      const nt = { ...f, etapa: 'pessoas' as const };
      setFluxo(nt);
      return perguntaDoFluxo(nt);
    }
    if (f.quarto != null && f.checkin && !f.checkout) {
      const nt = { ...f, etapa: 'datas' as const, soCheckout: true };
      setFluxo(nt);
      return { texto: t(lang, 'iaResPergCheckout').replace('{ci}', fmtData(f.checkin)) };
    }
    return perguntaDoFluxo(f);
  }

  /** Resumo para confirmar: quarto, datas, noites, diária, taxa de 10%,
   *  total e pontos — a mesma conta do cartão de detalhe do mapa. */
  async function montarResumo(f: FluxoReserva): Promise<RespostaIA> {
    const mapa = await mapaQuartos();
    const q = mapa.find((x) => x.numero === f.quarto);
    if (!q) {
      setFluxo(null);
      return { texto: t(lang, 'iaResQuartoNaoExiste').replace('{quarto}', String(f.quarto)) };
    }
    const noites = noitesEntreIa(f.checkin, f.checkout);
    const totalDiarias = q.diaria * noites;
    const taxa = Math.round(totalDiarias * 0.1 * 100) / 100;
    const total = totalDiarias + taxa;
    const pontos = await pontosPrevistos(total, sessao);
    const linhaPontos = sessao
      ? t(lang, 'iaResPontos').replace('{pontos}', String(pontos))
      : t(lang, 'iaResPontosVisitante').replace('{pontos}', String(pontos));
    const nf = { ...f, etapa: 'confirmar' as const, pontos };
    setFluxo(nf);
    return {
      texto: t(lang, 'iaResResumo')
        .replace('{quarto}', String(f.quarto))
        .replace('{tipo}', q.tipo)
        .replace('{ci}', fmtData(f.checkin))
        .replace('{co}', fmtData(f.checkout))
        .replace(/\{noites\}/g, String(noites))
        .replace('{nome}', f.nome)
        .replace(/\{pessoas\}/g, String(f.pessoas))
        .replace('{diaria}', BRL(q.diaria))
        .replace('{totalDiarias}', BRL(totalDiarias))
        .replace('{taxa}', BRL(taxa))
        .replace('{total}', BRL(total))
        .replace('{linhaPontos}', linhaPontos),
      opcoes: [t(lang, 'iaResSim'), t(lang, 'iaResNao')],
    };
  }

  /** Uma resposta do hóspede dentro da reserva em andamento. */
  async function processarFluxo(pergunta: string): Promise<RespostaIA> {
    const f = fluxoRef.current;
    if (!f) return { texto: t(lang, 'iaNaoEntendi') };
    const cancelar = /cancelar|cancel|annuler|stornieren|desistir/i.test(norm(pergunta));
    if (cancelar && f.etapa !== 'aguardandoPagamento') {
      setFluxo(null);
      return { texto: t(lang, 'iaResCancelado') };
    }

    switch (f.etapa) {
      case 'quarto': {
        const quarto = extrairQuarto(pergunta);
        if (quarto == null) return { texto: t(lang, 'iaResSemQuarto') };
        const mapa = await mapaQuartos().catch(() => [] as QuartoMapa[]);
        if (!mapa.some((q) => q.numero === quarto)) {
          return { texto: t(lang, 'iaResQuartoNaoExiste').replace('{quarto}', String(quarto)) };
        }
        const nf = { ...f, quarto, etapa: 'datas' as const };
        setFluxo(nf);
        return perguntaDoFluxo(nf);
      }
      case 'datas': {
        const datas = extrairDatas(pergunta);
        const ci = datas.checkin ?? (f.soCheckout ? f.checkin : '');
        const co = datas.checkout ?? '';
        if (!ci && !co) return { texto: t(lang, 'iaResPergDatasDeNovo') };
        const nf = { ...f, checkin: ci || f.checkin, checkout: co || f.checkout, soCheckout: false };
        if (nf.checkin && !nf.checkout) {
          nf.soCheckout = true;
          setFluxo(nf);
          return { texto: t(lang, 'iaResPergCheckout').replace('{ci}', fmtData(nf.checkin)) };
        }
        if (!nf.checkin || !nf.checkout) {
          setFluxo(nf);
          return { texto: t(lang, 'iaResPergDatasDeNovo') };
        }
        if (nf.checkin < hojeISO()) {
          setFluxo(nf);
          return { texto: t(lang, 'iaResDatasPassado') };
        }
        if (nf.checkout <= nf.checkin) {
          setFluxo(nf);
          return { texto: t(lang, 'iaResDatasInvalidas') };
        }
        // Conferência de verdade antes de pedir o resto.
        const disp = await verificarDisponibilidade(nf.quarto as number, nf.checkin, nf.checkout);
        if (!disp.livre) {
          if (disp.sugerido) {
            const nt = { ...nf, etapa: 'troca' as const, sugerido: disp.sugerido };
            setFluxo(nt);
            return {
              texto: t(lang, 'iaResOcupado')
                .replace('{quarto}', String(nf.quarto))
                .replace('{sugerido}', String(disp.sugerido)),
              opcoes: [
                t(lang, 'iaResSimTroca').replace('{sugerido}', String(disp.sugerido)),
                t(lang, 'iaResNaoTroca'),
              ],
            };
          }
          const nt = { ...nf, etapa: 'datas' as const, checkin: '', checkout: '' };
          setFluxo(nt);
          return { texto: t(lang, 'iaResOcupadoSemAlt').replace('{quarto}', String(nf.quarto)) };
        }
        const nt = { ...nf, etapa: 'pessoas' as const };
        if (nt.pessoas != null) return aposPessoas(nt);
        setFluxo(nt);
        return perguntaDoFluxo(nt);
      }
      case 'troca': {
        const quartoDito = extrairQuarto(pergunta);
        if (quartoDito != null && quartoDito !== f.quarto) {
          const mapa = await mapaQuartos().catch(() => [] as QuartoMapa[]);
          if (mapa.some((q) => q.numero === quartoDito)) {
            const nf = { ...f, quarto: quartoDito, etapa: 'pessoas' as const };
            if (nf.pessoas != null) return aposPessoas(nf);
            setFluxo(nf);
            return perguntaDoFluxo(nf);
          }
        }
        if (ehSim(pergunta)) {
          const nf = { ...f, quarto: f.sugerido, etapa: 'pessoas' as const };
          if (nf.pessoas != null) return aposPessoas(nf);
          setFluxo(nf);
          return perguntaDoFluxo(nf);
        }
        const nf = { ...f, etapa: 'datas' as const, checkin: '', checkout: '', soCheckout: false };
        setFluxo(nf);
        return { texto: t(lang, 'iaResPergDatas').replace('{quarto}', String(f.quarto)) };
      }
      case 'pessoas': {
        const n = extrairPessoas(pergunta, true);
        if (n == null || n < 1 || n > 10) return { texto: t(lang, 'iaResPergPessoasDeNovo') };
        return aposPessoas({ ...f, pessoas: n });
      }
      case 'capacidade': {
        if (ehSim(pergunta) || /pode ser|para /.test(norm(pergunta))) {
          const mapa = await mapaQuartos().catch(() => [] as QuartoMapa[]);
          const q = mapa.find((x) => x.numero === f.quarto);
          return aposPessoas({ ...f, pessoas: q ? q.capacidade : f.pessoas });
        }
        const nf = { ...f, etapa: 'quarto' as const, quarto: null };
        setFluxo(nf);
        return { texto: t(lang, 'iaResSemQuarto') };
      }
      case 'nome': {
        const nome = pergunta.trim();
        if (nome.length < 2 || !/[A-Za-zÀ-ÿ]/.test(nome)) return { texto: t(lang, 'iaResPergNome') };
        const nf = { ...f, nome, etapa: 'documento' as const };
        setFluxo(nf);
        return perguntaDoFluxo(nf);
      }
      case 'documento': {
        if (querPular(pergunta)) {
          const nf = { ...f, etapa: 'confirmar' as const };
          setFluxo(nf);
          return montarResumo(nf);
        }
        const doc = extrairDocumento(pergunta);
        if (!doc) return { texto: t(lang, 'iaResDocInvalido') };
        const nf = { ...f, documento: doc.documento, documentoTipo: doc.tipo, etapa: 'confirmar' as const };
        setFluxo(nf);
        return montarResumo(nf);
      }
      case 'confirmar': {
        if (ehSim(pergunta)) {
          const nf = { ...f, etapa: 'pagamento' as const };
          setFluxo(nf);
          return { texto: t(lang, 'iaResPergPagamento'), opcoes: [t(lang, 'iaResCartao'), t(lang, 'iaResPix')] };
        }
        if (ehNao(pergunta)) {
          setFluxo(null);
          return { texto: t(lang, 'iaResCancelado') };
        }
        return montarResumo(f);
      }
      case 'pagamento': {
        const metodo = metodoPagamento(pergunta);
        if (!metodo) return { texto: t(lang, 'iaResPergPagamento'), opcoes: [t(lang, 'iaResCartao'), t(lang, 'iaResPix')] };
        try {
          const r = await criarReserva(
            f.quarto as number, f.nome.trim(), f.checkin, f.checkout,
            sessao?.plano || null, 0,
            f.documento || null, f.documento ? f.documentoTipo : null,
          );
          const pontos = r.previaPontos && r.previaPontos > 0 ? r.previaPontos : f.pontos;
          const nf = { ...f, etapa: 'aguardandoPagamento' as const, reserva: r, pontos };
          setFluxo(nf);
          return {
            texto: t(lang, 'iaResTravando').replace('{quarto}', String(f.quarto)),
            abrirPagamento: { reserva: r, aba: metodo },
          };
        } catch (err) {
          const e = err as Error & { dados?: { quartoSugerido?: number } };
          const sug = e.dados?.quartoSugerido;
          if (sug && sug > 0) {
            const nf = { ...f, etapa: 'troca' as const, sugerido: sug };
            setFluxo(nf);
            return {
              texto: t(lang, 'iaResOcupado')
                .replace('{quarto}', String(f.quarto))
                .replace('{sugerido}', String(sug)),
              opcoes: [
                t(lang, 'iaResSimTroca').replace('{sugerido}', String(sug)),
                t(lang, 'iaResNaoTroca'),
              ],
            };
          }
          return { texto: e.message || t(lang, 'iaErro') };
        }
      }
      case 'aguardandoPagamento': {
        if (!f.reserva) { setFluxo(null); return { texto: t(lang, 'iaNaoEntendi') }; }
        const atual = await buscarReserva(f.reserva.id).catch(() => null);
        if (!atual || /cancel/i.test(atual.status)) {
          setFluxo(null);
          return { texto: t(lang, 'iaResReservaCancelada') };
        }
        if (/pag/i.test(atual.status)) return confirmarPagamento(atual);
        return {
          texto: t(lang, 'iaResPagamentoAberto')
            .replace('{codigo}', f.reserva.id)
            .replace('{quarto}', String(f.reserva.quartoNumero)),
          acao: 'pagamento',
        };
      }
      default:
        setFluxo(null);
        return { texto: t(lang, 'iaNaoEntendi') };
    }
  }

  /** Pagamento concluído: confirma código, chave às 11h e pontos. */
  function confirmarPagamento(r: Reserva): RespostaIA {
    const f = fluxoRef.current;
    const pontos = f?.pontos ?? 0;
    setFluxo(f ? { ...f, etapa: 'concluido', reserva: r } : null);
    const chave = sessao ? 'iaResPago' : 'iaResPagoVisitante';
    return {
      texto: t(lang, chave)
        .replace('{codigo}', r.id)
        .replace('{quarto}', String(r.quartoNumero))
        .replace('{pontos}', String(pontos)),
    };
  }

  const primeiroNome = sessao ? sessao.nome.split(' ')[0] : '';
  const saudacao = !sessao
    ? t(lang, 'iaOlaVisitante')
    : ehHospede(sessao)
      ? t(lang, 'iaOlaHospede').replace('{nome}', primeiroNome)
      : t(lang, 'iaOlaEquipe').replace('{nome}', primeiroNome);

  // Balão "Posso ajudar?" aparece periodicamente enquanto o chat está fechado.
  useEffect(() => {
    if (aberto) return;
    let t2 = 0;
    const mostrar = () => {
      setMostrarBalao(true);
      t2 = window.setTimeout(() => setMostrarBalao(false), 6000);
    };
    const t1 = window.setTimeout(mostrar, 4000);
    const iv = window.setInterval(mostrar, 26000);
    return () => { window.clearTimeout(t1); window.clearTimeout(t2); window.clearInterval(iv); };
  }, [aberto]);

  useEffect(() => {
    if (aberto) inputRef.current?.focus();
  }, [aberto]);

  useEffect(() => {
    if (!aberto) return;
    const f = (e: KeyboardEvent) => { if (e.key === 'Escape') setAberto(false); };
    window.addEventListener('keydown', f);
    return () => window.removeEventListener('keydown', f);
  }, [aberto]);

  useEffect(() => {
    fimRef.current?.scrollIntoView({ behavior: 'smooth' });
  }, [msgs, digitando]);

  // Pagamento concluído no modal: a assistente confirma no chat e reabre
  // a janela para o hóspede ver o código, a chave e os pontos.
  useEffect(() => {
    if (!reservaPaga) return;
    const f = fluxoRef.current;
    if (!f || f.etapa !== 'aguardandoPagamento') { onReservaPagaLida(); return; }
    const resp = confirmarPagamento(reservaPaga);
    const idIa = ++idRef.current;
    setMsgs((ms) => [...ms, { id: idIa, autor: 'ia', texto: resp.texto }]);
    setAberto(true);
    onReservaPagaLida();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [reservaPaga]);

  async function enviar(texto: string) {
    const pergunta = texto.trim();
    if (!pergunta || digitando) return;
    setInput('');
    const idEu = ++idRef.current;
    setMsgs((ms) => [...ms, { id: idEu, autor: 'eu', texto: pergunta }]);
    setDigitando(true);
    const fluxoAtivo = fluxoRef.current && fluxoRef.current.etapa !== 'concluido';
    const [resp] = await Promise.all([
      fluxoAtivo
        ? processarFluxo(pergunta)
        : ehPedidoReserva(pergunta)
          ? iniciarFluxo(pergunta)
          : construirResposta(lang, sessao, pergunta),
      new Promise((r) => setTimeout(r, 650)),
    ]);
    const idIa = ++idRef.current;
    setMsgs((ms) => [...ms, { id: idIa, autor: 'ia', texto: resp.texto, acao: resp.acao, opcoes: resp.opcoes }]);
    setDigitando(false);
    if (resp.abrirPagamento) {
      setAberto(false);
      onAbrirPagamento(resp.abrirPagamento.reserva, resp.abrirPagamento.aba);
    }
  }

  function executarAcao(acao: AcaoTipo) {
    if (acao === 'pagamento') {
      const r = fluxoRef.current?.reserva;
      if (r) {
        setAberto(false);
        onAbrirPagamento(r, 'resumo');
      }
      return;
    }
    setAberto(false);
    if (acao === 'mapa') onAbrirMapa();
    else if (acao === 'estadia') onAbrirEstadia();
    else if (acao === 'admin') onAbrirAdmin();
    else if (acao === 'planos') onAbrirPlanos();
    else if (acao === 'galeria') onAbrirGaleria();
  }

  const rotuloAcao: Record<AcaoTipo, string> = {
    mapa: t(lang, 'iaVerMapa'),
    estadia: t(lang, 'minhaEstadia'),
    planos: t(lang, 'iaVerPlanos'),
    admin: t(lang, 'iaAbrirPainel'),
    galeria: t(lang, 'iaVerGaleria'),
    pagamento: t(lang, 'iaResAbrirPagamento'),
  };

  return (
    <>
      {!aberto && mostrarBalao && (
        <button type="button" className="ia-balao" onClick={() => setAberto(true)}>
          {t(lang, 'iaPossoAjudar')}
        </button>
      )}
      <button
        type="button"
        className="ia-botao"
        aria-label={t(lang, 'iaAbrirChat')}
        onClick={() => setAberto((v) => !v)}
      >
        <img src={FOTO} alt={t(lang, 'iaNome')} />
        <span className="ia-online" aria-hidden="true" />
      </button>
      {aberto && (
        <div className="ia-janela" role="dialog" aria-label={t(lang, 'iaNome')}>
          <header className="ia-cabecalho">
            <span className="ia-foto">
              <img src={FOTO_CORPO_INTEIRO} alt={t(lang, 'iaNome')} />
              <span className="ia-foto-online" aria-hidden="true" />
            </span>
            <div>
              <div className="ia-nome">{t(lang, 'iaNome')}</div>
              <div className="ia-status">{t(lang, 'iaSubtitulo')}</div>
            </div>
            <div className="ia-acoes">
              <button
                type="button"
                aria-label={t(lang, 'iaNovaConversa')}
                title={t(lang, 'iaNovaConversa')}
                onClick={() => { setMsgs([]); setFluxo(null); }}
              >
                ↺
              </button>
              <button type="button" aria-label={t(lang, 'iaFecharChat')} onClick={() => setAberto(false)}>✕</button>
            </div>
          </header>

          {msgs.length === 0 ? (
            <div className="ia-boasvindas">
              <img className="ia-figura" src={FOTO_CORPO_INTEIRO} alt={t(lang, 'iaNome')} />
              <p>{saudacao}</p>
              <p className="ia-sug-titulo">{t(lang, 'iaSugTitulo')}</p>
              <div className="ia-sugestoes">
                {SUGESTOES.map((s) => (
                  <button
                    key={s.chave}
                    type="button"
                    className="ia-sugestao"
                    onClick={() => void enviar(t(lang, s.chave))}
                  >
                    <span className="ia-ico" aria-hidden="true"><IconeDourado nome={s.icone} /></span>
                    <span>{t(lang, s.chave)}</span>
                  </button>
                ))}
              </div>
            </div>
          ) : (
            <div className="ia-mensagens">
              {msgs.map((m, idx) => (
                <div key={m.id}>
                  <div className={`ia-msg ${m.autor}`}>{m.texto}</div>
                  {m.acao && (
                    <div className="ia-acao">
                      <button type="button" onClick={() => executarAcao(m.acao as AcaoTipo)}>
                        {rotuloAcao[m.acao]}
                      </button>
                    </div>
                  )}
                  {m.opcoes && idx === msgs.length - 1 && (
                    <div className="ia-opcoes">
                      {m.opcoes.map((op) => (
                        <button key={op} type="button" onClick={() => void enviar(op)}>
                          {op}
                        </button>
                      ))}
                    </div>
                  )}
                </div>
              ))}
              {digitando && (
                <div className="ia-msg ia">
                  <span className="ia-digitando"><i /><i /><i /></span> {t(lang, 'iaDigitando')}
                </div>
              )}
              <div ref={fimRef} />
            </div>
          )}

          <form
            className="ia-composer"
            onSubmit={(e) => { e.preventDefault(); void enviar(input); }}
          >
            <input
              ref={inputRef}
              value={input}
              onChange={(e) => setInput(e.target.value)}
              placeholder={t(lang, 'iaDigite')}
              aria-label={t(lang, 'iaDigite')}
            />
            <button type="submit" aria-label={t(lang, 'iaEnviar')}>➤</button>
          </form>
        </div>
      )}
    </>
  );
}
