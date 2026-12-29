# Divergências entre o documento do agente e o código

> Registro aberto em 2026-12-29, levantado lendo os dois repositórios por inteiro.
>
> O documento em `.github/agents/hartura.agent.md` declara que, quando ele e o
> código divergem, **o código vence e o documento deve ser corrigido com registro
> do motivo**. Este arquivo é esse registro. Nenhuma linha do documento foi
> alterada: a correção de cada item é uma decisão sua, não uma consequência
> automática da leitura.

## Como ler esta lista

Cada item tem o que o documento afirma, o que o código faz e a pergunta que só
você pode responder. Nada aqui foi "corrigido" em silêncio.

---

## 1. Versões de stack

| | Documento (§4.1) | Código |
|---|---|---|
| Java | 21 (LTS) | **17** (`pom.xml`, `<java.version>17</java.version>`) |
| Spring Boot | 3.3.x | **4.2.0** |
| Frontend | Angular 17+ | **Angular 22.3** |
| Dockerfile | — | build em `eclipse-temurin-21`, runtime `21-jre` |

**Por que importa.** O Dockerfile compila com JDK 21 e o `pom.xml` declara 17. Funciona (o `--release 17` do compilador cuida disso), mas são duas versões para manter, e o Spring Boot 4 exige JDK 17+ — não 21.

**Decisão pendente:** padronizar em 17 (menor mudança) ou subir o `pom.xml` para 21 e usar o que o Dockerfile já tem.

---

## 2. `auto-index-creation`

| Documento (§4.3, §4.7) | Código |
|---|---|
| `false` — "índice não se cria em runtime" | `application.yml`: **`true`** |

O documento trata isso como convenção **inviolável** (item 11 da §4.7) e explica o custo: varredura de todas as entidades a cada boot, criação de índice pela rede.

**Contradição interna:** com `true`, os scripts `scripts/create-pantry-index.js` e `scripts/create-list-completion-ttl-index.js` viram redundantes; com `false`, eles são obrigatórios. Hoje existem os dois caminhos.

**Decisão pendente:** escolher um. Se for `false`, rodar os scripts no deploy; se for `true`, apagar os scripts e assumir o custo. As anotações `@CompoundIndex` nas entidades funcionam nos dois casos, mas em `false` elas só valem se alguém criar por script.

---

## 3. Formato de erro

| Documento (§4.1, §4.7) | Código |
|---|---|
| ProblemDetail (RFC 7807), campo `erro` e `timestamp` | `GlobalExceptionHandler` devolve `{status, erro, timestamp}` |

O corpo atual **não** é RFC 7807: falta `type`, `title`, `detail`, `instance` e o content-type `application/problem+json`. Tem `erro` e `timestamp`, como o documento também cita.

**Consequência prática:** o frontend (`mensagemDeErro` em `pantry.service.ts`) lê `erro` e `message` do corpo — está alinhado com o que existe hoje, não com RFC 7807.

**Decisão pendente:** ou o documento assume o formato próprio, ou o handler passa a devolver `ProblemDetail` e o front precisa de ajuste. Hoje o documento descreve um estado que não existe.

---

## 4. Coleções e nomes de campo

| Documento | Código |
|---|---|
| `pantry_items` | **`pantry`** (`@Document("pantry")`) |
| `suggestion_events` | **`suggestion_events`** ✓ |
| `subscriptions` | **não existe** (billing não implementado) |
| `users.userId` / `lists.userId` | **`ownerId`** e `householdId` |
| `lists.nome`, `itens[]`, `criadaEm` | `name`, `items[]`, `createdAt` |
| `purchases.finalizadaEm` | `completedAt` |
| índice `household_normalized` | `household_normalized_name` |
| `PantryStatus`: `OK, LOW, OUT` | `OK, LOW, CRITICAL, SUFFICIENT` |

O documento marca vários desses com `CONFIRMAR` na §16 — então parte disso já está previsto. Mas **`householdId` não aparece na modelagem do documento**, e é hoje o eixo central de isolamento de todos os dados. Isso não é `CONFIRMAR`: é uma decisão de arquitetura que aconteceu depois do documento e não foi registrada.

