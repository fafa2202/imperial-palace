// Assistente de preferências do hóspede em 8 etapas (abas).
// Etapas 1 a 6 como antes; 7 e 8 (viagem, ocasião/acessibilidade)
// foram anexadas no fim, sem mudar a ordem nem os textos das 6.
// Cada etapa salva ao avançar (nada se perde se fechar no meio);
// "Pular" avança sem salvar aquela etapa. Dá para voltar e mudar
// depois em "Preferências".
// Layout (§42): o mesmo assistente, dois desenhos — mobile segue o
// layout da referência (fluxo em tela cheia); desktop tem duas colunas
// (painel verde-escuro com a etapa e foto + respostas em grade).
import { useState } from 'react';
import { IMG } from './conteudoHotel';
import {
  Campo, Modal,
  PREFS_OPCOES, PREFS_BEBIDAS, PREFS_BEBIDAS_ALCOOL,
  PREFS_CAFE_MANHA, PREFS_DIETA,
  PREFS_TRAVESSEIRO, PREFS_TEMPERATURA, PREFS_ANDAR, PREFS_CAMA,
  PREFS_LAZER,
  PREFS_MOTIVO_VIAGEM, PREFS_QUEM_VIAJA, PREFS_OCASIAO, PREFS_ACESSIBILIDADE, PREFS_CONTATO,
  prefsCompletasParaJson,
  type PrefsCompletas,
} from './componentesCompartilhados';
import { t, type Lang } from './i18n';

const PASSOS = [
  { titulo: 'oQueQuer', sub: 'prefsSub1', aba: 'prefsAbaEstadia' },
  { titulo: 'prefsPasso2Titulo', sub: 'prefsPasso2Sub', aba: 'prefsAbaTomar' },
  { titulo: 'prefsPasso3Titulo', sub: 'prefsPasso3Sub', aba: 'prefsAbaComer' },
  { titulo: 'prefsPasso4Titulo', sub: 'prefsPasso4Sub', aba: 'prefsAbaQuarto' },
  { titulo: 'prefsPasso5Titulo', sub: 'prefsPasso5Sub', aba: 'prefsAbaRotina' },
  { titulo: 'prefsPasso6Titulo', sub: 'prefsPasso6Sub', aba: 'prefsAbaLazer' },
  { titulo: 'prefsPasso7Titulo', sub: 'prefsPasso7Sub', aba: 'prefsAbaViagem' },
  { titulo: 'prefsPasso8Titulo', sub: 'prefsPasso8Sub', aba: 'prefsAbaOcasiao' },
];

type ListaCampo = 'preferencias' | 'bebidas' | 'cafeManha' | 'dieta' | 'lazer' | 'quemViaja' | 'acessibilidade';

