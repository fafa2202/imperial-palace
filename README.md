# Imperial Palace — Hotel & Resort (Java + React)

Site completo do hotel Imperial Palace em **Java 21 + Spring Boot 3 + React
(Vite + TypeScript)**. Backend REST com **banco de dados de verdade (H2 em
arquivo, via Spring Data JPA)** — contas, reservas, extrato, preferências,
cartões, notificações e edições do painel administrativo sobrevivem a
reiniciar o app. O frontend React é servido pelo próprio Spring Boot: o site
inteiro roda com um só comando.

> ⚠ **Pagamento de DEMONSTRAÇÃO.** O site nasce com o provedor de exemplo
> ativo: nenhum valor é cobrado, nenhum dado de cartão é guardado (só
> bandeira, últimos 4 dígitos, nome e validade vão para o servidor — nunca
> o número completo nem o CVV) e o PIX é um código BR Code de exemplo, que
> nenhum aplicativo de banco reconhece. Veja "Ativar o pagamento real" no
> fim deste README.

> O app **não usa dados simulados**: tudo passa pelo backend Java com
> banco H2. Os dados são de demonstração, semeados na primeira execução —
> não são os dados do site ao vivo. A mídia (fotos, vídeos, fontes) fica
> versionada em `frontend/public/` — ver "Mídia no repositório" abaixo.
> Para desenvolver: backend na 8081 + `npm run dev` (proxy `/api`), ver
> "Desenvolvimento" logo abaixo. Testes: `./mvnw test` (211 em dez 2026).

## Como rodar

Pré-requisitos: **Java 21** e **Node.js 20.19+ ou 22.12+** (exigência do
Vite 8 — Node 18 não compila o frontend; o site roda sem Node depois de
compilado).

```bash
# 1. Compilar o frontend React (só na primeira vez, ou quando mudar o frontend)
cd frontend
npm install
npm run build     # gera src/main/resources/static/
cd ..

# 2. Rodar o site (o ./mvnw baixa o Maven 3.9.9 sozinho na primeira vez;
# se você já tem Maven instalado, pode usar mvn no lugar de ./mvnw)
./mvnw spring-boot:run
```

Abra **http://localhost:8080**

### Desenvolvimento (Java + frontend com recarregamento)

Dois terminais — o Vite encaminha `/api` para o backend na porta 8081
(proxy configurado em `frontend/vite.config.ts`):

```bash
# Terminal 1 — backend na 8081
SERVER_PORT=8081 ./mvnw spring-boot:run

# Terminal 2 — frontend com hot-reload
cd frontend && npm install && npm run dev
```

Abra **http://localhost:5173**. (Para o backend em outra porta:
`VITE_API_PROXY_TARGET=http://localhost:8080 npm run dev`.)

Na primeira execução o app cria o banco em `./data/imperial-palace.mv.db`
e semeia: **24 quartos** (andares 3, 4 e 5), as **32 contas da equipe**,
notificações gerais e o painel administrativo padrão. Para recomeçar do
zero, pare o app e apague a pasta `data/`.

Para gerar o `.jar` (roda sem Maven depois):

```bash
./mvnw package -DskipTests
java -jar target/imperial-palace-1.0.0.jar
```

## O que o site tem

- **Reserva escolhendo o quarto exato no mapa** (401–408 por andar;
  Deluxe R$ 500, Vista Piscina R$ 780, Imperial R$ 1.250, Suíte Família
  R$ 950). Quarto ocupado mostra **"Quarto ocupado no momento"** logo
  abaixo dele no mapa. Conflito sugere o quarto equivalente: **402
  ocupado → 405** (mesma Vista Piscina, mesmo andar), nunca um erro seco.
- **Trava de 15 minutos** no pagamento (timer visível). **PIX não pago em
  30 min cancela sozinho** e libera o quarto.
- **Chave digital** só depois do pagamento **e** do check-in online, e só
  abre **às 11h no dia da chegada**.
- **Check-in online**: CPF com dígitos verificadores (ou passaporte),
  acompanhantes, pedidos especiais. **Check-out digital**: revisão do
  extrato, pagamento do saldo, recibo (ex.: `REC-1-2026`), late check-out,
  avaliação — ao fechar, o quarto é liberado, a chave é desativada e a
  governança é avisada.
- **Extrato ao vivo** com preço por unidade, quantidade e total por linha.
  Frigobar: água R$ 8, refrigerante R$ 12, cerveja R$ 18, vinho R$ 95,
  suco R$ 14, snacks R$ 16, chocolate R$ 15, frutas R$ 24.
