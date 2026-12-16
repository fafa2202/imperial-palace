# Banco de dados — backup, restauração e migrations

O banco é **H2 em arquivo**: `./data/imperial-palace.mv.db` (criado na
pasta de onde o app roda, ver `src/main/resources/application.properties`).
Contas, reservas, extrato, preferências, cartões salvos, notificações e
edições do painel moram nesse arquivo. Os testes usam outro banco, só em
memória (`src/test/resources/application.properties`) e nunca tocam nele.

> O arquivo `data/*.mv.db` **não vai para o Git** (está no `.gitignore`).
> Quem clona o repositório começa com o banco vazio, semeado na primeira
> execução (24 quartos, 32 contas da equipe, painel padrão).

## Backup (procedimento seguro)

O jeito seguro com H2 em arquivo é copiar com o app **parado** — copiar
com o app rodando pode pegar o arquivo no meio de uma escrita e gerar um
backup corrompido.

```bash
# 1. Pare o app (Ctrl+C no terminal do ./mvnw spring-boot:run)
# 2. Copie o arquivo com a data no nome, para fora da pasta data/
mkdir -p backups
cp data/imperial-palace.mv.db "backups/imperial-palace-$(date +%F-%H%M).mv.db"
# 3. Confira o tamanho (não pode ser 0) e guarde uma cópia fora da máquina
ls -lh backups/
```

- Faça backup **antes** de qualquer atualização do código que mexa em
  entidades/tabelas, e numa rotina (ex.: diária) se o site estiver em uso.
- `backups/` também está no `.gitignore`: backup contém dados de hóspedes,
  nunca suba para o repositório.
- O arquivo `data/imperial-palace.trace.db` é só log de diagnóstico do H2;
  não precisa de backup e pode ser apagado com o app parado.

## Restaurar

```bash
# 1. Pare o app
# 2. Guarde o banco atual (não apague direto) e volte o backup no lugar
mv data/imperial-palace.mv.db data/imperial-palace.mv.db.antes-da-restauracao
cp backups/imperial-palace-AAAA-MM-DD-HHMM.mv.db data/imperial-palace.mv.db
# 3. Suba o app e confira login, reservas e painel antes de apagar o .antes-*
./mvnw spring-boot:run
```

Backup que nunca foi restaurado é só uma esperança: teste a restauração
numa cópia do projeto de tempos em tempos.

## Risco: `spring.jpa.hibernate.ddl-auto=update`

Hoje quem cria/altera as tabelas é o Hibernate, com
`spring.jpa.hibernate.ddl-auto=update` no `application.properties`.
Isso é prático para desenvolvimento, mas tem riscos reais:

- **Não há migrations versionadas** (sem Flyway/Liquibase): não existe
  histórico do que mudou no schema, nem como voltar atrás.
- `update` **adiciona** tabelas/colunas, mas não renomeia nem remove:
  renomear um campo na entidade cria uma coluna nova vazia e a antiga
  fica órfã com os dados — o site "perde" os dados sem dar erro.
- Mudança incompatível (tipo de coluna, constraint nova) pode falhar na
  subida ou passar silenciosamente, dependendo do caso.
- Dois ambientes (sua máquina, servidor) podem divergir de schema sem
  ninguém perceber, porque nada registra a versão do banco.

**Antes de produção de verdade** (código é de outro agente — aqui fica só
o registro do risco): adotar Flyway ou Liquibase com migrations
versionadas, trocar `ddl-auto` para `validate` em produção, e migrar do
H2 em arquivo para um banco servidor (PostgreSQL/MySQL). Até lá, a regra
prática é: **backup antes de atualizar o código** (procedimento acima) e
nunca apagar a pasta `data/` de um ambiente que tenha dados que importam
— apagar `data/` é recomeçar do zero, com seed novo.
