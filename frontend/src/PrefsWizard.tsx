// Assistente de preferências do hóspede em 6 etapas (abas).
// Etapa 1 é a original, sem mudar itens nem textos. Cada etapa salva
// ao avançar (nada se perde se fechar no meio); "Pular" avança sem
// salvar aquela etapa. Dá para voltar e mudar depois em "Preferências".
import { useState } from 'react';
import {
  Campo, Modal,
  PREFS_OPCOES, PREFS_BEBIDAS, PREFS_BEBIDAS_ALCOOL,
  PREFS_CAFE_MANHA, PREFS_DIETA,
  PREFS_TRAVESSEIRO, PREFS_TEMPERATURA, PREFS_ANDAR, PREFS_CAMA,
  PREFS_LAZER,
  prefsCompletasParaJson,
  type PrefsCompletas,
} from './components';
import { t, type Lang } from './i18n';

const PASSOS = [
  { titulo: 'oQueQuer', sub: 'prefsSub1', aba: 'prefsAbaEstadia' },
  { titulo: 'prefsPasso2Titulo', sub: 'prefsPasso2Sub', aba: 'prefsAbaTomar' },
  { titulo: 'prefsPasso3Titulo', sub: 'prefsPasso3Sub', aba: 'prefsAbaComer' },
  { titulo: 'prefsPasso4Titulo', sub: 'prefsPasso4Sub', aba: 'prefsAbaQuarto' },
  { titulo: 'prefsPasso5Titulo', sub: 'prefsPasso5Sub', aba: 'prefsAbaRotina' },
  { titulo: 'prefsPasso6Titulo', sub: 'prefsPasso6Sub', aba: 'prefsAbaLazer' },
];

type ListaCampo = 'preferencias' | 'bebidas' | 'cafeManha' | 'dieta' | 'lazer';

