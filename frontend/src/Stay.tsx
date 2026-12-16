import { useEffect, useRef, useState } from 'react';
import {
  BRL, CHAVE_MASCARADA, alterarDatas, cancelarReserva, chavePodeExibir, ficarMaisDias, getClube, getConta, getExtrato, hojeMais, listarCartoes,
  listarFrigobar, luhnValido, minhasReservas, numeroSeguro, pedirNoQuarto, previsaoCancelamento, removerCartao, removerConsumo, salvarCartao,
  salvarPreferencias, trocarPlano, validadeCartaoValida,
  type CartaoSalvo, type Clube, type Conta, type Extrato, type PrevisaoCancelamento, type Reserva, type Sessao,
} from './api';
import { ComprovanteQr, PagamentoModal } from './Booking';
import { Configuracoes } from './Config';
import { Modal, Campo, jsonParaPrefsCompletas, usuarioBonito, type PrefsCompletas } from './componentesCompartilhados';
import { PreferenciasHospede } from './PreferenciasHospede';
import { FRIGOBAR_FALLBACK, PLANOS } from './conteudoHotel';
import type { Lang } from './i18n';
import { t } from './i18n';

/** Data ISO (aaaa-mm-dd) exibida sempre como dd/mm/aaaa (§57). */
function dataBR(iso?: string | null): string {
  const m = /^(\d{4})-(\d{2})-(\d{2})/.exec(iso ?? '');
  return m ? `${m[3]}/${m[2]}/${m[1]}` : (iso ?? '');
}

type Aba = 'reservas' | 'extrato' | 'clube' | 'pedir' | 'cartoes' | 'prefs' | 'plano' | 'config';

/** Iniciais do nome (avatar padrão quando não há foto de perfil). */
function iniciais(nome: string) {
  return nome.split(' ').filter(Boolean).map((p) => p[0]).slice(0, 2).join('').toUpperCase();
}

const NIVEIS = [
  { nome: 'Bronze', min: 0, mult: '×1' },
  { nome: 'Prata', min: 1000, mult: '×1,25' },
  { nome: 'Ouro', min: 5000, mult: '×1,5' },
  { nome: 'Diamante', min: 15000, mult: '×2' },
];

export function StayModal({
  lang, sessao, abaInicial, onFechar, notify, onCheckin, onCheckout, onAbrirLogin,
  onIdioma, onSessaoAtualizada, onContaExcluida,
}: {
  lang: Lang;
  sessao: Sessao;
  /** Aba aberta quando a assistente abre Minha estadia (ex.: extrato, pedir). */
  abaInicial?: Aba;
  onFechar: () => void;
  notify: (m: string) => void;
  onCheckin: (r: Reserva) => void;
  onCheckout: (r: Reserva) => void;
  /** Abre a tela de login quando o servidor devolve 401 (sessão expirada). */
  onAbrirLogin?: () => void;
  /** Troca de idioma feita dentro de Configurações. */
  onIdioma?: (l: Lang) => void;
  /** Sessão atualizada (ex.: e-mail trocado na aba Configurações). */
  onSessaoAtualizada?: (s: Sessao) => void;
  /** Conta excluída na aba Configurações — sai e fecha tudo. */
  onContaExcluida?: () => void;
}) {
  const [aba, setAba] = useState<Aba>(abaInicial ?? 'reservas');
  const [reservas, setReservas] = useState<Reserva[]>([]);
  const [reservaSel, setReservaSel] = useState<string>('');
  const [carregando, setCarregando] = useState(true);
  const [erro, setErro] = useState('');
  /** Foto e bio do hóspede (cabeçalho de Minha estadia). */
  const [conta, setConta] = useState<Conta | null>(null);
  useEffect(() => { getConta().then(setConta).catch(() => undefined); }, []);
  /** Reserva com diferença pendente (alteração de datas) — abre o pagamento da diferença. */
  const [pagamentoDiferenca, setPagamentoDiferenca] = useState<Reserva | null>(null);
  /** Reserva com pagamento recusado (CHECKIN_BLOQUEADO) — abre o pagamento para tentar de novo. */
  const [pagamentoReserva, setPagamentoReserva] = useState<Reserva | null>(null);

  const recarregar = () => {
    setCarregando(true);
    minhasReservas()
      .then((rs) => {
        setReservas(rs);
        if (!reservaSel && rs.length > 0) setReservaSel(rs[0].id);
        else if (rs.length > 0 && !rs.some((r) => r.id === reservaSel)) setReservaSel(rs[0].id);
      })
      .catch((e) => {
        // Sessão expirada com o painel aberto: abre o login em vez de
        // mostrar só o erro (o servidor devolve 401).
        if ((e as { status?: number }).status === 401) { onAbrirLogin?.(); return; }
        setErro(e instanceof Error ? e.message : 'Não consegui carregar as reservas.');
      })
      .finally(() => setCarregando(false));
  };
  useEffect(recarregar, []); // eslint-disable-line react-hooks/exhaustive-deps

  const reserva = reservas.find((r) => r.id === reservaSel) ?? reservas[0];

  const abas: { id: Aba; label: string }[] = [
    { id: 'reservas', label: t(lang, 'reservas') },
    { id: 'extrato', label: t(lang, 'extrato') },
    { id: 'clube', label: t(lang, 'clube') },
    { id: 'pedir', label: t(lang, 'pedirQuarto') },
    { id: 'cartoes', label: t(lang, 'meusCartoes') },
    { id: 'prefs', label: t(lang, 'preferencias') },
    { id: 'plano', label: t(lang, 'plano') },
    { id: 'config', label: t(lang, 'configuracoes') },
  ];

  return (
    <Modal onFechar={onFechar} titulo={t(lang, 'minhaEstadia')} grande>
      {conta && (
        <div className="stay-perfil">
          {conta.foto ? (
            <img className="foto-perfil-mini" src={conta.foto} alt="" />
          ) : (
            <span className="foto-perfil-mini foto-perfil-iniciais" aria-hidden="true">{iniciais(conta.nome)}</span>
          )}
          <div>
            <strong>{conta.nome}</strong>
            {conta.bio && <p className="muted">{conta.bio}</p>}
          </div>
        </div>
      )}
      <div className="tabs">
        {abas.map((a) => (
          <button key={a.id} className={`tab${aba === a.id ? ' ativo' : ''}`} onClick={() => setAba(a.id)}>
            {a.label}
          </button>
        ))}
      </div>
      {carregando && <p className="muted" role="status">{t(lang, 'carregando')}</p>}
      {erro && !carregando && (
        <p className="msg erro" role="alert">
          {erro}{' '}
          <button type="button" className="link-btn" onClick={recarregar}>{t(lang, 'tentarDeNovo')}</button>
        </p>
      )}

      {aba === 'reservas' && (
        <ReservasTab
          lang={lang} reservas={reservas} onCheckin={onCheckin} onCheckout={onCheckout}
          onRecarregar={recarregar} notify={notify}
          onPagarDiferenca={(r) => setPagamentoDiferenca(r)}
          onPagarReserva={(r) => setPagamentoReserva(r)}
        />
      )}
      {aba === 'extrato' && reserva && (
        <ExtratoTab lang={lang} reserva={reserva} reservas={reservas} onTrocar={setReservaSel} notify={notify} onRecarregar={recarregar} />
      )}
      {aba === 'clube' && <ClubeTab lang={lang} />}
      {aba === 'pedir' && reserva && (
        <PedirTab lang={lang} reserva={reserva} reservas={reservas} onTrocar={setReservaSel} notify={notify} onRecarregar={recarregar} />
      )}
      {aba === 'cartoes' && <CartoesTab lang={lang} sessao={sessao} notify={notify} />}
      {aba === 'prefs' && <PrefsTab lang={lang} notify={notify} />}
      {aba === 'plano' && <PlanoTab lang={lang} sessao={sessao} notify={notify} onSessaoAtualizada={onSessaoAtualizada} />}
      {aba === 'config' && (
        <Configuracoes
          lang={lang} sessao={sessao}
          onIdioma={onIdioma ?? (() => undefined)}
          onSessaoAtualizada={onSessaoAtualizada ?? (() => undefined)}
          onContaExcluida={onContaExcluida ?? (() => undefined)}
          notify={notify}
        />
      )}
      {/* Clube, Cartões, Preferências e Plano não dependem de reserva:
          nada de "sem reserva" nessas abas. */}
      {(aba === 'extrato' || aba === 'pedir') && !reserva && !carregando && !erro && (
        <p className="muted">{t(lang, 'semReserva')}</p>
      )}
      {pagamentoReserva && (
        <PagamentoModal
          lang={lang} sessao={sessao} reserva={pagamentoReserva}
          onFechar={() => setPagamentoReserva(null)}
          notify={notify}
          onPago={() => { setPagamentoReserva(null); notify('Pagamento aprovado! A chave é liberada às 14h, após o check-in.'); recarregar(); }}
          onCancelar={() => setPagamentoReserva(null)}
          onAbrirLogin={onAbrirLogin}
        />
      )}
      {pagamentoDiferenca && (
        <PagamentoModal
          lang={lang} sessao={sessao} reserva={pagamentoDiferenca} modoDiferenca
          onFechar={() => setPagamentoDiferenca(null)}
          notify={notify}
          onPago={() => { setPagamentoDiferenca(null); notify('Diferença paga.'); recarregar(); }}
          onCancelar={() => setPagamentoDiferenca(null)}
          onAbrirLogin={onAbrirLogin}
        />
      )}
    </Modal>
  );
}

