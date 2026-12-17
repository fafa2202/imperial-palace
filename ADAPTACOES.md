# ADAPTAÇÕES — Imperial Palace v3 (download)

Este projeto é o site do hotel Imperial Palace para rodar localmente com
Java 21 + Spring Boot + React. O visual segue o site ao vivo
(`imperial-palace-sistema`, v33) conforme a especificação
`SISTEMA-SPEC.md` (escrita a partir da inspeção do artefato e do snapshot
aria da home de 2026-11-26 18:36) e o diagnóstico de inspeção de
2026-12-01. Nada aqui foi inventado: textos, ordem das seções, preços e
regras de negócio vêm dessas referências.

## 1. Por que isto NÃO é uma cópia byte a byte do código ao vivo

A cópia literal do código-fonte do artefato ao vivo **não é possível
pelas ferramentas disponíveis**:

- `artifact.inspect` devolve diagnóstico + inventário de arquivos, não o
  texto do código-fonte. Não existe ferramenta de exportação do código
  do artefato.
- Ler ou copiar arquivos sob `~/workspace/ts-spaces/*`,
  `~/workspace/space_data/*` e `~/workspace/space-versions/*` é proibido
  (instrução do runtime e `SISTEMA-SPEC.md` §1.4) — o rebuild deve ser
  feito a partir da especificação apenas.

Por isso a v3 é a reconstrução mais fiel que as referências permitem:
os textos da home são literais do snapshot aria, a ordem das seções, os
preços, as regras e os comportamentos seguem a especificação, e as
divergências encontradas na auditoria da v2 foram corrigidas (ver §4).
O que não pôde ser copiado está listado em §5 — só o Fabiano, olhando
na tela dele, pode confirmar se está igual ao original.

## 2. Camada de dados (única adaptação estrutural)

O site ao vivo usa ações de servidor Hatch + SQLite. Aqui o frontend
fala com a API REST Java (`HotelController`, `src/main/java/.../web/`),
através de `frontend/src/api.ts` (header `X-Auth-Token`, sessão em
localStorage na chave `imperial-sessao`). Nenhum código visual foi
alterado por causa disso: componentes, CSS, textos e ordem das seções
são os do site ao vivo conforme a especificação.

- Login por cargo (`<slug>@imperialpalace.com`, senha de demonstração
  `imperial123`, hash BCrypt no banco) e cadastro de hóspede com modal
  de preferências: iguais ao ao vivo.
- Regras: trava de 15 min, PIX com cancelamento em 30 min, chave
  digital às 11h do check-in, conflito 402→405, Clube Imperial
  (1 ponto por R$ 1, níveis Bronze/Prata/Ouro/Diamante, 1.000 pts =
  R$ 50, combinável com o plano).
- Pagamento de demonstração (cartão 4111… aprova, final 0002 recusa;
  PIX com BR Code real e escaneável, simulado).

## 3. Dados-semente (banco H2 local, criado na primeira execução)

O banco do site ao vivo não pode ser copiado (são os dados reais do
Fabiano). O ZIP semeia dados de demonstração equivalentes aos do
Sistema na auditoria (spec §30): 24 quartos, 7 reservas, 33 usuários
(32 cargos + hóspedes), 23 notificações no formato do Sistema,
12 documentos do painel.

Correções da v3 no seed (o que estava errado na v2):

- Quartos com nomes em PT (`Quarto Deluxe`, `Suíte Vista Piscina`,
  `Suíte Imperial`, `Suíte Família`), descrições literais da spec
  §7.5, capacidades 2/3/4/5 hóspedes e áreas 32/45/68/56 m². Antes:
  nomes em inglês (`Deluxe Room`, `Ocean View Suite`, `Presidential
  Villa`), capacidades erradas (Vista Piscina 2, Família 4) e áreas
  erradas (Imperial 120 m², Família 60 m²).
- Fotos dos quartos são arquivos locais (`media/room-*.jpg`) — antes
  eram URLs do Unsplash (proibido pela spec §31.3).
- 7 reservas semeadas: 401 e 407 ocupados hoje (como no snapshot),
  402 com a reserva fixa de 15/11 a 18/11/2026 (a do site ao vivo —
  selo "RESERVA CHEGA 15/11" no mapa; ver §6), e as demais nos
  andares 3 e 5 (a ocupação desses andares não consta das referências,
  §34.5).
- Sino com 4 não lidas (como no snapshot §4.4): 5 notificações, uma
  marcada como lida.

## 4. Correções do frontend na v3 (auditoria contra a spec)

- Tipos de quarto agora são os nomes de exibição (`Quarto Deluxe`,
  `Suíte Vista Piscina`, `Suíte Imperial`, `Suíte Família`) em
  `ORDEM_TIPOS`, `CAMA_TIPO`, `FOTO_TIPO` e `PANOS` — os botões do
  mapa e os cards mostram os nomes certos.
- Assistente: a resposta sobre o plano Essencial dizia "Wi-Fi premium"
  nos 5 idiomas; corrigido para "Wi-Fi grátis em todo o hotel"
  (texto do plano no site ao vivo).
- Botões dos cards de quarto com rótulos acessíveis iguais aos do
  snapshot (`Tour 360° — Quarto Deluxe`, `Quarto Deluxe — Mapa`).
- Formulário de adicionar quarto no admin com padrão `Quarto Deluxe`.
- Comentário da galeria corrigido: as legendas das 13 fotos são
  descritivas — as legendas exatas não constam das referências
  (§34.4), ao contrário do que o comentário antigo afirmava.

Já estavam certos na v2 e foram mantidos: fontes Playfair + Poppins
embutidas, barra de reserva segmentada, trustbar de 5 itens com
ícones, resort entre mapa e experiências, Planos como tela própria
pelo menu (fora da home), admin claro com 6 abas, logo coroa,
`Minha estadia` com 7 abas, pagamento com 3 abas e timer acima,
galeria em tela cheia (13 fotos + 4 vídeos), assistente recortada
104px/128px com hover.

## 5. O que ainda difere do site ao vivo (honesto)

- **Vídeos de depoimento (3, verticais 9:16):** só existem dentro do
  artefato ao vivo; não há cópia deles no workspace. O carrossel da
  v3 é só texto, com avatar de inicial.
- **Textos dos depoimentos 1/3 (Mariana Costa) e 3/3 (Juliana
  Ferreira):** não constam do snapshot (ambiguidade §34.1); são
  aproximações. Só o 2/3 (Ricardo Almeida) é verbatim do snapshot.
- **Imagem da assistente:** a v3 usa o recorte `assistente.png`
  (retrato) feito na v1; o arquivo original do ao vivo
  (`assistente-cutout.webp`, figura em pé) não está disponível fora
  do artefato.
- **Dados:** demonstração recém-semeada — sem a conta, as reservas,
  os pontos e o extrato reais do Fabiano (que vivem só no servidor
  ao vivo). Qualquer tela logada vai parecer mais vazia que no ao vivo.
- **Legendas das 13 fotos da galeria:** descritivas (§34.4).
- **Contagem regressiva da oferta:** reinicia em 5 dias 12h36 (a
  data-alvo exata não consta das referências, §34.6).
- **Traduções EN/ES/FR/DE:** vêm do i18n da v2 (snapshot de 26/11);
  os textos PT são literais do snapshot aria.
- **Detalhes do admin** (Alertas automáticos, Relatórios, Financeiro)
  além do descrito na spec §26 não constam das referências (§34.8).
- Não testados ao vivo: expiração real do timer de 15 min e do PIX
  de 30 min, liberação da chave às 11h, salvamento completo de
  edições do painel de liderança.
- Primeira compilação precisa de internet (Maven baixa as
  dependências); depois roda offline.

## 6. Correções de 2026-12-01 — mapa, header e hero (prints do Fabiano)

O Fabiano comparou a versão do GitHub com o site ao vivo (prints lado
a lado) e apontou diferenças no mapa do 4º andar, no header e no hero.
O que estava errado e foi corrigido:

**Mapa — tipos de quarto errados no seed.** O seed definia, em todos
os andares, x04 = Quarto Deluxe, x06 = Suíte Imperial e x07 = Quarto
Deluxe. No ao vivo é x04 = Suíte Imperial (R$ 1.250), x06 = Quarto
Deluxe (R$ 500) e x07 = Suíte Imperial (R$ 1.250). Corrigido no seed
(`HotelService.semearQuartos`): 401 Deluxe R$ 500 (ocupado), 402
Vista Piscina R$ 780, 403 Família R$ 950, 404 Imperial R$ 1.250,
405 Vista Piscina R$ 780, 406 Deluxe R$ 500, 407 Imperial R$ 1.250
(ocupado), 408 Vista Piscina R$ 780. Os testes do Clube Imperial que
usavam o 404 como "quarto de R$ 500" passaram a usar o 406.

**Mapa — reserva do 402.** Era dinâmica (hoje+3 → hoje+5), então o
selo dizia "Reserva chega 04/12" e uma estadia de 03/12 a 05/12 caía
no conflito com a caixa "Conflito de datas neste quarto". No ao vivo
a reserva é a fixa de 15/11 a 18/11/2026: selo "RESERVA CHEGA 15/11",
nota sob o mapa com "15/11" (o código substituía o 15/11 literal do
i18n pela data dinâmica — removido) e estadia de 03/12 a 05/12 sem
conflito. O backend agora devolve também `reservaAte` (check-out da
reserva) e o selo mostra a reserva de menor check-in entre as ativas
— sem ela, o selo sumiria depois de 18/11, porque 15/11 já passou.
Consequência honesta: a sugestão 402→405 só dispara para estadias
que se sobrepõem a 15/11–18/11.

**Mapa — quarto ocupado.** Dentro do card aparecia o texto "Quarto
ocupado no momento"; no ao vivo é uma pílula "OCUPADO" com contorno.
A caixa rosa "Quarto ocupado no momento" abaixo do card foi mantida.

**Mapa — faixa da piscina.** A faixa "— PISCINA & JARDINS DESTE
LADO —" estava abaixo da grade; no ao vivo ela fica no topo do
cartão branco do mapa, acima da grade.

**Mapa — cartão de detalhe.** Check-in e check-out eram texto
("Check-in: 03/12 · Check-out: 05/12"); no ao vivo são dois campos
de data (03/12/2026 e 05/12/2026) com ícone de calendário. O total
dizia "Total geral"; no ao vivo é "Total da estadia" (nova chave
`totalEstadiaMapa` — o "Total geral" continua no resumo do pagamento).
A linha da diária dizia "Diária × 2 noite(s)"; no ao vivo é "Diária
× 2 noites" (plural tratado por idioma). A caixa de conflito só
aparece quando as datas escolhidas se sobrepõem de fato a uma
reserva — com o seed novo, 03/12–05/12 não conflita. O cartão do
quarto selecionado pulsava (opacidade 50% no meio do ciclo) e podia
parecer cinza num print; no ao vivo ele é azul-marinho sólido —
a pulsação foi removida.

**Header.** O sino vinha antes do seletor de idioma; no ao vivo a
ordem é: "PT ⌄", sino com selo vermelho 4, "Entrar", "Reservar →".
O seletor "PT ⌄" era uma pílula com borda; no ao vivo é texto puro.
O sino tinha círculo ao redor; no ao vivo é só o ícone do sino com
o selo vermelho.

**Hero.** O kicker "— ESTADIAS DE LUXO · JORNADAS INESQUECÍVEIS" era
branco (cor de destaque); no ao vivo é azul-marinho. O conteúdo
(kicker, título, subtítulo e barra de reserva) era centralizado com
padding lateral grande; no ao vivo fica alinhado à esquerda, com
pouco padding (15px), e a barra de reserva é mais estreita (~900px).
Com a barra mais estreita, o campo "Destino" trunca o texto como no
original ("Imperial Palace — I⌄") — o truncamento é o do original,
não um defeito. O balão da assistente ("Posso ajudar?") aparece no
canto inferior direito do hero, como no original.

## 7. Contraste e legibilidade (dez/2026)

Fabiano mandou um print em que as linhas do cartão do quarto —
"Diária × 2 noites R$ 1.560,00" e "Taxa de serviço (10%) R$ 156,00" —
apareciam em azul bem claro, quase invisível sobre o cartão branco,
e disse que muita letra no site não dava para enxergar. Auditoria
de contraste em todo o frontend (só cores — nenhum texto, valor,
ordem ou layout mudou):

- **`--muted` #687b89 → #54687a** (contraste sobre branco: 4,39 → 5,77).
  Corrige de uma vez todos os textos secundários que usam essa
  variável (33 ocorrências): subtítulos de seção, descrições dos
  quartos, rótulos dos campos de data, legendas do mapa, preços
  antigos, notas de rodapé dos cartões, textos do painel admin e
  do modal de login.
- **`--gold2` #c98a2b → #9c6a12** (contraste sobre branco: 2,94 → 4,68).
  Corrige os textos dourados pequenos: datas das notificações,
  "Voltar ao site" no admin, títulos das sugestões da assistente e
  botões de ação do chat.
