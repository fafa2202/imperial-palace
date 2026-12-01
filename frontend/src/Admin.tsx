import { useEffect, useState } from 'react';
import {
  BRL, atualizarQuarto, chegadasHoje, criarQuarto, getNotificacoes, listarQuartos, listarUsuarios, meuPainel,
  painelAdmin, painelEquipe, removerQuarto, saidasHoje, salvarPainelAdmin,
  type PainelEquipeLinha, type Quarto, type Sessao, type UsuarioAdmin,
} from './api';
import type { Lang } from './i18n';
import { t } from './i18n';

type AbaAdmin = 'visao' | 'reservas' | 'alertas' | 'equipe' | 'financeiro' | 'relatorios';

interface Movimento {
  reservaId: string;
  hospede: string;
  quarto: number;
  checkin: string;
  checkout: string;
  status: string;
  checkinFeito: boolean;
  checkoutFeito: boolean;
  documento: string;
  telefone: string;
  horaChegada: string;
}

export function AdminPanel({
  lang, sessao, onVoltar, notify,
}: {
  lang: Lang;
  sessao: Sessao;
  onVoltar: () => void;
  notify: (m: string) => void;
}) {
  const [aba, setAba] = useState<AbaAdmin>('visao');
  const [doc, setDoc] = useState<Record<string, unknown> | null>(null);
  const [painel, setPainel] = useState<Record<string, unknown> | null>(null);
  const [erro, setErro] = useState('');
  const [carregando, setCarregando] = useState(true);
  const [busca, setBusca] = useState('');
  const [naoLidas, setNaoLidas] = useState(0);
  const [chegadas, setChegadas] = useState<Movimento[]>([]);
  const [saidas, setSaidas] = useState<Movimento[]>([]);
  const [reservasLista, setReservasLista] = useState<PainelEquipeLinha[]>([]);
  const lideranca = !!sessao.ehLideranca;

  useEffect(() => {
    setCarregando(true);
    const tarefas: Promise<unknown>[] = [meuPainel()];
    if (lideranca) tarefas.push(painelAdmin());
    Promise.allSettled(tarefas).then(([p, d]) => {
      if (p.status === 'fulfilled') setPainel(p.value as Record<string, unknown>);
      if (d && d.status === 'fulfilled') setDoc(d.value as Record<string, unknown>);
      if (p.status === 'rejected') setErro('Não consegui carregar o painel.');
      setCarregando(false);
    });
    getNotificacoes().then((n) => setNaoLidas(n.naoLidas)).catch(() => undefined);
    chegadasHoje().then(setChegadas).catch(() => undefined);
    saidasHoje().then(setSaidas).catch(() => undefined);
    painelEquipe('recepcao').then((p) => setReservasLista(p.reservas)).catch(() => undefined);
  }, [lideranca]);

  // Busca do topo: salta para a aba certa conforme a palavra.
  function buscarAdmin(q: string) {
    setBusca(q);
    const n = q.toLowerCase().normalize('NFD').replace(/[\u0300-\u036f]/g, '');
    if (!n.trim()) return;
    if (/reserva|quarto|hospede|chegada|saida|movimento/.test(n)) setAba('reservas');
    else if (/alerta/.test(n)) setAba('alertas');
    else if (/equipe|funcionario|cargo|usuario|pessoa/.test(n)) setAba('equipe');
    else if (/finan|lucro|receita|despesa/.test(n)) setAba('financeiro');
    else if (/relatorio/.test(n)) setAba('relatorios');
    else setAba('visao');
  }

  const abas: { id: AbaAdmin; label: string }[] = lideranca
    ? [
        { id: 'visao', label: t(lang, 'visaoGeral') },
        { id: 'reservas', label: t(lang, 'reservasMovimento') },
        { id: 'alertas', label: t(lang, 'alertas') },
        { id: 'equipe', label: t(lang, 'equipe') },
        { id: 'financeiro', label: t(lang, 'financeiro') },
        { id: 'relatorios', label: t(lang, 'relatorios') },
      ]
    : [
        { id: 'visao', label: t(lang, 'visaoGeral') },
        { id: 'reservas', label: t(lang, 'reservasMovimento') },
        { id: 'alertas', label: t(lang, 'alertas') },
      ];

  const indicadores = (doc?.indicadores ?? {}) as Record<string, string>;
  const tarefas = (doc?.tarefas ?? painel?.tarefas ?? []) as { titulo: string; detalhe: string; status: string }[];
  const alertasDoc = (doc?.alertas ?? []) as string[];
  const equipeDoc = (doc?.equipe ?? []) as { nome: string; cargo: string; status: string }[];
  const financeiroMensal = (doc?.financeiroMensal ?? []) as { mes: string; receita: number; lucro: number }[];
  const receita = Number(doc?.receita ?? 326400);
  const despesas = Number(doc?.despesas ?? 238100);
  const lucro = Number(doc?.lucro ?? receita - despesas);

  // Subtítulos dos cartões de indicadores (textos que já existem no painel).
  const subIndicador: Record<string, string> = {
    'Ocupação': 'Ocupação-alvo 80%',
    'Diária média': 'Por noite',
    'RevPAR': 'Por quarto disponível',
    'Funcionários': '32 cargos · 8 setores',
    'Lucro': 'Receita − despesas',
  };
  const ocupacaoTxt =
    indicadores['Ocupação'] ??
    ((painel?.indicadores as Record<string, string> | undefined)?.['Ocupação'] ?? '80%');
  const ocupacaoPct = Math.min(100, Math.max(0, parseInt(String(ocupacaoTxt).replace(/\D/g, ''), 10) || 80));
  const indicadoresPainel = (painel?.indicadores ?? {}) as Record<string, string>;

  // Contagens reais do dia (para os cartões de Reservas e Check-ins).
  const checkinsFeitos = chegadas.filter((c) => c.checkinFeito).length;
  const movimentoHoje = chegadas.length + saidas.length;

  // Salva a Receita editada no cartão (mesmo padrão da aba Financeiro).
  const salvarReceita = (valorBruto: string) => {
    if (!doc) return;
    const raw = valorBruto.replace(/[^\d,]/g, '');
    if (!raw) return;
    const n = Number(raw.replace(',', '.'));
    if (Number.isNaN(n)) return;
    const receitaNum = Math.round(n * 100) / 100;
    salvarDoc({ ...doc, receita: receitaNum, lucro: receitaNum - (doc.despesas as number) });
  };

  async function salvarDoc(novo: Record<string, unknown>) {
    setDoc(novo);
    try {
      await salvarPainelAdmin(JSON.stringify(novo));
      notify('Painel salvo no banco.');
    } catch (e) {
      setErro(e instanceof Error ? e.message : 'Não consegui salvar o painel.');
    }
  }

  const setIndicador = (chave: string, valor: string) => {
    if (!doc) return;
    salvarDoc({ ...doc, indicadores: { ...indicadores, [chave]: valor } });
  };

  return (
    <div className="admin">
      <aside className="admin-menu">
        <a className="logo" href="#" onClick={(e) => e.preventDefault()}>
          ✦ IMPERIAL <span>PALACE</span>
        </a>
        <p className="admin-secao">Menu</p>
        {abas.map((a) => (
          <button key={a.id} className={aba === a.id ? 'ativo' : ''} onClick={() => setAba(a.id)}>
            <IconeAdmin id={a.id} />
            <span className="dz-menu-label">{a.label}</span>
            {a.id === 'alertas' && naoLidas > 0 && <span className="dash-badge">{naoLidas}</span>}
          </button>
        ))}
        <p className="admin-secao">Geral</p>
        <button className="voltar" onClick={onVoltar}>
          <IconeAdmin id="voltar" />
          {t(lang, 'voltarSite')}
        </button>
        <div className="admin-ocupacao">
          <small>Ocupação agora</small>
          <b>{ocupacaoPct}%</b>
          <span>Diária média {indicadores['Diária média'] ?? indicadoresPainel['Diária média'] ?? 'R$ 500'}</span>
          <span>RevPAR {indicadores['RevPAR'] ?? indicadoresPainel['RevPAR'] ?? 'R$ 400'}</span>
        </div>
      </aside>
      <main className="admin-conteudo">
        <div className="admin-topo">
          <div className="admin-busca">
            <svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" aria-hidden="true"><circle cx="11" cy="11" r="7" /><path d="m20 20-3.8-3.8" /></svg>
            <input
              value={busca}
              onChange={(e) => buscarAdmin(e.target.value)}
              placeholder="Buscar hóspedes, quartos, equipe, tarefas, alertas…"
              aria-label="Buscar no painel"
            />
            <span className="cmd-chip">⌘F</span>
          </div>
          <button className="admin-sino" aria-label={t(lang, 'alertas')} onClick={() => setAba('alertas')}>
            <svg width="19" height="19" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><rect x="2.5" y="4.5" width="19" height="15" rx="2" /><path d="M3.5 6.5 12 13l8.5-6.5" /></svg>
          </button>
          <button className="admin-sino" aria-label={t(lang, 'notificacoes')} onClick={() => setAba('alertas')}>
            <svg width="19" height="19" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><path d="M18 8a6 6 0 0 0-12 0c0 7-3 9-3 9h18s-3-2-3-9" /><path d="M13.7 21a2 2 0 0 1-3.4 0" /></svg>
            {naoLidas > 0 && <span className="bolinha">{naoLidas}</span>}
          </button>
          <span className="admin-avatar" aria-hidden="true">{iniciais(sessao.nome)}</span>
          <span className="admin-usuario-topo">
            <b>{sessao.nome}</b>
            <small>{sessao.usuario}</small>
          </span>
        </div>
        <div className="admin-cabecalho">
          <div>
            <h2>{aba === 'visao' ? String(painel?.titulo ?? t(lang, 'visaoGeral')) : abas.find((a) => a.id === aba)?.label}</h2>
            {aba === 'visao' && painel?.subtitulo ? <p className="muted">{String(painel.subtitulo)}</p> : null}
          </div>
          {aba === 'visao' && (
            <div className="admin-acoes">
              {lideranca && (
                <button className="dz-btn-verde" onClick={() => doc && salvarDoc(doc)}>
                  + {t(lang, 'salvarPainel')}
                </button>
              )}
              <button className="dz-btn-outline" onClick={() => setAba('reservas')}>
                {t(lang, 'reservas')}
              </button>
            </div>
          )}
        </div>
        {carregando && <p className="muted">{t(lang, 'carregando')}</p>}
        {erro && <p className="msg erro">{erro}</p>}

        {aba === 'visao' && (
          <div>
            <div className="dz-kpis">
              {lideranca ? (
                <>
                  <div className="dz-kpi cheio">
                    <span className="dz-seta" aria-hidden="true">↗</span>
                    <small>Ocupação</small>
                    <input
                      className="dz-valor-input"
                      value={indicadores['Ocupação'] ?? ''}
                      onChange={(e) => setDoc({ ...doc, indicadores: { ...indicadores, Ocupação: e.target.value } })}
                      onBlur={(e) => setIndicador('Ocupação', e.target.value)}
                      aria-label="Ocupação"
                    />
                    <span className="dz-sub">Ocupação-alvo 80%</span>
                  </div>
                  <div className="dz-kpi">
                    <span className="dz-seta" aria-hidden="true">↗</span>
                    <small>Receita</small>
                    <input
                      className="dz-valor-input"
                      value={BRL(receita)}
                      onChange={(e) => {
                        const raw = e.target.value.replace(/[^\d,]/g, '');
                        if (!raw) return;
                        const n = Number(raw.replace(',', '.'));
                        if (!Number.isNaN(n)) setDoc({ ...doc, receita: Math.round(n * 100) / 100 });
                      }}
                      onBlur={(e) => salvarReceita(e.target.value)}
                      aria-label="Receita"
                    />
                    <span className="dz-sub">Receita do mês</span>
                  </div>
                  <div className="dz-kpi">
                    <span className="dz-seta" aria-hidden="true">↗</span>
                    <small>Reservas</small>
                    <b className="dz-valor">{movimentoHoje}</b>
                    <span className="dz-sub">Chegadas e saídas de hoje</span>
                  </div>
                  <div className="dz-kpi">
                    <span className="dz-seta" aria-hidden="true">↗</span>
                    <small>Check-ins</small>
                    <b className="dz-valor">{checkinsFeitos}</b>
                    <span className="dz-sub">de {chegadas.length} chegadas hoje</span>
                  </div>
                </>
              ) : (
                Object.entries(indicadoresPainel).slice(0, 4).map(([k, v], i) => (
                  <div className={`dz-kpi${i === 0 ? ' cheio' : ''}`} key={k}>
                    <span className="dz-seta" aria-hidden="true">↗</span>
                    <small>{k}</small>
                    <b className="dz-valor">{v}</b>
                    <span className="dz-sub">{subIndicador[k] ?? ''}</span>
                  </div>
                ))
              )}
            </div>
            <div className="dz-fileira">
              {financeiroMensal.length > 0 && (
                <div className="dz-card">
                  <h3>Receita e lucro por mês</h3>
                  <div className="dz-barras">
                    {financeiroMensal.map((f) => {
                      const max = Math.max(...financeiroMensal.map((x) => x.receita));
                      const margem = f.receita > 0 ? Math.round((f.lucro / f.receita) * 100) : 0;
                      const ehMax = f.receita === max;
                      return (
                        <div className="dz-col" key={f.mes}>
                          {ehMax && <span className="dz-tag">{margem}% de lucro</span>}
                          <span className="dz-valor-mes">{BRL(f.receita)}</span>
                          <div className="dz-par">
                            <div className="dz-barra rec" style={{ height: `${Math.max(8, (f.receita / max) * 110)}px` }} />
                            <div className="dz-barra luc" style={{ height: `${Math.max(6, (f.lucro / max) * 110)}px` }} />
                          </div>
                          <small>{f.mes.split('/')[0]}</small>
                        </div>
                      );
                    })}
                  </div>
                  <p className="dz-legenda">
                    <span><i style={{ background: 'var(--dz-green)' }} /> Receita</span>{' · '}
                    <span><i style={{ background: 'var(--dz-green-lt)' }} /> Lucro</span>
                  </p>
                </div>
              )}
              <div className="dz-card">
                <h3>Lembretes</h3>
                {chegadas.length > 0 ? (
                  <>
                    <p className="dz-destaque"><b>{chegadas[0].hospede}</b></p>
                    <p className="muted">
                      Quarto {chegadas[0].quarto}
                      {chegadas[0].horaChegada ? ` · Chegada prevista ${chegadas[0].horaChegada}` : ''}
                    </p>
                    <p style={{ marginTop: '.5rem' }}>
                      {chegadas[0].checkinFeito ? (
                        <span className="badge pago">Check-in feito</span>
                      ) : (
                        <span className="badge aguardando">Check-in pendente</span>
                      )}
                    </p>
                  </>
                ) : (
                  <p className="muted" style={{ marginTop: '.5rem' }}>Nenhuma chegada hoje.</p>
                )}
                <button className="dz-btn-verde dz-bloco" style={{ marginTop: '1rem' }} onClick={() => setAba('reservas')}>
                  ▶ Ver chegadas
                </button>
                {tarefas.length > 0 && (
                  <>
                    <div className="dz-divisor" />
                    <p className="dz-subtitulo">Suas tarefas</p>
                    {tarefas.slice(0, 2).map((tf, i) => (
                      <div className="dz-linha" key={i}>
                        <span className="dz-ponto" aria-hidden="true" />
                        <span className="dz-txt">
                          <b>{tf.titulo}</b>
                          <small>{tf.detalhe}</small>
                        </span>
                        <span className={`dz-pill ${pillStatus(tf.status)}`}>{tf.status}</span>
                      </div>
                    ))}
                  </>
                )}
              </div>
              <div className="dz-card">
                <div className="dz-card-head">
                  <h3>{t(lang, 'reservas')}</h3>
                  <button className="dz-mini" onClick={() => setAba('reservas')}>Ver todas</button>
                </div>
                {reservasLista.length === 0 && <p className="muted">Nenhuma reserva.</p>}
                {reservasLista.slice(0, 5).map((r) => (
                  <div className="dz-linha" key={r.reservaId}>
                    <span
                      className={`dz-icone ${r.pago ? 'pago' : r.status === 'AGUARDANDO_PIX' || r.status === 'TRAVADA' ? 'aguardando' : 'devendo'}`}
                      aria-hidden="true"
                    >
                      {iniciais(r.hospede)}
                    </span>
                    <span className="dz-txt">
                      <b>{r.hospede}</b>
                      <small>Quarto {r.quarto} · {dataCurta(r.checkin)} → {dataCurta(r.checkout)}</small>
                    </span>
                  </div>
                ))}
              </div>
            </div>
            <div className="dz-fileira">
              <div className="dz-card">
                <div className="dz-card-head">
                  <h3>{t(lang, 'equipe')}</h3>
                  {lideranca && <button className="dz-mini" onClick={() => setAba('equipe')}>Ver equipe</button>}
                </div>
                {lideranca ? (
                  <>
                    {equipeDoc.slice(0, 4).map((e, i) => (
                      <div className="dz-linha" key={i}>
                        <span className={`dz-avatar tom-${i % 4}`} aria-hidden="true">{iniciaisEquipe(e.nome, e.cargo)}</span>
                        <span className="dz-txt">
                          <b>{e.nome}</b>
                          <small>{e.cargo}</small>
                        </span>
                        <span className={`dz-pill ${pillStatus(e.status)}`}>{e.status}</span>
                      </div>
                    ))}
                  </>
                ) : (
                  <div className="dz-linha">
                    <span className="dz-avatar tom-0" aria-hidden="true">{iniciais(sessao.nome)}</span>
                    <span className="dz-txt">
                      <b>{sessao.nome}</b>
                      <small>{sessao.cargo}{sessao.setor ? ` · ${sessao.setor}` : ''}</small>
                    </span>
                  </div>
                )}
                <p className="muted" style={{ marginTop: '.7rem' }}>
                  32 cargos · 8 setores · cada pessoa vê só o seu painel e responde a um chefe só.
                </p>
              </div>
              <DonutOcupacao valor={ocupacaoPct} />
              <ContagemCheckin aoIr={() => setAba('reservas')} />
            </div>
            {painel?.mensagem ? <p style={{ marginTop: '1rem' }}>{String(painel.mensagem)}</p> : null}
          </div>
        )}

        {aba === 'reservas' && <ReservasMovimento lang={lang} sessao={sessao} notify={notify} />}

        {aba === 'alertas' && (
          <div>
            <div className="alertas-lado">
              <div>
                {alertasDoc.length === 0 && <p className="muted">Nenhum alerta automático ainda.</p>}
                {alertasDoc.map((a, i) => (
                  <div className="alerta" key={i}>{a}</div>
                ))}
              </div>
              <AlertasEquipe />
            </div>
          </div>
        )}

        {aba === 'equipe' && lideranca && (
          <div>
            {equipeDoc.map((e, i) => (
              <div className="tarefa" key={i}>
                <span className="status">{e.status}</span>
                <b>{e.nome}</b>
                <small>{e.cargo}</small>
              </div>
            ))}
            <p className="muted" style={{ marginTop: '.8rem' }}>
              32 cargos · 8 setores · cada pessoa vê só o seu painel e responde a um chefe só.
            </p>
            <ListaUsuarios lang={lang} />
          </div>
        )}

        {aba === 'financeiro' && lideranca && (
          <div>
            <div className="indicadores kpis-3">
              <div className="indicador">
                <small>{t(lang, 'receita')}</small>
                <input
                  value={BRL(receita)}
                  onChange={(e) => {
                    const raw = e.target.value.replace(/[^\d,]/g, '');
                    if (!raw) return;
                    const n = Number(raw.replace(',', '.'));
                    if (!Number.isNaN(n)) setDoc({ ...doc, receita: Math.round(n * 100) / 100 });
                  }}
                  onBlur={() => doc && salvarDoc({ ...doc, lucro: (doc.receita as number) - (doc.despesas as number) })}
                />
              </div>
              <div className="indicador">
                <small>{t(lang, 'despesas')}</small>
                <input
                  value={BRL(despesas)}
                  onChange={(e) => {
                    const raw = e.target.value.replace(/[^\d,]/g, '');
                    if (!raw) return;
                    const n = Number(raw.replace(',', '.'));
                    if (!Number.isNaN(n)) setDoc({ ...doc, despesas: Math.round(n * 100) / 100 });
                  }}
                  onBlur={() => doc && salvarDoc({ ...doc, lucro: (doc.receita as number) - (doc.despesas as number) })}
                />
              </div>
              <div className="indicador">
                <small>{t(lang, 'lucro')}</small>
                <input
                  value={BRL(receita - despesas)}
                  readOnly
                  aria-label={`${t(lang, 'lucro')} — ${BRL(receita - despesas)}`}
                />
              </div>
            </div>
            <p className="muted">
              {BRL(receita)} − {BRL(despesas)} = <strong>{BRL(lucro)}</strong>
            </p>
            <p className="muted" style={{ marginTop: '.9rem' }}>
              Os indicadores são editáveis e ficam salvos no banco.
            </p>
            <div className="indicadores" style={{ marginTop: '.6rem' }}>
              {(['Diária média', 'RevPAR', 'Funcionários', 'Lucro'] as const).map((chave) => (
                <div className="indicador" key={chave}>
                  <small>{chave}</small>
                  <input
                    value={indicadores[chave] ?? ''}
                    onChange={(e) => setDoc({ ...doc, indicadores: { ...indicadores, [chave]: e.target.value } })}
                    onBlur={(e) => setIndicador(chave, e.target.value)}
                    aria-label={chave}
                  />
                </div>
              ))}
            </div>
            {financeiroMensal.length > 0 && (
              <div className="card" style={{ marginTop: '1rem' }}>
                <h3>Receita e lucro por mês</h3>
                <div className="barra-grafico">
                  {financeiroMensal.map((f) => {
                    const max = Math.max(...financeiroMensal.map((x) => x.receita));
                    return (
                      <div className="col" key={f.mes}>
                        <span style={{ fontSize: '.8rem', fontWeight: 700 }}>{BRL(f.receita)}</span>
                        <div className="barra" style={{ height: `${Math.max(8, (f.receita / max) * 110)}px` }} />
                        <div className="barra lucro" style={{ height: `${Math.max(6, (f.lucro / max) * 110)}px` }} />
                        <small>{f.mes}</small>
                      </div>
                    );
                  })}
                </div>
                <p className="muted" style={{ marginTop: '.5rem' }}>
                  <span style={{ color: 'var(--dz-green)' }}>■</span> Receita ·{' '}
                  <span style={{ color: 'var(--dz-green-lt)' }}>■</span> Lucro
                </p>
              </div>
            )}
          </div>
        )}

        {aba === 'relatorios' && lideranca && (
          <div>
            <p className="muted">
              Ocupação-alvo 80% · RevPAR R$ 400 · Diária média R$ 500 · 50 funcionários.
            </p>
            <div className="card" style={{ marginTop: '1rem' }}>
              <h3>Resumo do mês</h3>
              <p>
                Receita {BRL(receita)} · Despesas {BRL(despesas)} · Lucro {BRL(lucro)}.
              </p>
              <p className="muted">
                Relatório gerado a partir do painel administrativo salvo no banco.
              </p>
            </div>
          </div>
        )}
      </main>
    </div>
  );
}

