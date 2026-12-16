// Chat ao vivo (§44) — o desenho do print de referência do Fabiano, com a
// identidade do hotel (verde-escuro/dourado, nada de roxo): topo com
// "Olá, [nome]" / "Suas conversas" e sino; busca; linha de Stories com
// anel dourado; lista de conversas com prévia, horário e bolinha de não
// lidas; barra embaixo com a pílula "Chats". O hóspede conversa com a
// equipe (Recepção, Concierge, Spa, Restaurante), uma conversa por canal.
// Novas mensagens aparecem por polling curto (3–4s), como o pagamento.
import { useCallback, useEffect, useRef, useState } from 'react';
import {
  abrirConversaChat, abrirConversaEquipe, enviarMensagemChat, enviarMensagemEquipe, erroFotoArquivo,
  getNotificacoes, listarConversasChat, listarConversasEquipe, listarStories,
  marcarChatLido, marcarChatLidoEquipe, marcarNotificacoesLidas, postarStory,
  removerMensagemChat, removerStory,
  type CanalChat, type ConversaChatResumo, type MensagemChat, type Notificacao,
  type Sessao, type StoryChat,
} from './api';
import { IMG } from './conteudoHotel';
import { t, type Lang } from './i18n';

/** Reduz a imagem para no máximo 512px (JPEG 0,82) — o mesmo padrão da
 *  foto de perfil: a foto fica leve no banco e não precisa de
 *  redimensionamento no servidor. */
function redimensionarFoto(arquivo: File): Promise<string> {
  return new Promise((resolve, rejeitar) => {
    const url = URL.createObjectURL(arquivo);
    const img = new Image();
    img.onload = () => {
      const max = 512;
      const escala = Math.min(1, max / Math.max(img.width, img.height));
      const w = Math.max(1, Math.round(img.width * escala));
      const h = Math.max(1, Math.round(img.height * escala));
      const canvas = document.createElement('canvas');
      canvas.width = w; canvas.height = h;
      const ctx = canvas.getContext('2d');
      if (!ctx) { URL.revokeObjectURL(url); rejeitar(new Error('Não consegui ler a imagem.')); return; }
      ctx.drawImage(img, 0, 0, w, h);
      URL.revokeObjectURL(url);
      resolve(canvas.toDataURL('image/jpeg', 0.82));
    };
    img.onerror = () => { URL.revokeObjectURL(url); rejeitar(new Error('Não consegui ler a imagem.')); };
    img.src = url;
  });
}

function iniciais(nome: string): string {
  const partes = nome.trim().split(/\s+/).filter(Boolean);
  return ((partes[0]?.[0] ?? '?') + (partes[1]?.[0] ?? '')).toUpperCase();
}

function fmtHora(iso: string): string {
  if (!iso) return '';
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return '';
  const hoje = new Date();
  const mesmoDia = d.getDate() === hoje.getDate() && d.getMonth() === hoje.getMonth() && d.getFullYear() === hoje.getFullYear();
  const hh = String(d.getHours()).padStart(2, '0');
  const mm = String(d.getMinutes()).padStart(2, '0');
  if (mesmoDia) return `${hh}:${mm}`;
  return `${String(d.getDate()).padStart(2, '0')}/${String(d.getMonth() + 1).padStart(2, '0')}`;
}

/** Verde do hotel aplicado inline nos avatares/balões próprios: no tema
 *  escuro o styles.css troca esses fundos por verde vivo (#1e7d46); o
 *  inline mantém #0e3b2e nos dois temas (no claro já é essa a cor). */
const VERDE_HOTEL = { backgroundColor: '#0e3b2e', color: '#fff' } as const;

/** Prévia da última mensagem sem emoji: o backend grava "📷 Foto" para
 *  mensagem só com foto; na lista mostra só "Foto" (no idioma atual). */
function previaMensagem(texto: string, lang: Lang): string {
  const limpo = texto.replace(/📷\s*/g, '').trim();
  if (!limpo) return texto.includes('📷') ? t(lang, 'chatFoto') : '';
  return limpo === 'Foto' ? t(lang, 'chatFoto') : limpo;
}

/** "Nenhuma conversa encontrada." quando a busca não acha nada (diferente
 *  de ainda não ter conversa nenhuma). Sem chave no i18n: texto local. */
const BUSCA_SEM_RESULTADO: Record<Lang, string> = {
  pt: 'Nenhuma conversa encontrada.',
  en: 'No conversations found.',
  es: 'No se encontraron conversaciones.',
  fr: 'Aucune conversation trouvée.',
  de: 'Keine Gespräche gefunden.',
};

/** Rola ao fim só se a pessoa já estava perto do fim (ou na 1ª abertura). */
function rolarSePertoDoFim(el: HTMLDivElement | null, forcar: boolean) {
  if (!el) return;
  const perto = el.scrollHeight - el.scrollTop - el.clientHeight < 160;
  if (forcar || perto) el.scrollTop = el.scrollHeight;
}

function chaveCanal(canal: CanalChat): string {
  return canal === 'RECEPCAO' ? 'chatRecepcao'
    : canal === 'CONCIERGE' ? 'chatConcierge'
    : canal === 'SPA' ? 'chatSpa' : 'chatRestaurante';
}

