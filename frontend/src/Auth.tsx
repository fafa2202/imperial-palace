import { useEffect, useState } from 'react';
import { api, cadastroCliente, getInfo, guardarSessao, login, loginHospedeDemo, salvarPreferencias, type Sessao } from './api';
import { Modal, Campo, PREFS_COMPLETAS_VAZIAS } from './components';
import type { Lang } from './i18n';
import { t } from './i18n';
import { PrefsWizard } from './PrefsWizard';

/** Máscara dd/mm/aaaa do nascimento — não depende do locale do navegador (§57). */
function mascararData(v: string): string {
  const d = v.replace(/\D/g, '').slice(0, 8);
  if (d.length <= 2) return d;
  if (d.length <= 4) return `${d.slice(0, 2)}/${d.slice(2)}`;
  return `${d.slice(0, 2)}/${d.slice(2, 4)}/${d.slice(4)}`;
}

/** "dd/mm/aaaa" -> ISO "aaaa-mm-dd"; null se vazio, '' se inválida. */
function dataBrParaIso(v: string): string | null {
  const txt = v.trim();
  if (!txt) return null;
  const m = /^(\d{2})\/(\d{2})\/(\d{4})$/.exec(txt);
  if (!m) return '';
  const dia = +m[1]; const mes = +m[2]; const ano = +m[3];
  const dt = new Date(ano, mes - 1, dia);
  if (ano < 1900 || dt.getFullYear() !== ano || dt.getMonth() !== mes - 1 || dt.getDate() !== dia
      || dt.getTime() > Date.now()) return '';
  return `${m[3]}-${m[2]}-${m[1]}`;
}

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
  const [modo, setModo] = useState<'login' | 'cadastro' | 'esqueci'>(modoInicial ?? 'login');
  const [usuario, setUsuario] = useState(emailInicial ?? '');
  const [senha, setSenha] = useState('');
  const [nome, setNome] = useState('');
  const [email, setEmail] = useState(emailInicial ?? '');
  const [cadSenha, setCadSenha] = useState('');
  /** Nascimento digitado como dd/mm/aaaa; vira ISO só ao enviar. */
  const [nascimento, setNascimento] = useState('');
  const [emailEsqueci, setEmailEsqueci] = useState(emailInicial ?? '');
  const [msgEsqueci, setMsgEsqueci] = useState('');
  const [erro, setErro] = useState('');
  const [carregando, setCarregando] = useState(false);
  // Preferências perguntadas logo após criar a conta.
  const [mostrarPrefs, setMostrarPrefs] = useState(false);
  // Botão demo e nota da senha de demonstração só aparecem com a API
  // confirmando que o ambiente é demonstração.
  const [demonstracao, setDemonstracao] = useState(false);
  useEffect(() => { getInfo().then((i) => setDemonstracao(i.demonstracao === true)).catch(() => setDemonstracao(false)); }, []);
  const [sessaoNova, setSessaoNova] = useState<Sessao | null>(null);

  async function entrar(e?: React.FormEvent) {
    e?.preventDefault();
    if (carregando) return;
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

  async function entrarComoHospede() {
    if (carregando || !demonstracao) return;
    setErro('');
    setCarregando(true);
    try {
      const s = await loginHospedeDemo();
      guardarSessao(s);
      onLogin(s);
      notify(`Bem-vindo(a), ${s.nome} — ${s.cargo}.`);
      onFechar();
    } catch (err) {
      setErro(err instanceof Error ? err.message : 'Não consegui entrar como hóspede.');
    } finally {
      setCarregando(false);
    }
  }

  async function cadastrar(e?: React.FormEvent) {
    e?.preventDefault();
    if (carregando) return;
    setErro('');
    if (nome.trim().length < 2) { setErro('Informe o seu nome.'); return; }
    if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email.trim())) { setErro('Informe um e-mail válido.'); return; }
    if (cadSenha.length < 6) {
      setErro('A senha precisa de no mínimo 6 caracteres.');
      return;
    }
    const nascimentoIso = dataBrParaIso(nascimento);
    if (nascimentoIso === '') {
      setErro('Data de nascimento inválida — use dd/mm/aaaa (ex.: 15/03/1990).');
      return;
    }
    if (nascimentoIso) {
      const nasc = new Date(`${nascimentoIso}T12:00:00`);
      const hoje = new Date();
      let idade = hoje.getFullYear() - nasc.getFullYear();
      if (hoje.getMonth() < nasc.getMonth() || (hoje.getMonth() === nasc.getMonth() && hoje.getDate() < nasc.getDate())) idade -= 1;
      if (idade < 18) { setErro('É preciso ter 18 anos ou mais para criar a conta e reservar.'); return; }
    }
    setCarregando(true);
    try {
      const s = await cadastroCliente(nome.trim(), email.trim(), cadSenha, nascimentoIso, '');
      guardarSessao(s);
      setSessaoNova(s);
      setMostrarPrefs(true);
    } catch (err) {
      setErro(err instanceof Error ? err.message : 'Não consegui criar a conta.');
    } finally {
      setCarregando(false);
    }
  }

  async function pedirNovaSenha(e?: React.FormEvent) {
    e?.preventDefault();
    setErro('');
    setMsgEsqueci('');
    const alvo = emailEsqueci.trim();
    if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(alvo)) { setErro('Informe o e-mail da sua conta.'); return; }
    setCarregando(true);
    try {
      // Resposta sempre genérica (não revela se o e-mail existe); o
      // servidor registra a solicitação para a recepção ajudar (§57).
      const r = await api<{ mensagem: string }>('/api/auth/esqueci-senha', {
        method: 'POST', body: JSON.stringify({ email: alvo }),
      });
      setMsgEsqueci(r.mensagem || 'Se o e-mail existir, enviamos as instruções de recuperação.');
    } catch {
      setErro('Não consegui registrar o pedido agora — tente de novo em instantes.');
    } finally {
      setCarregando(false);
    }
  }

  if (mostrarPrefs && sessaoNova) {
    return (
      <PrefsModal
        lang={lang}
        onSalvar={async (json) => {
          // Se salvar falhar, o assistente fica na etapa com o erro
          // (dá para repetir ou pular) — nada de avançar fingindo que salvou.
          await salvarPreferencias(json, dataBrParaIso(nascimento) || null);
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
      {modo === 'esqueci' ? (
        <form onSubmit={pedirNovaSenha}>
          <p className="muted">
            Informe o e-mail da sua conta. Se ele existir, registramos o pedido
            e a recepção ajuda você a recuperar o acesso.
          </p>
          <Campo label={t(lang, 'email')}>
            <input
              type="email" value={emailEsqueci} onChange={(e) => setEmailEsqueci(e.target.value)}
              placeholder="voce@email.com" autoComplete="email" required
            />
          </Campo>
          <button className="btn btn-gold btn-block" type="submit" disabled={carregando}>
            Enviar pedido de recuperação
          </button>
          {msgEsqueci && <p className="msg ok" style={{ marginTop: '.7rem' }}>{msgEsqueci}</p>}
          {erro && <p className="msg erro">{erro}</p>}
          <p style={{ marginTop: '.8rem' }}>
            <a href="#" onClick={(e) => { e.preventDefault(); setModo('login'); setErro(''); setMsgEsqueci(''); }}>
              ← {t(lang, 'voltarLogin')}
            </a>
          </p>
        </form>
      ) : modo === 'login' ? (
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
          <p style={{ margin: '-.3rem 0 .7rem', textAlign: 'right' }}>
            <a
              href="#"
              onClick={(e) => {
                e.preventDefault();
                setEmailEsqueci(usuario.includes('@') ? usuario.trim() : emailEsqueci);
                setModo('esqueci'); setErro(''); setMsgEsqueci('');
              }}
            >
              Esqueci minha senha
            </a>
          </p>
          <button className="btn btn-gold btn-block" type="submit" disabled={carregando}>
            {t(lang, 'entrar')}
          </button>
          {demonstracao && (
            <button
              className="btn btn-outline btn-block"
              type="button"
              disabled={carregando}
              onClick={entrarComoHospede}
              style={{ marginTop: '.65rem' }}
            >
              {t(lang, 'entrarHospede')}
            </button>
          )}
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
          {demonstracao && (
            <p className="muted" style={{ marginTop: '.5rem' }}>
              Demonstração — equipe: use o cargo (ex.: camareira@imperialpalace.com ou só
              «camareira») com a senha imperial123.
            </p>
          )}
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
          <Campo label="Data de nascimento (dd/mm/aaaa)">
            <input
              value={nascimento}
              onChange={(e) => setNascimento(mascararData(e.target.value))}
              placeholder="15/03/1990" inputMode="numeric" maxLength={10}
              autoComplete="bday"
            />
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
  // Assistente em 8 etapas. Cada etapa salva ao avançar (o cadastro já
  // criou a sessão, então o salvar funciona); "Pular" avança sem salvar.
  return (
    <PrefsWizard
      lang={lang}
      initial={PREFS_COMPLETAS_VAZIAS}
      modo="modal"
      onSalvarEtapa={async (json) => { await salvarPreferencias(json, null); }}
      onConcluir={async (json) => onSalvar(json)}
      onPularTudo={onPular}
    />
  );
}