// ---------------- Reservas ----------------
function ReservasTab({
  lang, reservas, onCheckin, onCheckout, onRecarregar, notify, onPagarDiferenca, onPagarReserva,
}: {
  lang: Lang;
  reservas: Reserva[];
  onCheckin: (r: Reserva) => void;
  onCheckout: (r: Reserva) => void;
  onRecarregar: () => void;
  notify: (m: string) => void;
  onPagarDiferenca: (r: Reserva) => void;
  onPagarReserva: (r: Reserva) => void;
}) {
  const [msg, setMsg] = useState('');
  const [alterandoId, setAlterandoId] = useState<string | null>(null);
  const [novaCi, setNovaCi] = useState('');
  const [novaCo, setNovaCo] = useState('');
  const [comprovanteId, setComprovanteId] = useState<string | null>(null);
  /** Cancelamento em dois passos: mostra a multa e o líquido antes de confirmar. */
  const [cancelandoId, setCancelandoId] = useState<string | null>(null);
  const [previa, setPrevia] = useState<PrevisaoCancelamento | null>(null);
  /** Ação de dinheiro em andamento (estender/cancelar/datas): trava duplo clique. */
  const [ocupado, setOcupado] = useState<string | null>(null);
  if (reservas.length === 0) return <p className="muted">{t(lang, 'semReserva')}</p>;
  const statusBadge = (s: string) =>
    s === 'PAGA' ? 'pago' : s === 'CHECKIN_BLOQUEADO' ? 'devendo' : s === 'CANCELADA' ? 'devendo' : s === 'NO_SHOW' ? 'devendo' : 'aguardando';
  const statusLabel: Record<string, string> = {
    TRAVADA: 'Travada (aguardando pagamento)', AGUARDANDO_PIX: 'Aguardando PIX',
    PAGA: 'Paga', CHECKIN_BLOQUEADO: 'Check-in bloqueado', CANCELADA: 'Cancelada', CONCLUIDA: 'Concluída',
    NO_SHOW: 'No-Show',
  };
  async function maisDias(r: Reserva) {
    if (ocupado) return;
    if (!window.confirm(`Ficar mais 2 dias no quarto ${r.quartoNumero}? O valor das diárias extras entra no extrato da reserva.`)) return;
    setOcupado(`mais-${r.id}`);
    setMsg('');
    try {
      const res = await ficarMaisDias(r.id, 2);
      if (res.conflito) {
        const aceitar = res.quartoSugerido
          ? window.confirm(`${res.mensagem} Aceitar a troca para o ${res.quartoSugerido}?`)
          : false;
        if (aceitar && res.quartoSugerido) {
          const r2 = await ficarMaisDias(r.id, 2, res.quartoSugerido);
          setMsg(r2.mensagem + ' O mensageiro foi avisado.');
        } else {
          setMsg(res.mensagem);
        }
      } else {
        setMsg(res.mensagem);
      }
      onRecarregar();
    } catch (e) {
      setMsg(e instanceof Error ? e.message : 'Não consegui estender a estadia.');
    } finally { setOcupado(null); }
  }
  async function mudarDatas(r: Reserva, aceitarTrocaPara?: number | null) {
    if (ocupado) return;
    if (!novaCi || novaCi < hojeMais(0)) { setMsg('O novo check-in não pode ser no passado.'); return; }
    if (!novaCo || novaCo <= novaCi) { setMsg('O check-out precisa ser depois do check-in.'); return; }
    if (!aceitarTrocaPara && !window.confirm(`Mudar a reserva do quarto ${r.quartoNumero} para ${dataBR(novaCi)} → ${dataBR(novaCo)}? Se o valor mudar, a diferença aparece no extrato.`)) return;
    setOcupado(`datas-${r.id}`);
    setMsg('');
    try {
      const res = await alterarDatas(r.id, novaCi, novaCo, aceitarTrocaPara ?? null);
      if (res.conflito) {
        const aceitar = res.quartoSugerido
          ? window.confirm(`${res.mensagem} ${t(lang, 'aceitarTrocaQuarto').replace('{n}', String(res.quartoSugerido))}`)
          : false;
        if (aceitar && res.quartoSugerido) {
          const r2 = await alterarDatas(r.id, novaCi, novaCo, res.quartoSugerido);
          setMsg(r2.mensagem);
          setAlterandoId(null);
          onRecarregar();
        } else {
          setMsg(res.mensagem);
        }
        return;
      }
      setMsg(res.mensagem);
      setAlterandoId(null);
      onRecarregar();
    } catch (e) {
      setMsg(e instanceof Error ? e.message : 'Não consegui alterar as datas.');
    } finally { setOcupado(null); }
  }
  /** Passo 1 do cancelamento: busca a prévia (multa + líquido) e mostra antes de confirmar. */
  async function pedirCancelar(r: Reserva) {
    if (ocupado) return;
    setOcupado(`previa-${r.id}`);
    setMsg('');
    try {
      const p = await previsaoCancelamento(r.id);
      setPrevia(p);
      setCancelandoId(r.id);
    } catch (e) {
      setMsg(e instanceof Error ? e.message : 'Não consegui calcular a multa do cancelamento.');
    } finally { setOcupado(null); }
  }
  /** Passo 2: confirma o cancelamento com a multa já mostrada na tela. */
  async function confirmarCancelar(r: Reserva) {
    if (ocupado) return;
    setOcupado(`cancelar-${r.id}`);
    try {
      const c = await cancelarReserva(r.id);
      notify(c.multaCancelamento > 0
        ? `Reserva cancelada — multa de ${BRL(c.multaCancelamento)}, reembolso de ${BRL(c.reembolsoRegistrado)}.`
        : 'Reserva cancelada — o quarto ficou livre na hora.');
      setCancelandoId(null);
      setPrevia(null);
      onRecarregar();
    } catch (e) {
      setMsg(e instanceof Error ? e.message : 'Não consegui cancelar a reserva.');
    } finally { setOcupado(null); }
  }
  return (
    <div>
      {reservas.map((r) => (
        <div className="card" key={r.id} style={{ marginBottom: '.9rem' }}>
          <div style={{ display: 'flex', justifyContent: 'space-between', gap: '.8rem', flexWrap: 'wrap' }}>
            <div>
              <h3 style={{ fontSize: '1.3rem' }}>Quarto {r.quartoNumero} · {r.hospedeNome}</h3>
              <p className="muted">
                {dataBR(r.checkin)} → {dataBR(r.checkout)} · {r.diarias} noite(s) · Código {r.id}
              </p>
              <p>
                <span className={`badge ${statusBadge(r.status)}`}>{statusLabel[r.status] ?? r.status}</span>{' '}
                {r.chaveDigital ? <span className="badge info">Chave {chavePodeExibir(r) ? r.chaveDigital : CHAVE_MASCARADA}</span> : null}{' '}
                {r.checkinFeito ? <span className="badge pago">Check-in feito</span> : null}
              </p>
              {(r.adicionais ?? []).length > 0 && (
                <p style={{ marginTop: '.4rem' }}>
                  {r.adicionais.map((a) => (
                    <span key={a.codigo} style={{ display: 'block' }}>
                      {a.descricao} — <strong>{BRL(a.valor)}</strong>
                    </span>
                  ))}
                </p>
              )}
              <p style={{ marginTop: '.4rem' }}>
                Total: <strong>{BRL(r.totalGeral)}</strong>
                {/* Cancelada (sem multa ou com): não há saldo a pagar — a
                    multa/reembolso aparece na linha própria abaixo (§57). */}
                {r.status !== 'CANCELADA' && r.status !== 'NO_SHOW' && (
                  <> · Saldo: <strong>{BRL(r.saldoRestante)}</strong></>
                )}
                {r.motivoBloqueio ? <span className="msg erro"> · {r.motivoBloqueio}</span> : null}
              </p>
              {r.saldoRestante > 0 && r.status === 'PAGA' && !r.checkinFeito && (
                <p className="msg" style={{ marginTop: '.3rem' }}>
                  {t(lang, 'saldoPendenteDetalhe').replace('{valor}', BRL(r.saldoRestante))}
                </p>
              )}
              {r.diferencaPendente > 0 && r.status !== 'CANCELADA' && (
                <p style={{ marginTop: '.3rem' }}>
                  {t(lang, 'diferencaPagar')}: <strong>{BRL(r.diferencaPendente)}</strong>
                </p>
              )}
              {r.creditoAlteracao > 0 && (
                <p style={{ marginTop: '.3rem' }}>
                  {t(lang, 'creditoAlteracao')}: <strong>− {BRL(r.creditoAlteracao)}</strong>
                </p>
              )}
            </div>
            <div style={{ display: 'flex', flexDirection: 'column', gap: '.45rem', minWidth: 190 }}>
              {r.status === 'CHECKIN_BLOQUEADO' && (
                <button className="btn btn-gold btn-sm" onClick={() => onPagarReserva(r)}>
                  {t(lang, 'pagarNovamente')}
                </button>
              )}
              {(r.status === 'TRAVADA' || r.status === 'AGUARDANDO_PIX') && (
                <button className="btn btn-gold btn-sm" onClick={() => onPagarReserva(r)}>
                  Continuar pagamento
                </button>
              )}
              {(r.status === 'PAGA' || r.status === 'CONCLUIDA') && r.chaveDigital && (
                <button
                  className="btn btn-outline btn-sm"
                  onClick={() => setComprovanteId(comprovanteId === r.id ? null : r.id)}
                >
                  {t(lang, 'comprovante')}
                </button>
              )}
              {r.status === 'PAGA' && !r.checkinFeito && (
                <button className="btn btn-gold btn-sm" onClick={() => onCheckin(r)}>
                  {t(lang, 'checkinOnline')}
                </button>
              )}
              {r.status === 'PAGA' && r.checkinFeito && !r.checkoutFeito && (
                <button className="btn btn-gold btn-sm" onClick={() => onCheckout(r)}>
                  {t(lang, 'checkoutDigital')}
                </button>
              )}
              {r.status === 'PAGA' && (
                <button className="btn btn-outline btn-sm" disabled={!!ocupado} onClick={() => maisDias(r)}>
                  {t(lang, 'ficarMaisDias')} (+2)
                </button>
              )}
              {r.status === 'PAGA' && !r.checkinFeito && (
                <button
                  className="btn btn-outline btn-sm"
                  onClick={() => {
                    setAlterandoId(alterandoId === r.id ? null : r.id);
                    setNovaCi(r.checkin);
                    setNovaCo(r.checkout);
                    setMsg('');
                  }}
                >
                  {t(lang, 'alterarDatas')}
                </button>
              )}
              {r.status === 'PAGA' && (r.diferencaPendente ?? 0) > 0 && (
                <button className="btn btn-gold btn-sm" onClick={() => onPagarDiferenca(r)}>
                  {t(lang, 'pagarDiferenca')} ({BRL(r.diferencaPendente)})
                </button>
              )}
              {(r.status === 'TRAVADA' || r.status === 'AGUARDANDO_PIX') && (
                <button className="btn btn-outline btn-sm" disabled={!!ocupado} onClick={() => void pedirCancelar(r)}>
                  {t(lang, 'cancelar')} reserva
                </button>
              )}
              {r.status === 'PAGA' && !r.checkinFeito && (
                <button className="btn btn-outline btn-sm" disabled={!!ocupado} onClick={() => void pedirCancelar(r)}>
                  {t(lang, 'cancelar')} reserva
                </button>
              )}
              {r.status === 'PAGA' && r.checkinFeito && !r.checkoutFeito && (
                <p className="muted" style={{ fontSize: '.85rem' }}>{t(lang, 'cancelarAposCheckin')}</p>
              )}
            </div>
          </div>
          {cancelandoId === r.id && previa && (
            <div className="warnbox" style={{ marginTop: '.8rem' }}>
              <b>{t(lang, 'cancelarPreviaTitulo')}</b>
              <p>
                {t(lang, 'totalPago')}: <strong>{BRL(previa.totalPago)}</strong><br />
                {previa.gratuita
                  ? t(lang, 'cancelamentoGratuito')
                  : <>{t(lang, 'multaCancelamento')}: <strong>{BRL(previa.multa)}</strong></>}
                <br />
                <small className="muted">
                  {t(lang, previa.gratuita ? 'cancelarJanelaGratuita' : 'cancelarJanelaMulta')
                    .replace('{h}', String(previa.janelaHoras ?? 48))}
                </small>
                <br />
                {t(lang, 'valorLiquido')}: <strong>{BRL(previa.valorLiquido)}</strong>
              </p>
              <button className="btn btn-gold btn-sm" disabled={!!ocupado} onClick={() => void confirmarCancelar(r)}>
                {t(lang, 'confirmar')}
              </button>{' '}
              <button className="btn btn-outline btn-sm" onClick={() => { setCancelandoId(null); setPrevia(null); }}>
                {t(lang, 'cancelar')}
              </button>
            </div>
          )}
          {(r.status === 'CANCELADA' || r.status === 'NO_SHOW') && (r.multaCancelamento != null) && (
            <p style={{ marginTop: '.4rem' }}>
              {t(lang, 'multaCancelamento')}: <strong>{BRL(r.multaCancelamento)}</strong>{' · '}
              {t(lang, 'valorLiquido')}: <strong>{BRL(r.reembolsoRegistrado)}</strong>
            </p>
          )}
          {comprovanteId === r.id && (
            <div style={{ marginTop: '.8rem', borderTop: '1px solid var(--borda, #e5e5e5)', paddingTop: '.8rem' }}>
              <ComprovanteQr lang={lang} reserva={r} />
            </div>
          )}
          {alterandoId === r.id && (
            <div style={{ marginTop: '.8rem', borderTop: '1px solid var(--borda, #e5e5e5)', paddingTop: '.8rem' }}>
              <div className="campo-row">
                <Campo label={t(lang, 'checkin')}>
                  <span className="data-br">
                    <span>{dataBR(novaCi) || 'dd/mm/aaaa'}</span>
                    <input type="date" lang="pt-BR" value={novaCi} min={hojeMais(0)} onChange={(e) => setNovaCi(e.target.value)} />
                  </span>
                </Campo>
                <Campo label={t(lang, 'checkout')}>
                  <span className="data-br">
                    <span>{dataBR(novaCo) || 'dd/mm/aaaa'}</span>
                    <input type="date" lang="pt-BR" value={novaCo} min={hojeMais(1)} onChange={(e) => setNovaCo(e.target.value)} />
                  </span>
                </Campo>
              </div>
              <button className="btn btn-gold btn-sm" disabled={!!ocupado} onClick={() => void mudarDatas(r)}>
                {t(lang, 'aplicarNovasDatas')}
              </button>{' '}
              <button className="btn btn-outline btn-sm" onClick={() => setAlterandoId(null)}>
                {t(lang, 'cancelar')}
              </button>
            </div>
          )}
        </div>
      ))}
      {msg && <p className="msg">{msg}</p>}
    </div>
  );
}