/** Stories fixos do hotel (§45): fotos reais da galeria, sem expiração.
 *  Vêm primeiro na fileira, com o nome "Imperial Palace" e a legenda da
 *  foto na galeria. Não passam pelo backend: a equipe não os remove e
 *  eles não aparecem no painel "Stories ativos" (só stories de hóspedes). */
const STORIES_HOTEL = [
  { id: 'hotel-piscina', foto: IMG.img13, legendaKey: 'chatStoryPiscina' },
  { id: 'hotel-spa', foto: IMG.img12, legendaKey: 'chatStorySpa' },
  { id: 'hotel-restaurante', foto: IMG.img7, legendaKey: 'chatStoryRestaurante' },
  { id: 'hotel-quarto', foto: IMG.img4, legendaKey: 'chatStoryQuarto' },
  { id: 'hotel-lobby', foto: IMG.img15, legendaKey: 'chatStoryLobby' },
] as const;

function storyDoHotel(h: (typeof STORIES_HOTEL)[number], lang: Lang): StoryChat {
  return {
    id: h.id, autorEmail: '', autorNome: 'Imperial Palace', autorFoto: h.foto,
    foto: h.foto, legenda: t(lang, h.legendaKey), criadoEm: '', expiraEm: '', meu: false,
  };
}

/** Ícone branco do canal, dentro do círculo verde do avatar. */
function IconeCanal({ canal, tamanho = 26 }: { canal: CanalChat; tamanho?: number }) {
  const comum = { width: tamanho, height: tamanho, viewBox: '0 0 24 24', fill: 'none', stroke: '#fff', strokeWidth: 1.8, strokeLinecap: 'round', strokeLinejoin: 'round', 'aria-hidden': true } as const;
  if (canal === 'RECEPCAO') {
    return (<svg {...comum}><path d="M18 8a6 6 0 0 0-12 0c0 7-3 9-3 9h18s-3-2-3-9" /><path d="M13.7 21a2 2 0 0 1-3.4 0" /></svg>);
  }
  if (canal === 'CONCIERGE') {
    return (<svg {...comum}><circle cx="7.5" cy="15.5" r="4.5" /><path d="M11 12 21 2M16 7l3 3M13 10l2 2" /></svg>);
  }
  if (canal === 'SPA') {
    return (<svg {...comum}><path d="M12 21c-4-2-6-5-6-9 2 0 4 1 6 3 2-2 4-3 6-3 0 4-2 7-6 9Z" /><path d="M12 12V4M12 4c-1 1.5-1 3 0 4.5C13 7 13 5.5 12 4Z" /></svg>);
  }
  return (<svg {...comum}><path d="M4 17h16M5 17a7 7 0 0 1 14 0M12 10V7M10 7h4" /><path d="M3 20h18" /></svg>);
}

/** Item da fileira de stories: base 66px, cresce até 92px no painel web
 *  largo e encolhe até 48px no mobile — os 5 stories do hotel + "+ Seu
 *  story" cabem sem corte; com stories de hóspedes a fileira rola. */
const ESTILO_STORY = {
  flex: '1 1 66px', minWidth: 48, maxWidth: 92, scrollSnapAlign: 'start',
} as const;
const ESTILO_ANEL = {
  width: 'min(64px, 100%)', height: 'auto', aspectRatio: '1', boxSizing: 'border-box',
} as const;

function AvatarCanal({ canal, tamanho = 26 }: { canal: CanalChat; tamanho?: number }) {
  return <span className="chat-avatar-canal" style={VERDE_HOTEL}><IconeCanal canal={canal} tamanho={tamanho} /></span>;
}

