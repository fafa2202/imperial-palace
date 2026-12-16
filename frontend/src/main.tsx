import { Component, StrictMode, type ReactNode } from 'react';
import { createRoot } from 'react-dom/client';
import App from './App';
import './styles.css';

// Imagem quebrada (404) nunca vira ícone quebrado na tela: cai para a
// foto do hero uma vez; se ela também falhar, some sem quebrar o layout.
window.addEventListener('error', (e) => {
  const alvo = e.target as HTMLElement | null;
  if (alvo && alvo.tagName === 'IMG') {
    const img = alvo as HTMLImageElement;
    if (!img.dataset.fallbackAplicado) {
      img.dataset.fallbackAplicado = '1';
      img.src = `${import.meta.env.BASE_URL}media/hero.jpg`;
    } else {
      img.style.display = 'none';
    }
  }
}, true);

/** Última linha de defesa: erro de renderização mostra saída, não tela branca. */
class FronteiraDeErro extends Component<{ children: ReactNode }, { quebrou: boolean }> {
  state = { quebrou: false };
  static getDerivedStateFromError() { return { quebrou: true }; }
  render() {
    if (!this.state.quebrou) return this.props.children;
    return (
      <main style={{ minHeight: '100dvh', display: 'flex', alignItems: 'center', justifyContent: 'center', background: '#0f1f1a', color: '#f5eeda', padding: '1.5rem', fontFamily: 'Poppins, sans-serif' }}>
        <div style={{ maxWidth: 440, textAlign: 'center' }}>
          <h1 style={{ fontFamily: "'Playfair Display', serif", marginBottom: '.6rem' }}>Imperial Palace</h1>
          <p>Algo não carregou direito por aqui. Recarregar costuma resolver — sua reserva e sua conta estão salvas no servidor.</p>
          <p style={{ display: 'flex', gap: '.6rem', justifyContent: 'center', flexWrap: 'wrap', marginTop: '1.2rem' }}>
            <button type="button" onClick={() => window.location.reload()} style={{ background: '#c9a227', color: '#241a05', border: 'none', borderRadius: 999, padding: '.8rem 1.4rem', fontWeight: 700, cursor: 'pointer', minHeight: 44 }}>Recarregar a página</button>
            <button type="button" onClick={() => { try { localStorage.removeItem('imperial-sessao'); } catch { /* sem storage */ } window.location.reload(); }} style={{ background: 'transparent', color: '#f5eeda', border: '1px solid #c9a227', borderRadius: 999, padding: '.8rem 1.4rem', fontWeight: 600, cursor: 'pointer', minHeight: 44 }}>Sair e recarregar</button>
          </p>
        </div>
      </main>
    );
  }
}

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <FronteiraDeErro>
      <App />
    </FronteiraDeErro>
  </StrictMode>,
);
