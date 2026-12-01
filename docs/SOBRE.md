# Sobre o projeto — Imperial Palace

Site do hotel Imperial Palace, feito a partir dos quadros do time (regras
de reserva, pagamento, check-in/out e painel da equipe). O hóspede resolve
tudo pelo celular: escolhe o quarto exato no mapa (ex.: o 402, com vista
para a piscina), paga, recebe a chave digital e acompanha cada gasto no
extrato ao vivo.

## As duas versões do site

| Versão | Onde está | Linguagens | Banco |
|---|---|---|---|
| **Sistema (ao vivo)** | Aplicativo no Muse (não está neste repositório) | TypeScript + React | SQLite |
| **Java + React (este repositório)** | Todo o código está aqui | Java 21 + Spring Boot no servidor, TypeScript + React na tela | H2 em arquivo |

As duas têm o mesmo visual (verde-escuro e dourado, foto da piscina ao pôr
do sol) e as mesmas regras. O site ao vivo é o que se usa no dia a dia; a
versão Java é a versão em código, para rodar em qualquer computador com
Java 21.

## O que tem neste repositório

- `pom.xml`, `mvnw`, `src/main/java/...` — backend Spring Boot: reservas,
  trava de 15 min, PIX de 30 min, chave digital às 11h, check-in/out
  digital, planos, Clube Imperial e painel da equipe.
- `frontend/` — React + Vite + TypeScript: mapa de quartos, pagamento em
  abas, "Minha estadia" em 7 abas, galeria, assistente virtual e painel
  administrativo, em 5 idiomas (PT/EN/ES/FR/DE).
- `src/test/` — 50 testes das regras dos quadros (trava, PIX, conflito
  402 → 405, CPF, pontos, login por cargo).
- `docs/ESPECIFICACAO.md` — especificação original do projeto (12 de
  novembro de 2026): identidade visual, estrutura e regras dos quadros.

## Anotações

- **Quarto 402 → 405:** quando o 402 está ocupado e o hóspede quer ficar
  mais dias, o sistema sugere o 405 (mesma categoria, mesmo andar) — nunca
  um erro seco.
- **Trava de 15 min / PIX 30 min:** escolher o quarto sem pagar segura o
  quarto por 15 min; o PIX não pago em 30 min cancela sozinho e libera o
  quarto.
- **Chave digital:** só libera depois do pagamento **e** do check-in
  online, às 11h do dia da chegada.
- **Clube Imperial:** 1 ponto por R$ 1 gasto, creditado no check-in online
  sobre o valor pago. Ex.: 402 × 2 noites = R$ 1.716 → +1.716 pontos
  (Bronze → Prata). 1.000 pontos = R$ 50 de desconto.
- **Assistente virtual:** a recepcionista de blazer rosa fica no canto
  inferior direito do site e responde com os dados reais do hotel (quartos
  livres, preços, regras, pontos). No site ao vivo ela aparece sem fundo,
  recortada.
- **Galeria:** 13 fotos e 4 vídeos, incluídos no repositório em
  `frontend/public/media/`.
- **Planos:** conta nova começa **sem plano**. Essencial é grátis (10%
  off), Plus R$ 49/mês (20% off), Premium R$ 99/mês (30% off).

## Próximos passos

- [ ] Login por pessoa (senha própria por funcionário) em vez de senha única por cargo.
- [ ] Pagamento real com Mercado Pago (o código já tem o provedor; falta o token e o webhook).
- [x] Subir as fotos e os vídeos da galeria para `frontend/public/media/` (feito em 1º de dezembro de 2026).
- [ ] Testar o frontend desta versão clicando nas telas num navegador de verdade.