// ---------------- Extrato ----------------
function ExtratoTab({
  lang, reserva, reservas, onTrocar, notify, onRecarregar,
}: {
  lang: Lang;
  reserva: Reserva;
  reservas: Reserva[];
  onTrocar: (id: string) => void;
  notify: (m: string) => void;
  onRecarregar: () => void;
}) {
  const [extrato, setExtrato] = useState<Extrato | null>(null);
  const [erro, setErro] = useState('');
  const [ocupadoItem, setOcupadoItem] = useState<string | null>(null);
  const [tentativa, setTentativa] = useState(0);
  const pedidoRef = useRef(0);
  const carregar = () => setTentativa((v) => v + 1);
  useEffect(() => {
    // Trocar de reserva rápido: limpa o extrato anterior e ignora
    // resposta atrasada da reserva velha.
    const meuPedido = ++pedidoRef.current;
    setExtrato(null);
    setErro('');
    getExtrato(reserva.id)
      .then((ex) => { if (pedidoRef.current === meuPedido) setExtrato(ex); })
      .catch((e) => { if (pedidoRef.current === meuPedido) setErro(e instanceof Error ? e.message : 'Não consegui carregar o extrato.'); });
  }, [reserva.id, tentativa]);

  const podeAjustar = reserva.status === 'PAGA';
  async function maisUm(item: string) {
    if (ocupadoItem || !podeAjustar) return;
    setOcupadoItem(item);
    try {
      await pedirNoQuarto(reserva.id, item, 1);
      notify(`${item}: +1 unidade no extrato.`);
      carregar();
      onRecarregar();
    } catch (e) {
      setErro(e instanceof Error ? e.message : 'Não consegui lançar o consumo.');
    } finally { setOcupadoItem(null); }
  }

  async function menosUm(item: string) {
    if (ocupadoItem || !podeAjustar) return;
    setOcupadoItem(item);
    try {
      await removerConsumo(reserva.id, item);
      notify(`${item}: −1 unidade no extrato.`);
      carregar();
      onRecarregar();
    } catch (e) {
      setErro(e instanceof Error ? e.message : 'Não consegui ajustar o consumo.');
    } finally { setOcupadoItem(null); }
  }

  if (!extrato) {
    return erro ? (
      <div role="alert">
        <p className="msg erro">Não consegui carregar o extrato: {erro}</p>
        <button type="button" className="btn btn-gold" onClick={carregar}>{t(lang, 'tentarDeNovo')}</button>
      </div>
    ) : <p className="muted" role="status">{t(lang, 'carregando')}</p>;
  }
  return (
    <div>
      <Campo label={t(lang, 'reservas')}>
        <select value={reserva.id} onChange={(e) => onTrocar(e.target.value)}>
          {reservas.map((r) => (
            <option key={r.id} value={r.id}>
              Quarto {r.quartoNumero} · {dataBR(r.checkin)} → {dataBR(r.checkout)}
            </option>
          ))}
        </select>
      </Campo>
      <p>
        <strong>{extrato.hospede}</strong> · Quarto {extrato.quarto} ·{' '}
        {chavePodeExibir({ ...extrato, checkinFeito: reserva.checkinFeito, status: reserva.status }) ? `Chave digital: ${extrato.chaveDigital}` : `Chave digital: ${CHAVE_MASCARADA} — liberada às 14h, após o check-in`}
      </p>
      {(extrato.adicionais ?? []).length > 0 && (
        <div style={{ marginTop: '.6rem' }}>
          {extrato.adicionais.map((a) => (
            <div className="extrato-linha" key={a.codigo}>
              <div className="desc">
                {a.descricao}
                <small>
                  {BRL(a.precoUnitario)} / un. × {a.quantidade}
                </small>
              </div>
              <span className="total-linha">{BRL(a.valor)}</span>
            </div>
          ))}
        </div>
      )}
      <div style={{ marginTop: '.6rem' }}>
        {(extrato.consumos ?? []).length === 0 && (extrato.adicionais ?? []).length === 0 && <p className="muted">Nenhum consumo ainda.</p>}
        {(extrato.consumos ?? []).map((c, i) => (
          <div className="extrato-linha" key={i}>
            <div className="desc">
              {c.descricao}
              <small>
                {BRL(c.precoUnitario)} / un. × {c.quantidade}
                {c.setor ? ` · ${c.setor}` : ''}
                {c.responsavel ? ` · ${c.responsavel}` : ''}
              </small>
            </div>
            <span className="qty">
              <button type="button" title="Tirar 1 unidade" aria-label={`Tirar 1 unidade de ${c.descricao}`} disabled={!!ocupadoItem || !podeAjustar} onClick={() => menosUm(c.descricao)}>
                −
              </button>
              <b>{c.quantidade}</b>
              <button type="button" title="Pedir mais 1 unidade" aria-label={`Pedir mais 1 unidade de ${c.descricao}`} disabled={!!ocupadoItem || !podeAjustar} onClick={() => maisUm(c.descricao)}>
                +
              </button>
            </span>
            <span className="total-linha">{BRL(c.valor)}</span>
          </div>
        ))}
      </div>
      <table className="tabela" style={{ marginTop: '.8rem' }}>
        <tbody>
          <tr><td>{t(lang, 'diarias')}</td><td>{BRL(extrato.totalDiarias)}</td></tr>
          {(extrato.precosNoite ?? []).map((n) => (
            <tr key={n.data}>
              <td className="muted">↳ {new Date(`${n.data}T12:00:00`).toLocaleDateString('pt-BR', { weekday: 'short', day: '2-digit', month: '2-digit' })}</td>
              <td>{BRL(n.valor)}</td>
            </tr>
          ))}
          {extrato.descontoPlano > 0 && <tr><td>{t(lang, 'descontoPlano')}</td><td>− {BRL(extrato.descontoPlano)}</td></tr>}
          {extrato.descontoPontos > 0 && <tr><td>{t(lang, 'descontoPontos')}</td><td>− {BRL(extrato.descontoPontos)}</td></tr>}
          {(extrato.descontoCupom ?? 0) > 0 && <tr><td>{t(lang, 'descontoCupom')} ({extrato.cupomCodigo})</td><td>− {BRL(extrato.descontoCupom)}</td></tr>}
          {(extrato.totalAdicionais ?? 0) > 0 && <tr><td>{t(lang, 'adicionais')}</td><td>{BRL(extrato.totalAdicionais)}</td></tr>}
          <tr><td>Consumos</td><td>{BRL(extrato.totalConsumos)}</td></tr>
          <tr><td>{t(lang, 'taxaServico')}</td><td>{BRL(extrato.taxaServico)}</td></tr>
          {(extrato.creditoAlteracao ?? 0) > 0 && <tr><td>{t(lang, 'creditoAlteracao')}</td><td>− {BRL(extrato.creditoAlteracao)}</td></tr>}
          {(extrato.diferencaPendente ?? 0) > 0 && <tr><td>{t(lang, 'diferencaPagar')}</td><td>{BRL(extrato.diferencaPendente)}</td></tr>}
          <tr><td>{t(lang, 'valorPago')}</td><td>{BRL(extrato.valorPago)}</td></tr>
          <tr><td>{t(lang, 'saldoRestante')}</td><td>{BRL(reserva.status === 'CANCELADA' || reserva.status === 'NO_SHOW' ? 0 : extrato.saldoRestante)}</td></tr>
          <tr><td><strong>{t(lang, 'totalEstadia')}</strong></td><td><strong>{BRL(extrato.totalGeral)}</strong></td></tr>
        </tbody>
      </table>
      {erro && <p className="msg erro">{erro}</p>}
    </div>
  );
}

