// Assistente Imperial — IA do hotel no canto inferior direito.
// Responde com dados reais do site (api.ts / data.ts), em 5 idiomas.
import { useEffect, useRef, useState } from 'react';
import {
  BRL, chegadasHoje, ehHospede, getClube, getExtrato, getInfo, listarFrigobar,
  mapaQuartos, minhasReservas, saidasHoje, type Sessao,
} from './api';
import { FRIGOBAR_FALLBACK, GALERIA, PLANOS } from './data';
import { t, type Lang } from './i18n';

type AcaoTipo = 'mapa' | 'estadia' | 'planos' | 'admin' | 'galeria';

interface Msg {
  id: number;
  autor: 'ia' | 'eu';
  texto: string;
  acao?: AcaoTipo;
}

interface AssistenteProps {
  lang: Lang;
  sessao: Sessao | null;
  onAbrirEstadia: () => void;
  onAbrirMapa: () => void;
  onAbrirAdmin: () => void;
  onAbrirGaleria: () => void;
  onAbrirPlanos: () => void;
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

/** Entendimento simples por palavras-chave (pt/en/es/fr/de). */
function detectarIntencao(texto: string): string {
  const n = ` ${norm(texto).replace(/[^a-z0-9 ]/g, ' ')} `;
  const tem = (...ps: string[]) => ps.some((p) => n.includes(p));
  if (tem('cancelar', 'cancel', 'annuler', 'stornieren')) return 'cancelar';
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
): Promise<{ texto: string; acao?: AcaoTipo }> {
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

export function Assistente({ lang, sessao, onAbrirEstadia, onAbrirMapa, onAbrirAdmin, onAbrirGaleria, onAbrirPlanos }: AssistenteProps) {
  const [aberto, setAberto] = useState(false);
  const [msgs, setMsgs] = useState<Msg[]>([]);
  const [digitando, setDigitando] = useState(false);
  const [input, setInput] = useState('');
  const [mostrarBalao, setMostrarBalao] = useState(false);
  const idRef = useRef(0);
  const inputRef = useRef<HTMLInputElement | null>(null);
  const fimRef = useRef<HTMLDivElement | null>(null);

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

  async function enviar(texto: string) {
    const pergunta = texto.trim();
    if (!pergunta || digitando) return;
    setInput('');
    const idEu = ++idRef.current;
    setMsgs((ms) => [...ms, { id: idEu, autor: 'eu', texto: pergunta }]);
    setDigitando(true);
    const [resp] = await Promise.all([
      construirResposta(lang, sessao, pergunta),
      new Promise((r) => setTimeout(r, 650)),
    ]);
    const idIa = ++idRef.current;
    setMsgs((ms) => [...ms, { id: idIa, autor: 'ia', texto: resp.texto, acao: resp.acao }]);
    setDigitando(false);
  }

  function executarAcao(acao: AcaoTipo) {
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
                onClick={() => setMsgs([])}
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
              {msgs.map((m) => (
                <div key={m.id}>
                  <div className={`ia-msg ${m.autor}`}>{m.texto}</div>
                  {m.acao && (
                    <div className="ia-acao">
                      <button type="button" onClick={() => executarAcao(m.acao as AcaoTipo)}>
                        {rotuloAcao[m.acao]}
                      </button>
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
