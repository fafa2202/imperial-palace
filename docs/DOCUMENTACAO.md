# Documentação — Imperial Palace

> Documentação do site do hotel Imperial Palace, escrita em 27 de novembro de 2026.
> O `README.md` da raiz é o manual da versão Java + React (como rodar, regras,
> logins e endpoints). Este arquivo explica o projeto como um todo: as duas
> versões do site, o que tem (e o que não tem) neste repositório, os avisos
> importantes e as anotações das decisões.

## O que é o Imperial Palace

Site do hotel Imperial Palace, feito a partir dos quadros do time (regras de
reserva, pagamento, check-in/out, painel da equipe). O hóspede resolve tudo
pelo celular: escolhe o quarto exato no mapa (ex.: o 402, com vista para a
piscina), paga, recebe a chave digital e acompanha cada gasto no extrato ao
vivo. A equipe tem painel próprio por cargo.

## As duas versões do site

| Versão | Onde está | Linguagens | Banco |
|---|---|---|---|
| **Sistema (ao vivo)** | Aplicativo no Muse (não está neste repositório) | TypeScript + React | SQLite |
| **Java + React (este repositório)** | Todo o código está aqui | Java 21 + Spring Boot no servidor, TypeScript + React na tela | H2 em arquivo |

As duas têm o mesmo visual (verde-escuro e dourado, foto da piscina ao pôr
do sol) e as mesmas regras. O site ao vivo é o que o Fabiano usa e testa; a
versão Java é a versão em código aberto, para rodar em qualquer computador
com Java 21.

## O que tem neste repositório

- `pom.xml`, `mvnw`, `src/main/java/...` — backend Spring Boot: reservas,
  trava de 15 min, PIX de 30 min, chave digital às 11h, check-in/out
  digital, planos, Clube Imperial, painel da equipe (ver `README.md`).
- `frontend/` — React + Vite + TypeScript: mapa de quartos, pagamento em
  abas, "Minha estadia" em 7 abas, galeria, assistente virtual e painel
  administrativo, em 5 idiomas (PT/EN/ES/FR/DE).
- `src/test/` — 46 testes das regras dos quadros (trava, PIX, conflito
  402 → 405, CPF, pontos, login por cargo).
- `docs/ESPECIFICACAO.md` — especificação original do projeto (12 de
  novembro de 2026): identidade visual, estrutura e regras dos quadros.

## O que NÃO tem neste repositório

- **O código do Sistema ao vivo** (TypeScript + SQLite) — ele vive no
  aplicativo do Muse, não em arquivos soltos. A versão Java aqui é a
  referência em código.
- **Fotos e vídeos da galeria** (piscina, spa, suíte, restaurante) — são
  arquivos grandes e não foram enviados neste primeiro envio. O site
  compila e roda sem eles; a galeria mostra as fotos quando os arquivos
  estiverem em `frontend/public/media/`.
- **Banco de dados com dados reais** — o banco (`./data/`) é criado na
  primeira execução, com 24 quartos, as 32 contas da equipe e o painel
  padrão. Nenhum dado de hóspede real está aqui.
- **Chaves e tokens de pagamento** — nunca coloque o token do Mercado Pago
  no código; use a variável de ambiente `MP_ACCESS_TOKEN` (ver `README.md`).

## Avisos — leia antes de usar

1. **Tudo aqui é demonstração, não produção.** O pagamento é simulado: o
   cartão de exemplo `4111 1111 1111 1111` sempre aprova, o PIX é um QR
   Code de exemplo que nenhum banco reconhece e nenhum valor é cobrado.
2. **Login por cargo, não por pessoa.** A senha da equipe é única e
   compartilhada (`imperial123`): qualquer pessoa com ela abre o painel de
   qualquer cargo. Não use este login em produção. Para login de verdade
   falta: senha por pessoa, sessão com expiração e tela de troca de senha
   (detalhes no fim do `README.md`).
3. **Nunca suba o token do Mercado Pago** nem senhas reais para o GitHub.
   O repositório foi criado **público**: qualquer pessoa com o link vê o
   código e esta documentação. Se for colocar dados sensíveis, deixe o
   repositório privado antes.
4. **Depois de baixar, rode `chmod +x mvnw`** (o GitHub não guarda a
   permissão de execução do arquivo). Ou rode com `sh ./mvnw spring-boot:run`.
5. **O frontend precisa ser compilado antes da primeira execução**
   (`cd frontend && npm install && npm run build`) — sem isso o Spring
   Boot sobe sem as telas.

## Anotações

- **Quarto 402 → 405:** quando o 402 está ocupado e o hóspede quer ficar
  mais dias, o sistema sugere o 405 (mesma categoria, mesmo andar) — nunca
  um erro seco. É a regra mais pedida nos quadros.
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
  livres, preços, regras, pontos). No Sistema ao vivo ela aparece sem
  fundo, recortada; nesta versão Java a foto dela é
  `frontend/public/assistente.png` (não incluída neste envio — ver acima).
- **Galeria (versão Java):** só as 13 fotos — os 4 vídeos da versão ao
  vivo não foram reproduzidos aqui.
- **Planos:** conta nova começa **sem plano**. Essencial é grátis (10%
  off), Plus R$ 49/mês (20% off), Premium R$ 99/mês (30% off).
- **Testes ao vivo (24 de novembro de 2026):** fluxo completo testado no
  servidor — cadastro, reserva do 402 por R$ 1.716, PIX, check-in com CPF
  (+1.716 pontos, Bronze → Prata), check-out com recibo e login
  `gerente.geral`. O frontend desta versão não foi testado clicando nas
  telas num navegador de verdade, só o build e a API.

## Como rodar (resumo)

```bash
cd frontend && npm install && npm run build && cd ..
./mvnw spring-boot:run
# abrir http://localhost:8080
```

Pré-requisitos: Java 21 e Node.js 18+. Detalhes, fluxo de apresentação e
todos os endpoints estão no `README.md` da raiz.

## Próximos passos (pendentes)

- [ ] Login por pessoa (senha própria por funcionário) em vez de senha única por cargo.
- [ ] Pagamento real com Mercado Pago (o código já tem o provedor; falta o token e o webhook).
- [ ] Subir as fotos e os vídeos da galeria para `frontend/public/media/`.
- [ ] Testar o frontend desta versão clicando nas telas num navegador de verdade.