function iniciais(nome: string) {
  return nome
    .split(' ')
    .filter(Boolean)
    .map((p) => p[0])
    .slice(0, 2)
    .join('')
    .toUpperCase();
}

// Iniciais da equipe: "Equipe de recepção" vira "RE" (e não "ED" duas vezes).
function iniciaisEquipe(nome: string, cargo: string) {
  const resto = nome.replace(/^equipe de /i, '').trim();
  if (resto && resto.toLowerCase() !== nome.toLowerCase()) return iniciais(resto);
  return iniciais(cargo || nome);
}

// Classe do selo de status (texto real, só a cor muda): verde = ativo/concluído,
// amarelo = em andamento, vermelho = pendente.
function pillStatus(status: string) {
  const s = status.toLowerCase();
  if (/pendente/.test(s)) return 'vermelho';
  if (/andamento|serviço|servico|trabalhando/.test(s)) return 'amarelo';
  return 'verde';
}

// "2026-11-30" -> "30/11"; "15/11/2026" -> "15/11".
function dataCurta(data: string) {
  const iso = data.match(/^(\d{4})-(\d{2})-(\d{2})/);
  if (iso) return `${iso[3]}/${iso[2]}`;
  const partes = data.split('/');
  return partes.length >= 2 ? `${partes[0]}/${partes[1]}` : data;
}