- **Sino de notificação** com bolinha de não lidas (descontos, novidades e
  avisos da estadia), salvo por usuário.
- **Planos**: Essencial grátis (10% off), Plus R$ 49/mês (20% off),
  Premium R$ 99/mês (30% off). Conta nova começa **sem plano** — o plano
  só vale quando o hóspede escolhe na aba Planos (e pode ser cancelado).
  O desconto aparece na reserva e no extrato.
- **Clube Imperial**: 1 ponto por R$ 1 gasto, creditado no **check-in
  online sobre o valor pago**; o consumo da estadia entra como
  complemento no check-out, sem contar duas vezes; estorno se cancelar
  depois do check-in. Níveis Bronze (×1), Prata (×1,25), Ouro (×1,5) e
  Diamante (×2); **pontos em dobro no mês do aniversário**. 1.000 pontos
  = R$ 50 de desconto, combinável com o plano. Ex.: 402 × 2 noites sem
  plano = R$ 1.716 pagos → **1.716 pontos** no check-in (Bronze → Prata).
- **Pagamento em abas** (Resumo / Cartão / PIX) e **"Minha estadia" em
  7 abas** (Reservas, Extrato, Clube Imperial, Pedir no quarto, Meus
  cartões, Preferências, Plano), uma por vez. Cartões salvos e PIX com QR
  Code (BR Code) + copia e cola.
- **Galeria** com filtros e lightbox, depoimentos, 5 idiomas (PT/EN/ES/
  FR/DE).
- **Painel administrativo** (só para a equipe, nunca para hóspedes) com
  6 abas — Visão geral, Reservas & movimento, Alertas automáticos,
  Equipe, Financeiro, Relatórios — editável e salvo no banco, indicador
  de **lucro R$ 88.300** (receita R$ 326.400 − despesas R$ 238.100) e
  **gestão de quartos** (adicionar/editar/remover) só para Proprietário,
  Gerente Geral, Gerente de Operações e Gerente de Recepção. Listas de
  chegadas e saídas do dia para a recepção.

## Fluxo completo para apresentar

1. **Escolher o quarto exato no mapa** — na página inicial, toque num
   quarto (ex.: **402, vista para a piscina**), informe o nome e as
   datas. O quarto fica **travado por 15 minutos** (timer na tela) e o
   total sem plano é R$ 1.716 para 2 noites.
2. **Pagar com cartão (exemplo)** — aba Cartão, use **4111 1111 1111 1111**
   (aprova). Para ver a trava de calote, use **4000 0000 0000 0002**
   (recusa): o check-in e a chave ficam bloqueados até regularizar.
3. **Ou pagar com PIX (exemplo)** — aba PIX, com QR Code e código copia
   e cola (timer de **30:00**). Toque em **"Simular PIX pago"** para
   confirmar. Se deixar expirar 30 min, a reserva cancela sozinha e o
   quarto libera.
4. **Check-in online** — em "Minha estadia", preencha o CPF (ex.:
   529.982.247-25) e faça o check-in: **+1.716 pontos** do Clube Imperial
   na hora (402 × 2 noites). A chave digital só libera às 11h do dia da
   chegada.
5. **Extrato ao vivo** — peça água no frigobar: a linha "Água · R$ 8,00"
   entra no extrato na hora, com quantidade e total.
6. **Ficar mais dias** — com check-in hoje e 2 diárias no 402, toque em
   "Ficar +2 dias": o sistema avisa **"O 402 está ocupado amanhã. Quer
   mudar para o 405?"** (nunca um erro seco). Aceite e o mensageiro é
   avisado de levar as malas do 402 para o 405 às 11h.
7. **Check-out digital** — revise o extrato, pague o saldo, receba o
   recibo e avalie: o quarto libera, a chave desativa e a camareira
   recebe o alerta "O quarto 402 foi pago e está vazio, pode ir limpar!".
8. **Painel da equipe** — entre como `gerente.geral` e abra a área
   administrativa: indicadores, chegadas/saídas, financeiro com lucro e
   gestão de quartos. Entre como `camareira` e veja só os alertas de
   limpeza, **sem nenhum valor financeiro**.

## Login de demonstração (por cargo, não por pessoa)

