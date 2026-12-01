import { useEffect, useState } from 'react';
import QRCode from 'qrcode';
import {
  BRL, buscarReserva, cancelarReserva, checkinOnline, checkoutDigital, cpfValido, criarReserva,
  gerarPix, getClube, getExtrato, listarCartoes, luhnValido, pagarCartao, simularPixPago,
  type CartaoSalvo, type Extrato, type QuartoMapa, type Reserva, type Sessao,
} from './api';
import { Modal, Campo, Timer } from './components';
import type { Lang } from './i18n';
import { t } from './i18n';

// ============================ RESERVA + PAGAMENTO ============================
export function BookingModal({
  lang, sessao, mapa, quartoInicial, checkin, checkout, nomeInicial, reservaPronta, abaPagamentoInicial, onFechar, onAbrirMapa, notify, onReservaPaga,
}: {
  lang: Lang;
  sessao: Sessao | null;
  mapa: QuartoMapa[];
  quartoInicial: number;
  checkin: string;
  checkout: string;
  /** Nome já informado (ex.: na conversa com a assistente). */
  nomeInicial?: string;
  /** Reserva já travada (ex.: pela assistente): abre direto no pagamento. */
  reservaPronta?: Reserva | null;
  abaPagamentoInicial?: 'resumo' | 'cartao' | 'pix';
  onFechar: () => void;
  /** Fecha o modal e volta ao mapa para escolher/trocar o quarto. */
  onAbrirMapa?: () => void;
  notify: (m: string) => void;
  onReservaPaga: (r: Reserva) => void;
}) {
  const [quartoSel, setQuartoSel] = useState(quartoInicial);
  const [ci, setCi] = useState(checkin);
  const [co, setCo] = useState(checkout);
  const [nome, setNome] = useState(nomeInicial ?? sessao?.nome ?? '');
  const [pontosUsar, setPontosUsar] = useState(0);
  const [pontosDisp, setPontosDisp] = useState(0);
  const [erro, setErro] = useState('');
  const [carregando, setCarregando] = useState(false);
  const [reserva, setReserva] = useState<Reserva | null>(reservaPronta ?? null);
  const [etapa, setEtapa] = useState<'mapa' | 'pagamento' | 'sucesso'>(reservaPronta ? 'pagamento' : 'mapa');

  useEffect(() => {
    if (sessao) getClube().then((c) => setPontosDisp(c.pontos)).catch(() => undefined);
  }, [sessao]);

  const quarto = mapa.find((q) => q.numero === quartoSel);

  // Totais da estadia (mesma conta do cartão de detalhe do mapa: diárias
  // + 10% de taxa de serviço; desconto de plano/pontos é aplicado pelo
  // servidor ao travar e aparece no pagamento).
  const noites = Math.max(1, Math.round((new Date(co).getTime() - new Date(ci).getTime()) / 86400000));
  const totalDiarias = quarto ? quarto.diaria * noites : 0;
  const taxa = totalDiarias * 0.1;
  const total = totalDiarias + taxa;

  function irParaMapa() {
    if (onAbrirMapa) onAbrirMapa();
    else onFechar();
  }

  async function travar() {
    setErro('');
    if (!nome.trim()) { setErro('Informe o seu nome.'); return; }
    if (co <= ci) { setErro('O check-out precisa ser depois do check-in.'); return; }
    setCarregando(true);
    try {
      const r = await criarReserva(
        quartoSel, nome.trim(), ci, co,
        sessao?.plano || null,
        pontosUsar > 0 ? pontosUsar : 0,
      );
      setReserva(r);
      setEtapa('pagamento');
    } catch (err) {
      const e = err as Error & { dados?: { quartoSugerido?: number } };
      setErro(e.message);
      const sug = e.dados?.quartoSugerido;
      if (sug) setQuartoSel(sug);
    } finally {
      setCarregando(false);
    }
  }

  if (etapa === 'pagamento' && reserva) {
    return (
      <PagamentoModal
        lang={lang} sessao={sessao} reserva={reserva}
        abaInicial={abaPagamentoInicial}
        onFechar={onFechar} notify={notify}
        onPago={(r) => { setReserva(r); setEtapa('sucesso'); onReservaPaga(r); }}
        onCancelar={async () => {
          try { await cancelarReserva(reserva.id); } catch { /* já expirou/cancelada */ }
          onFechar();
        }}
      />
    );
  }

  if (etapa === 'sucesso' && reserva) {
    return (
      <Modal onFechar={onFechar} titulo="Pagamento aprovado ✓">
        <p>
          Reserva <strong>{reserva.id}</strong> · Quarto {reserva.quartoNumero} ·{' '}
          {BRL(reserva.totalGeral)} · {reserva.pagoCom || ''}
        </p>
        {reserva.chaveDigital ? (
          <div className="chave" style={{ marginTop: '1rem' }}>
            <p>CHAVE DIGITAL — liberada às 11h no dia da chegada</p>
            <b>{reserva.chaveDigital}</b>
            <p>Apresente este código na porta do quarto {reserva.quartoNumero}.</p>
          </div>
        ) : null}
        <p className="muted" style={{ marginTop: '.8rem' }}>
          Guarde o código da reserva: <strong>{reserva.id}</strong>. Use-o em «Minha estadia»
          para ver o extrato, fazer check-in online e pedir no quarto.
        </p>
        <button className="btn btn-dark btn-block" style={{ marginTop: '.8rem' }} onClick={onFechar}>
          {t(lang, 'fechar')}
        </button>
      </Modal>
    );
  }

  // Sem quarto escolhido não há lista: volta ao mapa para escolher.
  if (!quarto) {
    return (
      <Modal onFechar={onFechar} titulo={t(lang, 'mapa')}>
        <p className="muted">Escolha um quarto no mapa para continuar a reserva.</p>
        <button className="btn btn-gold btn-block" onClick={irParaMapa} style={{ marginTop: '.8rem' }}>
          Escolher um quarto no mapa →
        </button>
      </Modal>
    );
  }

  return (
    <Modal onFechar={onFechar} titulo={`Quarto ${quarto.numero} — ${quarto.nome}`} grande>
      <div className="reserva-quarto">
        <img src={quarto.foto} alt={quarto.nome} />
        <div>
          <h3>Quarto {quarto.numero} — {quarto.nome}</h3>
          <p className="muted">{quarto.tipo} · {quarto.capacidade} hóspedes · {quarto.metragemM2} m² · {quarto.vista}</p>
          <p className="muted">{quarto.descricao}</p>
          <p className="diaria">Diária <b>{BRL(quarto.diaria)}</b></p>
          <button className="btn btn-outline btn-sm" onClick={irParaMapa} style={{ marginTop: '.4rem' }}>
            Trocar de quarto no mapa
          </button>
        </div>
      </div>
      <Campo label="Seu nome">
        <input value={nome} onChange={(e) => setNome(e.target.value)} placeholder="Ex.: Fabiano" />
      </Campo>
      <div className="campo-row">
        <Campo label={t(lang, 'checkin')}>
          <input type="date" value={ci} onChange={(e) => setCi(e.target.value)} />
        </Campo>
        <Campo label={t(lang, 'checkout')}>
          <input type="date" value={co} onChange={(e) => setCo(e.target.value)} />
        </Campo>
      </div>
      {sessao && pontosDisp >= 1000 ? (
        <Campo label={`Clube Imperial — você tem ${pontosDisp.toLocaleString('pt-BR')} pontos (1.000 = R$ 50)`}>
          <input
            type="number" min={0} max={Math.floor(pontosDisp / 1000) * 1000} step={1000}
            value={pontosUsar}
            onChange={(e) => setPontosUsar(Math.max(0, +e.target.value || 0))}
          />
        </Campo>
      ) : null}
      <div className="totais">
        <div><span>{t(lang, 'diariaX').replace('{n}', String(noites)).replace('(s)', noites === 1 ? '' : 's')}</span><b>{BRL(totalDiarias)}</b></div>
        <div><span>{t(lang, 'taxaServico')} (10%)</span><b>{BRL(taxa)}</b></div>
        <div className="total"><span>{t(lang, 'totalEstadiaMapa')}</span><b>{BRL(total)}</b></div>
      </div>
      <p className="muted">
        Ao reservar, o quarto fica travado por <strong>15 minutos</strong> para você pagar —
        ninguém mais consegue reservá-lo nesse tempo.
      </p>
      <button className="btn btn-gold btn-block" onClick={travar} disabled={carregando}>
        Travar este quarto por 15 min →
      </button>
      {erro && <p className="msg erro">{erro}</p>}
    </Modal>
  );
}