function IconeAdmin({ id }: { id: string }) {
  const p = {
    fill: 'none',
    stroke: 'currentColor',
    strokeWidth: 1.8,
    strokeLinecap: 'round' as const,
    strokeLinejoin: 'round' as const,
  };
  const svg = (children: React.ReactNode) => (
    <svg width="18" height="18" viewBox="0 0 24 24" {...p} aria-hidden="true">
      {children}
    </svg>
  );
  switch (id) {
    case 'visao':
      return svg(
        <>
          <rect x="3" y="3" width="7" height="7" rx="1.5" />
          <rect x="14" y="3" width="7" height="7" rx="1.5" />
          <rect x="3" y="14" width="7" height="7" rx="1.5" />
          <rect x="14" y="14" width="7" height="7" rx="1.5" />
        </>,
      );
    case 'reservas':
      return svg(
        <>
          <rect x="3" y="4" width="18" height="17" rx="2" />
          <path d="M16 2v4M8 2v4M3 9.5h18" />
        </>,
      );
    case 'alertas':
      return svg(
        <>
          <path d="M18 8a6 6 0 0 0-12 0c0 7-3 9-3 9h18s-3-2-3-9" />
          <path d="M13.7 21a2 2 0 0 1-3.4 0" />
        </>,
      );
    case 'equipe':
      return svg(
        <>
          <circle cx="9" cy="8" r="3.4" />
          <path d="M2.8 20c.8-3.2 3.3-5 6.2-5s5.4 1.8 6.2 5" />
          <circle cx="17" cy="9" r="2.5" />
          <path d="M16.2 15.3c2.5.4 4.4 1.9 5 4.2" />
        </>,
      );
    case 'financeiro':
      return svg(
        <>
          <path d="M4 20V11M10 20V5M16 20v-6" />
          <path d="M2.5 20h19" />
        </>,
      );
    case 'relatorios':
      return svg(
        <>
          <path d="M6 2.5h8l5 5V21.5H6z" />
          <path d="M14 2.5v5.5h5M9 13h6M9 17h6" />
        </>,
      );
    case 'voltar':
      return svg(<path d="M15 5l-7 7 7 7" />);
    default:
      return null;
  }
}

