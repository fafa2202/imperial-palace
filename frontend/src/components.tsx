import { useEffect, useState, type ReactNode } from 'react';
import type { PreferenciasEquipe } from './api';
import { t, type Lang } from './i18n';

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

// ---------- Preferências do hóspede (assistente em 8 etapas) ----------
// Etapa 1 (a original, sem mudar os itens nem os textos): massagens,
// descontos, frigobar, café da manhã no quarto, alergias (+ o texto
// das alergias). Etapas 2–6: bebidas, comidas, quarto, rotina, lazer.
// O JSON fica guardado na conta (preferenciasJson), no mesmo campo de
// antes — as etapas novas só acrescentam chaves.
export const PREFS_OPCOES = [
  { id: 'massagens', chave: 'prefMassagens' },
  { id: 'descontos', chave: 'prefDescontos' },
  { id: 'frigobar', chave: 'prefFrigobar' },
  { id: 'cafe-quarto', chave: 'cafeQuarto' },
  { id: 'alergias', chave: 'alergias' },
];

export const PREFS_BEBIDAS = [
  { id: 'agua-gas', chave: 'bebAguaGas' },
  { id: 'agua', chave: 'bebAgua' },
  { id: 'cafe', chave: 'bebCafe' },
  { id: 'cha', chave: 'bebCha' },
  { id: 'suco', chave: 'bebSuco' },
  { id: 'refrigerante', chave: 'bebRefri' },
  { id: 'cerveja', chave: 'bebCerveja' },
  { id: 'vinho', chave: 'bebVinho' },
  { id: 'espumante', chave: 'bebEspumante' },
  { id: 'drinks', chave: 'bebDrinks' },
  { id: 'leite', chave: 'bebLeite' },
];
export const PREFS_BEBIDAS_ALCOOL = ['cerveja', 'vinho', 'espumante', 'drinks'];

export const PREFS_CAFE_MANHA = [
  { id: 'frutas', chave: 'comFrutas' },
  { id: 'paes', chave: 'comPaes' },
  { id: 'ovos', chave: 'comOvos' },
  { id: 'tapioca', chave: 'comTapioca' },
  { id: 'bolo', chave: 'comBolo' },
  { id: 'iogurte', chave: 'comIogurte' },
];
export const PREFS_DIETA = [
  { id: 'vegetariano', chave: 'dietaVegetariano' },
  { id: 'vegano', chave: 'dietaVegano' },
  { id: 'sem-gluten', chave: 'dietaSemGluten' },
  { id: 'sem-lactose', chave: 'dietaSemLactose' },
];
export const PREFS_TRAVESSEIRO = [
  { id: 'macio', chave: 'travMacio' },
  { id: 'firme', chave: 'travFirme' },
];
export const PREFS_TEMPERATURA = [
  { id: 'frio', chave: 'tempFrio' },
  { id: 'agradavel', chave: 'tempAgradavel' },
  { id: 'quente', chave: 'tempQuente' },
];
export const PREFS_ANDAR = [
  { id: 'alto', chave: 'andarAlto' },
  { id: 'baixo', chave: 'andarBaixo' },
  { id: 'tanto-faz', chave: 'andarTantoFaz' },
];
export const PREFS_CAMA = [
  { id: 'king', chave: 'camaKing' },
  { id: 'queen', chave: 'camaQueen' },
  { id: 'solteiro', chave: 'camaSolteiro' },
];
export const PREFS_LAZER = [
  { id: 'spa', chave: 'lazerSpa' },
  { id: 'piscina', chave: 'lazerPiscina' },
  { id: 'academia', chave: 'lazerAcademia' },
  { id: 'restaurante', chave: 'lazerRestaurante' },
  { id: 'transfer', chave: 'lazerTransfer' },
  { id: 'passeios', chave: 'lazerPasseios' },
  { id: 'trabalho', chave: 'lazerTrabalho' },
];
// Etapas 7 e 8 — viagem, ocasião, acessibilidade e contato.
export const PREFS_MOTIVO_VIAGEM = [
  { id: 'lazer', chave: 'motivoLazer' },
  { id: 'trabalho', chave: 'motivoTrabalho' },
  { id: 'lua-de-mel', chave: 'motivoLuaMel' },
  { id: 'familia', chave: 'motivoFamilia' },
  { id: 'evento', chave: 'motivoEvento' },
];
export const PREFS_QUEM_VIAJA = [
  { id: 'sozinho', chave: 'quemSozinho' },
  { id: 'casal', chave: 'quemCasal' },
  { id: 'familia-criancas', chave: 'quemFamiliaCriancas' },
  { id: 'pet', chave: 'quemPet' },
];
export const PREFS_OCASIAO = [
  { id: 'aniversario', chave: 'ocasAniversario' },
  { id: 'lua-de-mel', chave: 'ocasLuaMel' },
  { id: 'aniversario-casamento', chave: 'ocasAnivCasamento' },
  { id: 'pedido-casamento', chave: 'ocasPedidoCasamento' },
  { id: 'nenhuma', chave: 'ocasNenhuma' },
];
export const PREFS_ACESSIBILIDADE = [
  { id: 'cadeirante', chave: 'acesCadeirante' },
  { id: 'mobilidade-reduzida', chave: 'acesMobilidade' },
  { id: 'terreo', chave: 'acesTerreo' },
  { id: 'banheiro-adaptado', chave: 'acesBanheiro' },
  { id: 'nenhuma', chave: 'acesNenhuma' },
];
export const PREFS_CONTATO = [
  { id: 'whatsapp', chave: 'contatoWhatsapp' },
  { id: 'email', chave: 'contatoEmail' },
  { id: 'sms', chave: 'contatoSms' },
  { id: 'ligacao', chave: 'contatoLigacao' },
];