// ============================ PAGAMENTO (3 abas) ============================
function PagamentoModal({
  lang, sessao, reserva, abaInicial, onFechar, notify, onPago, onCancelar,
}: {
  lang: Lang;
  sessao: Sessao | null;
  reserva: Reserva;
  abaInicial?: 'resumo' | 'cartao' | 'pix';
  onFechar: () => void;
  notify: (m: string) => void;
  onPago: (r: Reserva) => void;
  onCancelar: () => void;
}) {
  const [aba, setAba] = useState<'resumo' | 'cartao' | 'pix'>(abaInicial ?? 'resumo');
  const [num, setNum] = useState('');
  const [titular, setTitular] = useState(sessao?.nome ?? '');
  const [validade, setValidade] = useState('');
  const [parcelas, setParcelas] = useState(1);
  const [salvar, setSalvar] = useState(false);
  const [cartoes, setCartoes] = useState<CartaoSalvo[]>([]);
  const [cartaoSalvoId, setCartaoSalvoId] = useState<number | null>(null);
  const [pix, setPix] = useState<Reserva | null>(null);
  const [qr, setQr] = useState('');
  const [erro, setErro] = useState('');
  const [carregando, setCarregando] = useState(false);
  const [copiado, setCopiado] = useState(false);

  useEffect(() => {
    if (sessao) listarCartoes().then(setCartoes).catch(() => undefined);
  }, [sessao]);

  useEffect(() => {
    if (pix?.pixCopiaCola) {
      QRCode.toDataURL(pix.pixCopiaCola, { width: 360, margin: 1 })
        .then(setQr)
        .catch(() => setQr(''));
    }
  }, [pix]);

  const total = reserva.totalAPagar;

  async function pagarComCartao() {
    setErro('');
    if (cartaoSalvoId == null) {
      const digitos = num.replace(/\D/g, '');
      if (!luhnValido(digitos)) {
        setErro('Número do cartão inválido. Use um cartão de teste válido (ex.: 4111 1111 1111 1111); cartões terminados em 0002 são recusados.');
        return;
      }
    }
    setCarregando(true);
    try {
      const r = await pagarCartao(
        reserva.id,
        cartaoSalvoId != null ? null : num.replace(/\D/g, ''),
        parcelas, salvar, cartaoSalvoId,
      );
      if (r.status === 'CHECKIN_BLOQUEADO') {
        setErro('Pagamento recusado — check-in bloqueado. Regularize pelo app ou na recepção.');
        return;
      }
      notify('Pagamento aprovado — chave digital liberada!');
      onPago(r);
    } catch (err) {
      const e = err as Error & { status?: number };
      try {
        const atual = await buscarReserva(reserva.id);
        if (atual.status === 'CHECKIN_BLOQUEADO') {
          setErro('Pagamento recusado — check-in bloqueado (trava de calote). Regularize pelo app ou na recepção.');
          return;
        }
      } catch { /* mantém a mensagem original */ }
      setErro((e.status === 402 ? 'Pagamento recusado. ' : '') + e.message + ' Regularize pelo app ou na recepção.');
    } finally {
      setCarregando(false);
    }
  }

  async function criarPix() {
    setErro('');
    setCarregando(true);
    try {
      setPix(await gerarPix(reserva.id));
    } catch (err) {
      setErro(err instanceof Error ? err.message : 'Não consegui gerar o PIX.');
    } finally {
      setCarregando(false);
    }
  }

  async function simularPago() {
    setErro('');
    try {
      const r = await simularPixPago(reserva.id);
      notify('PIX confirmado — chave digital liberada!');
      onPago(r);
    } catch (err) {
      setErro(err instanceof Error ? err.message : 'Não consegui confirmar o PIX.');
    }
  }

  const copiarPix = async () => {
    if (!pix?.pixCopiaCola) return;
    try {
      await navigator.clipboard.writeText(pix.pixCopiaCola);
      setCopiado(true);
      setTimeout(() => setCopiado(false), 2000);
    } catch {
      setErro('Não consegui copiar — selecione o código manualmente.');
    }
  };

  return (
    <Modal onFechar={onFechar} titulo={t(lang, 'pagamento')}>
      <p>
        Reserva <strong>{reserva.id}</strong> · Quarto {reserva.quartoNumero} · {reserva.diarias} noite(s)
      </p>
      <p style={{ marginTop: '.4rem' }}>
        {t(lang, 'travaExpira')}{' '}
        <Timer fimIso={reserva.travaExpiraEm} onExpirar={() => notify('O prazo expirou e a reserva foi cancelada.')} />
      </p>
      <p className="muted" style={{ marginTop: '.3rem' }}>{t(lang, 'pagamentoDemo')}</p>

      <div className="pag-tabs">
        <button className={`pag-tab${aba === 'resumo' ? ' ativo' : ''}`} onClick={() => setAba('resumo')}>
          {t(lang, 'resumo')}
        </button>
        <button className={`pag-tab${aba === 'cartao' ? ' ativo' : ''}`} onClick={() => setAba('cartao')}>
          {t(lang, 'cartao')}
        </button>
        <button className={`pag-tab${aba === 'pix' ? ' ativo' : ''}`} onClick={() => setAba('pix')}>
          ◆ PIX
        </button>
      </div>

      {aba === 'resumo' && (
        <div>
          <table className="tabela">
            <tbody>
              <tr><td>{t(lang, 'diarias')} ({reserva.diarias} × {BRL(reserva.diaria)})</td><td>{BRL(reserva.totalDiarias)}</td></tr>
              {reserva.descontoPlano > 0 && <tr><td>{t(lang, 'descontoPlano')}</td><td>− {BRL(reserva.descontoPlano)}</td></tr>}
              {reserva.descontoPontos > 0 && <tr><td>{t(lang, 'descontoPontos')}</td><td>− {BRL(reserva.descontoPontos)}</td></tr>}
              <tr><td>{t(lang, 'taxaServico')}</td><td>{BRL(reserva.taxaServico)}</td></tr>
              <tr><td><strong>{t(lang, 'totalGeral')}</strong></td><td><strong>{BRL(total)}</strong></td></tr>
              {reserva.previaPontos ? (
                <tr><td>Clube Imperial</td><td>Você vai ganhar {reserva.previaPontos} pontos no check-in</td></tr>
              ) : null}
            </tbody>
          </table>
          <div className="linha">
            <button className="btn btn-gold" onClick={() => setAba('cartao')}>Pagar com cartão →</button>
            <button className="btn btn-outline" onClick={() => setAba('pix')}>Pagar com PIX →</button>
          </div>
        </div>
      )}

      {aba === 'cartao' && (
        <div>
          {cartoes.length > 0 && (
            <Campo label="Cartão salvo">
              <select value={cartaoSalvoId ?? ''} onChange={(e) => setCartaoSalvoId(e.target.value ? +e.target.value : null)}>
                <option value="">Usar um novo cartão…</option>
                {cartoes.map((c) => (
                  <option key={c.id} value={c.id}>
                    {c.bandeira} •••• {c.ultimos4} ({c.nomeTitular})
                  </option>
                ))}
              </select>
            </Campo>
          )}
          {cartaoSalvoId == null && (
            <>
              <Campo label="Número do cartão (teste)">
                <input
                  inputMode="numeric" placeholder="4111 1111 1111 1111" maxLength={19}
                  value={num}
                  onChange={(e) => setNum(e.target.value.replace(/\D/g, '').slice(0, 16).replace(/(\d{4})(?=\d)/g, '$1 '))}
                />
              </Campo>
              <Campo label="Nome do titular">
                <input value={titular} onChange={(e) => setTitular(e.target.value)} placeholder="Como está no cartão" />
              </Campo>
              <div className="campo-row">
                <Campo label="Validade (MM/AA)">
                  <input value={validade} onChange={(e) => setValidade(e.target.value)} placeholder="12/28" maxLength={5} />
                </Campo>
                <Campo label="CVV">
                  <input placeholder="123" maxLength={4} inputMode="numeric" />
                </Campo>
              </div>
              {sessao && (
                <label style={{ display: 'flex', gap: '.5rem', alignItems: 'center', margin: '.5rem 0' }}>
                  <input type="checkbox" checked={salvar} onChange={(e) => setSalvar(e.target.checked)} />
                  Salvar este cartão (só bandeira e últimos 4 dígitos)
                </label>
              )}
            </>
          )}
          <Campo label="Parcelas">
            <select value={parcelas} onChange={(e) => setParcelas(+e.target.value)}>
              {Array.from({ length: 6 }, (_, i) => i + 1).map((i) => (
                <option key={i} value={i}>
                  {i}x de {BRL(total / i)}{i === 1 ? ' à vista' : ''}
                </option>
              ))}
            </select>
          </Campo>
          <button className="btn btn-gold btn-block" onClick={pagarComCartao} disabled={carregando}>
            Pagar {BRL(total)} (demonstração)
          </button>
          <p className="muted" style={{ marginTop: '.6rem' }}>{t(lang, 'testeAprova')} Só os 4 últimos dígitos vão para o servidor.</p>
        </div>
      )}

      {aba === 'pix' && (
        <div>
          <p className="muted">
            O PIX expira em <strong>30 minutos</strong>. Se não pagar, a reserva cancela sozinha e o quarto volta a ficar livre.
          </p>
          {!pix ? (
            <button className="btn btn-dark btn-block" onClick={criarPix} disabled={carregando}>
              Gerar PIX de demonstração
            </button>
          ) : (
            <div>
              <p style={{ marginTop: '1rem' }}>
                {t(lang, 'expiraEm')} <Timer fimIso={pix.pixExpiraEm} />
              </p>
              <div className="pix-qr">
                {qr ? <img src={qr} alt="QR Code PIX" /> : <p className="muted">Gerando QR Code…</p>}
                <div style={{ flex: 1, minWidth: 220 }}>
                  <div className="pix-box">{pix.pixCopiaCola}</div>
                  <div className="linha">
                    <button className="btn btn-outline btn-sm" onClick={copiarPix}>
                      {copiado ? t(lang, 'copiado') : `${t(lang, 'copiar')} código`}
                    </button>
                    <button className="btn btn-gold" onClick={simularPago}>
                      {t(lang, 'simularPix')}
                    </button>
                  </div>
                  <p className="muted" style={{ marginTop: '.5rem' }}>
                    Valor: {BRL(pix.totalAPagar)} · QR de demonstração — nenhum app de banco vai reconhecer este código.
                  </p>
                </div>
              </div>
            </div>
          )}
        </div>
      )}

      {erro && <p className="msg erro">{erro}</p>}
      <p style={{ marginTop: '1rem' }}>
        <a href="#" onClick={(e) => { e.preventDefault(); onCancelar(); }}>Cancelar reserva</a>
      </p>
    </Modal>
  );
}