function DonutOcupacao({ valor }: { valor: number }) {
  const r = 54;
  const c = 2 * Math.PI * r;
  const livre = 100 - valor;
  return (
    <div className="dz-card">
      <h3>Ocupação agora</h3>
      <div className="dz-donut">
        <svg width="150" height="150" viewBox="0 0 150 150" role="img" aria-label={`Ocupação ${valor}%`}>
          <defs>
            <pattern id="dz-hatch" width="7" height="7" patternTransform="rotate(45)" patternUnits="userSpaceOnUse">
              <line x1="0" y1="0" x2="0" y2="7" stroke="#c9d4c9" strokeWidth="2.5" />
            </pattern>
          </defs>
          <circle cx="75" cy="75" r={r} fill="none" stroke="url(#dz-hatch)" strokeWidth="20" />
          <circle
            cx="75"
            cy="75"
            r={r}
            fill="none"
            stroke="var(--dz-green)"
            strokeWidth="20"
            strokeLinecap="round"
            strokeDasharray={`${(valor / 100) * c} ${c}`}
            transform="rotate(-90 75 75)"
          />
        </svg>
        <span className="dz-donut-centro">
          <b>{valor}%</b>
          <small>Ocupação</small>
        </span>
      </div>
      <p className="dz-legenda">
        <span>
          <i style={{ background: 'var(--dz-green)' }} />
          Ocupados {valor}%
        </span>
        <span>
          <i className="risca" />
          Livres {livre}%
        </span>
      </p>
    </div>
  );
}