- **`.totais` do cartão do quarto:** as linhas "Diária × 2 noites"
  e "Taxa de serviço (10%)" agora têm a cor fixada explicitamente
  em `--ink` (#1f2f3c, contraste 13,72 sobre branco) — são as
  linhas exatas do print do Fabiano.
- **Kicker do hero:** era azul-marinho (`var(--navy)`) sobre o vídeo
  — ilegível nos quadros escuros do pôr do sol. Passou para dourado
  claro #ffd9a0 com sombra (contraste 11,06 sobre azul-marinho).
  Desvio deliberado do original literal (que tem o kicker
  azul-marinho): legibilidade vem primeiro; a versão no Muse já
  usa o mesmo dourado.
- **Selo "Aguardando":** texto branco sobre dourado #e9a13b
  (contraste 2,18) → texto escuro #241a05 (7,86).
- **Trust bar:** subtítulos com peso 300 → 400 (além do `--muted`
  mais escuro).
- **Selo "OCUPADO":** #5b6b78 → #45525d (5,50 → 8,02).
- **Painel admin:** "OCUPAÇÃO AGORA" — textos brancos com
  opacidade .65/.75 → .80/.85.
- **Topo:** subtítulo "HOTELS & RESORTS" e o cargo no chip do
  usuário, de .72/.75 → .85 de opacidade do branco.

Verificado com o projeto rodando e prints do cartão do quarto
(desktop e celular), hero, mapa, planos, rodapé, modal de login e
painel admin — todas as linhas legíveis.

## 8. Fonte dos números — simples, do sistema (01/12/2026)

Pedido do Fabiano: "arrume as fontes dos numeros, para uma fonte
que de para ter um simplicidade em visualizar".

- **Todos os números do site** (preços, totais, números dos quartos,
  datas, estatísticas do painel admin, selos) agora usam a fonte
  simples do sistema do aparelho — `system-ui, -apple-system,
  "Segoe UI", Roboto, "Helvetica Neue", Arial, sans-serif` — sem
  baixar nenhum arquivo novo de fonte.
- **Como foi feito (só CSS, sem mexer em nenhum componente):**
  regras `@font-face` com a mesma família (`Poppins` nos pesos
  300/400/500/600 e `Playfair Display` normal 500–700 e itálico
  500–600, os mesmos pesos das faces originais) mas com
  `unicode-range` só para dígitos e pontuação numérica
  (`0-9 , . % × − + / – — ²`), com `src: local(...)` da pilha do
  sistema. E as faces originais (woff2) ganharam `unicode-range`
  EXCLUINDO esses caracteres — então, para um dígito, só as faces
  do sistema cobrem o caractere e o navegador as usa; as letras
  continuam em Playfair/Poppins. (Detalhe técnico: só o
  `unicode-range` não bastou — na primeira tentativa o navegador
  seguiu usando o woff2 para os dígitos; foi preciso excluir os
  dígitos das faces originais. Confirmado por medição no navegador:
  a largura de "0123456789" em Poppins passou de 118,86 — igual à
  do woff2 puro — para 111,23, igual à da fonte do sistema.)
  Além disso, `body` ganhou `font-variant-numeric: tabular-nums`
  (dígitos alinhados em colunas de preços) e existe a classe
  utilitária `.num` com a mesma pilha.
- **Nada mais mudou:** nenhum texto, valor, ordem, cor ou layout.

## 9. Chat da assistente — igual ao modal original (01/12/2026)

Pedido do Fabiano (prints): o chat da assistente igual à 2ª imagem.

- **Cabeçalho:** foto num pequeno quadro retangular dourado, título
  "Assistente Imperial", subtítulo "Recepcionista virtual · online"
  (antes só "online" com o ponto verde) e DOIS botões à direita:
  atualizar (↺, reinicia a conversa) e fechar (✕). O botão de
  atualizar agora aparece sempre (antes só depois da primeira
  mensagem) e o ponto verde de online passou para o canto da foto.
- **Tela de boas-vindas:** a figura agora fica EM PÉ, de corpo
  inteiro, sobre a saudação — sem o retrato redondo e sem o título
  "Assistente Imperial" embaixo (o original não tem esse título).
- **Saudação (exata):** "Olá! Sou a recepcionista virtual do
  Imperial Palace. Posso te ajudar com quartos livres, preços,
  reservas, check-in, planos e o Clube Imperial. O que você quer
  saber?" — em PT e traduzida nos outros 4 idiomas.
- **Sugestões:** título "TOQUE PARA PERGUNTAR" (antes "PERGUNTAS
  FREQUENTES") e botões em coluna única, de largura total, cada um
  com um círculo dourado com ícone à esquerda. As 6 perguntas são
  as mesmas.
- **Entrada:** placeholder "Escreva sua pergunta…" (antes "Digite
  sua mensagem…").
- **Nada mais mudou:** as respostas continuam com os dados reais do
  hotel, efeito de digitação, bolhas azul-marinho e cartões brancos.
- **A figura de corpo inteiro** (`frontend/public/assistente-corpo-inteiro.png`)
  foi gerada a partir da `assistente.png` (mesma personagem, só de
  cintura para cima): mesmo rosto, cabelo, blazer rosa, gravata de
  cetim, crachá dourado, mãos juntas, saia rosa, pernas e sapatos —
  conferida lado a lado com o print original. O fundo branco da
  geração foi recortado para transparente. **É arquivo binário: não
  vai no push para o GitHub** (a ferramenta só aceita texto) — quem
  clonar o repo precisa copiar esse arquivo para
  `frontend/public/` (ele está no ZIP de mídia) ou o modal volta a
  usar a `assistente.png` de cintura para cima. O botão flutuante no
  canto da tela continua usando a `assistente.png` original.

## 10. Depoimentos em vídeo + 2ª sugestão da assistente (01/12/2026)

- **Depoimentos em vídeo:** a seção "A vantagem Imperial Palace"
  voltou a ter vídeos: o card de texto (aspas, estrelas, avatar com a
  inicial e contador "2 / 3") foi substituído por um carrossel de
  vídeo — o vídeo do hóspede toca sozinho, sem som e em loop; um
  toque pausa e outro retoma (ícone ▶ aparece pausado); abaixo do
  vídeo ficam o texto do depoimento, o nome e a cidade/quarto; setas
  ← → e bolinhas trocam entre os 3 hóspedes (Mariana Costa,
  Ricardo Almeida, Juliana Ferreira). A coluna da esquerda (título,
  texto e os 3 itens numerados) e o card "Reserva protegida, do
  início ao fim" não mudaram.
- **Os vídeos são gravações novas** (10 s, verticais 9:16, sem som),
  criadas em 2026-12-01 a pedido do Fabiano: os hóspedes se gravando
  e mostrando o hotel. NÃO são os vídeos originais do site ao vivo —
  aqueles só existem dentro do artefato ao vivo e não podem ser
  extraídos. Os textos, nomes, cidades e quartos são os mesmos do
  carrossel anterior (o de Ricardo Almeida é verbatim do original).
- **Arquivos binários — não vão no push:** `frontend/public/media/depoimento-mariana.mp4`,
  `depoimento-ricardo.mp4` e `depoimento-juliana.mp4`. Quem clonar o
  repo precisa copiá-los para `frontend/public/media/` (estão no ZIP
  de mídia); sem eles, o carrossel mostra o card de texto antigo
  (avatar com a inicial) em vez do vídeo.
- **2ª sugestão da assistente:** trocada de "Como funciona o
  pagamento?" para "Quais são os preços das diárias?" (PT, e
  traduzida nos outros 4 idiomas). A pergunta agora tem resposta
  própria: a assistente lista as diárias reais por tipo de quarto
  (dados da API), com ação para abrir o mapa. As outras 5 perguntas
  não mudaram.

## 12. Área administrativa — layout estilo dashboard (01/12/2026)

A área da equipe (depois do login de um cargo) foi redesenhada seguindo
o layout do painel "Donezo" que o Fabiano mandou de referência, mas com
as cores do próprio site (azul-marinho e dourado) — nada do verde vivo
da referência.

- **Estrutura (igual à referência):** barra lateral com logo, usuário,
  MENU (as 6 abas, com ícones; a aba ativa tem fundo claro e barra
  dourada à esquerda) e GERAL ("Voltar ao site"), com o cartão escuro
  de ocupação no rodapé; barra do topo com busca, envelope (abre os
  alertas), sino com bolinha de não lidas e o usuário com nome e e-mail;
  título da aba + subtítulo com o botão de ação à direita.
- **Visão geral (dashboard):** 5 cartões de indicadores (o primeiro,
  Ocupação, preenchido em azul-marinho), gráfico de barras "Receita e
  lucro por mês" (dados do painel), cartão "Chegadas de hoje" (próxima
  chegada com quarto e hora, botão "Ver chegadas"), "Suas tarefas" (com
  selo de status), "Equipe" (com avatar de iniciais), rosca de
  "Ocupação agora" (80%, resto hachurado) e cartão escuro com a
  contagem ao vivo até o check-in digital das 11h (botões "Chegadas
  hoje" e "Saídas hoje" abrem a aba de reservas).
- **Nada de dados, regras, permissões ou textos mudou:** os 5
  indicadores continuam editáveis e salvos no banco (testado: editar
  Ocupação para 81% salvou com PUT 200 e voltou a 80%); as 6 abas, o
  lucro, os gráficos, a gestão de quartos e o acesso por cargo (32
  cargos) são os mesmos. Os títulos das abas passaram para o cabeçalho
  da página (os h2 duplicados dentro de cada aba foram removidos).
- **Correção encontrada na verificação:** no gráfico mensal da aba
  Financeiro, os valores (R$ 301.200,00 etc.) vazavam 31 px para cima
  e se sobrepunham ao título do cartão, porque as duas barras de cada
  mês ficam empilhadas e o conteúdo (181 px) não cabia na altura de
  150 px do gráfico. A altura passou para 190 px (só CSS, sem mudar
  nenhum valor).
- **Mobile:** a barra lateral vira uma faixa horizontal rolável (só
  logo e abas), os cartões empilham em 1 coluna e não há rolagem
  horizontal (largura medida: 390 px = viewport).

## 13. Depoimentos — layout original em 3 colunas (01/12/2026)

A seção "A vantagem Imperial Palace" foi refeita para o layout do
original (SISTEMA-SPEC.md §11), conferido na captura de referência:
3 colunas — texto+passos à esquerda, vídeo GRANDE no centro, cartão
de citação + "Reserva protegida" à direita — e as 4 regras embaixo.

- **Centro:** o vídeo do hóspede agora é grande (340 px de largura,
  9:16, autoplay sem som em loop, toque pausa/retoma com ▶) e usa um
  pôster tirado do próprio vídeo, para nunca ficar a tela escura
  enquanto carrega.
- **Direita:** cartão branco de citação com o texto do depoimento, a
  assinatura (círculo com a inicial, nome, cidade/quarto), 5 estrelas
  e a navegação "← 2 / 3 →" (botões "Avaliação anterior" e "Próxima
  avaliação", contador 1/3–3/3, como na spec §11.5). Abaixo, o cartão
  "Reserva protegida, do início ao fim", sem mudança.
- **Embaixo:** as 4 regras continuam como estavam.
- **Leitura da imagem de referência:** a 2ª imagem enviada é uma
  miniatura de 154×88 px, muito pequena para ler os textos. O que dá
  para ver nela — e a spec §11 confirma — é: as setas redondas e o
  contador EXISTEM no original (por isso foram mantidos, com o
  contador numérico "2 / 3" no lugar das bolinhas), e a fileira de
  baixo tem 4 cartões com ícone e texto (as 4 regras da spec §11.8),
  não cartões de hóspedes — a spec diz literalmente que "não há
  cartões de vídeo separados abaixo do bloco". Não foram criados
  cartões de hóspedes na parte de baixo por esse motivo.
- **Arquivos binários — não vão no push:** os 3 pôsteres
  `frontend/public/media/depoimento-mariana-poster.jpg`,
  `depoimento-ricardo-poster.jpg` e `depoimento-juliana-poster.jpg`
  (quadros dos próprios vídeos, extraídos a 1 s). Quem clonar o
  repositório sem o ZIP de mídia vê o vídeo sem pôster (o vídeo toca
  normalmente) e, sem os vídeos, o card de texto antigo.

## 14. Área administrativa — cópia literal do painel Donezo (01/12/2026)

A versão anterior (seção 12, commit `ba8cb46`) foi rejeitada pelo
Fabiano: "completamente errada", "tudo torto". A Visão geral foi
refeita como cópia literal do painel "Donezo" da imagem de
referência, célula por célula — só o conteúdo é do hotel; o layout
é o da imagem.

- **Moldura:** container branco arredondado sobre fundo cinza claro;
  barra lateral branca de 260 px (logo, MENU com as 6 abas, selo de
  alertas, GERAL com "Voltar ao site") e cartão verde-escuro de
  ocupação no rodapé (ocupação real, Diária média e RevPAR); painel
  cinza-claro com raio de 20 px e 8 rem de respiro embaixo, para a
  fileira de baixo rolar livre do botão flutuante da assistente.
- **Topo:** busca com lupa e ⌘F, correio, sino com selo, avatar +
  nome + e-mail completo (antes o e-mail era cortado).
- **Título:** "Painel da Direção" em negrito sem serifa + subtítulo;
  botão verde preenchido "+ Salvar painel" e botão de contorno
  "Reservas".
- **4 cartões de números:** mesma altura e tops alinhados (medido:
  122 px cada, tops iguais), o primeiro verde preenchido com texto
  branco (Ocupação, editável), os outros brancos (Receita editável,
  Reservas = chegadas+saídas de hoje, Check-ins feitos de N chegadas),
  cada um com seta ↗ no canto superior direito.
- **Fileira do meio (3 cartões, mesma altura):** gráfico de receita
  e lucro por mês (barras verdes + verde-claras, selo "% de lucro"
  sobre o maior mês, legenda), Lembretes (próximo check-in real +
  botão verde "Ver chegadas" + tarefas com selo de status) e
  Reservas (5 reservas reais, data curta "30/11 → 02/12", ícone de
  iniciais colorido por status).
- **Fileira de baixo (3 cartões, mesma altura):** Equipe (equipes
  reais com iniciais certas — antes as duas mostravam "ED" — e selo
  de status), rosca de ocupação real (arco verde + trecho hachurado
  para livres, legenda) e contagem regressiva ao vivo para o check-in
  digital das 11h em cartão verde-escuro com redemoinho.
- **Cores:** verde do Donezo como acento principal + verde-escuro
  do site nos cartões escuros; dourado só no logo ("PALACE") e no
  selo âmbar "Check-in pendente"; **nada de azul-marinho** no painel
  (botões, abas, tabelas e gráfico passaram a verde/verde-escuro).
- **Títulos sem serifa** no painel (Poppins negrito); números
  continuam na fonte simples do sistema (seção 8).
- **O que estava torto e como foi corrigido:** a versão anterior
  tinha 5 cartões de indicadores (o primeiro azul-marinho) e uma
  grade única com `align-items:start` — alturas desiguais e bases
  desalinhadas; os rótulos do menu e os nomes de hóspede/tarefa eram
  cortados; os dois avatares da equipe eram "ED" iguais; os cartões
  escuros eram azul-marinho; o botão flutuante da assistente cobria
  os botões do cartão escuro. Agora cada fileira é um grid próprio
  com `align-items:stretch` (alturas iguais por fileira, verificado
  por medição: KPIs 122 px, fileira do meio 440 px, fileira de baixo
  254 px, tops iguais em cada fileira), a lateral foi alargada para
  260 px (rótulos inteiros: "Reservas & movimento", "Alertas
  automáticos"), títulos e subtítulos das linhas quebram em até 2
  linhas em vez de cortar, as iniciais da equipe vêm do nome real
  ("Equipe de recepção" → "R"), e **a assistente some enquanto o
  painel está aberto** (o botão flutuante dela cobria o cartão
  escuro; ela continua em todo o resto do site).
- **Indicadores editáveis (todos os 5):** Ocupação e Receita na
  Visão geral; Diária média, RevPAR, Funcionários e Lucro na aba
  Financeiro (antes só os 3 primeiros eram editáveis e a nota tinha
  sumido da Visão geral; a nota "Os indicadores são editáveis e
  ficam salvos no banco." agora está no Financeiro). Edição
  verificada ao vivo: Ocupação 80% → 81% salvou (toast "Painel
  salvo no banco.", API confirmou "81%") e foi revertida para 80%.
- **Desvios conscientes da imagem:** o gráfico tem 3 meses
  (Jun/Jul/Ago 2026, os únicos meses nos dados) e não 7 barras de
  dias da semana; a equipe tem 2 linhas (as 2 equipes reais) e não
  4; os botões do cartão escuro são "Chegadas hoje"/"Saídas hoje"
  (contagem regressiva, não cronômetro de turno — pausar/parar não
  faz sentido); o cartão de reservas mostra 1 movimento hoje (valor
  real: 1 chegada, 0 saídas).
- **Verificação:** 50 testes do backend passam; frontend compila
  limpo; desktop 1440 px lado a lado com a referência (lateral,
  topo, título, 4 cartões, 3+3 cartões, alinhamento, sem
  sobreposição e sem corte) e celular 390 px sem estouro horizontal
  (docW = winW = 390; menu vira faixa horizontal, cartões
  empilham 2 a 2 e depois 1 a 1). Abas Reservas e Financeiro
  conferidas intactas.
- **Arquivos:** `frontend/src/Admin.tsx`, `frontend/src/App.tsx`
  (assistente some com o painel aberto), `frontend/src/styles.css`
  (bloco `.dz-*` novo substitui o bloco `.dash-*` antigo).

## 15. Experiências fundidas com o resort + reserva de um só quarto (01/12/2026)

Duas correções a pedido do Fabiano, com as imagens de referência que ele
mandou.

**Experiências igual à imagem 2.** O bloco do resort ("Destino em
destaque", vídeo `resort-loop.mp4` em loop) deixou de ser uma seção
própria e foi fundido dentro de `#experiencias`, como coluna esquerda
(`.exp-photo` com o vídeo + overlay com kicker, título, texto, local e
botão "Explorar o resort →"); à direita ficam o título "Experiências do
hotel", o subtítulo e os 4 cartões em grade 2×2. A faixa dos 4 horários
continua embaixo. A foto do card "Spa & Bem-estar" é a da academia
(`gym.jpg`), como na imagem 2. Desvio documentado: na spec (§9) o resort
é uma seção própria, separada de Experiências (§10) — a fusão foi feita
porque o Fabiano pediu a seção exatamente como na imagem 2.
- **Arquivos:** `frontend/src/App.tsx`, `frontend/src/conteudoHotel.ts`
  (foto do card 1), `frontend/src/styles.css` (some o override de 4
  colunas e o bloco `.resort`; `.exp-grid` passa a esticar a coluna
  do vídeo até a altura dos cartões).

**Reserva mostra só o quarto escolhido.** O modal de reserva listava
todos os quartos por andar mesmo com um quarto já selecionado no mapa.
Agora ele mostra SÓ o quarto escolhido no mapa: foto, nome, diária,
datas e o total (diárias + 10% de taxa, mesma conta do cartão de
detalhe do mapa), e depois o pagamento com as abas Resumo, Cartão e
PIX — sem lista de quartos. Sem quarto selecionado, o modal não lista
nada: mostra um botão "Escolher um quarto no mapa". Há um botão
"Trocar de quarto no mapa" ao lado do quarto escolhido. Preços, regras
e datas não mudaram; a sugestão de troca em caso de conflito (402→405)
continua funcionando e troca o quarto exibido. Verificação canônica:
402, 2 noites × R$ 780,00 + 10% = R$ 1.716,00.
- **Arquivos:** `frontend/src/Booking.tsx`, `frontend/src/App.tsx`
  (nova prop `onAbrirMapa`), `frontend/src/styles.css` (`.reserva-quarto`).

## 16. Reserva pela conversa com a assistente (01/12/2026)

A pedido do Fabiano ("quando eu pedir algo pra ia tipo: quero que voce
faça a hospedagem do quarto X pra mim, ela vai fazer e vai me pedindo as
informaçoes"), a assistente do canto inferior direito agora faz a reserva
conversando, sem jogar o hóspede para outro lugar: pede as datas, a
quantidade de pessoas, o nome e o CPF ou passaporte (validado: CPF com
dígitos verificadores, passaporte com 6 a 20 letras e números), mostra o
resumo para confirmar (quarto, datas, noites, diária, taxa de 10%, total
e os pontos do Clube Imperial) e pergunta como pagar (cartão ou PIX) —
aí trava o quarto por 15 minutos e abre o pagamento (abas Resumo, Cartão,
PIX) daquele quarto. Depois do pagamento, ela confirma no chat o código
da reserva, a chave digital às 11h e os pontos. Ela lembra o que o
hóspede já disse (não pergunta o quarto nem as datas de novo), aceita
datas em vários formatos (03/12, 03.12., 3 de dezembro, December 3,
hoje/amanhã e equivalentes em EN/ES/FR/DE) e funciona nas 5 línguas do
site, com botões de resposta rápida (Sim / Não / Cartão / PIX / o quarto
sugerido).

Disponibilidade conferida de verdade: novo endpoint
`GET /api/reservas/disponibilidade?quarto=&checkin=&checkout=` usa a
mesma regra da criação de reserva (todas as reservas ativas) e devolve
o alternativo (mesmo padrão e vista primeiro, ex.: 402 ocupado sugere o
405). Antes, a conferência usava só a janela do mapa (`reservaChega`/
`reservaAte`, que expõe só a reserva de menor check-in do quarto), então
um quarto ocupado por uma reserva posterior passava como livre e o
conflito só aparecia na hora de travar — agora a sugestão do 405 já vem
logo depois das datas. Se o servidor ainda recusar na trava (409), a
assistente oferece o quarto sugerido na hora, do mesmo jeito. O documento
informado no chat fica guardado na reserva (`POST /api/reservas` aceita
`documento`/`documentoTipo`, validados com o mesmo `CpfValidator` do
check-in) e o check-in online já abre com ele preenchido. A criação da
reserva, a trava de 15 minutos, o pagamento e os pontos são os mesmos da
reserva pelo mapa — nada foi reinventado. As 6 sugestões e as demais
respostas da assistente continuam iguais. Verificação: conversa completa
ao vivo (402, 2 noites × R$ 780,00 + 10% = R$ 1.716,00, CPF válido,
pagamento com o cartão de teste e confirmação no chat com código, chave
às 11h e pontos) e conflito (402 ocupado em 10/12–12/12 sugere o 405),
desktop e celular sem estouro. As reservas de teste foram canceladas.
- **Arquivos:** `frontend/src/Assistant.tsx` (fluxo da conversa,
  leitura de datas/quarto/pessoas/documento em 5 idiomas, respostas
  rápidas), `frontend/src/i18n.ts` (34 chaves `iaRes*` × 5 idiomas),
  `frontend/src/Booking.tsx` (modal abre direto no pagamento com
  `reservaPronta`/`abaPagamentoInicial`; check-in pré-preenche o
  documento), `frontend/src/App.tsx` (liga pagamento ↔ chat),
  `frontend/src/api.ts` (`consultarDisponibilidade`, `criarReserva`
  com documento), `frontend/src/styles.css` (`.ia-opcoes`),
  `src/main/java/com/imperialpalace/web/HotelController.java`
  (endpoint de disponibilidade + documento na criação),
  `src/main/java/com/imperialpalace/service/HotelService.java`
  (`disponibilidade()`, `anexarDocumento()`).

## 18. Polimento geral + hero centralizado + área administrativa "Relatório de Vendas" + correção do indicador de lucro (01/12/2026)

**Hero centralizado.** O bloco do hero (kicker, título, texto e barra de
reserva) estava muito embaixo, quase no rodapé. Agora `.hero` usa
`align-items:center` (antes `flex-end`) e `.hero-conteudo` tem
`max-width:1240px` e `padding:7rem 15px 5rem` — o conteúdo fica no meio
vertical da seção, com espaço equilibrado em cima e embaixo. No celular
(≤860px) continua alinhado no topo (`flex-start`). O campo Destino mostra
"Imperial Palace — Beira-mar" por completo no computador (a largura maior
resolveu o corte) e a barra empilha os campos no celular.

**Setinha de rolagem removida.** O círculo branco com ↓ sobre o hero foi
removido de `App.tsx` e as duas regras `.scroll-cue` foram apagadas de
`styles.css`. Nenhuma referência restante.

**Balão "Posso ajudar?" colado na personagem.** `.ia-balao` saiu de
`right:136px;bottom:50px` para `right:74px;bottom:82px` (celular) e de
`right:164px;bottom:66px` para `right:92px;bottom:106px` (computador
≥861px) — fica logo à esquerda da foto dela, perto da cabeça, sem o vão.

**Rodapé: logos no lugar dos nomes.** Os links escritos "Instagram
Facebook X YouTube" viraram 4 ícones SVG no mesmo lugar, mesmo tamanho e
mesmos links: Instagram (traço estilo Feather), Facebook ("f" preenchido),
X (logo oficial) e YouTube (traço com play). CSS novo:
`footer.social a svg{width:18px;height:18px;display:block}`; os botões
circulares de 38px voltaram a valer.

**Topo: botões menores e mais simples.** O cartão do usuário e o botão
"Área administrativa" estavam grandes, com o nome em duas linhas. Agora
`.user-chip` tem menos preenchimento, `.who` é uma linha só (nome +
cargo lado a lado, em baseline) e o cargo some quando é igual ao nome;
`.topo-acoes.btn-ghost.btn-sm` tem `white-space:nowrap` e menos altura —
vale para "Área administrativa", "Sair" e "Entrar", mas não para o botão
dourado "Reservar".

**Área administrativa refeita como "Relatório de Vendas" (imagem de
referência Sales Report / PinenMFB).** Substitui a cópia do Donezo (§14):
fundo cinza claro `#e9e9e9`, barra lateral branca arredondada (260px) com
logo "✦ IMPERIAL PALACE", seções MENU (Visão geral, Reservas & movimento,
Alertas automáticos com selo 4, Equipe), FINANCIAL só para liderança
(Financeiro, Relatórios) e TOOLS (Voltar ao site), aba ativa verde escura
preenchida, e cartão verde escuro de ocupação embaixo (80%, diária média
R$ 500, RevPAR R$ 400). Título "Relatório de Vendas" com a data de hoje
no idioma atual. 4 cartões de números em grade 2×2 com dados reais:
Receita total R$ 326.400,00 (verde escuro, editável, selo +3,4%),
Lucro R$ 88.300,00 (selo +4,5%), Ocupação 80% (editável, selo 0,0%
neutro), Reservas ativas 6 (selo 0,0% neutro). "Estatística de vendas":
pizza por tipo de quarto (Vista Piscina R$ 6.006,00 — 52%, Deluxe
R$ 2.750,00 — 24%, Imperial R$ 2.750,00 — 24%) com filtro funcional por
período. "Hábitos dos hóspedes": barras de receita × lucro por mês
(Jun/Jul/Ago 2026). "Crescimento de hóspedes": bolhas 50% / 33% / 17% e
lista por tipo de quarto. As outras 5 abas não mudaram de função
(indicadores editáveis salvos no banco, financeiro, gestão de quartos,
acesso por cargo).

**Correção do contraste da aba ativa.** `.admin .tab.ativo` tinha texto
escuro sobre verde escuro ("Recepção" ilegível na aba Reservas) — agora
`color:#fff` (branco sobre verde escuro, medido no navegador).

**Correção do indicador "lucro" colidindo com "R$ 88.300,00".** No print
do Fabiano o rótulo "lucro" aparecia por cima do valor. A causa
encontrada no código: o gráfico "Receita e lucro por mês" do Financeiro
tinha altura fixa de 190px (`.barra-grafico`), mas a coluna mais alta
mede 192px — o conteúdo transbordava por cima do contêiner e os rótulos
de valor ficavam a só 14px do título, colidindo em aparelhos com fonte
maior. Correção: `.barra-grafico` agora usa `min-height:190px` (cresce
conforme o conteúdo, sem transbordo — medido: contêiner 200px, coluna
máxima 192px, folga de 24px até o título). Além disso, `.indicador`
virou coluna flex com `gap:.3rem` e o rótulo ganhou `line-height:1.2`,
para rótulo e valor nunca se sobreporem. Os números não mudaram.

**Verificação.** 50/50 testes do backend passando; frontend compila
(`tsc + vite`, 54 módulos). Capturas conferidas em 1440px e 390px: hero
centralizado, setinha fora, balão colado na personagem, logos no rodapé,
botões do topo menores, admin Sales Report sem corte e sem rolagem
lateral, gráfico sem transbordo, indicadores com 5px entre rótulo e
valor. O aviso "Quarto ocupado no momento" abaixo do 401 quebra em 3
linhas no celular por ser estreito, mas o texto está completo — é o
comportamento desenhado, não um corte.

**Desvios honestos (mesmos da §14, mantidos).** O gráfico só tem os 3
meses de dados (Jun/Jul/Ago 2026). O crescimento usa tipos de quarto
como divisão porque o banco não tem origem dos hóspedes (nenhum campo de
cidade/país; todos os hóspedes de demonstração são "Hóspede
demonstração"). Os selos de % da pizza são participação no total. Os
selos de ocupação e reservas são 0,0% porque a ocupação está na meta e as
reservas estão estáveis mês a mês. Os widgets antigos da visão geral
(donut, contagem 11h, Lembretes, lista de Reservas e de Equipe) saíram
da visão geral — os dados continuam nas abas próprias. Os selos "Hoje"
e "2026" são rótulos fixos, não menus.

Arquivos: `frontend/src/App.tsx`, `frontend/src/Admin.tsx`,
`frontend/src/styles.css`.

## 19. Datas padrão em horário local — correção do `hojeMais` (01/12/2026)

**Causa.** A função `hojeMais(dias)` em `frontend/src/api.ts` montava a
data padrão com `new Date().toISOString()`, que devolve a data em UTC. No
Brasil (UTC−3), à noite — quando UTC já virou o dia — a data padrão pulava
um dia.

**Sintoma.** À noite, o mapa abria com 04/12 → 06/12 em vez de
03/12 → 05/12, e o painel administrativo mostrava "2 de dezembro" em vez
de "1º de dezembro".

**Correção.** A string da data agora é montada com os campos locais
(`getFullYear()`, `getMonth() + 1`, `getDate()`), sem passar por UTC. Só a
montagem da data mudou; nenhuma regra de reserva, trava ou preço foi
tocada.

**Verificação.** O vídeo de apresentação v3, gravado à noite com a
correção, já mostra as datas certas: 03/12/2026 → 05/12/2026 na barra de
reserva e no mapa. 50/50 testes do backend passando; frontend compila
(`tsc + vite`).

Arquivos: `frontend/src/api.ts`.

## 20. Vídeos dentro do site não travam mais — re-codificação + play só quando visível (02/12/2026)

**Causa.** Os 10 vídeos do site somavam ~62 MB em H.264 a 4–13 Mbps
(Juliana com 13,3 Mbps, piscina da galeria com 6,6 Mbps) e 4 deles
(hero, oferta, resort e depoimento) tocavam ao mesmo tempo desde o
carregamento da página, mais 4 ao abrir a galeria — 7 a 8 decodificações
simultâneas. Medido no navegador (celular 390 px): ao abrir a página,
23 MB de vídeo baixavam nos primeiros 5 s; o vídeo da piscina da
galeria só entregava 148 dos 240 quadros em 10 s (cerca de 15 fps,
andando em câmera lenta).

**Correção.** (1) Todos os vídeos foram re-codificados com ffmpeg para
~1,5 Mbps (hero e resort ~1,2 Mbps), H.264 High, `yuv420p`, AAC 96k e
`+faststart` (moov no início, começa a tocar sem baixar tudo), mantendo
os mesmos nomes, pastas, resoluções e durações: nenhum passa de ~3 MB e
o total caiu de ~62 MB para 19,3 MB. Os originais pesados estão
guardados fora do projeto. (2) Em `App.tsx`, um IntersectionObserver
(`data-visivel`) dá play quando o vídeo entra na tela e pausa quando
sai; fora da tela os vídeos usam `preload="metadata"`. O hero continua
com autoplay + preload auto (é o primeiro da página). O depoimento
respeita o toque do usuário: se ele pausou, o observador não retoma
sozinho. Nenhum texto, cor, layout ou ordem mudou.

**Verificação.** Depois da correção, ao abrir a página só o hero baixa
(2,9 MB em vez de 23 MB) e só 1 vídeo decodifica; galeria-piscina
entrega 237–240 quadros em 10 s com 0 descartados (antes: 148 quadros,
6 descartados); depoimento e hero seguem com 0 descartados. O toque de
pausa/retomada do depoimento foi testado ao vivo, inclusive rolando a
página para longe e de volta. 50/50 testes do backend passando;
frontend compila (`tsc + vite`).

**Nota sobre os vídeos no GitHub.** Os arquivos `.mp4` são binários e
não podem ser enviados por esta ferramenta (só texto). As versões
re-codificadas estão no ZIP de mídia (`imperial-palace-media.zip`, nos
mesmos caminhos `frontend/public/media/...`) — é preciso adicioná-las ao
repo pelo site do GitHub ou pela própria máquina. Sem elas, um clone
novo usa os vídeos antigos e pesados (o site funciona, mas trava).

Arquivos: `frontend/src/App.tsx` (+ vídeos re-codificados em
`frontend/public/media/`, fora do push).

## 21. Assistente com conhecimento geral do site — responde e executa (02/12/2026)

**O que mudou.** A assistente (Muse, a recepcionista) agora responde
perguntas sobre o site com dados reais do servidor e executa ações por
quem está conversando — sempre confirmando antes de qualquer ação que
muda dados, e relatando o resultado depois (código da reserva, pontos,
plano novo).

**Novas perguntas (dados reais, nunca inventados).** Ocupação agora:
quartos ocupados/livres, chegadas e saídas de hoje, taxa de ocupação —
o sistema não registra o número exato de hóspedes por reserva, e ela
diz isso honestamente. Quando o quarto X fica livre (dia após o fim da
reserva, ou "está livre agora" + diária). Quartos livres para datas,
mais barato / mais luxuoso. Minha estadia (logado): reservas, extrato,
pontos e nível do Clube Imperial, plano, próxima estadia. Planos
Essencial (grátis, 10% off) / Plus (R$ 49/mês, 20% off) / Premium
(R$ 99/mês, 30% off) e qual plano o hóspede tem. Clube Imperial:
pontos, níveis, quanto falta para o próximo nível, 1.000 pontos =
R$ 50 off. Regras: trava de 15 min, PIX 30 min, chave digital às 11h.
Financeiro do mês (receita, despesas, lucro) — só para staff de
liderança logado; sem login ela não revela esses números. Equipe: os
32 papéis em 8 setores. Serviços: horários reais do site (restaurante
18h–23h, café da manhã 6h30–11h, bar da piscina 10h–22h, room service
24h), Experiências, Galeria. Ajuda: como usar mapa, reserva, pagamento
(Resumo/Cartão/PIX), check-in/out online, chave digital, extrato,
planos, pedir no quarto, galeria e painel admin — resposta curta +
botão para abrir a tela certa.

**Novas ações (com confirmação Sim/Não antes).** Login: "entra como
proprietário" entra direto com a conta demo do papel (a senha demo
nunca aparece nas mensagens do chat); como hóspede ela nunca pede senha
no chat — abre a tela de login com o e-mail pré-preenchido ou oferece
criar conta. Check-in e check-out online pelo chat (usa o documento já
guardado na reserva quando existe). Cancelar uma reserva (mostra qual).
Trocar de plano. Pedir no quarto (cardápio do frigobar). Navegação:
abrir o mapa num quarto, Minha estadia na aba certa, painel admin,
galeria, trocar o idioma. As sugestões do chat mudaram para mostrar as
novas capacidades ("Quantos hóspedes tem no hotel?", "Quando o quarto
402 fica livre?", "Reserva o quarto 402 pra mim"). A reserva
conversacional anterior continua igual.

**Endpoints novos (backend).** `GET /api/ocupacao` (total, ocupados,
livres, taxa, chegadas/saídas de hoje, reservas ativas),
`GET /api/quartos/{numero}/proxima-livre`,
`GET /api/quartos/livres?checkin=&checkout=` e
`GET /api/equipe/papeis` (32 cargos com usuário/cargo/setor) — todos
públicos, só devolvem contagens e dados já públicos. Arquivos:
`src/main/java/com/imperialpalace/service/HotelService.java`
(`ocupacao()`, `proximaLivre()`, `quartosLivres()`, `papeisEquipe()`),
`src/main/java/com/imperialpalace/web/HotelController.java`,
`frontend/src/Assistant.tsx` (novos intents, máquina de estados
`FluxoAcao`, `onLogin`/`onAbrirLogin`/`onTrocarIdioma`),
`frontend/src/api.ts` (`SENHA_DEMO`, `loginDemo`, `getOcupacao`,
`proximaLivre`, `quartosLivres`, `papeisEquipe`),
`frontend/src/i18n.ts` (63 chaves novas `iaResp*`/`iaAcao*` nos 5
idiomas), `frontend/src/App.tsx`, `frontend/src/Auth.tsx`,
`frontend/src/Stay.tsx`. Testes novos em
`src/test/java/com/imperialpalace/service/HotelServiceTest.java` (4).

**Verificação (ao vivo, no navegador).** O chat foi testado de verdade
com o Chrome: visitante perguntou quantos hóspedes tem (resposta com
1 de 24 quartos ocupados, 4%, 0 chegadas, 2 saídas), quando o 402 fica
livre ("está livre agora — R$ 780,00"), preços das diárias, quarto mais
barato (Deluxe R$ 500) e mais luxuoso (Suíte Imperial R$ 1.250),
quantos funcionários (32 em 8 setores) e pediu ajuda. Como hóspede
(conta de teste criada na hora): login pelo chat com e-mail
pré-preenchido, reserva do 404 para 03–05/12 (R$ 2.750,00) paga com
cartão 4111, check-in online (+2.750 pontos, nível Prata), pedido de
1x água no quarto (R$ 8,00 no extrato), troca de plano para Plus e
cancelamento da reserva (pontos estornados). Como Proprietário (login
pelo chat): lucro do mês R$ 88.300,00 e troca de idioma para inglês.
Três defeitos achados nesse teste ao vivo e corrigidos: (1) o pedido no
quarto falhava depois do check-in online de uma estadia futura — o
fluxo só aceitava estadia atual ou reserva sem check-in; agora aceita
também estadia paga com check-in já feito; (2) "qual é o quarto mais
barato" caía na lista genérica de quartos em vez de responder o mais
barato — a intenção agora cobre "mais barato/luxuoso" nos 5 idiomas;
(3) "1 quartos ocupados" — a frase de ocupação foi reescrita nos 5
idiomas ("1 de 24 quartos ocupados"). Depois das correções, o re-teste
ao vivo confirmou as três, com 0 erros no console. 54/54 testes do
backend passando; frontend compila (`tsc + vite`). Todas as reservas e
contas de teste foram apagadas do banco demo (33 contas, 5
notificações, 0 alertas, 0 consumos — como no seed).

## 22. Fim das reservas semeadas — ocupação 100% do banco real (02/12/2026)

**O que mudou.** O banco nasce com **ZERO reservas**: as 7 reservas
semeadas foram removidas do seed (`HotelService.semearReservas()` e
`semearReservaPaga()` apagados) — 401 e 407 ocupados, 301 e 508/502
futuros, a fixa do 402 de 15/11 a 18/11/2026 e a cancelada do 305. O
seed não criava extrato, consumo nem pontos (os pontos só nascem no
check-in online), então não havia linhas dependentes para apagar além
das próprias reservas; as notificações gerais do sino (5, 4 não lidas)
e os painéis admin continuam semeados. Mantidos: 24 quartos, 33 contas
(32 papéis da equipe + hóspede demo `cliente@imperialpalace.com`),
planos e indicadores financeiros editáveis.

**Ocupação agora é só banco real, em todo lugar.** `mapaQuartos()`:
o selo "Reserva chega" só aparece para reserva **futura** de verdade
(check-in depois de hoje) — antes ele mostrava o check-in da estadia
atual, já passado. Sem reserva futura, não aparece nada; depois do
check-out o quarto fica livre e, se houver reserva futura, passa a
mostrar o próximo check-in. A trava de 15 min e o PIX de 30 min
continuam bloqueando o quarto enquanto ativos e liberando ao expirar
ou cancelar (regra já era do banco; nada mudou). `ficarMaisDias()`
não sugere mais o 405 fixo: usa a mesma regra genérica da criação de
reserva (mesmo padrão e andar primeiro). No front, o aviso de conflito
do mapa vale para **qualquer** quarto (antes era só o 402, com "15/11"
fixo no texto) e o botão sugere o alternativo livre nas datas
escolhidas; os textos `mapaNota` e `mapstrip3S` nos 5 idiomas não
falam mais da reserva de 15/11. O painel admin não mostra mais o
"80%" editável: "Ocupação agora" na lateral e o KPI "Ocupação" do
Relatório de Vendas leem `GET /api/ocupacao` (os demais indicadores
continuam editáveis). A assistente já lia `/api/ocupacao` e
`/api/quartos/{n}/proxima-livre` — nada mudou nela. Ficou de fora de
propósito: as tarefas demo fixas do `AuthService` ("Levar malas do
quarto 402 para o 405", massagem no "Quarto 402") e o texto de exemplo
"troca do 402 pelo 405" — são textos de demonstração da equipe, não
afetam mapa, ocupação nem assistente.

**Testes.** 56/56 passando (eram 54; +2 novos): `bancoNasceSemReservas`
(0 reservas, 24 quartos livres, nenhum selo) e
`checkoutLiberaQuartoEMostraReservaFutura`. Os testes que dependiam do
seed criam a própria reserva antes de testar (conflito 402→405,
`proximaLivre`, `quartosLivres` 15–18/11, ocupação com chegadas/saídas
de hoje). Frontend compila (`tsc + vite`).

**Verificação (ao vivo, 02/12/2026, porta 8081, banco apagado e
nascido do seed novo).** API: `/api/ocupacao` = 0 ocupados, 24 livres,
0%; `/api/quartos/mapa` = 24 quartos, nenhum ocupado, nenhum
`reservaChega`. No navegador (Chrome headless): mapa do 4º andar com
401–408 todos "Livre", sem selo; assistente responde "0 de 24 quartos
ocupados (0% de ocupação) e 24 livres. Hoje são 0 chegadas e 0
saídas."; admin (Proprietário) mostra "Ocupação agora 0%" e KPI
"Ocupação 0%", sem campo editável. Ciclo como hóspede (conta de teste
criada na hora): reserva do 404 para 03–05/12 (R$ 2.750,00) → selo
"Reserva chega 03/12" sem ocupado; reserva sobreposta no 404
bloqueada pela trava, com sugestão do 407; pagamento com cartão 4111;
reserva do 405 para 02–03/12 + check-in online (CPF válido, +858
pontos) → 405 ocupado, ocupação 1 de 24 (4%); check-out → 405 livre,
404 segue com o selo; cancelamento do 404 → mapa limpo (0%, nenhum
selo). Depois do ciclo, a conta de teste, as 2 reservas, as 3
notificações dela, os 2 alertas e a notificação de check-in à recepção
foram apagados do H2 via SQL direto (servidor parado) — banco final:
0 reservas, 33 contas, 0 alertas, 5 notificações gerais, 0 consumos.
Servidor deixado no ar na 8081 com o build final e os dados limpos.

**Ainda semeado (para o Fabiano decidir depois).** Indicadores
financeiros do painel (receita R$ 326.400, despesas R$ 238.100, lucro
R$ 88.300, financeiro mensal Jun–Ago/2026), as 5 notificações gerais,
as tarefas/equipe padrão do painel e a conta hóspede demo — nada disso
é reserva, mas também não vem de dados reais.

Arquivos: `src/main/java/com/imperialpalace/service/HotelService.java`
(seed, `mapaQuartos()`, `ficarMaisDias()`),
`src/test/java/com/imperialpalace/service/HotelServiceTest.java`,
`src/test/java/com/imperialpalace/service/ClubeImperialTest.java`
(só o comentário do seed), `frontend/src/App.tsx` (conflito genérico),
`frontend/src/Admin.tsx` (ocupação real), `frontend/src/i18n.ts`
(textos nos 5 idiomas).

## 23. Travas expiradas não bloqueiam mais o mapa + fallback da assistente enxerga a estadia atual (02/12/2026)

**O que mudou.** Dois restos da remoção das reservas semeadas (§22):
1. **Mapa não expirava travas.** `ocupacao()`, `proximaLivre()`, `disponibilidade()` e `quartosLivres()` já chamavam `verificarExpiracoes()` antes de ler, mas `mapaQuartos()` — o caminho que alimenta o mapa, a caixa de conflito e o fallback da assistente — não chamava: uma trava de 15 min ou um PIX de 30 min vencido continuava TRAVADA/AGUARDANDO_PIX no banco e o quarto aparecia ocupado no mapa até outra leitura expirar. Agora `mapaQuartos()` expira antes de ler (e `quartoOcupadoHoje()`, usado na guarda de remoção de quarto, também). O PIX de 30 min cai na mesma correção, porque `verificarExpiracoes()` cancela os dois.
2. **Fallback da assistente só via a janela futura.** Em `Assistant.tsx`, `verificarDisponibilidade()` cai para o mapa quando `GET /api/reservas/disponibilidade` falha; o conflito só testava `reservaChega/reservaAte` (próxima reserva futura). Desde que o selo "Reserva chega" passou a ser só-futuro (§22), uma estadia atual sobreposta às datas não aparecia nessa janela e o fallback respondia "livre" por engano para um quarto ocupado. Agora o conflito testa também a estadia atual (`ocupado` + `ocupadoAte`: check-in pedido antes do check-out atual e check-out pedido depois de hoje) — para o quarto pedido e para o alternativo sugerido. O caminho principal (endpoint) já estava certo e não mudou.
3. **Alerta do painel.** Confirmado: não existe mais alerta semeado "Quarto 402: check-out pago". O alerta padrão do painel (`painelPadraoJson`) é o texto genérico "Revisar o movimento de hoje no painel de reservas."; alertas com número de quarto só nascem de check-in/check-out de verdade (ex.: "O quarto X foi pago e está vazio, pode ir limpar!"). No banco limpo, `GET /api/equipe/alertas` volta vazio e a aba "Alertas automáticos" mostra só o texto genérico.

**Testes.** 58/58 passando (eram 56; +2 novos): `mapaExpiraTravaVencida_quartoFicaLivre` (trava vencida no banco + chamada ao mapa → quarto livre e reserva CANCELADA) e `mapaExpiraPixVencido_quartoFicaLivre` (mesmo para o PIX de 30 min). Frontend compila (`tsc + vite`).

**Verificação (ao vivo, 02/12/2026, porta 8081, dados de teste depois cancelados).** Assistente, caminho principal: "quantas pessoas tem no hotel" → "2 de 24 quartos ocupados (8%) e 22 livres, 1 chegada e 0 saídas"; "quando o 404 fica livre" → "livre em 03/12/2026, R$ 1.250,00"; "reserva o 404 de 02/12 a 03/12" → ocupado + sugere o 407. Assistente, fallback (endpoint `/api/reservas/disponibilidade` bloqueado no navegador): o mesmo pedido do 404 ocupado → "já está ocupado nessas datas. O 304 é do mesmo padrão e vista" (antes da correção diria "livre"); o 402 livre em 02–03/12 → segue pedindo "Quantas pessoas vão se hospedar?" (sem regressão). Mapa: com a reserva futura do 402 (10–12/12), ao escolher 10/12–12/12 a caixa de conflito aparece ("O 402 já foi vendido a partir de 10/12 para outro hóspede. O 302, do mesmo padrão, está livre nas suas datas. Mudar para o 302"). Admin (Proprietário): KPI "Ocupação 8%" e "OCUPAÇÃO AGORA 8%" na lateral; aba "Alertas automáticos" só com o texto genérico, sem "check-out pago". Trava real: hold do 406 (02–03/12) criado às 18:38, com vencimento às 18:53:46 — a leitura do mapa às 18:54:02 mostrou o 406 livre e a reserva CANCELADA ("Trava de 15 minutos expirou sem pagamento. Quarto liberado."). Zero erros de console.

**Observado, fora do escopo (não mudado).** O alternativo do mapa sugere o quarto de menor número do mesmo padrão (302) e o da assistente/endpoint prefere o mesmo andar (407/304): o `.sort()` final da lista no `App.tsx` desfaz a prioridade de andar do comentário ("mesma regra do backend"). O KPI "Reservas ativas" do admin conta toda reserva não cancelada (trava incluída: 3 no teste), enquanto `GET /api/ocupacao` conta só as pagas (2) — definições diferentes com o mesmo nome. O selo "4" ao lado de "Alertas automáticos" é de notificações não lidas, não de alertas.

Arquivos: `src/main/java/com/imperialpalace/service/HotelService.java` (`mapaQuartos()`, `quartoOcupadoHoje()`), `src/test/java/com/imperialpalace/service/HotelServiceTest.java`, `frontend/src/Assistant.tsx` (`verificarDisponibilidade()`).

## 24. Pagamento profissional — cartão visual, validação e parcelamento em 12x (03/12/2026)

**O que mudou.** A aba Cartão do pagamento era só inputs soltos (o CVV nem tinha estado nem validação, e o parcelamento ia só até 6x). Agora o pagamento mostra o cartão na tela, como os sites profissionais:
1. **Prévia visual do cartão ao vivo.** Um cartão desenhado na identidade do hotel (verde escuro + dourado, chip, "IMPERIAL PALACE") que se preenche enquanto o hóspede digita: número em grupos de 4 (Amex 4-6-5), nome do titular, validade MM/AA — os dígitos ainda não digitados aparecem como •. Ao tocar no campo CVV, o cartão vira e mostra o verso (faixa magnética, assinatura e o CVV digitado).
2. **Bandeira detectada na hora.** Visa, Mastercard, Elo e Amex pelo prefixo do número, com marca e cor de cada bandeira no cartão (VISA em itálico, círculos vermelho/laranja da Mastercard, "elo" amarelo, AMEX azul). Cartão salvo também aparece na prévia (•••• •••• •••• 1234, titular e validade do cartão guardado).
3. **Validação profissional.** Luhn no número, validade com mês 01–12 e sem data no passado, CVV de 3 dígitos (4 na Amex), nome do titular obrigatório — com o erro escrito embaixo de cada campo, sem travar a tela. O CVV passou a ser campo controlado (antes era um input solto, sem valor).
4. **Parcelamento em 12x.** De 1x à vista até 12x sem juros, mostrando o valor de cada parcela (total dividido); a parcela escolhida aparece também no Resumo e no botão de pagar ("Pagar 3x de R$ 572,00"). O backend não mudou: o parcelamento é só exibição do total dividido, e o `pagarCartao` já aceitava qualquer nº de parcelas.
5. **Confiança.** Selo "Pagamento seguro" com cadeado embaixo do cartão, e o aviso de demonstração continua ("Só os 4 últimos dígitos vão para o servidor"). Botão discreto "Preencher cartão de teste" (4111 1111 1111 1111, 12/28, 123) para testar sem digitar. Aba Resumo (quarto, datas, diárias, taxa de 10%, descontos, pontos) e aba PIX (QR + copia-e-cola, 30 min) não mudaram.
6. **5 idiomas.** 26 chaves novas (`cartaoNumero`, `cartaoTitular`, `cartaoValidade`, `cartaoCvv`, `parcelas`, `parcelaSemJuros`, `pagamentoSeguro`, `erroCartaoNumero` etc.) em PT/EN/ES/FR/DE — nenhum texto em português vaza nos outros idiomas (o `t()` já cai para PT se faltar chave).
7. **Mobile.** No celular o cartão fica em cima e o formulário embaixo (grade de 1 coluna), o cartão ocupa a largura toda com proporção 1,586 e fonte que encolhe (`clamp`), sem rolagem lateral.

**Testes.** 58/58 passando (backend não mudou). Frontend compila (`tsc + vite`, 54 módulos). Lógica do cartão verificada em Node com as funções extraídas do código enviado (23 asserções): bandeiras Visa/Mastercard/Amex/Elo, formatação 4-4-4-4 e 4-6-5, prévia "4111 •••• •••• ••••", validade 12/28 e 12/26 válidas, 11/26 e 01/20 inválidas, Luhn, 3x de R$ 1.716 = R$ 572,00 e 12x = R$ 143,00.

**Verificação (ao vivo, 03/12/2026, porta 8081, dados de teste depois cancelados).** Login como hóspede demo → reserva do 402 (03–05/12, R$ 1.716,00) → pagamento com o cartão 4111 em 3x: status PAGA, "Cartão •••• 1111 em 3x", chave digital IP-402-4C98DC, ocupação 1 de 24 (4%); PIX do 403: código copia-e-cola gerado (145 caracteres) com expiração de 30 min, status AGUARDANDO_PIX. Depois as 2 reservas foram canceladas — ocupação final 0 de 24, 0 reservas ativas. **Limite honesto:** a prévia do cartão, a virada no CVV e o layout no celular foram verificados por código + lógica executada, não por clique no botão dentro do navegador — falta a conferência visual na tela do celular.

Arquivos: `frontend/src/Booking.tsx` (`CartaoPreview`, `MarcaBandeira`, `detectarBandeira`, `formatarNumeroCartao`, `formatarValidade`, `validadeValida`, `numeroCartaoExibido`, aba Cartão, validação em `pagarComCartao`), `frontend/src/i18n.ts` (26 chaves × 5 idiomas), `frontend/src/styles.css` (`.cartao`, `.cartao-frente`, `.cartao-verso`, `.pag-cartao-grid`, `.campo-erro`, `.selo-seguro`).

## 25. Reserva e pagamento exigem login — visitante não reserva nem paga (03/12/2026)

**O que mudou.** O Fabiano conseguiu pagar sem fazer login: o `POST /api/reservas` aceitava token ausente (a reserva ficava com conta nula) e os endpoints de pagamento, cancelamento, check-in, check-out e pedidos não pediam token nenhum. Agora:
1. **Backend (o bloqueio de verdade).** `POST /api/reservas` exige token válido (401 sem ele) e grava a reserva na conta logada — nunca mais com conta nula. Pagamento com cartão, PIX e simulação de PIX pago exigem token válido E que a reserva seja da conta logada (401 sem token, 403 se for de outra conta). Check-in online e check-out digital: só o dono (401/403). Cancelar, consultar, extrato, liberar chave, pedido no quarto, remover consumo, ficar mais dias e lançar consumo: dono ou equipe. Check-in e check-out de recepção: só quem trabalha no hotel (hóspede toma 403). Novas exceções `NaoAutenticadoException` (401) e `AcessoNegadoException` (403) no tratador de erros; o `exigirLogin` passou a devolver 401 em vez de 409. As rotas de consulta pública (mapa, disponibilidade, ocupação) continuam abertas — o visitante navega e vê os quartos, só não reserva.
2. **Frontend.** O botão "Reservar" (mapa e tour 360°) agora usa o mesmo padrão de "Minha estadia" e dos planos: visitante vê a tela de login com o aviso "Faça login para reservar"; cargo da equipe vê "Reservas são para hóspedes". O modal de reserva/pagamento, check-in, check-out e "Minha estadia" abrem a tela de login se o servidor devolver 401 (sessão expirada) em vez de mostrar erro seco.
3. **Assistente.** A reserva por conversa pede login primeiro (mensagem + botão "Entrar") em vez de seguir pedindo datas, nome e CPF. Se a sessão acabar no meio da conversa, ela pede o login de novo. Check-in, check-out, cancelamento, plano e pedido por chat já pediam login e continuam iguais.
4. **5 idiomas.** 3 chaves novas (`loginParaReservar`, `reservarSoHospede`, `iaResLoginParaReservar`) em PT/EN/ES/FR/DE.

**Testes.** 64/64 passando (58 antigos + 6 novos em `ReservaAuthTest`: 401 sem token e com token inválido na reserva; 401 no pagamento e no PIX sem token; 403 pagando reserva alheia; 401/403 na consulta e no cancelamento; 401/403 no check-in online; 401 sem token, 403 como hóspede e 200 como recepcionista no check-in de recepção; 401/403 no check-out digital). Frontend compila (`tsc + vite`, 54 módulos, bundle novo `index-CpqlL2CD.js`).

**Verificação (ao vivo, 03/12/2026, porta 8081, dados de teste depois cancelados).** Visitante: reserva sem token → 401 "Faça login para continuar."; pagamento com cartão e PIX sem token → 401. Hóspede demo logado: reserva do 402 (10–12/12, R$ 1.716,00) gravada na conta `cliente@imperialpalace.com`; outro hóspede tentando pagar → 403, consultar → 403, cancelar → 403; dono paga com 4111 → PAGA, chave IP-402-B1D94A; check-in online → +1.716 pontos; check-in de recepção: sem token 401, como hóspede 403, como recepcionista 200. Reserva de hoje (03–05/12) paga → ocupação 1 de 24 (4%); depois do cancelamento, 0 de 24 e 0 reservas ativas. **Limite honesto:** o clique no botão "Reservar" como visitante foi verificado por código (o `abrirReserva` é o único caminho para o modal, e o `onAbrirPagamento` da assistente só é alcançado no fluxo com login), não por clique no botão dentro do navegador — falta a conferência na tela do celular.

Arquivos: `src/main/java/com/imperialpalace/web/HotelController.java` (`exigirLogin`, `exigirReservaDono`, `exigirReservaDonoOuEquipe`), `src/main/java/com/imperialpalace/web/NaoAutenticadoException.java`, `src/main/java/com/imperialpalace/web/AcessoNegadoException.java`, `src/test/java/com/imperialpalace/web/ReservaAuthTest.java`, `frontend/src/App.tsx` (`abrirReserva`), `frontend/src/Booking.tsx` (401 → login), `frontend/src/Stay.tsx`, `frontend/src/Assistant.tsx` (`iniciarFluxo`), `frontend/src/i18n.ts` (3 chaves × 5 idiomas).

## 27. Histórias 2 e 3 — adicionais na reserva, consulta por código + e-mail, alterar datas e cancelar paga (03/12/2026)

**O que mudou.** As peças que faltavam das histórias de usuário 2 e 3:

1. **Adicionais no ato da reserva (história 2).** Na revisão do modal de reserva, seção "Adicionais" com os 3 itens do quadro — massagem / sessão de spa (50 min, 1 sessão) **R$ 150,00 por estadia**, transfer aeroporto ↔ hotel (ida e volta) **R$ 180,00 por estadia** e café da manhã no quarto **R$ 45,00 por pessoa, por diária** — e o campo Hóspedes (padrão 2, máximo = capacidade do quarto; a barra de busca já tinha o nº de hóspedes e ele agora chega ao modal). O total soma em tempo real: diárias + taxa de 10% (**só sobre as diárias**, nunca sobre os adicionais) + adicionais. O preço é calculado **no servidor** (`Reserva.totalAdicionais()`): o cliente só diz quais itens quer. O total final (com adicionais) é o que vai para o pagamento e para os pontos do Clube Imperial (1 ponto por R$ 1). Quando a reserva é **paga**, cada adicional vira uma tarefa para o cargo responsável, vinculada à reserva (quarto, hóspede, datas, item e valor): spa → painel do Spa (`para="spa"`, aparece na agenda do Gerente de Spa); transfer e café → painel do Concierge (`para="concierge"`; o Concierge ganhou painel próprio, tipo `concierge`, com as suas tarefas). Se a reserva for cancelada, as tarefas somem. Os adicionais aparecem no extrato e em "Minha estadia" (ex.: "Café da manhã no quarto × 2 pessoas × 2 noites — R$ 180,00").
2. **Consultar reserva por código + e-mail, sem login (história 3a).** `GET /api/reservas/consultar?codigo=&email=` (pública): código e e-mail têm que bater **exatamente** com a reserva — código errado OU e-mail errado devolvem o mesmo **404 "reserva não encontrada"**, sem revelar qual falhou. Mostra quarto, datas, noites, total, status, chave digital (se houver) e adicionais — e oferece, ali mesmo, alterar datas e cancelar. Se a reserva estiver não paga, oferece "Pagar", que abre a tela de login (o pagamento continua exigindo login). No front: botão "Consultar reserva" no cabeçalho (perto de "Entrar"), no menu mobile e na tela de login.
3. **Alterar datas (história 3b).** Em "Minha estadia" (reserva PAGA, sem check-in feito) e na consulta por código + e-mail: botão "Alterar datas". Valida sem datas passadas e check-out depois do check-in; se o mesmo quarto estiver ocupado no novo período, devolve conflito com outro quarto sugerido (mesma regra da criação) e permite aceitar a troca. Recalcula o total (diária × novas noites + 10% + adicionais, com o café recalculado para as novas noites) e mostra a diferença: mais caro → a diferença fica pendente e o hóspede paga com cartão ou PIX pelo fluxo existente (o pagamento aceita pagar um valor adicional numa reserva já paga, sem gerar nova chave); mais barato → a diferença vira crédito no extrato e abate o saldo do check-out. A Recepção vê as novas datas (chegadas/painel usam as datas atualizadas). Depois do check-in feito, não permite ("fale com a Recepção").
4. **Cancelar reserva paga (história 3c).** O botão "Cancelar reserva" aparece também para reserva PAGA (além de travada/PIX), com confirmação e aviso de estorno de pontos; cancelar libera o quarto imediatamente e marca CANCELADA no painel. Autoatendimento só enquanto o check-in NÃO foi feito: depois do check-in, no lugar do botão aparece "para cancelar após o check-in, fale com a Recepção" — e o endpoint devolve 409 para o hóspede (a Recepção continua podendo cancelar). A consulta por código + e-mail oferece o mesmo cancelamento, validado pela prova código + e-mail (nunca só o código). O endpoint de cancelamento já estornava os pontos creditados no check-in e continua.
5. **5 idiomas.** 19 chaves novas (`consultarReserva`, `adicionais`, `adicionalSpa`, `adicionalTransfer`, `adicionalCafe`, `porEstadia`, `porPessoaNoite`, `alterarDatas`, `novasDatas`, `aplicarNovasDatas`, `diferencaPagar`, `pagarDiferenca`, `creditoAlteracao`, `pagarLogin`, `cancelarAposCheckin`, `cancelarReservaConfirmar`, `aceitarTrocaQuarto`, `consultar`, `reservaNaoEncontrada`) em PT/EN/ES/FR/DE.

**Testes.** 89/89 passando (eram 64; +25 novos): `AdicionaisHistoriasTest` (18 — totais com adicionais, café por pessoa/noite, capacidade, taxa só sobre diárias, roteamento spa→Spa e transfer/café→Concierge nos dois painéis, cancelamento removendo tarefas e liberando o quarto, consulta certa/errada, alteração com conflito e troca, diferença a pagar com cartão, crédito, recálculo do café, data passada, bloqueio após check-in, cancelamento de paga liberando o quarto, bloqueio de autoatendimento após check-in, estorno de pontos) e `ConsultaReservaTest` (7 — consulta pública, 404 idêntico, cancelamento público com/sem prova, alteração logada, cancelamento de paga antes do check-in, bloqueio para hóspede e liberação para a Recepção após o check-in). O `ReservaAuthTest.checkinOnlineExigeDono` foi ajustado: a limpeza agora cancela como recepcionista, porque o hóspede não cancela mais sozinho depois do check-in. Frontend compila (`tsc + vite`).

**Verificação (ao vivo, 03/12/2026, porta 8081).** Hóspede demo, 402, 10–12/12, spa + transfer → **R$ 2.046,00** (1.716 + 150 + 180), pago com 4111 (PAGA, chave IP-402-B44A82); Concierge vê o transfer no seu painel e Gerente de Spa vê a massagem na agenda, ambos vinculados à reserva. Consulta por código + e-mail certo mostra quarto, datas, total, status, chave e adicionais; e-mail errado e código errado devolvem o mesmo 404. Café ao vivo: 403, 2 pessoas × 2 noites → R$ 180,00 (total R$ 2.270,00). Alteração de datas: 10→13/12 → novo total R$ 2.904,00, diferença R$ 858,00 paga com cartão (valor pago R$ 2.904,00, mesma chave); conflito com outra reserva no 402 → sugere o 405, troca aceita → 10→14/12, novo total R$ 3.762,00, diferença R$ 858,00 paga; Recepção vê a reserva no 405 com as novas datas. Volta para 10→12/12 → crédito de R$ 1.716,00 no extrato, saldo 0. Cancelamento da paga em "Minha estadia" → CANCELADA, quarto 405 livre na hora, tarefas dos adicionais sumidas. Depois do ciclo: 0 reservas ativas, ocupação 0 de 24 (0%), mapa limpo. **Limites honestos:** a chave digital guarda o número do quarto da época do pagamento — ao trocar de quarto na alteração de datas, a chave continua `IP-402-…` (o mesmo acontece no "Ficar mais dias"); o clique nos botões novos ("Adicionais", "Alterar datas", "Consultar reserva") foi verificado via API e pela presença no bundle servido, não por clique no navegador; a assistente ainda não oferece os adicionais nem a consulta por código + e-mail no chat.

Arquivos: `src/main/java/com/imperialpalace/model/Reserva.java` (hóspedes, adicionais, diferença/crédito, PIX da diferença), `src/main/java/com/imperialpalace/model/Alerta.java` (`reservaId`), `src/main/java/com/imperialpalace/service/HotelService.java` (`criarReserva` com adicionais, `consultarReserva`, `alterarDatas`, `cancelarReservaAutoatendimento`, tarefas dos adicionais, pagamento da diferença), `src/main/java/com/imperialpalace/web/HotelController.java` (consulta pública, alterar-datas, cancelamento com guarda, 404), `src/main/java/com/imperialpalace/web/ReservaNaoEncontradaException.java`, `src/main/java/com/imperialpalace/auth/AuthService.java` (painel do Concierge, tarefas do Spa), `src/test/java/com/imperialpalace/service/AdicionaisHistoriasTest.java`, `src/test/java/com/imperialpalace/web/ConsultaReservaTest.java`, `src/test/java/com/imperialpalace/web/ReservaAuthTest.java` (limpeza como recepcionista), `frontend/src/api.ts`, `frontend/src/Booking.tsx` (adicionais, hóspedes, `PagamentoModal` exportado com modo diferença), `frontend/src/Stay.tsx` (adicionais, alterar datas, cancelar paga, pagar diferença), `frontend/src/Consulta.tsx` (novo), `frontend/src/App.tsx` (botão no cabeçalho), `frontend/src/Auth.tsx` (link na tela de login), `frontend/src/Assistant.tsx` (hóspedes na reserva por chat), `frontend/src/i18n.ts` (19 chaves × 5 idiomas).

**Migração do banco ao vivo.** O H2 em `data/` já tinha linhas de reservas canceladas de sessões anteriores, e o `ddl-auto=update` não consegue criar coluna `NOT NULL` com linhas antigas — os 3 booleanos e `hospedes` viraram anuláveis (`Boolean`/`Integer`) com getters à prova de nulo (padrão 2 hóspedes, adicional ausente = falso). Nada foi apagado do banco.

## 28. Presença em tempo real — quantas pessoas estão on-line e vendo cada quarto (03/12/2026)

**O que mudou.** Dois contadores de sessões REAIS com o site aberto — nada de número sorteado ou fixo; sozinho no site, mostra 1, e isso é o certo:

1. **Backend.** `PresencaService` (só em memória, nada no banco — presença é efêmera): cada aba aberta manda `POST /api/presenca/heartbeat` com `{sessaoId, quarto}` (quarto = o quarto que ela está vendo, ou null); cada heartbeat renova o "visto por último" da sessão. `GET /api/presenca/online` devolve `{"online": N, "porQuarto": {"402": 2, ...}}` — `online` é o nº de sessões ativas, `porQuarto[X]` o nº de sessões vendo o quarto X (só entram quartos com alguém vendo). Sessões sem heartbeat há mais de **90 s** somem da contagem na próxima leitura (TTL). Rotas públicas — presença não é dado de conta — e sem login.
2. **Frontend.** Hook de presença no `App.tsx`: id de sessão por aba (só na memória da aba, `crypto.randomUUID()`), heartbeat a cada 30 s e sempre que o quarto selecionado no mapa muda, e `GET /api/presenca/online` a cada 30 s. **Selo no cabeçalho**, antes do sino: bolinha verde + "N on-line" (no celular, compacto: bolinha + número). **No mapa:** cada cartão de quarto mostra o contador com ícone de olho (SVG) quando alguém está vendo aquele quarto — só aparece quando é maior que 0, nunca "0 pessoas vendo". **No cartão de detalhe** do quarto selecionado: "N pessoa(s) vendo este quarto agora" com o olho.
3. **5 idiomas.** 3 chaves novas (`presencaOnline`, `vendoQuarto1`, `vendoQuartoN`) em PT/EN/ES/FR/DE.

**Testes.** 95/95 passando (89 antigos + 6 novos em `PresencaTest`: contagem de sessões e por quarto, troca de quarto movendo a sessão, expiração depois de 90 s com relógio mutável, heartbeat inválido rejeitado, endpoints via MockMvc com duas sessões no 402, heartbeat sem id de sessão → 400). Frontend compila (`tsc + vite`, 55 módulos, bundle novo `index-D7WQsSD-.js`).

**Verificação (ao vivo, 03/12/2026, porta 8081).** Sessão A vendo o 402 → `{"online":1,"porQuarto":{"402":1}}`; sessão B vendo o 402 → online 2, 402:2; sessão C vendo o 405 → online 3, 402:2, 405:1; A muda para o 405 → online 3, 405:2, 402:1. B e C parados: depois de ~95 s sem heartbeat, online cai para 1, porQuarto 405:1 (só a A, que seguia com heartbeat a cada 30 s). Banco limpo depois do teste: 0 reservas ativas, 0 de 24 ocupados. **Limite honesto:** o selo e os contadores na tela foram verificados por código + bundle servido (as rotas e a contagem foram testadas ao vivo via API com sessões reais), não por clique/abertura de duas abas no navegador — falta a conferência visual no celular do Fabiano.

Arquivos: `src/main/java/com/imperialpalace/service/PresencaService.java` (novo), `src/main/java/com/imperialpalace/web/HotelController.java` (`/presenca/heartbeat`, `/presenca/online`), `src/test/java/com/imperialpalace/web/PresencaTest.java` (novo), `frontend/src/api.ts` (`Presenca`, `heartbeatPresenca`, `getPresenca`), `frontend/src/App.tsx` (hook, selo no cabeçalho, contadores no mapa e no detalhe, ícone `Olho`), `frontend/src/i18n.ts` (3 chaves × 5 idiomas), `frontend/src/styles.css` (`.presenca-selo`, `.presenca-bolinha`, `.presenca-quarto`, `.presenca-detalhe`, compacto no celular).

## 30. Segunda revisão de qualidade — comprovante com QR, retentativa, trava de data, saldo, limpeza e RBAC (03/12/2026)

**O que mudou.** A segunda revisão de qualidade (pagamento/concorrência, check-in/check-out + limpeza, RBAC) encontrou 8 lacunas; todas foram fechadas. **A trava de reserva continua 15 minutos** — a história dizia 10, mas 15 min é a regra do produto, documentada e aprovada; nada foi mudado nesse ponto.

1. **Comprovante com QR Code.** Depois do pagamento aprovado, a confirmação do pagamento e a "Minha estadia" mostram o comprovante: QR Code com `IMPERIAL PALACE|RESERVA:<id>|QUARTO:<n>|HOSPEDE:<nome>|CHECKIN:<data>|CHECKOUT:<data>|TOTAL:<total>|CHAVE:<chave>` (só texto, nada de cartão), mais os dados da reserva (código, quarto, hóspede, datas, total, valor pago, pago com, chave digital). Reusa o pacote `qrcode` do PIX. O fluxo de pagamento não mudou.
2. **Retentativa após cartão recusado.** O cartão de teste recusado é o `4000 0000 0000 0002` (o `4111…0002` falha no Luhn e dá 400, não recusa). A recusa (HTTP 402) deixa a reserva em `CHECKIN_BLOQUEADO` com a mensagem "Tente outro cartão ou pague com PIX — a reserva continua aguardando pagamento e o check-in e a chave digital ficam bloqueados até a confirmação do pagamento." Pagar de novo com o 4111 na MESMA reserva volta a PAGA, com chave nova. Na "Minha estadia" há o botão "Pagar novamente" na reserva bloqueada; o timer da trava não aparece mais para ela.
3. **Trava de data no check-in.** Check-in online E check-in de recepção bloqueados antes da data da reserva (409, mensagem com a data de chegada: "O check-in só abre no dia da chegada (10/12/2026). Sua chegada é 10/12/2026 — volte nesse dia."). A trava de pagamento continua. A tela do check-in online também avisa antes e desabilita o botão.
4. **Alerta de saldo pendente no check-in.** Se a reserva PAGA tiver saldo restante > 0 (consumos/pedidos, ex.: água do frigobar R$ 8), o check-in online mostra o alerta com o valor e o botão "Quitar o saldo agora" (abre o pagamento só do saldo, cartão ou PIX). O check-in de recepção mostra o alerta com o valor no painel (o saldo é pago no check-out digital, que já cobra o restante). Novo endpoint `POST /api/reservas/{id}/quitar-saldo` (dono ou equipe; cartão cobra na hora, PIX confirma na hora na demonstração).
5. **Ciclo de limpeza.** O quarto ganhou os campos `emLimpeza`, `limpezaDesde`, `limpezaReservaId`, `limpezaMarcadaPor` e `limpezaConcluidaEm`. Ao fazer check-out (digital, de recepção ou pela assistente), o quarto entra em "Aguardando Limpeza": aparece assim no mapa (âmbar, legenda "Em limpeza" que já existia), fica BLOQUEADO para novas reservas (409 + quarto sugerido) e aparece como pendente no painel da Governança. A ação "Limpeza concluída" (só os 4 cargos da Governança: Governanta, Camareira, Auxiliar de Limpeza, Encarregado de Lavanderia) registra quem marcou e quando, avisa a Recepção (alerta + notificação) e SÓ ENTÃO o quarto volta a "Disponível". Reservas futuras do mesmo quarto continuam valendo — só o período de limpeza bloqueia novas reservas imediatas (check-in até hoje).
6. **RBAC nas APIs e no painel.** `GET /equipe/painel` e `GET /equipe/alertas` exigiam token nenhum — agora exigem (401 sem token, 403 para hóspede). `GET /equipe/painel` não aceita mais o parâmetro `perfil`: o perfil vem do cargo de quem chamou (Spa pedindo `perfil=recepcao` recebe o perfil "spa", sem totais). O seletor de perfil do painel foi removido — a fila é a do cargo, com o rótulo "Sua fila: …". **Financeiro:** só Proprietário, Gerente Geral e Gerente Financeiro veem os números (`AuthService.FINANCEIRO` + `podeVerFinanceiro`); os demais da liderança (ex.: Gerente de Spa) recebem o painel sem receita/lucro/despesas/financeiroMensal e sem as abas financeiro/relatórios — a visão deles virou o painel operacional (tarefas, alertas, limpezas). Sem valores fixos inventados: sem financeiro, mostra "—" em vez de R$ 326.400. `salvarPainelAdmin` rejeita mudança de campo financeiro por quem não vê financeiro (403). O `meuPainel` do Concierge não vazava mais os totais (`linhasReserva(reservas, false)`).
7. **Preço e desconto só para Gerente Geral.** `POST /admin/quartos` (criar) e a mudança da diária em `PUT /admin/quartos/{numero}` agora são só do Gerente Geral (403 para os outros 3 cargos que gerenciam quartos; eles editam só nome, tipo, vista e descrição). Novo endpoint `POST /admin/quartos/{numero}/desconto` (liderança): Gerente Geral aplica 0–30%, os outros da liderança no máximo 15% (acima, 403). O desconto fica guardado no quarto (`descontoPercentual`), a diária com desconto (`diariaEfetiva()`) aparece na hora no mapa (com a base riscada) e na reserva (o preço fica travado no valor da reserva). Sem sistema de cupons.
8. **5 idiomas.** 19 chaves novas (`comprovante`, `comprovanteQrDica`, `reserva`, `quarto`, `pagoCom`, `pagarNovamente`, `saldoPendente`, `saldoPendenteDetalhe`, `quitarSaldo`, `checkinAntesData`, `checkinAntesDataDetalhe`, `quartoEmLimpeza`, `quartoEmLimpezaDetalhe`, `quartoAguardandoLimpeza`, `limpezaConcluida`, `limpezasPendentes`, `descontoDiaria`, `descontoAplicado`, `aplicarDesconto`) em PT/EN/ES/FR/DE.

**Testes.** 110/110 passando (95 antigos + 15 novos: `LimpezaDescontoTest` — 7 testes: retentativa após recusa, trava de data online e de recepção, saldo no check-in + quitar, ciclo de limpeza completo (digital e de recepção), desconto e teto de 15%, criar quarto e diária só do GG; `RbacEquipeTest` — 8 testes: 401/403 em `/equipe/painel` e `/equipe/alertas`, perfil ignorado, financeiro sem valores para o Spa e com valores para o GG, criar quarto e diária só do GG, teto de desconto, concluir limpeza só da Governança, campos do comprovante, check-in antes da data via API). Frontend compila (`tsc + vite`, 55 módulos, bundle novo `index-DFdEtlT7.js`).

**Verificação (ao vivo, 03/12/2026, porta 8081).** (a) Trava: reserva do 402 (03–05/12, R$ 1.716) → segunda tentativa no mesmo quarto/datas → 409 "O quarto 402 já está ocupado nesse período. Que tal o quarto 405?". (b) Cartão `4000…0002` → 402, CHECKIN_BLOQUEADO com a mensagem para tentar outro cartão/PIX; pagar de novo com 4111 na mesma reserva → PAGA, chave IP-403-61CCAB, total 2.090,00 (403, 2 noites). (c) Reserva futura (404, 10–12/12) paga → check-in online 409 e check-in de recepção 409, ambos com a data 10/12/2026. (d) Ciclo completo duas vezes (recepção e digital): check-in de recepção (402, hoje) → check-out → mapa `emLimpeza: true`, nova reserva do 402 bloqueada, painel da Governança com a pendência; recepcionista concluir → 403, governanta concluir → 200 com "Governanta (governanta@imperialpalace.com)" e a hora; mapa `emLimpeza: false`, reserva nova funciona. Saldo: pedido "Água — frigobar" → saldo 8,00; check-in online devolve `saldoRestante: 8.00` e a mensagem com o alerta; quitar-saldo com cartão → saldo 0,00, valor pago 1.724,00. (e) RBAC: sem token `/admin/painel` 401 e `/equipe/painel` 401; hóspede 403 nos dois; Spa `/admin/painel` sem receita/lucro/despesas e `/equipe/painel?perfil=recepcao` devolve perfil "spa" sem total; GG vê receita 326.400/lucro 88.300; recepção criar quarto 403 e mudar diária 403; GG mudar diária do 402 para 600 → mapa 600; desconto 20% por recepção 403 e por Spa 403 (teto 15%), Spa 15% → diária efetiva 510,00, GG 20% → 480,00 no mapa (base 600). Banco limpo depois do teste: 0 reservas ativas, 0 de 24 ocupados, nenhum quarto em limpeza; pontos da conta demo `cliente@` resetados para 1.716. **Limites honestos:** o comprovante com QR e os botões novos ("Pagar novamente", "Limpeza concluída", desconto) foram verificados por código + bundle servido e pelas APIs ao vivo — não por clique em cada botão dentro do navegador; o check-in de recepção não marca `checkinFeito` nem credita pontos (comportamento pré-existente, mantido); no painel da equipe, o alerta de saldo do check-in de recepção aparece com o valor, mas o pagamento do saldo ali dentro é feito pelo app do hóspede ou no check-out — não há botão de pagar na hora no painel.

Arquivos: `src/main/java/com/imperialpalace/model/Quarto.java` (campos de limpeza e desconto, `diariaEfetiva()`), `src/main/java/com/imperialpalace/auth/AuthService.java` (`FINANCEIRO`, `LIMPEZA_CARGOS`, `podeVerFinanceiro`, `ehGerenteGeral`, `podeMarcarLimpeza`, `perfilEquipe`, `semFinanceiro`, `meuPainel` do Concierge e da Governança), `src/main/java/com/imperialpalace/service/HotelService.java` (limpeza, desconto, trava de data, saldo, quitar-saldo, diária só do GG), `src/main/java/com/imperialpalace/web/HotelController.java` (`/equipe/painel`, `/equipe/alertas`, `/equipe/limpeza/{numero}/concluir`, `/admin/quartos/{numero}/desconto`, `/reservas/{id}/quitar-saldo`), `src/main/java/com/imperialpalace/payment/DemoPaymentProvider.java` (mensagem de recusa), `src/test/java/com/imperialpalace/service/LimpezaDescontoTest.java` (novo), `src/test/java/com/imperialpalace/web/RbacEquipeTest.java` (novo), `frontend/src/api.ts` (novas funções e tipos), `frontend/src/Booking.tsx` (`ComprovanteQr`, modo saldo, mensagens de retentativa, alerta de saldo e trava de data no check-in, aviso de limpeza no check-out), `frontend/src/Stay.tsx` ("Pagar novamente", comprovante, aviso de saldo), `frontend/src/App.tsx` (mapa com limpeza e desconto, detalhe com aviso), `frontend/src/Admin.tsx` (sem seletor de perfil, painel operacional, limpezas, check-in/check-out no painel, desconto na diária, diária só do GG, sem fallback financeiro), `frontend/src/i18n.ts` (19 chaves × 5 idiomas), `frontend/src/styles.css` (`.mapa-quarto.limpeza`, `.pill-limpeza`, `.comprovante`, `.comprovante-qr`).

## 31. Aba Configurações — perfil, segurança, acessibilidade, privacidade, cartões (03/12/2026)

**O que mudou.** Nova aba **"Configurações"** dentro de "Minha estadia" (8ª aba, para o hóspede) e como janela própria a partir do menu do usuário (para a equipe, que não tem "Minha estadia"), com 5 sub-seções:

1. **Perfil.** Ver e editar nome, telefone, documento (CPF com dígitos verificadores ou passaporte 6–20 alfanuméricos) e data de nascimento. Validações: nome obrigatório, telefone com DDD (10 ou 11 dígitos), data de nascimento não futura. A nota do aniversário aparece junto ao campo (mês do aniversário = pontos em dobro no Clube Imperial). Troca de e-mail em formulário próprio: formato válido, e-mail único (duplicado → 409), e o login passa a ser o novo e-mail — a tela avisa isso. A troca migra reservas, cartões salvos e notificações para o e-mail novo e atualiza as sessões abertas (a conta antiga é apagada; a senha, o plano e os pontos vão junto).
2. **Segurança.** Trocar senha: exige a senha atual correta, mínimo de 6 caracteres, confirmação igual e senha nova diferente da atual (400 com mensagem clara em cada caso); o hash é BCrypt, o mesmo da criação de conta. A senha nunca é devolvida em nenhuma resposta. Mostra a sessão atual (nome, e-mail e cargo). Aviso para contas da equipe: a senha é compartilhada por cargo — trocar muda para todo mundo que usa aquele cargo.
3. **Acessibilidade.** Fonte grande, alto contraste, reduzir animações e idioma — e funcionam de verdade: aplicam na hora (classes no `html`: fonte-base 112,5%, cores de contraste, animações zeradas) e ficam guardados na conta (`configJson`), então continuam quando o usuário entra de novo (o `App.tsx` aplica ao trocar a sessão). O seletor de idioma reusa a mesma lógica do cabeçalho e o idioma escolhido também fica guardado na conta.
4. **Privacidade.** Preferências de notificações (e-mail, SMS, push) e consentimento de marketing, guardadas na conta. "Baixar meus dados" exporta perfil, plano e pontos, reservas com consumos, cartões (só bandeira e últimos 4 dígitos) e configurações como JSON para download — sem senha nem hash. "Excluir minha conta" em duas etapas (botão → confirmação): **regra escolhida — bloqueia com 409 se houver reserva ativa** (TRAVADA, AGUARDANDO_PIX, PAGA ou CHECKIN_BLOQUEADO), dizendo qual é a reserva e que é preciso cancelá-la antes; sem reserva ativa, apaga a conta, as reservas (canceladas/concluídas), os cartões e as notificações, e invalida as sessões.
5. **Cartões salvos.** Reusa a aba "Meus cartões" que já existia (ver, excluir, adicionar) — só bandeira e últimos 4 dígitos, nunca o número completo. Para a equipe a sub-seção não aparece (cartões e Clube Imperial são de hóspede).

**Backend.** `Conta` ganhou `telefone`, `documento`, `documentoTipo` e `configJson` (colunas anuláveis — o `ddl-auto=update` cria sem apagar nada). Novos endpoints, todos exigindo token e operando só na própria conta (401 sem token): `POST /conta/perfil`, `POST /conta/email`, `POST /conta/senha`, `POST /conta/config`, `GET /conta/exportar`, `DELETE /conta` (com `{confirmar: true}`); `GET /conta` agora devolve também telefone, documento e `config`. Nada de expor senha ou dados de outra conta.

**Correção encontrada no caminho (fora do escopo, mas ao vivo).** O teste ao vivo falhou ao reservar o 402: o quarto estava com `tipo` null e `capacidade` 0 no banco — ninguém conseguia reservar o 402. Causa: `atualizarQuarto` sobrescrevia TODOS os campos com o que vinha na requisição, então mandar só a diária (como a revisão de qualidade fez ao vivo) apagava tipo, nome, descrição, vista, capacidade, metragem e foto. Corrigido para atualização parcial (só muda o campo que veio; diária continua só do Gerente Geral). O 402 foi restaurado no banco ao vivo (Suíte Vista Piscina, capacidade 3, diária R$ 780). Teste de regressão incluído.

**5 idiomas.** 39 chaves novas (`configuracoes`, `configPerfil`, `configSeguranca`, `configAcessibilidade`, `configPrivacidade`, `configCartoes`, `configTelefone`, `configDocumento`, `configTipoDocumento`, `configCpf`, `configPassaporte`, `configNascimentoNota`, `configEmailAviso`, `configSenhaAtual`, `configSenhaNova`, `configSenhaConfirmar`, `configTrocarSenha`, `configSenhaTrocada`, `configSessaoAtual`, `configFonteGrande`, `configAltoContraste`, `configReduzirAnimacoes`, `configIdioma`, `configNotifEmail`, `configNotifSms`, `configNotifPush`, `configMarketing`, `configBaixarDados`, `configBaixarDadosNota`, `configExcluirConta`, `configExcluirContaNota`, `configExcluirConfirmar`, `configExcluirConfirma2`, `configContaExcluida`, `configPerfilSalvo`, `configDadosBaixados`, `configCartoesNota`, `dataNascimento`, `configTrocarEmail`, `configSenhaEquipe`, `configAcessibilidadeNota`) em PT/EN/ES/FR/DE.

**Testes.** 117/117 passando (110 antigos + 6 novos em `ConfiguracoesTest`: perfil com CPF válido/inválido e telefone, senha com atual errada/certa, e-mail duplicado e migração de reserva, config salva e persistida, exportação sem senha, exclusão bloqueada com reserva ativa e liberada após cancelar; + 1 novo em `RbacEquipeTest`: atualização parcial de quarto não apaga campos). Frontend compila (`tsc + vite`, bundle novo `index-BCmzVBQ_.js`).

**Verificação (ao vivo, 03/12/2026, porta 8081).** Conta de teste criada → perfil editado (nome, telefone 11999998888, CPF 11144477735, nascimento 10/05/1990) → CPF inválido 400 → senha errada 400, senha trocada, login com a antiga 401 e com a nova 200 → e-mail duplicado 409, e-mail trocado, login com o novo 200 → fonte grande + alto contraste + idioma EN salvos e persistidos no `GET /conta` → reserva 402 criada → exportação com perfil e reserva, sem senha nem hash → excluir com reserva ativa 409 (com o motivo) → cancelou → excluiu, login 401. Bundle servido contém as rotas (`/api/conta/perfil`, `/senha`, `/email`, `/config`, `/exportar`) e os textos ("Baixar meus dados", "Excluir minha conta", "Trocar senha", "Fonte grande", "Alto contraste"). Correção parcial ao vivo: PUT só com a diária no 405 → 800, com tipo/capacidade/metragem intactos; restaurado para 780. Banco limpo depois do teste: 0 reservas ativas, 0 de 24 ocupados; contas de teste apagadas. **Limites honestos:** a aba em si (cliques, fonte grande visível na tela) foi verificada por API + bundle servido, não por clique no navegador — falta a conferência visual no celular do Fabiano; as configurações da equipe foram verificadas por código e pelos testes de backend, sem alterar a conta de equipe ao vivo; a troca de senha de um cargo da equipe muda a senha de demonstração daquele cargo para todo mundo.

Arquivos: `src/main/java/com/imperialpalace/model/Conta.java` (telefone, documento, documentoTipo, configJson), `src/main/java/com/imperialpalace/auth/AuthService.java` (perfil, e-mail com migração, senha, config, exportar, excluir), `src/main/java/com/imperialpalace/web/HotelController.java` (endpoints `/conta/*`, `contaView`), `src/main/java/com/imperialpalace/service/HotelService.java` (atualização parcial de quarto), `src/test/java/com/imperialpalace/web/ConfiguracoesTest.java` (novo), `src/test/java/com/imperialpalace/web/RbacEquipeTest.java` (regressão parcial), `frontend/src/api.ts` (ConfigConta, funções, `aplicarAcessibilidade`), `frontend/src/Config.tsx` (novo: `Configuracoes` + `ConfigModal`), `frontend/src/Stay.tsx` (aba `config`, `CartoesTab` exportado), `frontend/src/App.tsx` (botão Configurações no cabeçalho e no menu mobile, aplica acessibilidade na sessão), `frontend/src/i18n.ts` (39 chaves × 5 idiomas), `frontend/src/styles.css` (`.fonte-grande`, `.alto-contraste`, `.reduzir-animacoes`, `.config-subtabs`, `.danger-zone`, `.btn-perigo`).

## 32. Remoção de todos os logins de hóspedes (04/12/2026)

**O que mudou.** A pedido do Fabiano ("remove todos os logins dos hospedes", confirmado com "so tira" depois de avisado que a conta dele seria apagada junto): **não existe mais nenhuma conta de hóspede** no site. O seed da conta demo (`cliente@imperialpalace.com`) foi removido de `AuthService.semearContasEquipe` — um banco novo nasce só com os 32 cargos da equipe. As contas de hóspede que existiam no banco ao vivo foram apagadas pelo próprio fluxo de exclusão de conta (`DELETE /conta` com `{confirmar: true}`, que apaga reservas, cartões e notificações da conta e invalida as sessões). **"Criar conta" continua existindo** — só os logins existentes foram removidos; um hóspede novo ainda pode se cadastrar. Os 32 logins da equipe (senha `imperial123`) não foram mexidos.

**Contas apagadas no banco ao vivo (Java).** `cliente@imperialpalace.com` (Cliente, demo) — 16 reservas de histórico apagadas junto (todas CANCELADA, exceto 3 CONCLUIDA: 405 em 03–05/12, 402 em 03–05/12 e 402 em 03–05/12; nenhuma ativa, nada precisou ser cancelado); `outro.live.teste@email.com` (Outro Hospede, resto de verificação ao vivo) — sem reservas. Depois: 32 contas (só equipe), 0 hóspedes, 0 reservas ativas. Ficam 3 linhas de reservas CANCELADA sem conta (criadas quando visitante ainda podia reservar sem login) — inertes, sem efeito no mapa.

**Testes.** 117/117 passando. Os 7 arquivos que usavam a conta demo passaram a criar a própria conta de hóspede: `AdicionaisHistoriasTest` e `LimpezaDescontoTest` criam via `auth.cadastroCliente` num `@BeforeEach`; `ReservaAuthTest`, `ConsultaReservaTest` e `RbacEquipeTest` criam via `POST /api/auth/cadastro-cliente` num `@BeforeEach` (e-mail único com UUID); `AuthServiceTest` cria o hóspede no teste (`clienteNaoVePainelDaEquipe`, `loginSoAceitaSenhaDeDemonstracao` agora afirma que a senha demo NÃO entra na conta de hóspede) e o teste de contagem virou `todosOs32CargosExistemComAcessoIndividualPorEmail` (32, sem o cliente); `ConfiguracoesTest` usa `recepcionista@imperialpalace.com` como alvo do e-mail duplicado. Nenhuma referência a `cliente@imperialpalace.com` resta em `src/`, `frontend/src/` ou `docs/`.

**Verificação (ao vivo, 04/12/2026, porta 8081).** Login `cliente@imperialpalace.com` → 401; login `outro.live.teste@email.com` → 401; login `recepcionista@imperialpalace.com` → 200; login `proprietario@imperialpalace.com` → 200; ocupação 0/24, 0 reservas ativas. Frontend compila (bundle `index-BCmzVBQ_.js`, sem mudança — nenhum código de tela precisou mudar).

Arquivos: `src/main/java/com/imperialpalace/auth/AuthService.java` (seed da conta demo removido), `src/test/java/com/imperialpalace/auth/AuthServiceTest.java`, `src/test/java/com/imperialpalace/service/AdicionaisHistoriasTest.java`, `src/test/java/com/imperialpalace/service/LimpezaDescontoTest.java`, `src/test/java/com/imperialpalace/web/ReservaAuthTest.java`, `src/test/java/com/imperialpalace/web/ConsultaReservaTest.java`, `src/test/java/com/imperialpalace/web/RbacEquipeTest.java`, `src/test/java/com/imperialpalace/web/ConfiguracoesTest.java`.

## 33. Preferências em 6 etapas — assistente (wizard) (04/12/2026)

**O que mudou.** A pedido do Fabiano (print da tela "O que você quer na sua estadia?"): a tela de preferências virou um **assistente em 6 etapas**, com abas clicáveis, progresso "Passo X de 6", Voltar / Próximo, "Pular" em cada etapa e "Salvar" no fim. **Cada etapa salva ao avançar** — nada se perde se fechar no meio. A etapa 1 é a tela atual, sem mudar (mesmos itens e textos). As respostas aparecem na aba "Preferências" de "Minha estadia", que agora mostra e edita TODAS as respostas, e no painel da equipe, junto à reserva, filtradas por cargo.

**As 6 etapas.** 1. **A estadia** (a atual): Massagens, Descontos, Frigobar, Café da manhã no quarto, Alergias ou restrições (+ texto das alergias). 2. **O que você gosta de tomar?**: água (com/sem gás), café, chá, suco natural, refrigerante, cerveja, vinho, espumante, drinks/coquetéis, leite; "não bebo álcool" (desmarca e desabilita as bebidas alcoólicas); campo livre ("café forte, sem açúcar"). 3. **O que você gosta de comer?**: café da manhã (frutas, pães, ovos, tapioca...), dieta (vegetariano, vegano, sem glúten, sem lactose), pratos favoritos e doces; campo livre. Alergias ficam só na etapa 1 — não duplicadas. 4. **Como você gosta do quarto?**: travesseiro (macio/firme), temperatura (frio 18–20° / agradável 21–23° / quente 24°+), andar (alto/baixo/tanto faz), quarto silencioso, cama (king/queen/duas de solteiro), toalhas extras, blackout/cortina. 5. **Sua rotina**: horário de acordar, horário preferido da limpeza, "não perturbe", early check-in / late check-out. 6. **Lazer e serviços**: spa, piscina, academia, restaurante, transfer, passeios, trabalho (mesa/espaço para trabalhar).

**Onde aparece.** No cadastro ("Criar conta"), depois de criar a conta abre o assistente em modo modal; em "Minha estadia" → aba "Preferências", em modo aba (edita depois). O campo de data de nascimento foi REMOVIDO da aba Preferências — ele já existe em Configurações → Perfil (com a nota do mês de aniversário com pontos em dobro).

**Equipe (filtro no servidor).** `GET /equipe/painel` agora traz `preferencias` em cada linha de reserva, filtrada por cargo (só o que o hóspede respondeu — nada inventado): **alergias para TODOS** (segurança, em destaque vermelho com ⚠ no painel); bebidas/comidas para concierge, restaurante e recepcao; quarto/rotina para governanca, camareira e recepcao; lazer para spa, concierge e recepcao; **recepcao vê tudo**; mensageiro, financeiro, manutencao e seguranca veem só as alergias. No painel, cada linha tem um botão "Preferências" (Ver/Ocultar) com o resumo; sem respostas, mostra "Sem preferências informadas.".

**Backend.** As respostas continuam guardadas no `preferenciasJson` da conta (`POST /conta/preferencias` já existia; `GET /conta` devolve o JSON). Novo: `HotelService.preferenciasJsonDe(email)` + `preferenciasParaPerfil(json, perfil)` no `HotelController` (usa o `ObjectMapper` existente; JSON ausente/inválido → campo omitido). Endpoints com token e só na própria conta (401/403), como antes. Nada muda no cadastro, reserva, pagamento, check-in, limpeza, RBAC, presença ou Configurações.

**i18n.** 91 novas chaves × 5 idiomas (PT/EN/ES/FR/DE). A chave `lateCheckout` já existia e foi reaproveitada (sem duplicar). Os rótulos da etapa 1 viraram chaves com o texto em PT idêntico ao que estava fixo no código.

**Correção junto (encoding).** `pom.xml` ganhou `<project.build.sourceEncoding>UTF-8</project.build.sourceEncoding>`: sem ela, o compilador lia os fontes UTF-8 como ASCII no sandbox (locale POSIX) e os acentos dos testes ("sem glúten", "café") viravam "??". Os testes também passam o charset UTF-8 explícito nas requisições/respostas do MockMvc (o padrão Latin-1 gerava mojibake "glÃºten" na leitura).

**Correção junto (login da Governança).** Não existe `governanca@imperialpalace.com` — o login da Governança é `governanta@imperialpalace.com` (mesmo erro que o `recepcao@`, corrigido em 04/12). Os dois checklists de revisão de qualidade em `workspace/goals/imperial-palace-hotel-website/files/` foram corrigidos (`governanca@` → `governanta@`).

**Testes.** 122/122 passando (117 + 5 novos em `PreferenciasHospedeTest`): salvar as 6 etapas persiste na conta; pular uma etapa não apaga as outras; editar depois em Preferências salva a nova versão; POST sem token → 401; painel da equipe filtrado por cargo (concierge vê bebidas/comidas + alergias, sem quarto/rotina; governança vê quarto/rotina + alergias, sem bebidas; spa vê lazer + alergias, sem bebidas/quarto; hóspede → 403, sem token → 401). Frontend compila (bundle `index-B_ftA42y.js`).

**Verificação (ao vivo, 04/12/2026, porta 8081).** Conta de hóspede criada via "Criar conta" (API); etapas 1, 2, 4, 5 e 6 respondidas e a 3 pulada — `GET /conta` devolveu tudo (alergias "sem glúten", bebidas café/suco, "café forte, sem açúcar", travesseiro firme, lazer spa/piscina; sem `cafeManha`, confirmando o pulo). Reserva 402 10–12/12 paga com 4111 (PAGA, chave `IP-402-2CE315`). Painel: concierge vê bebidas/comidas/lazer + alergias; governanta vê quarto/rotina + alergias; gerente.spa vê lazer + alergias. Conta de teste excluída (`DELETE /conta` com `{confirmar: true}`); final: 0/24 ocupados, 0 reservas ativas, 32 contas (só equipe). Limite honesto: o assistente foi verificado ao vivo via API + bundle (as strings estão no bundle servido); os cliques nas 6 etapas no navegador foram verificados no artefato, não no Java.

Arquivos: `frontend/src/PreferenciasHospede.tsx` (novo), `frontend/src/componentesCompartilhados.tsx` (modelo `PrefsCompletas`, listas de opções, `PrefsResumo`), `frontend/src/i18n.ts`, `frontend/src/Auth.tsx` (`PrefsModal` usa o wizard), `frontend/src/Stay.tsx` (`PrefsTab` usa o wizard; data de nascimento removida), `frontend/src/api.ts` (`PreferenciasEquipe`), `frontend/src/Admin.tsx` (coluna Preferências + linha expandida), `frontend/src/styles.css`, `src/main/java/com/imperialpalace/service/HotelService.java`, `src/main/java/com/imperialpalace/web/HotelController.java`, `pom.xml` (encoding UTF-8), `src/test/java/com/imperialpalace/web/PreferenciasHospedeTest.java` (novo).

## 34. Cabeçalho refeito (limpo e alinhado)

**O que mudou.** A pedido do Fabiano (print do topo: "olha so como ficou poluido e torto"): o cabeçalho foi refeito por completo, desktop e celular. **Saiu do cabeçalho:** o botão "Consultar reserva" e o botão "Sair" solto — e o botão "Configurações" solto. **A área do usuário virou UM só chip** (nome + cargo) que abre um menu suspenso com Minha estadia (hóspede) ou Área administrativa (equipe), Configurações, Consultar reserva e Sair. No cabeçalho ficaram: logo, navegação, seletor de idioma, selo "on-line", sino e o chip do usuário + botão "Reservar". **Nada foi removido de verdade:** "Consultar reserva" continua no menu mobile e na tela de login (onde já existia); "Sair" e "Configurações" estão no menu do chip e no menu mobile.

**Alinhamento.** Todos os controles do cabeçalho agora têm a mesma altura (40px): idioma, selo de presença, sino (40×40), chip do usuário e botões (Entrar, Reservar) — antes cada um tinha uma altura (o botão Reservar tinha 50px, o chip não tinha altura definida, o sino era solto), e era isso que deixava tudo "torto". Espaçamento único (0,7rem) e padding do topo fixo (24px, antes 4vw). O menu do usuário fecha clicando fora (fundo transparente), clicando num item ou abrindo o sino — e abrir o sino fecha o menu (e vice-versa).

**Responsivo.** A navegação colapsa para o hambúrguer já em 1100px (antes só em 860px) — entre 861px e 1280px o cabeçalho não cabia com os 8 links + ações, e era daí que vinha o amontoado. O texto "on-line" some até 1200px (fica só bolinha + número). No celular (≤860px): logo + bolinha on-line + sino + hambúrguer — o chip do usuário some (tudo dele está no menu) e o botão "Entrar" do cabeçalho some (está no menu). Em telas ≤700px o respiro do cabeçalho encolhe (16px, gap 0,5rem) para nada ficar cortado — verificado em 360px e 390px.

**Testes.** 122/122 passando (nada novo — a mudança é só de apresentação; nenhum endpoint ou regra mudou). Frontend compila (bundle `index-DtDYmf8Y.js`).

**Verificação (ao vivo, porta 8081).** Capturas do cabeçalho em desktop (1280px) e celular (360px e 390px): nada cortado, nada torto, todos os itens alinhados na mesma linha; menu do usuário aberto com Minha estadia, Configurações, Consultar reserva e Sair; "Consultar reserva" acessível no menu mobile e na tela de login.

Arquivos: `frontend/src/App.tsx` (menu do usuário, sem os botões soltos), `frontend/src/styles.css` (altura uniforme 40px, menu suspenso, breakpoints 1100px/1200px/700px), `ADAPTACOES.md`.

## 35. Foto de perfil e bio (Configurações → Perfil)

**O que mudou.** A pedido do Fabiano ("nas confg eu quero estilo perfil conseguir colocar foto de perfil etc"): a aba Configurações → Perfil ganhou **foto de perfil** e o campo **"Sobre mim" (bio, até 140 caracteres)**. **Enviar foto:** escolher arquivo (e câmera no celular, via `capture="user"`), com prévia antes de salvar; o navegador já reduz a imagem para ~512px (JPEG 0,82) antes do envio, então a foto fica leve no banco. **Trocar** e **remover** a foto (volta para o avatar de iniciais). Validação: só JPG/PNG/WebP, no máximo 5 MB (no navegador e no servidor). **Onde a foto aparece:** no chip do usuário no cabeçalho (foto redonda no lugar das iniciais), no topo de "Minha estadia" (foto + nome + bio) e ao lado do nome do hóspede no painel da equipe (e no avatar do painel administrativo). Sem foto, continua o avatar de iniciais como antes. **Bio:** salva junto com o perfil, mostrada em "Minha estadia".

**Backend.** `Conta` ganhou `fotoUrl` (data URL, CLOB — a foto pode ter até 5 MB decodificados) e `bio` (140). Endpoint novo `POST /conta/foto` (token, só na própria conta — 401 sem token; não há parâmetro de conta alheia, então não há como alterar a foto de outro usuário) e bio dentro do `POST /conta/perfil` que já existia (limite de 140, 400 acima). `GET /conta` e o login devolvem `foto` e `bio`; a exportação ("Baixar meus dados") inclui bio e foto (é dado do próprio usuário; continua sem senha nem hash). As linhas do painel da equipe (`GET /equipe/painel` e `meuPainel`) incluem a foto do hóspede da reserva. **11 chaves novas × 5 idiomas.**

**Foto e GitHub.** A foto enviada NÃO vai para o GitHub (a ferramenta de push só aceita texto) — ela vive só no banco de cada versão. Num banco novo (ou num clone limpo) a conta nasce sem foto; a foto é dado do usuário, não código.

**Testes.** 130/130 passando (122 + 8 novos em `FotoPerfilTest`: upload válido persiste e volta no GET /conta e no login; sem token 401; tipo inválido e foto acima de 5 MB dão 400; remover volta vazio; bio com limite de 140; foto de outra conta não vaza; painel da equipe mostra a foto do hóspede). Frontend compila (bundle `index-BV3-eJng.js`).

**Verificação (ao vivo, porta 8081).** Conta de hóspede criada; upload da foto (hero.jpg real do projeto); GET /conta e login com a foto; bio salva e persistida ao recarregar; troca e remoção da foto (volta às iniciais); outra conta não vê a foto alheia; painel da equipe com a foto na linha da reserva. Conta de teste excluída no fim; banco limpo (0 reservas ativas, 0/24 ocupados).

Arquivos: `src/main/java/com/imperialpalace/model/Conta.java` (fotoUrl, bio), `src/main/java/com/imperialpalace/auth/AuthService.java` (salvarFoto, bio no perfil, foto nas linhas do painel e na exportação), `src/main/java/com/imperialpalace/web/HotelController.java` (POST /conta/foto, foto+bio no contaView e no login), `src/test/java/com/imperialpalace/web/FotoPerfilTest.java` (novo), `frontend/src/api.ts` (Conta/Sessao/PainelEquipeLinha, enviarFoto), `frontend/src/Config.tsx` (foto com prévia e redimensionamento, bio), `frontend/src/App.tsx` (foto no chip), `frontend/src/Stay.tsx` (foto + bio no topo de Minha estadia), `frontend/src/Admin.tsx` (foto na tabela da equipe e no avatar do painel), `frontend/src/i18n.ts` (11 chaves × 5 idiomas), `frontend/src/styles.css` (foto-perfil, user-chip-foto, stay-perfil, foto-mini), `ADAPTACOES.md`.

## 36. Assistente — "quando o quarto vai ser liberado?" não vira mais reserva (04/12/2026)

Bug: o hóspede tinha acabado de reservar o 404 (chegada 06/12) e perguntou no chat "quando o quarto 404 vai ser liberado?" — a assistente respondeu como se ele quisesse FAZER uma reserva ("Perfeito! Vou fazer a reserva do quarto 404... Quais são as datas da estadia?"). Causa dupla: (1) `detectarIntencao` só casava "fica livre / ficar livre / livre quando..." e "vai ser liberado" não casava nenhum padrão, caindo no ramo 'quartos'; (2) `enviar` testava `ehPedidoReserva` ANTES de `construirResposta`, então qualquer pergunta que também casasse os padrões de reserva virava fluxo de reserva.

- `frontend/src/assistenteIntencao.ts` (novo): `norm`, `ehPedidoReserva`, `detectarIntencao` e `extrairQuarto` saíram de `Assistant.tsx` para este módulo puro (sem React/API), testável em Node; `detectarIdioma`, `detectarPlano` e `detectarItemMenu` vieram junto porque `detectarIntencao` depende deles. `Assistant.tsx` importa de lá; `detectarIntencao` agora recebe a lista do frigobar como parâmetro. Comportamento ao mover: idêntico.
- Novo `ehPerguntaLiberacao` (5 idiomas, com contexto de quarto obrigatório — número de 3 dígitos ou quarto/room/habitacion/chambre/zimmer): "vai ser liberado", "vai ficar livre", "desocupa", "quando libera o quarto", "be/become free", "is free", "se libera", "queda libre", "sera (t-elle) libre", "wird/ist frei" e o padrão genérico "quando/when/cuando/quand/wann + livre/libre/free/frei/liberado". "Quando a chave é liberada?" NÃO casa (sem quarto) e continua caindo em 'checkin'. Os padrões antigos sem quarto ("disponível a partir de quando?", "quando fica livre?") foram mantidos como fallback. `detectarIntencao` checa `quartoLivre` antes de 'reservar', como antes.
- Blindagem em `ehPedidoReserva`: retorna false para pergunta de liberação (defesa em profundidade, porque `enviar` chama `ehPedidoReserva` independentemente de `detectarIntencao`).
- Ramo `quartoLivre` em `construirResposta`: se o hóspede logado tem reserva ativa naquele quarto, responde com a reserva dele (nova chave `iaRespQuartoLivreProprio`, 5 idiomas, {quarto} {ci} {co} {codigo}) e ação 'estadia'; senão, mantém o comportamento atual (`iaRespQuartoLivreAgora` / `iaRespQuartoLivreData` com `proximaLivre`).
- De quebra — aviso de reserva duplicada: em `iniciarFluxo`, depois de extrair o quarto e antes de pedir as datas, se o hóspede já tem reserva ativa naquele quarto, não inicia o fluxo e avisa (nova chave `iaResJaReservado`, 5 idiomas) com ação 'estadia'. "Quarto ocupado nas datas pedidas" (de outro hóspede) continua sendo tratado por `verificarDisponibilidade`/`iaResOcupado` com sugestão de outro quarto.
- Teste de classificação em Node: `frontend/src/assistenteIntencao.test.ts` (compila o módulo com o `tsc` local e roda asserções em Node) — 25/25: os 8 casos de liberação em 5 idiomas, "quando a chave é liberada?" → 'checkin', "reserva o 404/402 pra mim" e "quero reservar o 404" → 'reservar' com `ehPedidoReserva` true, e regressão dos padrões antigos.
- Verificado ao vivo (porta 8081, build novo, Chrome headless, chat real): conta de hóspede criada, 404 reservado 06–08/12 e pago com 4111 (PAGA, chave IP-404-91A2AC). "quando o quarto 404 vai ser liberado?" → "Você mesmo reservou o quarto 404 — chegada 06/12/2026, saída 08/12/2026 (código d234e78f). Quer ver sua estadia?" com botão "Minha estadia" (não pergunta as datas). Como visitante, a mesma pergunta → "O quarto 404 está livre agora — diária de R$ 1.250,00..." (dado real: a reserva só começa 06/12). "reserva o 402 pra mim" continua iniciando o fluxo ("Perfeito, o quarto 402! Para quais datas?"). "reserva o 404 pra mim" com a reserva ativa → "Você já tem uma reserva no quarto 404...". Reserva de teste cancelada e contas de teste apagadas; banco limpo (0 reservas ativas, 0/24 ocupados, 32 contas só Equipe).
- Testes: `mvn test` 130/130; `npm run build` sem erro de TS. O artefato Muse foi corrigido em paralelo por outro agente; aqui só o projeto Java + GitHub.

## 37. Pagamento real via Asaas — PIX e cartão (04/12/2026)

Pedido do Fabiano ("pode adicionar no site"): o site passa a pagar de verdade pelo Asaas (API v3), PIX + cartão, nas duas versões. Boleto fica para depois, se ele pedir. A conta Asaas dele é de PRODUÇÃO e ainda aguarda o envio/aprovação dos documentos de identificação — por isso o trabalho é SANDBOX PRIMEIRO: sem chave de sandbox (ainda não fornecida), o site nasce em modo demonstração e o código Asaas fica pronto para trocar de ambiente só mudando a configuração. NUNCA foi feita cobrança real com a chave de produção em teste — a única chamada à API de produção foi uma leitura de saldo (R$ 0,00) pelo conector documentado.

- Ativação (nunca cole a chave no código): `PAYMENT_PROVIDER=asaas ASAAS_API_KEY=<chave> ASAAS_SANDBOX=true|false ASAAS_WEBHOOK_TOKEN=<token 32–255 caracteres>`. Sem `ASAAS_API_KEY`, o site volta para o modo DEMONSTRAÇÃO com um aviso no log, sem quebrar. `ASAAS_SANDBOX=true` é o padrão. `ASAAS_BASE_URL` é opcional (para apontar para um servidor de testes). Documentado em `application.properties` (só comentários, sem segredos) e no `COMO-RODAR.md`. O conector está documentado em `~/workspace/custom-connectors/custom.asaas/CONNECTOR.md` (endpoints, webhooks, erros e limites).
- Novo `AsaasPaymentProvider` (API v3, header `access_token`): PIX — cria o cliente (reutiliza o id guardado na conta, `Conta.asaasCustomerId`), cria a cobrança (billingType PIX, vencimento hoje, `externalReference` = id da reserva) e busca o QR Code real (payload copia-e-cola + imagem base64); cartão — os dados vão direto na criação da cobrança (`creditCard` + `creditCardHolderInfo`), sem tokenizar antes; parcelas 1–12x com `value` = valor da parcela, `totalValue` = total e `installmentCount` = n (interpretação da referência "Create Installment" — confirmar no sandbox); cartão recusado → HTTP 400 e a cobrança não é persistida (o site mantém o fluxo atual: 402 → CHECKIN_BLOQUEADO + "Pagar novamente"); cobrança aprovada pode trazer `creditCardToken`, guardado no cartão salvo (`CartaoSalvo.tokenAsaas`) para pagar depois sem digitar o número; cartão salvo com token cobra por `creditCardToken`, sem os dados. `remoteIp` (obrigatório no cartão) vem do controller (X-Forwarded-For ou remoteAddr). O número do cartão passa pelo nosso servidor e vive só na memória da requisição (nunca guardado, nunca em log, nunca na resposta) — o Asaas não tem tokenização no navegador. Timeout de 60 s no cartão, 15 s nos demais; `User-Agent: ImperialPalace/1.0`; nunca loga chave nem número de cartão.
- `PaymentProvider` estendido: `Pagador` (nome, documento, documentoTipo, e-mail, telefone, clienteExternoId, remoteIp), `CartaoDados` (número, titular, validade, cvv), `criarPix(reservaId, valor, pagador)`, `cobrarCartaoDados`, `cobrarCartaoToken` (default recusa pedindo o número), `consultarStatusPagamento(externoId)`, `cancelarPagamento(externoId)`, `confirmacaoImediataPix()` (default false; o demo devolve true). `PaymentResult` ganhou `pixQrCodeImagem`, `pagamentoExternoId`, `clienteExternoId` e `cartaoToken`. `Reserva` ganhou `pagamentoExternoId`, `pixQrCodeImagem` (@Lob), `pixDiferencaExternoId`, `pixDiferencaQrCodeImagem` (@Lob) e `pagamentoSaldoExternoId`; `ReservaRepository` ganhou `findByPagamentoExternoId`, `findByPixDiferencaExternoId` e `findByPagamentoSaldoExternoId`.
- Serviço (`HotelService`): `pagarCartao`/`pagarDiferencaCartao` passam `CartaoDados` + `Pagador` (com `remoteIp`); `pagarComCartaoSalvo` usa o token quando há `tokenAsaas` (sem token no modo Asaas, recusa pedindo o número, em vez de bloquear a reserva); `gerarPix`/`gerarPixDiferenca` guardam copiaCola + imagem + id externo + cliente na conta; `simularPixPago`/`simularPixDiferencaPago` recusam quando há cobrança externa real (defesa: a confirmação é automática); `pagarSaldoRestante` com PIX real NÃO confirma na hora — registra o PIX pendente (copiaCola + imagem + id externo + expira 30 min) e devolve ZERO; `checkoutDigital` com PIX de saldo pendente devolve `aguardandoPix: true` sem concluir o check-out (o front faz polling e o cliente chama o check-out de novo depois); novo `consultarStatusPagamento(id)` (verifica expiração, consulta o Asaas e confirma: principal → `liberarPagamento`, diferença → `quitarDiferenca`, saldo → `confirmarSaldoPix`); novo `confirmarPagamentoAsaas(pagamentoExternoId)` para o webhook (busca nos três campos); cancelamento best-effort da cobrança Asaas em `verificarExpiracoes` (PIX expirado) e em `cancelarReserva`. `salvarCartao` guarda o token quando o pagamento devolve um.
- Controller: `PagamentoCartaoReq`/`QuitarSaldoReq`/`CheckoutDigitalReq` ganharam `nomeTitular`, `validade` e `cvv` (opcionais); `GET /api/reservas/{id}/status-pagamento` (dono ou equipe) para o polling do PIX; `POST /api/asaas/webhook` (público, verifica `asaas-access-token` contra `asaas.webhook-token`/`ASAAS_WEBHOOK_TOKEN`, fail-closed se não configurado — sem token configurado, recusa tudo com 401; trata PAYMENT_RECEIVED/PAYMENT_CONFIRMED e responde ok sempre após a verificação); `reservaView` com `pixQrCodeImagem`, `pixDiferencaQrCodeImagem` e `pagamentoExternoId`; `/api/info` com o aviso Asaas.
- Frontend (`frontend/src/`): `api.ts` (novos campos na `Reserva`, dados do cartão em `pagarCartao`/`quitarSaldo`/`checkoutDigital`, `aguardandoPix` no retorno do checkout, novo `consultarStatusPagamento`); `Booking.tsx` (PagamentoModal: envia titular/validade/cvv; PIX com a imagem do Asaas quando presente, senão QR client-side; botão "Gerar PIX" vs "Gerar PIX de demonstração"; "Simular pagamento" só no demo; no Asaas, botão "Já paguei — verificar" + polling a cada 15 s + nota real; cartão salvo escondido quando `pagamento === 'ASAAS'`; modoSaldo/modoDiferenca com o mesmo tratamento; CheckoutModal: campos titular/validade/CVV + fluxo `aguardandoPix` com polling e reenvio); `i18n.ts` (chaves novas × 5: `gerarPix`, `gerarPixDemo`, `pixJaPaguei`, `pixVerificando`, `pixNotaReal`). A prévia visual do cartão, a detecção de bandeira e a validação Luhn no frontend não mudaram.
- Testes novos (17): `AsaasPaymentProviderTest` (9) contra um Asaas simulado EM MEMÓRIA (transporte fake injetável — ver abaixo), `PaymentConfigTest` (4) e `AsaasWebhookTest` (4, MockMvc, token certo/errado/ausente, id desconhecido e evento diferente). `mvn test` 147/147; `npm run build` sem erro.
- Limite do sandbox desta máquina (descoberto nos testes): o sandbox intercepta o TCP que sai da JVM ("Other TCP connections is turned off") — nem um servidor HTTP em localhost é alcançável a partir dos testes Java (curl e python alcançam, a JVM não). Por isso o provedor ganhou um seam de transporte (`AsaasPaymentProvider.Transporte`, implementação real `HttpClientTransporte`): os testes usam o fake em memória, que registra método/caminho/chave/corpo e devolve as respostas da API v3 — a lógica de montar e interpretar cada chamada é toda testada, menos o socket em si. A verificação ao vivo contra um Asaas simulado local também é impossível daqui pelo mesmo motivo. Verificado ao vivo em Java (porta 8081): modo DEMO — conta criada, 402 10–12/12 pago com 4111 em 3x (PAGA, chave IP-402-BCDDEE), 405 com PIX demo (AGUARDANDO_PIX → simular-pix-pago → PAGA, chave IP-405-D3085F), `GET /api/reservas/{id}/status-pagamento` antes e depois, webhook sem token configurado → 401 (fail-closed); modo ASAAS com chave de teste (`PAYMENT_PROVIDER=asaas ASAAS_API_KEY=test-key ASAAS_SANDBOX=true ASAAS_WEBHOOK_TOKEN=test-token`) — `/api/info` mostra `pagamento: ASAAS`, PIX devolve 409 com "Não consegui gerar o PIX: Falha ao falar com o Asaas" (sem rede para o sandbox daqui) e cartão recusado vira CHECKIN_BLOQUEADO (regra atual), webhook com token certo → 200 e com token errado → 401; servidor deixado em modo DEMO. Contas e reservas de teste apagadas; banco limpo (0 reservas ativas, 0/24 ocupados, 32 contas só Equipe).
- **Pendente (falta a chave do sandbox):** a verificação ao vivo no sandbox real — reserva 402 + PIX (QR real do Asaas) e cartão de teste do sandbox, confirmando PAGA + chave digital — e a confirmação da interpretação das parcelas (`value`/`totalValue`/`installmentCount`). Quando a chave de sandbox chegar (pelo cofre seguro, nunca no chat): rodar com `PAYMENT_PROVIDER=asaas ASAAS_API_KEY=<chave sandbox> ASAAS_SANDBOX=true` e testar. Para ir para produção depois que os documentos forem aprovados: trocar `ASAAS_SANDBOX` para `false` e a chave pela de produção (`$aact_prod_...`) — nada mais muda no código; o webhook só passa a valer quando o site tiver URL pública (cadastrar a URL no painel do Asaas com o mesmo token). Atenção: em produção, a tokenização direta do cartão precisa ser habilitada para a conta (pedir ao suporte do Asaas) — sem ela, só o sandbox aceita processar o cartão pela API.

## 38. Política de cancelamento, No-Show, manutenção e painel gerencial (07/12/2026)

Terceira revisão de qualidade (3 histórias). O que já existia foi verificado e reutilizado, não reconstruído: validação de sobreposição de datas (409 com sugestão de outro quarto), ciclo de limpeza (check-out → "Aguardando Limpeza", só a Governança conclui) e o cancelamento gratuito (antes, sempre sem multa). Regras de produto definidas pelo agente (o Fabiano pode contestar): janela gratuita de 48h antes do check-in; dentro da janela, multa de 1 diária (ou percentual do total, configurável); No-Show pela Recepção; KPIs e auditoria só para Gerente Geral e Proprietário.

- **História 1 — cancelamento e No-Show.** Novas entidades `PoliticaCancelamento` (id=1, janela 48h, modo DIARIA, percentual 50%) e `Auditoria`; `Reserva.Status.NO_SHOW` + campos `multaCancelamento`, `reembolsoRegistrado`, `canceladoEm`, `noShowEm`, `noShowPor`. `HotelService.calcularMulta`/`previsaoCancelamento` (horas até o início do dia do check-in, horário de Brasília), `cancelarReserva` com multa + tentativa de reembolso (demo/sem id externo: só registrado; Asaas: `PaymentProvider.reembolsar` best-effort via `POST /v3/payments/{id}/refund`), `marcarNoShow` (só Recepção/GG/Proprietário; exige PAGA, check-in passado, sem check-in feito — libera o quarto, aplica a multa de cancelamento tardio, nenhum ponto), `salvarPoliticaCancelamento` (só GG; janela 0–720h, percentual 1–100%). Controller: `GET /api/reservas/{id}/previsao-cancelamento`, `GET /api/reservas/consultar/previsao-cancelamento` (código+e-mail, sem login), `POST /api/reservas/{id}/no-show`, `GET/PUT /api/admin/politica-cancelamento`. Frontend: cancelamento em dois passos em `Stay.tsx` e `Consulta.tsx` — a prévia mostra total pago, multa e valor líquido antes da confirmação final; reservas canceladas/No-Show mostram multa e líquido. `i18n.ts` com as chaves novas × 5 idiomas.
- **História 2 — manutenção.** `Quarto` ganhou `emManutencao`, `manutencaoMotivo`, `manutencaoDesde`, `manutencaoPor`. `iniciarManutencao`/`encerrarManutencao` (Governança, Recepção e direção; encerrar vai para "Aguardando Limpeza", nunca direto para "Disponível"), `listarManutencoes`; `quartoOcupado` trata manutenção como ocupado em qualquer data e `mapaQuartos`/`proxima-livre` expõem `emManutencao`. Controller: `POST /api/equipe/manutencao/{numero}/iniciar|encerrar`, `GET /api/equipe/manutencoes`, e `manutencoes` no `/equipe/painel`. Frontend: mapa com pílula/classe laranja, quarto desabilitado e aviso ("Quarto em manutenção"), detalhe com warnbox e botão Reservar desabilitado; painel da equipe com seção "Em manutenção" (iniciar com motivo opcional, encerrar) e botão "Marcar No-Show" nas reservas PAGA sem check-in e com check-in vencido. A sobreposição de datas já existente foi só verificada (10–12 vs 11–13 → 409 + sugestão do 405).
- **História 3 — KPIs e auditoria.** `HotelService.kpis(periodo)` (hoje/7dias/mes) com dados reais das reservas: taxa de ocupação (diárias ocupadas / quartos×dias), reservas ativas/canceladas/no-show, receita, multas e reembolsos. `Auditoria` registra ator (e-mail + cargo), ação, entidade, valor anterior/novo e data/hora para: mudança de tarifa, desconto, cancelamento (com multa), check-in/out (online e recepção), check-out digital, política de cancelamento, manutenção início/fim, no-show, limpeza concluída e salvar painel admin. Acesso: `AuthService.podeVerGerencial` (GG + Proprietário); controller `GET /api/admin/kpis`, `GET /api/admin/auditoria` (401 sem token, 403 para os demais). Frontend: nova aba "Gerencial" no admin (só GG/Proprietário, na seção Financial) com filtro de período e 6 cartões de KPI + tabela de auditoria; formulário da política de cancelamento na aba Financeiro (leitura para quem vê o financeiro, edição só do GG).
- **Correção encontrada ao vivo (banco antigo):** o `status` da reserva era ENUM nativo do H2 criado com os valores antigos (sem NO_SHOW) e o `ddl-auto=update` não altera o tipo da coluna — o no-show quebrava com 500 no banco vivo (nos testes, com banco novo, passava). Novo `ReparoBanco` (`CommandLineRunner`): na inicialização, `ALTER TABLE reservas ALTER COLUMN status SET DATA TYPE VARCHAR(30)` (idempotente, com log). Depois do reparo, o no-show passou ao vivo. Atenção: qualquer enum novo no futuro precisa do mesmo cuidado — o reparo já converte a coluna, então o problema não volta para `status`.
- Testes novos (20): `CancelamentoManutencaoTest` (13, serviço: multa 0, multa de 1 diária, prévia, política percentual e 403, no-show e bloqueios, manutenção→limpeza, sobreposição 10–12 vs 11–13, KPIs por período, auditoria) e `GerencialTest` (7, MockMvc: KPIs/auditoria 401/403/200, política leitura/escrita, prévia logada e por consulta, no-show, manutenção no mapa). `HotelServiceTest` atualizado (construtor com os 2 repositórios novos). `mvn test` 167/167; `npm run build` sem erro de TS.
- Verificado ao vivo (porta 8081, modo DEMO): cancelamento 402 12–14/12 (5 dias antes) → CANCELADA, multa R$ 0,00, reembolso R$ 1.716,00; cancelamento 402 08–10/12 (< 48h) → prévia multa R$ 780,00, líquido R$ 936,00, depois CANCELADA com os mesmos valores; no-show 404 05–07/12 (R$ 2.750,00) pela Recepção → NO_SHOW, multa R$ 1.250,00, líquido R$ 1.500,00, quarto livre, registro na auditoria; no-show como hóspede → 403; sobreposição 402 10–12 vs 11–13 → 409 "O quarto 402 já está ocupado nesse período. Que tal o quarto 405?"; 403 em manutenção some dos livres (22 livres) e reserva direta → 409, mapa com `emManutencao: true`, encerrar → `emLimpeza: true`, concluir → livre de novo; KPIs GG hoje (taxa 0%, ativas 0, canceladas 4, no-show 1, receita R$ 0,00, multas R$ 2.030,00, reembolsos R$ 5.868,00) vs 7 dias/mês (taxa 1%, receita R$ 2.750,00); KPIs/auditoria sem token → 401, Recepção e Governança → 403, Proprietário → 200; política GET/PUT Recepção → 403; diária 402 780 → 810 como GG aparece na auditoria ("R$ 780,00 → R$ 810,00", responsável e horário) e foi restaurada para 780. Banco limpo no final (0 reservas ativas; as 5 de teste canceladas/no-show).
- Limite honesto: a tela (prévia do cancelamento, aba Gerencial, manutenção no mapa) foi verificada por build + API, não por clique no navegador — conferir no celular/computador do Fabiano. O reembolso Asaas real continua sem teste (falta a chave do sandbox, como antes).

## 40. Fólio/consumo e check-out com saldo, upgrade/realocação, precificação dinâmica e cupons (07/12/2026)

Quarta revisão de qualidade (3 histórias). O que já existia foi verificado e reutilizado, não reconstruído: "Pedir no quarto" (o hóspede pede minibar/room service e cai no fólio), "quitar saldo" (cartão ou PIX), check-out digital que paga o saldo restante e conclui, extras pré-agendados na reserva (spa, transfer, café), troca de quarto na mudança de datas, ciclo de limpeza ("Aguardando Limpeza" após check-out, só a Governança conclui), manutenção, desconto manual na diária (GG 0–30%, outros líderes até 15%) e descontos de plano (Essencial 10%, Plus 20%, Premium 30%). Não existia precificação por noite (diária fixa por quarto) nem cupons.

- **História 1 — lançamento de consumo na estadia (fólio) e fechamento de conta no check-out.** Novas regras: a equipe (Recepção, Spa, Concierge) lança consumos só em reserva HOSPEDADA (check-in feito, online ou na recepção — o check-in de recepção agora marca `checkinRecepcaoFeito`; antes, ele não marcava nada nem salvava, e o hóspede nunca ficava "hospedado" nem liberava a chave); cada lançamento registra descrição, valor, setor (Recepção, Spa ou Concierge), data/hora e responsável (cargo + conta logada); não-GG só lança no próprio setor (outros → 403). `HotelService.lancarConsumo` (overload com cargo/setor/usuário) e `POST /hospede/{id}/consumo` (só equipe; o caminho do hóspede continua sendo `/reservas/{id}/pedido`, sem a trava). O fólio soma diárias + extras + consumos − pago = saldo exato (`totalGeral`/`saldoRestante`). O check-out (digital e da Recepção) só conclui com o saldo zerado: `checkout`/`checkoutDigital` bloqueiam com 409 e a mensagem traz o valor ("Check-out bloqueado: saldo pendente de R$ 300,00 — quite o saldo antes de concluir." / "Saldo pendente de R$ 796,00 — escolha cartão ou PIX para quitar o saldo e concluir o check-out."); após `quitarSaldo`, conclui. Frontend: painel da equipe com "Lançar consumo" por reserva hospedada (modal com descrição, valor e setor) e, no check-out bloqueado por saldo, botão "Pagar agora (PIX)" que quita e conclui em seguida; extrato em `Stay.tsx` mostra setor e responsável de cada consumo.
- **História 2 — upgrade de quarto e realocação de hóspede.** `HotelService.realocarReserva`/`realocacaoOpcoes` (Recepção e GG; outros → 403) e `POST /reservas/{id}/realocar`, `GET /reservas/{id}/realocacao-opcoes`. A lista mostra só quartos livres e limpos ("Disponível") com capacidade ≥ hóspedes da reserva. Upgrade: as noites restantes passam a valer o preço do quarto novo, noite a noite (fim de semana/temporada contam), o desconto do plano e o cupom são recalculados e a diferença entra na conta — mesmo padrão da troca de datas, diárias + taxa de 10% (ex.: Deluxe R$ 500 → Vista Piscina R$ 780 por 2 noites restantes = +R$ 560,00 de diárias e +R$ 616,00 na conta). Quarto mais barato vira crédito no extrato. Isenção por manutenção/cortesia só com GG (outros → 403; isenta, o hóspede segue pagando o preço antigo no quarto novo). Ao confirmar: quarto antigo → "Aguardando Limpeza" se houve check-in (senão volta livre) + alertas para Governança e Mensageiro; o novo quarto assume o status da reserva; a troca e a diferença ficam no extrato e na auditoria (`REALOCACAO`). A chave digital mantém o número do quarto do pagamento (mesma limitação aceita na troca de datas). Frontend: botão "Realocar" no painel da equipe (modal com as opções, isenção só para o GG) e o bloqueio de check-out com saldo já captura a diferença não paga (ela entra no `totalAPagar`).
- **História 3 — precificação dinâmica (fim de semana/temporada) e cupons promocionais.** Novas entidades `ConfigPreco` (id=1, fim de semana ativo, multiplicador padrão 1,2×), `Temporada` (nome, início, fim, multiplicador) e `Cupom` (código único, tipo PERCENTUAL|FIXO, valor, validade, limite de usos, valor mínimo, ativo, usos). Cada noite tem seu preço, travado na reserva (`Reserva.precosNoite`): sexta/sábado usam o multiplicador de fim de semana; temporada × fim de semana na mesma noite vale o MAIOR, nunca somados; arredondamento HALF_UP por noite. `HotelService.precosNoite`/`precificacao`/`salvarPrecificacao` (só GG; multiplicador 1,0–3,0; auditoria `PRECIFICACAO`), `validarCupom`/`validarCupomParaReserva` (mensagem específica: não encontrado / expirado / desativado / limite / mínimo), `listarCupons`/`criarCupom`/`atualizarCupom`/`removerCupom` (só GG; auditoria `CUPOM_*`). O desconto do cupom incide sobre o subtotal das diárias APÓS o desconto do plano (antes dos pontos); o uso é contabilizado uma única vez no pagamento (`liberarPagamento`). `GET /reservas/preco-noites` e `GET /cupons/validar` são públicos; `GET/PUT /admin/precificacao` e `GET/POST/PUT/DELETE /admin/cupons` só GG (outros → 403). Cupom `BEMVINDO10` criado no seed (10% off, válido 30 dias, mínimo R$ 500, limite 100 usos) e fim de semana habilitado por padrão (1,2×). Frontend: revisão da reserva em `Booking.tsx` com detalhamento por noite, campo de cupom com aplicar/erro e as linhas (noites, desconto do plano, pontos, cupom, taxa 10%, extras, total); o resumo do pagamento e o extrato mostram as noites e o cupom; aba Gerencial com seções Precificação (multiplicador, temporadas) e Cupons (criar, ativar/desativar, remover) só para o GG — o Proprietário vê KPIs e auditoria, mas não essas seções. `i18n.ts` com as chaves novas × 5 idiomas.
- **Correção encontrada ao vivo (banco antigo):** o `ddl-auto=update` do Hibernate não consegue adicionar colunas booleanas NOT NULL numa tabela que já tem linhas (as linhas antigas ficariam com NULL) — o mapa quebrava com 500 no banco vivo ("Column CHECKIN_RECEPCAO_FEITO not found"), enquanto nos testes, com banco novo, passava. O `ReparoBanco` (mesmo padrão do lote 1) agora garante `reservas.checkin_recepcao_feito` e `reservas.cupom_uso_contabilizado` com `DEFAULT FALSE NOT NULL` (`ADD COLUMN IF NOT EXISTS`, idempotente). Depois do reparo, o mapa voltou (200, 24 quartos).
- Testes novos (26): `FolioRealocacaoPrecificacaoTest` (20, serviço: consumo só em hospedada e por cargo/setor, soma do fólio, bloqueio de check-out com saldo e quitação, check-out digital, check-in de recepção marcando hospedada, upgrade com diferença 616,00 e chave mantida, hospedado → limpeza, isenção 403/GG, downgrade virando crédito, recusas, opções por capacidade, preço por noite, BEMVINDO10 e uso no pagamento, expirado/inexistente, mínimo e limite de usos, CRUD só GG, precificação só GG e temporada) e `FolioRealocacaoPrecificacaoWebTest` (6, MockMvc: consumo 403/409/200, check-out com saldo 409 → quitar → concluir, realocar 200/403/isenção, opções, preço por noite e validar cupom públicos, precificação/cupons 403/200/201). `HotelServiceTest` atualizado (construtor com os 3 repositórios novos). `mvn test` 193/193; `npm run build` sem erro de TS.
- Verificado ao vivo (porta 8081, modo DEMO, hoje 07/12/2026): reserva 402 qui→dom (10–13/12) → noites 780/936/936 = R$ 2.652,00; `BEMVINDO10` → desconto R$ 265,20, total R$ 2.625,48, usos 1 após pagar; cupom inexistente → "Cupom não encontrado — confira o código.", expirado → "Este cupom expirou em 05/11/2026.", criar reserva com expirado → 400; criar cupom como Recepcionista → 403; multiplicador 1,5 → sexta R$ 1.170,00; temporada Natal 20–26/12 ×1,5 → sex 25/12 R$ 1.170,00 (maior, não somado); precificação restaurada (1,2×, sem temporadas). Reserva 402 07–09/12 hospedada → massagem Spa R$ 180 + transfer Concierge R$ 120 (setor e responsável no extrato) → fólio total R$ 2.016,00, saldo R$ 300,00; check-out da Recepção com saldo → 409 com o valor; quitar via PIX → saldo 0 → check-out CONCLUIDA, 402 em limpeza, Governança conclui. Upgrade 406→402 (seg+ter, 14–16/12) → diferença R$ 616,00, total R$ 1.716,00, chave `IP-406-…` mantida, 406 livre, pagar a diferença → valorPago R$ 1.716,00. Hospedado 406→405 (07–09/12) → diferença R$ 616,00, 406 em limpeza, 405 ocupado; consumo R$ 180 → saldo R$ 796,00; check-out digital sem pagar → 409 "Saldo pendente de R$ 796,00 — escolha cartão ou PIX…"; com cartão → CONCLUIDA, saldo pago R$ 796,00. Isenção como Recepcionista → 403, como GG → ok, diferença R$ 0,00, total segue R$ 1.210,00. Opções para 5 hóspedes → só 303 e 503; realocar para quarto ocupado → 409. Banco limpo no final (0 reservas ativas, 24 quartos livres, nenhuma limpeza/manutenção pendente; as 5 reservas de teste canceladas e a conta de teste apagada; lote 1 intacto: KPIs e auditoria com `REALOCACAO`, `CUPOM_*` e `PRECIFICACAO`).
- Limites honestos: (1) a diferença do upgrade inclui a taxa de 10% sobre as diárias novas — R$ 560,00 de diárias viram R$ 616,00 na conta, mesma regra da troca de datas já aceita; (2) a chave digital mantém o número do quarto do pagamento (vale também para a troca de datas); (3) as telas novas (revisão por noite, cupom, consumo e realocação no painel, Precificação e Cupons) foram verificadas por build + API, não por clique no navegador — conferir no celular/computador do Fabiano; (4) o `BEMVINDO10` ficou com 1 uso registrado (da reserva de teste, depois cancelada — o cancelamento não estorna o uso do cupom); (5) o reembolso Asaas real continua sem teste (falta a chave do sandbox, como antes).

## 41. Assistente de preferências em 8 etapas + layout do quiz (09/12/2026)

A pedido do Fabiano ("no começo eu quero meio que adicionar um quiz, quando a pessoa entrar vai aparecer muitas coisas tipo, oque gosto de comer, entre outras coisas importantes, adiciona tudo que faça sentido" — aprovado com "Pode adicionar"): o assistente de preferências, que já tinha 6 etapas (§33), ganhou as etapas 7 e 8 no fim, sem mudar a ordem nem os textos das 6 atuais; e o layout inteiro do assistente passou a seguir o print de referência que ele mandou (quiz de conhecimentos gerais: voltar, "02 of 10", timer, barra de progresso, cartão branco com pergunta e respostas em pílulas, botão "Next" verde grande). O documento do design está em `workspace/goals/imperial-palace-hotel-website/files/quiz-design-referencia.md`.

- **Etapa 7 — "Sua viagem":** motivo da viagem (rádio: Lazer, Trabalho, Lua de mel, Família, Evento) + campo livre opcional ("Quer contar mais?") e quem viaja com você (checkboxes: Sozinho, Casal, Família com crianças, Com pet) + campo das idades das crianças (só aparece quando "Família com crianças" está marcado) + campo livre opcional.
- **Etapa 8 — "Ocasião e acessibilidade":** ocasião especial (rádio: Aniversário, Lua de mel, Aniversário de casamento, Pedido de casamento, Nenhuma) — marcando Aniversário aparece a nota "No mês do aniversário, os pontos do Clube Imperial valem em dobro." (só a nota: a regra de pontos continua usando a data de nascimento do perfil, como antes) + acessibilidade (checkboxes: Cadeirante, Mobilidade reduzida, Quarto no térreo, Banheiro adaptado, Nenhuma — "Nenhuma" é exclusiva) + contato preferido (rádio: WhatsApp, E-mail, SMS, Ligação).
- **Regras iguais às atuais:** cada etapa nova salva ao avançar, "Pular" em cada uma, progresso "Passo X de 8" (agora no formato "02 de 8", como na referência), e as respostas aparecem e são editáveis na aba Preferências de "Minha estadia". Nada muda no cadastro, reserva, pagamento, check-in, limpeza, RBAC, presença ou Configurações.
- **Filtro da equipe no servidor** (`preferenciasParaPerfil`): motivo da viagem + quem viaja + ocasião → Recepção e Concierge; acessibilidade → Recepção, Governança e Camareira; contato preferido → só Recepção; alergias continuam para TODOS; Recepção continua vendo tudo. Nada inventado — só o que o hóspede respondeu. O resumo do painel (`PrefsResumo`) ganhou as seções "Viagem" e "Ocasião e acessibilidade".
- **Layout da referência (PreferenciasHospede + styles.css, classes `quiz-*`):** topo com seta de voltar (desabilitada na 1ª etapa), contador "02 de 8" no centro e "Pular" à direita; barra de progresso verde (largura = etapa/8); cartão branco com o nome da etapa em cinza, a pergunta em negrito grande e as opções em pílulas — a escolhida fica verde clara com borda verde e círculo verde com ✓ à direita; botão grande verde em largura total embaixo ("Próximo", na última "Salvar"). As abas clicáveis saíram — a navegação é voltar/avançar, como na referência. **Decisões documentadas:** sem timer (preferências não têm tempo limite — o espaço da direita virou o "Pular"); sem certo/errado (não há resposta errada em preferências — o verde + check marca a escolhida, o vermelho + X não é usado); fundo roxo não adotado (o quiz vive num modal dentro do site, identidade verde-escuro/dourado do hotel); verde do Next #22A355 (o verde claro da referência com texto branco tem contraste fraco).
- **i18n:** todas as strings novas nos 5 idiomas (PT/EN/ES/FR/DE); `prefsPassoDe` virou "{n} de 8" / "{n} of 8" / "{n} de 8" / "{n} sur 8" / "{n} von 8".
- Testes: `PreferenciasHospedeTest` com 6 testes (antes 5): salvar as 8 etapas persiste, pular a 7 não apaga as outras, filtro por cargo (Concierge vê viagem/ocasião, não acessibilidade/contato; Governança vê acessibilidade, não viagem/ocasião/contato; Recepção vê tudo; Spa não vê nada das etapas novas). `mvn test` 194/194; `npm run build` sem erro de TS.
- Verificado ao vivo (porta 8081, modo DEMO): conta de hóspede criada, etapas 7 e 8 respondidas — `GET /conta` devolve motivoViagem "familia", quemViaja ["familia-criancas", "pet"], idades "5 e 8 anos", ocasiao "aniversario", acessibilidade ["terreo", "banheiro-adaptado"], contato "whatsapp"; reserva 406 paga; painel: Concierge com viagem/ocasião e sem acessibilidade/contato, Governança com acessibilidade e sem viagem/ocasião/contato, Recepção com tudo, Spa sem nada das etapas novas; segundo hóspede pulando a 7: etapas 1, 6 e 8 persistiram, sem motivoViagem. Visual (Chrome headless, 1280×900): etapa 1 com "01 de 8", barra, cartão e pílulas; etapa 7 "Sua viagem" com "07 de 8" e barra em ~87%; etapa 8 com "Aniversário" em verde + ✓ e a nota do dobro de pontos; botão "Salvar" verde (#22A355) em largura total; Voltar (08→07) e Pular (07→08) clicados no navegador. Contas de teste apagadas (login 401 depois). Limite honesto: o modal que abre logo depois de "Criar conta" não foi fotografado — as fotos são da aba Preferências, que usa o mesmo componente; o banco vivo já tinha 3 reservas ativas de testes anteriores (402/405/407), que não são desta verificação e não foram tocadas.
- Arquivos: `frontend/src/PreferenciasHospede.tsx`, `frontend/src/componentesCompartilhados.tsx` (modelo, listas, resumo), `frontend/src/api.ts` (`PreferenciasEquipe`), `frontend/src/i18n.ts`, `frontend/src/styles.css` (classes `quiz-*`), `frontend/src/Auth.tsx` e `frontend/src/Stay.tsx` (só comentários), `src/main/java/com/imperialpalace/web/HotelController.java` (filtro), `src/test/java/com/imperialpalace/web/PreferenciasHospedeTest.java`.

## 42. Quiz de preferências com design diferente na web e no celular (09/12/2026)

A pedido do Fabiano (\"quero o disign do quiz difente para web e mobile, deixe da melhora maneira\"): o quiz de 8 etapas (§33 e §41) agora tem DOIS layouts — um para celular e outro para web — em vez do mesmo layout (estilo mobile da referência) em todas as telas. Conteúdo igual: as 8 etapas, perguntas, opções e textos não mudaram; o comportamento também não (cada etapa salva ao avançar, \"Pular\" em cada etapa, \"Salvar\" no fim, editável depois na aba Preferências, filtro da equipe por cargo, 5 idiomas). Nenhuma chave nova de i18n (reusa `prefsPassoDe`).

- **Mobile (até 860px) — layout de referência aprovado, refinado:** fluxo em tela cheia: topo com voltar (48px), \"Passo X de 8\" e \"Pular\"; barra de progresso verde; cartão branco com a pergunta em negrito grande; respostas em pílulas empilhadas; botão grande verde em largura total fixo embaixo (`.quiz-acoes` sticky, `bottom: 0`, com `padding-bottom: env(safe-area-inset-bottom)`); alvos de toque com altura mínima de 48px; sem rolagem horizontal, sem nada cortado em 360px e 390px.
- **Web / desktop (a partir de 1024px) — layout novo, duas colunas:** o modal passa `grande` para o `<Modal>` (1020px). O quiz vira um grid `minmax(300px, 340px) minmax(0, 1fr)`: painel esquerdo verde-escuro (`#0e3b2e → #0a2a20`) com marca \"Imperial Palace\" em dourado, contador \"03 de 8\" grande em Playfair, a pergunta em destaque, o sub, 8 bolinhas numeradas (concluída = verde, atual = dourada, futura = contorno), barra de progresso dourada e a foto real da piscina (`IMG.posterPiscina`, `media/galeria-piscina-poster.jpg`, 4:3, borda dourada); painel direito claro com as respostas — grade de 2 colunas para opções curtas (classe `quiz-opcoes-2col`), uma coluna para opções longas e campos livres; botão \"Próximo\"/\"Salvar\" verde em destaque (largura automática, mín. 250px, alinhado à direita) e \"Pular\" como link discreto. O contador, a categoria, a pergunta e o sub do painel direito ficam escondidos no desktop (já estão no painel esquerdo). Tipografia maior e respiro generoso — não é uma tela de celular esticada.
- **Tablet (861–1023px) — transição:** cartão centralizado com largura máxima de ~640px, uma coluna, com o espaçamento do desktop e o layout mobile (painel esquerdo escondido).
- **Detalhe de implementação:** o componente `PreferenciasHospede` ganhou a estrutura `<aside className="quiz-lado">` + `<div className="quiz-principal">` (topo, barra, cartão branco, ações); o sub da pergunta ganhou a classe `quiz-sub` para o CSS do desktop esconder só ele (e não a nota do aniversário — ver correção abaixo).
- **Correção encontrada ao vivo:** a primeira versão da regra do desktop (`.quiz-principal .quiz-cartao>.muted{display:none}`) escondia também a nota \"No mês do aniversário, os pontos do Clube Imperial valem em dobro.\" na etapa 8, porque a nota também é um `<p className=\"muted\">` filho direto do cartão. Corrigido com a classe `quiz-sub` só no sub da pergunta — a nota aparece no desktop e no celular.
- Testes: `PreferenciasHospedeTest` 6/6 (sem mudança de regra — só layout); `mvn test` 194/194; `npm run build` sem erro de TS.
- Verificado ao vivo (porta 8081, modo DEMO, Chrome headless via CDP): desktop 1280×900 e 1440px (etapas 1, 7 e 8 — duas colunas, painel esquerdo com foto carregada, grade 2 colunas, sem overflow, sem erro de console), tablet 900px (cartão 640px, uma coluna), mobile 360px e 390px (etapas 1, 7 e 8 — layout de referência, botão fixo, voltar 48px, sem overflow, sem nada cortado); cliques no navegador: selecionar opção, Voltar (08→07), Pular (07→08) e Próximo/Salvar nas duas larguras; respostas persistidas (`GET /conta`: descontos, motivo lua-de-mel, família com crianças, idades \"5 e 8 anos\", ocasião aniversário); modo modal logo depois de \"Criar conta\" verificado em desktop 1280 (duas colunas) e 1440 (etapa 8 com a nota visível) e na aba Preferências em mobile 390. Limites honestos: a verificação foi por CDP headless com cliques via JavaScript (`el.click()`), não por mouse real — o clique sintético do CDP travou na primeira tentativa e foi substituído; a bolha \"Posso ajudar?\" da assistente sobrepõe um pouco a borda direita do botão fixo no celular (pré-existente, o botão continua tocável no centro); em etapas longas no desktop o botão \"Próximo\" fica abaixo da dobra e o hóspede rola até ele (padrão do modal); o banco vivo já tinha 3 reservas ativas de testes anteriores (402/405/407, da gravação do vídeo), que não são desta verificação.
- Arquivos: `frontend/src/PreferenciasHospede.tsx`, `frontend/src/styles.css` (bloco `quiz-*` reescrito), `frontend/src/Auth.tsx` (modal `grande` no `PrefsModal`).

## 43. Excluir conta com reserva No-Show (09/12/2026)

A pedido do Fabiano ("Arrume isso"): um hóspede que tomou No-Show não conseguia excluir a conta — `excluirConta` bloqueava qualquer reserva com status diferente de CANCELADA/CONCLUIDA, e uma reserva NO_SHOW não está nesse conjunto (nem a equipe consegue cancelá-la: "Esta reserva já foi marcada como No-Show."). A verificação anterior só contornou o dado de teste com um UPDATE direto no H2; a regra do produto não tinha sido alterada.

- **Correção:** NO_SHOW passa a ser status terminal em `excluirConta` (`AuthService`), igual a CANCELADA e CONCLUIDA — conta com reservas só nesses três status exclui normalmente (apaga conta, reservas, cartões e notificações e invalida as sessões, como o fluxo atual). O bloqueio (409, nomeando a reserva ativa) continua para qualquer status não-terminal: TRAVADA, AGUARDANDO_PIX, PAGA e CHECKIN_BLOQUEADO (não existe status HOSPEDADA no enum — "hospedada" é PAGA + check-in feito). A regra de No-Show em si não mudou (multa, liberação do quarto, pontos, quem pode marcar), nem o cancelamento. Só o JavaDoc do `Reserva` ("PAGA -> CONCLUIDA / CANCELADA / NO_SHOW") e o de `excluirConta` foram ajustados.
- **Testes novos (3) em `ConfiguracoesTest`:** excluir com reserva NO_SHOW → 200 e login depois dá 401; excluir com reserva PAGA → 409 nomeando o quarto; excluir com reserva CONCLUIDA (check-in online + check-out digital) → 200 e login depois dá 401. O teste de CANCELADA já existia (`excluirContaBloqueadaComReservaAtiva`). `mvn test` 197/197 (era 194/194).
- **Verificado ao vivo (porta 8081, modo DEMO):** conta de teste, reserva 406 (07–09/12) paga com 4111, No-Show pela Recepção (multa R$ 500,00) → DELETE /api/conta 200 e login depois 401; segunda conta, reserva 407 (10–12/12) PAGA → DELETE 409 ("Você ainda tem uma reserva ativa (quarto 407, 2026-12-10 → 2026-12-12)..."), cancelou e excluiu (200, login 401). Final: 0 reservas ativas, 24/24 quartos livres (10–12/12), 32 papéis da equipe, servidor parado.
- Arquivos: `src/main/java/com/imperialpalace/auth/AuthService.java`, `src/main/java/com/imperialpalace/model/Reserva.java` (só JavaDoc), `src/test/java/com/imperialpalace/web/ConfiguracoesTest.java`.

## 39. Como rodar

Ver `COMO-RODAR.md`. Resumo: descompactar, entrar na pasta,
`.\mvnw.cmd spring-boot:run` (Windows) ou `./mvnw spring-boot:run`
(Linux/Mac), abrir `http://127.0.0.1:8081` (a porta 8080 costuma estar
ocupada; use `$env:SERVER_PORT=8081` antes de rodar). Para recomeçar
do zero, pare o app e apague a pasta `data/`.

## 44. Chat ao vivo — hóspede conversa com a equipe + Stories (09/12/2026)

A pedido do Fabiano ("vamos comecar a integrar o chat ao vivo com esse exato design, so que faça sentido com o site"), com o print de referência de um app de chat mobile (Stories em cima, lista de conversas com bolinha de não lidas, barra "Chats" embaixo). O desenho do print foi reproduzido com as cores do hotel (verde-escuro #0e3b2e, dourado #e9a13b/#A88436, fundo #f2f6f8, cartões brancos — nada de roxo) e a tipografia do site (Poppins + Playfair Display nos títulos).

- **Tela do hóspede (`ChatAoVivo.tsx`, classes `chat-*`):** overlay em tela cheia, coluna única centralizada de até 520px em todas as larguras (o print é uma tela de celular — não há layout de duas colunas no desktop). Topo com avatar/iniciais do hóspede, "Olá, [nome]" + "Suas conversas" em Playfair, sino de notificações; busca "Buscar conversas" (filtra por nome do canal ou última mensagem); linha de Stories com avatares circulares de anel dourado e nome embaixo + botão "+" ("Seu story"); lista com os 4 canais — Recepção (sino), Concierge (chave), Spa (lótus) e Restaurante (cloche) — cada um com avatar verde, nome em negrito, prévia truncada da última mensagem, horário e bolinha verde com o número de não lidas; barra inferior com pílula verde "Conversas" + botão de câmera (postar story) e ✕ (fechar). Mobile (≤860px): fluxo igual ao print, alvos ≥48px, nada cortado em 360px e 390px, sem rolagem horizontal.
- **Conversa:** topo com avatar do canal, nome + bolinha verde "on-line"; bolhas próprias em verde-escuro à direita, as da equipe em branco à esquerda; foto na bolha (máx. 220px); campo com anexo de foto + "Escreva uma mensagem…" + botão verde de enviar. Polling curto (lista 4s, conversa aberta 3s, stories 30s) — sem WebSocket, como o pagamento já faz. A bolha "Posso ajudar?" da Assistente fica escondida enquanto o chat está aberto (`chatAberto`, mesmo padrão de `adminAberto`), para não cobrir o campo de envio no celular; nada mais muda na assistente.
- **Stories:** o hóspede logado posta foto (obrigatória) + legenda (até 200 caracteres) pelo botão de câmera; aparece na linha de cima para todos os hóspedes logados, ao vivo; tocar abre em tela cheia (foto + legenda + autor + ✕ para fechar). Validade de 24h — depois some (a lista só devolve os não expirados). O hóspede apaga o próprio story (✕ no visualizador); a equipe remove qualquer story no cartão "Stories ativos" do painel.
- **Escopo v1 (decisão do Fabiano por confirmar, mas construída assim):** o hóspede conversa só com a equipe, não com outros hóspedes — uma conversa por papel (Recepção, Concierge, Spa, Restaurante). Cada papel responde pela nova aba "Chat" no seu painel de equipe (outros papéis não entram). A equipe vê o nome e a foto de perfil do hóspede. Sem login não há chat — o item pede login/criar conta. Envio de texto e foto (JPG/PNG/WebP, máx. 5 MB, redimensionada no navegador para ~512px, mesmo padrão da foto de perfil). Não lidas por conversa; abrir marca como lida. Sem curtida, sem chamada de voz/vídeo, sem grupo de hóspedes.
- **Entrada:** item "Chat ao vivo" no menu do chip do usuário (hóspede, ou equipe com canal) + no menu mobile (sem login, abre o login). Nenhum botão novo no cabeçalho — o cabeçalho limpo a pedido dele não foi tocado.
- **Backend (`ChatService`, `ChatController` em `/api/chat`):** entidades `ConversaChat` (id UUID, hospedeEmail, canal, criadoEm, atualizadoEm), `MensagemChat` (conversaId, remetenteEmail/Nome/Tipo HOSPEDE|EQUIPE, texto ≤2000, fotoUrl @Lob, lida = "lida pelo outro lado") e `StoryChat` (autorEmail/Nome, fotoUrl @Lob, legenda ≤200, expiraEm = criadoEm + 24h); repositórios em `repository/`. Canais RECEPCAO, CONCIERGE, SPA, RESTAURANTE; `canalDoChat` mapeia o cargo (recepcao→RECEPCAO, concierge→CONCIERGE, spa→SPA, restaurante→RESTAURANTE; Direção cai em recepcao; Governança/Manutenção/Financeiro/Segurança não têm canal). Rotas: `GET /chat/conversas`, `GET /chat/conversas/{canal}`, `POST /chat/conversas/{canal}/mensagens`, `POST /chat/conversas/{id}/ler`, `GET /chat/meu-canal`, `GET /chat/equipe/conversas` (só conversas com ≥1 mensagem), `GET /chat/equipe/conversas/{id}`, `POST /chat/equipe/conversas/{id}/mensagens`, `POST /chat/equipe/conversas/{id}/ler`, `DELETE /chat/mensagens/{id}` (só equipe, no próprio canal), `GET /chat/stories`, `POST /chat/stories` (201), `DELETE /chat/stories/{id}` (autor ou equipe). Erros: 401 sem login, 403 sem acesso (outro hóspede, cargo sem canal, outro canal), 400 regra (mensagem vazia, foto inválida, story sem foto), 409 conflito. `AuthService.validarFoto` virou método público estático (mesma regra da foto de perfil) e `salvarFoto` usa ele; `excluirConta` agora apaga também as conversas (com as mensagens dos dois lados) e os stories do hóspede — a regra de bloqueio com NO_SHOW (§43) não mudou. Foto validada como data URL JPG/PNG/WebP ≤5 MB decodificados, ≥100 bytes.
- **i18n:** todas as strings novas (`chat*`) nos 5 idiomas (PT/EN/ES/FR/DE), sem chave fora do padrão.
- **Correções encontradas ao vivo:** (1) a aba "Chat" do painel aparecia sem ícone — `IconeAdmin` não tinha caso para 'chat' (balão de conversa adicionado); (2) clicar em "Chat ao vivo" no menu com o painel já aberto não trocava a aba — o clique acertava o link do menu mobile no cabeçalho (primeiro no DOM) e `AdminPanel` só usava `abaInicial` na montagem; agora `useEffect` acompanha a prop `abaInicial` (corrige também a entrada pelo menu do chip com o painel aberto).
- **Testes:** `ChatAoVivoTest` com 12 testes + 1 de limpeza de conta na exclusão: 401 sem login; hóspede lista os 4 canais; envia texto e foto para a Recepção; mensagem vazia/foto inválida/canal errado → 400; equipe responde só no próprio canal, Concierge não vê a fila da Recepção, não lidas aparecem e zeram ao marcar lida; outro hóspede não lê nem apaga conversa alheia (403); cargo sem canal (camareira) recebe `meu-canal ""` e 403 na fila; mapeamento de canal (recepcionista/concierge/gerente.spa/garcom); story posta/vista/expirada (expirada salva direto no repo some da lista)/autor apaga/outro hóspede 403/equipe apaga; story sem foto → 400; equipe remove mensagem, outro canal não, hóspede não; exclusão de conta apaga conversas + stories. `mvn test` 209/209 (era 197/197); `npm run build` sem erro de TS.
- **Verificado ao vivo (porta 8081, modo DEMO, Chrome headless via CDP, conta de teste chatvivo.teste@exemplo.com):** mobile 390px — login pela UI, chat aberto pelo menu do chip, lista igual ao print ("Olá, Chat / Suas conversas", busca, Stories com "+" e "Seu story", 4 canais com ícones verdes), texto "Olá! Preciso de toalhas extras no quarto, por favor." enviado e renderizado em bolha verde com horário, foto (cove.jpg) enviada e exibida na bolha, story postado ("Pôr do sol na piscina!") aparecendo na linha com anel dourado e abrindo no visualizador em tela cheia; equipe (recepcionista / imperial123) — aba "Chat" no painel com a conversa na fila (bolinha 4), 4 mensagens visíveis, resposta "Claro! Já estou levando as toalhas extras." enviada, story removido no cartão "Stories ativos" (1→0); hóspede de volta — lista com prévia da resposta, horário 20:18 e bolinha "1", conversa com as 5 mensagens, stories zerados; desktop 1280px — lista e conversa na mesma coluna de 520px, sem rolagem horizontal. Persistência conferida por API (`GET /api/chat/conversas` e `/api/chat/equipe/conversas` com os tokens). Conta de teste excluída (DELETE /api/conta 200, login depois 401, fila e stories vazios). Final: 0 reservas ativas, 24/24 quartos livres, 32 papéis da equipe, servidor parado. Sem erro de console em nenhum cenário. Limites honestos: cliques via JavaScript (`el.click()`), não por mouse real; o anexo de foto no navegador foi acionado via DataTransfer dentro da página (o `DOM.setFilePaths` do CDP não popula o input neste Chrome headless — o `onChange` + redimensionamento do app são os mesmos, exercitados de verdade); o toast global pode cobrir por alguns segundos a pílula "Conversas" quando aparece (transitório, some em ~4s); a foto do story e da mensagem não foram conferidas em 360px nem no tablet (só por regras CSS); `exportarDados` (Configurações → Privacidade) ainda não inclui os dados do chat — fica como próximo passo, se ele pedir.
- Arquivos: `frontend/src/ChatAoVivo.tsx` (novo), `frontend/src/api.ts`, `frontend/src/i18n.ts`, `frontend/src/App.tsx` (estado `chatAberto`, entrada no chip/menu mobile, assistente escondida), `frontend/src/Admin.tsx` (aba 'chat', ícone, `abaInicial` reativo), `frontend/src/styles.css` (bloco `.chat-*`), `src/main/java/com/imperialpalace/model/ConversaChat.java`, `MensagemChat.java`, `StoryChat.java`, `src/main/java/com/imperialpalace/repository/ConversaChatRepository.java`, `MensagemChatRepository.java`, `StoryChatRepository.java`, `src/main/java/com/imperialpalace/service/ChatService.java`, `src/main/java/com/imperialpalace/web/ChatController.java`, `src/main/java/com/imperialpalace/auth/AuthService.java` (`validarFoto` público + limpeza do chat em `excluirConta`), `src/test/java/com/imperialpalace/web/ChatAoVivoTest.java`.

## 45. Chat ao vivo redesenhado — mobile igual à referência, web em duas colunas + stories do hotel (09/12/2026)

A pedido do Fabiano, que testou o chat (§44) como hóspede e disse que "não esta parecido com a segunda imagem" e que "o web ta a mesma coisa do que o mobile": refação visual completa do `ChatAoVivo.tsx` a partir do print de referência (tela de celular "Welcome back / Your Chats"), com web e mobile DIFERENTES. Nada de regra de negócio mudou — mesmos 4 canais, texto/foto, polling, não lidas, 5 idiomas, filtro por cargo; o painel da equipe (aba "Chat") não foi tocado, e o texto de vazio do cartão "Stories ativos" continua como está (correção aguardando autorização separada dele).

- **Mobile (≤860px) — igual à referência, adaptado ao hotel:** tela cheia de borda a borda, sem a coluna estreita flutuante de 520px do §44. Topo com avatar/iniciais do hóspede + "Olá, [nome]" pequeno + "Suas conversas" grande em Playfair + sino no canto superior direito; o ✕ de fechar saiu da barra inferior e foi para o topo, discreto. Busca arredondada "Buscar conversas". Fileira de Stories horizontal com círculos de ~56px e anel dourado/verde (nunca roxo), nome embaixo, "Seu story" com selo + por último, rolagem horizontal se houver muitos. Linhas de conversa com avatar ~56px, nome em negrito, prévia cinza truncada e, À DIREITA, o horário (quando há mensagem) e a bolinha verde de não lida com o número; canal sem mensagem mostra "Nenhuma mensagem ainda. Mande a primeira!" (nova chave i18n). Barra inferior: recipiente claro arredondado com a pílula verde "Conversas" + ícone de câmera (postar story), como na referência. Cores só do hotel (verde-escuro #0e3b2e, dourado #e9a13b/#A88436, fundo #f2f6f8, cartões brancos).
- **Web (≥1024px) — duas colunas estilo WhatsApp Web, diferente do mobile:** `.chat-web` com `.chat-painel-esq` (~400px, topo/busca/Stories/lista) + `.chat-painel-dir` com a conversa aberta (topo, mensagens, campo de envio) ou, sem conversa selecionada, estado de boas-vindas com foto real da piscina, "Imperial Palace", "Escolha uma conversa para começar" (nova chave i18n) e os 4 canais clicáveis. Sem barra inferior de pílula na web. A linha de conversa ganha estado ativo. Tablet (861–1023px): duas colunas com painel esquerdo de ~320px.
- **Stories do hotel — a fileira nunca fica vazia, sem inventar hóspedes:** primeiro os 5 stories fixos do próprio hotel, com fotos REAIS da galeria e o nome "Imperial Palace" — piscina (`IMG.img13`), spa (`IMG.img12`), restaurante (`IMG.img7`), quarto (`IMG.img4`), lobby (`IMG.img15`) — com legenda própria em 5 idiomas (novas chaves `chatStoryPiscina/Spa/Restaurante/Quarto/Lobby`), sem expiração de 24h, abrindo em tela cheia com foto e legenda como os demais, sem botão de remover. Depois os stories de hóspedes (24h, como já era) e o "Seu story". São só frontend (`STORIES_HOTEL` + `storyDoHotel()` em `ChatAoVivo.tsx`), nunca vão ao backend — não aparecem no "Stories ativos" da equipe e a equipe não os remove; a remoção de stories de hóspedes continua como antes.
- **i18n:** 7 chaves novas × 5 idiomas (`chatEscolhaConversa`, `chatSemMensagemAinda`, `chatStoryPiscina`, `chatStorySpa`, `chatStoryRestaurante`, `chatStoryQuarto`, `chatStoryLobby`).
- **Testes:** `mvn test` 209/209 (sem teste novo — só visual; as regras do §44 seguem cobertas); `npm run build` sem erro de TS.
- **Verificado ao vivo (porta 8081, modo DEMO, Chrome via CDP com Xvfb, conta de teste chat45@teste.com, script `/tmp/chat_verify.py` — 19/20 checks):** mobile 390px — login pela UI, chat aberto pelo menu mobile (hambúrguer → "Chat ao vivo"), lista igual à referência (topo, busca, 5 stories do hotel com anel dourado + "Seu story", 4 canais, barra inferior com pílula + câmera, sem rolagem horizontal, largura 390 = viewport 390); story do hotel aberto em tela cheia (autor "Imperial Palace", legenda "Piscina infinita ao pôr do sol", sem botão remover); texto "Olá, teste do chat!" enviado e renderizado; story de hóspede postado aparecendo na linha; web 1280px — duas colunas (esquerda 400px, direita com boas-vindas e foto do hotel), sem barra de pílula, conversa abrindo no painel direito com a mensagem; web 1440px — painel esquerdo 400px. Conta de teste excluída (DELETE /api/conta 200, login depois 401). Final: 0 reservas ativas, 24/24 quartos livres. Limites honestos: 1 check falhou — "zero erros de console": 5× "Failed to load resource: 401" no console, todos de `GET /api/conta` (a checagem de sessão/acessibilidade de `App.tsx`, código pré-existente, não tocado aqui; o erro é tratado com `.catch(() => undefined)` e não quebra nada — o chat em si não gerou erro); cliques de menu via JavaScript (`el.click()`) e cliques de coordenadas via CDP, não por mouse físico; 360px e a faixa de tablet (861–1023px) conferidos só pelas regras CSS, não por captura; a entrada pelo chip do usuário no desktop não foi clicada ao vivo nesta rodada (a entrada usada foi o menu mobile; o chip foi verificado em código e em rodada anterior).
- Arquivos: `frontend/src/ChatAoVivo.tsx`, `frontend/src/i18n.ts`, `frontend/src/styles.css` (bloco §44 substituído pelo §45), `ADAPTACOES.md`.

## 46. Chat ao vivo na web — sem bordas pesadas e proporção 35/65 (10/12/2026)

A pedido do Fabiano, que mandou um print do chat na web e disse "as bordas ta aparecendo demais remove essas bordas e arruma a proporção". Só CSS em `frontend/src/styles.css` (media query ≥861px) — nenhuma regra de negócio mudou, nenhuma string nova, mobile (≤860px) intacto.
- **Proporção:** a lista era fixa em 320px (tablet) / 400px (desktop) — a 1800px virava só 22% e a conversa um mar cinza vazio de 78%. Agora a lista é `flex: 0 0 35%` (mín. 320px, máx. 560px) e a conversa `flex: 1` (~65%): medido ao vivo — 1800px: lista 560px / conversa 1225px; 1440px: lista 499px (35%) / conversa 926px (65%). A regra de 1024px com 400px fixos foi removida.
- **Bordas:** a divisória entre lista e conversa era `1px solid var(--line)` (#dde7ed) — agora é só um filete bem claro `#e9eef2`, quase invisível, como o WhatsApp Web; as linhas do topo da conversa (`.chat-conv-topo`) e do rodapé de envio (`.chat-enviar`) também passaram de #dde7ed para o mesmo filete #e9eef2. A busca (`.chat-busca`) e o campo de mensagem (`.chat-texto`) já eram pílulas sem borda e continuam assim.
- **Cartão flutuante:** no Java o chat já era tela cheia (`position:fixed; inset:0`, sem borda nem sombra) — a captura antes da correção confirma que não há cartão nem margens cinzas no Java; o cartão flutuando do print é do artefato, onde a mesma correção foi aplicada (o artefato renderizava o chat dentro de um cartão centralizado com margens).
- **Testes:** `mvn test` 209/209; `npm run build` sem erro de TS.
- **Verificado ao vivo (porta 8081, modo DEMO, Chrome headless via CDP, conta de teste hospede@teste.com criada no Java, script `/tmp/shot-chat.mjs`):** captura 1800×868 antes (lista 400px, divisória #dde7ed) e depois (lista 560px, divisória #e9eef2, prévias dos canais inteiras, 5 stories do hotel visíveis); 1440×900 depois (499px/926px); mobile 390×844 depois (tela cheia, uma coluna, conversa com o balão "opa", sem mudança). Conta de teste e mensagem de teste apagadas no final. Limites honestos: a lista a 1800px bate no teto de 560px (31%, não 35% exatos — o teto evita uma lista larga demais em telas muito grandes); a conversa com poucas mensagens continua com bastante área cinza vazia, como no WhatsApp Web; os avatares dos canais no Java são ícones (sino, chave, folha, cloche) enquanto no print do Fabiano (artefato) aparecem letras — diferença pré-existente entre as versões, não tocada aqui.
- Arquivos: `frontend/src/styles.css`, `ADAPTACOES.md`.

## 47. Modo escuro — claro e escuro, no cabeçalho e em Configurações (10/12/2026)

A pedido do Fabiano ("adicionar um modo escuro no site, com opção clara e escura"). O visual de hoje (claro) continua sendo o padrão: o site só fica escuro quando o usuário escolhe — nada de detecção automática do sistema operacional.

- **Botão sol/lua no cabeçalho:** ao lado do seletor de idioma, mesmo padrão dos outros controles (40px, como o sino), visível para todo mundo, logado ou não. No claro mostra 🌙 ("Alternar para o modo escuro"); no escuro mostra ☀ ("Alternar para o modo claro"). Troca na hora, fecha o menu do usuário se estiver aberto (mesmo padrão do sino) e persiste. No celular (390px) continua no cabeçalho, sem estourar a largura.
- **Configurações → Acessibilidade:** quarto checkbox no mesmo padrão dos outros (fonte grande, alto contraste, reduzir animações), "Modo escuro", para quem está logado. O `mudar()` já aplicava na hora e salvava na conta — agora inclui o tema.
- **Onde fica salvo:** na conta, para quem está logado (chave `modoEscuro` no JSON `configJson`, como as outras configurações de acessibilidade), e no navegador (`localStorage`, chave `imperial-tema`, 'claro'|'escuro'), para visitantes. Ao logar, a config da conta vence e sobrescreve o navegador; ao sair (ou excluir a conta), a acessibilidade volta ao padrão mas o tema do navegador é mantido. O botão do cabeçalho e o checkbox se acompanham (evento `imperial-tema-mudou`).
- **Cobertura:** o site inteiro — cabeçalho, hero, seções, cartões, mapa, reserva (modal com campos, extras e totais), "Minha estadia", painel administrativo (Relatório de Vendas com KPIs, pizza e barras legíveis), chat ao vivo, modais, formulários e assistente. Paleta escura na linha do verde do hotel: fundo `#0f1f1a`, cartões `#16281f`, texto `#e8efe9`, dourado mantido nos detalhes; nada de preto puro nem de cinza azulado. Botões que eram azul-marinho com texto branco viraram verde vivo (`#1e7d46`) no escuro; botões `.btn-outline`/`.btn-ghost`, `.muted`, tabelas e campos de escrita (fundo `#1a2f25` + texto claro) com contraste. O QR do PIX e do comprovante continua com fundo branco de propósito — QR precisa de fundo claro para escanear. O cartão visual de pagamento e o cartão dourado do Clube Imperial não mudam (já são escuros/dourados). Alto contraste + escuro juntos usam tons claros próprios (a regra de alto contraste do claro seria ilegível no fundo escuro).
- **Chat ao vivo (§44–46, intacto):** a divisória `#e9eef2` do fix de bordas virou o filete escuro `#22382c` no tema escuro; a proporção lista 35% / conversa 65% não muda (medido: 499px/926px a 1440px); sem cartão flutuante; bolhas próprias e a pílula "Conversas" em verde vivo no escuro para não se confundirem com o fundo.
- **i18n:** 3 chaves novas × 5 idiomas (`configModoEscuro`, `temaAlternarParaEscuro`, `temaAlternarParaClaro`).
- **Mecanismo (estendido, não paralelo):** `ConfigConta.modoEscuro` + `CONFIG_PADRAO.modoEscuro: false` e `aplicarAcessibilidade` alternando a classe `tema-escuro` (`api.ts`, com `lerTemaEscuro`/`aplicarTemaEscuro`/`TEMA_MUDOU_EVENTO`); backend só aceita a chave nova em `CONFIG_CHAVES` e no `configPadrao()` (`AuthService` — o `salvarConfig` já só aceitava boolean nas chaves conhecidas, sem coluna nova); `Config.tsx` estende o union do `toggle` com `'modoEscuro'`; `App.tsx` guarda o estado do tema e o botão no `.topo-acoes`.
- **Testes:** novo teste em `ConfiguracoesTest` (padrão `false` numa conta nova; salva `true` e devolve; volta para `false`; valor fora do tipo — `"sim"` — é ignorado). `mvn test` 210/210 (era 209/209); `npm run build` sem erro de TS.
- **Verificado ao vivo (porta 8081, modo DEMO, Chrome headless via CDP, scripts `/tmp/tema_verify.mjs` e `/tmp/tema_reserva.mjs`):** 33/34 checks no primeiro script + 7/8 no segundo (o 8º era um check meu com endpoint errado — `/api/reservas/minhas` não existe; a ausência de reserva foi confirmada depois pela API do mapa). Visitante: claro por padrão, botão troca na hora e persiste no navegador após reload. Hóspede novo (`tema.teste@exemplo.com`): ao logar, a conta (claro) vence o navegador (escuro) e sobrescreve o localStorage; botão logado salva `modoEscuro: true` na conta; checkbox em Acessibilidade marca/desmarca, salva na conta e o botão do cabeçalho acompanha. Chat: lista 499px/926px a 1440px, divisória `rgb(34, 56, 44)`; conversa aberta e mobile 390px (tela cheia, sem overflow). Admin (Gerente Geral, conta com escuro ligado): Relatório de Vendas legível no escuro (KPIs, pizza, barras, crescimento) e botão do cabeçalho funciona com o painel aberto. Reserva: modal do quarto 401 no escuro (fundo `#0f1f1a`, campos `#1a2f25` + texto claro, extras e totais legíveis) e no claro, lado a lado. Mobile 390px: botão de tema visível no cabeçalho, sem rolagem horizontal, home e chat escuros legíveis. Zero erros de console. Contas de teste excluídas (login depois falha); nenhuma reserva criada pela verificação (quarto 401 livre, 0 quartos ocupados, 0 reservas futuras — a "Reserva ativa 1" do painel é a No-Show do quarto 404 de 05–07/12 da revisão de qualidade anterior, e as limpezas pendentes 301/303/403/405/408 são de 09/12, nada desta entrega); a conta do Gerente Geral voltou para `modoEscuro: false`. Limites honestos: o clique no botão "Reservar o quarto" do primeiro script não chegou (estava abaixo da dobra) e foi refeito com rolagem + clique via JS no segundo script; a troca de tema tem um flash do tema anterior no primeiro carregamento (a classe é aplicada no mount do React, como já acontecia com fonte grande/contraste); as telas de pagamento (cartão/PIX) e check-in/out não foram abertas no escuro nesta rodada — só o modal de reserva até os totais — os campos usam as mesmas regras globais de input; o seletor de idioma do cabeçalho usa o popup nativo, que segue o `color-scheme: dark`.
- Arquivos: `frontend/src/api.ts`, `frontend/src/App.tsx`, `frontend/src/Config.tsx`, `frontend/src/i18n.ts`, `frontend/src/styles.css` (bloco `html.tema-escuro` no fim), `src/main/java/com/imperialpalace/auth/AuthService.java`, `src/test/java/com/imperialpalace/web/ConfiguracoesTest.java`, `ADAPTACOES.md`.

## 48. Assistente — imagem da recepcionista virtual proporcional no modal (13/12/2026)

A pedido do Fabiano, que mandou print da recepcionista virtual gigantesca no modal do assistente ("a ia esta aparecendo gigantesca olha isso"), ocupando quase toda a largura e empurrando o texto de boas-vindas para baixo.

- **Figura de boas-vindas (`.ia-boasvindas .ia-figura`):** altura de 190px (fixa, desktop e mobile) para **150px no desktop** (≥861px) e **110px no mobile**, centralizada, sem distorcer (`width:auto`, `max-width:60%`, `object-fit:contain`). O restante do modal não muda: cabeçalho, texto "Olá! Sou a recepcionista virtual...", sugestões e campo de pergunta.
- **Botão flutuante e avatar do cabeçalho:** conferidos e mantidos — botão 128px de altura no desktop / 104px no mobile, avatar 46×56px, proporcionais.
- **Verificado ao vivo (porta 8081, cópia do banco em /tmp, Chromium headless):** desktop 1440×900 — figura 71×150px, saudação e sugestões visíveis; mobile 390×844 — figura 52×110px, saudação visível sem rolagem excessiva. Único erro de console: 404 do `favicon.ico`, pré-existente e sem relação com esta correção. Só CSS/front (`npm run build` ok); backend não foi tocado.
- Arquivos: `frontend/src/styles.css`, `ADAPTACOES.md`.

## 49. Login rápido de hóspede para apresentação (13/12/2026)

A pedido do Fabiano ("coloca para logar de hóspede só pra mim apresentar mais rápido o site e entrar mais rápido"), a tela de login ganhou o botão secundário **"Entrar como hóspede"**, logo abaixo do botão Entrar, em largura total no desktop e no mobile (traduzido nos 5 idiomas).

- **Endpoint novo `POST /api/auth/login-hospede-demo`:** não recebe usuário nem senha e só abre a conta pública de demonstração `hospede@teste.com` (Cliente). Se a conta ainda não existir no banco, o servidor a cria como hóspede; se o e-mail pertencer a outra categoria, o login demo é recusado. Nenhuma outra conta — real ou da equipe — pode ser acessada por esse caminho, e nenhuma senha aparece na tela.
- Login normal, "Criar conta" e consulta de reserva continuam como estavam.
- **Verificado:** `AuthControllerTest` 8/8 (inclui teste novo do endpoint: entra só na conta demo, sem liderança/indicadores, clique repetido reutiliza a conta); `npm run build` ok; ao vivo com cópia do banco em /tmp e Chromium — desktop 1440 e mobile 390: botão visível, um clique entra como "Hóspede de demonstração", Minha estadia e Chat ao vivo abrem. Único erro de console: 404 do favicon, pré-existente. Banco real e reserva do quarto 404 intocados.
- Arquivos: `frontend/src/Auth.tsx`, `frontend/src/api.ts`, `frontend/src/i18n.ts`, `src/main/java/com/imperialpalace/auth/AuthService.java`, `src/main/java/com/imperialpalace/web/HotelController.java`, `src/test/java/com/imperialpalace/auth/AuthControllerTest.java`, `ADAPTACOES.md`.

## §50 — Clone do Git igual ao site do Muse (2026-12-16)
Sem a mídia binária no repo, o hero caía num fundo azul-marinho vazio e a assistente aparecia quebrada. Hero/header/rodapé/overlays agora usam o verde do hotel (#0e3b2e/#082a20) como fundo/fallback, fontes Playfair/Poppins também via Google Fonts (não dependem dos woff2 binários), vídeo do hero some se faltar e a assistente vira círculo verde/dourado "IP" se a foto não existir. Modo claro continua padrão; escuro só por escolha, paleta verde #0f1f1a.

## §51 — Lua de linha, faixa de diferenciais e datas dd/mm/aaaa (2026-12-16)
Correção fina apontada pelo Fabiano no screenshot da home: botão de tema trocou o emoji 🌙/☀ por SVG de linha (lua/sol outline, mesmo estilo do sino); menu mobile ☰ também virou SVG. Faixa de diferenciais (trustbar) alinhada: títulos em uma linha, ícones centrados, hero encurtado para a faixa aparecer inteira na primeira tela. Assistente flutuante levantada (bottom 36px desktop) com balão alinhado. Datas da busca sempre dd/mm/aaaa (texto formatado sobre o input nativo transparente), independente do locale do navegador.

## §52 — Mapa, header e tipografia iguais ao site do Muse (16/12/2026)
Print do Fabiano: mapa em azul-marinho/azul-claro, foto do quarto quebrada com vazio enorme, balão da assistente sobre o total, aba 5º andar com cartão do 401, header com Reservar azul-marinho e fontes diferentes. Correções: paleta global trocada do azul-marinho para o verde do hotel (#0e3b2e/#082a20/#06231b, dourado #e9a13b) — os nomes --navy* ficaram, os valores são verdes; botão principal (Reservar) verde #1e7d46 como no artefato; faixa "Piscina & jardins" e legenda em verde/dourado; foto do cartão com fallback verde + nome do quarto quando a mídia não existe (sem vazio/alt quebrado); balão "Posso ajudar?" não aparece sobre a seção do mapa (não cobre o total); trocar de andar seleciona o primeiro quarto livre daquele andar (cartão acompanha a aba); datas do cartão sempre dd/mm/aaaa. Tipografia: Playfair Display (títulos) + Poppins (textos/menu/números, dígitos em fonte simples do sistema via unicode-range), carregadas por <link> do Google Fonts no index.html (com Poppins 700) além dos woff2 locais — no clone sem mídia as fontes continuam as mesmas. Verificado com screenshots claro/escuro 1440 e 390 + simulação sem mídia (hidden_files/git-paridade/mapa-*.png, header-claro-1440.png), servidor com cópia do banco em /tmp, reserva 404 intocada.

## §53 — Depoimentos iguais ao original + varredura final de navy (16/12/2026)
Print do Fabiano: seção "A vantagem Imperial Palace" com cartão branco de avatar "R" no lugar do vídeo, duplicando o depoimento. Causas: carrossel começava no 2/3 (Ricardo) e o fallback sem mídia era um cartão de texto. Correções: carrossel começa na Mariana Costa (1/3), igual ao site do Muse; centro da seção é o vídeo vertical e, sem mídia, fallback verde vertical 9/16 com play dourado e nome/cidade no rodapé (nunca cartão duplicado); cartão de citação ganhou as aspas do original; botão de play virou SVG (sem ▶). Assistente: fallback "IP" reforçado com checagem de naturalWidth (se o servidor devolver HTML no lugar da foto, também cai no IP). Varredura geral de azul-marinho no CSS: alto contraste, fundos de Gestão/Painel, overlays de lightbox/modal/chat, frame do vídeo de depoimento, dots, legenda/pill de ocupado, estrelas inativas e accent do modo escuro — tudo verde/dourado; restam só as cores de bandeira Visa/Amex no cartão de pagamento (marca). Verificado com screenshots claro/escuro 1440/390 + simulação sem mídia (hidden_files/git-paridade/vantagens-*.png, secao-*.png), servidor com cópia do banco em /tmp, reserva 404 intocada, zero erros de console.

## §54 — Paridade total com o site do Muse a partir do link (16/12/2026)
Fabiano mandou o link da versão divergente (imperial-palace.ai.studio) e pediu olhar tudo que está diferente do site do Muse. Conferido item a item: paleta verde/dourado, lua SVG, Reservar verde, fontes Playfair/Poppins, depoimentos 1/3 com vídeo e planos (Essencial grátis 10%, Plus R$49 20%, Premium R$99 30%) já estavam certos desde os §50–53 — o link mostrava versão antiga. Restava e foi corrigido: links do login (e do site todo) eram azul padrão do navegador → verde do hotel (dourado no escuro); resto de azul-marinho rgba(7,30,46) no overlay de Experiências → verde; rodapé com menu fora de ordem → mesma ordem do topo (Início, Quartos, Experiências, Galeria, Planos, Mapa, Sobre, Contato); seção Bastidores mostrava ocupação fixa de 80% → ocupação real do banco (GET /api/ocupacao). Fundos pastel por seção, oferta com contagem, Minha estadia creme e mini-cards de garantias conferidos: são os mesmos do site do Muse. Verificado com screenshots claro/escuro 1440/390 (hidden_files/git-paridade/paridade-*.png), testes 211/211, zero erros de console, reserva 404 intocada (cópia do banco em /tmp).

## §55 — Galeria conferida tela a tela (16/12/2026)
Fabiano perguntou se a galeria tinha sido arrumada. Conferida ao vivo (servidor local porta 8081, cópia do banco em /tmp, reserva 404 intocada), claro/escuro 1440/390: overlay em tela cheia com fundo verde do hotel (#06231b, nada de azul-marinho), kicker "Galeria do hotel", título "O Imperial Palace em imagens" (itálico dourado), subtítulo, "Vídeos do hotel" com 4 vídeos (piscina, spa, Suíte Imperial, restaurante) com selo de duração 0:10, filtros Todos/Quartos/Spa/Piscina/Restaurante/Lazer (os mesmos do site do Muse; filtro testado: Piscina → 2 fotos), grade de 13 fotos com legendas (4 colunas no desktop, 1 no mobile, sem rolagem horizontal) e botão fechar em círculo branco. Dois detalhes corrigidos: no modo escuro o fechar/setas do lightbox ficavam verde-escuros sobre o fundo escuro (quase invisíveis) → círculo branco com X verde também no escuro; o balão "Posso ajudar?" da assistente cobria os cards da galeria/planos → escondido enquanto overlay em tela cheia está aberto (MutationObserver em Assistant.tsx). Verificado com screenshots claro/escuro 1440/390 + grade (hidden_files/git-paridade/galeria-*.png), testes 211/211, zero erros de console.

## §56 — Galeria mais bonita (16/12/2026)
Pedido do Fabiano ("deixa a galeria mais bonita e sobe para o git"). Mesmo conteúdo (4 vídeos, 13 fotos, legendas e filtros Todos/Quartos/Spa/Piscina/Restaurante/Lazer), acabamento elevado na identidade verde/dourado: título maior com hierarquia e subtítulo respirando, "Vídeos do hotel" com filete dourado, cards de vídeo/foto com cantos 20px, borda dourada fina, sombra profunda, hover com leve elevação + zoom suave na imagem e entrada escalonada; selo de duração refinado (play + 0:10, dourado sobre verde); legenda com filete/seta dourada; filtros-pílula com hover dourado e ativo dourado sólido; grade respirando (gap maior, fotos 228px); lightbox com foto emoldurada dourada, legenda em Playfair itálico + contador dourado, setas circulares centradas (chevron SVG) e fechar com hover dourado; mobile com grade de fotos em 2 colunas e filtros roláveis na horizontal, sem overflow. Assistente flutuante some enquanto a galeria/planos estão abertos (não cobre mais os cards). Fotos da galeria focáveis por teclado (Enter/Espaço abre o lightbox). Verificado com screenshots claro/escuro 1440/390 + grade + lightbox (hidden_files/git-paridade/galeria-nova-*.png), servidor local porta 8081 com cópia do banco em /tmp, reserva 404 intocada, testes 211/211.

## §57 — Auditoria profunda de paridade com o site do Muse (16/12/2026)
Fabiano achou a conferência anterior rasa e pediu auditoria tela a tela, logado e clicando, igual ao Muse sem exceção. Auditadas em paralelo, com screenshot por tela (hidden_files/git-paridade/auditoria-*.png): home seção a seção, mapa, planos, galeria, tour 360, notificações, chat ao vivo completo (hóspede+equipe, stories, foto, mobile, escuro), Assistente Imperial completa, conta/menu do usuário item a item, reserva/pagamento/cupom/trava, quiz, Clube, painel/admin aba a aba e papel a papel. Divergências encontradas e corrigidas:
- Home/mapa/planos/galeria: caixas rosadas permanentes no mapa → tooltip verde/dourado no hover; foto de academia no card Spa → foto de spa; "Ativar" plano deslogado mudo → pede login, logado pede confirmação, desconto duplicado removido; Escape fecha overlay do topo e overlays não empilham; notificações pessoais não aparecem deslogado e painel fecha com Escape/clique fora; RevPAR/diária média calculados da ocupação real (sem R$400 fixo com 0%); favicon criado e Google Fonts externo removido (fontes locais); menu do usuário com ícones de linha e mesma ordem no mobile; reserva protegida com 5 cards na grade.
- Chat/Assistente: stories sem corte; prévia "Foto" sem emoji; escuro no verde do hotel (não verde vivo); busca vazia com texto certo; Escape fecha story; fluxo de reserva da IA não prende a conversa nem aceita frase comum como documento, com botão Cancelar; "Abre Minha estadia" abre de verdade; mapa/planos/painel abrem direto sem duplicar botões; disponibilidade sem frase solta; preço/disponibilidade em EN/ES/FR/DE e resposta no idioma digitado.
- Conta/pagamento: resumo do pagamento legível no escuro; validade do cartão no check-out corrigida (aceita MM/AA digitado) e folio com taxa de serviço; "Esqueci minha senha" no login com endpoint genérico + auditoria/alerta à recepção (sem reset por e-mail — falta provedor/token, limite honesto); reserva travada com "Continuar pagamento"; datas dd/mm/aaaa em Minha estadia/comprovante/consulta; multiplicador Clube ×1,25; desconto duplicado da aba Plano removido; cancelada sem saldo enganoso; quiz etapa 8 confirma e volta; nascimento com máscara dd/mm/aaaa.
- Painel/admin: fólio libera com check-in da recepção; cargo "Gerente de Spa" casa e lança consumo; cartão No-Show no Gerencial (7 cartões); ativas/pizza/crescimento sem NO_SHOW; diária/RevPAR calculados sem fallback fixo; indicadores semeados rotulados "indicador de apresentação (editável)" (decisão do Fabiano pendente); alertas com setor bonito, dedupe e data; status real nas reservas; RBAC: Equipe/usuários só direção (backend 403), concierge sem afirmar limpeza vazia, sidebar financeira oculta p/ não-financeiro; agenda do Spa derivada de adicionais/consumos reais (vazio honesto); datas dd/mm/aaaa hh:mm; preços/cupons em seção própria antes da auditoria; chat equipe sem mensagem duplicada; tabelas mobile com rolagem indicada; menu do painel em português.
Verificado: testes Java 211/211 BUILD SUCCESS, npm build ok, screenshots pós-correção auditoria-final-*.png, reserva 404 intocada (cópias do banco em /tmp). Limites: mídia binária fora do repo (push só texto); esqueci-senha sem envio de e-mail; receita/despesas/lucro semeados aguardam decisão do Fabiano.

## §58 — Auditoria de qualidade do sistema: correção completa sem alterar o visual (16/12/2026)
Fabiano ordenou corrigir TODOS os bugs da auditoria linha a linha (31 críticos, 39 altos + médios/baixos) e caçar mais, com ordem firme de NÃO alterar o visual (paridade/galeria ficam exatamente como estão; item que só resolve mudando visual fica pendente reportado).
- Backend: webhook MP fail-closed com HMAC+valor; desconto só do plano real (Plus/Premium pendentes sem desconto até pagamento — cobrança Asaas aguarda chave/decisão); repagamento idempotente e estados terminais fechados; IDOR cartão salvo e token fora da API; demo isolada por clique, senha fora do erro, /equipe/papeis só equipe; RBAC real por cargo; consulta pública mascarada com rate-limit e cancelar/alterar só dono logado; notificações por conta; check-out exige paga+check-in+estadia começada, late checkout 50% da diária; concorrência com trava/@Version/constraints/idempotência; fail-safe Asaas (typo=erro, sandbox só false explícito=produção, HTTPS); H2 sem AUTO_SERVER; reembolso com id da cobrança e estado pendente; PIX confere provedor antes de expirar; reserva atômica; agendador expira trava/PIX; sessão 24h revogável anti força-bruta; KPIs/multa/pontos/cupom/chat/foto magic-bytes/erros sem vazar Spring corrigidos; health, headers/CSP, compressão e cache longo.
- Frontend (comportamento, visual revertido ao da paridade e conferido em 27 capturas de conferência visual): 401 limpo, anti-duplo-clique, chave mascarada, erro+retry, demo só confirmada pela API, busca/mapa com preço real, validação, polling, assistente sem confirmar com "ok", lazy loading (chunk 311KB).
- Infra/docs: .gitignore completo, CI, proxy dev, base subpasta, docs/backup H2, lixo media-generation removido.
- Testes: 246/246 BUILD SUCCESS (antes 210/211), build front verde, reserva 404 intocada.
- Pendentes honestos: cobrança real Plus/Premium via Asaas (chave sandbox/decisão), Spring 3.3.5 (sem rede p/ atualizar), itens visuais por ordem do Fabiano (countdown/oferta fictícios, modal plano escuro ilegível, contraste/toque/foco, idioma mobile oculto, assistente sobre modais, "online" fixo, links footer, i18n PT fixo).

## §59 — Home do hospedado igual à do Muse (16/12/2026)
Fabiano comparou prints do Muse (correto) com o hospedado no Render (desorganizado) e mandou deixar exatamente igual. Correções só de visual/texto, sem função nova:
- Header: logo à esquerda, menu centralizado (antes jogado para a direita), controles à direita; seletor PT integrado, sem quadrado verde-escuro, no claro e no escuro.
- Hero alinhado ao container centralizado de 1240px das seções.
- Barra de busca verde-escura (#16281f) com texto branco nos dois temas; Reservar/Buscar quartos verdes (#1e7d46), nunca navy/branco.
- Tipografia: Playfair Display (títulos, itálico) e Poppins (corpo e números/datas/preços) pelos woff2 locais em frontend/public/fonts (entram no build Docker, servidos em /fonts, conferido 200); removida a exclusão de dígitos por unicode-range que jogava números para a fonte do sistema.
- Cards das regras: só os 4 largos do Muse (Trava de 15 minutos, PIX 30 minutos, Chave digital às 11h, Extrato ao vivo); removido o card "Reserva protegida".
- Textos técnicos feios fora da tela: e-mail demo-...@demo.imperialpalace.local mascarado como "Hóspede Imperial Palace" (Preferências/Configurações/Minha estadia/painel) e dica de login da equipe sem e-mail/senha.
Verificado com screenshot local da home (hidden_files/git-paridade/s59-home-claro.png, servidor com cópia do banco, reserva 404 intocada) e DOM sem "Reserva protegida". Equivalentes aplicados ao artefato imperial-palace-github.

## §60 — Seletor PT sem quadrado de verdade + barra segue o tema (16/12/2026)
Fabiano, após o redeploy da §59: o quadrado preto do PT continuava, mesmo no modo claro e em Planos; e a barra de busca ficava escura no modo claro. Causa do PT: a regra genérica do tema escuro (`html.tema-escuro select`, fundo #1a2f25) tinha especificidade maior que `.lang-sel` e pintava por cima; somada à aparência nativa do select. Correção: regra mais específica (`.topo .lang-sel` e `html.tema-escuro .topo .lang-sel`) com `appearance:none`, fundo transparente, sem borda/sombra e setinha SVG branca — só "PT ⌄" integrado, claro e escuro, sobre hero e em Planos. Mesmo tratamento nos selects da barra de busca. Barra de busca volta a seguir o tema: branca no claro, verde-escura no escuro (a §59 a deixara escura nos dois a partir de print do tema escuro). Conferido em Chromium headless nos dois temas: backgroundColor rgba(0,0,0,0), borda 0, appearance none; screenshots s60-pt-claro/escuro/planos em hidden_files/git-paridade. Equivalentes no artefato imperial-palace-github.

## §61 — Nomenclatura profissional dos documentos, testes e arquivos (16/12/2026)
A pedido do Fabiano, os títulos e nomes com cara amadora foram trocados por nomes profissionais de domínio hoteleiro, sem mudar comportamento: a §58 virou "Auditoria de qualidade do sistema" e as revisões anteriores passaram a "revisão de qualidade" nos documentos e comentários de teste. Arquivos renomeados: testes de fólio/realocação/precificação e de preferências do hóspede com nome do domínio (antes nomeados pelo lote da revisão), e no front `PreferenciasHospede.tsx`, `conteudoHotel.ts` e `componentesCompartilhados.tsx` (antes abreviados/genéricos), com imports atualizados. Os pacotes Java (`auth`, `config`, `model`, `payment`, `repository`, `service`, `web`) já seguiam o padrão profissional em camadas e foram mantidos — renomeá-los seria risco sem ganho.

## §62 Conferência final pré-apresentação (16/12/2026)

Verificação completa antes da apresentação: build do front verde,
246/246 testes Java, fluxos clicados localmente (home, busca, mapa,
reserva com pagamento demo, login hóspede demo, Minha estadia,
planos, galeria, chat ao vivo, assistente, painel da equipe,
claro/escuro, PT sem quadrado, barra seguindo o tema) e site
hospedado conferido. Correção aplicada: em telas até 1500px o
menu do cabeçalho compacta para o seletor PT não sobrepor o item
"Contato" (visto em 1440px).

## §63 — Inventário de 79 quartos, perfis completos e regras da casa no backend (16/12/2026)
Backend (Java), a pedido do Fabiano para a apresentação de 17/12. **Inventário oficial: 79 quartos em 8 andares, 77 vendáveis + 2 de apoio fora da venda (101 Governança, 102 Manutenção — `vendavel=false`, em manutenção permanente com motivo claro, nunca disponíveis nem reserváveis).** Distribuição (andar = número/100): 1º 101–111 (2 apoio + 9 Standard), 2º 201–211 (6 Standard + 5 Deluxe), 3º/4º/5º x01–x08 históricos, 6º 601–612 (4 Deluxe + 4 Executiva + 4 Família), 7º 701–712 (4 Executiva + 4 Família + 4 Master), 8º 801–809 (2 Executiva + 2 Família + 5 Master). Categorias/diárias: Standard R$ 350 (15), Deluxe R$ 500 (15), Suíte Executiva R$ 780 (19), Família R$ 950 (13), Suíte Master R$ 1.250 (15). Migração/seed idempotente a cada subida (`garantirInventario`): banco existente ganha só os quartos que faltam, sem apagar reservas/dados; quartos históricos mantêm número, diária e capacidade — só o tipo é mapeado (Deluxe→Deluxe, Vista Piscina→Suíte Executiva, Família→Família, Imperial→Suíte Master), então 402/405/508 continuam reserváveis a R$ 780. Ocupação e KPIs agora contam sobre os 77 vendáveis (`totalQuartos=79`, `quartosVendaveis=77` na API). Seed/migração passou a rodar em transação de verdade no `@PostConstruct`, normalizando `version` nula de linhas antigas antes de atualizar (sem isso o Hibernate quebrava a subida num banco antigo — conferido numa cópia do banco real em /tmp, reserva do 404 intacta; banco original não foi tocado).
**Perfis:** proprietário com nome **Roger Kecler** (`proprietario@`, nome migrado no banco antigo sem mexer na senha); novos logins `administrador@imperialpalace.com` (Administrador, Direção: liderança, financeiro, gerencial, gerencia quartos, manutenção/no-show/consumo/realocação) e `financeiro@imperialpalace.com` (Financeiro: painel financeiro e valores, sem ser liderança). Total: 34 cargos, mesma senha de demonstração e slug sem domínio. Recepção, governança (sem ver valores — painel só de limpeza, confirmado), manutenção, RH, gerência, mensageiro e hóspede já existiam e foram mantidos.
**Regras conferidas/corrigidas:** check-in oficial 14h e check-out 12h com tolerância de 10 min viraram constantes do backend e vão no `GET /api/info` (com mínimo de 1 diária, trava de 15 min, PIX de 30 min e janela de cancelamento); mínimo de 1 diária explícito na validação de período; trava de 15 min e PIX não pago em 30 min já cancelavam sozinhos (agendador de 1 min + leitura). **Correção importante: a janela gratuita de cancelamento (48h, multa de 1 diária — política padrão já era essa) contava até a meia-noite do dia do check-in; agora conta até as 14h** — cancelar 50h antes das 14h (ex.: 2 dias antes ao meio-dia) é gratuito com reembolso total, dentro de 48h multa de 1 diária; prévia e cancelamento usam o mesmo cálculo, no-show segue com multa de 1 diária. Conflito registrado, sem quebrar o aprovado: o prompt novo diz "número do quarto só trava no check-in", mas a escolha do quarto exato no mapa é o diferencial aprovado do Imperial Palace — mantida. A chave digital segue abrindo às 11h do dia da chegada (regra dos quadros); o check-in oficial é 14h para a janela de cancelamento — se a chave deve passar a 14h, é decisão do Fabiano (muda teste e fluxo de apresentação).
**Limites honestos:** pagamento segue simulado no modo demonstração (Asaas sandbox/produção depende de chave e documentos, como já registrado); sem sincronização automática com Booking/Airbnb; NFS-e/fatura do check-out é documento interno (recibo), sem transmissão à prefeitura. Testes: nova suíte `InventarioPerfisRegrasTest` (12 testes: inventário, migração de banco antigo sem apagar reserva, perfis/RBAC, fronteira das 48h) e asserções antigas atualizadas para 79/77/34 sem enfraquecer preço/fluxo.

## §64 — Nova área de gestão azul-marinho/bege + conferência das regras (16/12/2026)
A pedido do Fabiano, com as imagens de referência: a área administrativa virou o Painel de Gestão azul-marinho + bege (sidebar escura com logo "Imperial Palace / PAINEL DE GESTÃO", item ativo cinza-azulado arredondado, card "Reservas diretas" com foto e botão laranja "Ver insights", usuário logado real e botões "Ver site do hotel"/"Sair" — o Sair usa o logout real). O site do hóspede continua verde-escuro/dourado exatamente como estava; todo o CSS novo vive em `frontend/src/gestao.css`, escopado em `.admin.gst`. Topo: busca global funcional (filtra reservas/hóspedes reais e navega), seletor PT/EN/ES do menu, botão Escuro/Claro (modo escuro da gestão em todas as páginas, persistido), sino de alertas e avatar com iniciais. Menu lateral completo com 30 seções funcionais sobre as APIs existentes, reaproveitando ReservasMovimento, GerencialTab, CuponsForm, PrecificacaoForm, GestaoQuartos, ListaUsuarios, chat, financeiro e política: Resumo do dia (primeira tela de administrador/recepção/financeiro; governança abre em Governança, manutenção em Manutenção — hero com data/frase calculada dos dados reais, botão Atualizar, pill de alertas, 6 números clicáveis + ADR/RevPAR, quartos vendáveis reais da API), Painel (donuts clicáveis de ocupação/distribuição/status, linha azul com pontos e área da ocupação de 30 dias, barras azul-marinho de receita prevista), Chegadas de hoje (preferências do hóspede, check-in com documento obrigatório), Previsão 30/90 dias (pico, dias lotados, receita prevista das reservas futuras), Mapa de ocupação (grade quartos×dias + blocos coloridos numerados por andar, andares derivados dos dados), Reservas, Risco/no-show derivado (PIX pendente, trava, check-in bloqueado, não chegou), Hóspedes (busca nome/CPF/passaporte, perfil recorrente com histórico/pontos), Balcão rápido (check-in/out, nova reserva, pagamento sinal/parcial/total com valor escolhido), Quartos, Atendimento (chat), Agendamentos (spa/transfer/café das reservas), Pacotes & cupons, Estoque do frigobar com reposição inteligente e alerta de estoque baixo, Escala por setor/turno, Governança com rota inteligente de limpeza (sem valores — RBAC visual mantido), Manutenção (urgente bloqueia o quarto), RH, Financeiro & Fiscal (fechamento de caixa por turno com sangria/diferença, fatura interna no check-out, night audit cobrando a 1ª diária), Gerência (KPIs), Usuários, Organograma dos cargos, Alertas, Proprietário (Roger Kecler), Auditoria & Segurança (log, sessão, 2FA/LGPD honestos, exportar dados), Reservas avançado (alteração de datas com prévia ao vivo por noite, realocação, documento obrigatório, achados e perdidos com foto reduzida), Quartos & Governança+, Relatórios & BI (CSV real), Módulos de gestão (grade de atalhos + atalhos de teclado g+letra, "/" busca, "?" ajuda) e Configurações (política/preços/regras). Estado da gestão (estoque, escala, caixa, achados) persiste no documento do painel quando a liderança tem acesso; senão, no navegador, rotulado na tela. As abas de andar do mapa do hóspede (App.tsx) agora derivam dos quartos reais, sem mudar o visual. Limites honestos: pagamento simulado; sinal/parcial não tem endpoint no servidor — fica registrado no caixa da gestão e o saldo só baixa na quitação total; sem sincronização automática Booking/Airbnb (previsão só das reservas do app/balcão); NFS-e é documento interno, não transmite à prefeitura; 2FA não disponível nesta versão.
Conferência das regras visíveis no front (mesma ordem): CERTO — trava de 15 min para pagar, PIX de 30 min com cancelamento automático, multa/reembolso calculados pelo servidor com prévia, late check-out até 14h nos planos, mínimo de 1 diária já imposto nas datas. ERRADO e corrigido — a chave digital aparecia "liberada às 11h" em 50 textos (home, regras, Minha estadia, comprovante, assistente nos 5 idiomas, depoimento): agora check-in/chave às 14h e a assistente responde check-in 14h/check-out 12h; a prévia de cancelamento não dizia a janela: agora mostra "gratuito até 48h antes do check-in (14h)" ou "dentro da janela de 48h: multa de 1 diária"; a trava de 10 min do check-out não aparecia: nota no modal de check-out digital; o mínimo de 1 diária ficou explícito nas mensagens de data. Não mexido de propósito: o site vende o quarto exato no mapa (identidade do hotel) — se o número só travar no check-in, isso é decisão de produto/backend, não texto.
Verificado: `npm run build` verde; varredura clicada das 30 seções em Chromium headless sem erros de console, busca global, atalho g+r, menu EN, modo escuro e governança sem valores — contra API simulada local com os mesmos formatos (a VM não tem Java para o backend real), screenshots em `hidden_files/gestao-nova/` do objetivo. Falta conferir contra o backend real após o deploy.

## §65 — Acessos da gestão por cargo: cada um só a sua parte (16/12/2026)
Pedido do Fabiano na véspera da apresentação: proprietário com visão geral, piscineiro só a parte do piscineiro, e assim nos 34 cargos. **Estava errado:** o menu lateral mostrava as 30 seções para qualquer login (módulos/atalhos/busca idem); `veValores` só excluía a Governança, então piscineiro/spa/A&B/segurança viam recebido hoje, ADR/RevPAR, receita/lucro (seção Proprietário), caixa/faturas e totais; `/api/equipe/painel` entregava a lista inteira de reservas (nome, quarto, datas) para qualquer cargo; chegadas/saídas e ações de reserva (check-in/out, cancelar, alterar, chave, extrato) aceitavam qualquer liderança; RH e Analista de Compras, por estarem no setor financeiro, recebiam caixa e receita no meu-painel; reserva aberta por outro cargo vazava valores pelos campos vizinhos (diária, preços por noite, descontos, multa). **Corrigido:** `AuthService.secoesGestao(cargo,setor)` define as seções de cada cargo (Proprietário/Administrador/Gerente Geral = 30; recepção = operação do hóspede; financeiro = dinheiro; governança = limpeza/quartos sem valores; spa/A&B = agenda/atendimento/estoque; manutenção/piscineiro = chamados; RH = equipe/escala; segurança = alertas/mapa; etc.), vai na sessão e no meu-painel, e o front filtra menu, módulos, atalhos, busca e a tela inicial (com o mesmo mapa como reserva p/ sessão antiga). Valores do hotel só Direção máxima, Financeiro e Recepção que atende (`podeVerValores`); balcão só recepção/direção; turno da escala só RH/direção/operações edita; estoque só quem trabalha com ele edita e preço só A&B/compras/financeiro/direção/recepção. Backend: painel da equipe filtra reservas por perfil (spa só spa, restaurante só pedidos/café, mensageiro só chegadas hoje/amanhã, governança só estadia vigente p/ preparar o quarto sem valores, manutenção/segurança/RH/compras sem lista de hóspedes); chegadas/saídas só recepção/concierge/mensageiro/direção/financeiro (403 p/ o resto); abrir reserva 403 p/ manutenção/segurança/RH/compras e sem nenhum valor p/ quem não é recepção/direção/financeiro; extrato, quitar saldo e prévia de cancelamento só quem vê valores; check-in/out/cancelar/alterar/chave só recepção/direção/operações; meu-painel de RH/Compras sem caixa/receita e Gerente de Operações sem receita; manutenção de quarto agora também é executada pelo setor Manutenção (antes piscineiro/técnico nem conseguiam encerrar chamado). **Fechado demais e aberto:** Administrador entra no gerencial/KPIs/auditoria do front (backend já permitia). Testes: nova `AcessosGestaoTest` (3) + preferência do Spa atualizada p/ a regra nova; suíte **261/261**, build do front verde. Equivalente aplicado no artefato `imperial-palace-github`.

## §66 — Desconto dos planos aplica de verdade na reserva (17/12/2026)
Ordem do Fabiano no dia da apresentação, revertendo a pendência do §58 (Plus/Premium pendentes sem desconto e Essencial anunciando 10% sem aplicar): **assinar/trocar de plano ativa na hora** — Essencial (grátis) **10%**, Plus **20%** e Premium **30%** de desconto nas diárias das reservas seguintes. O pagamento da mensalidade segue demonstrativo/simulado, como o resto do site (sem cobrança real via Asaas por enquanto). **Estava errado:** `trocarPlano` gravava Plus/Premium em `planoPendente` (sem desconto) e o Essencial como `plano=null` (desconto zero); a prévia do front ainda mostrava o desconto como se estivesse ativo (`r.plano || p.id`), então prévia e cobrança divergiam. **Corrigido:** `HotelService.trocarPlano` grava o plano ativo na conta (`ESSENCIAL`/`PLUS`/`PREMIUM`, pendente sempre limpo; cancelar/downgrade volta ao Essencial; plano inválido é erro e não muda nada; equipe e conta demo continuam sem assinar). A reserva já calculava pelo plano da conta — agora ele existe: desconto sai das diárias, **cupom aplica depois do plano** (base = diárias − desconto do plano, sem duplicar), taxa de 10% sobre o subtotal com desconto; prévia do mapa/booking e resumo da assistente usam a mesma taxa do plano atual, a sessão só guarda o plano que o servidor confirmou, e reserva/extrato/folio mostram o mesmo `descontoPlano`. Quem não ativou plano não tem desconto, quem está no Essencial não ganha desconto de plano pago e pedir `PREMIUM` no corpo da reserva continua não dando nada — vale só o plano atual da conta; reserva já criada mantém o plano dela (trocar de plano vale para as seguintes). Textos de "aguardando pagamento/sem desconto" removidos (API responde "Plano X ativo — N% de desconto nas diárias das suas próximas reservas"). Valores conferidos em teste (Deluxe R$ 500 × 2 noites = R$ 1.000): Essencial −R$ 100 → total R$ 990; Plus −R$ 200 → R$ 880; Premium −R$ 300 → R$ 770; sem plano R$ 1.100; Plus + BEMVINDO10: −R$ 200 do plano e −R$ 80 do cupom (10% dos R$ 800 restantes) → R$ 792. Testes: novas `PlanosDescontoTest` (7) e `PlanosDescontoWebTest` (2, reserva + extrato batendo) e os dois testes antigos do §58 atualizados para a regra nova; suíte **270/270**, build do front verde, visual intocado, reserva 404 intocada.

## §67 — Assistente não entra como proprietário/equipe + 2 bugs (17/12/2026)
Ordem do Fabiano no dia da apresentação: a assistente/IA não pode oferecer nem executar "entrar como Proprietário/equipe/cargo". **Removido da IA:** botão/opção "Como equipe", pergunta "hóspede ou equipe?", pergunta de cargo, confirmação "Vou entrar como {cargo}" e o login direto com a senha de demonstração (`loginDemo`/`SENHA_DEMO` saíram do front — só a assistente usava). Os textos que ofereciam ("Quer que eu entre como Proprietário?", financeiro/admin/ajuda) foram reescritos nos 5 idiomas: liderança entra pela tela de login normal. Pedir login à assistente agora só abre a tela de login (e-mail preenchido se a pessoa disser) ou o cadastro — login normal da equipe fora da IA intocado. **Bugs corrigidos na mesma passada:** (1) 12 textos existiam só em português e apareciam em PT nos outros idiomas (janela de cancelamento, nota da trava do check-out, título/subtítulo de Planos, Reservar, setas das avaliações) — traduzidos EN/ES/FR/DE; (2) visitante perguntando "quantos funcionários" à assistente caía no erro genérico (a lista de cargos exige login de equipe, 403) — agora responde o total/setores conhecidos. Verificado: `npm run build` verde, bundle sem a oferta, suíte Java **270/270**, reserva 404 intocada.

## §68 — Rodada de QA do dia da apresentação: persistência da gestão + erros de API (17/12/2026)
Caça a bugs com instância local isolada (banco temporário), matriz dos 34 cargos, ciclo completo do hóspede, idiomas (851 chaves × 5, paridade total), mobile 390px e console via Chromium headless; site hospedado conferido só em leitura (bundle idêntico ao local, APIs públicas e 401 corretos). **Corrigidos:** (1) **liderança sem financeiro não salvava nada na gestão** — Governanta, Gerente de Spa/A&B/Manutenção, Chef, Encarregado, Chefe de Segurança e Gerentes de Operações/Recepção recebiam o painel sem receita/lucro e o salvamento (estoque, escala etc.) era recusado com 403; agora as chaves financeiras ausentes são preservadas no servidor e só gravar valor diferente é proibido; o documento filtrado também não traz mais diária média/RevPAR de exemplo. (2) Gestão chamava chegadas/saídas e a lista de usuários para cargos sem acesso — 403 no console ao abrir; agora só chama quem tem permissão (mesma regra do backend). (3) Assistente: cargo restrito perguntando chegadas/saídas caía no erro genérico e liderança sem financeiro ouvia os valores em branco — respostas claras nos 5 idiomas. (4) Método HTTP errado virava 500 (agora 405), Content-Type errado 415, e data inválida vazava detalhe interno do Spring em inglês (agora mensagem amigável). (5) Cadastro/perfil/check-in aceitavam menor de 18 anos pela API, contra a regra da tela — backend confere a maioridade. (6) Cartão vencido ficava salvo e re-salvar o mesmo cartão mantinha a validade antiga — validade passada é recusada e re-salvar atualiza titular/validade. Visual aprovado intocado; reserva 404 e dados reais intocados. Testes novos em `GestaoPersistenciaEErrosApiTest`.

## §69 — Login e reserva não somem mais ao reiniciar/dormir a hospedagem (17/12/2026)
Relato do Fabiano após os testes no Render: depois de ~30 min o login sumia e não dava para entrar de novo; e a hospedagem feita sumia ao sair e voltar, com o quarto livre de novo. **Causas (três):** (1) a sessão vivia só em memória (mapa no processo, 24h) — quando o Render free dorme/reinicia, o token morria e o site deslogava; (2) o botão "Entrar como hóspede" criava uma conta demo efêmera nova a cada clique, com senha aleatória — ao sair, não havia como voltar e a reserva paga ficava órfã; (3) o banco H2 fica no disco temporário do plano free: dormida/deploy apaga o arquivo e contas criadas e reservas somem junto (só a equipe é re-semeada). Reserva **paga** nunca expirou por regra (a expiração só cancela trava de 15 min/PIX de 30 min não pagos) — ela sumia junto com o banco. **Corrigido no código:** sessão persistida no banco (`sessoes_conta`, só o SHA-256 do token), validade de 30 dias com renovação deslizante no uso (front alinhado em 30 dias), revogação/logout/troca de e-mail/senha e exclusão de conta limpam também a sessão persistida; conta demo **persistente única** reutilizada a cada clique (sair e voltar mantém as reservas; trade-off: dados da demo acumulam e são visíveis para quem clicar — dado real vai na conta de "Criar conta"); pagamento limpa os relógios de trava/PIX da reserva paga; suporte a **Postgres externo via `DATABASE_URL`** (`BancoExternoConfig` traduz `postgres://...` para JDBC, driver no `pom.xml`) e `render.yaml` (blueprint web + Postgres) para os dados morarem fora do serviço; caminho do H2 absoluto via `DB_PATH=/app/data/...` no Dockerfile. **Limite honesto:** sem ligar um banco externo (variável `DATABASE_URL` no serviço do Render, ou disco persistente pago), o plano free continua apagando o H2 quando dorme — nenhum código dentro do serviço muda isso; o Postgres free do Render expira em 30 dias (produção contínua: plano pago ou Neon/Supabase). Testes novos em `SessaoPersistenteTest` (reinício simulado com memória zerada: token válido, relogin, reserva paga visível e nunca expirada; demo sair/voltar na mesma conta; tradução da `DATABASE_URL`), teste da demo atualizado em `AuthControllerTest` e isolamento do cupom em `SegurancaServiceTest` (restaura a validade que o teste altera). Equivalente aplicado no artefato `imperial-palace-github` (sessão 30 dias deslizante, demo persistente, paga sem relógio e nunca cancelada por expiração).
