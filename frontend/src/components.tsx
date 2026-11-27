import { useEffect, useState, type ReactNode } from 'react';

// ---------- Modal genérico (janela grande centralizada) ----------
export function Modal({
  children,
  onFechar,
  grande,
  titulo,
}: {
  children: ReactNode;
  onFechar: () => void;
  grande?: boolean;
  titulo?: string;
}) {
  useEffect(() => {
    const f = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onFechar();
    };
    window.addEventListener('keydown', f);
    return () => window.removeEventListener('keydown', f);
  }, [onFechar]);
  return (
    <div className="modal-fundo" onClick={(e) => e.target === e.currentTarget && onFechar()}>
      <div className={`modal${grande ? ' grande' : ''}`} role="dialog" aria-modal="true">
        <button className="modal-fechar" onClick={onFechar} aria-label="Fechar">
          ✕
        </button>
        {titulo ? <h2 style={{ fontSize: '1.9rem', marginBottom: '.4rem' }}>{titulo}</h2> : null}
        {children}
      </div>
    </div>
  );
}

// ---------- Cronômetro regressivo (trava 15 min / PIX 30 min) ----------
export function Timer({ fimIso, onExpirar }: { fimIso: string; onExpirar?: () => void }) {
  const [seg, setSeg] = useState(0);
  useEffect(() => {
    if (!fimIso) return;
    const fim = new Date(fimIso).getTime();
    const tick = () => {
      const s = Math.max(0, Math.floor((fim - Date.now()) / 1000));
      setSeg(s);
      if (s === 0) onExpirar?.();
    };
    tick();
    const id = setInterval(tick, 1000);
    return () => clearInterval(id);
  }, [fimIso, onExpirar]);
  const mm = String(Math.floor(seg / 60)).padStart(2, '0');
  const ss = String(seg % 60).padStart(2, '0');
  return (
    <span className={`timer${seg <= 60 && seg > 0 ? ' urgente' : ''}`}>
      {mm}:{ss}
    </span>
  );
}

// ---------- Campo de formulário ----------
export function Campo({
  label,
  children,
}: {
  label: string;
  children: ReactNode;
}) {
  return (
    <div className="campo">
      <label>{label}</label>
      {children}
    </div>
  );
}

// ---------- Preferências do hóspede (modal "O que você quer na sua estadia?") ----------
export const PREFS_OPCOES = [
  { id: 'massagens', label: 'Massagens' },
  { id: 'descontos', label: 'Descontos' },
  { id: 'frigobar', label: 'Frigobar' },
  { id: 'cafe-quarto', label: 'Café da manhã no quarto' },
  { id: 'alergias', label: 'Alergias ou restrições' },
];

export function prefsParaJson(marcadas: string[], alergiasTexto: string): string {
  return JSON.stringify({ preferencias: marcadas, alergias: alergiasTexto });
}

export function jsonParaPrefs(json: string): { marcadas: string[]; alergias: string } {
  try {
    const o = JSON.parse(json || '{}');
    return {
      marcadas: Array.isArray(o.preferencias) ? o.preferencias : [],
      alergias: typeof o.alergias === 'string' ? o.alergias : '',
    };
  } catch {
    return { marcadas: [], alergias: '' };
  }
}