/** Tela do hóspede: lista de conversas + conversa aberta + stories. */
export function ChatAoVivo({
  lang, sessao, onFechar, notify,
}: {
  lang: Lang;
  sessao: Sessao;
  onFechar: () => void;
  notify: (m: string) => void;
}) {
  const [conversas, setConversas] = useState<ConversaChatResumo[]>([]);
  const [stories, setStories] = useState<StoryChat[]>([]);
  const [busca, setBusca] = useState('');
  const [canalAberto, setCanalAberto] = useState<CanalChat | null>(null);
  const [mensagens, setMensagens] = useState<MensagemChat[]>([]);
  const [texto, setTexto] = useState('');
  const [fotoMsg, setFotoMsg] = useState('');
  const [enviando, setEnviando] = useState(false);
  const [storyAberto, setStoryAberto] = useState<StoryChat | null>(null);
  const [postandoStory, setPostandoStory] = useState(false);
  const [fotoStory, setFotoStory] = useState('');
  const [legendaStory, setLegendaStory] = useState('');
  const [sinoAberto, setSinoAberto] = useState(false);
  const [notifs, setNotifs] = useState<Notificacao[]>([]);
  const [naoLidasNotif, setNaoLidasNotif] = useState(0);
  const inputFotoMsg = useRef<HTMLInputElement | null>(null);
  const inputFotoStory = useRef<HTMLInputElement | null>(null);
  const msgsRef = useRef<HTMLDivElement | null>(null);
  const storiesRef = useRef<HTMLDivElement | null>(null);
  const [storiesTemMais, setStoriesTemMais] = useState(false);
  const primeiroNome = sessao.nome.split(' ')[0];
  const [erroLista, setErroLista] = useState('');
  const [carregandoLista, setCarregandoLista] = useState(true);
  const [erroConversa, setErroConversa] = useState('');
  const primeiraLeituraRef = useRef(true);

  // Fileira de stories: só mostra o desvanecimento da direita (indicação
  // de que rola) quando há story escondido fora da tela.
  const atualizarStoriesTemMais = useCallback(() => {
    const el = storiesRef.current;
    if (!el) return;
    setStoriesTemMais(el.scrollWidth - el.clientWidth - el.scrollLeft > 4);
  }, []);
  useEffect(() => {
    atualizarStoriesTemMais();
    window.addEventListener('resize', atualizarStoriesTemMais);
    return () => window.removeEventListener('resize', atualizarStoriesTemMais);
  }, [atualizarStoriesTemMais, stories.length, canalAberto]);

  const carregarLista = useCallback(() => {
    listarConversasChat()
      .then((cs) => { setConversas(cs); setErroLista(''); })
      .catch((e) => setErroLista(e instanceof Error ? e.message : 'Não consegui carregar as conversas.'))
      .finally(() => setCarregandoLista(false));
  }, []);
  const carregarStories = useCallback(() => {
    listarStories().then(setStories).catch(() => undefined);
  }, []);

  useEffect(() => { carregarLista(); carregarStories(); }, [carregarLista, carregarStories]);
  useEffect(() => {
    const id = window.setInterval(() => { if (!document.hidden) carregarLista(); }, 4000);
    return () => window.clearInterval(id);
  }, [carregarLista]);
  useEffect(() => {
    const id = window.setInterval(() => { if (!document.hidden) carregarStories(); }, 30000);
    return () => window.clearInterval(id);
  }, [carregarStories]);

  // Conversa aberta: repete a leitura a cada 3s e marca como lida.
  useEffect(() => {
    if (!canalAberto) return;
    let parado = false;
    primeiraLeituraRef.current = true;
    const ler = () => {
      if (document.hidden) return;
      abrirConversaChat(canalAberto).then((d) => {
        if (parado) return;
        setErroConversa('');
        setMensagens(d.mensagens ?? []);
        if (d.conversaId) marcarChatLido(d.conversaId).catch(() => undefined);
      }).catch((e) => { if (!parado) setErroConversa(e instanceof Error ? e.message : 'Não consegui carregar a conversa.'); });
    };
    ler();
    const id = window.setInterval(ler, 3000);
    return () => { parado = true; window.clearInterval(id); };
  }, [canalAberto]);

  // Escape fecha o story aberto.
  useEffect(() => {
    if (!storyAberto) return;
    const f = (e: KeyboardEvent) => { if (e.key === 'Escape') setStoryAberto(null); };
    window.addEventListener('keydown', f);
    return () => window.removeEventListener('keydown', f);
  }, [storyAberto]);

  // Rola até a última mensagem só se já estava perto do fim
  // (ler histórico não é interrompido por mensagem nova).
  useEffect(() => {
    rolarSePertoDoFim(msgsRef.current, primeiraLeituraRef.current);
    if (mensagens.length > 0) primeiraLeituraRef.current = false;
  }, [mensagens.length]);

  const totalNaoLidas = conversas.reduce((s, c) => s + c.naoLidas, 0);

  function abrirSino() {
    if (!sinoAberto) {
      getNotificacoes().then((n) => { setNotifs(n.notificacoes); setNaoLidasNotif(n.naoLidas); }).catch(() => undefined);
    }
    setSinoAberto((v) => !v);
  }

  async function enviar() {
    if (!canalAberto || enviando) return;
    if (!texto.trim() && !fotoMsg) return;
    setEnviando(true);
    try {
      const m = await enviarMensagemChat(canalAberto, texto.trim(), fotoMsg);
      setMensagens((ms) => [...ms, m]);
      setTexto('');
      setFotoMsg('');
      carregarLista();
    } catch (e) {
      notify(e instanceof Error ? e.message : 'Não consegui enviar.');
    } finally {
      setEnviando(false);
    }
  }

  async function escolherFotoMsg(arquivo: File | undefined) {
    if (!arquivo) return;
    const erroFoto = erroFotoArquivo(arquivo);
    if (erroFoto) { notify(erroFoto); return; }
    try {
      setFotoMsg(await redimensionarFoto(arquivo));
    } catch (e) {
      notify(e instanceof Error ? e.message : 'Não consegui ler a imagem.');
    }
  }

  const [postando, setPostando] = useState(false);
  async function postar() {
    if (postando) return;
    if (!fotoStory) { notify(t(lang, 'chatFotoObrigatoria')); return; }
    setPostando(true);
    try {
      await postarStory(fotoStory, legendaStory.trim());
      setFotoStory('');
      setLegendaStory('');
      setPostandoStory(false);
      carregarStories();
      notify(t(lang, 'chatStoryPostado'));
    } catch (e) {
      notify(e instanceof Error ? e.message : 'Não consegui publicar o story.');
    } finally { setPostando(false); }
  }

  async function apagarStory(story: StoryChat) {
    if (!window.confirm('Apagar este story? Ele some para todo mundo.')) return;
    try {
      await removerStory(story.id);
      setStoryAberto(null);
      carregarStories();
      notify(t(lang, 'chatStoryRemovido'));
    } catch (e) {
      notify(e instanceof Error ? e.message : 'Não consegui remover o story.');
    }
  }

  const filtradas = conversas.filter((c) => {
    const q = busca.trim().toLowerCase();
    if (!q) return true;
    return t(lang, chaveCanal(c.canal)).toLowerCase().includes(q)
      || c.ultimaMensagem.toLowerCase().includes(q);
  });

  const storiesHotel = STORIES_HOTEL.map((h) => storyDoHotel(h, lang));

  return (
    <div className="chat-vivo" role="dialog" aria-label={t(lang, 'chatAoVivo')}>
      <div className={`chat-web${canalAberto ? ' com-conversa' : ''}`}>
        <section className="chat-painel-esq" aria-label={t(lang, 'chatSuasConversas')}>
          <>
            <header className="chat-topo">
              <span className="chat-eu">
                {sessao.foto
                  ? <img className="chat-eu-foto" src={sessao.foto} alt="" />
                  : <span className="chat-eu-iniciais" style={VERDE_HOTEL}>{iniciais(sessao.nome)}</span>}
              </span>
              <div className="chat-titulo">
                <small>{t(lang, 'chatOla')}, {primeiroNome}</small>
                <h2>{t(lang, 'chatSuasConversas')}</h2>
              </div>
              <button className="chat-sino" aria-label={t(lang, 'notificacoes')} onClick={abrirSino}>
                <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><path d="M18 8a6 6 0 0 0-12 0c0 7-3 9-3 9h18s-3-2-3-9" /><path d="M13.7 21a2 2 0 0 1-3.4 0" /></svg>
                {naoLidasNotif > 0 && <span className="chat-bolinha">{naoLidasNotif}</span>}
              </button>
              <button className="chat-fechar" aria-label={t(lang, 'chatFechar')} onClick={onFechar}>✕</button>
            </header>
            {sinoAberto && (
              <>
                <button className="chat-sino-fundo" aria-hidden="true" tabIndex={-1} onClick={() => setSinoAberto(false)} />
                <div className="chat-sino-painel">
                  <header>
                    <h3>{t(lang, 'notificacoes')}</h3>
                    <button
                      onClick={async () => {
                        await marcarNotificacoesLidas();
                        setNaoLidasNotif(0);
                        setNotifs((ns) => ns.map((n) => ({ ...n, lida: true })));
                      }}
                    >
                      {t(lang, 'marcarLidas')}
                    </button>
                  </header>
                  <div className="chat-sino-lista">
                    {notifs.length === 0 && <p className="muted">{t(lang, 'nenhumaNotif')}</p>}
                    {notifs.map((n) => (
                      <div key={n.id} className={`chat-notif${n.lida ? '' : ' nao-lida'}`}>
                        <b>{n.titulo}</b>
                        <p>{n.mensagem}</p>
                      </div>
                    ))}
                  </div>
                </div>
              </>
            )}

            <div className="chat-busca">
              <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" aria-hidden="true"><circle cx="11" cy="11" r="7" /><path d="m21 21-4.3-4.3" /></svg>
              <input
                value={busca}
                onChange={(e) => setBusca(e.target.value)}
                placeholder={t(lang, 'chatBuscar')}
                aria-label={t(lang, 'chatBuscar')}
              />
            </div>

            <p className="chat-rotulo">{t(lang, 'chatStories')}</p>
            <div
              className="chat-stories"
              ref={storiesRef}
              onScroll={atualizarStoriesTemMais}
              style={{
                gap: '0.55rem',
                padding: '0.6rem 1rem 0.5rem',
                overflowX: 'auto',
                scrollbarWidth: 'thin',
                scrollSnapType: 'x proximity',
                WebkitOverflowScrolling: 'touch',
                ...(storiesTemMais
                  ? { maskImage: 'linear-gradient(to right, black calc(100% - 32px), transparent)', WebkitMaskImage: 'linear-gradient(to right, black calc(100% - 32px), transparent)' }
                  : {}),
              }}
            >
              {storiesHotel.map((s) => (
                <button key={s.id} className="chat-story chat-story-hotel" style={ESTILO_STORY} onClick={() => setStoryAberto(s)}>
                  <span className="chat-story-anel" style={ESTILO_ANEL}>
                    <img src={s.foto} alt={s.legenda} />
                  </span>
                  <small style={{ maxWidth: '100%' }}>{s.autorNome}</small>
                </button>
              ))}
              {stories.map((s) => (
                <button key={s.id} className="chat-story" style={ESTILO_STORY} onClick={() => setStoryAberto(s)}>
                  <span className="chat-story-anel" style={ESTILO_ANEL}>
                    {s.autorFoto
                      ? <img src={s.autorFoto} alt={s.autorNome} />
                      : <span className="chat-story-iniciais" style={VERDE_HOTEL}>{iniciais(s.autorNome)}</span>}
                  </span>
                  <small style={{ maxWidth: '100%' }}>{s.autorNome.split(' ')[0]}</small>
                </button>
              ))}
              <button className="chat-story-add" style={ESTILO_STORY} onClick={() => setPostandoStory(true)} aria-label={t(lang, 'chatPostarStory')}>
                <span className="chat-story-add-circulo" style={ESTILO_ANEL}>+</span>
                <small style={{ maxWidth: '100%' }}>{t(lang, 'chatSeuStory')}</small>
              </button>
            </div>

            <div className="chat-lista">
              {carregandoLista && conversas.length === 0 && <p className="muted chat-vazio" role="status">{t(lang, 'carregando')}</p>}
              {erroLista && conversas.length === 0 && !carregandoLista && (
                <div className="chat-vazio" role="alert">
                  <p className="msg erro">{erroLista}</p>
                  <button type="button" className="btn btn-gold btn-sm" onClick={() => { setCarregandoLista(true); carregarLista(); }}>{t(lang, 'tentarDeNovo')}</button>
                </div>
              )}
              {!carregandoLista && !erroLista && filtradas.length === 0 && (
                <p className="muted chat-vazio">
                  {busca.trim() ? BUSCA_SEM_RESULTADO[lang] : t(lang, 'chatSemConversas')}
                </p>
              )}
              {filtradas.map((c) => (
                <button key={c.canal} className={`chat-linha${canalAberto === c.canal ? ' ativa' : ''}`} onClick={() => { setCanalAberto(c.canal); setMensagens([]); }}>
                  <AvatarCanal canal={c.canal} />
                  <span className="chat-linha-texto">
                    <b>{t(lang, chaveCanal(c.canal))}</b>
                    <span>{previaMensagem(c.ultimaMensagem, lang) || t(lang, 'chatSemMensagemAinda')}</span>
                  </span>
                  <span className="chat-linha-direita">
                    <small>{fmtHora(c.ultimaHora)}</small>
                    {c.naoLidas > 0 && <span className="chat-bolinha">{c.naoLidas}</span>}
                  </span>
                </button>
              ))}
            </div>

            <footer className="chat-barra">
              <span className="chat-pilula" style={VERDE_HOTEL}>
                <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><path d="M21 11.5a8.38 8.38 0 0 1-.9 3.8 8.5 8.5 0 0 1-7.6 4.7 8.38 8.38 0 0 1-3.8-.9L3 21l1.9-5.7a8.38 8.38 0 0 1-.9-3.8 8.5 8.5 0 0 1 4.7-7.6 8.38 8.38 0 0 1 3.8-.9h.5a8.48 8.48 0 0 1 8 8v.5z" /></svg>
                {t(lang, 'chatConversas')}
                {totalNaoLidas > 0 && <span className="chat-pilula-bolinha">{totalNaoLidas}</span>}
              </span>
              <button className="chat-barra-ico" aria-label={t(lang, 'chatPostarStory')} onClick={() => setPostandoStory(true)}>
                <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><path d="M23 19a2 2 0 0 1-2 2H3a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h4l2-3h6l2 3h4a2 2 0 0 1 2 2z" /><circle cx="12" cy="13" r="4" /></svg>
              </button>
            </footer>
          </>
        </section>
        <section className="chat-painel-dir">
          {canalAberto ? (
          <>
            <header className="chat-conv-topo">
              <button className="chat-voltar" aria-label={t(lang, 'chatVoltar')} onClick={() => { setCanalAberto(null); setMensagens([]); }}>←</button>
              <AvatarCanal canal={canalAberto} />
              <div className="chat-conv-titulo">
                <b>{t(lang, chaveCanal(canalAberto))}</b>
                <small><i className="chat-online-dot" />{t(lang, 'chatOnline')}</small>
              </div>
              <button className="chat-barra-ico chat-conv-fechar" aria-label={t(lang, 'chatFechar')} onClick={onFechar}>✕</button>
            </header>

            <div className="chat-mensagens" ref={msgsRef}>
              {erroConversa && (
                <div className="chat-vazio" role="alert">
                  <p className="msg erro">{erroConversa}</p>
                  <button type="button" className="btn btn-gold btn-sm" onClick={() => { setErroConversa(''); setCanalAberto((c) => c); carregarLista(); }}>{t(lang, 'tentarDeNovo')}</button>
                </div>
              )}
              {!erroConversa && mensagens.length === 0 && <p className="muted chat-vazio">{t(lang, 'chatSemMensagens')}</p>}
              {mensagens.map((m) => (
                <div key={m.id} className={`chat-msg${m.remetenteTipo === 'HOSPEDE' ? ' minha' : ''}`} style={m.remetenteTipo === 'HOSPEDE' ? { ...VERDE_HOTEL, borderColor: '#0e3b2e' } : undefined}>
                  {m.foto && <img className="chat-msg-foto" src={m.foto} alt={t(lang, 'chatFoto')} />}
                  {m.texto && <p>{m.texto}</p>}
                  <small>{fmtHora(m.criadoEm)}</small>
                </div>
              ))}
            </div>

            {fotoMsg && (
              <div className="chat-anexo">
                <img src={fotoMsg} alt={t(lang, 'chatFoto')} />
                <button aria-label={t(lang, 'chatFechar')} onClick={() => setFotoMsg('')}>✕</button>
              </div>
            )}
            <footer className="chat-enviar">
              <input
                ref={inputFotoMsg}
                type="file"
                accept="image/jpeg,image/png,image/webp"
                hidden
                onChange={(e) => { void escolherFotoMsg(e.target.files?.[0]); e.target.value = ''; }}
              />
              <button className="chat-anexo-btn" aria-label={t(lang, 'chatFoto')} onClick={() => inputFotoMsg.current?.click()}>
                <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><rect x="3" y="3" width="18" height="18" rx="2" /><circle cx="9" cy="9" r="2" /><path d="m21 15-3.5-3.5L6 23" /></svg>
              </button>
              <input
                className="chat-texto"
                value={texto}
                onChange={(e) => setTexto(e.target.value)}
                onKeyDown={(e) => { if (e.key === 'Enter') void enviar(); }}
                placeholder={t(lang, 'chatDigite')} maxLength={1000}
                aria-label={t(lang, 'chatDigite')}
              />
              <button className="chat-enviar-btn" style={VERDE_HOTEL} aria-label={t(lang, 'chatEnviar')} disabled={enviando || (!texto.trim() && !fotoMsg)} onClick={() => void enviar()}>
                <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><path d="m22 2-7 20-4-9-9-4Z" /><path d="M22 2 11 13" /></svg>
              </button>
            </footer>
          </>
          ) : (
            <div className="chat-boasvindas">
              <img src={IMG.img13} alt="" />
              <h3>Imperial Palace</h3>
              <p>{t(lang, 'chatEscolhaConversa')}</p>
              <div className="chat-boasvindas-canais">
                {(['RECEPCAO', 'CONCIERGE', 'SPA', 'RESTAURANTE'] as CanalChat[]).map((canal) => (
                  <button key={canal} className="chat-boasvindas-canal" onClick={() => { setCanalAberto(canal); setMensagens([]); }}>
                    <AvatarCanal canal={canal} tamanho={18} />
                    {t(lang, chaveCanal(canal))}
                  </button>
                ))}
              </div>
            </div>
          )}
        </section>
      </div>

      {postandoStory && (
        <div className="chat-story-modal-fundo">
          <div className="chat-story-modal">
            <h3>{t(lang, 'chatPostarStory')}</h3>
            <input
              ref={inputFotoStory}
              type="file"
              accept="image/jpeg,image/png,image/webp"
              hidden
              onChange={async (e) => {
                const f = e.target.files?.[0];
                e.target.value = '';
                if (!f) return;
                const erroFoto = erroFotoArquivo(f);
                if (erroFoto) { notify(erroFoto); return; }
                try { setFotoStory(await redimensionarFoto(f)); } catch (err) { notify(err instanceof Error ? err.message : 'Não consegui ler a imagem.'); }
              }}
            />
            {fotoStory
              ? <img className="chat-story-previa" src={fotoStory} alt={t(lang, 'chatFoto')} />
              : (
                <button className="chat-story-escolher" onClick={() => inputFotoStory.current?.click()}>
                  {t(lang, 'chatEscolherFoto')}
                </button>
              )}
            <input
              value={legendaStory}
              onChange={(e) => setLegendaStory(e.target.value.slice(0, 200))}
              placeholder={t(lang, 'chatLegenda')}
              aria-label={t(lang, 'chatLegenda')}
              maxLength={200}
            />
            <div className="chat-story-acoes">
              <button className="btn btn-outline btn-sm" onClick={() => { setPostandoStory(false); setFotoStory(''); setLegendaStory(''); }}>{t(lang, 'cancelar')}</button>
              <button className="btn btn-gold btn-sm" disabled={!fotoStory || postando} onClick={() => void postar()}>{t(lang, 'chatPostarStory')}</button>
            </div>
          </div>
        </div>
      )}

      {storyAberto && (
        <div className="chat-story-viewer">
          <header>
            <span className="chat-story-viewer-autor">
              {storyAberto.autorFoto
                ? <img src={storyAberto.autorFoto} alt="" />
                : <span style={VERDE_HOTEL}>{iniciais(storyAberto.autorNome)}</span>}
              <b>{storyAberto.autorNome}</b>
            </span>
            <button aria-label={t(lang, 'chatFechar')} onClick={() => setStoryAberto(null)}>✕</button>
          </header>
          <img className="chat-story-viewer-foto" src={storyAberto.foto} alt={storyAberto.legenda || t(lang, 'chatFoto')} />
          {storyAberto.legenda && <p className="chat-story-viewer-legenda">{storyAberto.legenda}</p>}
          {storyAberto.meu && (
            <button className="chat-story-viewer-apagar" onClick={() => void apagarStory(storyAberto)}>
              {t(lang, 'chatRemoverStory')}
            </button>
          )}
        </div>
      )}
    </div>
  );
}

