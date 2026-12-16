# Avisos — Imperial Palace

## Demonstração, não produção

Tudo neste repositório é demonstração. O pagamento é simulado: o cartão de
exemplo `4111 1111 1111 1111` sempre aprova, o PIX é um QR Code de exemplo
que nenhum aplicativo de banco reconhece e nenhum valor é cobrado de
verdade.

## Login por cargo, não por pessoa

A senha da equipe é única e compartilhada (`imperial123`): qualquer pessoa
com ela abre o painel de qualquer cargo. Não use este login em produção.
Para login de verdade falta: senha por pessoa, sessão com expiração e tela
de troca de senha.

## Repositório público

Este repositório é público: qualquer pessoa com o link vê o código e esta
documentação, incluindo a senha de demonstração acima. Nunca coloque aqui
senhas reais, tokens de pagamento nem dados de hóspedes. Para guardar
qualquer dado sensível, deixe o repositório privado antes.

## Pagamento real

O pagamento de demonstração é o padrão. Os provedores reais (Asaas —
PIX + cartão — e Mercado Pago) vêm desligados e só ligam por variável de
ambiente: `PAYMENT_PROVIDER=asaas` com `ASAAS_API_KEY`,
`ASAAS_SANDBOX=true` (sandbox primeiro, sempre; produção só com os
documentos da conta aprovados, e nunca testar com a chave de produção)
e `ASAAS_WEBHOOK_TOKEN`; ou `PAYMENT_PROVIDER=mercadopago` com
`MP_ACCESS_TOKEN`. Nunca cole chave/token no código nem em arquivo do
repositório. O passo a passo está no [`README.md`](../README.md)
("Pagamento real via Asaas" e "Ativar o pagamento real") e o resumo em
[`../COMO-RODAR.md`](../COMO-RODAR.md).

## O que não está neste repositório

- O código do site ao vivo (TypeScript + SQLite) — ele vive no aplicativo
  do Muse, não em arquivos soltos. Aqui está a versão Java + React.
- As fotos e os vídeos — nesta versão eles VÊM junto e são versionados
  de propósito (`frontend/public/media/`: 26 fotos `.jpg` e 10 vídeos
  `.mp4`, ~28 MB; `frontend/public/fonts/`: 6 `.woff2`). Clone/download
  sem binários abre o site sem fotos e vídeos. Lixo de geração
  (`media-generation-*.json`, `.thumbnails/`) fica fora do Git.
- Banco de dados com dados reais — o banco é criado na primeira execução,
  com 24 quartos, as 32 contas da equipe e o painel padrão.

## Para rodar

- Depois de baixar, rode `chmod +x mvnw` (o GitHub não guarda a permissão
  de execução do arquivo) ou use `sh ./mvnw spring-boot:run`.
- O frontend compilado (`src/main/resources/static/`) é versionado, então
  dá para rodar só com `./mvnw spring-boot:run`. Para recompilar ou mexer
  no frontend é preciso Node 20.19+ ou 22.12+ (Vite 8):
  `cd frontend && npm install && npm run build`. Para desenvolver com
  recarregamento: backend com `SERVER_PORT=8081` num terminal e
  `npm run dev` no outro (proxy `/api` → 8081, abre em
  http://localhost:5173).

## Banco de dados

Backup/restauração do H2 (`data/imperial-palace.mv.db`, fora do Git) e o
risco do `ddl-auto=update` sem migrations versionadas:
[`BANCO-DE-DADOS.md`](BANCO-DE-DADOS.md).

## Testes

`./mvnw test` — **211 testes** (contagem de 16 dez 2026), banco H2 em
memória, sem tocar no `data/` de uso normal. O CI
(`.github/workflows/ci.yml`) compila o frontend e roda os testes a cada
push/PR. Teste clicando nas telas num navegador de verdade continua sendo
manual — build e API verdes não provam a tela.