function ContagemCheckin({ aoIr }: { aoIr: () => void }) {
  const [agora, setAgora] = useState(() => Date.now());
  useEffect(() => {
    const id = setInterval(() => setAgora(Date.now()), 1000);
    return () => clearInterval(id);
  }, []);
  const alvo = new Date(agora);
  alvo.setHours(11, 0, 0, 0);
  let hoje = true;
  if (alvo.getTime() <= agora) {
    alvo.setDate(alvo.getDate() + 1);
    hoje = false;
  }
  const diff = Math.max(0, alvo.getTime() - agora);
  const hh = String(Math.floor(diff / 3600000)).padStart(2, '0');
  const mm = String(Math.floor((diff % 3600000) / 60000)).padStart(2, '0');
  const ss = String(Math.floor((diff % 60000) / 1000)).padStart(2, '0');
  return (
    <div className="dz-card dz-tracker">
      <h3>Próximo check-in digital</h3>
      <p className="dz-tracker-tempo">
        {hh}:{mm}:{ss}
      </p>
      <p>Chave digital liberada às 11h · {hoje ? 'hoje' : 'amanhã'}</p>
      <div className="linha">
        <button className="btn btn-branco btn-sm" onClick={aoIr}>
          Chegadas hoje
        </button>
        <button className="btn btn-branco btn-sm" onClick={aoIr}>
          Saídas hoje
        </button>
      </div>
    </div>
  );
}