O login é só **"Login ou e-mail" + "Senha" + "Entrar"**. Não há lista de
cargos na tela — cada cargo entra com o seu e-mail. A senha é **única e
compartilhada por toda a equipe: `imperial123`**, guardada só como hash
BCrypt (nunca em texto claro). Isso é demonstração: qualquer pessoa com
essa senha abre o painel de qualquer cargo. Para login real por pessoa,
veja "Login real (o que falta)" no fim deste README.

> Dá para digitar só o slug (`gerente.geral`) — o site completa com
> `@imperialpalace.com` sozinho.

O hóspede **cria a própria conta** ("Criar conta": nome, e-mail, senha
mín. 6) e, ao criar, responde o que quer na estadia (massagens,
descontos, frigobar, café da manhã no quarto, alergias).

### Acessos de demonstração (todos com a senha `imperial123`)

| E-mail | Cargo | O que essa pessoa vê |
|---|---|---|
| `proprietario@imperialpalace.com` | Proprietário | Hotel inteiro: 8 setores, 32 cargos, financeiro completo, gestão de quartos |
| `gerente.geral@imperialpalace.com` | Gerente Geral | Hotel inteiro + gestão de quartos |
| `gerente.operacoes@imperialpalace.com` | Gerente de Operações | Operação + gestão de quartos |
| `gerente.recepcao@imperialpalace.com` | Gerente de Recepção | Recepção + chegadas/saídas + gestão de quartos |
| `recepcionista@imperialpalace.com` | Recepcionista | Check-ins do dia, reservas |
| `concierge@imperialpalace.com` | Concierge | Pedidos dos hóspedes |
| `mensageiro@imperialpalace.com` | Mensageiro | Só entregas de malas (ex.: 402 → 405 às 11h) — sem valores |
| `telefonista@imperialpalace.com` | Telefonista | Reservas por telefone |
| `governanta@imperialpalace.com` | Governanta | Governança, limpeza — sem valores financeiros |
| `camareira@imperialpalace.com` | Camareira | Quartos para limpar + alertas — sem valores financeiros |
| `auxiliar.limpeza@imperialpalace.com` | Auxiliar de Limpeza | Áreas comuns e corredores — sem valores |
| `encarregado.lavanderia@imperialpalace.com` | Encarregado de Lavanderia | Roupa de cama, toalhas e uniformes |
| `gerente.ab@imperialpalace.com` | Gerente de A&B | Restaurante e bar |
| `chef.cozinha@imperialpalace.com` | Chef de Cozinha | Cozinha |
| `cozinheiro@imperialpalace.com` | Cozinheiro | Cozinha |
| `garcom@imperialpalace.com` | Garçom | Mesas e quartos |
| `barman@imperialpalace.com` | Barman | Bar |
| `gerente.spa@imperialpalace.com` | Gerente de Spa | Agenda do spa |
| `massoterapeuta@imperialpalace.com` | Massoterapeuta | Agenda de massagens |
| `esteticista@imperialpalace.com` | Esteticista | Pele, unhas e bem-estar |
| `recepcionista.spa@imperialpalace.com` | Recepcionista de Spa | Recepção do spa |
| `gerente.financeiro@imperialpalace.com` | Gerente Financeiro | Caixa, relatórios e indicadores |
| `contador@imperialpalace.com` | Contador | Contas, impostos e folha |
| `analista.compras@imperialpalace.com` | Analista de Compras | Pedidos de compras |
| `rh@imperialpalace.com` | RH | Folha (50 funcionários) e equipe |
| `gerente.manutencao@imperialpalace.com` | Gerente de Manutenção | Chamados de manutenção |
| `tecnico.manutencao@imperialpalace.com` | Técnico de Manutenção | Chamados de conserto |
| `piscineiro.jardineiro@imperialpalace.com` | Piscineiro / Jardineiro | Piscina e áreas verdes |
| `chefe.seguranca@imperialpalace.com` | Chefe de Segurança | Rondas e segurança |
| `vigilante@imperialpalace.com` | Vigilante | Rondas e entrada do hotel |
| `instrutor.academia@imperialpalace.com` | Instrutor de Academia | Agenda da academia |
| `recreacionista@imperialpalace.com` | Recreacionista | Atividades e animação |

Os 12 cargos de liderança (Proprietário, Gerente Geral, Gerente de
Operações, Gerente de Recepção, Governanta, Encarregado de Lavanderia,
Gerente de A&B, Chef de Cozinha, Gerente de Spa, Gerente Financeiro,
Gerente de Manutenção, Chefe de Segurança) têm o painel administrativo
completo do seu setor; os demais veem só o painel do próprio cargo.

