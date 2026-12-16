# Imperial Palace — como rodar

Site do hotel Imperial Palace (versão com servidor de verdade: Java 21 +
Spring Boot + React). Igual ao site ao vivo: mapa com o quarto exato,
trava de 15 min, PIX de 30 min, chave digital às 11h, check-in/out
digital, extrato ao vivo, planos, Clube Imperial e painel da equipe.

## Rodar

Pré-requisitos: **Java 21** (e Node.js **20.19+ ou 22.12+** só se for mudar o frontend — o Vite 8 não roda em Node 18).

```bash
# 1. Descompacte o ZIP e entre na pasta (use uma PASTA NOVA — se você
# já tem a pasta da v2, NÃO reuse: o banco antigo dela (pasta data/)
# mantém os quartos antigos em inglês; a v3 só semeia os quartos novos
# em português quando o banco ainda não existe)
unzip imperial-palace-original-v3.zip
cd imperial-palace

# 2. Rode o site (na primeira vez o Maven baixa as dependências — precisa de internet)
./mvnw spring-boot:run
# No Windows (PowerShell, dentro da pasta imperial-palace):
.\mvnw.cmd spring-boot:run
# Se o ./mvnw não baixar o Maven, use o Maven instalado: mvn spring-boot:run
```

Abra **http://localhost:8080**

Na primeira execução o app cria o banco em `./data/imperial-palace.mv.db`
e semeia 24 quartos, as 32 contas da equipe e o painel administrativo
padrão. Para recomeçar do zero, pare o app e apague a pasta `data/`.

## Se der erro de JAVA_HOME (Windows)

O Java pode estar instalado sem a variável `JAVA_HOME`. No PowerShell,
dentro da pasta `imperial-palace`, cole:

```powershell
$j = (Get-ChildItem 'C:\Program Files\Eclipse Adoptium' -Directory | Where-Object Name -like 'jdk-21*' | Select-Object -First 1).FullName
$env:JAVA_HOME = $j
setx JAVA_HOME $j
.\mvnw.cmd spring-boot:run
```

Se o Java 21 ainda não estiver instalado, baixe o Temurin 21 (grátis, sem
conta) em https://adoptium.net/temurin/releases/?version=21 — Windows,
x64, `.msi` — e na instalação marque a opção **"Set JAVA_HOME variable"**.

## Se a porta 8080 já estiver em uso

Rode em outra porta (ex.: 8081):

```powershell
$env:SERVER_PORT=8081
.\mvnw.cmd spring-boot:run
```

E abra **http://127.0.0.1:8081** — digite o endereço completo com
`http://` na barra do navegador e aperte Enter sem clicar nas sugestões.
Se o navegador insistir em abrir com `https` (erro
`ERR_SSL_PROTOCOL_ERROR`), desligue o "HTTPS automático": no Edge, em
`edge://settings/privacy`, desligue "Trocar automaticamente para conexões
mais seguras com HTTPS automático"; no Chrome, em
`chrome://settings/security`, desmarque "Sempre usar conexões seguras".

## Entrar

- **Hóspede:** crie a sua conta em "Criar conta" (nome, e-mail e senha).
- **Equipe:** entre com o e-mail do cargo + senha **`imperial123`**
  (senha única de demonstração, igual para toda a equipe — ver
  `docs/ACESSOS.md` com os 32 cargos). Dá para digitar só o slug
  (ex.: `gerente.geral`) que o site completa o e-mail sozinho.

## Fluxo rápido para testar

1. Escolha o quarto **402** no mapa (vista para a piscina), 2 noites.
2. Pague com PIX (toque em "Simular PIX pago") ou com o cartão
   `4111 1111 1111 1111`.
3. Faça o check-in online com o CPF `529.982.247-25` — ganha **+1.716
   pontos** do Clube Imperial na hora (Bronze → Prata).
4. Peça uma água no frigobar e veja o extrato atualizar ao vivo.

## Mexer no frontend

Jeito 1 — desenvolvimento com recarregamento automático (dois terminais;
o Vite encaminha `/api` para o backend na porta 8081):

```bash
# Terminal 1 — backend
SERVER_PORT=8081 ./mvnw spring-boot:run
# Terminal 2 — frontend (abra http://localhost:5173)
cd frontend && npm install && npm run dev
```

Jeito 2 — compilar e servir tudo pelo Spring Boot (porta 8080):

```bash
cd frontend
npm install
npm run build   # gera src/main/resources/static/
cd ..
./mvnw spring-boot:run
```

As fotos, vídeos e fontes ficam versionados em `frontend/public/`
(`media/` e `fonts/`) e o build copia para `static/` — se baixar o
projeto sem a mídia, o site abre sem fotos/vídeos. Confira a pasta
`frontend/public/media/` se algo não carregar.

## Testes

```bash
./mvnw test   # 211 testes (dez 2026), banco em memória, não toca no data/
```

## Avisos

- **Demonstração, não produção:** o pagamento é simulado (nenhum valor
  é cobrado) e o login da equipe é por cargo, com senha única
  compartilhada. Não use assim em produção.
- **Pagamento real via Asaas (PIX + cartão):** rode com
  `PAYMENT_PROVIDER=asaas ASAAS_API_KEY=<chave> ASAAS_SANDBOX=true`
  (e `ASAAS_WEBHOOK_TOKEN=<token>` para o webhook). Teste SEMPRE no
  sandbox primeiro (`ASAAS_SANDBOX=true`, chave `$aact_hmlg_...`); só
  passe para produção (`ASAAS_SANDBOX=false`, chave `$aact_prod_...`)
  depois que os documentos da conta forem aprovados. Sem `ASAAS_API_KEY`,
  o site volta sozinho para a demonstração. Nunca cole nenhuma chave no
  código nem neste arquivo.
- Nunca coloque o token do Mercado Pago no código — use a variável de
  ambiente `MP_ACCESS_TOKEN` (ver o `README.md`, "Ativar o pagamento
  real").
- **Backup do banco:** pare o app e copie `data/imperial-palace.mv.db`
  para `backups/` com a data no nome — procedimento completo e o risco
  do `ddl-auto=update` em [`docs/BANCO-DE-DADOS.md`](docs/BANCO-DE-DADOS.md).
  Apagar a pasta `data/` é recomeçar do zero (seed novo).
- Detalhes, avisos e próximos passos: `README.md` e `docs/`.