// ---------------- Clube Imperial ----------------
function ClubeTab({ lang }: { lang: Lang }) {
  const [clube, setClube] = useState<Clube | null>(null);
  const [erro, setErro] = useState('');
  const [tentativa, setTentativa] = useState(0);
  useEffect(() => {
    let vivo = true;
    setErro('');
    getClube().then((c) => { if (vivo) setClube(c); }).catch((e) => { if (vivo) setErro(e instanceof Error ? e.message : 'Não consegui carregar o clube.'); });
    return () => { vivo = false; };
  }, [tentativa]);
  if (erro && !clube) return (
    <div role="alert">
      <p className="msg erro">{erro}</p>
      <button type="button" className="btn btn-gold" onClick={() => setTentativa((v) => v + 1)}>{t(lang, 'tentarDeNovo')}</button>
    </div>
  );
  if (!clube) return <p className="muted">{t(lang, 'carregando')}</p>;
  const proximo = NIVEIS.find((n) => n.min > clube.pontosVitalicios);
  const base = NIVEIS.filter((n) => n.min <= clube.pontosVitalicios).pop() ?? NIVEIS[0];
  const progresso = proximo
    ? Math.min(100, Math.round(((clube.pontosVitalicios - base.min) / (proximo.min - base.min)) * 100))
    : 100;
  return (
    <div>
      <div className="clube-card">
        <div className="nivel-linha">
          <span>✦ CLUBE IMPERIAL</span>
          <span className="nivel">{clube.nivel}</span>
        </div>
        <h3>{clube.nome}</h3>
        <div className="pontos">
          {numeroSeguro(clube.pontos).toLocaleString('pt-BR')} {t(lang, 'pontos')}
        </div>
        <div className="barra-progresso">
          <i style={{ width: `${progresso}%` }} />
        </div>
        <small>
          {proximo
            ? `Faltam ${clube.pontosParaProximoNivel.toLocaleString('pt-BR')} ${t(lang, 'pontos')} ${t(lang, 'paraProximoNivel')} (${proximo.nome})`
            : 'Você chegou ao nível máximo — Diamante.'}
        </small>
        <p style={{ marginTop: '.4rem', fontSize: '.88rem', fontWeight: 600 }}>
          Multiplicador ×{(numeroSeguro(clube.multiplicador) || 1).toLocaleString('pt-BR', { maximumFractionDigits: 2 })}
          {clube.aniversarioEsteMes ? ' · Pontos em dobro no mês do aniversário!' : ''}
        </p>
      </div>
      <h3 style={{ marginTop: '1.4rem' }}>Níveis</h3>
      <table className="tabela" style={{ marginTop: '.5rem' }}>
        <tbody>
          {NIVEIS.map((n) => (
            <tr key={n.nome}>
              <td><strong>{n.nome}</strong></td>
              <td>a partir de {n.min.toLocaleString('pt-BR')} pontos</td>
              <td>{n.mult}</td>
              <td>{clube.nivel === n.nome ? <span className="badge pago">Seu nível</span> : ''}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <p className="muted" style={{ marginTop: '.7rem' }}>
        1 ponto por R$ 1 gasto na estadia (diárias + consumo), creditado no check-in online.
        {t(lang, 'resgatar')} — combinável com o desconto do plano.
      </p>
    </div>
  );
}

// ---------------- Pedir no quarto ----------------
function PedirTab({
  lang, reserva, reservas, onTrocar, notify, onRecarregar,
}: {
  lang: Lang;
  reserva: Reserva;
  reservas: Reserva[];
  onTrocar: (id: string) => void;
  notify: (m: string) => void;
  onRecarregar: () => void;
}) {
  const [itens, setItens] = useState<{ item: string; preco: number }[]>(FRIGOBAR_FALLBACK);
  const [qtd, setQtd] = useState<Record<string, number>>({});
  const [erro, setErro] = useState('');
  useEffect(() => {
    listarFrigobar().then((l) => l.length > 0 && setItens(l)).catch(() => undefined);
  }, []);
  const qty = (item: string) => qtd[item] ?? 1;
  const [pedindo, setPedindo] = useState<string | null>(null);
  async function pedir(item: string, preco: number) {
    if (pedindo || reserva.status !== 'PAGA') return;
    if (!window.confirm(`Pedir ${qty(item)}× ${item} por ${BRL(preco * qty(item))}? O valor entra no extrato da reserva.`)) return;
    setPedindo(item);
    setErro('');
    try {
      await pedirNoQuarto(reserva.id, item, qty(item));
      notify(`${qty(item)}× ${item} pedido — já está no extrato.`);
      onRecarregar();
    } catch (e) {
      setErro(e instanceof Error ? e.message : 'Não consegui fazer o pedido.');
    } finally { setPedindo(null); }
  }
  return (
    <div>
      <Campo label={t(lang, 'reservas')}>
        <select value={reserva.id} onChange={(e) => onTrocar(e.target.value)}>
          {reservas.map((r) => (
            <option key={r.id} value={r.id}>
              Quarto {r.quartoNumero} · {dataBR(r.checkin)} → {dataBR(r.checkout)}
            </option>
          ))}
        </select>
      </Campo>
      {reserva.status !== 'PAGA' && (
        <p className="msg erro" role="alert">
          {reserva.status === 'CANCELADA' || reserva.status === 'NO_SHOW'
            ? 'Esta reserva foi cancelada — não dá para pedir no quarto por ela. Escolha outra reserva.'
            : reserva.status === 'CONCLUIDA'
              ? 'Esta estadia já terminou — pedidos só durante a estadia.'
              : 'Faça o pagamento da reserva antes de pedir no quarto.'}
        </p>
      )}
      {itens.map((it) => (
        <div className="extrato-linha" key={it.item}>
          <div className="desc">
            {it.item}
            <small>{BRL(it.preco)} / un.</small>
          </div>
          <span className="qty">
            <button type="button" onClick={() => setQtd((q) => ({ ...q, [it.item]: Math.max(1, qty(it.item) - 1) }))}>−</button>
            <b>{qty(it.item)}</b>
            <button type="button" onClick={() => setQtd((q) => ({ ...q, [it.item]: Math.min(20, qty(it.item) + 1) }))}>+</button>
          </span>
          <span className="total-linha">{BRL(it.preco * qty(it.item))}</span>
          <button className="btn btn-gold btn-sm" disabled={reserva.status !== 'PAGA' || !!pedindo} onClick={() => pedir(it.item, it.preco)}>
            Pedir
          </button>
        </div>
      ))}
      {erro && <p className="msg erro">{erro}</p>}
    </div>
  );
}

// ---------------- Meus cartões ----------------
export function CartoesTab({ lang, sessao, notify }: { lang: Lang; sessao: Sessao; notify: (m: string) => void }) {
  const [cartoes, setCartoes] = useState<CartaoSalvo[]>([]);
  const [num, setNum] = useState('');
  const [titular, setTitular] = useState(sessao.nome);
  const [validade, setValidade] = useState('');
  const [erro, setErro] = useState('');
  const [ocupado, setOcupado] = useState(false);
  const carregar = () => listarCartoes().then(setCartoes).catch((e) => setErro(e instanceof Error ? e.message : 'Não consegui carregar os cartões.'));
  useEffect(() => { carregar(); }, []); // eslint-disable-line react-hooks/exhaustive-deps
  async function adicionar(e: React.FormEvent) {
    e.preventDefault();
    if (ocupado) return;
    setErro('');
    if (!luhnValido(num.replace(/\D/g, ''))) { setErro(t(lang, 'erroCartaoNumero')); return; }
    if (titular.trim().length < 3) { setErro(t(lang, 'erroCartaoTitular')); return; }
    if (!validadeCartaoValida(validade)) { setErro(t(lang, 'erroCartaoValidade')); return; }
    setOcupado(true);
    try {
      await salvarCartao(num.replace(/\D/g, ''), titular.trim(), validade.trim());
      setNum(''); setValidade('');
      notify('Cartão salvo — só a bandeira e os últimos 4 dígitos ficam guardados.');
      carregar();
    } catch (err) {
      setErro(err instanceof Error ? err.message : 'Não consegui salvar o cartão.');
    } finally { setOcupado(false); }
  }
  return (
    <div>
      {cartoes.length === 0 && <p className="muted">Nenhum cartão salvo.</p>}
      {cartoes.map((c) => (
        <div className="extrato-linha" key={c.id}>
          <div className="desc">
            <strong>{c.bandeira}</strong> •••• {c.ultimos4}
            <small>{c.nomeTitular} · validade {c.validade}</small>
          </div>
          <button
            className="btn btn-outline btn-sm"
            disabled={ocupado}
            onClick={async () => {
              if (ocupado || !window.confirm(`Remover o cartão ${c.bandeira} •••• ${c.ultimos4}?`)) return;
              setOcupado(true);
              try { await removerCartao(c.id); notify('Cartão removido.'); carregar(); }
              catch (err) { setErro(err instanceof Error ? err.message : 'Não consegui remover o cartão.'); }
              finally { setOcupado(false); }
            }}
          >
            {t(lang, 'remover')}
          </button>
        </div>
      ))}
      <form onSubmit={adicionar} style={{ marginTop: '1rem' }}>
        <h3 style={{ fontSize: '1.25rem' }}>Adicionar cartão</h3>
        <Campo label="Número do cartão">
          <input
            inputMode="numeric" placeholder="4111 1111 1111 1111" maxLength={19} value={num}
            onChange={(e) => setNum(e.target.value.replace(/\D/g, '').slice(0, 16).replace(/(\d{4})(?=\d)/g, '$1 '))}
            required
          />
        </Campo>
        <div className="campo-row">
          <Campo label="Nome do titular">
            <input value={titular} onChange={(e) => setTitular(e.target.value)} required />
          </Campo>
          <Campo label="Validade (MM/AA)">
            <input value={validade} onChange={(e) => { const d = e.target.value.replace(/\D/g, '').slice(0, 4); setValidade(d.length > 2 ? `${d.slice(0, 2)}/${d.slice(2)}` : d); }} placeholder="12/28" inputMode="numeric" autoComplete="cc-exp" maxLength={5} required />
          </Campo>
        </div>
        <button className="btn btn-gold" type="submit" disabled={ocupado}>Salvar cartão</button>
        <p className="muted" style={{ marginTop: '.5rem' }}>
          Demonstração: nunca guardamos o número completo nem o CVV.
        </p>
        {erro && <p className="msg erro">{erro}</p>}
      </form>
    </div>
  );
}

// ---------------- Preferências ----------------
// O mesmo assistente em 8 etapas do cadastro — aqui dá para voltar e
// mudar todas as respostas depois. A data de nascimento fica em
// Configurações → Perfil (já existia lá); aqui ficam só as preferências.
function PrefsTab({ lang, notify }: { lang: Lang; notify: (m: string) => void }) {
  const [conta, setConta] = useState<Conta | null>(null);
  const [initial, setInitial] = useState<PrefsCompletas | null>(null);
  const [erro, setErro] = useState('');
  /** Confirmação visual ao salvar na etapa 8 (§57) + botão para voltar. */
  const [concluido, setConcluido] = useState(false);
  /** Remonta o assistente do zero ao voltar da confirmação. */
  const [rodada, setRodada] = useState(0);
  const carregar = () => {
    getConta()
      .then((c) => {
        setConta(c);
        setInitial(jsonParaPrefsCompletas(c.preferenciasJson || ''));
      })
      .catch((e) => setErro(e instanceof Error ? e.message : ''));
  };
  useEffect(carregar, []); // eslint-disable-line react-hooks/exhaustive-deps
  async function salvarEtapa(json: string) {
    setErro('');
    try {
      await salvarPreferencias(json, null);
      notify(t(lang, 'prefsSalvas'));
    } catch (e) {
      setErro(e instanceof Error ? e.message : 'Não consegui salvar.');
      throw e; // o assistente não avança de etapa se salvar falhou
    }
  }
  /** Etapa 8 "Salvar": só confirma na tela se o servidor aceitou. */
  async function concluir(json: string) {
    setErro('');
    try {
      await salvarPreferencias(json, null);
      setInitial(jsonParaPrefsCompletas(json));
      setConcluido(true);
      notify(t(lang, 'prefsSalvas'));
    } catch (e) {
      setErro(e instanceof Error ? e.message : 'Não consegui salvar.');
      throw e;
    }
  }
  if (!conta || !initial) return erro ? (
    <div role="alert">
      <p className="msg erro">{erro}</p>
      <button type="button" className="btn btn-gold" onClick={carregar}>{t(lang, 'tentarDeNovo')}</button>
    </div>
  ) : <p className="muted" role="status">{t(lang, 'carregando')}</p>;
  if (concluido) {
    return (
      <div className="card" style={{ textAlign: 'center', padding: '2rem 1.4rem' }}>
        <p style={{ fontSize: '2rem', margin: 0 }} aria-hidden="true">✓</p>
        <h3 style={{ fontSize: '1.35rem', margin: '.4rem 0' }}>Preferências salvas!</h3>
        <p className="muted">
          Suas respostas ficaram guardadas na sua conta — a equipe já prepara a
          estadia do seu jeito.
        </p>
        <button
          className="btn btn-gold"
          style={{ marginTop: '1rem' }}
          onClick={() => { setConcluido(false); setRodada((r) => r + 1); carregar(); }}
        >
          Voltar às preferências
        </button>
        {erro && <p className="msg erro">{erro}</p>}
      </div>
    );
  }
  return (
    <div>
      <p className="muted" style={{ marginBottom: '.6rem' }}>
        {conta.nome} · {usuarioBonito(conta.usuario)}
      </p>
      <PreferenciasHospede
        key={rodada}
        lang={lang}
        initial={initial}
        modo="aba"
        onSalvarEtapa={salvarEtapa}
        onConcluir={concluir}
      />
      {erro && <p className="msg erro">{erro}</p>}
    </div>
  );
}

// ---------------- Plano ----------------
function PlanoTab({ lang, sessao, notify, onSessaoAtualizada }: { lang: Lang; sessao: Sessao; notify: (m: string) => void; onSessaoAtualizada?: (s: Sessao) => void }) {
  const [atual, setAtual] = useState<string | null>(sessao.plano ?? null);
  const [msg, setMsg] = useState('');
  const [ocupado, setOcupado] = useState(false);
  useEffect(() => {
    getConta().then((c) => setAtual(c.plano ?? null)).catch((e) => setMsg(e instanceof Error ? e.message : 'Não consegui confirmar seu plano atual.'));
  }, []);
  async function ativar(p: (typeof PLANOS)[number]) {
    if (ocupado || atual === p.id) return;
    if (!window.confirm(`Ativar o plano ${p.nome} (${p.mensalidade === 0 ? 'grátis' : `${BRL(p.mensalidade)}/mês`}, ${p.desconto} nas diárias)?`)) return;
    setOcupado(true);
    try {
      const r = await trocarPlano(p.id);
      const novoPlano = r.plano || p.id;
      setAtual(novoPlano);
      // Persiste na sessão: o desconto do plano vale já na próxima reserva.
      onSessaoAtualizada?.({ ...sessao, plano: novoPlano });
      setMsg(r.mensagem);
      notify(r.mensagem);
    } catch (e) {
      setMsg(e instanceof Error ? e.message : 'Não consegui trocar o plano.');
    } finally { setOcupado(false); }
  }
  return (
    <div>
      <div className="planos-grade">
        {PLANOS.map((p) => (
          <div className={`plano-card${p.id === 'PLUS' ? ' destaque' : ''}`} key={p.id}>
            {p.id === 'PLUS' && <span className="selo-destaque">Mais escolhido</span>}
            <h3>{p.nome}</h3>
            <p className="valor">
              {p.mensalidade === 0 ? t(lang, 'gratis') : BRL(p.mensalidade)}
              <small>{p.mensalidade === 0 ? '' : ` ${t(lang, 'porMes')}`}</small>
            </p>
            <p><strong>{p.desconto}</strong> {t(lang, 'offDiarias')}</p>
            <ul>
              {/* O desconto já é a linha de destaque acima; o benefício
                  "X% de desconto nas diárias" duplicava a informação (§57). */}
              {p.beneficios
                .filter((b) => !/desconto nas diárias/i.test(b))
                .map((b) => <li key={b}>{b}</li>)}
            </ul>
            <button
              className={`btn btn-block ${atual === p.id ? 'btn-dark' : 'btn-gold'}`}
              disabled={atual === p.id || ocupado}
              onClick={() => ativar(p)}
            >
              {atual === p.id ? t(lang, 'planoAtivo') : t(lang, 'ativarPlano')}
            </button>
          </div>
        ))}
      </div>
      {msg && <p className="msg">{msg}</p>}
    </div>
  );
}
