import { useCallback, useEffect, useMemo, useState } from 'react';
import {
  BRL, ehHospede, getNotificacoes, guardarSessao, hojeMais, lerSessao, listarQuartos,
  logout, mapaQuartos, marcarNotificacoesLidas,
  type Notificacao, type Quarto, type QuartoMapa, type Reserva, type Sessao,
} from './api';
import { AuthModal } from './Auth';
import { Assistente } from './Assistant';
import { BookingModal, CheckinModal, CheckoutModal } from './Booking';
import { StayModal } from './Stay';
import { AdminPanel } from './Admin';
import { Tour360 } from './Tour360';
import { DEPOIMENTOS, EXPERIENCIAS, FOTO_TIPO, GALERIA, GALERIA_VIDEOS, IMG, VIDEO, type GaleriaCat } from './data';
import { LANGS, t, type Lang } from './i18n';

const ORDEM_TIPOS = ['Deluxe', 'Vista Piscina', 'Imperial', 'Suíte Família'];
const CAMA_TIPO: Record<string, string> = {
  Deluxe: '1 cama King',
  'Vista Piscina': '1 cama King',
  Imperial: 'King + sala',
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

function Coroa() {
  return (
    <svg width="36" height="26" viewBox="0 0 36 26" fill="none" aria-hidden="true">
      <path d="M1 22 L10 6 L15 14 L18 3 L21 14 L26 6 L35 22 Z" stroke="#ffffff" strokeWidth="1.7" fill="none" strokeLinejoin="round" />
      <path d="M1 24.5 H35" stroke="#ffffff" strokeWidth="1.7" />
    </svg>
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
      <video className="offer-video" src={VIDEO.oferta} poster={IMG.offerPoster} autoPlay muted loop playsInline aria-label="Vídeo da oferta" />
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
  const [lang, setLang] = useState<Lang>('pt');
  const [sessao, setSessao] = useState<Sessao | null>(() => lerSessao());
  const [solido, setSolido] = useState(false);
  const [menuAberto, setMenuAberto] = useState(false);
  const [quartos, setQuartos] = useState<Quarto[]>([]);
  const [mapa, setMapa] = useState<QuartoMapa[]>([]);
  const [erroQuartos, setErroQuartos] = useState(false);

  const [checkin, setCheckin] = useState(hojeMais(2));
  const [checkout, setCheckout] = useState(hojeMais(4));
  const [hospedes, setHospedes] = useState(2);
  const [destino, setDestino] = useState<'beira' | 'serra'>('beira');

  const [authAberto, setAuthAberto] = useState(false);
  const [stayAberto, setStayAberto] = useState(false);
  const [adminAberto, setAdminAberto] = useState(false);
  const [booking, setBooking] = useState<{ quarto: number } | null>(null);
  const [checkinReserva, setCheckinReserva] = useState<Reserva | null>(null);
  const [checkoutReserva, setCheckoutReserva] = useState<Reserva | null>(null);
  const [tour, setTour] = useState<{ numero: number; tipo: string } | null>(null);

  const [notifs, setNotifs] = useState<Notificacao[]>([]);
  const [naoLidas, setNaoLidas] = useState(0);
  const [sinoAberto, setSinoAberto] = useState(false);

  const [toast, setToast] = useState('');
  const notify = useCallback((m: string) => {
    setToast(m);
    setTimeout(() => setToast(''), 4200);
  }, []);

  const [depoIdx, setDepoIdx] = useState(0);
  const [galeriaFiltro, setGaleriaFiltro] = useState<GaleriaCat>('todos');
  const [lightbox, setLightbox] = useState<number | null>(null);
  const [andarMapa, setAndarMapa] = useState(4);
  const [quartoSelMapa, setQuartoSelMapa] = useState(402);

  useEffect(() => {
    const f = () => setSolido(window.scrollY > 40);
    window.addEventListener('scroll', f);
    f();
    return () => window.removeEventListener('scroll', f);
  }, []);

  useEffect(() => {
    listarQuartos().then(setQuartos).catch(() => setErroQuartos(true));
    mapaQuartos().then(setMapa).catch(() => setErroQuartos(true));
  }, []);

  const carregarNotifs = useCallback(() => {
    getNotificacoes()
      .then((n) => { setNotifs(n.notificacoes); setNaoLidas(n.naoLidas); })
      .catch(() => undefined);
  }, []);
  useEffect(carregarNotifs, [carregarNotifs, sessao]);

  useEffect(() => {
    const io = new IntersectionObserver(
      (es) => es.forEach((e) => e.isIntersecting && e.target.classList.add('visivel')),
      { threshold: 0.15 },
    );
    document.querySelectorAll('.reveal').forEach((el) => io.observe(el));
    return () => io.disconnect();
  }, [quartos, mapa]);

  const tipos = useMemo(() => {
    const vistos = new Map<string, Quarto>();
    for (const q of quartos) if (!vistos.has(q.tipo)) vistos.set(q.tipo, q);
    return [...vistos.values()].sort((a, b) => ORDEM_TIPOS.indexOf(a.tipo) - ORDEM_TIPOS.indexOf(b.tipo));
  }, [quartos]);

  const mapaAndar = useMemo(
    () => mapa.filter((q) => Math.floor(q.numero / 100) === andarMapa),
    [mapa, andarMapa],
  );

  const galeriaFiltrada = useMemo(
    () => (galeriaFiltro === 'todos' ? GALERIA : GALERIA.filter((g) => g.categoria === galeriaFiltro)),
    [galeriaFiltro],
  );

  const depo = DEPOIMENTOS[depoIdx];
  const detalhe = mapa.find((q) => q.numero === quartoSelMapa) ?? mapa.find((q) => q.numero === 402);
  const noites = noitesEntre(checkin, checkout);
  const totalDiarias = detalhe ? detalhe.diaria * noites : 0;
  const taxa = totalDiarias * 0.1;
  const total = totalDiarias + taxa;
  // Conflito do 402: reserva futura semeada (hoje+3 → hoje+5) — mesmas datas do mock.
  const conflito402 =
    quartoSelMapa === 402 && checkin < hojeMais(5) && checkout > hojeMais(3);

  async function sair() {
    if (sessao) await logout(sessao.token);
    guardarSessao(null);
    setSessao(null);
    setAdminAberto(false);
    setStayAberto(false);
    notify('Você saiu. Até logo!');
  }

  const recarregarMapa = () => mapaQuartos().then(setMapa).catch(() => undefined);
  const fecharMenu = () => setMenuAberto(false);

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
          <a href="#galeria" onClick={fecharMenu}>{t(lang, 'galeria')}</a>
          <a href="#mapa" onClick={fecharMenu}>{t(lang, 'mapa')}</a>
          <a href="#vantagens" onClick={fecharMenu}>{t(lang, 'sobre')}</a>
          <a href="#contato" onClick={fecharMenu}>{t(lang, 'contato')}</a>
          {sessao && ehHospede(sessao) && (
            <a className="so-mobile" onClick={() => { fecharMenu(); setStayAberto(true); }}>{t(lang, 'minhaEstadia')}</a>
          )}
          {sessao && !ehHospede(sessao) && (
            <a className="so-mobile" onClick={() => { fecharMenu(); setAdminAberto(true); }}>{t(lang, 'areaAdmin')}</a>
          )}
          {sessao ? (
            <a className="so-mobile" onClick={() => { fecharMenu(); void sair(); }}>{t(lang, 'sair')}</a>
          ) : (
            <a className="so-mobile" onClick={() => { fecharMenu(); setAuthAberto(true); }}>{t(lang, 'entrar')}</a>
          )}
        </nav>
        <div className="topo-acoes" style={{ marginLeft: 'auto' }}>
          <button
            className="sino"
            aria-label={t(lang, 'notificacoes')}
            onClick={() => { setSinoAberto((v) => !v); if (!sinoAberto) carregarNotifs(); }}
          >
            <svg width="19" height="19" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><path d="M18 8a6 6 0 0 0-12 0c0 7-3 9-3 9h18s-3-2-3-9" /><path d="M13.7 21a2 2 0 0 1-3.4 0" /></svg>
            {naoLidas > 0 && <span className="bolinha">{naoLidas}</span>}
          </button>
          <select className="lang-sel" value={lang} onChange={(e) => setLang(e.target.value as Lang)} aria-label="Idioma">
            {LANGS.map((l) => <option key={l.code} value={l.code}>{l.label}</option>)}
          </select>
          {sessao ? (
            <>
              <span className="user-chip">
                <span className="who"><b>{sessao.nome.split(' ')[0]}</b><span>{sessao.cargo}</span></span>
                {!ehHospede(sessao) && (
                  <button className="btn btn-ghost btn-sm" onClick={() => setAdminAberto(true)}>{t(lang, 'areaAdmin')}</button>
                )}
              </span>
              <button className="btn btn-ghost btn-sm" onClick={() => void sair()}>{t(lang, 'sair')}</button>
            </>
          ) : (
            <button className="btn btn-ghost btn-sm" onClick={() => setAuthAberto(true)}>
              {t(lang, 'entrar')}
            </button>
          )}
          <a className="btn btn-gold btn-sm book" href="#mapa">{t(lang, 'reservarAgora')} →</a>
          <button className="menu-btn" aria-label="Abrir menu" onClick={() => setMenuAberto((v) => !v)}>☰</button>
        </div>
        {sinoAberto && (
          <div className="sino-painel">
            <header>
              <h3>{t(lang, 'notificacoes')}</h3>
              <button
                onClick={async () => {
                  await marcarNotificacoesLidas();
                  setNaoLidas(0);
                  setNotifs((ns) => ns.map((n) => ({ ...n, lida: true })));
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
        )}
      </header>

      {/* HERO */}
      <section className="hero" id="inicio">
        <video className="hero-video" src={VIDEO.hero} poster={IMG.img1} autoPlay muted loop playsInline preload="auto" aria-label="Vídeo da vila do Imperial Palace com piscina infinita sobre o penhasco, ao pôr do sol sobre o mar, passando sem parar" />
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
              if (checkout <= checkin) { notify('O check-out precisa ser depois do check-in.'); return; }
              document.querySelector('#mapa')?.scrollIntoView({ behavior: 'smooth' });
              notify('Disponibilidade atualizada');
            }}
          >
            <label>
              {t(lang, 'destino')}
              <select value={destino} onChange={(e) => setDestino(e.target.value as 'beira' | 'serra')}>
                <option value="beira">{t(lang, 'destinoBeiraMar')}</option>
                <option value="serra">{t(lang, 'destinoSerra')}</option>
              </select>
            </label>
            <label>
              {t(lang, 'checkin')}
              <input type="date" lang="pt-BR" value={checkin} min={hojeMais(0)} onChange={(e) => setCheckin(e.target.value)} required />
            </label>
            <label>
              {t(lang, 'checkout')}
              <input type="date" lang="pt-BR" value={checkout} min={hojeMais(1)} onChange={(e) => setCheckout(e.target.value)} required />
            </label>
            <label>
              {t(lang, 'hospedes')}
              <select value={hospedes} onChange={(e) => setHospedes(+e.target.value)}>
                {[1, 2, 3, 4].map((n) => (
                  <option key={n} value={n}>{n} {n === 1 ? t(lang, 'adulto') : t(lang, 'adultos')}</option>
                ))}
              </select>
            </label>
            <button type="submit" className="btn btn-gold">{t(lang, 'buscarQuartos')} →</button>
          </form>
        </div>
        <a className="scroll-cue" href="#quartos" aria-label="Rolar para os quartos">↓</a>
      </section>

      {/* TRUST BAR */}
      <div className="trustbar">
        <div className="trust-grid">
          {[
            { t: 'trust1T', s: 'trust1S' },
            { t: 'trust2T', s: 'trust2S' },
            { t: 'trust3T', s: 'trust3S' },
            { t: 'trust4T', s: 'trust4S' },
            { t: 'trust5T', s: 'trust5S' },
          ].map((it) => (
            <div className="trust-item" key={it.t}>
              <b>{t(lang, it.t)}</b>
              <span>{t(lang, it.s)}</span>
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
          {erroQuartos && <p className="msg erro">{t(lang, 'erroCarregar')}</p>}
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
                    {BRL(q.diaria)} <small>{t(lang, 'porNoite')}</small>
                  </p>
                  <div className="linha">
                    <button
                      className="btn btn-outline btn-sm"
                      onClick={() => setTour({ numero: q.numero, tipo: q.tipo })}
                    >
                      {t(lang, 'tour360')}
                    </button>
                    <button
                      className="gobtn"
                      aria-label={`${t(lang, 'verNoMapa')} — ${q.nome}`}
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
            <div className="fact"><b>4</b><span>categorias de quartos e suítes, de 32 m² a 68 m²</span></div>
            <div className="fact"><b>R$ 500</b><span>diária inicial — até R$ 1.250 na Suíte Imperial</span></div>
            <div className="fact"><b>5</b><span>hóspedes na Suíte Família, a maior para grupos e famílias</span></div>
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
                {[3, 4, 5].map((a) => (
                  <button key={a} className={`tab${andarMapa === a ? ' ativo' : ''}`} onClick={() => setAndarMapa(a)}>
                    {a}º {t(lang, 'andar')}
                  </button>
                ))}
              </div>
              <div className="legenda">
                <span><i className="lg livre" />{t(lang, 'legendaLivre')}</span>
                <span><i className="lg ocupado" />{t(lang, 'legendaOcupado')}</span>
                <span><i className="lg selecionado" />{t(lang, 'legendaSelecionado')}</span>
                <span><i className="lg limpeza" />{t(lang, 'legendaLimpeza')}</span>
              </div>
              <div className="mapa-grade">
                {mapaAndar.map((q) => (
                  <div key={q.numero}>
                    <button
                      type="button"
                      className={`mapa-quarto${q.ocupado ? ' ocupado' : ''}${quartoSelMapa === q.numero ? ' selecionado' : ''}`}
                      disabled={q.ocupado}
                      onClick={() => setQuartoSelMapa(q.numero)}
                    >
                      <strong>{q.numero}</strong>
                      <small>{q.tipo}</small>
                      <small>{BRL(q.diaria)}/noite</small>
                      <small>{q.ocupado ? t(lang, 'quartoOcupado') : t(lang, 'livre')}</small>
                    </button>
                    {q.ocupado && (
                      <div className="aviso-ocupado">
                        <span className="sino-ico">🔔</span> {t(lang, 'quartoOcupado')}
                        {q.ocupadoAte ? ` · ${t(lang, 'ocupadoAte')} ${q.ocupadoAte}` : ''}
                      </div>
                    )}
                  </div>
                ))}
              </div>
              <div className="poolband">{t(lang, 'piscinaBand')}</div>
              <p className="mapa-nota">{t(lang, 'mapaNota')}</p>
              <div className="mapfill">
                <h3>{t(lang, 'mapfillT')}</h3>
                <p>{t(lang, 'mapfill1')}</p>
                <p>{t(lang, 'mapfill2')}</p>
                <p>{t(lang, 'mapfill3')}</p>
              </div>
            </div>
            <aside className="detail" id="detail">
              {detalhe && (
                <>
                  <img src={detalhe.foto} alt={detalhe.nome} loading="lazy" />
                  <div className="detail-corpo">
                    <p className="kicker">{Math.floor(detalhe.numero / 100)}º {t(lang, 'andar')} · {detalhe.vista === 'Piscina' ? 'Vista piscina' : detalhe.vista}</p>
                    <h3>Quarto {detalhe.numero} — {detalhe.nome}</h3>
                    <p className="muted">{CAMA_TIPO[detalhe.tipo] ?? ''} · {detalhe.capacidade} hóspedes · {detalhe.metragemM2} m² · {detalhe.descricao}</p>
                    <p className="datas">
                      {t(lang, 'checkin')}: <b>{fmtData(checkin)}</b> · {t(lang, 'checkout')}: <b>{fmtData(checkout)}</b>
                    </p>
                    {conflito402 && (
                      <div className="warnbox">
                        <b>Conflito de datas neste quarto.</b>
                        <p>O 402 já foi vendido a partir de {fmtData(hojeMais(3))} para outro hóspede. O 405, do mesmo padrão e também de frente para a piscina, está livre nas suas datas.</p>
                        <button className="btn btn-gold btn-sm" onClick={() => setQuartoSelMapa(405)}>Mudar para o 405</button>
                      </div>
                    )}
                    <div className="totais">
                      <div><span>{t(lang, 'diariaX').replace('{n}', String(noites))}</span><b>{BRL(totalDiarias)}</b></div>
                      <div><span>{t(lang, 'taxaServico')} (10%)</span><b>{BRL(taxa)}</b></div>
                      <div className="total"><span>{t(lang, 'totalGeral')}</span><b>{BRL(total)}</b></div>
                    </div>
                    <div className="linha">
                      <button className="btn btn-outline" onClick={() => setTour({ numero: detalhe.numero, tipo: detalhe.tipo })}>{t(lang, 'ver360')}</button>
                    </div>
                    <button className="btn btn-gold btn-block" onClick={() => setBooking({ quarto: detalhe.numero })} style={{ marginTop: '.6rem' }}>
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

      {/* EXPERIÊNCIAS */}
      <section className="secao faixa exp-bg" id="experiencias">
        <div className="interno">
          <div className="exp-grid">
            <div className="exp-photo">
              <video src={VIDEO.resort} poster={IMG.img5} autoPlay muted loop playsInline aria-label="Vídeo aéreo do resort à beira-mar, com o mar turquesa em movimento contínuo" />
              <div className="exp-overlay">
                <p className="kicker" style={{ color: '#ffd9a0' }}>{t(lang, 'expKicker')}</p>
                <h2>{t(lang, 'expTitulo')}</h2>
                <p>{t(lang, 'expTexto')}</p>
                <p className="exp-local">{t(lang, 'expLocal')}</p>
                <a className="btn btn-branco" href="#mapa">{t(lang, 'expBotao')}</a>
              </div>
            </div>
            <div className="exp-side">
              <h2>{t(lang, 'expTitulo2')}</h2>
              <p className="muted">{t(lang, 'expSub')}</p>
              <div className="exp-cards">
                {EXPERIENCIAS.map((e) => (
                  <article className="exp-card" key={e.tituloKey}>
                    <img src={e.foto} alt={t(lang, e.tituloKey)} loading="lazy" />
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
            <div className="advphoto">
              <img src={IMG.img1} alt="Piscina infinita ao entardecer" loading="lazy" />
            </div>
            <div id="avaliacoes">
              <div className="depo-wrap">
                <div className="depo-card">
                  <span className="depo-aspas">“</span>
                  <div className="depo-estrelas" aria-label="5 de 5 estrelas">★★★★★</div>
                  <span className="depo-avatar" aria-hidden="true">{depo.inicial}</span>
                  <blockquote>&ldquo;{depo.texto}&rdquo;</blockquote>
                  <p className="quem">{depo.nome}</p>
                  <p className="onde">{depo.local}</p>
                </div>
                <div className="depo-nav">
                  <button aria-label="Anterior" onClick={() => setDepoIdx((depoIdx + DEPOIMENTOS.length - 1) % DEPOIMENTOS.length)}>←</button>
                  <span>{depoIdx + 1} / {DEPOIMENTOS.length}</span>
                  <button aria-label="Próximo" onClick={() => setDepoIdx((depoIdx + 1) % DEPOIMENTOS.length)}>→</button>
                </div>
              </div>
              <div className="revfill">
                <b>{t(lang, 'revTitulo')}</b>
                <p>{t(lang, 'revTexto')}</p>
              </div>
            </div>
          </div>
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
              {t(lang, 'estLocked')}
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

      {/* BASTIDORES */}
      <section className="secao faixa gestao-bg" id="gestao">
        <div className="interno" style={{ textAlign: 'center' }}>
          <p className="kicker">{t(lang, 'gestKicker')}</p>
          <h2>{t(lang, 'gestTituloA')} <em>{t(lang, 'gestTituloB')}</em></h2>
          <p className="secao-sub" style={{ marginLeft: 'auto', marginRight: 'auto' }}>{t(lang, 'gestSub')}</p>
          <div className="stats">
            <div className="stat"><b>80%</b><span>{t(lang, 'statOcup')}</span></div>
            <div className="stat"><b>R$ 500</b><span>{t(lang, 'statDiaria')}</span></div>
            <div className="stat"><b>R$ 400</b><span>{t(lang, 'statRevpar')}</span></div>
            <div className="stat"><b>50</b><span>{t(lang, 'statEquipe')}</span></div>
          </div>
          <div className="setores">
            {SETORES.map((s) => <span className="setor-pill" key={s}>{s}</span>)}
          </div>
          <p className="gest-texto">{t(lang, 'gestTexto')}</p>
          <button className="btn btn-gold" onClick={() => setAuthAberto(true)}>{t(lang, 'entrarEquipe')}</button>
        </div>
      </section>

      <OfferBand lang={lang} />

      {/* SEU PAINEL */}
      <section className="secao faixa painel-bg" id="painel">
        <div className="interno">
          <p className="kicker">{t(lang, 'painelKicker')}</p>
          <h2>{t(lang, 'painelTitulo')}</h2>
          <p className="secao-sub">{t(lang, 'painelSub')}</p>
          {!sessao && (
            <div>
              <p>{t(lang, 'painelEntrar')}</p>
              <button className="btn btn-gold" style={{ marginTop: '.8rem' }} onClick={() => setAuthAberto(true)}>{t(lang, 'entrarEquipe')}</button>
            </div>
          )}
          {sessao && ehHospede(sessao) && (
            <div>
              <p><strong>{sessao.nome}</strong> · {sessao.cargo}</p>
              <div className="linha" style={{ marginTop: '.8rem' }}>
                <a className="btn btn-gold" href="#mapa">{t(lang, 'escolherQuarto')}</a>
                <button className="btn btn-outline" onClick={() => setStayAberto(true)}>{t(lang, 'irEstadia')}</button>
              </div>
            </div>
          )}
          {sessao && !ehHospede(sessao) && (
            <div>
              <p><strong>{sessao.nome}</strong> · {sessao.cargo} · {sessao.setor ?? ''}</p>
              <button className="btn btn-gold" style={{ marginTop: '.8rem' }} onClick={() => setAdminAberto(true)}>{t(lang, 'abrirAdmin')}</button>
            </div>
          )}
        </div>
      </section>

      {/* GALERIA */}
      <section className="secao" id="galeria" style={{ paddingTop: 0 }}>
        <p className="kicker">{t(lang, 'galeriaKicker')}</p>
        <h2>{t(lang, 'galeriaH2A')} <em>{t(lang, 'galeriaH2B')}</em></h2>
        <p className="secao-sub">{t(lang, 'galeriaSub2')}</p>
        <h3 style={{ margin: '1.4rem 0 .8rem' }}>{t(lang, 'galVideosT')}</h3>
        <div className="galeria-videos">
          {GALERIA_VIDEOS.map((v) => (
            <figure
              key={v.video}
              className="galeria-video"
              onClick={(e) => {
                const vid = (e.currentTarget.querySelector('video') as HTMLVideoElement | null);
                if (vid) { if (vid.paused) void vid.play(); else vid.pause(); }
              }}
            >
              <video src={v.video} poster={v.poster} autoPlay muted loop playsInline />
              <span className="duracao">{v.duracao}</span>
              <figcaption>{v.titulo}</figcaption>
            </figure>
          ))}
        </div>
        <div className="filtros" style={{ marginTop: '1.6rem' }}>
          {(['todos', 'quartos', 'spa', 'piscina', 'restaurante', 'lazer'] as GaleriaCat[]).map((f) => (
            <button key={f} className={`chip${galeriaFiltro === f ? ' ativo' : ''}`} onClick={() => setGaleriaFiltro(f)}>
              {t(lang, f)}
            </button>
          ))}
        </div>
        <div className="galeria-grade">
          {galeriaFiltrada.map((g, i) => (
            <figure key={g.foto + i} className="galeria-item" onClick={() => setLightbox(i)}>
              <img src={g.foto} alt={g.titulo} loading="lazy" />
              <figcaption>{g.titulo}</figcaption>
            </figure>
          ))}
        </div>
      </section>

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
            <a href="#mapa">{t(lang, 'mapa')}</a>
            <a href="#vantagens">{t(lang, 'sobre')}</a>
            <a href="#contato">{t(lang, 'contato')}</a>
            <a href="#galeria">{t(lang, 'galeria')}</a>
          </nav>
          <div className="social">
            {['Instagram', 'Facebook', 'X', 'YouTube', 'Pinterest'].map((s) => (
              <a key={s} href="#contato" aria-label={s}>{s[0]}</a>
            ))}
          </div>
        </div>
        <div className="fine">
          <span>© 2026 Imperial Palace Hotels &amp; Resorts. Todos os direitos reservados.</span>
          <span><a href="#contato">Política de privacidade</a> · <a href="#contato">Termos &amp; condições</a></span>
        </div>
      </footer>

      {lightbox !== null && (
        <div className="lightbox" onClick={() => setLightbox(null)}>
          <button onClick={() => setLightbox(null)} aria-label={t(lang, 'fechar')}>✕</button>
          <button
            className="lb-nav lb-prev"
            aria-label="Anterior"
            onClick={(e) => { e.stopPropagation(); setLightbox((lightbox + galeriaFiltrada.length - 1) % galeriaFiltrada.length); }}
          >
            ‹
          </button>
          <button
            className="lb-nav lb-next"
            aria-label="Próximo"
            onClick={(e) => { e.stopPropagation(); setLightbox((lightbox + 1) % galeriaFiltrada.length); }}
          >
            ›
          </button>
          <img src={galeriaFiltrada[lightbox].foto} alt={galeriaFiltrada[lightbox].titulo} />
          <p>{galeriaFiltrada[lightbox].titulo} · {lightbox + 1} / {galeriaFiltrada.length}</p>
        </div>
      )}

      {tour && (
        <Tour360
          lang={lang}
          tipo={tour.tipo}
          quartoNumero={tour.numero}
          onFechar={() => setTour(null)}
          onReservar={() => { setTour(null); setQuartoSelMapa(tour.numero); setBooking({ quarto: tour.numero }); }}
        />
      )}

      {authAberto && (
        <AuthModal
          lang={lang}
          onFechar={() => setAuthAberto(false)}
          onLogin={(s) => { setSessao(s); carregarNotifs(); }}
          notify={notify}
        />
      )}

      {booking && (
        <BookingModal
          lang={lang}
          sessao={sessao}
          mapa={mapa}
          quartoInicial={booking.quarto}
          checkin={checkin}
          checkout={checkout}
          onFechar={() => { setBooking(null); recarregarMapa(); }}
          notify={notify}
          onReservaPaga={() => recarregarMapa()}
        />
      )}

      {stayAberto && sessao && ehHospede(sessao) && (
        <StayModal
          lang={lang}
          sessao={sessao}
          onFechar={() => setStayAberto(false)}
          notify={notify}
          onCheckin={(r) => { setStayAberto(false); setCheckinReserva(r); }}
          onCheckout={(r) => { setStayAberto(false); setCheckoutReserva(r); }}
        />
      )}

      {checkinReserva && (
        <CheckinModal
          lang={lang}
          reserva={checkinReserva}
          onFechar={() => setCheckinReserva(null)}
          notify={notify}
          onFeito={() => recarregarMapa()}
        />
      )}

      {checkoutReserva && (
        <CheckoutModal
          lang={lang}
          reserva={checkoutReserva}
          onFechar={() => setCheckoutReserva(null)}
          notify={notify}
          onFeito={() => recarregarMapa()}
        />
      )}

      {adminAberto && sessao && !ehHospede(sessao) && (
        <AdminPanel
          lang={lang}
          sessao={sessao}
          onVoltar={() => setAdminAberto(false)}
          notify={notify}
        />
      )}

      <Assistente
        lang={lang}
        sessao={sessao}
        onAbrirEstadia={() => setStayAberto(true)}
        onAbrirMapa={() => document.querySelector('#mapa')?.scrollIntoView({ behavior: 'smooth' })}
        onAbrirAdmin={() => setAdminAberto(true)}
      />

      <div className={`toast${toast ? ' mostrar' : ''}`}>{toast}</div>
    </>
  );
}