Como testar cada cargo (exemplo rápido):

```bash
# 1. Login da camareira (guarde o token)
TOKEN=$(curl -s -X POST http://localhost:8080/api/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"usuario":"camareira@imperialpalace.com","senha":"imperial123"}' | python3 -c 'import sys,json;print(json.load(sys.stdin)["token"])')

# 2. Painel dela — repare que não há nenhum valor financeiro
curl -s http://localhost:8080/api/meu-painel -H "X-Auth-Token: $TOKEN"

# 3. Sem token, o painel é negado
curl -s http://localhost:8080/api/meu-painel
# {"erro":"Faça login para ver o seu painel."}

# 4. Criar conta de cliente
# (e-mail com carimbo de tempo: rodar de novo com o mesmo e-mail dá erro de conta já existente)
curl -s -X POST http://localhost:8080/api/auth/cadastro-cliente \
  -H 'Content-Type: application/json' \
  -d "{\"nome\":\"Maria Silva\",\"email\":\"maria+$(date +%s)@email.com\",\"senha\":\"senha123\"}"
```

## Endpoints (REST)

Base `/api`. Autenticação por header `X-Auth-Token` (token devolvido
pelo login/cadastro).

| Método | Rota | O que faz |
|---|---|---|
| POST | `/auth/login` | Login: `{"usuario":"camareira@imperialpalace.com","senha":"imperial123"}` → token + cargo |
| POST | `/auth/cadastro-cliente` | Cria conta de hóspede: `{"nome":"...","email":"...","senha":"..."}` (mín. 6) → token |
| POST | `/auth/logout` | Encerra a sessão |
| GET | `/meu-painel` | Painel filtrado pelo cargo logado |
| GET | `/conta` | Dados da conta logada |
| POST | `/conta/plano` | Troca/cancela o plano (`{"plano":"PREMIUM"}` ou `null`) |
| POST | `/conta/preferencias` | Salva preferências e data de nascimento |
| GET | `/conta/clube` | Clube Imperial: pontos, nível, progresso |
| GET | `/minhas-reservas` | Reservas da conta logada |
| GET | `/notificacoes` | Sino (gerais + da conta) |
| POST | `/notificacoes/lidas` | Marca todas como lidas |
| GET | `/cartoes` | Cartões salvos (só bandeira + últimos 4) |
| POST | `/cartoes` | Adiciona cartão (validação Luhn; número/CVV nunca guardados) |
| DELETE | `/cartoes/{id}` | Remove cartão salvo |
| GET | `/quartos` | Lista os quartos |
| GET | `/quartos/mapa` | Mapa com `ocupado` e `avisoOcupado` por quarto |
| GET | `/frigobar` | Itens do frigobar com preços |
| GET | `/info` | Provedor de pagamento ativo, prazos e planos |
| POST | `/reservas` | Cria reserva (trava 15 min; `{"plano":...,"pontosUsados":...}` opcionais) |
| GET | `/reservas/{id}` | Detalhe da reserva |
| POST | `/reservas/{id}/cancelar` | Cancela (estorna pontos se já houve check-in) |
| POST | `/reservas/{id}/pagamento-cartao` | Paga com cartão (`{"numeroCartao":...}` ou `{"cartaoSalvoId":...}`) |
| POST | `/reservas/{id}/pagamento-pix` | Gera PIX com BR Code (30 min) |
| POST | `/reservas/{id}/simular-pix-pago` | Confirma o PIX (demonstração) |
| POST | `/reservas/{id}/checkin-online` | Check-in online (CPF/passaporte; credita pontos) |
| POST | `/reservas/{id}/liberar-chave` | Libera a chave (pago + check-in + dia da chegada + 11h) |
| POST | `/reservas/{id}/checkin` | Check-in na recepção |
| POST | `/reservas/{id}/checkout-digital` | Check-out digital (saldo, recibo, avaliação) |
| POST | `/reservas/{id}/checkout` | Check-out simples |
| GET | `/reservas/{id}/extrato` | Extrato ao vivo da reserva |
| POST | `/reservas/{id}/pedido` | Pedido no quarto (frigobar/spa) |
| POST | `/hospede/{id}/consumo` | Lança consumo no extrato |
| POST | `/hospede/{id}/ficar-mais-dias` | Estende a estadia (conflito → sugere 405) |
| GET | `/equipe/painel` | Painel da equipe por perfil |
| GET | `/equipe/alertas` | Alertas automáticos |
| GET | `/equipe/chegadas-hoje` | Chegadas do dia (recepção) |
| GET | `/equipe/saidas-hoje` | Saídas do dia (recepção) |
| GET | `/admin/painel` | Painel administrativo (liderança) |
| PUT | `/admin/painel` | Salva edições do painel (liderança) |
| POST | `/admin/quartos` | Adiciona quarto (4 cargos) |
| PUT | `/admin/quartos/{numero}` | Edita quarto (4 cargos) |
| DELETE | `/admin/quartos/{numero}` | Remove quarto (4 cargos) |
| POST | `/webhooks/mercadopago` | Webhook de confirmação (modo real) |