function ListaUsuarios({ lang }: { lang: Lang }) {
  const [usuarios, setUsuarios] = useState<UsuarioAdmin[]>([]);
  const [filtro, setFiltro] = useState<string>('todos');
  const [erro, setErro] = useState('');
  useEffect(() => {
    listarUsuarios().then(setUsuarios).catch(() => setErro('Não consegui carregar os usuários.'));
  }, []);
  const hospedes = usuarios.filter((u) => u.tipo === 'Hóspede');
  const equipe = usuarios.filter((u) => u.tipo === 'Equipe');
  const cargos = [...new Set(equipe.map((u) => u.cargo))];
  const filtros: { id: string; label: string; n: number }[] = [
    { id: 'todos', label: t(lang, 'todos'), n: usuarios.length },
    { id: 'hospedes', label: t(lang, 'hospedes'), n: hospedes.length },
    { id: 'equipe', label: t(lang, 'equipe'), n: equipe.length },
    ...cargos.map((c) => ({ id: `cargo:${c}`, label: c, n: equipe.filter((u) => u.cargo === c).length })),
  ];
  const visiveis =
    filtro === 'todos' ? usuarios
    : filtro === 'hospedes' ? hospedes
    : filtro === 'equipe' ? equipe
    : usuarios.filter((u) => u.cargo === filtro.slice(6));
  return (
    <div style={{ marginTop: '1.8rem' }}>
      <h3>{t(lang, 'usuarios')}</h3>
      <p className="muted">
        {usuarios.length} contas · {hospedes.length} hóspedes · {equipe.length} da equipe
      </p>
      {erro && <p className="msg erro">{erro}</p>}
      <div className="filtros" style={{ marginTop: '.6rem' }}>
        {filtros.map((f) => (
          <button key={f.id} className={`chip${filtro === f.id ? ' ativo' : ''}`} onClick={() => setFiltro(f.id)}>
            {f.label} ({f.n})
          </button>
        ))}
      </div>
      <table className="tabela">
        <thead>
          <tr>
            <th>{t(lang, 'nome')}</th><th>{t(lang, 'usuario')}</th><th>{t(lang, 'tipo')}</th>
            <th>{t(lang, 'cargo')}</th><th>{t(lang, 'detalhes')}</th>
          </tr>
        </thead>
        <tbody>
          {visiveis.map((u) => (
            <tr key={u.usuario}>
              <td>{u.nome}</td>
              <td>{u.usuario}</td>
              <td>{u.tipo}</td>
              <td>{u.cargo}</td>
              <td>{u.tipo === 'Equipe' ? u.setor : (u.plano ?? t(lang, 'semPlano'))}</td>
            </tr>
          ))}
          {visiveis.length === 0 && <tr><td colSpan={5} className="muted">Nenhum usuário neste filtro.</td></tr>}
        </tbody>
      </table>
    </div>
  );
}

