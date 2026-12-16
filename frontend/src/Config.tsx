import { useEffect, useState } from 'react';
import {
  CONFIG_PADRAO, aplicarAcessibilidade, atualizarPerfil, cpfValido, enviarFoto, erroFotoArquivo, excluirConta, exportarDados, getConta,
  salvarConfig, telefoneValido, trocarEmail, trocarSenha,
  type ConfigConta, type Conta, type Sessao,
} from './api';
import { Campo, Modal, usuarioBonito } from './componentesCompartilhados';
import { CartoesTab } from './Stay';
import { LANGS, type Lang, t } from './i18n';

type SubAba = 'perfil' | 'seguranca' | 'acessibilidade' | 'privacidade' | 'cartoes';

/** Máscara dd/mm/aaaa — não depende do locale do navegador (§57). */
function mascararData(v: string): string {
  const d = v.replace(/\D/g, '').slice(0, 8);
  if (d.length <= 2) return d;
  if (d.length <= 4) return `${d.slice(0, 2)}/${d.slice(2)}`;
  return `${d.slice(0, 2)}/${d.slice(2, 4)}/${d.slice(4)}`;
}
function isoParaDataBr(iso?: string | null): string {
  const m = /^(\d{4})-(\d{2})-(\d{2})/.exec(iso ?? '');
  return m ? `${m[3]}/${m[2]}/${m[1]}` : '';
}
/** "dd/mm/aaaa" -> ISO; null se vazio, '' se inválida. */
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

function ehHospedeSessao(s: Sessao): boolean {
  return s.cargo === 'Hóspede' || s.cargo === 'Cliente' || s.cargo === 'CLIENTE';
}

/** Iniciais do nome (avatar padrão quando não há foto de perfil). */
function iniciais(nome: string) {
  return nome.split(' ').filter(Boolean).map((p) => p[0]).slice(0, 2).join('').toUpperCase();
}

/**
 * Reduz a imagem para no máximo 512px (JPEG 0,82) e devolve a data URL —
 * a foto fica leve no banco e não precisa de redimensionamento no servidor.
 */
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

/** Janela de Configurações para a equipe, aberta pelo menu do usuário. */
export function ConfigModal({
  lang, sessao, onFechar, onIdioma, onSessaoAtualizada, onContaExcluida, notify,
}: {
  lang: Lang;
  sessao: Sessao;
  onFechar: () => void;
  onIdioma: (l: Lang) => void;
  onSessaoAtualizada: (s: Sessao) => void;
  onContaExcluida: () => void;
  notify: (m: string) => void;
}) {
  return (
    <Modal onFechar={onFechar} titulo={t(lang, 'configuracoes')} grande>
      <Configuracoes
        lang={lang} sessao={sessao} onIdioma={onIdioma}
        onSessaoAtualizada={onSessaoAtualizada} onContaExcluida={onContaExcluida} notify={notify}
      />
    </Modal>
  );
}

/**
 * Aba Configurações — perfil, segurança, acessibilidade, privacidade e
 * cartões salvos. Usada como aba de "Minha estadia" (hóspede) e como janela
 * própria a partir do menu do usuário (equipe).
 */
