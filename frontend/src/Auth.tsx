import { useState } from 'react';
import { cadastroCliente, guardarSessao, login, salvarPreferencias, type Sessao } from './api';
import { Modal, Campo, PREFS_OPCOES, prefsParaJson } from './components';
import type { Lang } from './i18n';
import { t } from './i18n';

export function AuthModal({
  lang,
  emailInicial,
  modoInicial,
  onFechar,
  onLogin,
  notify,
  onConsultarReserva,
}: {
  lang: Lang;
  /** E-mail já preenchido (a assistente abre o login com ele) e modo inicial. */
  emailInicial?: string;
  modoInicial?: 'login' | 'cadastro';
  onFechar: () => void;
  onLogin: (s: Sessao) => void;
  notify: (m: string) => void;
  /** Abre a consulta pública por código + e-mail (sem login). */
  onConsultarReserva?: () => void;
}) {
  const [modo, setModo] = useState<'login' | 'cadastro'>(modoInicial ?? 'login');
  const [usuario, setUsuario] = useState(emailInicial ?? '');
  const [senha, setSenha] = useState('');
  const [nome, setNome] = useState('');
  const [email, setEmail] = useState(emailInicial ?? '');
  const [cadSenha, setCadSenha] = useState('');
  const [nascimento, setNascimento] = useState('');
  const [erro, setErro] = useState('');
  const [carregando, setCarregando] = useState(false);
  // Preferências perguntadas logo após criar a conta.
  const [mostrarPrefs, setMostrarPrefs] = useState(false);
  const [sessaoNova, setSessaoNova] = useState<Sessao | null>(null);

  async function entrar(e?: React.FormEvent) {
    e?.preventDefault();
    setErro('');
    setCarregando(true);
    try {
      const s = await login(usuario.trim(), senha);
      guardarSessao(s);
      onLogin(s);
      notify(`Bem-vindo(a), ${s.nome} — ${s.cargo}.`);
      onFechar();
    } catch (err) {
      setErro(err instanceof Error ? err.message : 'Não consegui entrar.');
    } finally {
      setCarregando(false);
    }
  }

  async function cadastrar(e?: React.FormEvent) {
    e?.preventDefault();
    setErro('');
    if (cadSenha.length < 6) {
      setErro('A senha precisa de no mínimo 6 caracteres.');
      return;
    }
    setCarregando(true);
    try {
      const s = await cadastroCliente(nome.trim(), email.trim(), cadSenha, nascimento || null, '');
      guardarSessao(s);
      setSessaoNova(s);
      setMostrarPrefs(true);
    } catch (err) {
      setErro(err instanceof Error ? err.message : 'Não consegui criar a conta.');
    } finally {
      setCarregando(false);
    }
  }

  if (mostrarPrefs && sessaoNova) {
    return (
      <PrefsModal
        lang={lang}
        onSalvar={async (json) => {
          // Preferências salvas na conta (o cadastro já criou a sessão).
          try {
            await salvarPreferencias(json, nascimento || null);
          } catch {
            /* preferências são opcionais: não bloqueiam a entrada */
          }
          onLogin(sessaoNova);
          notify('Conta criada — bem-vindo(a) ao Imperial Palace!');
          onFechar();
        }}
        onPular={() => {
          onLogin(sessaoNova);
          notify('Conta criada — bem-vindo(a) ao Imperial Palace!');
          onFechar();
        }}
      />
    );
  }

  return (
    <Modal onFechar={onFechar} titulo={t(lang, 'loginTitulo')}>
      {modo === 'login' ? (
        <form onSubmit={entrar}>
          <Campo label={t(lang, 'loginOuEmail')}>
            <input
              value={usuario}
              onChange={(e) => setUsuario(e.target.value)}
              placeholder="voce@email.com ou gerente-geral"
              autoComplete="username"
              required
            />
          </Campo>
          <Campo label={t(lang, 'senha')}>
            <input
              type="password"
              value={senha}
              onChange={(e) => setSenha(e.target.value)}
              placeholder="Sua senha"
              autoComplete="current-password"
              required
            />
          </Campo>
          <button className="btn btn-gold btn-block" type="submit" disabled={carregando}>
            {t(lang, 'entrar')}
          </button>
          <p style={{ marginTop: '.8rem' }}>
            {t(lang, 'naoTemConta')}{' '}
            <a href="#" onClick={(e) => { e.preventDefault(); setModo('cadastro'); setErro(''); }}>
              {t(lang, 'criarConta')}
            </a>
          </p>
          {onConsultarReserva && (
            <p style={{ marginTop: '.5rem' }}>
              <a href="#" onClick={(e) => { e.preventDefault(); onConsultarReserva(); }}>
                {t(lang, 'consultarReserva')}
              </a>
            </p>
          )}
          <p className="muted" style={{ marginTop: '.5rem' }}>
            Demonstração — equipe: use o cargo (ex.: camareira@imperialpalace.com ou só
            «camareira») com a senha imperial123.
          </p>
          {erro && <p className="msg erro">{erro}</p>}
        </form>
      ) : (
        <form onSubmit={cadastrar}>
          <Campo label={t(lang, 'nomeCompleto')}>
            <input value={nome} onChange={(e) => setNome(e.target.value)} placeholder="Ex.: Fabiano" required />
          </Campo>
          <Campo label={t(lang, 'email')}>
            <input type="email" value={email} onChange={(e) => setEmail(e.target.value)} placeholder="voce@email.com" required />
          </Campo>
          <Campo label={t(lang, 'senhaMin')}>
            <input
              type="password"
              value={cadSenha}
              onChange={(e) => setCadSenha(e.target.value)}
              placeholder="Crie uma senha"
              autoComplete="new-password"
              required
            />
          </Campo>
          <Campo label="Data de nascimento">
            <input type="date" value={nascimento} onChange={(e) => setNascimento(e.target.value)} />
          </Campo>
          <button className="btn btn-gold btn-block" type="submit" disabled={carregando}>
            {t(lang, 'criarContaEntrar')}
          </button>
          <p style={{ marginTop: '.8rem' }}>
            <a href="#" onClick={(e) => { e.preventDefault(); setModo('login'); setErro(''); }}>
              ← {t(lang, 'voltarLogin')}
            </a>
          </p>
          {erro && <p className="msg erro">{erro}</p>}
        </form>
      )}
    </Modal>
  );
}