export function PreferenciasHospede({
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
  const [erroSalvar, setErroSalvar] = useState('');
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

  // "Nenhuma" em acessibilidade é exclusiva: marca só ela, ou tira
  // ela quando outra opção é marcada.
  const toggleAcessibilidade = (id: string) =>
    setDraft((d) => {
      if (id === 'nenhuma') {
        return { ...d, acessibilidade: d.acessibilidade.includes('nenhuma') ? [] : ['nenhuma'] };
      }
      const resto = d.acessibilidade.filter((x) => x !== 'nenhuma');
      return {
        ...d,
        acessibilidade: resto.includes(id) ? resto.filter((x) => x !== id) : [...resto, id],
      };
    });

  async function proximo() {
    if (salvando) return;
    setSalvando(true);
    setErroSalvar('');
    try {
      await onSalvarEtapa(prefsCompletasParaJson(draft));
      if (ultimo) {
        await onConcluir(prefsCompletasParaJson(draft));
        return;
      }
      setPasso(passo + 1);
    } catch (e) {
      // Salvar falhou: fica na etapa, com o erro na tela e chance de repetir.
      setErroSalvar(e instanceof Error ? e.message : 'Não consegui salvar suas preferências. Tente de novo.');
    } finally {
      setSalvando(false);
    }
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
    <div className="check-list quiz-opcoes">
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
    campo: 'travesseiro' | 'temperatura' | 'andar' | 'cama' | 'motivoViagem' | 'ocasiao' | 'contatoPreferido',
  ) => (
    <div className="prefs-radio quiz-opcoes">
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
            <div className="check-list quiz-opcoes">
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
            <div className="check-list quiz-opcoes">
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
            <div className="check-list quiz-opcoes" style={{ marginTop: '.6rem' }}>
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
            <div className="check-list quiz-opcoes">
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
      case 6:
        return (
          <>
            <p className="prefs-grupo">{t(lang, 'prefsMotivo')}</p>
            {radios(PREFS_MOTIVO_VIAGEM, draft.motivoViagem, 'motivoViagem')}
            <Campo label={t(lang, 'motivoObs')}>
              <textarea
                value={draft.motivoObs}
                onChange={(e) => set('motivoObs', e.target.value)}
                placeholder={t(lang, 'motivoObsPh')}
              />
            </Campo>
            <p className="prefs-grupo">{t(lang, 'prefsQuemViaja')}</p>
            {checkList(PREFS_QUEM_VIAJA, draft.quemViaja, 'quemViaja')}
            {draft.quemViaja.includes('familia-criancas') && (
              <Campo label={t(lang, 'idadesCriancas')}>
                <input
                  value={draft.idadesCriancas}
                  onChange={(e) => set('idadesCriancas', e.target.value)}
                  placeholder={t(lang, 'idadesCriancasPh')}
                />
              </Campo>
            )}
            <Campo label={t(lang, 'quemViajaObs')}>
              <textarea
                value={draft.quemViajaObs}
                onChange={(e) => set('quemViajaObs', e.target.value)}
                placeholder={t(lang, 'quemViajaObsPh')}
              />
            </Campo>
          </>
        );
      case 7:
        return (
          <>
            <p className="prefs-grupo">{t(lang, 'prefsOcasiao')}</p>
            {radios(PREFS_OCASIAO, draft.ocasiao, 'ocasiao')}
            {draft.ocasiao === 'aniversario' && (
              <p className="muted">{t(lang, 'prefsAniversarioNota')}</p>
            )}
            <p className="prefs-grupo">{t(lang, 'prefsAcessibilidade')}</p>
            <div className="check-list quiz-opcoes">
              {PREFS_ACESSIBILIDADE.map((o) => (
                <label key={o.id}>
                  <input
                    type="checkbox"
                    checked={draft.acessibilidade.includes(o.id)}
                    onChange={() => toggleAcessibilidade(o.id)}
                  />
                  {t(lang, o.chave)}
                </label>
              ))}
            </div>
            <p className="prefs-grupo">{t(lang, 'prefsContato')}</p>
            {radios(PREFS_CONTATO, draft.contatoPreferido, 'contatoPreferido')}
          </>
        );
      default:
        return checkList(PREFS_LAZER, draft.lazer, 'lazer');
    }
  };

  // Layout responsivo (§42): o mesmo assistente, dois desenhos.
  // Mobile (até 860px): fluxo em tela cheia da referência — topo com
  // voltar, contador e pular; barra de progresso; cartão branco com a
  // pergunta e as respostas em pílulas; botão verde grande embaixo
  // (fixo enquanto rola). Tablet (861–1023px): o mesmo fluxo, cartão
  // centralizado com largura máxima. Desktop (a partir de 1024px):
  // duas colunas — painel esquerdo verde-escuro com o número/título
  // da etapa, a pergunta, os 8 passos e uma foto do hotel; painel
  // direito claro com as respostas em grade de 2 colunas. Sem timer
  // e sem certo/errado (o verde + check marca a escolhida).
  const contador = t(lang, 'prefsPassoDe').replace('{n}', String(passo + 1).padStart(2, '0'));
  const corpo = (
    <div className="quiz">
      <aside className="quiz-lado">
        <p className="quiz-lado-marca">Imperial Palace</p>
        <p className="quiz-lado-passo">{contador}</p>
        <h3 className="quiz-lado-pergunta">{t(lang, PASSOS[passo].titulo)}</h3>
        <p className="quiz-lado-sub">{t(lang, PASSOS[passo].sub)}</p>
        <ol className="quiz-passos">
          {PASSOS.map((p, i) => (
            <li
              key={p.aba}
              className={i < passo ? 'feito' : i === passo ? 'atual' : ''}
              aria-current={i === passo ? 'step' : undefined}
            >
              <span>{i + 1}</span>
            </li>
          ))}
        </ol>
        <div
          className="quiz-barra"
          role="progressbar"
          aria-valuenow={passo + 1}
          aria-valuemin={1}
          aria-valuemax={PASSOS.length}
        >
          <div
            className="quiz-barra-preenchida"
            style={{ width: `${((passo + 1) / PASSOS.length) * 100}%` }}
          />
        </div>
        <figure className="quiz-lado-foto">
          <img src={IMG.posterPiscina} alt="" loading="lazy" />
        </figure>
      </aside>
      <div className="quiz-principal">
        <div className="quiz-topo">
          <button
            type="button"
            className="quiz-voltar"
            disabled={passo === 0 || salvando}
            onClick={() => setPasso(passo - 1)}
            aria-label={t(lang, 'prefsVoltar')}
          >
            ←
          </button>
          <p className="quiz-contador">{contador}</p>
          {!(ultimo && modo === 'aba') ? (
            <button type="button" className="quiz-pular" disabled={salvando} onClick={pular}>
              {t(lang, 'pular')}
            </button>
          ) : (
            <span className="quiz-pular-vazio" aria-hidden="true" />
          )}
        </div>
        <div
          className="quiz-barra"
          role="progressbar"
          aria-valuenow={passo + 1}
          aria-valuemin={1}
          aria-valuemax={PASSOS.length}
        >
          <div
            className="quiz-barra-preenchida"
            style={{ width: `${((passo + 1) / PASSOS.length) * 100}%` }}
          />
        </div>
        <div className="quiz-cartao">
          <p className="quiz-categoria">{t(lang, PASSOS[passo].aba)}</p>
          <h3 className="quiz-pergunta">{t(lang, PASSOS[passo].titulo)}</h3>
          <p className="muted quiz-sub" style={{ marginBottom: '.6rem' }}>{t(lang, PASSOS[passo].sub)}</p>
          {conteudoEtapa()}
        </div>
        {erroSalvar && <p className="msg erro" role="alert">{erroSalvar}</p>}
        <div className="quiz-acoes">
          <button className="quiz-next" disabled={salvando} onClick={proximo}>
            {ultimo ? t(lang, 'salvar') : t(lang, 'prefsProximo')}
          </button>
        </div>
      </div>
    </div>
  );

  if (modo === 'modal') {
    return (
      <Modal onFechar={onPularTudo ?? (() => undefined)} grande>
        {corpo}
      </Modal>
    );
  }
  return corpo;
}
