import { useEffect, useRef, useState } from 'react';
import QRCode from 'qrcode';
import {
  BRL, CHAVE_MASCARADA, buscarReserva, cancelarReserva, chavePodeExibir, checkinOnline, checkoutDigital, comprovanteQrTexto,
  consultarStatusPagamento, cpfValido, criarReserva, gerarPix, getClube, getExtrato, getInfo, hojeMais, listarCartoes, luhnValido,
  pagarCartao, precoNoites, quitarSaldo, simularPixPago, validarCupom,
  type CartaoSalvo, type Extrato, type PrecoNoite, type QuartoMapa, type Reserva, type Sessao, type ValidacaoCupom,
} from './api';
import { Modal, Campo, Timer } from './componentesCompartilhados';
import type { Lang } from './i18n';
import { t } from './i18n';

/** Data ISO (aaaa-mm-dd) exibida sempre como dd/mm/aaaa (§57). */
function dataBR(iso?: string | null): string {
  const m = /^(\d{4})-(\d{2})-(\d{2})/.exec(iso ?? '');
  return m ? `${m[3]}/${m[2]}/${m[1]}` : (iso ?? '');
}

// ============================ RESERVA + PAGAMENTO ============================
export function BookingModal({
  lang, sessao, mapa, quartoInicial, checkin, checkout, nomeInicial, hospedesInicial, reservaPronta, abaPagamentoInicial, onFechar, onAbrirMapa, notify, onReservaPaga, onAbrirLogin,
}: {
  lang: Lang;
  sessao: Sessao | null;
  mapa: QuartoMapa[];
  quartoInicial: number;
  checkin: string;
  checkout: string;
  /** Nome já informado (ex.: na conversa com a assistente). */
  nomeInicial?: string;
  /** Hóspedes da barra de busca (padrão 2); o café é por pessoa, por diária. */
  hospedesInicial?: number;
  /** Reserva já travada (ex.: pela assistente): abre direto no pagamento. */
  reservaPronta?: Reserva | null;
  abaPagamentoInicial?: 'resumo' | 'cartao' | 'pix';
  onFechar: () => void;
  /** Fecha o modal e volta ao mapa para escolher/trocar o quarto. */
  onAbrirMapa?: () => void;
  notify: (m: string) => void;
  onReservaPaga: (r: Reserva) => void;
  /** Abre a tela de login quando o servidor devolve 401 (sessão expirada). */
  onAbrirLogin?: () => void;
}) {
  const [quartoSel, setQuartoSel] = useState(quartoInicial);
  const [ci, setCi] = useState(checkin);
  const [co, setCo] = useState(checkout);
  const [nome, setNome] = useState(nomeInicial ?? sessao?.nome ?? '');
  const [hospedes, setHospedes] = useState(Math.max(1, hospedesInicial ?? 2));
  // Adicionais (história 2): só os 3 itens do quadro, preço no servidor.
  const [addSpa, setAddSpa] = useState(false);
  const [addTransfer, setAddTransfer] = useState(false);
  const [addCafe, setAddCafe] = useState(false);
  const [pontosUsar, setPontosUsar] = useState(0);
  const [pontosDisp, setPontosDisp] = useState(0);
  // Preço de cada noite + cupom (lote 2, história 3): a revisão mostra o
  // detalhamento por noite e cada linha do total antes de fechar.
  const [noitesPreco, setNoitesPreco] = useState<PrecoNoite[] | null>(null);
  const [cupom, setCupom] = useState('');
  const [cupomValidado, setCupomValidado] = useState<ValidacaoCupom | null>(null);
  const [cupomMsg, setCupomMsg] = useState('');
  const [cupomCarregando, setCupomCarregando] = useState(false);
  const [erro, setErro] = useState('');
  const [erroPreco, setErroPreco] = useState('');
  const [precoTentativa, setPrecoTentativa] = useState(0);
  const [carregando, setCarregando] = useState(false);
  const [reserva, setReserva] = useState<Reserva | null>(reservaPronta ?? null);
  const [etapa, setEtapa] = useState<'mapa' | 'pagamento' | 'sucesso'>(reservaPronta ? 'pagamento' : 'mapa');

  useEffect(() => {
    if (sessao) getClube().then((c) => setPontosDisp(c.pontos)).catch(() => undefined);
  }, [sessao]);

  const quarto = mapa.find((q) => q.numero === quartoSel);

  // Totais da estadia (mesma conta do servidor: diárias por noite — sexta
  // e sábado na tarifa de fim de semana — menos desconto do plano, dos
  // pontos e do cupom; taxa de 10% só sobre esse subtotal; a taxa NÃO
  // incide sobre os adicionais; o café é R$ 45 por pessoa, por diária).
  const noites = Math.max(1, Math.round((new Date(co).getTime() - new Date(ci).getTime()) / 86400000));
  const totalDiarias = noitesPreco && noitesPreco.length === noites
    ? noitesPreco.reduce((s, n) => s + n.valor, 0)
    : quarto ? quarto.diaria * noites : 0;
  const taxaPlano = sessao?.plano === 'PLUS' ? 0.2 : sessao?.plano === 'PREMIUM' ? 0.3 : sessao?.plano === 'ESSENCIAL' ? 0.1 : 0;
  const descontoPlanoPrev = Math.round(totalDiarias * taxaPlano * 100) / 100;
  const descontoPontosPrev = Math.min(Math.floor(Math.min(pontosUsar, pontosDisp) / 1000) * 50, Math.max(0, totalDiarias - descontoPlanoPrev));
  const descontoCupomPrev = cupomValidado?.desconto ?? 0;
  const subtotalPrev = Math.max(0, totalDiarias - descontoPlanoPrev - descontoPontosPrev - descontoCupomPrev);
  const taxa = Math.round(subtotalPrev * 0.1 * 100) / 100;
  const hosp = Math.min(Math.max(1, hospedes), quarto?.capacidade ?? hospedes);
  const valorCafe = addCafe ? 45 * hosp * noites : 0;
  const valorAdicionais = (addSpa ? 150 : 0) + (addTransfer ? 180 : 0) + valorCafe;
  const total = Math.round((subtotalPrev + taxa + valorAdicionais) * 100) / 100;

  useEffect(() => {
    setNoitesPreco(null);
    setErroPreco('');
    if (!quartoSel || !ci || !co || co <= ci) return;
    let vivo = true;
    precoNoites(quartoSel, ci, co)
      .then((ns) => { if (vivo) setNoitesPreco(ns); })
      .catch((e) => { if (vivo) setErroPreco(e instanceof Error ? e.message : 'Não consegui confirmar o preço das noites.'); });
    return () => { vivo = false; };
  }, [quartoSel, ci, co, precoTentativa]);

  // Cupom validado vale para quarto/datas/plano da validação: trocou
  // qualquer um, o desconto sai e precisa aplicar de novo.
  const cupomContexto = useRef('');
  useEffect(() => {
    const contexto = `${quartoSel}|${ci}|${co}|${sessao?.plano ?? ''}`;
    if (cupomContexto.current && cupomContexto.current !== contexto) {
      setCupomValidado((atual) => {
        if (atual) setCupomMsg('Quarto, datas ou plano mudaram — aplique o cupom de novo para confirmar o desconto.');
        return null;
      });
    }
    cupomContexto.current = contexto;
  }, [quartoSel, ci, co, sessao?.plano]);

  // Pontos nunca passam do saldo (nem ficam negativos).
  useEffect(() => {
    setPontosUsar((v) => Math.min(Math.max(0, v), Math.floor(pontosDisp / 1000) * 1000));
  }, [pontosDisp]);

  async function aplicarCupom() {
    const codigo = cupom.trim();
    if (!codigo) return;
    setCupomMsg('');
    setCupomCarregando(true);
    try {
      const v = await validarCupom(codigo, quartoSel, ci, co, sessao?.plano || null);
      if (!v.valido) {
        // Cupom expirado ou inexistente: erro sem alterar o valor.
        setCupomValidado(null);
        setCupomMsg(v.mensagem || t(lang, 'cupomInvalido'));
        return;
      }
      setCupomValidado(v);
    } catch (err) {
      setCupomValidado(null);
      setCupomMsg(err instanceof Error ? err.message : t(lang, 'cupomInvalido'));
    } finally {
      setCupomCarregando(false);
    }
  }

  function irParaMapa() {
    if (onAbrirMapa) onAbrirMapa();
    else onFechar();
  }

  const quartoIndisponivel = !!quarto && (quarto.ocupado || quarto.emLimpeza || quarto.emManutencao
    || (!!quarto.reservaChega && !!quarto.reservaAte && ci < quarto.reservaAte && co > quarto.reservaChega));
  const precoConfirmado = !!noitesPreco && noitesPreco.length === noites;

  async function travar() {
    if (carregando) return;
    setErro('');
    // Reserva exige login (o servidor também bloqueia com 401): sem
    // sessão, abre a tela de login em vez de travar o quarto.
    if (!sessao) { setErro(t(lang, 'loginParaReservar')); onAbrirLogin?.(); return; }
    if (!nome.trim()) { setErro('Informe o seu nome.'); return; }
    if (!ci || ci < hojeMais(0)) { setErro('O check-in não pode ser no passado.'); return; }
    if (!co || co <= ci) { setErro('O check-out precisa ser depois do check-in (mínimo de 1 diária).'); return; }
    if (pontosUsar > pontosDisp) { setErro(`Você tem ${pontosDisp.toLocaleString('pt-BR')} pontos — ajuste a quantidade.`); return; }
    if (quartoIndisponivel) { setErro('Este quarto não está livre nessas datas. Escolha outro quarto ou outras datas no mapa.'); return; }
    if (!precoConfirmado) { setErro('Ainda estou confirmando o preço das noites com o servidor — aguarde ou toque em tentar de novo.'); return; }
    setCarregando(true);
    try {
      const r = await criarReserva(
        quartoSel, nome.trim(), ci, co,
        sessao?.plano || null,
        pontosUsar > 0 ? pontosUsar : 0,
        null, null,
        { hospedes: hosp, adicionalSpa: addSpa, adicionalTransfer: addTransfer, adicionalCafe: addCafe },
        cupomValidado ? cupomValidado.codigo : null,
      );
      setReserva(r);
      setEtapa('pagamento');
    } catch (err) {
      const e = err as Error & { status?: number; dados?: { quartoSugerido?: number } };
      if (e.status === 401) { onAbrirLogin?.(); return; }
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
        onFechar={onFechar} notify={notify} onAbrirLogin={onAbrirLogin}
        onPago={(r) => { setReserva(r); setEtapa('sucesso'); onReservaPaga(r); }}
        onCancelar={async () => {
          if (!window.confirm(`Cancelar a reserva ${reserva.id} do quarto ${reserva.quartoNumero}? O quarto volta a ficar livre.`)) return;
          try { await cancelarReserva(reserva.id); notify('Reserva cancelada.'); } catch (e) { notify(e instanceof Error ? e.message : 'Não consegui cancelar — ela pode já ter expirado.'); }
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
            <p>CHAVE DIGITAL — liberada às 14h no dia da chegada</p>
            <b>{chavePodeExibir(reserva) ? reserva.chaveDigital : CHAVE_MASCARADA}</b>
            <p>Apresente este código na porta do quarto {reserva.quartoNumero}.</p>
          </div>
        ) : null}
        <ComprovanteQr lang={lang} reserva={reserva} />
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
          <span className="data-br">
            <span>{dataBR(ci) || 'dd/mm/aaaa'}</span>
            <input type="date" lang="pt-BR" value={ci} min={hojeMais(0)} onChange={(e) => setCi(e.target.value)} />
          </span>
        </Campo>
        <Campo label={t(lang, 'checkout')}>
          <span className="data-br">
            <span>{dataBR(co) || 'dd/mm/aaaa'}</span>
            <input type="date" lang="pt-BR" value={co} min={hojeMais(1)} onChange={(e) => setCo(e.target.value)} />
          </span>
        </Campo>
      </div>
      {sessao && pontosDisp >= 1000 ? (
        <Campo label={`Clube Imperial — você tem ${pontosDisp.toLocaleString('pt-BR')} pontos (1.000 = R$ 50)`}>
          <input
            type="number" min={0} max={Math.floor(pontosDisp / 1000) * 1000} step={1000}
            value={pontosUsar}
            onChange={(e) => setPontosUsar(Math.min(Math.floor(pontosDisp / 1000) * 1000, Math.max(0, Math.floor((+e.target.value || 0) / 1000) * 1000)))}
          />
        </Campo>
      ) : null}
      <Campo label={t(lang, 'hospedes')}>
        <select value={hosp} onChange={(e) => setHospedes(+e.target.value)}>
          {Array.from({ length: quarto.capacidade }, (_, i) => i + 1).map((n) => (
            <option key={n} value={n}>{n} {n === 1 ? t(lang, 'adulto') : t(lang, 'adultos')}</option>
          ))}
        </select>
      </Campo>
      <div>
        <h3 style={{ fontSize: '1.15rem', margin: '.6rem 0 .3rem' }}>{t(lang, 'adicionais')}</h3>
        <div className="check-list">
          <label>
            <input type="checkbox" checked={addSpa} onChange={(e) => setAddSpa(e.target.checked)} />
            {t(lang, 'adicionalSpa')} — {BRL(150)} {t(lang, 'porEstadia')}
          </label>
          <label>
            <input type="checkbox" checked={addTransfer} onChange={(e) => setAddTransfer(e.target.checked)} />
            {t(lang, 'adicionalTransfer')} — {BRL(180)} {t(lang, 'porEstadia')}
          </label>
          <label>
            <input type="checkbox" checked={addCafe} onChange={(e) => setAddCafe(e.target.checked)} />
            {t(lang, 'adicionalCafe')} — {BRL(45)} {t(lang, 'porPessoaNoite')}
          </label>
        </div>
      </div>
      <div className="totais">
        {noitesPreco && noitesPreco.length === noites ? (
          <>
            {noitesPreco.map((n) => (
              <div key={n.data}>
                <span>
                  {new Date(`${n.data}T12:00:00`).toLocaleDateString('pt-BR', { weekday: 'short', day: '2-digit', month: '2-digit' })}
                  {n.fimDeSemana ? ` · ${t(lang, 'tarifaFimSemana')}` : ''}
                  {n.temporada ? ` · ${n.temporada}` : ''}
                </span>
                <b>{BRL(n.valor)}</b>
              </div>
            ))}
          </>
        ) : null}
        <div><span>{t(lang, 'diariaX').replace('{n}', String(noites)).replace('(s)', noites === 1 ? '' : 's')}</span><b>{BRL(totalDiarias)}</b></div>
        {descontoPlanoPrev > 0 && <div><span>{t(lang, 'descontoPlano')}</span><b>− {BRL(descontoPlanoPrev)}</b></div>}
        {descontoPontosPrev > 0 && <div><span>{t(lang, 'descontoPontos')}</span><b>− {BRL(descontoPontosPrev)}</b></div>}
        {descontoCupomPrev > 0 && <div><span>{t(lang, 'descontoCupom')} ({cupomValidado?.codigo})</span><b>− {BRL(descontoCupomPrev)}</b></div>}
        <div><span>{t(lang, 'taxaServico')} (10%)</span><b>{BRL(taxa)}</b></div>
        {addSpa && <div><span>{t(lang, 'adicionalSpa')}</span><b>{BRL(150)}</b></div>}
        {addTransfer && <div><span>{t(lang, 'adicionalTransfer')}</span><b>{BRL(180)}</b></div>}
        {addCafe && <div><span>{t(lang, 'adicionalCafe')} × {hosp} {hosp === 1 ? t(lang, 'adulto') : t(lang, 'adultos')} × {noites} {noites === 1 ? 'noite' : 'noites'}</span><b>{BRL(valorCafe)}</b></div>}
        <div className="total"><span>{t(lang, 'totalEstadiaMapa')}</span><b>{BRL(total)}</b></div>
      </div>
      <Campo label={t(lang, 'cupom')}>
        <div style={{ display: 'flex', gap: '.5rem' }}>
          <input
            value={cupom}
            onChange={(e) => { setCupom(e.target.value.toUpperCase()); setCupomValidado(null); setCupomMsg(''); }}
            placeholder="Ex.: BEMVINDO10"
            style={{ textTransform: 'uppercase', flex: 1 }}
          />
          <button className="btn btn-outline" type="button" onClick={aplicarCupom} disabled={cupomCarregando || !cupom.trim()}>
            {t(lang, 'aplicarCupom')}
          </button>
        </div>
        {cupomValidado && <p className="msg ok" style={{ margin: '.4rem 0 0' }}>{t(lang, 'cupomAplicado')} — {cupomValidado.codigo} (− {BRL(cupomValidado.desconto)})</p>}
        {cupomMsg && <p className="msg erro" style={{ margin: '.4rem 0 0' }}>{cupomMsg}</p>}
      </Campo>
      {erroPreco && (
        <p className="msg erro" role="alert">
          {erroPreco}{' '}
          <button type="button" className="link-btn" onClick={() => setPrecoTentativa((v) => v + 1)}>{t(lang, 'tentarDeNovo')}</button>
        </p>
      )}
      <p className="muted">
        Ao reservar, o quarto fica travado por <strong>15 minutos</strong> para você pagar —
        ninguém mais consegue reservá-lo nesse tempo.
      </p>
      <button className="btn btn-gold btn-block" onClick={travar} disabled={carregando || quartoIndisponivel || !precoConfirmado}>
        Travar este quarto por 15 min →
      </button>
      {erro && <p className="msg erro">{erro}</p>}
    </Modal>
  );
}

// ============================ CARTÃO VISUAL ============================
// Prévia do cartão que se preenche enquanto o hóspede digita (frente +
// verso, com virada no CVV), detecção de bandeira e formatação.
type Bandeira = 'visa' | 'mastercard' | 'elo' | 'amex' | 'outra';

function detectarBandeira(digitos: string): Bandeira {
  const d = digitos.replace(/\D/g, '');
  if (/^4/.test(d)) return 'visa';
  if (/^(5[1-5]|2[2-7])/.test(d)) return 'mastercard';
  if (/^3[47]/.test(d)) return 'amex';
  if (/^(4011|4312|4389|4514|4573|4576|5041|5066|5067|509\d|6277|6362|6363|650[0-5]|6516|6550)/.test(d)) return 'elo';
  return 'outra';
}

function bandeiraDeNome(nome: string): Bandeira {
  const n = (nome || '').toLowerCase();
  if (n.includes('visa')) return 'visa';
  if (n.includes('master')) return 'mastercard';
  if (n.includes('elo')) return 'elo';
  if (n.includes('amex') || n.includes('american')) return 'amex';
  return 'outra';
}

function formatarNumeroCartao(digitos: string): string {
  const d = digitos.replace(/\D/g, '');
  if (detectarBandeira(d) === 'amex') {
    return [d.slice(0, 4), d.slice(4, 10), d.slice(10, 15)].filter(Boolean).join(' ');
  }
  return d.replace(/(\d{4})(?=\d)/g, '$1 ');
}

function formatarValidade(v: string): string {
  const d = v.replace(/\D/g, '').slice(0, 4);
  if (d.length <= 2) return d;
  return d.slice(0, 2) + '/' + d.slice(2);
}

function validadeValida(v: string): boolean {
  // O campo guarda só os dígitos (ex.: "1228") e exibe "12/28" via
  // formatarValidade; o botão de teste preenche "12/28" com barra.
  // Aceitar os dois formatos — é a mesma validação no pagamento e no
  // check-out digital (§57: antes o check-out rejeitava 12/28 e 12/30).
  const d = (v ?? '').replace(/\D/g, '');
  if (d.length !== 4) return false;
  const mes = +d.slice(0, 2);
  if (mes < 1 || mes > 12) return false;
  const fim = new Date(2000 + +d.slice(2), mes, 0, 23, 59, 59); // último dia do mês
  return fim.getTime() >= Date.now();
}

/** Número exibido no cartão: dígitos digitados + • no resto. */
function numeroCartaoExibido(digitos: string): string {
  const d = digitos.replace(/\D/g, '');
  const grupos = detectarBandeira(d) === 'amex' ? [4, 6, 5] : [4, 4, 4, 4];
  let i = 0;
  return grupos.map((tam) => {
    const pedaco = d.slice(i, i + tam);
    i += tam;
    return pedaco + '•'.repeat(Math.max(0, tam - pedaco.length));
  }).join(' ');
}

function MarcaBandeira({ bandeira }: { bandeira: Bandeira }) {
  if (bandeira === 'visa') return <span className="marca marca-visa">VISA</span>;
  if (bandeira === 'mastercard') {
    return (
      <span className="marca marca-mastercard">
        <i className="mc-vermelho" />
        <i className="mc-laranja" />
        Mastercard
      </span>
    );
  }
  if (bandeira === 'elo') return <span className="marca marca-elo">elo</span>;
  if (bandeira === 'amex') return <span className="marca marca-amex">AMEX</span>;
  return <span className="marca marca-outra">CARTÃO</span>;
}

function CartaoPreview({
  lang, numero, titular, validade, cvv, virado, salvo,
}: {
  lang: Lang;
  numero: string;
  titular: string;
  validade: string;
  cvv: string;
  virado: boolean;
  salvo?: CartaoSalvo | null;
}) {
  const digitos = numero.replace(/\D/g, '');
  const bandeira = salvo ? bandeiraDeNome(salvo.bandeira) : detectarBandeira(digitos);
  const numExibido = salvo ? `•••• •••• •••• ${salvo.ultimos4}` : numeroCartaoExibido(digitos);
  const nomeExibido = (salvo ? salvo.nomeTitular : titular).trim().toUpperCase() || 'NOME DO TITULAR';
  const valExibida = salvo ? salvo.validade : (validade || 'MM/AA');
  return (
    <div className="cartao-wrap" aria-hidden="true">
      <div className={`cartao bandeira-${bandeira}${virado ? ' virado' : ''}`}>
        <div className="cartao-face cartao-frente">
          <div className="cartao-topo">
            <span className="cartao-hotel">IMPERIAL PALACE</span>
            <MarcaBandeira bandeira={bandeira} />
          </div>
          <div className="cartao-chip" />
          <div className="cartao-numero num">{numExibido}</div>
          <div className="cartao-rodape">
            <div className="cartao-campo">
              <span>{t(lang, 'cartaoRotuloTitular')}</span>
              <strong>{nomeExibido}</strong>
            </div>
            <div className="cartao-campo">
              <span>{t(lang, 'cartaoRotuloValidade')}</span>
              <strong className="num">{valExibida}</strong>
            </div>
          </div>
        </div>
        <div className="cartao-face cartao-verso">
          <div className="cartao-faixa" />
          <div className="cartao-assinatura">
            <span>{t(lang, 'cartaoAssinatura')}</span>
            <span className="cartao-cvv-exibido num">{cvv || '•••'}</span>
          </div>
          <p className="cartao-verso-texto">{t(lang, 'cartaoDemoVerso')}</p>
        </div>
      </div>
    </div>
  );
}

// ============================ COMPROVANTE COM QR CODE ============================
/** Comprovante da reserva paga, com QR Code para apresentar no check-in:
 *  o QR codifica o código da reserva, o quarto, o hóspede, as datas e a
 *  chave digital (nunca dado de cartão). Aparece na confirmação do
 *  pagamento e em "Minha estadia". */
export function ComprovanteQr({ lang, reserva }: { lang: Lang; reserva: Reserva }) {
  const [qr, setQr] = useState('');
  useEffect(() => {
    QRCode.toDataURL(comprovanteQrTexto(reserva), { width: 360, margin: 1 })
      .then(setQr)
      .catch(() => setQr(''));
  }, [reserva]);
  return (
    <div className="comprovante" style={{ marginTop: '1rem' }}>
      <h3 style={{ fontSize: '1.05rem' }}>{t(lang, 'comprovante')}</h3>
      <div className="comprovante-qr">
        {qr ? <img src={qr} alt="QR Code do comprovante" /> : <p className="muted">Gerando QR Code…</p>}
        <div style={{ flex: 1, minWidth: 220 }}>
          <p>
            {t(lang, 'reserva')}: <strong>{reserva.id}</strong>
          </p>
          <p>
            {t(lang, 'quarto')}: <strong>{reserva.quartoNumero}</strong> · {reserva.hospedeNome}
          </p>
          <p>
            {dataBR(reserva.checkin)} → {dataBR(reserva.checkout)} · {reserva.diarias} {t(lang, 'diarias')}
          </p>
          <p>
            {t(lang, 'totalGeral')}: <strong>{BRL(reserva.totalGeral)}</strong> · {t(lang, 'valorPago')}:{' '}
            <strong>{BRL(reserva.valorPago)}</strong>
          </p>
          {reserva.pagoCom && <p>{reserva.pagoCom}</p>}
          {reserva.chaveDigital && (
            <p>
              {t(lang, 'chaveDigital')}: <strong>{chavePodeExibir(reserva) ? reserva.chaveDigital : CHAVE_MASCARADA}</strong>
            </p>
          )}
          <p className="muted" style={{ marginTop: '.4rem' }}>{t(lang, 'comprovanteQrDica')}</p>
        </div>
      </div>
    </div>
  );
}

// ============================ PAGAMENTO (3 abas) ============================
/** Pagamento da reserva — ou só da diferença (modoDiferenca), quando a
 *  alteração de datas deixou a estadia mais cara, ou só do saldo restante
 *  (modoSaldo), quando o check-in encontrou consumos/pedidos pendentes.
 *  Nesses dois modos o "Cancelar reserva" não aparece: a reserva continua paga. */
export function PagamentoModal({
  lang, sessao, reserva, abaInicial, modoDiferenca, modoSaldo, onFechar, notify, onPago, onCancelar, onAbrirLogin,
}: {
  lang: Lang;
  sessao: Sessao | null;
  reserva: Reserva;
  abaInicial?: 'resumo' | 'cartao' | 'pix';
  /** Cobra só a diferença pendente (reserva já PAGA), não o total. */
  modoDiferenca?: boolean;
  /** Quita só o saldo restante (consumos/pedidos) de uma reserva PAGA. */
  modoSaldo?: boolean;
  onFechar: () => void;
  notify: (m: string) => void;
  onPago: (r: Reserva) => void;
  onCancelar: () => void;
  /** Abre a tela de login quando o servidor devolve 401 (sessão expirada). */
  onAbrirLogin?: () => void;
}) {
  const [aba, setAba] = useState<'resumo' | 'cartao' | 'pix'>(abaInicial ?? 'resumo');
  const [num, setNum] = useState('');
  const [titular, setTitular] = useState(sessao?.nome ?? '');
  const [validade, setValidade] = useState('');
  const [cvv, setCvv] = useState('');
  const [virado, setVirado] = useState(false);
  const [erros, setErros] = useState<{ numero?: string; titular?: string; validade?: string; cvv?: string }>({});
  const [parcelas, setParcelas] = useState(1);
  const [salvar, setSalvar] = useState(false);
  const [cartoes, setCartoes] = useState<CartaoSalvo[]>([]);
  const [cartaoSalvoId, setCartaoSalvoId] = useState<number | null>(null);
  // Reaproveita um PIX já gerado e ainda válido (trocar de aba/modal não gera outro).
  const [pix, setPix] = useState<Reserva | null>(() => {
    const codigo = modoDiferenca ? reserva.pixDiferencaCopiaCola : reserva.pixCopiaCola;
    const expira = modoDiferenca ? reserva.pixDiferencaExpiraEm : reserva.pixExpiraEm;
    return codigo && (!expira || new Date(expira).getTime() > Date.now()) ? reserva : null;
  });
  const [qr, setQr] = useState('');
  const [erro, setErro] = useState('');
  const [carregando, setCarregando] = useState(false);
  const [copiado, setCopiado] = useState(false);
  /** Modo de pagamento real (Asaas) ou demonstração — vem de GET /api/info. */
  const [info, setInfo] = useState<{ pagamento: string; demonstracao: boolean } | null>(null);
  /** Verificação manual do PIX ("Já paguei"). */
  const [verificando, setVerificando] = useState(false);

  useEffect(() => {
    if (sessao) listarCartoes().then(setCartoes).catch(() => undefined);
  }, [sessao]);

  const [infoErro, setInfoErro] = useState('');
  const carregarInfo = () => {
    setInfoErro('');
    getInfo()
      .then((i) => {
        setInfo({ pagamento: i.pagamento, demonstracao: i.demonstracao === true });
        // Asaas não aceita cartão salvo (sem token): volta para cartão digitado.
        if (i.pagamento === 'ASAAS') setCartaoSalvoId(null);
      })
      .catch((e) => setInfoErro(e instanceof Error ? e.message : 'Não consegui confirmar o modo de pagamento.'));
  };
  useEffect(carregarInfo, []);

  // Sem confirmação da API, NUNCA assume demonstração: nada de botão de
  // teste nem "Simular PIX" até o servidor dizer que é demo.
  const demonstracao = info?.demonstracao === true;
  const pagamento = info?.pagamento ?? '';

  // QR do PIX: no modo diferença, o código é o do PIX da diferença.
  const codigoPix = modoDiferenca ? (pix?.pixDiferencaCopiaCola ?? '') : (pix?.pixCopiaCola ?? '');
  const expiraPix = modoDiferenca ? (pix?.pixDiferencaExpiraEm ?? '') : (pix?.pixExpiraEm ?? '');
  // QR oficial do Asaas (imagem PNG em base64) — quando vem, usa ele;
  // senão, renderiza no cliente a partir do copia-e-cola, como antes.
  const imagemPix = modoDiferenca ? (pix?.pixDiferencaQrCodeImagem ?? '') : (pix?.pixQrCodeImagem ?? '');
  useEffect(() => {
    if (codigoPix && !imagemPix) {
      QRCode.toDataURL(codigoPix, { width: 360, margin: 1 })
        .then(setQr)
        .catch(() => setQr(''));
    }
  }, [codigoPix, imagemPix]);

  // No modo diferença, cobra-se só a diferença pendente (a reserva já
  // está paga); no modo saldo, só o saldo restante (consumos/pedidos).
  // O servidor roteia para o pagamento da diferença ou do saldo.
  const total = modoDiferenca ? (reserva.diferencaPendente || 0)
    : modoSaldo ? (reserva.saldoRestante || 0) : reserva.totalAPagar;

  /**
   * Confere se o PIX real (Asaas) já foi pago: pergunta o status ao
   * servidor e, confirmado, busca a reserva atualizada e conclui.
   * Devolve true quando o polling pode parar (pago ou cancelado).
   */
  async function verificarPagamentoPix(manual: boolean): Promise<boolean> {
    if (manual) setVerificando(true);
    try {
      const st = await consultarStatusPagamento(reserva.id);
      const pagoPeloStatus = st.pago || st.status === 'PAGA';
      // Na diferença, o saldoRestante da estadia já é 0 — só vale o `pago`.
      const saldoZerado = !modoDiferenca && st.saldoRestante <= 0;
      if (pagoPeloStatus || saldoZerado) {
        const atual = await buscarReserva(reserva.id);
        const confirmado = modoDiferenca
          ? (atual.diferencaPendente || 0) <= 0
          : modoSaldo
            ? (atual.saldoRestante || 0) <= 0
            : atual.status === 'PAGA';
        if (confirmado) {
          notify('PIX confirmado — chave digital liberada!');
          onPago(atual);
          return true;
        }
      }
      if (st.status === 'CANCELADA' || st.status === 'CONCLUIDA') return true;
      if (manual) setErro('Ainda não vi a confirmação do PIX. Se você já pagou, aguarde alguns segundos e toque em «Já paguei» de novo.');
      return false;
    } catch (e) {
      // Erro de polling não some: avisa e deixa tentar de novo.
      setErro(`Não consegui confirmar o PIX agora: ${e instanceof Error ? e.message : 'falha de conexão.'} Toque em «Já paguei» para verificar de novo.`);
      return false;
    } finally {
      if (manual) setVerificando(false);
    }
  }

  // Polling do PIX real: enquanto a aba PIX estiver aberta com um PIX
  // pendente (modo Asaas), pergunta a cada 15s se o pagamento entrou.
  // Para ao pagar, ao expirar, ao trocar de aba ou ao fechar o modal.
  useEffect(() => {
    if (!pix || aba !== 'pix' || demonstracao) return;
    const id = window.setInterval(async () => {
      if (document.hidden) return; // aba oculta: não gasta chamada
      if (expiraPix && new Date(expiraPix).getTime() < Date.now()) {
        window.clearInterval(id);
        setErro('Este PIX expirou. Gere um novo para pagar.');
        setPix(null);
        return;
      }
      if (await verificarPagamentoPix(false)) window.clearInterval(id);
    }, 15000);
    return () => window.clearInterval(id);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [pix, aba, demonstracao, expiraPix]);

  async function pagarComCartao() {
    if (carregando) return;
    setErro('');
    const novosErros: typeof erros = {};
    const bandeira = detectarBandeira(num);
    if (cartaoSalvoId == null) {
      const digitos = num.replace(/\D/g, '');
      if (digitos.length < 13 || !luhnValido(digitos)) {
        novosErros.numero = t(lang, 'erroCartaoNumero');
      }
      if (titular.trim().length < 3) novosErros.titular = t(lang, 'erroCartaoTitular');
      if (!validadeValida(validade)) novosErros.validade = t(lang, 'erroCartaoValidade');
    }
    const cvvEsperado = bandeira === 'amex' ? 4 : 3;
    if (cvv.replace(/\D/g, '').length !== cvvEsperado) novosErros.cvv = t(lang, 'erroCartaoCvv');
    setErros(novosErros);
    if (Object.keys(novosErros).length > 0) return;
    setCarregando(true);
    // O Asaas precisa de titular, validade e CVV (o demo ignora).
    const dadosCartao = cartaoSalvoId != null
      ? { cvv }
      : { nomeTitular: titular.trim(), validade: formatarValidade(validade), cvv };
    try {
      // Quitar o saldo: a recusa não trava a reserva (o saldo continua
      // pendente e o hóspede pode tentar outro cartão ou o PIX).
      if (modoSaldo) {
        const r = await quitarSaldo(
          reserva.id, 'CARTAO',
          cartaoSalvoId != null ? null : num.replace(/\D/g, ''),
          cartaoSalvoId,
          dadosCartao,
        );
        notify('Saldo quitado — obrigado!');
        onPago(r);
        return;
      }
      const r = await pagarCartao(
        reserva.id,
        cartaoSalvoId != null ? null : num.replace(/\D/g, ''),
        parcelas, salvar, cartaoSalvoId, dadosCartao,
      );
      if (r.status === 'CHECKIN_BLOQUEADO') {
        setErro('Pagamento recusado — tente outro cartão ou pague com PIX. A reserva continua aguardando pagamento; o check-in fica bloqueado até a confirmação.');
        return;
      }
      notify('Pagamento aprovado — chave digital liberada!');
      onPago(r);
    } catch (err) {
      const e = err as Error & { status?: number };
      // Sessão expirada no meio do pagamento: abre o login em vez de
      // mostrar erro seco (o servidor devolve 401).
      if (e.status === 401) { onAbrirLogin?.(); return; }
      try {
        const atual = await buscarReserva(reserva.id);
        if (atual.status === 'CHECKIN_BLOQUEADO') {
          setErro('Pagamento recusado — tente outro cartão ou pague com PIX. A reserva continua aguardando pagamento; o check-in fica bloqueado até a confirmação.');
          return;
        }
      } catch { /* mantém a mensagem original */ }
      // A mensagem do servidor já diz para tentar outro cartão ou o PIX.
      setErro(err instanceof Error ? err.message : 'Não consegui concluir o pagamento.');
    } finally {
      setCarregando(false);
    }
  }

  async function criarPix() {
    if (carregando) return;
    if (pix && (!expiraPix || new Date(expiraPix).getTime() > Date.now())) return; // reaproveita o PIX válido
    setErro('');
    setCarregando(true);
    try {
      // Saldo com PIX: no modo real o servidor gera o PIX e ele fica
      // pendente — mostra o QR e aguarda a confirmação (polling). Na
      // demonstração ele confirma na hora, como antes.
      if (modoSaldo) {
        const r = await quitarSaldo(reserva.id, 'PIX');
        if (r.pixCopiaCola) {
          setPix(r);
          return;
        }
        notify('Saldo quitado com PIX (demonstração).');
        onPago(r);
        return;
      }
      setPix(await gerarPix(reserva.id));
    } catch (err) {
      const e = err as Error & { status?: number };
      if (e.status === 401) { onAbrirLogin?.(); return; }
      setErro(err instanceof Error ? err.message : 'Não consegui gerar o PIX.');
    } finally {
      setCarregando(false);
    }
  }

  const [simulando, setSimulando] = useState(false);
  async function simularPago() {
    if (simulando || !demonstracao) return;
    setSimulando(true);
    setErro('');
    try {
      const r = await simularPixPago(reserva.id);
      notify('PIX confirmado — chave digital liberada!');
      onPago(r);
    } catch (err) {
      const e = err as Error & { status?: number };
      if (e.status === 401) { onAbrirLogin?.(); return; }
      setErro(err instanceof Error ? err.message : 'Não consegui confirmar o PIX.');
    } finally {
      setSimulando(false);
    }
  }

  const copiarPix = async () => {
    if (!codigoPix) return;
    try {
      await navigator.clipboard.writeText(codigoPix);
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
      {(reserva.status === 'TRAVADA' || reserva.status === 'AGUARDANDO_PIX') && (
        <p style={{ marginTop: '.4rem' }}>
          {t(lang, 'travaExpira')}{' '}
          <Timer fimIso={reserva.travaExpiraEm} onExpirar={() => notify('O prazo expirou e a reserva foi cancelada.')} />
        </p>
      )}
      {demonstracao && <p className="muted" style={{ marginTop: '.3rem' }}>{t(lang, 'pagamentoDemo')}</p>}
      {infoErro && (
        <p className="msg erro" role="alert">
          {infoErro} Por segurança, trato como pagamento real até confirmar.{' '}
          <button type="button" className="link-btn" onClick={carregarInfo}>{t(lang, 'tentarDeNovo')}</button>
        </p>
      )}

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
              {modoSaldo ? (
                <>
                  <tr><td>{t(lang, 'totalGeral')}</td><td>{BRL(reserva.totalGeral)}</td></tr>
                  <tr><td>{t(lang, 'valorPago')}</td><td>{BRL(reserva.valorPago)}</td></tr>
                  <tr><td><strong>{t(lang, 'saldoRestante')}</strong></td><td><strong>{BRL(total)}</strong></td></tr>
                </>
              ) : modoDiferenca ? (
                <>
                  <tr><td>{t(lang, 'totalEstadia')}</td><td>{BRL(reserva.totalAPagar)}</td></tr>
                  <tr><td>{t(lang, 'valorPago')}</td><td>{BRL(reserva.valorPago)}</td></tr>
                  <tr><td><strong>{t(lang, 'diferencaPagar')}</strong></td><td><strong>{BRL(total)}</strong></td></tr>
                </>
              ) : (
                <>
                  <tr><td>{t(lang, 'diarias')} ({reserva.diarias} × {BRL(reserva.diaria)})</td><td>{BRL(reserva.totalDiarias)}</td></tr>
                  {(reserva.precosNoite ?? []).map((n) => (
                    <tr key={n.data}>
                      <td className="muted">↳ {new Date(`${n.data}T12:00:00`).toLocaleDateString('pt-BR', { weekday: 'short', day: '2-digit', month: '2-digit' })}</td>
                      <td>{BRL(n.valor)}</td>
                    </tr>
                  ))}
                  {reserva.descontoPlano > 0 && <tr><td>{t(lang, 'descontoPlano')}</td><td>− {BRL(reserva.descontoPlano)}</td></tr>}
                  {reserva.descontoPontos > 0 && <tr><td>{t(lang, 'descontoPontos')}</td><td>− {BRL(reserva.descontoPontos)}</td></tr>}
                  {(reserva.descontoCupom ?? 0) > 0 && <tr><td>{t(lang, 'descontoCupom')} ({reserva.cupomCodigo})</td><td>− {BRL(reserva.descontoCupom)}</td></tr>}
                  <tr><td>{t(lang, 'taxaServico')}</td><td>{BRL(reserva.taxaServico)}</td></tr>
                  {(reserva.adicionais ?? []).map((a) => (
                    <tr key={a.codigo}><td>{a.descricao}</td><td>{BRL(a.valor)}</td></tr>
                  ))}
                  <tr><td><strong>{t(lang, 'totalGeral')}</strong></td><td><strong>{BRL(total)}</strong></td></tr>
                </>
              )}
              {parcelas > 1 && <tr><td>{t(lang, 'resumoParcelamento')}</td><td>{parcelas}x de {BRL(total / parcelas)} {t(lang, 'parcelaSemJuros')}</td></tr>}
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
        <div className="pag-cartao-grid">
          <div>
            <CartaoPreview
              lang={lang}
              numero={num}
              titular={titular}
              validade={validade}
              cvv={cvv}
              virado={virado}
              salvo={cartaoSalvoId != null ? cartoes.find((c) => c.id === cartaoSalvoId) ?? null : null}
            />
            {demonstracao && (
              <button
                type="button"
                className="btn-teste"
                onClick={() => {
                  setNum('4111111111111111');
                  setTitular(sessao?.nome ?? 'HÓSPEDE TESTE');
                  setValidade('12/28');
                  setCvv('123');
                  setCartaoSalvoId(null);
                  setErros({});
                }}
              >
                {t(lang, 'preencherTeste')}
              </button>
            )}
            <p className="selo-seguro">
              <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><rect x="3" y="11" width="18" height="11" rx="2" /><path d="M7 11V7a5 5 0 0 1 10 0v4" /></svg>
              <span><strong>{t(lang, 'pagamentoSeguro')}</strong>{demonstracao && <> · {t(lang, 'pagamentoSeguroSub')}</>}</span>
            </p>
          </div>
          <div>
            {/* Cartão salvo: o Asaas não aceita pagar com ele (sem token) — só cartão digitado. */}
            {cartoes.length > 0 && pagamento !== 'ASAAS' && (
              <Campo label={t(lang, 'cartaoSalvo')}>
                <select value={cartaoSalvoId ?? ''} onChange={(e) => { setCartaoSalvoId(e.target.value ? +e.target.value : null); setErros({}); }}>
                  <option value="">{t(lang, 'cartaoNovo')}</option>
                  {cartoes.map((c) => (
                    <option key={c.id} value={c.id}>
                      {c.bandeira} •••• {c.ultimos4} ({c.nomeTitular})
                    </option>
                  ))}
                </select>
              </Campo>
            )}
            {cartaoSalvoId == null ? (
              <>
                <Campo label={t(lang, 'cartaoNumero')}>
                  <input
                    inputMode="numeric" placeholder="4111 1111 1111 1111"
                    maxLength={detectarBandeira(num) === 'amex' ? 17 : 19}
                    value={formatarNumeroCartao(num)}
                    onChange={(e) => setNum(e.target.value.replace(/\D/g, '').slice(0, detectarBandeira(e.target.value) === 'amex' ? 15 : 16))}
                    autoComplete="cc-number"
                  />
                  {erros.numero && <p className="campo-erro">{erros.numero}</p>}
                </Campo>
                <Campo label={t(lang, 'cartaoTitular')}>
                  <input value={titular} onChange={(e) => setTitular(e.target.value)} placeholder={t(lang, 'cartaoTitularPlaceholder')} autoComplete="cc-name" />
                  {erros.titular && <p className="campo-erro">{erros.titular}</p>}
                </Campo>
                <div className="campo-row">
                  <Campo label={t(lang, 'cartaoValidade')}>
                    <input value={formatarValidade(validade)} onChange={(e) => setValidade(e.target.value.replace(/\D/g, '').slice(0, 4))} placeholder="12/28" maxLength={5} inputMode="numeric" autoComplete="cc-exp" />
                    {erros.validade && <p className="campo-erro">{erros.validade}</p>}
                  </Campo>
                  <Campo label={t(lang, 'cartaoCvv')}>
                    <input
                      value={cvv}
                      onChange={(e) => setCvv(e.target.value.replace(/\D/g, '').slice(0, detectarBandeira(num) === 'amex' ? 4 : 3))}
                      onFocus={() => setVirado(true)}
                      onBlur={() => setVirado(false)}
                      placeholder="123" maxLength={4} inputMode="numeric" autoComplete="cc-csc"
                    />
                    {erros.cvv && <p className="campo-erro">{erros.cvv}</p>}
                  </Campo>
                </div>
                <p className="muted" style={{ fontSize: '.85rem' }}>{t(lang, 'cartaoCvvDica')}</p>
                {sessao && (
                  <label style={{ display: 'flex', gap: '.5rem', alignItems: 'center', margin: '.5rem 0' }}>
                    <input type="checkbox" checked={salvar} onChange={(e) => setSalvar(e.target.checked)} />
                    {t(lang, 'cartaoSalvar')}
                  </label>
                )}
              </>
            ) : (
              <Campo label={t(lang, 'cartaoCvv')}>
                <input
                  value={cvv}
                  onChange={(e) => setCvv(e.target.value.replace(/\D/g, '').slice(0, 3))}
                  onFocus={() => setVirado(true)}
                  onBlur={() => setVirado(false)}
                  placeholder="123" maxLength={3} inputMode="numeric" autoComplete="cc-csc"
                />
                {erros.cvv && <p className="campo-erro">{erros.cvv}</p>}
              </Campo>
            )}
            <Campo label={t(lang, 'parcelas')}>
              <select value={parcelas} onChange={(e) => setParcelas(+e.target.value)}>
                {Array.from({ length: 12 }, (_, i) => i + 1).map((i) => (
                  <option key={i} value={i}>
                    {i}x de {BRL(total / i)}{i === 1 ? ` ${t(lang, 'parcelaAvista')}` : ` ${t(lang, 'parcelaSemJuros')}`}
                  </option>
                ))}
              </select>
            </Campo>
            <button className="btn btn-gold btn-block" onClick={pagarComCartao} disabled={carregando}>
              {parcelas > 1
                ? `${t(lang, 'pagar')} ${parcelas}x de ${BRL(total / parcelas)}${demonstracao ? ' (demonstração)' : ''}`
                : `${t(lang, 'pagar')} ${BRL(total)}${demonstracao ? ' (demonstração)' : ''}`}
            </button>
            {demonstracao && <p className="muted" style={{ marginTop: '.6rem' }}>{t(lang, 'testeAprova')} {t(lang, 'cartaoDadosNaoSalvos')}</p>}
          </div>
        </div>
      )}

      {aba === 'pix' && (
        <div>
          <p className="muted">
            O PIX expira em <strong>30 minutos</strong>. Se não pagar, a reserva cancela sozinha e o quarto volta a ficar livre.
          </p>
          {!pix ? (
            <button className="btn btn-dark btn-block" onClick={criarPix} disabled={carregando}>
              {demonstracao ? t(lang, 'gerarPixDemo') : t(lang, 'gerarPix')}
            </button>
          ) : (
            <div>
              <p style={{ marginTop: '1rem' }}>
                {t(lang, 'expiraEm')} <Timer fimIso={expiraPix} />
              </p>
              <div className="pix-qr">
                {imagemPix ? (
                  <img src={`data:image/png;base64,${imagemPix}`} alt="QR Code PIX" />
                ) : qr ? (
                  <img src={qr} alt="QR Code PIX" />
                ) : (
                  <p className="muted">Gerando QR Code…</p>
                )}
                <div style={{ flex: 1, minWidth: 220 }}>
                  <div className="pix-box">{codigoPix}</div>
                  <div className="linha">
                    <button className="btn btn-outline btn-sm" onClick={copiarPix}>
                      {copiado ? t(lang, 'copiado') : `${t(lang, 'copiar')} código`}
                    </button>
                    {demonstracao ? (
                      <button className="btn btn-gold" onClick={simularPago} disabled={simulando}>
                        {t(lang, 'simularPix')}
                      </button>
                    ) : (
                      <button className="btn btn-gold" onClick={() => verificarPagamentoPix(true)} disabled={verificando}>
                        {verificando ? t(lang, 'pixVerificando') : t(lang, 'pixJaPaguei')}
                      </button>
                    )}
                  </div>
                  <p className="muted" style={{ marginTop: '.5rem' }}>
                    Valor: {BRL(total)} ·{' '}
                    {demonstracao
                      ? 'QR de demonstração — nenhum app de banco vai reconhecer este código.'
                      : t(lang, 'pixNotaReal')}
                  </p>
                </div>
              </div>
            </div>
          )}
        </div>
      )}

      {erro && <p className="msg erro">{erro}</p>}
      <p style={{ marginTop: '1rem' }}>
        {modoDiferenca || modoSaldo ? (
          <a href="#" onClick={(e) => { e.preventDefault(); onFechar(); }}>{t(lang, 'fechar')}</a>
        ) : (
          <a href="#" onClick={(e) => { e.preventDefault(); if (!carregando && !simulando) onCancelar(); }}>Cancelar reserva</a>
        )}
      </p>
    </Modal>
  );
}

// ============================ CHECK-IN ONLINE ============================
export function CheckinModal({
  lang, reserva, sessao, onFechar, notify, onFeito, onAbrirLogin,
}: {
  lang: Lang;
  reserva: Reserva;
  sessao?: Sessao | null;
  onFechar: () => void;
  notify: (m: string) => void;
  onFeito: (r: Reserva) => void;
  /** Abre a tela de login quando o servidor devolve 401 (sessão expirada). */
  onAbrirLogin?: () => void;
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
  /** Reserva atualizada quando o saldo é quitado aqui dentro. */
  const [reservaAtual, setReservaAtual] = useState(reserva);
  const [pagandoSaldo, setPagandoSaldo] = useState(false);
  /** Trava de data na tela: o check-in só abre no dia da chegada. */
  const antesDaData = reservaAtual.checkin > hojeMais(0);
  const dataChegadaBr = reservaAtual.checkin.split('-').reverse().join('/');

  async function enviar(e: React.FormEvent) {
    e.preventDefault();
    if (carregando) return;
    setErro('');
    if (nasc && nasc > hojeMais(0)) { setErro('A data de nascimento não pode ser no futuro.'); return; }
    if (tel.trim() && tel.replace(/\D/g, '').length < 10) { setErro('Telefone incompleto — informe DDD + número.'); return; }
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
      const e = err as Error & { status?: number };
      if (e.status === 401) { onAbrirLogin?.(); return; }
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
          A chave digital é liberada às 14h no dia da chegada.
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
        Reserva {reservaAtual.id} · Quarto {reservaAtual.quartoNumero} · {dataBR(reservaAtual.checkin)} → {dataBR(reservaAtual.checkout)}
      </p>
      {antesDaData && (
        <div className="warnbox" style={{ marginTop: '.6rem' }}>
          <b>{t(lang, 'checkinAntesData')}</b>
          <p>{t(lang, 'checkinAntesDataDetalhe').replace('{data}', dataChegadaBr)}</p>
        </div>
      )}
      {reservaAtual.saldoRestante > 0 && (
        <div className="warnbox" style={{ marginTop: '.6rem' }}>
          <b>{t(lang, 'saldoPendente')}</b>
          <p>
            {t(lang, 'saldoPendenteDetalhe').replace('{valor}', BRL(reservaAtual.saldoRestante))}
          </p>
          <button type="button" className="btn btn-gold btn-sm" style={{ marginTop: '.4rem' }} onClick={() => setPagandoSaldo(true)}>
            {t(lang, 'quitarSaldo')} ({BRL(reservaAtual.saldoRestante)})
          </button>
        </div>
      )}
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
            <span className="data-br">
              <span>{dataBR(nasc) || 'dd/mm/aaaa'}</span>
              <input type="date" lang="pt-BR" value={nasc} onChange={(e) => setNasc(e.target.value)} required />
            </span>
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
        <button className="btn btn-gold btn-block" type="submit" disabled={carregando || antesDaData}>
          Confirmar check-in online
        </button>
        {erro && <p className="msg erro">{erro}</p>}
      </form>
      {pagandoSaldo && (
        <PagamentoModal
          lang={lang} sessao={sessao ?? null} reserva={reservaAtual} modoSaldo
          onFechar={() => setPagandoSaldo(false)}
          notify={notify}
          onPago={(r) => { setReservaAtual(r); setPagandoSaldo(false); }}
          onCancelar={() => setPagandoSaldo(false)}
          onAbrirLogin={onAbrirLogin}
        />
      )}
    </Modal>
  );
}

// ============================ CHECK-OUT DIGITAL ============================
export function CheckoutModal({
  lang, reserva, onFechar, notify, onFeito, onAbrirLogin,
}: {
  lang: Lang;
  reserva: Reserva;
  onFechar: () => void;
  notify: (m: string) => void;
  onFeito: (r: Reserva) => void;
  /** Abre a tela de login quando o servidor devolve 401 (sessão expirada). */
  onAbrirLogin?: () => void;
}) {
  const [extrato, setExtrato] = useState<Extrato | null>(null);
  const [meio, setMeio] = useState('CARTAO');
  const [num, setNum] = useState('');
  const [titular, setTitular] = useState('');
  const [validade, setValidade] = useState('');
  const [cvv, setCvv] = useState('');
  const [late, setLate] = useState(false);
  const [nota, setNota] = useState(0);
  const [comentario, setComentario] = useState('');
  const [erro, setErro] = useState('');
  const [ok, setOk] = useState<{ recibo: string; saldo: number; pontos: number; quarto: number } | null>(null);
  const [carregando, setCarregando] = useState(false);
  /** Modo de pagamento real (Asaas) ou demonstração — vem de GET /api/info. */
  const [info, setInfo] = useState<{ pagamento: string; demonstracao: boolean } | null>(null);
  /** Saldo PIX pendente no modo real: o check-out só conclui após a confirmação. */
  const [pixPendente, setPixPendente] = useState<Reserva | null>(null);
  const [qrCheckout, setQrCheckout] = useState('');
  const [verificando, setVerificando] = useState(false);
  const [copiado, setCopiado] = useState(false);

  // Sem confirmação da API, nunca assume demonstração.
  const demonstracao = info?.demonstracao === true;
  const [erroExtrato, setErroExtrato] = useState('');
  const [extratoTentativa, setExtratoTentativa] = useState(0);

  useEffect(() => {
    getInfo()
      .then((i) => setInfo({ pagamento: i.pagamento, demonstracao: i.demonstracao === true }))
      .catch(() => setInfo(null));
  }, []);

  useEffect(() => {
    let vivo = true;
    setErroExtrato('');
    getExtrato(reserva.id)
      .then((ex) => { if (vivo) setExtrato(ex); })
      .catch((e) => { if (vivo) setErroExtrato(e instanceof Error ? e.message : 'Não consegui carregar o extrato.'); });
    return () => { vivo = false; };
  }, [reserva.id, extratoTentativa]);

  // QR do PIX pendente: prefere a imagem oficial do Asaas; senão,
  // renderiza no cliente a partir do copia-e-cola, como no pagamento.
  const imagemPixCheckout = pixPendente?.pixQrCodeImagem ?? '';
  const codigoPixCheckout = pixPendente?.pixCopiaCola ?? '';
  useEffect(() => {
    if (codigoPixCheckout && !imagemPixCheckout) {
      QRCode.toDataURL(codigoPixCheckout, { width: 360, margin: 1 })
        .then(setQrCheckout)
        .catch(() => setQrCheckout(''));
    }
  }, [codigoPixCheckout, imagemPixCheckout]);

  /** Os mesmos dados do formulário, para reenviar o check-out quando o PIX confirmar. */
  function montarReq() {
    return {
      meioPagamento: meio,
      numeroCartao: meio === 'CARTAO' ? num.replace(/\D/g, '') : null,
      cartaoSalvoId: null,
      nomeTitular: meio === 'CARTAO' ? titular.trim() || null : null,
      validade: meio === 'CARTAO' ? formatarValidade(validade) || null : null,
      cvv: meio === 'CARTAO' ? cvv || null : null,
      lateCheckout: late,
      avaliacaoNota: nota || null,
      avaliacaoComentario: comentario.trim(),
    };
  }

  /** Saldo zerou no servidor: reenvia o check-out com os mesmos dados e mostra o recibo. */
  async function concluirAposPix() {
    setCarregando(true);
    try {
      const r = await checkoutDigital(reserva.id, montarReq());
      if (r.aguardandoPix) return false; // ainda pendente — continua o polling
      setPixPendente(null);
      setOk({ recibo: r.recibo ?? '', saldo: r.saldoPago ?? 0, pontos: r.pontosComplemento ?? 0, quarto: r.quartoNumero });
      notify('Check-out feito — a camareira foi avisada para limpar o quarto.');
      onFeito(r);
      return true;
    } catch (err) {
      const e = err as Error & { status?: number };
      if (e.status === 401) { onAbrirLogin?.(); return true; }
      setErro(err instanceof Error ? err.message : 'Não consegui fechar o check-out.');
      return false;
    } finally {
      setCarregando(false);
    }
  }

  /** Confere se o PIX do check-out já foi pago (Asaas). */
  async function verificarPixCheckout(manual: boolean): Promise<boolean> {
    if (manual) setVerificando(true);
    try {
      const st = await consultarStatusPagamento(reserva.id);
      if (st.pago || st.saldoRestante <= 0 || st.status === 'PAGA') {
        return await concluirAposPix();
      }
      if (st.status === 'CANCELADA' || st.status === 'CONCLUIDA') return true;
      return false;
    } catch (e) {
      setErro(`Não consegui confirmar o PIX agora: ${e instanceof Error ? e.message : 'falha de conexão.'} Toque em «Já paguei» para verificar de novo.`);
      return false;
    } finally {
      if (manual) setVerificando(false);
    }
  }

  // Polling do PIX real do check-out: a cada 15s, até confirmar ou expirar.
  useEffect(() => {
    if (!pixPendente) return;
    const id = window.setInterval(async () => {
      if (document.hidden) return;
      if (pixPendente.pixExpiraEm && new Date(pixPendente.pixExpiraEm).getTime() < Date.now()) {
        window.clearInterval(id);
        setErro('Este PIX expirou. Volte e gere um novo para concluir o check-out.');
        return;
      }
      if (await verificarPixCheckout(false)) window.clearInterval(id);
    }, 15000);
    return () => window.clearInterval(id);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [pixPendente]);

  async function enviar(e: React.FormEvent) {
    e.preventDefault();
    if (carregando) return;
    setErro('');
    if (meio === 'CARTAO' && (extrato?.saldoRestante ?? 0) > 0) {
      if (!luhnValido(num.replace(/\D/g, ''))) {
        setErro(demonstracao
          ? 'Número do cartão inválido. Use um cartão de teste válido (ex.: 4111 1111 1111 1111); cartões terminados em 0002 são recusados.'
          : t(lang, 'erroCartaoNumero'));
        return;
      }
      if (titular.trim().length < 3) { setErro(t(lang, 'erroCartaoTitular')); return; }
      if (!validadeValida(validade)) { setErro(t(lang, 'erroCartaoValidade')); return; }
      const cvvEsperado = detectarBandeira(num) === 'amex' ? 4 : 3;
      if (cvv.replace(/\D/g, '').length !== cvvEsperado) { setErro(t(lang, 'erroCartaoCvv')); return; }
    }
    setCarregando(true);
    try {
      const r = await checkoutDigital(reserva.id, montarReq());
      // Saldo PIX pendente no modo real: o check-out NÃO foi concluído —
      // mostra o QR e aguarda a confirmação (polling + "Já paguei").
      if (r.aguardandoPix) {
        setPixPendente(r);
        return;
      }
      setOk({ recibo: r.recibo ?? '', saldo: r.saldoPago ?? 0, pontos: r.pontosComplemento ?? 0, quarto: r.quartoNumero });
      notify('Check-out feito — a camareira foi avisada para limpar o quarto.');
      onFeito(r);
    } catch (err) {
      const e = err as Error & { status?: number };
      if (e.status === 401) { onAbrirLogin?.(); return; }
      setErro(err instanceof Error ? err.message : 'Não consegui fechar o check-out.');
    } finally {
      setCarregando(false);
    }
  }

  async function copiarPixCheckout() {
    if (!codigoPixCheckout) return;
    try {
      await navigator.clipboard.writeText(codigoPixCheckout);
      setCopiado(true);
      setTimeout(() => setCopiado(false), 2000);
    } catch {
      setErro('Não consegui copiar — selecione o código manualmente.');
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
        <p className="muted" style={{ marginTop: '.4rem' }}>
          {t(lang, 'quartoAguardandoLimpeza').replace('{n}', String(ok.quarto))}
        </p>
        <button className="btn btn-dark btn-block" style={{ marginTop: '1rem' }} onClick={onFechar}>
          {t(lang, 'fechar')}
        </button>
      </Modal>
    );
  }

  return (
    <Modal onFechar={onFechar} titulo={t(lang, 'checkoutDigital')} grande>
      <p className="muted" style={{ marginBottom: '.7rem' }}>{t(lang, 'checkoutTravaNota')}</p>
      {!extrato ? (
        erroExtrato ? (
          <div role="alert">
            <p className="msg erro">Não consegui carregar o extrato: {erroExtrato}</p>
            <button type="button" className="btn btn-gold" onClick={() => setExtratoTentativa((v) => v + 1)}>{t(lang, 'tentarDeNovo')}</button>
          </div>
        ) : (
          <p className="muted" role="status">{t(lang, 'carregando')}</p>
        )
      ) : pixPendente ? (
        <div>
          <p>
            {t(lang, 'saldoRestante')}: <strong>{BRL(pixPendente.saldoRestante)}</strong> ·{' '}
            {t(lang, 'expiraEm')} <Timer fimIso={pixPendente.pixExpiraEm} />
          </p>
          <div className="pix-qr">
            {imagemPixCheckout ? (
              <img src={`data:image/png;base64,${imagemPixCheckout}`} alt="QR Code PIX" />
            ) : qrCheckout ? (
              <img src={qrCheckout} alt="QR Code PIX" />
            ) : (
              <p className="muted">Gerando QR Code…</p>
            )}
            <div style={{ flex: 1, minWidth: 220 }}>
              <div className="pix-box">{codigoPixCheckout}</div>
              <div className="linha">
                <button type="button" className="btn btn-outline btn-sm" onClick={copiarPixCheckout}>
                  {copiado ? t(lang, 'copiado') : `${t(lang, 'copiar')} código`}
                </button>
                <button type="button" className="btn btn-gold" onClick={() => verificarPixCheckout(true)} disabled={verificando || carregando}>
                  {verificando ? t(lang, 'pixVerificando') : t(lang, 'pixJaPaguei')}
                </button>
              </div>
              <p className="muted" style={{ marginTop: '.5rem' }}>{t(lang, 'pixNotaReal')}</p>
            </div>
          </div>
          {erro && <p className="msg erro">{erro}</p>}
          <p style={{ marginTop: '1rem' }}>
            <a href="#" onClick={(e) => { e.preventDefault(); setPixPendente(null); }}>{t(lang, 'fechar')}</a>
          </p>
        </div>
      ) : (
        <form onSubmit={enviar}>
          <table className="tabela">
            <tbody>
              <tr><td>{t(lang, 'diarias')}</td><td>{BRL(extrato.totalDiarias)}</td></tr>
              {extrato.descontoPlano > 0 && <tr><td>{t(lang, 'descontoPlano')}</td><td>− {BRL(extrato.descontoPlano)}</td></tr>}
              {extrato.descontoPontos > 0 && <tr><td>{t(lang, 'descontoPontos')}</td><td>− {BRL(extrato.descontoPontos)}</td></tr>}
              {(extrato.descontoCupom ?? 0) > 0 && <tr><td>{t(lang, 'descontoCupom')} ({extrato.cupomCodigo})</td><td>− {BRL(extrato.descontoCupom)}</td></tr>}
              {(extrato.totalAdicionais ?? 0) > 0 && <tr><td>{t(lang, 'adicionais')}</td><td>{BRL(extrato.totalAdicionais)}</td></tr>}
              <tr><td>Consumos</td><td>{BRL(extrato.totalConsumos)}</td></tr>
              <tr><td>{t(lang, 'taxaServico')}</td><td>{BRL(extrato.taxaServico)}</td></tr>
              {(extrato.creditoAlteracao ?? 0) > 0 && <tr><td>{t(lang, 'creditoAlteracao')}</td><td>− {BRL(extrato.creditoAlteracao)}</td></tr>}
              <tr><td><strong>{t(lang, 'totalGeral')}</strong></td><td><strong>{BRL(extrato.totalGeral)}</strong></td></tr>
              <tr><td>{t(lang, 'valorPago')}</td><td>{BRL(extrato.valorPago)}</td></tr>
              <tr><td><strong>{t(lang, 'saldoRestante')}</strong></td><td><strong>{BRL(extrato.saldoRestante)}</strong></td></tr>
            </tbody>
          </table>
          {(extrato.consumos ?? []).length > 0 && (
            <div style={{ marginTop: '.8rem' }}>
              {(extrato.consumos ?? []).map((c, i) => (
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
                <option value="CARTAO">{demonstracao ? 'Cartão (demonstração)' : 'Cartão'}</option>
                <option value="PIX">{demonstracao ? 'PIX (demonstração)' : 'PIX'}</option>
              </select>
            </Campo>
            {meio === 'CARTAO' && extrato.saldoRestante > 0 && (
              <>
                <Campo label={demonstracao ? 'Número do cartão (teste)' : t(lang, 'cartaoNumero')}>
                  <input
                    inputMode="numeric" placeholder="4111 1111 1111 1111" maxLength={19}
                    value={formatarNumeroCartao(num)}
                    onChange={(e) => setNum(e.target.value.replace(/\D/g, '').slice(0, detectarBandeira(e.target.value) === 'amex' ? 15 : 16))}
                    autoComplete="cc-number"
                  />
                </Campo>
                <Campo label={t(lang, 'cartaoTitular')}>
                  <input
                    value={titular}
                    onChange={(e) => setTitular(e.target.value)}
                    placeholder={t(lang, 'cartaoTitularPlaceholder')}
                    autoComplete="cc-name"
                  />
                </Campo>
                <div className="campo-row">
                  <Campo label={t(lang, 'cartaoValidade')}>
                    <input
                      value={formatarValidade(validade)}
                      onChange={(e) => setValidade(e.target.value.replace(/\D/g, '').slice(0, 4))}
                      placeholder="12/28" maxLength={5} inputMode="numeric" autoComplete="cc-exp"
                    />
                  </Campo>
                  <Campo label={t(lang, 'cartaoCvv')}>
                    <input
                      value={cvv}
                      onChange={(e) => setCvv(e.target.value.replace(/\D/g, '').slice(0, detectarBandeira(num) === 'amex' ? 4 : 3))}
                      placeholder="123" maxLength={4} inputMode="numeric" autoComplete="cc-csc"
                    />
                  </Campo>
                </div>
              </>
            )}
            <label style={{ display: 'flex', gap: '.5rem', alignItems: 'center', margin: '.5rem 0' }}>
              <input type="checkbox" checked={late} onChange={(e) => setLate(e.target.checked)} />
              {t(lang, 'lateCheckout')} (saída após o horário — 50% da diária)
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