// ============================ CHECK-IN ONLINE ============================
export function CheckinModal({
  lang, reserva, onFechar, notify, onFeito,
}: {
  lang: Lang;
  reserva: Reserva;
  onFechar: () => void;
  notify: (m: string) => void;
  onFeito: (r: Reserva) => void;
}) {
  const [nome, setNome] = useState(reserva.hospedeNome);
  // Documento informado na reserva (ex.: na conversa com a assistente)
  // já vem preenchido no check-in.
  const [tipoDoc, setTipoDoc] = useState(reserva.documentoTipo === 'PASSAPORTE' ? 'PASSAPORTE' : 'CPF');
  const [doc, setDoc] = useState(reserva.documento ?? '');
  const [nasc, setNasc] = useState('');
  const [tel, setTel] = useState('');
  const [endereco, setEndereco] = useState('');
  const [acomp, setAcomp] = useState('');
  const [hora, setHora] = useState('14:00');
  const [pedidos, setPedidos] = useState('');
  const [termos, setTermos] = useState(false);
  const [erro, setErro] = useState('');
  const [ok, setOk] = useState<{ pontos: number; msg: string } | null>(null);
  const [carregando, setCarregando] = useState(false);

  async function enviar(e: React.FormEvent) {
    e.preventDefault();
    setErro('');
    if (tipoDoc === 'CPF' && !cpfValido(doc)) {
      setErro('CPF inválido — confira os dígitos.');
      return;
    }
    if (!termos) { setErro('Confirme que você aceita os termos da estadia.'); return; }
    setCarregando(true);
    try {
      const r = await checkinOnline(reserva.id, {
        nomeCompleto: nome.trim(),
        documento: doc.trim(),
        documentoTipo: tipoDoc,
        dataNascimento: nasc,
        telefone: tel.trim(),
        endereco: endereco.trim(),
        acompanhantes: acomp.split('\n').map((s) => s.trim()).filter(Boolean),
        horaChegadaPrevista: hora,
        pedidosEspeciais: pedidos.trim(),
        aceitouTermos: true,
      });
      setOk({ pontos: r.pontosGanhos ?? 0, msg: r.mensagem ?? 'Check-in feito!' });
      notify(r.mensagem ?? 'Check-in feito!');
      onFeito(r);
    } catch (err) {
      setErro(err instanceof Error ? err.message : 'Não consegui fazer o check-in.');
    } finally {
      setCarregando(false);
    }
  }

  if (ok) {
    return (
      <Modal onFechar={onFechar} titulo="Check-in feito! ✓">
        <p>{ok.msg}</p>
        {ok.pontos > 0 && <p style={{ marginTop: '.5rem' }}>Você ganhou <strong>{ok.pontos} pontos</strong> do Clube Imperial.</p>}
        <p className="muted" style={{ marginTop: '.5rem' }}>
          A chave digital é liberada às 11h no dia da chegada.
        </p>
        <button className="btn btn-dark btn-block" style={{ marginTop: '1rem' }} onClick={onFechar}>
          {t(lang, 'fechar')}
        </button>
      </Modal>
    );
  }

  return (
    <Modal onFechar={onFechar} titulo={t(lang, 'checkinOnline')} grande>
      <p className="muted">
        Reserva {reserva.id} · Quarto {reserva.quartoNumero} · {reserva.checkin} → {reserva.checkout}
      </p>
      <form onSubmit={enviar}>
        <Campo label={t(lang, 'nomeCompleto')}>
          <input value={nome} onChange={(e) => setNome(e.target.value)} required />
        </Campo>
        <div className="campo-row">
          <Campo label={t(lang, 'documento')}>
            <select value={tipoDoc} onChange={(e) => setTipoDoc(e.target.value)}>
              <option value="CPF">CPF</option>
              <option value="PASSAPORTE">Passaporte</option>
            </select>
          </Campo>
          <Campo label={tipoDoc === 'CPF' ? 'CPF' : 'Passaporte'}>
            <input
              value={doc}
              onChange={(e) => setDoc(e.target.value)}
              placeholder={tipoDoc === 'CPF' ? '000.000.000-00' : 'AB123456'}
              required
            />
          </Campo>
        </div>
        <div className="campo-row">
          <Campo label="Data de nascimento">
            <input type="date" value={nasc} onChange={(e) => setNasc(e.target.value)} required />
          </Campo>
          <Campo label="Telefone">
            <input value={tel} onChange={(e) => setTel(e.target.value)} placeholder="(00) 90000-0000" />
          </Campo>
        </div>
        <Campo label="Endereço">
          <input value={endereco} onChange={(e) => setEndereco(e.target.value)} placeholder="Rua, número, cidade" />
        </Campo>
        <Campo label={`${t(lang, 'acompanhantes')} (um por linha)`}>
          <textarea value={acomp} onChange={(e) => setAcomp(e.target.value)} placeholder="Nome do acompanhante" />
        </Campo>
        <div className="campo-row">
          <Campo label="Hora prevista de chegada">
            <input type="time" value={hora} onChange={(e) => setHora(e.target.value)} />
          </Campo>
          <Campo label={t(lang, 'pedidosEspeciais')}>
            <input value={pedidos} onChange={(e) => setPedidos(e.target.value)} placeholder="Ex.: berço no quarto" />
          </Campo>
        </div>
        <label style={{ display: 'flex', gap: '.5rem', alignItems: 'flex-start', margin: '.7rem 0' }}>
          <input type="checkbox" checked={termos} onChange={(e) => setTermos(e.target.checked)} />
          Confirmo os dados e aceito os termos da estadia.
        </label>
        <button className="btn btn-gold btn-block" type="submit" disabled={carregando}>
          Confirmar check-in online
        </button>
        {erro && <p className="msg erro">{erro}</p>}
      </form>
    </Modal>
  );
}