export interface PrefsCompletas {
  preferencias: string[];
  alergias: string;
  bebidas: string[];
  semAlcool: boolean;
  bebidasObs: string;
  cafeManha: string[];
  dieta: string[];
  comidasObs: string;
  travesseiro: string;
  temperatura: string;
  andar: string;
  silencioso: boolean;
  cama: string;
  toalhasExtras: boolean;
  blackout: boolean;
  acordar: string;
  limpezaHora: string;
  naoPerturbe: boolean;
  earlyCheckin: boolean;
  lateCheckout: boolean;
  lazer: string[];
  // Etapas 7 e 8 — viagem, ocasião, acessibilidade e contato.
  motivoViagem: string;
  motivoObs: string;
  quemViaja: string[];
  idadesCriancas: string;
  quemViajaObs: string;
  ocasiao: string;
  acessibilidade: string[];
  contatoPreferido: string;
}

export const PREFS_COMPLETAS_VAZIAS: PrefsCompletas = {
  preferencias: [], alergias: '',
  bebidas: [], semAlcool: false, bebidasObs: '',
  cafeManha: [], dieta: [], comidasObs: '',
  travesseiro: '', temperatura: '', andar: '',
  silencioso: false, cama: '', toalhasExtras: false, blackout: false,
  acordar: '', limpezaHora: '', naoPerturbe: false, earlyCheckin: false, lateCheckout: false,
  lazer: [],
  motivoViagem: '', motivoObs: '', quemViaja: [], idadesCriancas: '', quemViajaObs: '',
  ocasiao: '', acessibilidade: [], contatoPreferido: '',
};

export function jsonParaPrefsCompletas(json: string): PrefsCompletas {
  try {
    const o = JSON.parse(json || '{}') as Partial<PrefsCompletas>;
    const lista = (v: unknown) =>
      Array.isArray(v) ? v.filter((x): x is string => typeof x === 'string') : [];
    const texto = (v: unknown) => (typeof v === 'string' ? v : '');
    return {
      preferencias: lista(o.preferencias),
      alergias: texto(o.alergias),
      bebidas: lista(o.bebidas),
      semAlcool: o.semAlcool === true,
      bebidasObs: texto(o.bebidasObs),
      cafeManha: lista(o.cafeManha),
      dieta: lista(o.dieta),
      comidasObs: texto(o.comidasObs),
      travesseiro: texto(o.travesseiro),
      temperatura: texto(o.temperatura),
      andar: texto(o.andar),
      silencioso: o.silencioso === true,
      cama: texto(o.cama),
      toalhasExtras: o.toalhasExtras === true,
      blackout: o.blackout === true,
      acordar: texto(o.acordar),
      limpezaHora: texto(o.limpezaHora),
      naoPerturbe: o.naoPerturbe === true,
      earlyCheckin: o.earlyCheckin === true,
      lateCheckout: o.lateCheckout === true,
      lazer: lista(o.lazer),
      motivoViagem: texto(o.motivoViagem),
      motivoObs: texto(o.motivoObs),
      quemViaja: lista(o.quemViaja),
      idadesCriancas: texto(o.idadesCriancas),
      quemViajaObs: texto(o.quemViajaObs),
      ocasiao: texto(o.ocasiao),
      acessibilidade: lista(o.acessibilidade),
      contatoPreferido: texto(o.contatoPreferido),
    };
  } catch {
    return { ...PREFS_COMPLETAS_VAZIAS };
  }
}