**Decisão pendente:** atualizar a §4.3 com o modelo real, incluindo `householdId` e `Household`.

---

## 5. Endpoints

**Faltam no documento** (existem no código):

- `GET /api/pantry/review`
- `GET /api/pantry/summary` existe, mas o documento não menciona os filtros de recorte
- `POST /api/pantry/{id}/confirm`
- `GET /api/suggestions`, `/{id}/accept`, `/{id}/dismiss`
- Todo o `/api/household/**` (7 rotas)
- `GET /api/lists/historico`

**Está no documento e não existe** (implementado como mudança de status, não como cópia):

- `POST /api/lists/{id}/duplicate`

**Mudou de contrato:**

- `POST /api/lists/{id}/complete` aceita corpo opcional `{enviarParaEstoque}`; o documento descreve o comportamento antigo (sempre envia, e cria lista de continuação automática). Hoje o backend **não** cria a lista de continuação — quem cria é o frontend.

**Decisão pendente:** o `duplicate` vai voltar? Se sim, o documento está certo e falta código; se não, o documento precisa perder a linha.

---

## 6. Estado do cronograma

O documento (§12) marca semanas 1–6 como concluídas e a 7 como "próxima".

O que existe hoje, lendo o código:

| Item do documento | Estado real |
|---|---|
| Semana 7 — motor de sugestões | **implementado** (motor, serviço, telemetria, recusa por 7 dias) |
| Semana 8 — receitas | não implementado (tela "em breve") |
| Semana 9 — onboarding | não implementado |
| Casa compartilhada | **implementado**, fora do cronograma original |
| Previsão de consumo (Fase 1/2) | **implementado em parte** — `ConsumptionEstimator` existe, mas `calibrar()` ainda não foi escrito (há um comentário `FASE 2 ENTRA AQUI` em `PantryService.confirmar`) |

Ou seja: a semana 7 está feita, e duas frentes que não estavam no cronograma (casa compartilhada e previsão de consumo) entraram no meio. O documento ainda descreve o plano anterior a isso.

**Decisão pendente:** atualizar a §12 e a §13 com o que realmente foi entregue, e decidir se casa compartilhada e previsão de consumo entram no cronograma oficial ou ficam como trabalho paralelo.

---

## 7. Nota sobre `PantryStatus.LOW`

O documento descreve a régua como `OK` acima de 1,5× mínimo, `LOW` entre mínimo e 1,5×, crítico abaixo. O código mudou para `OK` / `SUFFICIENT` / `CRITICAL`, e `LOW` **deixou de ser produzido** (permanece no enum só por causa de documentos antigos).

O comentário no código registra o motivo: `LOW` afirmava algo sobre **tempo** ("acabando"), e o lugar disso é a previsão de consumo, não a régua de quantidade.

**Isso foi uma decisão sua e está bem documentada no código.** O que falta é o documento do agente refletir — a §4.6 ainda descreve a régua antiga, e essa é a especificação que um agente novo leria primeiro.

---

## 8. Nome Hartura × Wellstock

Continua em aberto, como o próprio documento registra na §16. Aparece no código em um lugar só:

```java
// User.java
@TypeAlias("com.wellstock.auth.User") // Preserva o identificador _class dos documentos existentes.
```

Trocar isso exige migrar o `_class` de todos os usuários no Atlas. É a última amarra real ao nome antigo no backend.

---

## O que este arquivo não é

Não é uma lista de bugs. Isso está nos PRs, com teste que reproduz cada um:

- motor de sugestões usando status gravado — *fix/suggestion-estimated-status*
- `repor` com campo nulo — *fix/repurchase-null-quantities*
- convite por token sem a regra do convite por e-mail — *fix/household-invite-rules*
- README ilegível — *docs/readme-utf8*

Este arquivo é só o descompasso entre o que o documento diz e o que o repositório faz. Cada item espera uma decisão de produto ou de arquitetura — nenhuma delas cabe a quem leu o código.

---

*Levantado em 2026-12-29 a partir de `hartura-backend` (d02d4df) e `hartura-frontend` (b53958c).*