export function Configuracoes({
  lang, sessao, onIdioma, onSessaoAtualizada, onContaExcluida, notify,
}: {
  lang: Lang;
  sessao: Sessao;
  onIdioma: (l: Lang) => void;
  onSessaoAtualizada: (s: Sessao) => void;
  onContaExcluida: () => void;
  notify: (m: string) => void;
}) {
  const hospede = ehHospedeSessao(sessao);
  const [sub, setSub] = useState<SubAba>('perfil');
  const [conta, setConta] = useState<Conta | null>(null);
  const [erro, setErro] = useState('');

  const [tentativa, setTentativa] = useState(0);
  useEffect(() => {
    let vivo = true;
    setErro('');
    getConta().then((c) => { if (vivo) setConta(c); }).catch((e) => { if (vivo) setErro(e instanceof Error ? e.message : 'Não consegui carregar sua conta.'); });
    return () => { vivo = false; };
  }, [tentativa]);

  const subs: { id: SubAba; label: string }[] = [
    { id: 'perfil', label: t(lang, 'configPerfil') },
    { id: 'seguranca', label: t(lang, 'configSeguranca') },
    { id: 'acessibilidade', label: t(lang, 'configAcessibilidade') },
    { id: 'privacidade', label: t(lang, 'configPrivacidade') },
    ...(hospede ? [{ id: 'cartoes' as SubAba, label: t(lang, 'configCartoes') }] : []),
  ];

  if (!conta) return erro ? (
    <div role="alert">
      <p className="msg erro">{erro}</p>
      <button type="button" className="btn btn-gold" onClick={() => setTentativa((v) => v + 1)}>{t(lang, 'tentarDeNovo')}</button>
    </div>
  ) : <p className="muted" role="status">{t(lang, 'carregando')}</p>;

  return (
    <div>
      <div className="tabs config-subtabs">
        {subs.map((s) => (
          <button key={s.id} className={`tab${sub === s.id ? ' ativo' : ''}`} onClick={() => { setSub(s.id); setErro(''); }}>
            {s.label}
          </button>
        ))}
      </div>
      {sub === 'perfil' && (
        <PerfilSecao lang={lang} conta={conta} sessao={sessao} hospede={hospede}
          onConta={setConta} onSessaoAtualizada={onSessaoAtualizada} notify={notify} />
      )}
      {sub === 'seguranca' && <SegurancaSecao lang={lang} sessao={sessao} hospede={hospede} notify={notify} />}
      {sub === 'acessibilidade' && (
        <AcessibilidadeSecao lang={lang} conta={conta} onIdioma={onIdioma} />
      )}
      {sub === 'privacidade' && (
        <PrivacidadeSecao lang={lang} conta={conta} onContaExcluida={onContaExcluida} notify={notify} />
      )}
      {sub === 'cartoes' && (
        <div>
          <p className="muted" style={{ marginBottom: '.6rem' }}>{t(lang, 'configCartoesNota')}</p>
          <CartoesTab lang={lang} sessao={sessao} notify={notify} />
        </div>
      )}
      {erro && <p className="msg erro">{erro}</p>}
    </div>
  );
}