export function PrefsWizard({
  lang,
  initial,
  onSalvarEtapa,
  onConcluir,
  onPularTudo,
  modo,
}: {
  lang: Lang;
  initial: PrefsCompletas;
  onSalvarEtapa: (json: string) => void | Promise<void>;
  onConcluir: (json: string) => void | Promise<void>;
  onPularTudo?: () => void;
  modo: 'modal' | 'aba';
}) {
  const [passo, setPasso] = useState(0);
  const [draft, setDraft] = useState<PrefsCompletas>(initial);
  const [salvando, setSalvando] = useState(false);
  const ultimo = passo === PASSOS.length - 1;

  const toggleLista = (campo: ListaCampo, id: string) =>
    setDraft((d) => {
      const lista = d[campo];
      return { ...d, [campo]: lista.includes(id) ? lista.filter((x) => x !== id) : [...lista, id] };
    });
  const set = <K extends keyof PrefsCompletas>(campo: K, valor: PrefsCompletas[K]) =>
    setDraft((d) => ({ ...d, [campo]: valor }));

  const toggleSemAlcool = () =>
    setDraft((d) => {
      const liga = !d.semAlcool;
      return {
        ...d,
        semAlcool: liga,
        bebidas: liga ? d.bebidas.filter((b) => !PREFS_BEBIDAS_ALCOOL.includes(b)) : d.bebidas,
      };
    });

  async function proximo() {
    setSalvando(true);
    try {
      await onSalvarEtapa(prefsCompletasParaJson(draft));
    } finally {
      setSalvando(false);
    }
    if (ultimo) {
      await onConcluir(prefsCompletasParaJson(draft));
      return;
    }
    setPasso(passo + 1);
  }

  function pular() {
    if (ultimo) {
      // Na última etapa, "Pular" é pular tudo (só existe no modal).
      if (onPularTudo) onPularTudo();
      return;
    }
    setPasso(passo + 1);
  }

  const checkList = (
    opcoes: { id: string; chave: string }[],
    valores: string[],
    campo: ListaCampo,
    desabilitados: string[] = [],
  ) => (
    <div className="check-list">
      {opcoes.map((o) => (
        <label key={o.id}>
          <input
            type="checkbox"
            checked={valores.includes(o.id)}
            disabled={desabilitados.includes(o.id)}
            onChange={() => toggleLista(campo, o.id)}
          />
          {t(lang, o.chave)}
        </label>
      ))}
    </div>
  );

  const radios = (
    opcoes: { id: string; chave: string }[],
    valor: string,
    campo: 'travesseiro' | 'temperatura' | 'andar' | 'cama',
  ) => (
    <div className="prefs-radio">
      {opcoes.map((o) => (
        <label key={o.id}>
          <input
            type="radio"
            name={`prefs-${campo}`}
            checked={valor === o.id}
            onChange={() => set(campo, o.id)}
          />
          {t(lang, o.chave)}
        </label>
      ))}
    </div>
  );

  const conteudoEtapa = () => {
    switch (passo) {
      case 0:
        return (
          <>
            <div className="check-list">
              {PREFS_OPCOES.map((o) => (
                <label key={o.id}>
                  <input
                    type="checkbox"
                    checked={draft.preferencias.includes(o.id)}
                    onChange={() => toggleLista('preferencias', o.id)}
                  />
                  {t(lang, o.chave)}
                </label>
              ))}
            </div>
            <Campo label={t(lang, 'alergias')}>
              <textarea
                value={draft.alergias}
                onChange={(e) => set('alergias', e.target.value)}
                placeholder="Ex.: sem glúten, sem amendoim…"
              />
            </Campo>
          </>
        );
      case 1:
        return (
          <>
            {checkList(
              PREFS_BEBIDAS,
              draft.bebidas,
              'bebidas',
              draft.semAlcool ? PREFS_BEBIDAS_ALCOOL : [],
            )}
            <div className="check-list">
              <label>
                <input type="checkbox" checked={draft.semAlcool} onChange={toggleSemAlcool} />
                {t(lang, 'bebSemAlcool')}
              </label>
            </div>
            <Campo label={t(lang, 'bebObs')}>
              <textarea
                value={draft.bebidasObs}
                onChange={(e) => set('bebidasObs', e.target.value)}
                placeholder={t(lang, 'bebObsPh')}
              />
            </Campo>
          </>
        );
      case 2:
        return (
          <>
            <p className="prefs-grupo">{t(lang, 'prefsCafeManha')}</p>
            {checkList(PREFS_CAFE_MANHA, draft.cafeManha, 'cafeManha')}
            <p className="prefs-grupo">{t(lang, 'prefsDieta')}</p>
            {checkList(PREFS_DIETA, draft.dieta, 'dieta')}
            <Campo label={t(lang, 'comObs')}>
              <textarea
                value={draft.comidasObs}
                onChange={(e) => set('comidasObs', e.target.value)}
                placeholder={t(lang, 'comObsPh')}
              />
            </Campo>
          </>
        );
      case 3:
        return (
          <>
            <p className="prefs-grupo">{t(lang, 'prefsTravesseiro')}</p>
            {radios(PREFS_TRAVESSEIRO, draft.travesseiro, 'travesseiro')}
            <p className="prefs-grupo">{t(lang, 'prefsTemperatura')}</p>
            {radios(PREFS_TEMPERATURA, draft.temperatura, 'temperatura')}
            <p className="prefs-grupo">{t(lang, 'prefsAndar')}</p>
            {radios(PREFS_ANDAR, draft.andar, 'andar')}
            <p className="prefs-grupo">{t(lang, 'prefsCama')}</p>
            {radios(PREFS_CAMA, draft.cama, 'cama')}
            <div className="check-list" style={{ marginTop: '.6rem' }}>
              <label>
                <input type="checkbox" checked={draft.silencioso} onChange={() => set('silencioso', !draft.silencioso)} />
                {t(lang, 'quartoSilencioso')}
              </label>
              <label>
                <input type="checkbox" checked={draft.toalhasExtras} onChange={() => set('toalhasExtras', !draft.toalhasExtras)} />
                {t(lang, 'toalhasExtras')}
              </label>
              <label>
                <input type="checkbox" checked={draft.blackout} onChange={() => set('blackout', !draft.blackout)} />
                {t(lang, 'blackout')}
              </label>
            </div>
          </>
        );
      case 4:
        return (
          <>
            <Campo label={t(lang, 'rotinaAcordar')}>
              <input type="time" value={draft.acordar} onChange={(e) => set('acordar', e.target.value)} />
            </Campo>
            <Campo label={t(lang, 'rotinaLimpeza')}>
              <input type="time" value={draft.limpezaHora} onChange={(e) => set('limpezaHora', e.target.value)} />
            </Campo>
            <div className="check-list">
              <label>
                <input type="checkbox" checked={draft.naoPerturbe} onChange={() => set('naoPerturbe', !draft.naoPerturbe)} />
                {t(lang, 'naoPerturbe')}
              </label>
              <label>
                <input type="checkbox" checked={draft.earlyCheckin} onChange={() => set('earlyCheckin', !draft.earlyCheckin)} />
                {t(lang, 'earlyCheckin')}
              </label>
              <label>
                <input type="checkbox" checked={draft.lateCheckout} onChange={() => set('lateCheckout', !draft.lateCheckout)} />
                {t(lang, 'lateCheckout')}
              </label>
            </div>
          </>
        );
      default:
        return checkList(PREFS_LAZER, draft.lazer, 'lazer');
    }
  };

  const corpo = (
    <div>
      <div className="prefs-passos" role="tablist">
        {PASSOS.map((p, i) => (
          <button
            key={p.aba}
            type="button"
            role="tab"
            aria-selected={passo === i}
            className={`prefs-passo${passo === i ? ' ativo' : ''}${i < passo ? ' feito' : ''}`}
            onClick={() => setPasso(i)}
          >
            {t(lang, p.aba)}
          </button>
        ))}
      </div>
      <p className="prefs-progresso">{t(lang, 'prefsPassoDe').replace('{n}', String(passo + 1))}</p>
      <p className="muted" style={{ marginBottom: '.6rem' }}>{t(lang, PASSOS[passo].sub)}</p>
      {conteudoEtapa()}
      <div className="linha">
        <button className="btn btn-outline" disabled={passo === 0 || salvando} onClick={() => setPasso(passo - 1)}>
          {t(lang, 'prefsVoltar')}
        </button>
        {!(ultimo && modo === 'aba') && (
          <button className="btn btn-outline" disabled={salvando} onClick={pular}>
            {t(lang, 'pular')}
          </button>
        )}
        <button className="btn btn-gold" disabled={salvando} onClick={proximo}>
          {ultimo ? t(lang, 'salvar') : t(lang, 'prefsProximo')}
        </button>
      </div>
    </div>
  );

  if (modo === 'modal') {
    return (
      <Modal onFechar={onPularTudo ?? (() => undefined)} titulo={t(lang, PASSOS[passo].titulo)}>
        {corpo}
      </Modal>
    );
  }
  return corpo;
}