export function PrefsModal({
  lang,
  onSalvar,
  onPular,
}: {
  lang: Lang;
  onSalvar: (json: string) => void;
  onPular: () => void;
}) {
  const [marcadas, setMarcadas] = useState<string[]>([]);
  const [alergias, setAlergias] = useState('');
  const toggle = (id: string) =>
    setMarcadas((m) => (m.includes(id) ? m.filter((x) => x !== id) : [...m, id]));
  return (
    <Modal onFechar={onPular} titulo={t(lang, 'oQueQuer')}>
      <p className="muted" style={{ marginBottom: '.6rem' }}>
        Conte o que você quer na sua estadia — você pode mudar depois em «Minhas preferências».
      </p>
      <div className="check-list">
        {PREFS_OPCOES.map((o) => (
          <label key={o.id}>
            <input type="checkbox" checked={marcadas.includes(o.id)} onChange={() => toggle(o.id)} />
            {o.label}
          </label>
        ))}
      </div>
      <Campo label={t(lang, 'alergias')}>
        <textarea value={alergias} onChange={(e) => setAlergias(e.target.value)} placeholder="Ex.: sem glúten, sem amendoim…" />
      </Campo>
      <div className="linha">
        <button className="btn btn-gold" onClick={() => onSalvar(prefsParaJson(marcadas, alergias))}>
          {t(lang, 'salvar')}
        </button>
        <button className="btn btn-outline" onClick={onPular}>
          {t(lang, 'pular')}
        </button>
      </div>
    </Modal>
  );
}
