import { Suspense, lazy, useCallback, useEffect, useMemo, useRef, useState, type ReactNode } from 'react';
import {
  BRL, CONFIG_PADRAO, SESSAO_EXPIRADA_EVENTO, TEMA_MUDOU_EVENTO, aplicarAcessibilidade, aplicarTemaEscuro, ehHospede, getConta, getOcupacao, getNotificacoes, guardarIdiomaSalvo, guardarSessao,
  heartbeatPresenca, hojeMais, lerIdiomaSalvo, lerSessao, lerTemaEscuro, listarQuartos,
  logout, mapaQuartos, marcarNotificacoesLidas, meuCanalChat, papeisEquipe, precoNoites, salvarConfig, trocarPlano,
  type Notificacao, type Presenca, type Quarto, type QuartoMapa, type Reserva, type Sessao,
} from './api';
// Telas pesadas sob demanda (chunk principal menor): admin, assistente,
// chat e os modais só baixam quando abertos.
const AuthModal = lazy(() => import('./Auth').then((m) => ({ default: m.AuthModal })));
const Assistente = lazy(() => import('./Assistant').then((m) => ({ default: m.Assistente })));
const ChatAoVivo = lazy(() => import('./ChatAoVivo').then((m) => ({ default: m.ChatAoVivo })));
const BookingModal = lazy(() => import('./Booking').then((m) => ({ default: m.BookingModal })));
const CheckinModal = lazy(() => import('./Booking').then((m) => ({ default: m.CheckinModal })));
const CheckoutModal = lazy(() => import('./Booking').then((m) => ({ default: m.CheckoutModal })));
const ConfigModal = lazy(() => import('./Config').then((m) => ({ default: m.ConfigModal })));
const ConsultarReservaModal = lazy(() => import('./Consulta').then((m) => ({ default: m.ConsultarReservaModal })));
const StayModal = lazy(() => import('./Stay').then((m) => ({ default: m.StayModal })));
const AdminPanel = lazy(() => import('./Admin').then((m) => ({ default: m.AdminPanel })));
const Tour360 = lazy(() => import('./Tour360').then((m) => ({ default: m.Tour360 })));
import { DEPOIMENTOS, EXPERIENCIAS, FOTO_TIPO, GALERIA, GALERIA_VIDEOS, IMG, PLANOS, VIDEO, type GaleriaCat } from './conteudoHotel';
import { LANGS, t, type Lang } from './i18n';

// Vitrine pública: só os 4 cards originais (ordem/nomes do Fabiano).
// A categoria Standard continua no inventário/gestão, fora da vitrine.
const VITRINE = [
  { tipo: 'Deluxe', nome: 'Quarto Deluxe', capacidade: 2, metragemM2: 32, descricao: 'Varanda com vista para o jardim, banheira de imersão e café da manhã incluso.' },
  { tipo: 'Suíte Executiva', nome: 'Suíte Vista Piscina', capacidade: 3, metragemM2: 45, descricao: 'Varanda de frente para a piscina, sol da tarde e vista para o jardim.' },
  { tipo: 'Suíte Master', nome: 'Suíte Imperial', capacidade: 4, metragemM2: 68, descricao: 'Sala de estar, piscina privativa e o pôr do sol mais disputado do hotel.' },
  { tipo: 'Família', nome: 'Suíte Família', capacidade: 5, metragemM2: 56, descricao: 'Dois ambientes, varanda ampla e espaço de sobra para toda a família.' },
];
const CAMA_TIPO: Record<string, string> = {
  Standard: '1 cama Queen',
  Deluxe: '1 cama King',
  'Suíte Executiva': '1 cama King',
  'Família': '2 camas King',
  'Suíte Master': 'King + sala',
  'Quarto Deluxe': '1 cama King',
  'Suíte Vista Piscina': '1 cama King',
  'Suíte Imperial': 'King + sala',
  'Suíte Família': '2 camas King',
};
const SETORES = ['Direção', 'Recepção e Reservas', 'Governança', 'Restaurante e Cozinha', 'Spa e Massagem', 'Financeiro e Administrativo', 'Manutenção', 'Segurança e Lazer'];

function noitesEntre(a: string, b: string): number {
  const ms = new Date(b).getTime() - new Date(a).getTime();
  return Math.max(1, Math.round(ms / 86400000));
}
function fmtData(iso: string): string {
  const [, m, d] = iso.split('-');
  return `${d}/${m}`;
}
function fmtDataBR(iso: string): string {
  const [y, m, d] = iso.split('-');
  return d && m && y ? `${d}/${m}/${y}` : iso;
}

function Coroa() {
  return (
    <svg width="36" height="26" viewBox="0 0 36 26" fill="none" aria-hidden="true">
      <path d="M1 22 L10 6 L15 14 L18 3 L21 14 L26 6 L35 22 Z" stroke="#ffffff" strokeWidth="1.7" fill="none" strokeLinejoin="round" />
      <path d="M1 24.5 H35" stroke="#ffffff" strokeWidth="1.7" />
    </svg>
  );
}

/** Ícone de olho (presença: quantas pessoas estão vendo o quarto). */
function Olho({ tamanho = 14 }: { tamanho?: number }) {
  return (
    <svg width={tamanho} height={tamanho} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <path d="M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8z" />
      <circle cx="12" cy="12" r="3" />
    </svg>
  );
}

type IconeMenuId = 'estadia' | 'chat' | 'consultar' | 'config' | 'sair' | 'admin';
const ICONES_MENU: Record<IconeMenuId, ReactNode> = {
  estadia: (<><path d="M2 4v16" /><path d="M2 8h18a2 2 0 0 1 2 2v10" /><path d="M2 17h20" /><path d="M6 8v9" /></>),
  chat: (<path d="M21 11.5a8.38 8.38 0 0 1-.9 3.8 8.5 8.5 0 0 1-7.6 4.7 8.38 8.38 0 0 1-3.8-.9L3 21l1.9-5.7a8.38 8.38 0 0 1-.9-3.8 8.5 8.5 0 0 1 4.7-7.6 8.38 8.38 0 0 1 3.8-.9h.5a8.48 8.48 0 0 1 8 8v.5z" />),
  consultar: (<><circle cx="11" cy="11" r="8" /><path d="m21 21-4.3-4.3" /></>),
  config: (<><path d="M4 21v-7M4 10V3M12 21v-9M12 8V3M20 21v-5M20 12V3" /><path d="M1 14h6M9 8h6M17 16h6" /></>),
  sair: (<><path d="M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4" /><path d="m16 17 5-5-5-5" /><path d="M21 12H9" /></>),
  admin: (<><rect x="3" y="3" width="7" height="9" rx="1" /><rect x="14" y="3" width="7" height="5" rx="1" /><rect x="14" y="12" width="7" height="9" rx="1" /><rect x="3" y="16" width="7" height="5" rx="1" /></>),
};
function IconeMenu({ id }: { id: IconeMenuId }) {
  return (
    <svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true" style={{ flexShrink: 0, verticalAlign: '-3px', marginRight: 8 }}>{ICONES_MENU[id]}</svg>
  );
}

function OfferBand({ lang }: { lang: Lang }) {
  const [restante, setRestante] = useState(() => 5 * 86400 + 12 * 3600 + 36 * 60 + 27);
  useEffect(() => {
    const id = setInterval(() => setRestante((r) => (r > 0 ? r - 1 : 5 * 86400 + 12 * 3600 + 36 * 60 + 27)), 1000);
    return () => clearInterval(id);
  }, []);
  const d = Math.floor(restante / 86400);
  const h = Math.floor((restante % 86400) / 3600);
  const m = Math.floor((restante % 3600) / 60);
  const s = restante % 60;
  const pad = (n: number) => String(n).padStart(2, '0');
  return (
    <section className="offer" id="oferta">
      <video className="offer-video" src={VIDEO.oferta} poster={IMG.offerPoster} data-visivel muted loop playsInline preload="metadata" aria-label="Vídeo da oferta" />
      <div className="offer-shade" />
      <div className="offer-conteudo">
        <div>
          <p className="kicker" style={{ color: '#ffd9a0' }}>{t(lang, 'oferKicker')}</p>
          <h2>{t(lang, 'oferTituloA')} <em>{t(lang, 'oferTituloB')}</em></h2>
          <p>{t(lang, 'oferTexto')}</p>
          <a className="btn btn-branco" href="#mapa">{t(lang, 'reservarAgora')} →</a>
        </div>
        <div className="countdown" aria-label="Contagem regressiva">
          {[
            { v: pad(d), l: t(lang, 'cdDias') },
            { v: pad(h), l: t(lang, 'cdHoras') },
            { v: pad(m), l: t(lang, 'cdMin') },
            { v: pad(s), l: t(lang, 'cdSeg') },
          ].map((c) => (
            <div className="cd" key={c.l}>
              <b>{c.v}</b>
              <span>{c.l}</span>
            </div>
          ))}
        </div>
      </div>
    </section>
  );
}