/** Seção "Chat" do painel da equipe: fila do canal + conversa + stories ativos. */
export function ChatEquipe({
  lang, notify,
}: {
  lang: Lang;
  notify: (m: string) => void;
}) {
  const [conversas, setConversas] = useState<ConversaChatResumo[]>([]);
  const [selecionada, setSelecionada] = useState<string | null>(null);
  const [detalhe, setDetalhe] = useState<{ hospedeNome?: string; hospedeFoto?: string; mensagens: MensagemChat[] } | null>(null);
  const [stories, setStories] = useState<StoryChat[]>([]);
  const [texto, setTexto] = useState('');
  const [fotoMsg, setFotoMsg] = useState('');
  const [enviando, setEnviando] = useState(false);
  const inputFoto = useRef<HTMLInputElement | null>(null);
  const msgsRef = useRef<HTMLDivElement | null>(null);

  const [erroFila, setErroFila] = useState('');
  const [carregandoFila, setCarregandoFila] = useState(true);
  const [erroConversaEq, setErroConversaEq] = useState('');
  const primeiraLeituraEqRef = useRef(true);
  const carregarFila = useCallback(() => {
    listarConversasEquipe()
      .then((cs) => { setConversas(cs); setErroFila(''); })
      .catch((e) => setErroFila(e instanceof Error ? e.message : 'Não consegui carregar a fila.'))
      .finally(() => setCarregandoFila(false));
  }, []);
  const carregarStories = useCallback(() => {
    listarStories().then(setStories).catch(() => undefined);
  }, []);

  useEffect(() => { carregarFila(); carregarStories(); }, [carregarFila, carregarStories]);
  useEffect(() => {
    const id = window.setInterval(() => { if (!document.hidden) carregarFila(); }, 4000);
    return () => window.clearInterval(id);
  }, [carregarFila]);

  useEffect(() => {
    if (!selecionada) return;
    let parado = false;
    primeiraLeituraEqRef.current = true;
    const ler = () => {
      if (document.hidden) return;
      abrirConversaEquipe(selecionada).then((d) => {
        if (parado) return;
        setErroConversaEq('');
        setDetalhe({ hospedeNome: d.hospedeNome, hospedeFoto: d.hospedeFoto, mensagens: d.mensagens ?? [] });
        marcarChatLidoEquipe(selecionada).catch(() => undefined);
      }).catch((e) => { if (!parado) setErroConversaEq(e instanceof Error ? e.message : 'Não consegui carregar a conversa.'); });
    };
    ler();
    const id = window.setInterval(ler, 3000);
    return () => { parado = true; window.clearInterval(id); };
  }, [selecionada]);

  useEffect(() => {
    rolarSePertoDoFim(msgsRef.current, primeiraLeituraEqRef.current);
    if ((detalhe?.mensagens.length ?? 0) > 0) primeiraLeituraEqRef.current = false;
  }, [detalhe?.mensagens.length]);

  async function enviar() {
    if (!selecionada || enviando) return;
    if (!texto.trim() && !fotoMsg) return;
    setEnviando(true);
    try {
      const m = await enviarMensagemEquipe(selecionada, texto.trim(), fotoMsg);
      setDetalhe((d) => (d ? { ...d, mensagens: [...d.mensagens, m] } : d));
      setTexto('');
      setFotoMsg('');
      carregarFila();
    } catch (e) {
      notify(e instanceof Error ? e.message : 'Não consegui enviar.');
    } finally {
      setEnviando(false);
    }
  }

  async function apagarMensagem(id: number) {
    if (!window.confirm('Apagar esta mensagem? Ela some para o hóspede também.')) return;
    try {
      await removerMensagemChat(id);
      setDetalhe((d) => (d ? { ...d, mensagens: d.mensagens.filter((m) => m.id !== id) } : d));
      notify(t(lang, 'chatMensagemRemovida'));
    } catch (e) {
      notify(e instanceof Error ? e.message : 'Não consegui remover a mensagem.');
    }
  }

  async function apagarStoryEquipe(story: StoryChat) {
    if (!window.confirm(`Apagar o story de ${story.autorNome}?`)) return;
    try {
      await removerStory(story.id);
      carregarStories();
      notify(t(lang, 'chatStoryRemovido'));
    } catch (e) {
      notify(e instanceof Error ? e.message : 'Não consegui remover o story.');
    }
  }

  const selecionadaResumo = conversas.find((c) => c.conversaId === selecionada) ?? null;

  return (
    <div className="chat-equipe">
      <div className="chat-equipe-paineis">
        <div className="chat-equipe-lista">
          {carregandoFila && conversas.length === 0 && <p className="muted" role="status">{t(lang, 'carregando')}</p>}
          {erroFila && conversas.length === 0 && !carregandoFila && (
            <div role="alert">
              <p className="msg erro">{erroFila}</p>
              <button type="button" className="btn btn-gold btn-sm" onClick={() => { setCarregandoFila(true); carregarFila(); }}>{t(lang, 'tentarDeNovo')}</button>
            </div>
          )}
          {!carregandoFila && !erroFila && conversas.length === 0 && <p className="muted">{t(lang, 'chatSemConversas')}</p>}
          {conversas.map((c) => (
            <button
              key={c.conversaId}
              className={`chat-equipe-linha${selecionada === c.conversaId ? ' ativa' : ''}`}
              onClick={() => { setSelecionada(c.conversaId); setDetalhe(null); }}
            >
              {c.hospedeFoto
                ? <img className="chat-equipe-avatar" src={c.hospedeFoto} alt="" />
                : <span className="chat-equipe-avatar-iniciais" style={VERDE_HOTEL}>{iniciais(c.hospedeNome ?? '?')}</span>}
              <span className="chat-linha-texto">
                <b>{c.hospedeNome ?? c.hospedeEmail}</b>
                <span>{previaMensagem(c.ultimaMensagem, lang) || '—'}</span>
              </span>
              <span className="chat-linha-direita">
                <small>{fmtHora(c.ultimaHora)}</small>
                {c.naoLidas > 0 && <span className="chat-bolinha">{c.naoLidas}</span>}
              </span>
            </button>
          ))}
        </div>

        <div className="chat-equipe-conversa">
          {!selecionada || !detalhe ? (
            erroConversaEq ? (
              <div className="chat-vazio" role="alert">
                <p className="msg erro">{erroConversaEq}</p>
                <button type="button" className="btn btn-gold btn-sm" onClick={() => { setErroConversaEq(''); carregarFila(); }}>{t(lang, 'tentarDeNovo')}</button>
              </div>
            ) : <p className="muted chat-vazio">{selecionada ? t(lang, 'carregando') : t(lang, 'chatSemConversas')}</p>
          ) : (
            <>
              <header className="chat-equipe-conv-topo">
                {detalhe.hospedeFoto
                  ? <img className="chat-equipe-avatar" src={detalhe.hospedeFoto} alt="" />
                  : <span className="chat-equipe-avatar-iniciais" style={VERDE_HOTEL}>{iniciais(detalhe.hospedeNome ?? '?')}</span>}
                <div>
                  <b>{detalhe.hospedeNome}</b>
                  <small className="muted">{selecionadaResumo ? t(lang, chaveCanal(selecionadaResumo.canal)) : ''}</small>
                </div>
              </header>
              <div className="chat-mensagens chat-equipe-msgs" ref={msgsRef}>
                {detalhe.mensagens.length === 0 && <p className="muted chat-vazio">{t(lang, 'chatSemMensagens')}</p>}
                {detalhe.mensagens.map((m) => (
                  <div key={m.id} className={`chat-msg${m.remetenteTipo === 'EQUIPE' ? ' minha' : ''}`} style={m.remetenteTipo === 'EQUIPE' ? { ...VERDE_HOTEL, borderColor: '#0e3b2e' } : undefined}>
                    {m.foto && <img className="chat-msg-foto" src={m.foto} alt={t(lang, 'chatFoto')} />}
                    {m.texto && <p>{m.texto}</p>}
                    <small>{fmtHora(m.criadoEm)}</small>
                    <button className="chat-msg-apagar" aria-label={t(lang, 'chatRemoverMensagem')} onClick={() => void apagarMensagem(m.id)}>✕</button>
                  </div>
                ))}
              </div>
              {fotoMsg && (
                <div className="chat-anexo">
                  <img src={fotoMsg} alt={t(lang, 'chatFoto')} />
                  <button aria-label={t(lang, 'chatFechar')} onClick={() => setFotoMsg('')}>✕</button>
                </div>
              )}
              <footer className="chat-enviar">
                <input
                  ref={inputFoto}
                  type="file"
                  accept="image/jpeg,image/png,image/webp"
                  hidden
                  onChange={async (e) => {
                    const f = e.target.files?.[0];
                    e.target.value = '';
                    if (!f) return;
                    const erroFoto = erroFotoArquivo(f);
                    if (erroFoto) { notify(erroFoto); return; }
                    try { setFotoMsg(await redimensionarFoto(f)); } catch (err) { notify(err instanceof Error ? err.message : 'Não consegui ler a imagem.'); }
                  }}
                />
                <button className="chat-anexo-btn" aria-label={t(lang, 'chatFoto')} onClick={() => inputFoto.current?.click()}>
                  <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><rect x="3" y="3" width="18" height="18" rx="2" /><circle cx="9" cy="9" r="2" /><path d="m21 15-3.5-3.5L6 23" /></svg>
                </button>
                <input
                  className="chat-texto"
                  value={texto}
                  onChange={(e) => setTexto(e.target.value)}
                  onKeyDown={(e) => { if (e.key === 'Enter') void enviar(); }}
                  placeholder={t(lang, 'chatResponder')} maxLength={1000}
                  aria-label={t(lang, 'chatResponder')}
                />
                <button className="chat-enviar-btn" style={VERDE_HOTEL} aria-label={t(lang, 'chatEnviar')} disabled={enviando || (!texto.trim() && !fotoMsg)} onClick={() => void enviar()}>
                  <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><path d="m22 2-7 20-4-9-9-4Z" /><path d="M22 2 11 13" /></svg>
                </button>
              </footer>
            </>
          )}
        </div>
      </div>

      <div className="chat-equipe-stories">
        <h3>{t(lang, 'chatStoriesAtivos')}</h3>
        {stories.length === 0 && <p className="muted">{t(lang, 'chatNenhumStory')}</p>}
        <div className="chat-equipe-stories-lista">
          {stories.map((s) => (
            <div key={s.id} className="chat-equipe-story">
              <img src={s.foto} alt={s.legenda || s.autorNome} />
              <b>{s.autorNome}</b>
              <small>{s.legenda}</small>
              <button className="btn btn-outline btn-sm" onClick={() => void apagarStoryEquipe(s)}>
                {t(lang, 'chatApagar')}
              </button>
            </div>
          ))}
        </div>
      </div>
    </div>
  );
}