// ---------------- Perfil ----------------
function PerfilSecao({
  lang, conta, sessao, hospede, onConta, onSessaoAtualizada, notify,
}: {
  lang: Lang;
  conta: Conta;
  sessao: Sessao;
  hospede: boolean;
  onConta: (c: Conta) => void;
  onSessaoAtualizada: (s: Sessao) => void;
  notify: (m: string) => void;
}) {
  const [nome, setNome] = useState(conta.nome);
  const [telefone, setTelefone] = useState(conta.telefone || '');
  const [tipoDoc, setTipoDoc] = useState(conta.documentoTipo || 'CPF');
  const [documento, setDocumento] = useState(conta.documento || '');
  const [nasc, setNasc] = useState(isoParaDataBr(conta.dataNascimento));
  const [bio, setBio] = useState(conta.bio || '');
  const [novoEmail, setNovoEmail] = useState('');
  /** Foto escolhida (já redimensionada) aguardando salvar — prévia na tela. */
  const [fotoPrevia, setFotoPrevia] = useState<string | null>(null);
  const [fotoOcupada, setFotoOcupada] = useState(false);
  const [msg, setMsg] = useState('');
  const [erro, setErro] = useState('');

  const [salvando, setSalvando] = useState(false);
  async function salvar() {
    if (salvando) return;
    setMsg(''); setErro('');
    if (nome.trim().length < 2) { setErro('Informe o seu nome.'); return; }
    if (telefone.trim() && !telefoneValido(telefone)) { setErro('Telefone inválido — informe DDD + número (ex.: (11) 99999-9999).'); return; }
    if (documento.trim() && tipoDoc === 'CPF' && !cpfValido(documento)) { setErro('CPF inválido — confira os dígitos.'); return; }
    const nascIso = dataBrParaIso(nasc);
    if (nascIso === '') {
      setErro('Data de nascimento inválida — use dd/mm/aaaa (ex.: 15/03/1990).');
      return;
    }
    setSalvando(true);
    try {
      const c = await atualizarPerfil({
        nome: nome.trim(), telefone: telefone.trim(),
        documento: documento.trim(), documentoTipo: documento.trim() ? tipoDoc : '',
        dataNascimento: nascIso, bio: bio.trim(),
      });
      onConta(c);
      setMsg(t(lang, 'configPerfilSalvo'));
      notify(t(lang, 'configPerfilSalvo'));
    } catch (e) {
      setErro(e instanceof Error ? e.message : 'Não consegui salvar o perfil.');
    } finally { setSalvando(false); }
  }

  async function escolherFoto(e: React.ChangeEvent<HTMLInputElement>) {
    const arquivo = e.target.files?.[0];
    e.target.value = '';
    if (!arquivo) return;
    setMsg(''); setErro('');
    const erroFoto = erroFotoArquivo(arquivo);
    if (erroFoto) { setErro(erroFoto); return; }
    try {
      setFotoPrevia(await redimensionarFoto(arquivo));
    } catch (err) {
      setErro(err instanceof Error ? err.message : t(lang, 'configFotoInvalida'));
    }
  }

  async function salvarFoto() {
    if (!fotoPrevia) return;
    setMsg(''); setErro(''); setFotoOcupada(true);
    try {
      const c = await enviarFoto(fotoPrevia);
      onConta(c);
      onSessaoAtualizada({ ...sessao, foto: c.foto || undefined });
      setFotoPrevia(null);
      setMsg(t(lang, 'configFotoSalva'));
      notify(t(lang, 'configFotoSalva'));
    } catch (e) {
      setErro(e instanceof Error ? e.message : 'Não consegui salvar a foto.');
    } finally {
      setFotoOcupada(false);
    }
  }

  async function removerFoto() {
    setMsg(''); setErro(''); setFotoOcupada(true);
    try {
      const c = await enviarFoto('');
      onConta(c);
      onSessaoAtualizada({ ...sessao, foto: undefined });
      setMsg(t(lang, 'configFotoRemovida'));
      notify(t(lang, 'configFotoRemovida'));
    } catch (e) {
      setErro(e instanceof Error ? e.message : 'Não consegui remover a foto.');
    } finally {
      setFotoOcupada(false);
    }
  }

  async function trocar() {
    if (salvando) return;
    setMsg(''); setErro('');
    if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(novoEmail.trim())) { setErro('Informe um e-mail válido.'); return; }
    if (!window.confirm(`Trocar o e-mail da conta para ${novoEmail.trim()}? Você passa a entrar com ele.`)) return;
    setSalvando(true);
    try {
      const r = await trocarEmail(novoEmail.trim());
      onConta({ ...conta, usuario: r.email });
      onSessaoAtualizada({ ...sessao, usuario: r.email });
      setNovoEmail('');
      setMsg(r.mensagem);
      notify(r.mensagem);
    } catch (e) {
      setErro(e instanceof Error ? e.message : 'Não consegui trocar o e-mail.');
    } finally { setSalvando(false); }
  }

  return (
    <div>
      <div className="foto-perfil-bloco">
        {fotoPrevia || conta.foto ? (
          <img className="foto-perfil" src={fotoPrevia || conta.foto} alt={t(lang, 'configFotoPerfil')} />
        ) : (
          <span className="foto-perfil foto-perfil-iniciais" aria-hidden="true">{iniciais(conta.nome)}</span>
        )}
        <div className="foto-perfil-acoes">
          <label className="btn btn-outline btn-sm" htmlFor="foto-perfil-input">
            {conta.foto || fotoPrevia ? t(lang, 'configFotoTrocar') : t(lang, 'configFotoEscolher')}
          </label>
          <input
            id="foto-perfil-input" type="file" accept="image/jpeg,image/png,image/webp"
            capture="user" hidden onChange={(e) => void escolherFoto(e)}
          />
          {fotoPrevia && (
            <button className="btn btn-gold btn-sm" disabled={fotoOcupada} onClick={() => void salvarFoto()}>
              {t(lang, 'configFotoSalvar')}
            </button>
          )}
          {fotoPrevia && (
            <button className="btn btn-outline btn-sm" onClick={() => setFotoPrevia(null)}>
              {t(lang, 'cancelar')}
            </button>
          )}
          {!fotoPrevia && conta.foto && (
            <button className="btn btn-outline btn-sm" disabled={fotoOcupada} onClick={() => void removerFoto()}>
              {t(lang, 'configFotoRemover')}
            </button>
          )}
          <p className="muted">{t(lang, 'configFotoNota')}</p>
        </div>
      </div>
      <p className="muted" style={{ marginBottom: '.6rem' }}>
        {conta.nome} · {usuarioBonito(conta.usuario)} · {conta.cargo}
      </p>
      <Campo label={t(lang, 'nomeCompleto')}>
        <input value={nome} onChange={(e) => setNome(e.target.value)} required />
      </Campo>
      <div className="campo-row">
        <Campo label={t(lang, 'configTelefone')}>
          <input value={telefone} onChange={(e) => setTelefone(e.target.value)} placeholder="(11) 99999-9999" />
        </Campo>
        <Campo label={t(lang, 'configTipoDocumento')}>
          <select value={tipoDoc} onChange={(e) => setTipoDoc(e.target.value)}>
            <option value="CPF">{t(lang, 'configCpf')}</option>
            <option value="PASSAPORTE">{t(lang, 'configPassaporte')}</option>
          </select>
        </Campo>
      </div>
      <Campo label={t(lang, 'configDocumento')}>
        <input
          value={documento} onChange={(e) => setDocumento(e.target.value)}
          placeholder={tipoDoc === 'CPF' ? '111.444.777-35' : 'AB123456'}
        />
      </Campo>
      <Campo label={`${t(lang, 'dataNascimento')} (dd/mm/aaaa)`}>
        <input
          value={nasc} onChange={(e) => setNasc(mascararData(e.target.value))}
          placeholder="15/03/1990" inputMode="numeric" maxLength={10} autoComplete="bday"
        />
      </Campo>
      <Campo label={t(lang, 'configBio')}>
        <textarea
          value={bio} maxLength={140} rows={2}
          placeholder={t(lang, 'configBioPlaceholder')}
          onChange={(e) => setBio(e.target.value)}
        />
      </Campo>
      <p className="muted" style={{ marginTop: '-.4rem', marginBottom: '.6rem' }}>{bio.length}/140</p>
      {hospede && <p className="muted" style={{ marginBottom: '.6rem' }}>{t(lang, 'configNascimentoNota')}</p>}
      <button className="btn btn-gold" disabled={salvando} onClick={salvar}>{t(lang, 'salvar')}</button>
      <div style={{ marginTop: '1.2rem', borderTop: '1px solid var(--line)', paddingTop: '1rem' }}>
        <h3 style={{ fontSize: '1.2rem' }}>{t(lang, 'configTrocarEmail')}</h3>
        <p className="muted" style={{ margin: '.3rem 0 .6rem' }}>{t(lang, 'configEmailAviso')}</p>
        <Campo label={t(lang, 'email')}>
          <input
            type="email" value={novoEmail} onChange={(e) => setNovoEmail(e.target.value)}
            placeholder={usuarioBonito(conta.usuario)}
          />
        </Campo>
        <button className="btn btn-outline" disabled={!novoEmail.trim() || salvando} onClick={trocar}>
          {t(lang, 'configTrocarEmail')}
        </button>
      </div>
      {msg && <p className="msg ok">{msg}</p>}
      {erro && <p className="msg erro">{erro}</p>}
    </div>
  );
}

