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
  402 com a reserva futura (hoje+3 → hoje+5) que cria o conflito
  402→405, e as demais nos andares 3 e 5 (a ocupação desses andares
  não consta das referências, §34.5).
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

## 6. Como rodar

Ver `COMO-RODAR.md`. Resumo: descompactar, entrar na pasta,
`.\mvnw.cmd spring-boot:run` (Windows) ou `./mvnw spring-boot:run`
(Linux/Mac), abrir `http://127.0.0.1:8081` (a porta 8080 costuma estar
ocupada; use `$env:SERVER_PORT=8081` antes de rodar). Para recomeçar
do zero, pare o app e apague a pasta `data/`.
