// Tour 360° — visualização panorâmica por quarto (spec §14.4).
// Panorâmicas 2:1 do export (img-8..11). Renderização 2D com arraste para
// girar (background repeat-x) + zoom por roda/pinça + giro automático,
// com a foto img-3 como fallback — o mesmo plano de fallback do original.
import { useEffect, useRef, useState } from 'react';
import { PANOS } from './conteudoHotel';
import { t, type Lang } from './i18n';

export function Tour360({
  lang, tipo, quartoNumero, onFechar, onReservar,
}: {
  lang: Lang;
  tipo: string;
  quartoNumero: number;
  onFechar: () => void;
  onReservar: () => void;
}) {
  const pano = PANOS[tipo] ?? PANOS['Suíte Vista Piscina'];
  const [pos, setPos] = useState(0); // background-position-x em px
  const [zoom, setZoom] = useState(1);
  const [auto, setAuto] = useState(() => !document.documentElement.classList.contains('reduzir-animacoes') && !window.matchMedia('(prefers-reduced-motion: reduce)').matches);
  const [falhou, setFalhou] = useState(false);
  const arrastando = useRef(false);
  const ultimoX = useRef(0);
  const ponteiros = useRef(new Map<number, number>());
  const distanciaPinca = useRef(0);
  const posRef = useRef(0);
  posRef.current = pos;

  useEffect(() => {
    if (!auto) return;
    const id = setInterval(() => setPos((p) => p - 2), 40);
    return () => clearInterval(id);
  }, [auto]);

  // Pré-carrega o pano; se falhar, usa o fallback img-3.
  useEffect(() => {
    const img = new Image();
    img.onload = () => setFalhou(false);
    img.onerror = () => setFalhou(true);
    img.src = pano.pano;
  }, [pano.pano]);

  const src = falhou ? pano.fallback : pano.pano;

  function onPointerDown(e: React.PointerEvent) {
    arrastando.current = true;
    ultimoX.current = e.clientX;
    ponteiros.current.set(e.pointerId, e.clientX);
    setAuto(false);
    (e.target as HTMLElement).setPointerCapture(e.pointerId);
  }
  function onPointerMove(e: React.PointerEvent) {
    if (!arrastando.current) return;
    ponteiros.current.set(e.pointerId, e.clientX);
    if (ponteiros.current.size === 2) {
      const [a, b] = [...ponteiros.current.values()];
      const distancia = Math.abs(a - b);
      if (distanciaPinca.current > 0) {
        const fator = distancia / distanciaPinca.current;
        setZoom((z) => Math.min(2.5, Math.max(1, z * fator)));
      }
      distanciaPinca.current = distancia;
      return;
    }
    const dx = e.clientX - ultimoX.current;
    ultimoX.current = e.clientX;
    setPos((p) => p + dx);
  }
  function onPointerUp(e?: React.PointerEvent) {
    if (e) ponteiros.current.delete(e.pointerId);
    if (ponteiros.current.size < 2) distanciaPinca.current = 0;
    if (ponteiros.current.size === 0) arrastando.current = false;
  }
  function onTeclado(e: React.KeyboardEvent) {
    if (e.key === 'ArrowLeft') { e.preventDefault(); setAuto(false); setPos((p) => p + 60); }
    else if (e.key === 'ArrowRight') { e.preventDefault(); setAuto(false); setPos((p) => p - 60); }
    else if (e.key === '+' || e.key === '=') { e.preventDefault(); setZoom((z) => Math.min(2.5, z + 0.15)); }
    else if (e.key === '-') { e.preventDefault(); setZoom((z) => Math.max(1, z - 0.15)); }
    else if (e.key === '0') { e.preventDefault(); setZoom(1); setPos(0); }
  }

  return (
    <div className="modal-fundo" onClick={(e) => e.target === e.currentTarget && onFechar()}>
      <div className="modal grande tour-modal" role="dialog" aria-modal="true">
        <button className="modal-fechar" onClick={onFechar} aria-label={t(lang, 'fechar')}>✕</button>
        <h2 style={{ fontSize: '1.9rem', marginBottom: '.2rem' }}>{t(lang, 'tourTitulo')}</h2>
        <p className="muted" style={{ marginBottom: '1rem' }}>{t(lang, 'tourSub')}</p>
        <div
          className="tour-stage"
          tabIndex={0}
          role="application"
          aria-label={`${t(lang, 'tourTitulo')} — ${tipo}. Use as setas para girar, + e − para aproximar.`}
          onKeyDown={onTeclado}
          onPointerDown={onPointerDown}
          onPointerMove={onPointerMove}
          onPointerUp={onPointerUp}
          onPointerLeave={onPointerUp}
          onWheel={(e) => { if (e.ctrlKey) setZoom((z) => Math.min(2.5, Math.max(1, z + (e.deltaY < 0 ? 0.15 : -0.15)))); }}
          style={{
            backgroundImage: `url(${src})`,
            backgroundPositionX: `${pos}px`,
            backgroundSize: `${zoom * 100}% 100%`,
          }}
        >
          <span className="tour-selo">{t(lang, 'tourSelo')}</span>
          <span className="tour-dica">{t(lang, 'tourDica')}</span>
        </div>
        <div className="tour-barra">
          <span className="chip ativo">{t(lang, 'tourVisao')}</span>
          <button
            className="chip"
            aria-pressed={auto}
            onClick={() => setAuto((v) => !v)}
          >
            {t(lang, 'tourGiro')}: {auto ? t(lang, 'tourLigado') : t(lang, 'tourDesligado')}
          </button>
        </div>
        <div className="tour-rodape">
          <span>{pano.specs}</span>
          <button className="btn btn-gold" onClick={onReservar}>
            {t(lang, 'tourReservar')}
          </button>
        </div>
        <p className="muted" style={{ marginTop: '.6rem' }}>
          Quarto {quartoNumero} · {tipo}
        </p>
      </div>
    </div>
  );
}