// ---------------- Segurança ----------------
function SegurancaSecao({ lang, sessao, hospede, notify }: {
  lang: Lang; sessao: Sessao; hospede: boolean; notify: (m: string) => void;
}) {
  const [atual, setAtual] = useState('');
  const [nova, setNova] = useState('');
  const [conf, setConf] = useState('');
  const [msg, setMsg] = useState('');
  const [erro, setErro] = useState('');

  const [ocupado, setOcupado] = useState(false);
  async function trocar() {
    if (ocupado) return;
    setMsg(''); setErro('');
    if (nova.length < 6) { setErro('A nova senha precisa de no mínimo 6 caracteres.'); return; }
    if (nova !== conf) { setErro('A confirmação não bate com a nova senha.'); return; }
    setOcupado(true);
    try {
      await trocarSenha(atual, nova, conf);
      setAtual(''); setNova(''); setConf('');
      setMsg(t(lang, 'configSenhaTrocada'));
      notify(t(lang, 'configSenhaTrocada'));
    } catch (e) {
      setErro(e instanceof Error ? e.message : 'Não consegui trocar a senha.');
    } finally { setOcupado(false); }
  }

  return (
    <div>
      <p className="muted" style={{ marginBottom: '.8rem' }}>
        {t(lang, 'configSessaoAtual')}: <strong>{sessao.nome}</strong> · {usuarioBonito(sessao.usuario)} · {sessao.cargo}
      </p>
      {!hospede && (
        <p className="muted" style={{ marginBottom: '.8rem' }}>{t(lang, 'configSenhaEquipe')}</p>
      )}
      <Campo label={t(lang, 'configSenhaAtual')}>
        <input type="password" value={atual} onChange={(e) => setAtual(e.target.value)} autoComplete="current-password" />
      </Campo>
      <div className="campo-row">
        <Campo label={t(lang, 'configSenhaNova')}>
          <input type="password" value={nova} onChange={(e) => setNova(e.target.value)} autoComplete="new-password" />
        </Campo>
        <Campo label={t(lang, 'configSenhaConfirmar')}>
          <input type="password" value={conf} onChange={(e) => setConf(e.target.value)} autoComplete="new-password" />
        </Campo>
      </div>
      <button className="btn btn-gold" disabled={!atual || !nova || !conf || ocupado} onClick={trocar}>
        {t(lang, 'configTrocarSenha')}
      </button>
      {msg && <p className="msg ok">{msg}</p>}
      {erro && <p className="msg erro">{erro}</p>}
    </div>
  );
}