function AlertasEquipe() {
  const [alertas, setAlertas] = useState<{ para: string; mensagem: string }[]>([]);
  useEffect(() => {
    painelEquipe('recepcao').then((p) => setAlertas(p.alertas)).catch(() => undefined);
  }, []);
  if (alertas.length === 0) return null;
  return (
    <div style={{ marginTop: '1rem' }}>
      {alertas.map((a, i) => (
        <div className="alerta" key={i}>
          <strong>{a.para}:</strong> {a.mensagem}
        </div>
      ))}
    </div>
  );
}

function ReservasMovimento({ lang, sessao, notify }: { lang: Lang; sessao: Sessao; notify: (m: string) => void }) {
  const [perfil, setPerfil] = useState('recepcao');
  const [linhas, setLinhas] = useState<PainelEquipeLinha[]>([]);
  const [chegadas, setChegadas] = useState<Movimento[]>([]);
  const [saidas, setSaidas] = useState<Movimento[]>([]);
  const [erro, setErro] = useState('');

  useEffect(() => {
    painelEquipe(perfil).then((p) => setLinhas(p.reservas)).catch(() => setErro('Não consegui carregar as reservas.'));
  }, [perfil]);
  useEffect(() => {
    chegadasHoje().then(setChegadas).catch(() => undefined);
    saidasHoje().then(setSaidas).catch(() => undefined);
  }, []);

  const badge = (r: PainelEquipeLinha) =>
    r.pago ? 'pago' : r.status === 'AGUARDANDO_PIX' || r.status === 'TRAVADA' ? 'aguardando' : 'devendo';
  const label = (r: PainelEquipeLinha) =>
    r.pago ? 'Pago' : r.status === 'AGUARDANDO_PIX' || r.status === 'TRAVADA' ? 'Aguardando' : 'Devendo / bloqueado';

  return (
    <div>
      <div className="tabs">
        {(['recepcao', 'camareira', 'mensageiro'] as const).map((p) => (
          <button key={p} className={`tab${perfil === p ? ' ativo' : ''}`} onClick={() => setPerfil(p)}>
            {p === 'recepcao' ? 'Recepção' : p === 'camareira' ? 'Camareira' : 'Mensageiro'}
          </button>
        ))}
      </div>
      {erro && <p className="msg erro">{erro}</p>}
      <table className="tabela">
        <thead>
          <tr><th>Hóspede</th><th>Quarto</th><th>Período</th><th>Status</th>{perfil !== 'camareira' && <th>Total</th>}</tr>
        </thead>
        <tbody>
          {linhas.map((r) => (
            <tr key={r.reservaId}>
              <td>{r.hospede}</td>
              <td>{r.quarto}</td>
              <td>{r.checkin} → {r.checkout}</td>
              <td><span className={`badge ${badge(r)}`}>{label(r)}</span></td>
              {perfil !== 'camareira' && <td>{r.total != null ? BRL(r.total) : '—'}</td>}
            </tr>
          ))}
          {linhas.length === 0 && <tr><td colSpan={5} className="muted">Nenhuma reserva.</td></tr>}
        </tbody>
      </table>
      <p className="muted" style={{ marginTop: '.5rem' }}>
        Verde = pago · Vermelho = devendo / bloqueado · Amarelo = aguardando pagamento.
        {perfil === 'camareira' ? ' Camareira não vê valores financeiros — só os alertas de limpeza.' : ''}
      </p>

      <div className="mov-lado">
        <div>
          <h3 style={{ marginTop: '1.6rem' }}>{t(lang, 'chegadasHoje')}</h3>
          {chegadas.length === 0 ? <p className="muted">Nenhuma chegada hoje.</p> : (
            <table className="tabela">
              <tbody>
                {chegadas.map((c) => (
                  <tr key={c.reservaId}>
                    <td><strong>{c.hospede}</strong></td>
                    <td>Quarto {c.quarto}</td>
                    <td>{c.horaChegada ? `Chegada prevista ${c.horaChegada}` : ''}</td>
                    <td>{c.checkinFeito ? <span className="badge pago">Check-in feito</span> : <span className="badge aguardando">Check-in pendente</span>}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </div>
        <div>
          <h3 style={{ marginTop: '1.6rem' }}>{t(lang, 'saidasHoje')}</h3>
          {saidas.length === 0 ? <p className="muted">Nenhuma saída hoje.</p> : (
            <table className="tabela">
              <tbody>
                {saidas.map((c) => (
                  <tr key={c.reservaId}>
                    <td><strong>{c.hospede}</strong></td>
                    <td>Quarto {c.quarto}</td>
                    <td>{c.checkoutFeito ? <span className="badge pago">Check-out feito</span> : <span className="badge aguardando">Check-out pendente</span>}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </div>
      </div>

      {sessao.podeGerenciarQuartos && <GestaoQuartos lang={lang} notify={notify} />}
    </div>
  );
}

function GestaoQuartos({ lang, notify }: { lang: Lang; notify: (m: string) => void }) {
  const [quartos, setQuartos] = useState<Quarto[]>([]);
  const [erro, setErro] = useState('');
  const [editando, setEditando] = useState<Quarto | null>(null);
  const [novo, setNovo] = useState<Partial<Quarto>>({ numero: 0, tipo: 'Quarto Deluxe', nome: 'Quarto Deluxe', descricao: '', vista: 'Jardim', capacidade: 2, metragemM2: 32, diaria: 500, foto: '' });
  const carregar = () => listarQuartos().then(setQuartos).catch(() => undefined);
  useEffect(() => { carregar(); }, []); // eslint-disable-line react-hooks/exhaustive-deps

  async function salvarNovo(e: React.FormEvent) {
    e.preventDefault();
    setErro('');
    try {
      await criarQuarto(novo);
      notify(`Quarto ${novo.numero} adicionado.`);
      carregar();
    } catch (err) {
      setErro(err instanceof Error ? err.message : 'Não consegui adicionar o quarto.');
    }
  }
  async function salvarEdicao(e: React.FormEvent) {
    e.preventDefault();
    if (!editando) return;
    setErro('');
    try {
      await atualizarQuarto(editando.numero, editando);
      notify(`Quarto ${editando.numero} atualizado.`);
      setEditando(null);
      carregar();
    } catch (err) {
      setErro(err instanceof Error ? err.message : 'Não consegui salvar o quarto.');
    }
  }

  return (
    <div style={{ marginTop: '1.8rem' }}>
      <h3>{t(lang, 'quartosDoHotel')}</h3>
      <div className="quartos-lado">
        <div>
          <table className="tabela">
            <thead><tr><th>Nº</th><th>Tipo</th><th>Vista</th><th>Diária</th><th></th></tr></thead>
            <tbody>
              {quartos.map((q) => (
                <tr key={q.numero}>
                  <td>{q.numero}</td><td>{q.tipo}</td><td>{q.vista}</td><td>{BRL(q.diaria)}</td>
                  <td style={{ whiteSpace: 'nowrap' }}>
                    <button className="btn btn-outline btn-sm" onClick={() => setEditando(q)}>{t(lang, 'editar')}</button>{' '}
                    <button
                      className="btn btn-outline btn-sm"
                      onClick={async () => {
                        if (!window.confirm(`Remover o quarto ${q.numero}?`)) return;
                        try { await removerQuarto(q.numero); notify(`Quarto ${q.numero} removido.`); carregar(); }
                        catch (err) { setErro(err instanceof Error ? err.message : 'Não consegui remover.'); }
                      }}
                    >
                      {t(lang, 'remover')}
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>

        <form onSubmit={salvarNovo} className="card" style={{ marginTop: 0 }}>
          <h3>{t(lang, 'adicionarQuarto')}</h3>
          <div className="campo-row">
            <div className="campo"><label>Número</label><input type="number" value={novo.numero || ''} onChange={(e) => setNovo({ ...novo, numero: +e.target.value })} required /></div>
            <div className="campo"><label>Tipo</label><input value={novo.tipo} onChange={(e) => setNovo({ ...novo, tipo: e.target.value })} /></div>
          </div>
          <div className="campo-row">
            <div className="campo"><label>Nome</label><input value={novo.nome} onChange={(e) => setNovo({ ...novo, nome: e.target.value })} /></div>
            <div className="campo"><label>Vista</label><input value={novo.vista} onChange={(e) => setNovo({ ...novo, vista: e.target.value })} /></div>
          </div>
          <div className="campo-row">
            <div className="campo"><label>Capacidade</label><input type="number" value={novo.capacidade} onChange={(e) => setNovo({ ...novo, capacidade: +e.target.value })} /></div>
            <div className="campo"><label>Metragem (m²)</label><input type="number" value={novo.metragemM2} onChange={(e) => setNovo({ ...novo, metragemM2: +e.target.value })} /></div>
          </div>
          <div className="campo-row">
            <div className="campo"><label>Diária (R$)</label><input type="number" value={novo.diaria} onChange={(e) => setNovo({ ...novo, diaria: +e.target.value })} /></div>
            <div className="campo"><label>Foto (URL)</label><input value={novo.foto} onChange={(e) => setNovo({ ...novo, foto: e.target.value })} placeholder="https://…" /></div>
          </div>
          <button className="btn btn-gold btn-sm" type="submit">{t(lang, 'adicionarQuarto')}</button>
          {erro && <p className="msg erro">{erro}</p>}
        </form>
      </div>

      {editando && (
        <form onSubmit={salvarEdicao} className="card" style={{ marginTop: '1rem' }}>
          <h3>Editar quarto {editando.numero}</h3>
          <div className="campo-row">
            <div className="campo"><label>Tipo</label><input value={editando.tipo} onChange={(e) => setEditando({ ...editando, tipo: e.target.value })} /></div>
            <div className="campo"><label>Nome</label><input value={editando.nome} onChange={(e) => setEditando({ ...editando, nome: e.target.value })} /></div>
          </div>
          <div className="campo"><label>Descrição</label><input value={editando.descricao} onChange={(e) => setEditando({ ...editando, descricao: e.target.value })} /></div>
          <div className="campo-row">
            <div className="campo"><label>Vista</label><input value={editando.vista} onChange={(e) => setEditando({ ...editando, vista: e.target.value })} /></div>
            <div className="campo"><label>Diária (R$)</label><input type="number" value={editando.diaria} onChange={(e) => setEditando({ ...editando, diaria: +e.target.value })} /></div>
          </div>
          <div className="linha">
            <button className="btn btn-gold btn-sm" type="submit">{t(lang, 'salvar')}</button>
            <button className="btn btn-outline btn-sm" type="button" onClick={() => setEditando(null)}>{t(lang, 'cancelar')}</button>
          </div>
        </form>
      )}
    </div>
  );
}
