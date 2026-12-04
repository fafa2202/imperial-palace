// Teste de classificação da assistente — roda em Node puro (sem React/API).
// Compilar: frontend/node_modules/.bin/tsc src/assistenteIntencao.ts src/assistenteIntencao.test.ts --outDir /tmp/intencao-teste --module commonjs --target es2020 --skipLibCheck
// Rodar: node /tmp/intencao-teste/assistenteIntencao.test.js
import { detectarIntencao, ehPedidoReserva } from './assistenteIntencao';

let pass = 0;
let fail = 0;
function check(nome: string, obtido: unknown, esperado: unknown): void {
  if (obtido === esperado) {
    pass++;
    console.log(`ok - ${nome}`);
  } else {
    fail++;
    console.log(`FALHOU - ${nome}: esperado ${JSON.stringify(esperado)}, obtido ${JSON.stringify(obtido)}`);
  }
}

const ITENS: { item: string }[] = [];
const intencao = (s: string) => detectarIntencao(s, ITENS);

// Pergunta de liberação — tem que ser 'quartoLivre' e NÃO pedido de reserva.
check('PT vai ser liberado', intencao('quando o quarto 404 vai ser liberado?'), 'quartoLivre');
check('PT vai ser liberado nao e reserva', ehPedidoReserva('quando o quarto 404 vai ser liberado?'), false);
check('PT fica livre', intencao('quando o quarto 402 fica livre?'), 'quartoLivre');
check('PT desocupa', intencao('quando o quarto 404 desocupa?'), 'quartoLivre');
check('PT vai ficar livre', intencao('quando o quarto 404 vai ficar livre?'), 'quartoLivre');
check('PT quando libera', intencao('quando libera o quarto 404?'), 'quartoLivre');
check('EN will be free', intencao('when will room 404 be free?'), 'quartoLivre');
check('EN is free', intencao('when is room 404 free?'), 'quartoLivre');
check('EN become free', intencao('when does room 404 become free?'), 'quartoLivre');
check('ES se libera', intencao('¿cuando se libera la habitacion 404?'), 'quartoLivre');
check('ES queda libre', intencao('¿cuando queda libre la habitacion 404?'), 'quartoLivre');
check('FR sera-t-elle libre', intencao('quand la chambre 404 sera-t-elle libre?'), 'quartoLivre');
check('FR sera libre', intencao('quand est-ce que la chambre 404 sera libre?'), 'quartoLivre');
check('DE wird frei', intencao('wann wird zimmer 404 frei?'), 'quartoLivre');
check('DE ist frei', intencao('wann ist zimmer 404 frei?'), 'quartoLivre');

// Falso positivo: pergunta sobre a chave, sem quarto — tem que ser 'checkin'.
check('chave liberada nao e quartoLivre', intencao('quando a chave é liberada?'), 'checkin');

// Pedido de reserva — continua 'reservar' e ehPedidoReserva true.
check('reserva o 404 pra mim', intencao('reserva o 404 pra mim'), 'reservar');
check('reserva o 404 pra mim e reserva', ehPedidoReserva('reserva o 404 pra mim'), true);
check('quero reservar o 404', intencao('quero reservar o 404'), 'reservar');
check('quero reservar o 404 e reserva', ehPedidoReserva('quero reservar o 404'), true);
check('reserva o 402 pra mim', intencao('reserva o 402 pra mim'), 'reservar');
check('reserva o 402 pra mim e reserva', ehPedidoReserva('reserva o 402 pra mim'), true);

// Regressão: perguntas antigas de quarto livre continuam funcionando.
check('PT proxima data livre', intencao('qual a próxima data livre do quarto 402?'), 'quartoLivre');
check('PT disponivel a partir', intencao('o quarto 402 está disponível a partir de quando?'), 'quartoLivre');
check('PT quando fica livre sem numero', intencao('quando fica livre?'), 'quartoLivre');

console.log(`\n${pass} passaram, ${fail} falharam`);
if (fail > 0) throw new Error(`${fail} assercao(oes) falharam`);