// ---------------- Acessibilidade ----------------
function AcessibilidadeSecao({ lang, conta, onIdioma }: {
  lang: Lang; conta: Conta; onIdioma: (l: Lang) => void;
}) {
  const [config, setConfig] = useState<ConfigConta>({ ...CONFIG_PADRAO, ...(conta.config ?? {}) });
  const [erro, setErro] = useState('');

  async function mudar(nova: ConfigConta, idiomaNovo?: Lang) {
    const anterior = config;
    const idiomaAnterior = lang;
    setConfig(nova);
    aplicarAcessibilidade(nova);
    if (idiomaNovo) onIdioma(idiomaNovo);
    setErro('');
    try {
      const r = await salvarConfig(nova);
      if (r.config) { setConfig({ ...CONFIG_PADRAO, ...r.config }); aplicarAcessibilidade(r.config); }
    } catch (e) {
      // Não salvou: volta tudo ao que estava (tela, tema e idioma).
      setConfig(anterior);
      aplicarAcessibilidade(anterior);
      if (idiomaNovo) onIdioma(idiomaAnterior);
      setErro(`${e instanceof Error ? e.message : 'Não consegui salvar.'} Nada foi alterado.`);
    }
  }

  const toggle = (chave: 'fonteGrande' | 'altoContraste' | 'reduzirAnimacoes' | 'modoEscuro') =>
    () => void mudar({ ...config, [chave]: !config[chave] });

  return (
    <div>
      <div className="check-list">
        <label>
          <input type="checkbox" checked={config.fonteGrande} onChange={toggle('fonteGrande')} />
          {t(lang, 'configFonteGrande')}
        </label>
        <label>
          <input type="checkbox" checked={config.altoContraste} onChange={toggle('altoContraste')} />
          {t(lang, 'configAltoContraste')}
        </label>
        <label>
          <input type="checkbox" checked={config.reduzirAnimacoes} onChange={toggle('reduzirAnimacoes')} />
          {t(lang, 'configReduzirAnimacoes')}
        </label>
        <label>
          <input type="checkbox" checked={config.modoEscuro} onChange={toggle('modoEscuro')} />
          {t(lang, 'configModoEscuro')}
        </label>
      </div>
      <Campo label={t(lang, 'configIdioma')}>
        <select
          value={config.idioma || lang}
          onChange={(e) => void mudar({ ...config, idioma: e.target.value }, e.target.value as Lang)}
        >
          {LANGS.map((l) => <option key={l.code} value={l.code}>{l.label}</option>)}
        </select>
      </Campo>
      <p className="muted">{t(lang, 'configAcessibilidadeNota')}</p>
      {erro && <p className="msg erro">{erro}</p>}
    </div>
  );
}

