# Imperial Palace — Hotel & Resort

Site do hotel Imperial Palace: o hóspede escolhe o quarto exato no mapa,
paga, recebe a chave digital e acompanha a estadia ao vivo — e a equipe
gerencia tudo em painéis próprios por cargo.

## O que o site faz

- **Reserva no mapa** — o hóspede escolhe o quarto exato (ex.: 402, com vista
  para a piscina). Quarto ocupado mostra o aviso no mapa; conflito sugere o
  quarto equivalente (402 → 405).
- **Trava de 15 minutos e PIX de 30 minutos** — reserva segurada enquanto
  paga; PIX não pago cancela sozinho e libera o quarto.
- **Chave digital** — liberada às 11h do dia da chegada, depois do pagamento
  e do check-in online.
- **Check-in online e check-out digital** — com extrato ao vivo, recibo,
  late check-out e avaliação.
- **Clube Imperial** — 1 ponto por R$ 1 gasto, com níveis Bronze, Prata,
  Ouro e Diamante.
- **Planos** — Essencial, Plus e Premium, com descontos na reserva e no
  extrato.
- **Assistente virtual** — a recepcionista do hotel no canto da tela,
  respondendo com os dados reais do hotel.
- **Painel da equipe** — 32 cargos, cada um vendo só o seu setor.
- **5 idiomas** — português, inglês, espanhol, francês e alemão.

## Tecnologias

Java 21 · Spring Boot 3 · React + Vite + TypeScript · H2 · 50 testes

## Documentação

Tudo separado, cada assunto no seu arquivo:

| Arquivo | O que tem lá dentro |
|---|---|
| [`docs/SOBRE.md`](docs/SOBRE.md) | Sobre o projeto, as duas versões do site e anotações |
| [`docs/ACESSOS.md`](docs/ACESSOS.md) | Logins da equipe e da demonstração |
| [`docs/AVISOS.md`](docs/AVISOS.md) | Avisos importantes |
| [`docs/MANUAL.md`](docs/MANUAL.md) | Manual técnico da versão Java + React |
| [`docs/ESPECIFICACAO.md`](docs/ESPECIFICACAO.md) | Especificação original do projeto |

## Status

Versão Java + React entregue em novembro de 2026, com fluxo completo
testado (reserva, PIX, check-in, pontos e check-out). Em 1º de dezembro de
2026 o site completo foi atualizado (v3): 50 testes passando, galeria com
13 fotos e 4 vídeos incluída no repositório, e dados de demonstração em
português. O site ao vivo (TypeScript + SQLite) continua sendo a versão
usada no dia a dia.