Exemplo rápido com curl (depois de criar uma reserva e anotar o `id`):

```bash
curl -s http://localhost:8080/api/quartos/mapa | head -c 400
# Datas futuras geradas na hora (data no passado é recusada):
curl -s -X POST http://localhost:8080/api/reservas -H 'Content-Type: application/json' \
  -d "{\"quartoNumero\":402,\"hospedeNome\":\"Fabiano\",\"checkin\":\"$(date -d '+30 days' +%F)\",\"checkout\":\"$(date -d '+32 days' +%F)\"}"
```

## Testes

```bash
./mvnw test
```

**211 testes, todos passando** (contagem de 16 dez 2026; confira com `./mvnw test`), cobrindo as regras dos quadros: conflito
402 → 405 (na reserva e ao ficar mais dias), expiração da trava de 15
min, expiração do PIX de 30 min, cartão recusado bloqueando check-in e
chave, chave só após check-in online e às 11h, CPF válido/inválido,
passaporte aceito, BR Code do PIX válido, aviso de quarto ocupado no
mapa, pontos no check-in + complemento no check-out sem contar duas
vezes + estorno no cancelamento + dobro no mês do aniversário +
plano Premium + pontos combinados, e o login: senha da equipe guardada
só como hash BCrypt, camareira e mensageiro sem nenhum valor financeiro
no painel, cliente sem painel da equipe, liderança com painel admin e
demais cargos sem.

## Estrutura

```
pom.xml                            # Spring Boot 3.3.5, JPA + H2 + spring-security-crypto
src/main/java/com/imperialpalace/
  ImperialPalaceApplication.java
  config/AppConfig.java            # Clock (permite testar expiração) + BCrypt
  model/Conta.java, Quarto.java, Reserva.java, Consumo.java, Alerta.java,
        Notificacao.java, CartaoSalvo.java, PainelDoc.java, Plano.java,
        ClubeImperial.java         # níveis e multiplicadores de pontos
  auth/AuthService.java, Usuario.java   # login demo por cargo + painéis filtrados
  payment/PaymentProvider.java     # contrato
  payment/DemoPaymentProvider.java # demonstração (padrão)
  payment/MercadoPagoPaymentProvider.java  # real (stub documentado)
  payment/PaymentConfig.java       # escolhe o provedor por env
  service/HotelService.java        # regras: trava, PIX, conflito 402→405,
                                   #   chave 11h, check-in/out digital, planos, clube
  service/CpfValidator.java, BrCode.java   # CPF e BR Code do PIX
  repository/ContaRepository.java, QuartoRepository.java, ReservaRepository.java,
        ConsumoRepository.java, AlertaRepository.java, NotificacaoRepository.java,
        CartaoSalvoRepository.java, PainelDocRepository.java
  web/HotelController.java         # API REST (/api/...)
src/main/resources/
  application.properties           # H2 em arquivo ./data/imperial-palace
  static/                          # frontend React compilado (gerado por npm run build)
src/test/java/...                   # 211 testes das regras (dez 2026)
frontend/                          # React + Vite + TypeScript (o site)
  src/App.tsx, api.ts, i18n.ts (PT/EN/ES/FR/DE), Auth.tsx, Booking.tsx,
      Stay.tsx, Admin.tsx, components.tsx, data.ts, styles.css
```

Para mexer no frontend: edite em `frontend/src/` e use o modo de
desenvolvimento acima (`npm run dev` com proxy `/api` → backend na 8081),
ou rode `npm run build` e reinicie o Spring Boot.