// ---------------- Privacidade ----------------
function PrivacidadeSecao({ lang, conta, onContaExcluida, notify }: {
  lang: Lang; conta: Conta; onContaExcluida: () => void; notify: (m: string) => void;
}) {
  const [config, setConfig] = useState<ConfigConta>({ ...CONFIG_PADRAO, ...(conta.config ?? {}) });
  const [erro, setErro] = useState('');
  const [confirmando, setConfirmando] = useState(false);
  const [senhaExcluir, setSenhaExcluir] = useState('');
  const [excluindo, setExcluindo] = useState(false);

  async function mudar(nova: ConfigConta) {
    const anterior = config;
    setConfig(nova);
    setErro('');
    try {
      const r = await salvarConfig(nova);
      if (r.config) setConfig({ ...CONFIG_PADRAO, ...r.config });
    } catch (e) {
      setConfig(anterior);
      setErro(`${e instanceof Error ? e.message : 'Não consegui salvar.'} Nada foi alterado.`);
    }
  }

  const toggle = (chave: 'notifEmail' | 'notifSms' | 'notifPush' | 'marketing') =>
    () => void mudar({ ...config, [chave]: !config[chave] });

  async function baixar() {
    setErro('');
    try {
      const dados = await exportarDados();
      const blob = new Blob([JSON.stringify(dados, null, 2)], { type: 'application/json' });
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = 'meus-dados-imperial-palace.json';
      a.click();
      URL.revokeObjectURL(url);
      notify(t(lang, 'configDadosBaixados'));
    } catch (e) {
      setErro(e instanceof Error ? e.message : 'Não consegui baixar os dados.');
    }
  }

  async function excluir() {
    if (excluindo) return;
    if (!senhaExcluir) { setErro('Digite sua senha para confirmar a exclusão da conta.'); return; }
    setExcluindo(true);
    setErro('');
    try {
      await excluirConta(senhaExcluir);
      notify(t(lang, 'configContaExcluida'));
      onContaExcluida();
    } catch (e) {
      setErro(e instanceof Error ? e.message : 'Não consegui excluir a conta.');
    } finally { setExcluindo(false); }
  }

  return (
    <div>
      <div className="check-list">
        <label>
          <input type="checkbox" checked={config.notifEmail} onChange={toggle('notifEmail')} />
          {t(lang, 'configNotifEmail')}
        </label>
        <label>
          <input type="checkbox" checked={config.notifSms} onChange={toggle('notifSms')} />
          {t(lang, 'configNotifSms')}
        </label>
        <label>
          <input type="checkbox" checked={config.notifPush} onChange={toggle('notifPush')} />
          {t(lang, 'configNotifPush')}
        </label>
        <label>
          <input type="checkbox" checked={config.marketing} onChange={toggle('marketing')} />
          {t(lang, 'configMarketing')}
        </label>
      </div>
      <div style={{ marginTop: '1.2rem' }}>
        <h3 style={{ fontSize: '1.2rem' }}>{t(lang, 'configBaixarDados')}</h3>
        <p className="muted" style={{ margin: '.3rem 0 .6rem' }}>{t(lang, 'configBaixarDadosNota')}</p>
        <button className="btn btn-outline" onClick={baixar}>{t(lang, 'configBaixarDados')}</button>
      </div>
      <div className="danger-zone" style={{ marginTop: '1.4rem' }}>
        <h3 style={{ fontSize: '1.2rem' }}>{t(lang, 'configExcluirConta')}</h3>
        <p className="muted" style={{ margin: '.3rem 0 .6rem' }}>{t(lang, 'configExcluirContaNota')}</p>
        {!confirmando ? (
          <button className="btn btn-perigo" onClick={() => setConfirmando(true)}>
            {t(lang, 'configExcluirConta')}
          </button>
        ) : (
          <div>
            <p style={{ fontWeight: 600, marginBottom: '.6rem' }}>{t(lang, 'configExcluirConfirma2')}</p>
            <Campo label={t(lang, 'senha')}>
              <input type="password" value={senhaExcluir} onChange={(e) => setSenhaExcluir(e.target.value)} autoComplete="current-password" placeholder="Sua senha atual" />
            </Campo>
            <button className="btn btn-perigo" disabled={excluindo || !senhaExcluir} onClick={excluir}>{t(lang, 'configExcluirConfirmar')}</button>{' '}
            <button className="btn btn-outline" disabled={excluindo} onClick={() => { setConfirmando(false); setSenhaExcluir(''); }}>{t(lang, 'cancelar')}</button>
          </div>
        )}
      </div>
      {erro && <p className="msg erro">{erro}</p>}
    </div>
  );
}