export function prefsCompletasParaJson(p: PrefsCompletas): string {
  return JSON.stringify(p);
}

// Compat: a etapa 1 sozinha (o formato antigo continua válido).
export function prefsParaJson(marcadas: string[], alergiasTexto: string): string {
  return JSON.stringify({ preferencias: marcadas, alergias: alergiasTexto });
}

export function jsonParaPrefs(json: string): { marcadas: string[]; alergias: string } {
  const p = jsonParaPrefsCompletas(json);
  return { marcadas: p.preferencias, alergias: p.alergias };
}

// ---------- Resumo das preferências para a equipe ----------
// Só mostra o que o hóspede respondeu — o servidor já filtra as seções
// por cargo (o filtro vive no backend; aqui é só a apresentação).
export function PrefsResumo({ prefs, lang }: { prefs: PreferenciasEquipe; lang: Lang }) {
  const rotulo = (lista: { id: string; chave: string }[], id: string) =>
    t(lang, lista.find((o) => o.id === id)?.chave ?? id);
  const chips = (lista: { id: string; chave: string }[], ids?: string[]) =>
    (ids ?? []).map((id) => (
      <span key={id} className="prefs-chip">{rotulo(lista, id)}</span>
    ));
  const temAlgo =
    (prefs.alergias ?? '') !== '' ||
    (prefs.bebidas ?? []).length > 0 || prefs.semAlcool || (prefs.bebidasObs ?? '') !== '' ||
    (prefs.cafeManha ?? []).length > 0 || (prefs.dieta ?? []).length > 0 || (prefs.comidasObs ?? '') !== '' ||
    prefs.travesseiro || prefs.temperatura || prefs.andar || prefs.silencioso ||
    prefs.cama || prefs.toalhasExtras || prefs.blackout ||
    prefs.acordar || prefs.limpezaHora || prefs.naoPerturbe || prefs.earlyCheckin || prefs.lateCheckout ||
    (prefs.lazer ?? []).length > 0 ||
    prefs.motivoViagem || (prefs.motivoObs ?? '') !== '' ||
    (prefs.quemViaja ?? []).length > 0 || (prefs.idadesCriancas ?? '') !== '' || (prefs.quemViajaObs ?? '') !== '' ||
    prefs.ocasiao || (prefs.acessibilidade ?? []).length > 0 || prefs.contatoPreferido;
  if (!temAlgo) return <p className="muted">{t(lang, 'prefsSemPreferencias')}</p>;
  return (
    <div className="prefs-detalhe">
      {(prefs.alergias ?? '') !== '' && (
        <div className="prefs-alergia">
          <strong>⚠ {t(lang, 'prefsAlergia')}:</strong> {prefs.alergias}
        </div>
      )}
      {((prefs.bebidas ?? []).length > 0 || prefs.semAlcool || (prefs.bebidasObs ?? '') !== '') && (
        <div>
          <p className="prefs-grupo">{t(lang, 'prefsSecBebidas')}</p>
          <p>{chips(PREFS_BEBIDAS, prefs.bebidas)}{prefs.semAlcool && <span className="prefs-chip">{t(lang, 'bebSemAlcool')}</span>}</p>
          {(prefs.bebidasObs ?? '') !== '' && <p className="muted">“{prefs.bebidasObs}”</p>}
        </div>
      )}
      {((prefs.cafeManha ?? []).length > 0 || (prefs.dieta ?? []).length > 0 || (prefs.comidasObs ?? '') !== '') && (
        <div>
          <p className="prefs-grupo">{t(lang, 'prefsSecComidas')}</p>
          <p>{chips(PREFS_CAFE_MANHA, prefs.cafeManha)}{chips(PREFS_DIETA, prefs.dieta)}</p>
          {(prefs.comidasObs ?? '') !== '' && <p className="muted">“{prefs.comidasObs}”</p>}
        </div>
      )}
      {(prefs.travesseiro || prefs.temperatura || prefs.andar || prefs.silencioso || prefs.cama || prefs.toalhasExtras || prefs.blackout) && (
        <div>
          <p className="prefs-grupo">{t(lang, 'prefsSecQuarto')}</p>
          <p className="prefs-linhas">
            {prefs.travesseiro && <span>{t(lang, 'prefsTravesseiro')}: <strong>{rotulo(PREFS_TRAVESSEIRO, prefs.travesseiro)}</strong></span>}
            {prefs.temperatura && <span>{t(lang, 'prefsTemperatura')}: <strong>{rotulo(PREFS_TEMPERATURA, prefs.temperatura)}</strong></span>}
            {prefs.andar && <span>{t(lang, 'prefsAndar')}: <strong>{rotulo(PREFS_ANDAR, prefs.andar)}</strong></span>}
            {prefs.cama && <span>{t(lang, 'prefsCama')}: <strong>{rotulo(PREFS_CAMA, prefs.cama)}</strong></span>}
          </p>
          <p>
            {prefs.silencioso && <span className="prefs-chip">{t(lang, 'quartoSilencioso')}</span>}
            {prefs.toalhasExtras && <span className="prefs-chip">{t(lang, 'toalhasExtras')}</span>}
            {prefs.blackout && <span className="prefs-chip">{t(lang, 'blackout')}</span>}
          </p>
        </div>
      )}
      {(prefs.acordar || prefs.limpezaHora || prefs.naoPerturbe || prefs.earlyCheckin || prefs.lateCheckout) && (
        <div>
          <p className="prefs-grupo">{t(lang, 'prefsSecRotina')}</p>
          <p className="prefs-linhas">
            {prefs.acordar && <span>{t(lang, 'rotinaAcordar')}: <strong>{prefs.acordar}</strong></span>}
            {prefs.limpezaHora && <span>{t(lang, 'rotinaLimpeza')}: <strong>{prefs.limpezaHora}</strong></span>}
          </p>
          <p>
            {prefs.naoPerturbe && <span className="prefs-chip">{t(lang, 'naoPerturbe')}</span>}
            {prefs.earlyCheckin && <span className="prefs-chip">{t(lang, 'earlyCheckin')}</span>}
            {prefs.lateCheckout && <span className="prefs-chip">{t(lang, 'lateCheckout')}</span>}
          </p>
        </div>
      )}
      {(prefs.lazer ?? []).length > 0 && (
        <div>
          <p className="prefs-grupo">{t(lang, 'prefsSecLazer')}</p>
          <p>{chips(PREFS_LAZER, prefs.lazer)}</p>
        </div>
      )}
      {(prefs.motivoViagem || (prefs.quemViaja ?? []).length > 0 || (prefs.motivoObs ?? '') !== '' || (prefs.idadesCriancas ?? '') !== '' || (prefs.quemViajaObs ?? '') !== '') && (
        <div>
          <p className="prefs-grupo">{t(lang, 'prefsSecViagem')}</p>
          <p className="prefs-linhas">
            {prefs.motivoViagem && <span>{t(lang, 'prefsMotivo')}: <strong>{rotulo(PREFS_MOTIVO_VIAGEM, prefs.motivoViagem)}</strong></span>}
          </p>
          <p>{chips(PREFS_QUEM_VIAJA, prefs.quemViaja)}</p>
          {(prefs.idadesCriancas ?? '') !== '' && <p className="muted">{t(lang, 'idadesCriancas')}: {prefs.idadesCriancas}</p>}
          {(prefs.motivoObs ?? '') !== '' && <p className="muted">“{prefs.motivoObs}”</p>}
          {(prefs.quemViajaObs ?? '') !== '' && <p className="muted">“{prefs.quemViajaObs}”</p>}
        </div>
      )}
      {(prefs.ocasiao || (prefs.acessibilidade ?? []).length > 0 || prefs.contatoPreferido) && (
        <div>
          <p className="prefs-grupo">{t(lang, 'prefsSecOcasiao')}</p>
          <p className="prefs-linhas">
            {prefs.ocasiao && <span>{t(lang, 'prefsOcasiao')}: <strong>{rotulo(PREFS_OCASIAO, prefs.ocasiao)}</strong></span>}
            {prefs.contatoPreferido && <span>{t(lang, 'prefsContato')}: <strong>{rotulo(PREFS_CONTATO, prefs.contatoPreferido)}</strong></span>}
          </p>
          <p>{chips(PREFS_ACESSIBILIDADE, prefs.acessibilidade)}</p>
        </div>
      )}
    </div>
  );
}
