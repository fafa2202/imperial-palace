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

O código já tem o provedor do Mercado Pago pronto, mas ele vem desligado.
Nunca cole o token no código: use a variável de ambiente
`MP_ACCESS_TOKEN`. O passo a passo está em [`MANUAL.md`](MANUAL.md).

## O que não está neste repositório

- O código do site ao vivo (TypeScript + SQLite) — ele vive no aplicativo
  do Muse, não em arquivos soltos. Aqui está a versão Java + React.
- As fotos e os vídeos da galeria — são arquivos grandes e não foram
  enviados. O site roda sem eles; a galeria mostra as mídias quando os
  arquivos estiverem em `frontend/public/media/`.
- Banco de dados com dados reais — o banco é criado na primeira execução,
  com 24 quartos, as 32 contas da equipe e o painel padrão.

## Para rodar

- Depois de baixar, rode `chmod +x mvnw` (o GitHub não guarda a permissão
  de execução do arquivo) ou use `sh ./mvnw spring-boot:run`.
- O frontend precisa ser compilado antes da primeira execução
  (`cd frontend && npm install && npm run build`).

## Testes

O fluxo completo foi testado no servidor em 24 de novembro de 2026
(reserva do 402, PIX, check-in com CPF, pontos e check-out). O frontend
desta versão não foi testado clicando nas telas num navegador de verdade —
só o build e a API.
