import { useEffect, useState } from 'react';
import {
  CONFIG_PADRAO, aplicarAcessibilidade, atualizarPerfil, excluirConta, exportarDados, getConta,
  salvarConfig, trocarEmail, trocarSenha,
  type ConfigConta, type Conta, type Sessao,
} from './api';
import { Campo, Modal } from './components';
import { CartoesTab } from './Stay';
import { LANGS, type Lang, t } from './i18n';

type SubAba = 'perfil' | 'seguranca' | 'acessibilidade' | 'privacidade' | 'cartoes';

function ehHospedeSessao(s: Sessao): boolean {
  return s.cargo === 'Hóspede' || s.cargo === 'Cliente' || s.cargo === 'CLIENTE';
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

  useEffect(() => {
    getConta().then(setConta).catch((e) => setErro(e instanceof Error ? e.message : ''));
  }, []);

  const subs: { id: SubAba; label: string }[] = [
    { id: 'perfil', label: t(lang, 'configPerfil') },
    { id: 'seguranca', label: t(lang, 'configSeguranca') },
    { id: 'acessibilidade', label: t(lang, 'configAcessibilidade') },
    { id: 'privacidade', label: t(lang, 'configPrivacidade') },
    ...(hospede ? [{ id: 'cartoes' as SubAba, label: t(lang, 'configCartoes') }] : []),
  ];

  if (!conta) return <p className="muted">{erro || t(lang, 'carregando')}</p>;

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
  const [nasc, setNasc] = useState(conta.dataNascimento || '');
  const [novoEmail, setNovoEmail] = useState('');
  const [msg, setMsg] = useState('');
  const [erro, setErro] = useState('');

  async function salvar() {
    setMsg(''); setErro('');
    try {
      const c = await atualizarPerfil({
        nome: nome.trim(), telefone: telefone.trim(),
        documento: documento.trim(), documentoTipo: documento.trim() ? tipoDoc : '',
        dataNascimento: nasc || null,
      });
      onConta(c);
      setMsg(t(lang, 'configPerfilSalvo'));
      notify(t(lang, 'configPerfilSalvo'));
    } catch (e) {
      setErro(e instanceof Error ? e.message : 'Não consegui salvar o perfil.');
    }
  }

  async function trocar() {
    setMsg(''); setErro('');
    try {
      const r = await trocarEmail(novoEmail.trim());
      onConta({ ...conta, usuario: r.email });
      onSessaoAtualizada({ ...sessao, usuario: r.email });
      setNovoEmail('');
      setMsg(r.mensagem);
      notify(r.mensagem);
    } catch (e) {
      setErro(e instanceof Error ? e.message : 'Não consegui trocar o e-mail.');
    }
  }

  return (
    <div>
      <p className="muted" style={{ marginBottom: '.6rem' }}>
        {conta.nome} · {conta.usuario} · {conta.cargo}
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
      <Campo label={t(lang, 'dataNascimento')}>
        <input type="date" value={nasc} onChange={(e) => setNasc(e.target.value)} />
      </Campo>
      {hospede && <p className="muted" style={{ marginBottom: '.6rem' }}>{t(lang, 'configNascimentoNota')}</p>}
      <button className="btn btn-gold" onClick={salvar}>{t(lang, 'salvar')}</button>
      <div style={{ marginTop: '1.2rem', borderTop: '1px solid var(--line)', paddingTop: '1rem' }}>
        <h3 style={{ fontSize: '1.2rem' }}>{t(lang, 'configTrocarEmail')}</h3>
        <p className="muted" style={{ margin: '.3rem 0 .6rem' }}>{t(lang, 'configEmailAviso')}</p>
        <Campo label={t(lang, 'email')}>
          <input
            type="email" value={novoEmail} onChange={(e) => setNovoEmail(e.target.value)}
            placeholder={conta.usuario}
          />
        </Campo>
        <button className="btn btn-outline" disabled={!novoEmail.trim()} onClick={trocar}>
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

  async function trocar() {
    setMsg(''); setErro('');
    try {
      await trocarSenha(atual, nova, conf);
      setAtual(''); setNova(''); setConf('');
      setMsg(t(lang, 'configSenhaTrocada'));
      notify(t(lang, 'configSenhaTrocada'));
    } catch (e) {
      setErro(e instanceof Error ? e.message : 'Não consegui trocar a senha.');
    }
  }

  return (
    <div>
      <p className="muted" style={{ marginBottom: '.8rem' }}>
        {t(lang, 'configSessaoAtual')}: <strong>{sessao.nome}</strong> · {sessao.usuario} · {sessao.cargo}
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
      <button className="btn btn-gold" disabled={!atual || !nova || !conf} onClick={trocar}>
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
    setConfig(nova);
    aplicarAcessibilidade(nova);
    if (idiomaNovo) onIdioma(idiomaNovo);
    try {
      await salvarConfig(nova);
    } catch (e) {
      setErro(e instanceof Error ? e.message : 'Não consegui salvar.');
    }
  }

  const toggle = (chave: 'fonteGrande' | 'altoContraste' | 'reduzirAnimacoes') =>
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

  async function mudar(nova: ConfigConta) {
    setConfig(nova);
    try {
      await salvarConfig(nova);
    } catch (e) {
      setErro(e instanceof Error ? e.message : 'Não consegui salvar.');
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
    setErro('');
    try {
      await excluirConta();
      notify(t(lang, 'configContaExcluida'));
      onContaExcluida();
    } catch (e) {
      setErro(e instanceof Error ? e.message : 'Não consegui excluir a conta.');
      setConfirmando(false);
    }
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
            <button className="btn btn-perigo" onClick={excluir}>{t(lang, 'configExcluirConfirmar')}</button>{' '}
            <button className="btn btn-outline" onClick={() => setConfirmando(false)}>{t(lang, 'cancelar')}</button>
          </div>
        )}
      </div>
      {erro && <p className="msg erro">{erro}</p>}
    </div>
  );
}
