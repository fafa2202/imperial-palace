import { useState } from 'react';
import {
  BRL, CHAVE_MASCARADA, alterarDatasConsulta, cancelarConsulta, chavePodeExibir, consultarReserva, hojeMais, lerSessao, previsaoCancelamentoConsulta,
  type PrevisaoCancelamento, type Reserva,
} from './api';
import { Modal, Campo } from './componentesCompartilhados';
import type { Lang } from './i18n';
import { t } from './i18n';

/** Data ISO (aaaa-mm-dd) exibida sempre como dd/mm/aaaa (§57). */
function dataBR(iso?: string | null): string {
  const m = /^(\d{4})-(\d{2})-(\d{2})/.exec(iso ?? '');
  return m ? `${m[3]}/${m[2]}/${m[1]}` : (iso ?? '');
}

// ============================ CONSULTAR RESERVA (sem login) ============================
// História 3a: código + e-mail juntos são a prova. O servidor devolve o
// mesmo 404 para código errado ou e-mail errado, sem revelar qual falhou.
export function ConsultarReservaModal({
  lang, onFechar, notify, onAbrirLogin,
}: {
  lang: Lang;
  onFechar: () => void;
  notify: (m: string) => void;
  /** Abre a tela de login (pagar continua exigindo login). */
  onAbrirLogin: () => void;
}) {
  const [codigo, setCodigo] = useState('');
  const [email, setEmail] = useState('');
  const [reserva, setReserva] = useState<Reserva | null>(null);
  const [erro, setErro] = useState('');
  const [msg, setMsg] = useState('');
  const [carregando, setCarregando] = useState(false);
  const [alterando, setAlterando] = useState(false);
  const [novaCi, setNovaCi] = useState('');
  const [novaCo, setNovaCo] = useState('');
  /** E-mail/código da consulta que deu certo: cancelar/alterar usam ESTES,
   *  mesmo se a pessoa editar os campos depois. */
  const [consultaFeita, setConsultaFeita] = useState<{ codigo: string; email: string } | null>(null);
  const [ocupado, setOcupado] = useState(false);

  const statusLabel: Record<string, string> = {
    TRAVADA: 'Travada (aguardando pagamento)', AGUARDANDO_PIX: 'Aguardando PIX',
    PAGA: 'Paga', CHECKIN_BLOQUEADO: 'Check-in bloqueado', CANCELADA: 'Cancelada', CONCLUIDA: 'Concluída',
    NO_SHOW: 'No-Show',
  };
  /** Cancelamento em dois passos: mostra a multa e o líquido antes de confirmar. */
  const [previa, setPrevia] = useState<PrevisaoCancelamento | null>(null);

  async function consultar(e?: React.FormEvent) {
    e?.preventDefault();
    setErro('');
    setMsg('');
    if (!codigo.trim() || !email.trim()) {
      setErro(t(lang, 'reservaNaoEncontrada'));
      return;
    }
    if (carregando) return;
    setCarregando(true);
    try {
      const r = await consultarReserva(codigo.trim(), email.trim());
      setConsultaFeita({ codigo: codigo.trim(), email: email.trim() });
      setPrevia(null);
      setReserva(r);
      setNovaCi(r.checkin);
      setNovaCo(r.checkout);
    } catch (err) {
      setReserva(null);
      setErro(err instanceof Error ? err.message : t(lang, 'reservaNaoEncontrada'));
    } finally {
      setCarregando(false);
    }
  }

  // Cancelar/alterar exigem o dono logado: deslogado, pede login pelo
  // fluxo existente (mesmo do botão Pagar), sem mudar o layout.
  function exigirLogin(): boolean {
    if (lerSessao()) return false;
    notify('Entre na sua conta para cancelar ou alterar a reserva.');
    onAbrirLogin();
    return true;
  }

  async function pedirCancelar() {
    if (!reserva || ocupado || exigirLogin()) return;
    setOcupado(true);
    try {
      setPrevia(await previsaoCancelamentoConsulta(consultaFeita?.codigo ?? reserva.id, consultaFeita?.email ?? ''));
    } catch (err) {
      setErro(err instanceof Error ? err.message : 'Não consegui calcular a multa do cancelamento.');
    } finally { setOcupado(false); }
  }

  async function confirmarCancelar() {
    if (!reserva || ocupado || exigirLogin()) return;
    setOcupado(true);
    try {
      const r = await cancelarConsulta(consultaFeita?.codigo ?? reserva.id, consultaFeita?.email ?? '');
      setReserva(r);
      setPrevia(null);
      notify(r.multaCancelamento > 0
        ? `Reserva cancelada — multa de ${BRL(r.multaCancelamento)}, reembolso de ${BRL(r.reembolsoRegistrado)}.`
        : 'Reserva cancelada — o quarto ficou livre na hora.');
    } catch (err) {
      setErro(err instanceof Error ? err.message : 'Não consegui cancelar a reserva.');
    } finally { setOcupado(false); }
  }

  async function mudarDatas(aceitarTrocaPara?: number | null) {
    if (!reserva || ocupado || exigirLogin()) return;
    setErro('');
    setMsg('');
    if (!novaCi || novaCi < hojeMais(0)) { setErro('O novo check-in não pode ser no passado.'); return; }
    if (!novaCo || novaCo <= novaCi) { setErro('O check-out precisa ser depois do check-in.'); return; }
    if (!aceitarTrocaPara && !window.confirm(`Mudar a reserva do quarto ${reserva.quartoNumero} para ${dataBR(novaCi)} → ${dataBR(novaCo)}?`)) return;
    setOcupado(true);
    try {
      const res = await alterarDatasConsulta(consultaFeita?.codigo ?? reserva.id, consultaFeita?.email ?? '', novaCi, novaCo, aceitarTrocaPara ?? null);
      if (res.conflito) {
        const aceitar = res.quartoSugerido
          ? window.confirm(`${res.mensagem} ${t(lang, 'aceitarTrocaQuarto').replace('{n}', String(res.quartoSugerido))}`)
          : false;
        if (aceitar && res.quartoSugerido) {
          const r2 = await alterarDatasConsulta(consultaFeita?.codigo ?? reserva.id, consultaFeita?.email ?? '', novaCi, novaCo, res.quartoSugerido);
          setReserva(r2.reserva);
          setMsg(r2.mensagem);
          setAlterando(false);
        } else {
          setMsg(res.mensagem);
        }
        return;
      }
      setReserva(res.reserva);
      setMsg(res.mensagem);
      setAlterando(false);
    } catch (err) {
      setErro(err instanceof Error ? err.message : 'Não consegui alterar as datas.');
    } finally { setOcupado(false); }
  }

  return (
    <Modal onFechar={onFechar} titulo={t(lang, 'consultarReserva')} grande>
      <p className="muted">{t(lang, 'consultarReservaSub')}</p>
      <form onSubmit={consultar} style={{ marginTop: '.8rem' }}>
        <div className="campo-row">
          <Campo label={t(lang, 'codigoReserva')}>
            <input value={codigo} onChange={(e) => setCodigo(e.target.value)} placeholder="Ex.: a1b2c3d4" required />
          </Campo>
          <Campo label={t(lang, 'email')}>
            <input type="email" value={email} onChange={(e) => setEmail(e.target.value)} placeholder="voce@email.com" required />
          </Campo>
        </div>
        <button className="btn btn-gold" type="submit" disabled={carregando}>
          {t(lang, 'consultar')}
        </button>
      </form>
      {erro && <p className="msg erro" style={{ marginTop: '.6rem' }}>{erro}</p>}

      {reserva && (
        <div className="card" style={{ marginTop: '1rem' }}>
          <h3 style={{ fontSize: '1.3rem' }}>Quarto {reserva.quartoNumero} · {reserva.hospedeNome}</h3>
          <p className="muted">
            {dataBR(reserva.checkin)} → {dataBR(reserva.checkout)} · {reserva.diarias} noite(s) · Código {reserva.id}
          </p>
          <p>
            <span className={`badge ${reserva.status === 'PAGA' ? 'pago' : reserva.status === 'CANCELADA' ? 'devendo' : 'aguardando'}`}>
              {statusLabel[reserva.status] ?? reserva.status}
            </span>{' '}
            {reserva.chaveDigital ? <span className="badge info">Chave {chavePodeExibir(reserva) ? reserva.chaveDigital : CHAVE_MASCARADA}</span> : null}{' '}
            {reserva.checkinFeito ? <span className="badge pago">Check-in feito</span> : null}
          </p>
          {(reserva.adicionais ?? []).length > 0 && (
            <p style={{ marginTop: '.4rem' }}>
              {reserva.adicionais.map((a) => (
                <span key={a.codigo} style={{ display: 'block' }}>
                  {a.descricao} — <strong>{BRL(a.valor)}</strong>
                </span>
              ))}
            </p>
          )}
          <p style={{ marginTop: '.4rem' }}>
            Total: <strong>{BRL(reserva.totalGeral)}</strong>
            {reserva.status !== 'CANCELADA' && reserva.status !== 'NO_SHOW' && (
              <> · Saldo: <strong>{BRL(reserva.saldoRestante)}</strong></>
            )}
          </p>
          {reserva.diferencaPendente > 0 && reserva.status !== 'CANCELADA' && (
            <p style={{ marginTop: '.3rem' }}>
              {t(lang, 'diferencaPagar')}: <strong>{BRL(reserva.diferencaPendente)}</strong>
            </p>
          )}
          {reserva.creditoAlteracao > 0 && (
            <p style={{ marginTop: '.3rem' }}>
              {t(lang, 'creditoAlteracao')}: <strong>− {BRL(reserva.creditoAlteracao)}</strong>
            </p>
          )}
          <div style={{ display: 'flex', gap: '.5rem', flexWrap: 'wrap', marginTop: '.8rem' }}>
            {(reserva.status === 'TRAVADA' || reserva.status === 'AGUARDANDO_PIX') && (
              <button
                className="btn btn-gold btn-sm"
                onClick={() => { notify(t(lang, 'pagarLogin')); onAbrirLogin(); }}
              >
                {t(lang, 'pagar')}
              </button>
            )}
            {reserva.status === 'PAGA' && !reserva.checkinFeito && (
              <>
                <button
                  className="btn btn-outline btn-sm"
                  onClick={() => { setAlterando(!alterando); setMsg(''); }}
                >
                  {t(lang, 'alterarDatas')}
                </button>
                <button className="btn btn-outline btn-sm" disabled={ocupado} onClick={() => void pedirCancelar()}>
                  {t(lang, 'cancelar')} reserva
                </button>
              </>
            )}
            {reserva.status === 'PAGA' && reserva.diferencaPendente > 0 && (
              <button
                className="btn btn-gold btn-sm"
                onClick={() => { notify(t(lang, 'pagarLogin')); onAbrirLogin(); }}
              >
                {t(lang, 'pagarDiferenca')} ({BRL(reserva.diferencaPendente)})
              </button>
            )}
            {reserva.status === 'PAGA' && reserva.checkinFeito && !reserva.checkoutFeito && (
              <p className="muted" style={{ fontSize: '.85rem' }}>{t(lang, 'cancelarAposCheckin')}</p>
            )}
          </div>
          {previa && reserva.status !== 'CANCELADA' && (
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
              <button className="btn btn-gold btn-sm" disabled={ocupado} onClick={() => void confirmarCancelar()}>
                {t(lang, 'confirmar')}
              </button>{' '}
              <button className="btn btn-outline btn-sm" onClick={() => setPrevia(null)}>
                {t(lang, 'cancelar')}
              </button>
            </div>
          )}
          {(reserva.status === 'CANCELADA' || reserva.status === 'NO_SHOW') && reserva.multaCancelamento != null && (
            <p style={{ marginTop: '.4rem' }}>
              {t(lang, 'multaCancelamento')}: <strong>{BRL(reserva.multaCancelamento)}</strong>{' · '}
              {t(lang, 'valorLiquido')}: <strong>{BRL(reserva.reembolsoRegistrado)}</strong>
            </p>
          )}
          {alterando && (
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
              <button className="btn btn-gold btn-sm" disabled={ocupado} onClick={() => void mudarDatas()}>
                {t(lang, 'aplicarNovasDatas')}
              </button>{' '}
              <button className="btn btn-outline btn-sm" onClick={() => setAlterando(false)}>
                {t(lang, 'cancelar')}
              </button>
            </div>
          )}
          {msg && <p className="msg" style={{ marginTop: '.6rem' }}>{msg}</p>}
        </div>
      )}
    </Modal>
  );
}