**Mídia no repositório:** fotos, vídeos e fontes são versionados de
propósito em `frontend/public/` (`media/`: 26 fotos `.jpg` e 10 vídeos
`.mp4`, ~28 MB; `fonts/`: 6 arquivos `.woff2`; mais `assistente.png` e
`assistente-corpo-inteiro.png`). O `npm run build` copia tudo para
`src/main/resources/static/`, que também é versionado — é isso que
permite rodar o site só com `./mvnw`, sem Node. Se um clone vier sem a
mídia (download parcial, ZIP sem binários), o site abre mas sem fotos e
vídeos: confira se `frontend/public/media/` existe antes de rodar.
Arquivos `media-generation-*.json` e pastas `.thumbnails/` são lixo de
geração, estão no `.gitignore` e podem ser apagados.

## Login real (o que falta)

O login atual é só demonstração: uma senha única e visível para a equipe
(`imperial123`, hash BCrypt no banco) e sessão por token em memória. Para
login de verdade, falta:

1. **Senha por pessoa** — uma senha própria para quem ocupa cada cargo
   (hoje o acesso é por cargo, não por pessoa).
2. **Sessão de verdade** — trocar o token em memória por sessão com
   expiração (Spring Security / JWT) e proteger as rotas por cargo.
3. **Cadastro e troca de senha** — tela de admin (Proprietário/Gerente
   Geral) para criar contas da equipe e redefinir senhas, além de
   confirmação de e-mail e "esqueci minha senha" para o cliente.

O filtro por cargo já está no lugar certo para isso: `AuthService`
decide o que cada cargo vê no backend, então o passo real é trocar a
origem das senhas (única → uma por pessoa), sem mudar os painéis.

## Pagamento real via Asaas (PIX + cartão)

Variáveis de ambiente (nunca cole chave no código nem em arquivo do repo):

| Variável | O que é |
|---|---|
| `PAYMENT_PROVIDER=asaas` | Liga o provedor Asaas (sem isso, roda a demonstração) |
| `ASAAS_API_KEY` | Chave da conta Asaas |
| `ASAAS_SANDBOX=true` | **Padrão e obrigatório para testar**: usa o sandbox (`api-sandbox.asaas.com`), sem dinheiro real |
| `ASAAS_WEBHOOK_TOKEN` | Token que valida as notificações do webhook `POST /api/asaas/webhook` |
| `ASAAS_BASE_URL` | Opcional: aponta para outro servidor (testes) |

```bash
PAYMENT_PROVIDER=asaas ASAAS_API_KEY=<chave-sandbox> ASAAS_SANDBOX=true \
  ASAAS_WEBHOOK_TOKEN=<seu-token> ./mvnw spring-boot:run
```

> ⚠ **Sandbox primeiro, sempre.** A chave de sandbox começa com
> `$aact_hmlg_...` e a de produção com `$aact_prod_...`. Só passe para
> produção (`ASAAS_SANDBOX=false`) depois que os documentos da conta
> forem aprovados — e **nunca teste com a chave de produção**. Sem
> `ASAAS_API_KEY`, o site volta sozinho para o pagamento de demonstração.

## Banco de dados: backup e migrations

Backup/restauração do H2 e o risco do `ddl-auto=update` (sem migrations
versionadas) estão documentados em
[`docs/BANCO-DE-DADOS.md`](docs/BANCO-DE-DADOS.md). Resumo: pare o app,
copie `data/imperial-palace.mv.db` para `backups/` com a data no nome, e
faça isso antes de qualquer atualização que mexa em tabelas.

## Ativar o pagamento real (Mercado Pago)

O código já tem a interface `PaymentProvider`, o `DemoPaymentProvider`
(ativo) e o `MercadoPagoPaymentProvider` (stub documentado, em
`src/main/java/com/imperialpalace/payment/`).

1. Crie uma **conta Negócio** no Mercado Pago e cadastre uma **chave PIX**.
2. Em "Suas integrações", copie o **Access Token de produção**.
3. Rode com as variáveis de ambiente (nunca cole o token no código):
   ```bash
   PAYMENT_PROVIDER=mercadopago MP_ACCESS_TOKEN=<seu token> ./mvnw spring-boot:run
   ```
4. Configure o webhook do Mercado Pago para
   `POST https://seu-dominio/api/webhooks/mercadopago` — é ele que confirma
   o pagamento e libera a chave digital de verdade.
5. Para produção, complete a integração com o **SDK oficial do Mercado Pago
   para Java** (Checkout API: cartão tokenizado via MercadoPago.js; PIX com
   `date_of_expiration` de 30 minutos, conforme a regra do quadro) — o stub
   indica exatamente onde. Antes de cobrar de verdade, teste tudo no
   ambiente de sandbox do Mercado Pago com usuários e cartões de teste.
