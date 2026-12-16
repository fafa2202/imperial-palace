# Imperial Palace — Especificação do site (Java + prévia navegável)

> **Documento histórico (12 nov 2026)** — é a especificação original, não
> o estado atual. Para rodar e para o que existe hoje, veja
> [`../README.md`](../README.md) e [`../COMO-RODAR.md`](../COMO-RODAR.md).
> Em especial, a "decisão pendente" de pagamento abaixo já foi resolvida:
> Asaas (PIX + cartão, sandbox primeiro) é o provedor real, com Mercado
> Pago como alternativa — variáveis e avisos no README.

Data: 2026-11-12
Origem: quadros do time (13 imagens no chat principal + 10 imagens neste chat), referência visual Royal Haven, pedido de Fabiano: site em Java, sem cara de IA, bonito, animado, interativo, web + mobile, pagamento real, nada inventado.

## Identidade
- Nome: Imperial Palace
- Estilo de referência: Royal Haven — verde-escuro profundo (#0E2A26 / #123B34), dourado suave (#C9A86A), creme (#F7F3EC), serifada elegante para títulos, sans limpa para texto.
- Tom: luxo calmo, foto grande de verdade (piscina ao pôr do sol, montanhas), nada de gradiente genérico, emoji ou ilustração de IA.
- Diária de referência do quadro: R$ 500. Ocupação-alvo 80%, RevPAR R$ 400, 50 funcionários.

## Estrutura (abas próprias, como Fabiano pediu no chat principal)
1. Início — hero tela cheia, barra de reserva sobre a foto, diferenciais, depoimentos
2. Quartos — cartões com foto, metragem, cama, vista, preço; clique abre modal
3. Experiências — piscina, spa, gastronomia, praia/academia
4. Área do hóspede — extrato ao vivo, ficar mais dias, chave digital
5. Painel da equipe — recepção / camareira / mensageiro (perfis separados)

## Animações e interação (sem ser entediante)
- Hero com zoom lento, textos em cascata ao carregar
- Seções reveladas ao rolar, cartões que levantam no hover
- Modal de quarto com mapa do andar (não sai da página)
- Cronômetro da trava pulsando no último minuto
- Tudo responsivo: mobile primeiro, menu compacto, modal em tela cheia no celular

## Regras do sistema (dos quadros — não inventar outras)
- Mapa do andar: hóspede escolhe o quarto exato, ex.: 402 com vista para a piscina, em vez de cair num "Quarto Casal" qualquer.
- Trava de 15 minutos: ao escolher o quarto sem pagar, o sistema segura por 15 min.
- PIX 30 minutos: gerou PIX e não pagou em 30 min, cancela sozinho e devolve o quarto.
- Conflito de quarto: está no 402 e quer ficar +2 dias, mas o 402 está ocupado amanhã → avisar "O 402 está ocupado amanhã. Quer mudar para o 405?" — nunca dar erro seco.
- Trava de calote: cartão recusado ou PIX pendente → bloqueia check-in e a porta não abre até regularizar pelo app ou na recepção.
- Cartão pré-autorizado: no check-in, bloquear valor no limite como garantia; descontar de verdade só na saída.
- Canais: app, site, agência de viagens, telefone. Quem indica ganha 10% de comissão.
- Chave digital: liberada às 11h no celular após pagamento confirmado.
- Extrato ao vivo (Live Folio): consumo lança na hora, ex.: água do frigobar às 22h → "Água - R$ 8,00" às 22h01.
- Ficar mais dias pelo app: cobra no cartão salvo e renova a chave sozinho.
- Gatilhos automáticos:
  - Pagou check-out no app → avisa camareira: "O quarto 402 foi pago e está vazio, pode ir limpar!"
  - Trocou de quarto 402 → 405 → avisa mensageiro: "Vá ao quarto 402 às 11h ajudar a levar as malas para o 405".
- Perfis:
  - Hóspede: escolhe quarto, paga, vê extrato, pede ficar mais dias.
  - Recepção: painel geral no computador — quem pagou fica verde, quem deve fica vermelho; no balcão, só quem deu problema.
  - Camareira: sem acesso a valores financeiros; só recebe alerta após pagamento do check-out.

## Quartos (base para o modal + mapa)
- Deluxe Room — King Bed, 2 hóspedes, 32 m²
- Ocean View Suite — King Bed, 2 hóspedes, 45 m², vista piscina/mar
- Presidential Villa — King Bed, 4 hóspedes, 120 m²
- Quarto 402 — exemplo canônico do mapa, vista para a piscina; 405 como alternativa de conflito.

## Pagamento real — decisão pendente de Fabiano (2026-11-12)
Opções apresentadas:
1. Mercado Pago — PIX + cartão (recomendado no Brasil)
2. Stripe — cartão internacional
3. Os dois

Regras de implementação (válidas para qualquer provedor escolhido):
- Nenhum dado de cartão passa pelo servidor do hotel. Cartão é tokenizado no front (MercadoPago.js / Stripe.js).
- Backend Java (Spring Boot) cria a cobrança/preferência e recebe a confirmação por webhook. Só após confirmação o sistema libera chave digital e marca verde no painel da recepção.
- PIX: QR Code dinâmico + copia-e-cola, expiração em 30 min conforme regra do quadro (o padrão do Mercado Pago é 24h, aqui será sobrescrito para 30 min via date_of_expiration).
- Sem chave real, o site roda em modo teste/sandbox, com aviso visível de "pagamento de teste". Não simular cobrança real.
- Para ativar de verdade, Fabiano precisa de: conta Negócio no Mercado Pago (CNPJ do hotel, chave PIX cadastrada) e/ou conta Stripe, e colar o Access Token / chave secreta em variável de ambiente — nunca no código nem no chat.

## Projeto Java previsto
- Spring Boot 3, Java 21, Maven
- Módulos: rooms (quartos + mapa), bookings (reserva + trava 15 min), payments (PIX/cartão + webhook), guests (extrato ao vivo), staff (painel por perfil), keys (chave digital)
- Banco: H2 para teste local, Postgres para produção (config por variável de ambiente)
- Endpoints principais: POST /api/reservas (cria + trava), POST /api/pagamentos (cria cobrança), POST /api/webhooks/mercadopago (confirmação), GET /api/hospede/{id}/extrato, POST /api/hospede/{id}/ficar-mais-dias

## Fontes de referência pesquisadas em 2026-11-12
- Luxury hotel design: hero com foto real, frase clara e um só CTA de reserva; quartos com foto, tamanho, cama, vista e preço; navegação simples (Rooms, Dining, Experiences, Offers, Location, Book).
- Mercado Pago: Checkout Pro (página pronta hospedada, PIX, cartão, boleto) vs Checkout Transparente (API, tela própria, tokenização no front); SDK oficial para Java.

## Pendências
- [ ] Fabiano escolher provedor de pagamento (Mercado Pago / Stripe / os dois)
- [ ] Fabiano mandar as regras adicionais que disse que vai passar
- [ ] Só então: editar o artefato site-do-hotel para o visual Royal Haven + entregar o projeto Java