// ============================ CHECK-OUT DIGITAL ============================
export function CheckoutModal({
  lang, reserva, onFechar, notify, onFeito,
}: {
  lang: Lang;
  reserva: Reserva;
  onFechar: () => void;
  notify: (m: string) => void;
  onFeito: (r: Reserva) => void;
}) {
  const [extrato, setExtrato] = useState<Extrato | null>(null);
  const [meio, setMeio] = useState('CARTAO');
  const [num, setNum] = useState('');
  const [late, setLate] = useState(false);
  const [nota, setNota] = useState(0);
  const [comentario, setComentario] = useState('');
  const [erro, setErro] = useState('');
  const [ok, setOk] = useState<{ recibo: string; saldo: number; pontos: number } | null>(null);
  const [carregando, setCarregando] = useState(false);

  useEffect(() => {
    getExtrato(reserva.id).then(setExtrato).catch(() => setErro('Não consegui carregar o extrato.'));
  }, [reserva.id]);

  async function enviar(e: React.FormEvent) {
    e.preventDefault();
    setErro('');
    if (meio === 'CARTAO' && (extrato?.saldoRestante ?? 0) > 0 && !luhnValido(num.replace(/\D/g, ''))) {
      setErro('Número do cartão inválido. Use um cartão de teste válido (ex.: 4111 1111 1111 1111); cartões terminados em 0002 são recusados.');
      return;
    }
    setCarregando(true);
    try {
      const r = await checkoutDigital(reserva.id, {
        meioPagamento: meio,
        numeroCartao: meio === 'CARTAO' ? num.replace(/\D/g, '') : null,
        cartaoSalvoId: null,
        lateCheckout: late,
        avaliacaoNota: nota || null,
        avaliacaoComentario: comentario.trim(),
      });
      setOk({ recibo: r.recibo ?? '', saldo: r.saldoPago ?? 0, pontos: r.pontosComplemento ?? 0 });
      notify('Check-out feito — a camareira foi avisada para limpar o quarto.');
      onFeito(r);
    } catch (err) {
      setErro(err instanceof Error ? err.message : 'Não consegui fechar o check-out.');
    } finally {
      setCarregando(false);
    }
  }

  if (ok) {
    return (
      <Modal onFechar={onFechar} titulo="Check-out feito! ✓">
        <p>
          {t(lang, 'recibo')}: <strong>{ok.recibo}</strong>
        </p>
        <p>Saldo pago: <strong>{BRL(ok.saldo)}</strong></p>
        {ok.pontos > 0 && <p>Pontos de consumo creditados: <strong>{ok.pontos}</strong></p>}
        <p className="muted" style={{ marginTop: '.5rem' }}>
          O quarto foi liberado e a chave digital desativada. Obrigado pela estadia!
        </p>
        <button className="btn btn-dark btn-block" style={{ marginTop: '1rem' }} onClick={onFechar}>
          {t(lang, 'fechar')}
        </button>
      </Modal>
    );
  }

  return (
    <Modal onFechar={onFechar} titulo={t(lang, 'checkoutDigital')} grande>
      {!extrato ? (
        <p className="muted">{t(lang, 'carregando')}</p>
      ) : (
        <form onSubmit={enviar}>
          <table className="tabela">
            <tbody>
              <tr><td>{t(lang, 'diarias')}</td><td>{BRL(extrato.totalDiarias)}</td></tr>
              <tr><td>Consumos</td><td>{BRL(extrato.totalConsumos)}</td></tr>
              <tr><td>{t(lang, 'valorPago')}</td><td>{BRL(extrato.valorPago)}</td></tr>
              <tr><td><strong>{t(lang, 'saldoRestante')}</strong></td><td><strong>{BRL(extrato.saldoRestante)}</strong></td></tr>
            </tbody>
          </table>
          {extrato.consumos.length > 0 && (
            <div style={{ marginTop: '.8rem' }}>
              {extrato.consumos.map((c, i) => (
                <div className="extrato-linha" key={i}>
                  <div className="desc">
                    {c.descricao}
                    <small>
                      {BRL(c.precoUnitario)} × {c.quantidade}
                    </small>
                  </div>
                  <span className="total-linha">{BRL(c.valor)}</span>
                </div>
              ))}
            </div>
          )}
          <div style={{ marginTop: '1rem' }}>
            <Campo label="Pagamento do saldo">
              <select value={meio} onChange={(e) => setMeio(e.target.value)}>
                <option value="CARTAO">Cartão (demonstração)</option>
                <option value="PIX">PIX (demonstração)</option>
              </select>
            </Campo>
            {meio === 'CARTAO' && extrato.saldoRestante > 0 && (
              <Campo label="Número do cartão (teste)">
                <input
                  inputMode="numeric" placeholder="4111 1111 1111 1111" maxLength={19}
                  value={num}
                  onChange={(e) => setNum(e.target.value.replace(/\D/g, '').slice(0, 16).replace(/(\d{4})(?=\d)/g, '$1 '))}
                />
              </Campo>
            )}
            <label style={{ display: 'flex', gap: '.5rem', alignItems: 'center', margin: '.5rem 0' }}>
              <input type="checkbox" checked={late} onChange={(e) => setLate(e.target.checked)} />
              {t(lang, 'lateCheckout')} (saída após o horário)
            </label>
            <Campo label={`${t(lang, 'avaliacao')} (1 a 5 estrelas)`}>
              <span className="estrelas">
                {[1, 2, 3, 4, 5].map((n) => (
                  <button key={n} type="button" className={n <= nota ? 'ativa' : ''} onClick={() => setNota(n)}>
                    ★
                  </button>
                ))}
              </span>
            </Campo>
            <Campo label="Comentário da avaliação">
              <textarea value={comentario} onChange={(e) => setComentario(e.target.value)} placeholder="Como foi a sua estadia?" />
            </Campo>
          </div>
          <button className="btn btn-gold btn-block" type="submit" disabled={carregando}>
            Confirmar check-out
          </button>
          {erro && <p className="msg erro">{erro}</p>}
        </form>
      )}
    </Modal>
  );
}