export default function App() {
  const [lang, setLangEstado] = useState<Lang>(() => (lerIdiomaSalvo(LANGS.map((l) => l.code)) as Lang | null) ?? 'pt');
  const setLang = useCallback((l: Lang) => { setLangEstado(l); guardarIdiomaSalvo(l); }, []);
  useEffect(() => { document.documentElement.lang = lang === 'pt' ? 'pt-BR' : lang; }, [lang]);
  const [sessao, setSessao] = useState<Sessao | null>(() => lerSessao());
  const [solido, setSolido] = useState(false);
  const [menuAberto, setMenuAberto] = useState(false);
  const [quartos, setQuartos] = useState<Quarto[]>([]);
  const [ocupacaoReal, setOcupacaoReal] = useState<number | null>(null);
  useEffect(() => { getOcupacao().then((o) => setOcupacaoReal(o.taxaOcupacao)).catch(() => undefined); }, []);
  const [equipeTotal, setEquipeTotal] = useState<number | null>(null);
  useEffect(() => { papeisEquipe().then((p) => setEquipeTotal(p.total)).catch(() => undefined); }, []);
  const [mapa, setMapa] = useState<QuartoMapa[]>([]);
  const [erroQuartos, setErroQuartos] = useState(false);

  const [checkin, setCheckin] = useState(hojeMais(2));
  const [checkout, setCheckout] = useState(hojeMais(4));
  const [hospedes, setHospedes] = useState(2);
  const [destino, setDestino] = useState<'beira' | 'serra'>('beira');

  const [authAberto, setAuthAberto] = useState(false);
  const [stayAberto, setStayAberto] = useState(false);
  const [adminAberto, setAdminAberto] = useState(false);
  /** Janela de Configurações (equipe, a partir do menu do usuário). */
  const [configAberto, setConfigAberto] = useState(false);
  /** Aba inicial de Minha estadia e dados iniciais do login, quando abertos pela assistente. */
  const [stayAba, setStayAba] = useState<'reservas' | 'extrato' | 'clube' | 'pedir' | 'cartoes' | 'prefs' | 'plano' | 'config'>('reservas');
  const [authInicial, setAuthInicial] = useState<{ email?: string; modo?: 'login' | 'cadastro' } | null>(null);
  const [booking, setBooking] = useState<{
    quarto: number;
    checkin?: string;
    checkout?: string;
    nome?: string;
    reservaPronta?: Reserva | null;
    abaPagamento?: 'resumo' | 'cartao' | 'pix';
    viaAssistente?: boolean;
  } | null>(null);
  /** Reserva paga no modal quando a reserva veio da conversa com a
   *  assistente — a assistente confirma no chat (código, chave, pontos). */
  const [reservaPagaAssistente, setReservaPagaAssistente] = useState<Reserva | null>(null);
  const [checkinReserva, setCheckinReserva] = useState<Reserva | null>(null);
  const [checkoutReserva, setCheckoutReserva] = useState<Reserva | null>(null);
  const [tour, setTour] = useState<{ numero: number; tipo: string } | null>(null);
  /** Consulta pública por código + e-mail (história 3a): sem login. */
  const [consultaAberta, setConsultaAberta] = useState(false);
  /** Chat ao vivo do hóspede (tela cheia, desenho do print de referência). */
  const [chatAberto, setChatAberto] = useState(false);
  /** Aba inicial do painel da equipe quando aberto pelo menu (ex.: Chat). */
  const [adminAbaInicial, setAdminAbaInicial] = useState<'chat' | null>(null);
  /** Canal de chat do cargo logado ('' = o cargo não atende o chat). */
  const [canalChat, setCanalChat] = useState<string | null>(null);

  const [notifs, setNotifs] = useState<Notificacao[]>([]);
  const [naoLidas, setNaoLidas] = useState(0);
  const [sinoAberto, setSinoAberto] = useState(false);
  const [menuUsuarioAberto, setMenuUsuarioAberto] = useState(false);

  /** Modo escuro: a fonte da verdade é o navegador (localStorage
   *  'imperial-tema'); ao logar, a config da conta vence e sobrescreve.
   *  O claro é o padrão — nada de detecção automática do sistema. */
  const [escuro, setEscuro] = useState<boolean>(() => lerTemaEscuro());

  /** Troca o tema na hora, fecha o menu do usuário (mesmo padrão do sino)
   *  e persiste: no navegador sempre; na conta, quando logado. */
  function alternarTema() {
    const novo = !escuro;
    setEscuro(novo);
    aplicarTemaEscuro(novo);
    setMenuUsuarioAberto(false);
    if (sessao) void salvarConfig({ modoEscuro: novo }).catch(() => undefined);
  }

  /** Acompanha o tema quando ele muda fora do cabeçalho (o checkbox de
   *  Configurações → Acessibilidade também troca o tema na hora). */
  useEffect(() => {
    const sincronizar = () => setEscuro(lerTemaEscuro());
    window.addEventListener(TEMA_MUDOU_EVENTO, sincronizar);
    return () => window.removeEventListener(TEMA_MUDOU_EVENTO, sincronizar);
  }, []);

  /** Visitante: aplica o tema guardado no navegador ao abrir o site. */
  useEffect(() => {
    aplicarTemaEscuro(lerTemaEscuro());
  }, []);

  /** Ao sair (ou excluir a conta), volta a acessibilidade ao padrão mas
   *  mantém o tema do navegador — o visitante escolheu, não o sistema. */
  function resetarAcessibilidadeVisitante() {
    aplicarAcessibilidade({ ...CONFIG_PADRAO, modoEscuro: lerTemaEscuro() });
    setEscuro(lerTemaEscuro());
  }

  const [toast, setToast] = useState('');
  const notify = useCallback((m: string) => {
    setToast(m);
    setTimeout(() => setToast(''), 4200);
  }, []);

  const [depoIdx, setDepoIdx] = useState(0); // igual ao original: começa na Mariana Costa (1/3)
  const [depoTocando, setDepoTocando] = useState(true);
  const [depoSemVideo, setDepoSemVideo] = useState(false); // clone sem o ZIP de mídia: fallback verde vertical
  const depoVideoRef = useRef<HTMLVideoElement | null>(null);
  const alternarDepo = () => {
    const v = depoVideoRef.current;
    if (!v) return;
    if (v.paused) {
      // Toque para retomar: tira a marca de pausa do usuário.
      delete v.dataset.pausadoPeloUsuario;
      v.play().catch(() => undefined);
    } else {
      // Toque para pausar: marca para o observador não retomar sozinho.
      v.dataset.pausadoPeloUsuario = '1';
      v.pause();
    }
  };
  const [galeriaFiltro, setGaleriaFiltro] = useState<GaleriaCat>('todos');
  const [galeriaAberta, setGaleriaAberta] = useState(false);
  const [planosAberto, setPlanosAberto] = useState(false);
  const [lightbox, setLightbox] = useState<number | null>(null);
  const [andarMapa, setAndarMapa] = useState(4);
  /** Aviso de status do quarto no mapa: só no hover/foco, nunca preso. */
  const [mapaAviso, setMapaAviso] = useState<number | null>(null);
  /** Plano aguardando confirmação antes de ativar (confirmação antes de agir). */
  const [planoConfirm, setPlanoConfirm] = useState<(typeof PLANOS)[number] | null>(null);
  const [ativandoPlano, setAtivandoPlano] = useState(false);
  const [quartoSelMapa, setQuartoSelMapa] = useState(402);

  /** Presença em tempo real: id de sessão por aba (só na memória da aba, sem login). */
  const presencaSessaoRef = useRef('');
  if (!presencaSessaoRef.current) {
    presencaSessaoRef.current = typeof crypto !== 'undefined' && 'randomUUID' in crypto
      ? crypto.randomUUID()
      : `sessao-${Date.now()}-${Math.random().toString(36).slice(2)}`;
  }
  const [presenca, setPresenca] = useState<Presenca>({ online: 0, porQuarto: {} });
  useEffect(() => {
    const atualizar = () => {
      if (document.hidden) return;
      // Uma chamada só: o heartbeat já devolve a presença completa.
      heartbeatPresenca(presencaSessaoRef.current, quartoSelMapa).then(setPresenca).catch(() => undefined);
    };
    atualizar();
    const timer = window.setInterval(atualizar, 30000);
    return () => window.clearInterval(timer);
  }, [quartoSelMapa]);

  useEffect(() => {
    const f = () => setSolido(window.scrollY > 40);
    window.addEventListener('scroll', f);
    f();
    return () => window.removeEventListener('scroll', f);
  }, []);

  useEffect(() => {
    listarQuartos().then((qs) => setQuartos(qs.filter((q) => q.vendavel !== false))).catch(() => setErroQuartos(true));
    mapaQuartos().then((m) => setMapa(m.filter((q) => q.vendavel !== false))).catch(() => setErroQuartos(true));
  }, []);

  const carregarNotifs = useCallback(() => {
    // Notificação é pessoal: deslogado não busca, não lista e não mostra badge.
    if (!lerSessao()) { setNotifs([]); setNaoLidas(0); return; }
    getNotificacoes()
      .then((n) => { setNotifs(n.notificacoes); setNaoLidas(n.naoLidas); })
      .catch(() => undefined);
  }, []);
  useEffect(() => {
    if (!sessao) { setNotifs([]); setNaoLidas(0); setSinoAberto(false); return; }
    carregarNotifs();
  }, [carregarNotifs, sessao]);

  useEffect(() => {
    const io = new IntersectionObserver(
      (es) => es.forEach((e) => e.isIntersecting && e.target.classList.add('visivel')),
      { threshold: 0.15 },
    );
    document.querySelectorAll('.reveal').forEach((el) => io.observe(el));
    return () => io.disconnect();
  }, [quartos, mapa]);

  // Vídeos só tocam enquanto estão visíveis na tela. Antes, hero, oferta,
  // resort e depoimento tocavam todos ao mesmo tempo desde o carregamento
  // (e mais 4 na galeria), vários a 4–13 Mbps — era isso que travava,
  // principalmente no celular. O hero continua com autoplay + preload auto
  // (é o primeiro da página); os outros usam preload="metadata" e só
  // começam quando entram na tela. O depoimento respeita o toque do
  // usuário: se ele pausou, o observador não retoma sozinho.
  useEffect(() => {
    const io = new IntersectionObserver(
      (entries) => {
        for (const entry of entries) {
          const v = entry.target as HTMLVideoElement;
          if (entry.isIntersecting) {
            if (v.dataset.pausadoPeloUsuario !== '1') void v.play().catch(() => undefined);
          } else {
            v.pause();
          }
        }
      },
      { threshold: 0.15 },
    );
    document.querySelectorAll('video[data-visivel]').forEach((el) => io.observe(el));
    return () => io.disconnect();
  }, [quartos, mapa, depoIdx, galeriaAberta, galeriaFiltro]);

  const tipos = useMemo(() => VITRINE.flatMap((v) => {
    const q = quartos.find((x) => x.tipo === v.tipo);
    return q ? [{ ...q, nome: v.nome, capacidade: v.capacidade, metragemM2: v.metragemM2, descricao: v.descricao }] : [];
  }), [quartos]);

  // Andares derivados dos quartos reais (o inventário muda — nada de
  // fixar 3/4/5): as abas acompanham os andares que existem no mapa.
  const andaresMapa = useMemo(
    () => [...new Set(mapa.map((q) => Math.floor(q.numero / 100)))].sort((a, b) => a - b),
    [mapa],
  );
  const andarEfetivo = andaresMapa.includes(andarMapa) ? andarMapa : (andaresMapa[0] ?? andarMapa);
  const mapaAndar = useMemo(
    () => mapa.filter((q) => Math.floor(q.numero / 100) === andarEfetivo),
    [mapa, andarEfetivo],
  );

  const galeriaFiltrada = useMemo(
    () => (galeriaFiltro === 'todos' ? GALERIA : GALERIA.filter((g) => g.categoria === galeriaFiltro)),
    [galeriaFiltro],
  );

  const depo = DEPOIMENTOS[depoIdx];
  const detalhe = mapa.find((q) => q.numero === quartoSelMapa) ?? mapa.find((q) => q.numero === 402);
  const noites = noitesEntre(checkin, checkout);
  // Total do mapa com o preço de cada noite vindo da API (fim de semana
  // e temporada inclusos) e o desconto do plano — igual ao cobrado.
  const [precoMapa, setPrecoMapa] = useState<{ quarto: number; ci: string; co: string; total: number } | null>(null);
  const [, setErroPrecoMapa] = useState('');
  useEffect(() => {
    if (!detalhe || checkout <= checkin) return;
    let vivo = true;
    setErroPrecoMapa('');
    precoNoites(detalhe.numero, checkin, checkout)
      .then((ns) => { if (vivo) setPrecoMapa({ quarto: detalhe.numero, ci: checkin, co: checkout, total: ns.reduce((acc, n) => acc + n.valor, 0) }); })
      .catch((e) => { if (vivo) setErroPrecoMapa(e instanceof Error ? e.message : 'Não consegui confirmar o preço.'); });
    return () => { vivo = false; };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [detalhe?.numero, checkin, checkout]);
  const precoMapaValido = precoMapa && detalhe && precoMapa.quarto === detalhe.numero && precoMapa.ci === checkin && precoMapa.co === checkout;
  const totalDiarias = precoMapaValido ? precoMapa.total : detalhe ? detalhe.diaria * noites : 0;
  const taxaPlanoMapa = sessao?.plano === 'PLUS' ? 0.2 : sessao?.plano === 'PREMIUM' ? 0.3 : sessao?.plano === 'ESSENCIAL' ? 0.1 : 0;
  const descontoPlanoMapa = Math.round(totalDiarias * taxaPlanoMapa * 100) / 100;
  const taxa = Math.round((totalDiarias - descontoPlanoMapa) * 0.1 * 100) / 100;
  const total = totalDiarias - descontoPlanoMapa + taxa;
  // Conflito de datas no quarto selecionado: as datas vêm do mapa
  // (reservaChega/reservaAte da próxima reserva FUTURA real do quarto,
  // nunca de reserva fixa — o banco nasce sem reservas). Vale para
  // qualquer quarto, não só o 402.
  const conflitoQuarto =
    detalhe !== undefined
    && detalhe.reservaChega !== '' && detalhe.reservaAte !== ''
    && checkin < detalhe.reservaAte && checkout > detalhe.reservaChega;
  // Alternativo de mesmo padrão e andar, livre nas datas escolhidas
  // (mesma regra do backend); cai para o mesmo padrão em outro andar.
  const alternativoConflito = useMemo(() => {
    if (!conflitoQuarto || !detalhe) return null;
    const livreNasDatas = (q: QuartoMapa) =>
      !q.ocupado && !(q.reservaChega !== '' && q.reservaAte !== '' && checkin < q.reservaAte && checkout > q.reservaChega);
    const mesmoTipo = mapa.filter((q) => q.numero !== detalhe.numero && q.tipo === detalhe.tipo && livreNasDatas(q));
    const mesmoAndar = mesmoTipo.filter((q) => Math.floor(q.numero / 100) === Math.floor(detalhe.numero / 100));
    const lista = [...mesmoAndar, ...mesmoTipo.filter((q) => !mesmoAndar.includes(q))].sort((a, b) => a.numero - b.numero);
    return lista[0]?.numero ?? null;
  }, [conflitoQuarto, detalhe, mapa, checkin, checkout]);

  /** Fecha todos os overlays e volta tema/idioma ao padrão do visitante:
   *  nada do usuário anterior fica na tela (computador compartilhado). */
  const fecharTudoELimpar = useCallback(() => {
    setAdminAberto(false); setStayAberto(false); setConfigAberto(false);
    setChatAberto(false); setAuthAberto(false); setBooking(null);
    setCheckinReserva(null); setCheckoutReserva(null); setTour(null);
    setConsultaAberta(false); setGaleriaAberta(false); setPlanosAberto(false);
    setLightbox(null); setSinoAberto(false); setMenuUsuarioAberto(false);
    setMenuAberto(false); setPlanoConfirm(null);
    setNotifs([]); setNaoLidas(0); setCanalChat(null);
    aplicarAcessibilidade(CONFIG_PADRAO);
    setEscuro(false);
    setLang((lerIdiomaSalvo(LANGS.map((l) => l.code)) as Lang | null) ?? 'pt');
  }, [setLang]);

  async function sair() {
    if (sessao) await logout(sessao.token);
    guardarSessao(null);
    setSessao(null);
    fecharTudoELimpar();
    notify('Você saiu. Até logo!');
  }

  // 401 em qualquer chamada: logout limpo + aviso (api.ts dispara o evento).
  useEffect(() => {
    const aoExpirar = () => {
      setSessao(null);
      fecharTudoELimpar();
      notify('Sua sessão expirou. Entre novamente para continuar.');
      setAuthAberto(true);
    };
    window.addEventListener(SESSAO_EXPIRADA_EVENTO, aoExpirar);
    return () => window.removeEventListener(SESSAO_EXPIRADA_EVENTO, aoExpirar);
  }, [fecharTudoELimpar]); // eslint-disable-line react-hooks/exhaustive-deps

  /** Abre Configurações: hóspede vai para a aba de "Minha estadia",
   *  equipe abre a janela própria pelo menu do usuário. */
  function abrirConfig() {
    if (!sessao) { setAuthAberto(true); return; }
    if (ehHospede(sessao)) { setStayAba('config'); setStayAberto(true); }
    else setConfigAberto(true);
  }

  /** Canal de chat do cargo logado: decide se o menu mostra "Chat ao vivo". */
  useEffect(() => {
    if (!sessao || ehHospede(sessao)) { setCanalChat(null); return; }
    meuCanalChat().then((r) => setCanalChat(r.canal || null)).catch(() => setCanalChat(null));
  }, [sessao]);

  /** Abre o Chat ao vivo: hóspede vai para a tela do chat; equipe vai para
   *  a aba Chat do painel (só quem tem canal); sem login, pede login. */
  function abrirChat() {
    if (!sessao) { notify(t(lang, 'chatSemLogin')); setAuthAberto(true); return; }
    if (ehHospede(sessao)) { setChatAberto(true); return; }
    if (canalChat) { setAdminAbaInicial('chat'); setAdminAberto(true); }
  }

  /** Acessibilidade da conta (fonte, contraste, animações, idioma, tema):
   *  aplica quando a sessão muda; sem sessão, vale o tema do navegador. */
  useEffect(() => {
    if (!sessao) { resetarAcessibilidadeVisitante(); return; }
    getConta().then((c) => {
      aplicarAcessibilidade(c.config);
      setEscuro(!!c.config?.modoEscuro);
      if (c.config?.idioma) setLang(c.config.idioma as Lang);
      // Plano/pontos da sessão sempre iguais aos da conta.
      setSessao((atual) => (atual && (atual.plano !== (c.plano ?? null) || atual.pontos !== c.pontos)
        ? { ...atual, plano: c.plano ?? null, pontos: c.pontos }
        : atual));
    }).catch(() => undefined);
  }, [sessao]); // eslint-disable-line react-hooks/exhaustive-deps

  const recarregarMapa = () => mapaQuartos().then((m) => { setMapa(m.filter((q) => q.vendavel !== false)); setErroQuartos(false); }).catch(() => setErroQuartos(true));
  const fecharMenu = () => setMenuAberto(false);

  // Reservar exige login de hóspede (o servidor também bloqueia com 401):
  // visitante vê a tela de login, e cargo da equipe vê o aviso — mesmo
  // padrão de "Minha estadia" e dos planos.
  function abrirReserva(quarto: number) {
    if (!sessao) { notify(t(lang, 'loginParaReservar')); setAuthAberto(true); return; }
    if (!ehHospede(sessao)) { notify(t(lang, 'reservarSoHospede')); return; }
    setBooking({ quarto });
  }

  // Overlays não empilham: abrir um fecha os outros (o lightbox é filho da
  // galeria — Escape fecha ele primeiro e volta para a galeria).
  function abrirGaleria() { setTour(null); setLightbox(null); setPlanosAberto(false); setGaleriaAberta(true); }
  function abrirPlanos() { setTour(null); setLightbox(null); setGaleriaAberta(false); setPlanosAberto(true); }
  function abrirTour(numero: number, tipo: string) { setLightbox(null); setGaleriaAberta(false); setPlanosAberto(false); setTour({ numero, tipo }); }

  // Escape fecha só o overlay do topo.
  useEffect(() => {
    const aoTeclar = (e: KeyboardEvent) => {
      if (e.key !== 'Escape') return;
      if (planoConfirm) setPlanoConfirm(null);
      else if (lightbox !== null) setLightbox(null);
      else if (tour) setTour(null);
      else if (galeriaAberta) setGaleriaAberta(false);
      else if (planosAberto) setPlanosAberto(false);
      else if (sinoAberto) setSinoAberto(false);
      else if (menuUsuarioAberto) setMenuUsuarioAberto(false);
    };
    window.addEventListener('keydown', aoTeclar);
    return () => window.removeEventListener('keydown', aoTeclar);
  }, [planoConfirm, lightbox, tour, galeriaAberta, planosAberto, sinoAberto, menuUsuarioAberto]);

  // Números coerentes: diária média = média real das diárias do mapa;
  // RevPAR = diária média × ocupação real (nunca fixo com 0%).
  const diariaMedia = mapa.length ? mapa.reduce((acc, q) => acc + q.diaria, 0) / mapa.length : null;
  const revpar = diariaMedia !== null && ocupacaoReal !== null ? diariaMedia * (ocupacaoReal / 100) : null;

  return (
    <>
      <header className={`topo${solido ? ' solido' : ' transparente'}`}>
        <a className="brand" href="#inicio">
          <Coroa />
          <span className="bn"><b>Imperial Palace</b><span>Hotels &amp; Resorts</span></span>
        </a>
        <nav className={menuAberto ? 'aberto' : ''}>
          <a href="#inicio" onClick={fecharMenu}>{t(lang, 'inicio')}</a>
          <a href="#quartos" onClick={fecharMenu}>{t(lang, 'quartos')}</a>
          <a href="#experiencias" onClick={fecharMenu}>{t(lang, 'experiencias')}</a>
          <a href="#galeria" onClick={(e) => { e.preventDefault(); fecharMenu(); abrirGaleria(); }}>{t(lang, 'galeria')}</a>
          <a href="#planos" onClick={(e) => { e.preventDefault(); fecharMenu(); abrirPlanos(); }}>{t(lang, 'planos')}</a>
          <a href="#mapa" onClick={fecharMenu}>{t(lang, 'mapa')}</a>
          <a href="#vantagens" onClick={fecharMenu}>{t(lang, 'sobre')}</a>
          <a href="#contato" onClick={fecharMenu}>{t(lang, 'contato')}</a>
          {sessao && ehHospede(sessao) && (
            <a className="so-mobile" onClick={() => { fecharMenu(); setStayAberto(true); }}><IconeMenu id="estadia" />{t(lang, 'minhaEstadia')}</a>
          )}
          {(!sessao || ehHospede(sessao) || canalChat) && (
            <a className="so-mobile" onClick={() => { fecharMenu(); abrirChat(); }}><IconeMenu id="chat" />{t(lang, 'chatAoVivo')}</a>
          )}
          {sessao && (
            <a className="so-mobile" onClick={() => { fecharMenu(); abrirConfig(); }}><IconeMenu id="config" />{t(lang, 'configuracoes')}</a>
          )}
          <a className="so-mobile" onClick={() => { fecharMenu(); setConsultaAberta(true); }}><IconeMenu id="consultar" />{t(lang, 'consultarReserva')}</a>
          {sessao && !ehHospede(sessao) && (
            <a className="so-mobile" onClick={() => { fecharMenu(); setAdminAberto(true); }}><IconeMenu id="admin" />{t(lang, 'areaAdmin')}</a>
          )}
          {sessao ? (
            <a className="so-mobile" onClick={() => { fecharMenu(); void sair(); }}><IconeMenu id="sair" />{t(lang, 'sair')}</a>
          ) : (
            <a className="so-mobile" onClick={() => { fecharMenu(); setAuthAberto(true); }}>{t(lang, 'entrar')}</a>
          )}
        </nav>
        <div className="topo-acoes">
          <select className="lang-sel" value={lang} onChange={(e) => setLang(e.target.value as Lang)} aria-label="Idioma">
            {LANGS.map((l) => <option key={l.code} value={l.code}>{l.label}</option>)}
          </select>
          <button
            className="tema-btn"
            aria-label={escuro ? t(lang, 'temaAlternarParaClaro') : t(lang, 'temaAlternarParaEscuro')}
            title={escuro ? t(lang, 'temaAlternarParaClaro') : t(lang, 'temaAlternarParaEscuro')}
            onClick={alternarTema}
          >
            {escuro ? (<svg width="21" height="21" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><circle cx="12" cy="12" r="4" /><path d="M12 2v2M12 20v2M4.93 4.93l1.41 1.41M17.66 17.66l1.41 1.41M2 12h2M20 12h2M6.34 17.66l-1.41 1.41M19.07 4.93l-1.41 1.41" /></svg>) : (<svg width="21" height="21" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><path d="M21 12.79A9 9 0 1 1 11.21 3 7 7 0 0 0 21 12.79Z" /></svg>)}
          </button>
          {presenca.online > 0 && (
            <span className="presenca-selo" aria-label={`${presenca.online} ${t(lang, 'presencaOnline')}`}>
              <i className="presenca-bolinha" />
              <b>{presenca.online}</b>
              <span>{t(lang, 'presencaOnline')}</span>
            </span>
          )}
          <button
            className="sino"
            aria-label={sessao && naoLidas > 0 ? `${t(lang, 'notificacoes')} — ${naoLidas}` : t(lang, 'notificacoes')}
            onClick={() => {
              if (!sessao) { notify('Entre para ver suas notificações.'); setAuthAberto(true); return; }
              setMenuUsuarioAberto(false); setSinoAberto((v) => !v); if (!sinoAberto) carregarNotifs();
            }}
          >
            <svg width="23" height="23" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><path d="M18 8a6 6 0 0 0-12 0c0 7-3 9-3 9h18s-3-2-3-9" /><path d="M13.7 21a2 2 0 0 1-3.4 0" /></svg>
            {sessao && naoLidas > 0 && <span className="bolinha">{naoLidas}</span>}
          </button>
          {sessao ? (
            <div className="menu-usuario">
              <button
                className="user-chip"
                aria-haspopup="menu"
                aria-expanded={menuUsuarioAberto}
                onClick={() => { setSinoAberto(false); setMenuUsuarioAberto((v) => !v); }}
              >
                {sessao.foto ? <img className="user-chip-foto" src={sessao.foto} alt="" /> : null}
                <span className="who"><b>{sessao.nome.split(' ')[0]}</b>{sessao.cargo && sessao.cargo.toLowerCase() !== sessao.nome.split(' ')[0].toLowerCase() && <span>{sessao.cargo}</span>}</span>
                <span className="user-chip-seta" aria-hidden="true">▾</span>
              </button>
              {menuUsuarioAberto && (
                <>
                  <button className="menu-fundo" aria-hidden="true" tabIndex={-1} onClick={() => setMenuUsuarioAberto(false)} />
                  <div className="menu-usuario-painel" role="menu">
                    {ehHospede(sessao) ? (
                      <button role="menuitem" style={{ alignItems: 'center' }} onClick={() => { setMenuUsuarioAberto(false); setStayAberto(true); }}><IconeMenu id="estadia" />{t(lang, 'minhaEstadia')}</button>
                    ) : (
                      <button role="menuitem" style={{ alignItems: 'center' }} onClick={() => { setMenuUsuarioAberto(false); setAdminAberto(true); }}><IconeMenu id="admin" />{t(lang, 'areaAdmin')}</button>
                    )}
                    {(ehHospede(sessao) || canalChat) && (
                      <button role="menuitem" style={{ alignItems: 'center' }} onClick={() => { setMenuUsuarioAberto(false); abrirChat(); }}><IconeMenu id="chat" />{t(lang, 'chatAoVivo')}</button>
                    )}
                    <button role="menuitem" style={{ alignItems: 'center' }} onClick={() => { setMenuUsuarioAberto(false); setConsultaAberta(true); }}><IconeMenu id="consultar" />{t(lang, 'consultarReserva')}</button>
                    <button role="menuitem" style={{ alignItems: 'center' }} onClick={() => { setMenuUsuarioAberto(false); abrirConfig(); }}><IconeMenu id="config" />{t(lang, 'configuracoes')}</button>
                    <button role="menuitem" className="sair" style={{ alignItems: 'center' }} onClick={() => { setMenuUsuarioAberto(false); void sair(); }}><IconeMenu id="sair" />{t(lang, 'sair')}</button>
                  </div>
                </>
              )}
            </div>
          ) : (
            <button className="btn btn-ghost btn-sm" onClick={() => setAuthAberto(true)}>
              {t(lang, 'entrar')}
            </button>
          )}
          <a className="btn btn-gold btn-sm book" href="#mapa">{t(lang, 'reservarBtn')} →</a>
          <button className="menu-btn" aria-label="Abrir menu" onClick={() => setMenuAberto((v) => !v)}><svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" aria-hidden="true"><path d="M4 7h16M4 12h16M4 17h16" /></svg></button>
        </div>
        {sessao && sinoAberto && (
          <>
          <button className="menu-fundo" aria-hidden="true" tabIndex={-1} onClick={() => setSinoAberto(false)} />
          <div className="sino-painel" style={{ zIndex: 85 }}>
            <header>
              <h3>{t(lang, 'notificacoes')}</h3>
              <button
                onClick={async () => {
                  try {
                    await marcarNotificacoesLidas();
                    setNaoLidas(0);
                    setNotifs((ns) => ns.map((n) => ({ ...n, lida: true })));
                  } catch (e) {
                    notify(e instanceof Error ? e.message : 'Não consegui marcar as notificações como lidas.');
                  }
                }}
              >
                {t(lang, 'marcarLidas')}
              </button>
            </header>
            <div style={{ maxHeight: 380, overflowY: 'auto' }}>
              {notifs.length === 0 && <p className="muted" style={{ padding: '1rem' }}>{t(lang, 'nenhumaNotif')}</p>}
              {notifs.map((n) => (
                <div key={n.id} className={`notif${n.lida ? '' : ' nao-lida'}`}>
                  <small>{n.tipo}</small>
                  <b>{n.titulo}</b>
                  <p>{n.mensagem}</p>
                </div>
              ))}
            </div>
          </div>
          </>
        )}
      </header>

      {/* HERO */}
      <section className="hero" id="inicio">
        <video className="hero-video" src={VIDEO.hero} poster={IMG.img1} data-visivel autoPlay muted loop playsInline preload="auto" onError={(e) => { e.currentTarget.style.display = 'none'; }} aria-label="Vídeo da vila do Imperial Palace com piscina infinita sobre o penhasco, ao pôr do sol sobre o mar, passando sem parar" />
        <div className="hero-shade" />
        <div className="hero-conteudo reveal">
          <p className="kicker">{t(lang, 'heroKicker')}</p>
          <h1>
            {t(lang, 'heroTituloA')} <em>{t(lang, 'heroTituloB')}</em>
          </h1>
          <p className="hero-sub">{t(lang, 'heroSub')}</p>
          <form
            className="booking-bar"
            onSubmit={(e) => {
              e.preventDefault();
              if (checkin < hojeMais(0)) { notify('O check-in não pode ser no passado.'); return; }
              if (checkout <= checkin) { notify('O check-out precisa ser depois do check-in (mínimo de 1 diária).'); return; }
              // Busca de verdade: quartos livres nas datas, com capacidade
              // para os hóspedes, sem manutenção/limpeza/conflito.
              const livres = mapa.filter((q) => !q.ocupado && !q.emLimpeza && !q.emManutencao
                && q.capacidade >= hospedes
                && !(q.reservaChega && q.reservaAte && checkin < q.reservaAte && checkout > q.reservaChega));
              document.querySelector('#mapa')?.scrollIntoView({ behavior: 'smooth' });
              if (livres.length === 0) {
                notify(`Nenhum quarto livre para ${hospedes} hóspede(s) nessas datas. Tente outras datas.`);
                return;
              }
              const escolhido = [...livres].sort((a, b) => a.diaria - b.diaria)[0];
              setQuartoSelMapa(escolhido.numero);
              setAndarMapa(Math.floor(escolhido.numero / 100));
              notify(`${livres.length} quarto(s) livre(s) nessas datas — o ${escolhido.numero} está selecionado no mapa.`);
            }}
          >
            <label>
              <span className="bb-label"><svg width="13" height="13" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><path d="M20 10c0 6-8 12-8 12s-8-6-8-12a8 8 0 0 1 16 0Z" /><circle cx="12" cy="10" r="3" /></svg>{t(lang, 'destino')}</span>
              <select value={destino} onChange={(e) => setDestino(e.target.value as 'beira' | 'serra')}>
                <option value="beira">{t(lang, 'destinoBeiraMar')}</option>
                <option value="serra">{t(lang, 'destinoSerra')}</option>
              </select>
            </label>
            <label>
              <span className="bb-label"><svg width="13" height="13" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><rect x="3" y="4" width="18" height="18" rx="2" /><path d="M16 2v4M8 2v4M3 10h18" /></svg>{t(lang, 'checkin')}</span>
              <span className="data-br"><span aria-hidden="true">{fmtDataBR(checkin)}</span><input type="date" lang="pt-BR" aria-label={t(lang, 'checkin')} value={checkin} min={hojeMais(0)} onChange={(e) => setCheckin(e.target.value)} required /></span>
            </label>
            <label>
              <span className="bb-label"><svg width="13" height="13" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><rect x="3" y="4" width="18" height="18" rx="2" /><path d="M16 2v4M8 2v4M3 10h18" /></svg>{t(lang, 'checkout')}</span>
              <span className="data-br"><span aria-hidden="true">{fmtDataBR(checkout)}</span><input type="date" lang="pt-BR" aria-label={t(lang, 'checkout')} value={checkout} min={hojeMais(1)} onChange={(e) => setCheckout(e.target.value)} required /></span>
            </label>
            <label>
              <span className="bb-label"><svg width="13" height="13" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><path d="M17 21v-2a4 4 0 0 0-4-4H5a4 4 0 0 0-4 4v2" /><circle cx="9" cy="7" r="4" /><path d="M23 21v-2a4 4 0 0 0-3-3.87M16 3.13a4 4 0 0 1 0 7.75" /></svg>{t(lang, 'hospedes')}</span>
              <select value={hospedes} onChange={(e) => setHospedes(+e.target.value)}>
                {[1, 2, 3, 4, 5, 6].map((n) => (
                  <option key={n} value={n}>{n} {n === 1 ? t(lang, 'adulto') : t(lang, 'adultos')}</option>
                ))}
              </select>
            </label>
            <button type="submit" className="btn btn-gold">{t(lang, 'buscarQuartos')} →</button>
          </form>
        </div>
      </section>

      {/* TRUST BAR */}
      <div className="trustbar">
        <div className="trust-grid">
          {[
            { t: 'trust1T', s: 'trust1S', ico: (<svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><path d="M2 4v16" /><path d="M2 8h18a2 2 0 0 1 2 2v10" /><path d="M2 17h20" /><path d="M6 8v9" /></svg>) },
            { t: 'trust2T', s: 'trust2S', ico: (<svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><path d="M19 14c1.49-1.46 3-3.21 3-5.5A5.5 5.5 0 0 0 16.5 3c-1.76 0-3 .5-4.5 2-1.5-1.5-2.74-2-4.5-2A5.5 5.5 0 0 0 2 8.5c0 2.3 1.5 4.05 3 5.5l7 7Z" /></svg>) },
            { t: 'trust3T', s: 'trust3S', ico: (<svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><path d="M3 2v7c0 1.1.9 2 2 2h4a2 2 0 0 0 2-2V2" /><path d="M7 2v20" /><path d="M21 15V2a5 5 0 0 0-5 5v6c0 1.1.9 2 2 2h3Zm0 0v7" /></svg>) },
            { t: 'trust4T', s: 'trust4S', ico: (<svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><path d="M20 10c0 6-8 12-8 12s-8-6-8-12a8 8 0 0 1 16 0Z" /><circle cx="12" cy="10" r="3" /></svg>) },
            { t: 'trust5T', s: 'trust5S', ico: (<svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><path d="M20 13c0 5-3.5 7.5-7.66 8.95a1 1 0 0 1-.67-.01C7.5 20.5 4 18 4 13V6a1 1 0 0 1 1-1c2 0 4.5-1.2 6.24-2.72a1.17 1.17 0 0 1 1.52 0C14.51 3.81 17 5 19 5a1 1 0 0 1 1 1z" /></svg>) },
          ].map((it) => (
            <div className="trust-item" key={it.t}>
              <span className="trust-ico">{it.ico}</span>
              <div>
                <b>{t(lang, it.t)}</b>
                <span>{t(lang, it.s)}</span>
              </div>
            </div>
          ))}
        </div>
      </div>

      {/* QUARTOS */}
      <section className="secao faixa quartos-bg" id="quartos">
        <div className="interno">
          <p className="kicker">{t(lang, 'quartosKicker')}</p>
          <h2>{t(lang, 'quartosTituloA')} <em>{t(lang, 'quartosTituloB')}</em></h2>
          <p className="secao-sub">{t(lang, 'quartosIntro')}</p>
          <a className="btn btn-outline" href="#mapa">{t(lang, 'verTodos')}</a>
          {erroQuartos && (
            <p className="msg erro" role="alert">
              {t(lang, 'erroCarregar')}{' '}
              <button type="button" className="link-btn" onClick={() => { setErroQuartos(false); listarQuartos().then((qs) => setQuartos(qs.filter((q) => q.vendavel !== false))).catch(() => setErroQuartos(true)); mapaQuartos().then((m) => setMapa(m.filter((q) => q.vendavel !== false))).catch(() => setErroQuartos(true)); }}>{t(lang, 'tentarDeNovo')}</button>
            </p>
          )}
          <div className="grade-quartos" style={{ marginTop: '1.6rem' }}>
            {tipos.map((q) => (
              <article key={q.tipo} className="quarto-card">
                {FOTO_TIPO[q.tipo] ? (
                  <img src={FOTO_TIPO[q.tipo]} alt={q.nome} loading="lazy" />
                ) : null}
                <div className="corpo">
                  <h3>{q.nome}</h3>
                  <p className="muted specs">{q.capacidade} hóspedes · {CAMA_TIPO[q.tipo] ?? ''} · {q.metragemM2} m²</p>
                  <p className="muted">{q.descricao}</p>
                  <p className="preco">
                    {q.descontoPercentual ? (
                      <>
                        <s className="muted" style={{ fontSize: '.85rem' }}>{BRL(q.diaria)}</s>{' '}
                        {BRL(q.diariaEfetiva ?? q.diaria)} <small>{t(lang, 'porNoite')}</small>
                      </>
                    ) : (
                      <>{BRL(q.diaria)} <small>{t(lang, 'porNoite')}</small></>
                    )}
                  </p>
                  <div className="linha">
                    <button
                      className="btn btn-outline btn-sm"
                      aria-label={`Tour 360° — ${q.nome}`}
                      onClick={() => abrirTour(q.numero, q.tipo)}
                    >
                      {t(lang, 'tour360')}
                    </button>
                    <button
                      className="gobtn"
                      aria-label={`${q.nome} — ${t(lang, 'mapa')}`}
                      onClick={() => {
                        setQuartoSelMapa(q.numero);
                        setAndarMapa(Math.floor(q.numero / 100));
                        document.querySelector('#mapa')?.scrollIntoView({ behavior: 'smooth' });
                      }}
                    >
                      →
                    </button>
                  </div>
                </div>
              </article>
            ))}
            {tipos.length === 0 && !erroQuartos && <p className="muted">{t(lang, 'carregando')}</p>}
          </div>
          <div className="stay-facts">
            <div className="fact"><b>{tipos.length || 4}</b><span>categorias de quartos e suítes{tipos.length ? `, de ${Math.min(...tipos.map((q) => q.metragemM2))} m² a ${Math.max(...tipos.map((q) => q.metragemM2))} m²` : ''}</span></div>
            <div className="fact"><b>{tipos.length ? BRL(Math.min(...tipos.map((q) => q.diariaEfetiva ?? q.diaria))) : '–'}</b><span>diária inicial{tipos.length ? ` — até ${BRL(Math.max(...tipos.map((q) => q.diariaEfetiva ?? q.diaria)))} na categoria mais alta` : ''}</span></div>
            <div className="fact"><b>{tipos.length ? Math.max(...tipos.map((q) => q.capacidade)) : 5}</b><span>hóspedes na maior suíte, para grupos e famílias</span></div>
          </div>
        </div>
      </section>

      {/* MAPA DO ANDAR */}
      <section className="secao faixa mapa-bg" id="mapa">
        <div className="interno">
          <p className="kicker">{t(lang, 'mapaKicker')}</p>
          <h2>{t(lang, 'mapaTituloA')} <em>{t(lang, 'mapaTituloB')}</em></h2>
          <p className="secao-sub">{t(lang, 'mapaSub')}</p>
          <div className="mapa-layout">
            <div>
              <div className="tabs">
                {(andaresMapa.length > 0 ? andaresMapa : [3, 4, 5]).map((a) => (
                  <button key={a} className={`tab${andarEfetivo === a ? ' ativo' : ''}`} onClick={() => { setAndarMapa(a); const doAndar = mapa.filter((q) => Math.floor(q.numero / 100) === a); const alvo = doAndar.find((q) => !q.ocupado && !q.emLimpeza && !q.emManutencao) ?? doAndar[0]; if (alvo) setQuartoSelMapa(alvo.numero); }}>
                    {a}º {t(lang, 'andar')}
                  </button>
                ))}
              </div>
              <div className="legenda">
                <span><i className="lg livre" />{t(lang, 'legendaLivre')}</span>
                <span><i className="lg ocupado" />{t(lang, 'legendaOcupado')}</span>
                <span><i className="lg selecionado" />{t(lang, 'legendaSelecionado')}</span>
                <span><i className="lg limpeza" />{t(lang, 'legendaLimpeza')}</span>
                <span><i className="lg manutencao" />{t(lang, 'manutencao')}</span>
              </div>
              <div className="mapa-card">
                <div className="poolband">{t(lang, 'piscinaBand')}</div>
                <div className="mapa-grade">
                  {mapaAndar.map((q) => (
                    <div
                      key={q.numero}
                      style={{ position: 'relative' }}
                      tabIndex={q.ocupado || q.emLimpeza || q.emManutencao ? 0 : -1}
                      aria-label={q.emManutencao ? t(lang, 'quartoEmManutencao') : q.emLimpeza ? t(lang, 'quartoEmLimpeza') : q.ocupado ? t(lang, 'quartoOcupado') : undefined}
                      onMouseEnter={() => setMapaAviso(q.numero)}
                      onMouseLeave={() => setMapaAviso((v) => (v === q.numero ? null : v))}
                      onFocus={() => setMapaAviso(q.numero)}
                      onBlur={() => setMapaAviso((v) => (v === q.numero ? null : v))}
                    >
                      <button
                        type="button"
                        className={`mapa-quarto${q.ocupado ? ' ocupado' : ''}${q.emLimpeza ? ' limpeza' : ''}${q.emManutencao ? ' manutencao' : ''}${quartoSelMapa === q.numero ? ' selecionado' : ''}`}
                        disabled={q.ocupado || q.emLimpeza || q.emManutencao}
                        onClick={() => setQuartoSelMapa(q.numero)}
                      >
                        <strong>{q.numero}</strong>
                        <small>{q.tipo}</small>
                        <small>
                          {q.descontoPercentual ? <s className="muted">{BRL(q.diariaBase ?? q.diaria)}</s> : null}{' '}
                          {BRL(q.diaria)}/noite
                        </small>
                        {(presenca.porQuarto[q.numero] ?? 0) > 0 && (
                          <small className="presenca-quarto"><Olho tamanho={13} /> {presenca.porQuarto[q.numero]}</small>
                        )}
                        {q.emManutencao
                          ? <small><span className="pill-manutencao">{t(lang, 'manutencao')}</span></small>
                          : q.emLimpeza
                            ? <small><span className="pill-limpeza">{t(lang, 'legendaLimpeza')}</span></small>
                            : q.ocupado
                              ? <small><span className="pill-ocupado">{t(lang, 'legendaOcupado')}</span></small>
                              : q.reservaChega
                                ? <small><span className="pill-chega">{t(lang, 'reservaChega')} {fmtData(q.reservaChega)}</span></small>
                                : <small>{t(lang, 'livre')}</small>}
                      </button>
                      {mapaAviso === q.numero && (q.emManutencao || q.emLimpeza || q.ocupado) && (
                        <div
                          role="tooltip"
                          style={{
                            position: 'absolute', left: 0, right: 0, top: 'calc(100% + 4px)', zIndex: 5,
                            display: 'flex', alignItems: 'center', gap: '.45rem',
                            background: '#0e3b2e', border: '1px solid #c9a227', color: '#f5eeda',
                            borderRadius: 10, padding: '.55rem .8rem', fontSize: '.85rem', fontWeight: 600,
                            boxShadow: '0 10px 24px rgba(6,35,27,.35)', pointerEvents: 'none',
                          }}
                        >
                          <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="#e9c886" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><path d="M18 8a6 6 0 0 0-12 0c0 7-3 9-3 9h18s-3-2-3-9" /><path d="M13.7 21a2 2 0 0 1-3.4 0" /></svg>
                          {q.emManutencao ? t(lang, 'quartoEmManutencao') : q.emLimpeza ? t(lang, 'quartoEmLimpeza') : t(lang, 'quartoOcupado')}
                        </div>
                      )}
                    </div>
                  ))}
                </div>
              </div>
              <p className="mapa-nota">{t(lang, 'mapaNota')}</p>
              <div className="mapfill">
                <h4>{t(lang, 'mapfillT')}</h4>
                <ul>
                  <li>{t(lang, 'mapfill1')}</li>
                  <li>{t(lang, 'mapfill2')}</li>
                  <li>{t(lang, 'mapfill3')}</li>
                </ul>
              </div>
            </div>
            <aside className="detail" id="detail">
              {detalhe && (
                <>
                  <div className="detail-foto" key={detalhe.numero}><span aria-hidden="true">{detalhe.nome}</span><img src={detalhe.foto} alt={detalhe.nome} loading="lazy" onError={(e) => { e.currentTarget.style.display = 'none'; }} /></div>
                  <div className="detail-corpo">
                    <p className="kicker">{Math.floor(detalhe.numero / 100)}º {t(lang, 'andar')} · {detalhe.vista === 'Piscina' ? 'Vista piscina' : detalhe.vista}</p>
                    <h3>Quarto {detalhe.numero} — {detalhe.nome}</h3>
                    {detalhe.emLimpeza && (
                      <div className="warnbox">
                        <b>{t(lang, 'quartoEmLimpeza')}</b>
                        <p>{t(lang, 'quartoEmLimpezaDetalhe')}</p>
                      </div>
                    )}
                    {detalhe.emManutencao && (
                      <div className="warnbox">
                        <b>{t(lang, 'quartoEmManutencao')}</b>
                        <p>{t(lang, 'quartoEmManutencaoDetalhe')}</p>
                      </div>
                    )}
                    {detalhe.descontoPercentual ? (
                      <p className="muted">
                        {t(lang, 'descontoAplicado').replace('{n}', String(detalhe.descontoPercentual))} —{' '}
                        <s>{BRL(detalhe.diariaBase ?? detalhe.diaria)}</s> {BRL(detalhe.diaria)}/noite
                      </p>
                    ) : null}
                    {(presenca.porQuarto[detalhe.numero] ?? 0) > 0 && (
                      <p className="presenca-detalhe">
                        <Olho /> {t(lang, presenca.porQuarto[detalhe.numero] === 1 ? 'vendoQuarto1' : 'vendoQuartoN').replace('{n}', String(presenca.porQuarto[detalhe.numero]))}
                      </p>
                    )}
                    <p className="muted">{CAMA_TIPO[detalhe.tipo] ?? ''} · {detalhe.capacidade} hóspedes · {detalhe.metragemM2} m² · {detalhe.descricao}</p>
                    <div className="detail-datas">
                      <label>
                        <span>{t(lang, 'checkin')}</span>
                        <span className="data-br detail-data"><span aria-hidden="true">{fmtDataBR(checkin)}</span><input type="date" lang="pt-BR" aria-label={t(lang, 'checkin')} value={checkin} min={hojeMais(0)} onChange={(e) => setCheckin(e.target.value)} /></span>
                      </label>
                      <label>
                        <span>{t(lang, 'checkout')}</span>
                        <span className="data-br detail-data"><span aria-hidden="true">{fmtDataBR(checkout)}</span><input type="date" lang="pt-BR" aria-label={t(lang, 'checkout')} value={checkout} min={hojeMais(1)} onChange={(e) => setCheckout(e.target.value)} /></span>
                      </label>
                    </div>
                    {conflitoQuarto && (
                      <div className="warnbox">
                        <b>Conflito de datas neste quarto.</b>
                        <p>O {detalhe.numero} já foi vendido a partir de {detalhe.reservaChega ? fmtData(detalhe.reservaChega) : ''} para outro hóspede.{alternativoConflito ? ` O ${alternativoConflito}, do mesmo padrão, está livre nas suas datas.` : ' Não há outro quarto do mesmo padrão livre nessas datas.'}</p>
                        {alternativoConflito && <button className="btn btn-gold btn-sm" onClick={() => setQuartoSelMapa(alternativoConflito)}>Mudar para o {alternativoConflito}</button>}
                      </div>
                    )}
                    <div className="totais">
                      <div><span>{t(lang, 'diariaX').replace('{n}', String(noites)).replace('(s)', noites === 1 ? '' : 's')}</span><b>{BRL(totalDiarias)}</b></div>
                      <div><span>{t(lang, 'taxaServico')} (10%)</span><b>{BRL(taxa)}</b></div>
                      <div className="total"><span>{t(lang, 'totalEstadiaMapa')}</span><b>{BRL(total)}</b></div>
                    </div>
                    <div className="linha">
                      <button className="btn btn-outline" onClick={() => abrirTour(detalhe.numero, detalhe.tipo)}>{t(lang, 'ver360')}</button>
                    </div>
                    <button
                      className="btn btn-gold btn-block"
                      onClick={() => abrirReserva(detalhe.numero)}
                      style={{ marginTop: '.6rem' }}
                      disabled={detalhe.emLimpeza || detalhe.emManutencao || detalhe.ocupado || conflitoQuarto}
                    >
                      {t(lang, 'reservarQuarto').replace('{n}', String(detalhe.numero))}
                    </button>
                    <p className="muted" style={{ marginTop: '.6rem' }}>{t(lang, 'travaNota')}</p>
                  </div>
                </>
              )}
            </aside>
          </div>
          <div className="mapstrip">
            <div><b>{t(lang, 'mapstrip1T')}</b><p>{t(lang, 'mapstrip1S')}</p></div>
            <div><b>{t(lang, 'mapstrip2T')}</b><p>{t(lang, 'mapstrip2S')}</p></div>
            <div><b>{t(lang, 'mapstrip3T')}</b><p>{t(lang, 'mapstrip3S')}</p></div>
          </div>
        </div>
      </section>

      {/* EXPERIÊNCIAS — resort à esquerda + 4 cartões em 2×2 (imagem 2 do Fabiano) */}
      <section className="secao faixa exp-bg" id="experiencias">
        <div className="interno">
          <div className="exp-grid">
            <div className="exp-photo">
              <video src={VIDEO.resort} poster={IMG.img5} data-visivel muted loop playsInline preload="metadata" aria-label="Vídeo aéreo do resort à beira-mar, com o mar turquesa em movimento contínuo" />
              <div className="exp-overlay">
                <p className="kicker" style={{ color: '#ffd9a0' }}>{t(lang, 'expKicker')}</p>
                <h2>{t(lang, 'expTitulo')}</h2>
                <p>{t(lang, 'expTexto')}</p>
                <p className="exp-local">{t(lang, 'expLocal')}</p>
                <a className="btn btn-branco" href="#mapa">{t(lang, 'expBotao')}</a>
              </div>
            </div>
            <div>
              <div className="exp-head">
                <h2>{t(lang, 'expTitulo2')}</h2>
                <p className="muted">{t(lang, 'expSub')}</p>
              </div>
              <div className="exp-cards">
                {EXPERIENCIAS.map((e) => (
                  <article className="exp-card" key={e.tituloKey}>
                    {/* Spa & Bem-estar usa a foto do spa (media/spa.jpg), não a da academia. */}
                    <img src={e.tituloKey === 'expCard1T' ? IMG.img12 : e.foto} alt={t(lang, e.tituloKey)} loading="lazy" />
                    <div className="corpo">
                      <h3>{t(lang, e.tituloKey)}</h3>
                      <p className="muted">{t(lang, e.textoKey)}</p>
                    </div>
                  </article>
                ))}
              </div>
            </div>
          </div>
          <div className="dinestrip" id="gastronomia">
            {[
              { t: 'gas1T', s: 'gas1S' },
              { t: 'gas2T', s: 'gas2S' },
              { t: 'gas3T', s: 'gas3S' },
              { t: 'gas4T', s: 'gas4S' },
            ].map((g) => (
              <div key={g.t}><b>{t(lang, g.t)}</b><p>{t(lang, g.s)}</p></div>
            ))}
          </div>
        </div>
      </section>

      {/* VANTAGENS + DEPOIMENTOS */}
      <section className="secao faixa vant-bg" id="vantagens">
        <div className="interno">
          <div className="vant-grid">
            <div>
              <p className="kicker">{t(lang, 'vantKicker')}</p>
              <h2>{t(lang, 'vantTituloA')} <em>{t(lang, 'vantTituloB')}</em></h2>
              <p>{t(lang, 'vantTexto')}</p>
              <ol className="passos">
                {[1, 2, 3].map((n) => (
                  <li key={n}>
                    <span className="passo-num">{n}</span>
                    <div><b>{t(lang, `passo${n}T`)}</b> <span>{t(lang, `passo${n}S`)}</span></div>
                  </li>
                ))}
              </ol>
            </div>
            <div className="depo-video-col">
              {depoSemVideo ? (
                <div className="depo-video-fallback" role="img" aria-label={`Vídeo de depoimento de ${depo.nome}`}>
                  <span className="depo-fallback-play" aria-hidden="true">
                    <svg viewBox="0 0 24 24" width="30" height="30" fill="currentColor"><path d="M8 5.5v13l11-6.5z" /></svg>
                  </span>
                  <div className="depo-fallback-rodape">
                    <p className="quem">{depo.nome}</p>
                    <p className="onde">{depo.local}</p>
                  </div>
                </div>
              ) : (
                <div className="depo-video-frame depo-video-frame--grande">
                  <video
                    key={depo.video}
                    ref={depoVideoRef}
                    className="depo-video"
                    src={depo.video}
                    poster={depo.poster}
                    data-visivel
                    muted
                    loop
                    playsInline
                    preload="metadata"
                    onClick={alternarDepo}
                    onPlay={() => setDepoTocando(true)}
                    onPause={() => setDepoTocando(false)}
                    onError={() => setDepoSemVideo(true)}
                  />
                  {!depoTocando && (
                    <button type="button" className="depo-play" aria-label="Reproduzir vídeo" onClick={alternarDepo}><svg viewBox="0 0 24 24" width="54" height="54" fill="currentColor" aria-hidden="true"><path d="M8 5.5v13l11-6.5z" /></svg></button>
                  )}
                </div>
              )}
            </div>
            <div id="avaliacoes">
              <div className="depo-citacao">
                <span className="depo-aspas" aria-hidden="true">&ldquo;</span>
                <blockquote>&ldquo;{depo.texto}&rdquo;</blockquote>
                <div className="depo-assinatura">
                  <span className="depo-avatar" aria-hidden="true">{depo.inicial}</span>
                  <div>
                    <p className="quem">{depo.nome}</p>
                    <p className="onde">{depo.local}</p>
                  </div>
                </div>
                <p className="depo-estrelas" aria-label="5 de 5 estrelas">★★★★★</p>
                <div className="depo-nav">
                  <button aria-label={t(lang, 'avalAnterior')} onClick={() => setDepoIdx((depoIdx + DEPOIMENTOS.length - 1) % DEPOIMENTOS.length)}>←</button>
                  <span>{depoIdx + 1} / {DEPOIMENTOS.length}</span>
                  <button aria-label={t(lang, 'avalProxima')} onClick={() => setDepoIdx((depoIdx + 1) % DEPOIMENTOS.length)}>→</button>
                </div>
              </div>
            </div>
          </div>
          {/* 4 cards das regras, iguais aos do Muse (§59). */}
          <div className="adv-strip">
            {[1, 2, 3, 4].map((n) => (
              <div key={n}><b>{t(lang, `regra${n}T`)}</b><p>{t(lang, `regra${n}S`)}</p></div>
            ))}
          </div>
        </div>
      </section>

      {/* MINHA ESTADIA (seção) */}
      <section className="secao faixa estadia-bg" id="estadia">
        <div className="interno">
          <p className="kicker">{t(lang, 'estKicker')}</p>
          <h2>{t(lang, 'estTituloA')} <em>{t(lang, 'estTituloB')}</em></h2>
          <p className="secao-sub">{t(lang, 'estSub')}</p>
          <div className="stay-locked">
            <p>
              {t(lang, 'estLockedA')}
              <button
                type="button"
                className="link-btn"
                onClick={() => document.querySelector('#mapa')?.scrollIntoView({ behavior: 'smooth' })}
              >
                {t(lang, 'estLockedBtn')}
              </button>
              {t(lang, 'estLockedB')}
            </p>
            <div className="stay-cards">
              <div><b>{t(lang, 'estCard1T')}</b><p>{t(lang, 'estCard1S')}</p></div>
              <div><b>{t(lang, 'estCard2T')}</b><p>{t(lang, 'estCard2S')}</p></div>
              <div><b>{t(lang, 'estCard3T')}</b><p>{t(lang, 'estCard3S')}</p></div>
            </div>
            <button
              className="btn btn-gold"
              style={{ marginTop: '1.2rem' }}
              onClick={() => { if (!sessao) setAuthAberto(true); else if (ehHospede(sessao)) setStayAberto(true); else notify('Minha estadia é para hóspedes — entre com uma conta de hóspede.'); }}
            >
              {t(lang, 'abrirEstadia')}
            </button>
          </div>
        </div>
      </section>

      {/* PLANOS — visão própria em tela cheia (como no ao vivo: sem seção na home) */}
      {planosAberto && (
        <div className="planos-overlay" role="dialog" aria-modal="true" aria-label={t(lang, 'planos')}>
          <div className="planos-overlay-bar">
            <div>
              <p className="kicker" style={{ color: '#ffd9a0' }}>{t(lang, 'planosKicker')}</p>
              <h2 style={{ color: '#fff', margin: 0 }}>{t(lang, 'planosTituloA')} <em>{t(lang, 'planosTituloB')}</em></h2>
            </div>
            <button className="galeria-fechar" onClick={() => setPlanosAberto(false)} aria-label={t(lang, 'fechar')}>✕</button>
          </div>
          <div className="planos-overlay-conteudo">
            <p style={{ color: '#cfe0d8' }}>{t(lang, 'planosSub')}</p>
            <div className="planos-grade">
            {PLANOS.map((p) => (
              <div className={`plano-card${p.id === 'PLUS' ? ' destaque' : ''}`} key={p.id}>
                {p.id === 'PLUS' && <span className="selo-destaque">Mais escolhido</span>}
                <h3>{p.nome}</h3>
                <p className="valor">
                  {p.mensalidade === 0 ? t(lang, 'gratis') : BRL(p.mensalidade)}
                  <small>{p.mensalidade === 0 ? '' : ` ${t(lang, 'porMes')}`}</small>
                </p>
                <p><strong>{p.desconto}</strong> {t(lang, 'offDiarias')}</p>
                {p.id === 'ESSENCIAL' && <p className="muted">{t(lang, 'planosTagline')}</p>}
                <ul>
                  {/* Sem repetir o desconto: ele já está na linha acima. */}
                  {p.beneficios.filter((b) => !b.toLowerCase().includes('desconto nas diárias')).map((b) => <li key={b}>{b}</li>)}
                </ul>
                <button
                  className={`btn btn-block ${sessao?.plano === p.id ? 'btn-dark' : 'btn-gold'}`}
                  disabled={sessao?.plano === p.id}
                  onClick={() => {
                    // Deslogado: fecha os planos (o login ficava atrás do overlay)
                    // e abre o login com aviso. Logado: confirma antes de ativar.
                    if (!sessao) { setPlanosAberto(false); notify('Entre na sua conta para ativar um plano.'); setAuthAberto(true); return; }
                    if (!ehHospede(sessao)) { notify('Planos são para hóspedes — entre com uma conta de hóspede.'); return; }
                    setPlanoConfirm(p);
                  }}
                >
                  {sessao?.plano === p.id ? t(lang, 'planoAtivo') : t(lang, 'ativarPlano')}
                </button>
              </div>
            ))}
            </div>
          </div>
        </div>
      )}

      {planoConfirm && sessao && (
        <div
          role="dialog" aria-modal="true" aria-label={`Confirmar plano ${planoConfirm.nome}`}
          style={{ position: 'fixed', inset: 0, zIndex: 320, background: 'rgba(6,35,27,.72)', display: 'flex', alignItems: 'center', justifyContent: 'center', padding: '1rem' }}
          onClick={() => setPlanoConfirm(null)}
        >
          <div
            style={{ background: '#fff', color: 'var(--ink)', borderRadius: 18, borderTop: '4px solid #c9a227', maxWidth: 420, width: '100%', padding: '1.6rem', boxShadow: '0 24px 60px rgba(0,0,0,.35)' }}
            onClick={(e) => e.stopPropagation()}
          >
            <p className="kicker">Confirmar ativação</p>
            <h3 style={{ margin: '.2rem 0 .6rem' }}>Plano {planoConfirm.nome}</h3>
            <p style={{ margin: 0 }}>
              {planoConfirm.mensalidade === 0 ? t(lang, 'gratis') : `${BRL(planoConfirm.mensalidade)} ${t(lang, 'porMes')}`}
              {' · '}<strong>{planoConfirm.desconto}</strong> {t(lang, 'offDiarias')}
            </p>
            <p className="muted">O plano passa a valer na sua conta assim que você confirmar. Dá para trocar depois em Minha estadia.</p>
            <div style={{ display: 'flex', gap: '.6rem', marginTop: '1.2rem' }}>
              <button className="btn btn-outline" style={{ flex: 1 }} onClick={() => setPlanoConfirm(null)}>Cancelar</button>
              <button
                className="btn btn-gold"
                style={{ flex: 1 }}
                disabled={ativandoPlano}
                onClick={async () => {
                  if (ativandoPlano) return;
                  const p = planoConfirm;
                  setAtivandoPlano(true);
                  try {
                    const r = await trocarPlano(p.id);
                    const novo = { ...sessao, plano: r.plano || null };
                    guardarSessao(novo);
                    setSessao(novo);
                    setPlanoConfirm(null);
                    notify(r.mensagem);
                  } catch (e) {
                    notify(e instanceof Error ? e.message : 'Não consegui trocar o plano.');
                  } finally { setAtivandoPlano(false); }
                }}
              >
                Confirmar
              </button>
            </div>
          </div>
        </div>
      )}

      {/* BASTIDORES */}
      <section className="secao faixa gestao-bg" id="gestao">
        <div className="interno" style={{ textAlign: 'center' }}>
          <p className="kicker">{t(lang, 'gestKicker')}</p>
          <h2>{t(lang, 'gestTituloA')} <em>{t(lang, 'gestTituloB')}</em></h2>
          <p className="secao-sub" style={{ marginLeft: 'auto', marginRight: 'auto' }}>{t(lang, 'gestSub')}</p>
          <div className="stats">
            <div className="stat"><b>{ocupacaoReal === null ? '–' : `${ocupacaoReal}%`}</b><span>{t(lang, 'statOcup')}</span></div>
            <div className="stat"><b>{diariaMedia === null ? '–' : BRL(Math.round(diariaMedia))}</b><span>{t(lang, 'statDiaria')}</span></div>
            <div className="stat"><b>{revpar === null ? '–' : BRL(Math.round(revpar))}</b><span>{t(lang, 'statRevpar')}</span></div>
            <div className="stat"><b>{equipeTotal ?? '–'}</b><span>{t(lang, 'statEquipe')}</span></div>
          </div>
          <div className="setores">
            {SETORES.map((s) => <span className="setor-pill" key={s}>{s}</span>)}
          </div>
          <p className="gest-texto">{t(lang, 'gestTexto')}</p>
          <button className="btn btn-gold" onClick={() => setAuthAberto(true)}>{t(lang, 'entrarEquipe')}</button>
        </div>
      </section>

      <OfferBand lang={lang} />

      {/* GALERIA — overlay em tela cheia (abre pelo menu, rodapé ou assistente) */}
      {galeriaAberta && (
        <div className="galeria-overlay" role="dialog" aria-modal="true" aria-label={t(lang, 'galeria')}>
          <div className="galeria-overlay-bar">
            <div>
              <p className="kicker" style={{ color: '#ffd9a0' }}>{t(lang, 'galeriaKicker')}</p>
              <h2 style={{ color: '#fff', margin: 0 }}>{t(lang, 'galeriaH2A')} <em>{t(lang, 'galeriaH2B')}</em></h2>
            </div>
            <button className="galeria-fechar" onClick={() => setGaleriaAberta(false)} aria-label={t(lang, 'fechar')}>✕</button>
          </div>
          <div className="galeria-overlay-conteudo">
            <p className="galeria-sub">{t(lang, 'galeriaSub2')}</p>
            <h3 className="galeria-secao-titulo">{t(lang, 'galVideosT')}</h3>
            <div className="galeria-videos">
              {GALERIA_VIDEOS.map((v, i) => (
                <figure key={v.video} className="galeria-video" style={{ animationDelay: `${i * 70}ms` }}>
                  <video src={v.video} poster={v.poster} data-visivel muted loop playsInline preload="metadata" />
                  <span className="duracao">
                    <svg width="9" height="9" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"><path d="M7 4.5v15l13-7.5z" /></svg>
                    {v.duracao}
                  </span>
                  <figcaption>{v.titulo}</figcaption>
                </figure>
              ))}
            </div>
            <div className="filtros galeria-filtros">
              {(['todos', 'quartos', 'spa', 'piscina', 'restaurante', 'lazer'] as GaleriaCat[]).map((f) => (
                <button key={f} className={`chip${galeriaFiltro === f ? ' ativo' : ''}`} onClick={() => setGaleriaFiltro(f)}>
                  {t(lang, f)}
                </button>
              ))}
            </div>
            <div className="galeria-grade">
              {galeriaFiltrada.map((g, i) => (
                <figure
                  key={g.foto + i}
                  className="galeria-item"
                  style={{ animationDelay: `${Math.min(i, 11) * 45}ms` }}
                  onClick={() => setLightbox(i)}
                  tabIndex={0}
                  role="button"
                  aria-label={g.titulo}
                  onKeyDown={(e) => { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); setLightbox(i); } }}
                >
                  <img src={g.foto} alt={g.titulo} loading="lazy" />
                  <figcaption>
                    <span>{g.titulo}</span>
                    <svg className="galeria-item-seta" width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><path d="M7 17 17 7" /><path d="M8 7h9v9" /></svg>
                  </figcaption>
                </figure>
              ))}
            </div>
          </div>
        </div>
      )}

      <footer id="contato">
        <div className="toprow">
          <a className="brand" href="#inicio">
            <Coroa />
            <span className="bn"><b>Imperial Palace</b><span>Hotels &amp; Resorts</span></span>
          </a>
          <nav className="flinks">
            <a href="#inicio">{t(lang, 'inicio')}</a>
            <a href="#quartos">{t(lang, 'quartos')}</a>
            <a href="#experiencias">{t(lang, 'experiencias')}</a>
            <a href="#galeria" onClick={(e) => { e.preventDefault(); abrirGaleria(); }}>{t(lang, 'galeria')}</a>
            <a href="#planos" onClick={(e) => { e.preventDefault(); abrirPlanos(); }}>{t(lang, 'planos')}</a>
            <a href="#mapa">{t(lang, 'mapa')}</a>
            <a href="#vantagens">{t(lang, 'sobre')}</a>
            <a href="#contato">{t(lang, 'contato')}</a>
          </nav>
          <div className="social">
            <a href="#contato" aria-label="Instagram"><svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><rect x="2" y="2" width="20" height="20" rx="5" ry="5" /><path d="M16 11.37A4 4 0 1 1 12.63 8 4 4 0 0 1 16 11.37z" /><line x1="17.5" y1="6.5" x2="17.51" y2="6.5" /></svg></a>
            <a href="#contato" aria-label="Facebook"><svg width="18" height="18" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"><path d="M18 2h-3a5 5 0 0 0-5 5v3H7v4h3v8h4v-8h3l1-4h-4V7a1 1 0 0 1 1-1h3z" /></svg></a>
            <a href="#contato" aria-label="X"><svg width="18" height="18" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"><path d="M18.244 2.25h3.308l-7.227 8.26 8.502 11.24H16.17l-5.214-6.817L4.99 21.75H1.68l7.73-8.835L1.254 2.25H8.08l4.713 6.231zm-1.161 17.52h1.833L7.084 4.126H5.117z" /></svg></a>
            <a href="#contato" aria-label="YouTube"><svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><path d="M22.54 6.42a2.78 2.78 0 0 0-1.94-2C18.88 4 12 4 12 4s-6.88 0-8.6.46a2.78 2.78 0 0 0-1.94 2A29 29 0 0 0 1 11.75a29 29 0 0 0 .46 5.33A2.78 2.78 0 0 0 3.4 19c1.72.46 8.6.46 8.6.46s6.88 0 8.6-.46a2.78 2.78 0 0 0 1.94-2 29 29 0 0 0 .46-5.25 29 29 0 0 0-.46-5.33z" /><polygon points="9.75 15.02 15.5 11.75 9.75 8.48 9.75 15.02" /></svg></a>
          </div>
        </div>
        <div className="fine">
          <span>© 2026 Imperial Palace Hotels &amp; Resorts. Todos os direitos reservados.</span>
          <span><a href="#contato">Política de privacidade</a> · <a href="#contato">Termos &amp; condições</a></span>
        </div>
      </footer>

      <Suspense fallback={null}>
      {lightbox !== null && galeriaFiltrada[lightbox] && (
        <div className="lightbox" onClick={() => setLightbox(null)}>
          <button className="lb-fechar" onClick={() => setLightbox(null)} aria-label={t(lang, 'fechar')}>✕</button>
          <button
            className="lb-nav lb-prev"
            aria-label="Anterior"
            onClick={(e) => { e.stopPropagation(); setLightbox((lightbox + galeriaFiltrada.length - 1) % galeriaFiltrada.length); }}
          >
            <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><path d="m14.5 5.5-6.5 6.5 6.5 6.5" /></svg>
          </button>
          <button
            className="lb-nav lb-next"
            aria-label="Próximo"
            onClick={(e) => { e.stopPropagation(); setLightbox((lightbox + 1) % galeriaFiltrada.length); }}
          >
            <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><path d="m9.5 5.5 6.5 6.5-6.5 6.5" /></svg>
          </button>
          <img src={galeriaFiltrada[lightbox].foto} alt={galeriaFiltrada[lightbox].titulo} />
          <p className="lb-legenda">
            <span className="lb-titulo">{galeriaFiltrada[lightbox].titulo}</span>
            <span className="lb-contador">{lightbox + 1} / {galeriaFiltrada.length}</span>
          </p>
        </div>
      )}

      {tour && (
        <Tour360
          lang={lang}
          tipo={tour.tipo}
          quartoNumero={tour.numero}
          onFechar={() => setTour(null)}
          onReservar={() => { setTour(null); setQuartoSelMapa(tour.numero); abrirReserva(tour.numero); }}
        />
      )}

      {consultaAberta && (
        <ConsultarReservaModal
          lang={lang}
          onFechar={() => setConsultaAberta(false)}
          notify={notify}
          onAbrirLogin={() => { setConsultaAberta(false); setAuthAberto(true); }}
        />
      )}

      {authAberto && (
        <AuthModal
          lang={lang}
          emailInicial={authInicial?.email}
          modoInicial={authInicial?.modo}
          onFechar={() => { setAuthAberto(false); setAuthInicial(null); }}
          onLogin={(s) => { setSessao(s); carregarNotifs(); }}
          notify={notify}
          onConsultarReserva={() => { setAuthAberto(false); setConsultaAberta(true); }}
        />
      )}

      {booking && (
        <BookingModal
          lang={lang}
          sessao={sessao}
          mapa={mapa}
          quartoInicial={booking.quarto}
          checkin={booking.checkin ?? checkin}
          checkout={booking.checkout ?? checkout}
          nomeInicial={booking.nome}
          hospedesInicial={hospedes}
          reservaPronta={booking.reservaPronta}
          abaPagamentoInicial={booking.abaPagamento}
          onFechar={() => { setBooking(null); recarregarMapa(); }}
          onAbrirMapa={() => { setBooking(null); recarregarMapa(); document.querySelector('#mapa')?.scrollIntoView({ behavior: 'smooth' }); }}
          onAbrirLogin={() => { setBooking(null); setAuthAberto(true); }}
          notify={notify}
          onReservaPaga={(r) => { recarregarMapa(); if (booking.viaAssistente) setReservaPagaAssistente(r); }}
        />
      )}

      {stayAberto && sessao && ehHospede(sessao) && (
        <StayModal
          lang={lang}
          sessao={sessao}
          abaInicial={stayAba}
          onFechar={() => setStayAberto(false)}
          notify={notify}
          onCheckin={(r) => { setStayAberto(false); setCheckinReserva(r); }}
          onCheckout={(r) => { setStayAberto(false); setCheckoutReserva(r); }}
          onAbrirLogin={() => { setStayAberto(false); setAuthAberto(true); }}
          onIdioma={setLang}
          onSessaoAtualizada={(s) => { guardarSessao(s); setSessao(s); }}
          onContaExcluida={() => {
            guardarSessao(null); setSessao(null); fecharTudoELimpar();
          }}
        />
      )}

      {configAberto && sessao && !ehHospede(sessao) && (
        <ConfigModal
          lang={lang}
          sessao={sessao}
          onFechar={() => setConfigAberto(false)}
          onIdioma={setLang}
          onSessaoAtualizada={(s) => { guardarSessao(s); setSessao(s); }}
          onContaExcluida={() => {
            guardarSessao(null); setSessao(null); fecharTudoELimpar();
          }}
          notify={notify}
        />
      )}

      {checkinReserva && (
        <CheckinModal
          lang={lang}
          reserva={checkinReserva}
          sessao={sessao}
          onFechar={() => setCheckinReserva(null)}
          notify={notify}
          onFeito={() => recarregarMapa()}
          onAbrirLogin={() => { setCheckinReserva(null); setAuthAberto(true); }}
        />
      )}

      {checkoutReserva && (
        <CheckoutModal
          lang={lang}
          reserva={checkoutReserva}
          onFechar={() => setCheckoutReserva(null)}
          notify={notify}
          onFeito={() => recarregarMapa()}
          onAbrirLogin={() => { setCheckoutReserva(null); setAuthAberto(true); }}
        />
      )}

      {adminAberto && sessao && !ehHospede(sessao) && (
        <AdminPanel
          lang={lang}
          sessao={sessao}
          abaInicial={adminAbaInicial ?? undefined}
          onVoltar={() => { setAdminAberto(false); setAdminAbaInicial(null); }}
          onSair={() => { void sair(); }}
          notify={notify}
        />
      )}

      {chatAberto && sessao && ehHospede(sessao) && (
        <ChatAoVivo
          lang={lang}
          sessao={sessao}
          onFechar={() => setChatAberto(false)}
          notify={notify}
        />
      )}

      {/* A assistente some enquanto o painel administrativo está aberto: o botão
          flutuante dela cobria os botões do cartão escuro no canto inferior direito.
          Some também com o Chat ao vivo aberto, para não cobrir o campo de envio. */}
      {!adminAberto && !chatAberto && (
        <Assistente
          lang={lang}
          sessao={sessao}
          onAbrirEstadia={(aba) => { setStayAba(aba ?? 'reservas'); setStayAberto(true); }}
          onAbrirMapa={() => document.querySelector('#mapa')?.scrollIntoView({ behavior: 'smooth' })}
          onAbrirAdmin={() => setAdminAberto(true)}
          onAbrirGaleria={abrirGaleria}
          onAbrirPlanos={abrirPlanos}
          onLogin={(s) => { guardarSessao(s); setSessao(s); carregarNotifs(); }}
          onAbrirLogin={(email, modo) => { setAuthInicial({ email, modo }); setAuthAberto(true); }}
          onTrocarIdioma={(l) => setLang(l)}
          onAbrirPagamento={(r, aba) => setBooking({
            quarto: r.quartoNumero, checkin: r.checkin, checkout: r.checkout,
            nome: r.hospedeNome, reservaPronta: r, abaPagamento: aba, viaAssistente: true,
          })}
          reservaPaga={reservaPagaAssistente}
          onReservaPagaLida={() => setReservaPagaAssistente(null)}
        />
      )}

      </Suspense>
      <div className={`toast${toast ? ' mostrar' : ''}`} role="status" aria-live="polite">{toast}</div>
    </>
  );
}
