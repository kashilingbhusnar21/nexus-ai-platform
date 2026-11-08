# AI SQL — Feature Documentation

## Overview & Requirements

AI SQL lets a user ask a question in natural language; the platform asks the LLM to generate a SQL
query, validates it, executes it read-only against an isolated in-memory demo database, and returns
both the rows and a natural-language summary. It is a deliberately **sandboxed** demonstration: the
generated SQL never reaches a real system and every query is validated and bounded before execution.

Requirements satisfied (project specification):

- §27 AI SQL — Natural Language → LLM → SQL generation → SQL validation → read-only execution →
  result → natural-language answer, with rejection of write/DDL keywords, table allowlisting, a
  query timeout, row limits, and validation.

Related decision record: `docs/adr/ADR-010-AI-SQL-security-model.md`.

## Implementation Details

| Class | Responsibility |
|-------|----------------|
| `src/main/java/com/nexusai/platform/controller/AiSqlController.java` | Thin REST layer mapping `POST /api/v1/ai/sql`. |
| `src/main/java/com/nexusai/platform/sql/AiSqlService.java` | Service interface (`Mono<AiSqlResponse> process(AiSqlRequest)`). |
| `src/main/java/com/nexusai/platform/sql/DefaultAiSqlService.java` | Orchestrates generation → validation → execution → summarization. |
| `src/main/java/com/nexusai/platform/sql/AiSqlValidator.java` | Static safety validation and SQL normalization. |
| `src/main/java/com/nexusai/platform/sql/AiSqlExecutor.java` | Read-only JDBC execution with a hard timeout and row cap. |
| `src/main/java/com/nexusai/platform/sql/DemoSqlDatabase.java` | Owns the isolated in-memory H2 demo database (seed script `sql/ai-sql-demo.sql`). |
| `src/main/java/com/nexusai/platform/dto/AiSqlRequest.java` | Validated request record. |
| `src/main/java/com/nexusai/platform/dto/AiSqlResponse.java` | Response record with nested `ColumnMeta`. |
| `src/main/resources/prompts/sql-generation.st` | The SQL generation prompt template (`{tables}`, `{question}`). |

### Pipeline

```mermaid
flowchart LR
    NL[Natural language question] --> GEN[LLM SQL generation<br/>sql-generation.st]
    GEN --> NORM[strip code fences]
    NORM --> VAL[AiSqlValidator.validate]
    VAL -->|invalid| REJECT[400 VALIDATION_ERROR]
    VAL -->|valid| EXEC{AiSqlRequest.execute?}
    EXEC -->|false| SKIP[skip execution]
    EXEC -->|true| RUN[AiSqlExecutor<br/>read-only H2, 5s, maxRows]
    RUN --> SUM[summarize result]
    SKIP --> RESP[AiSqlResponse]
    SUM --> RESP
```

Key behaviours in `DefaultAiSqlService.process`:

1. `resolveTables(...)` uses the request's `tablesAllowList` if provided, otherwise the default set
   `CUSTOMERS, ORDERS, PRODUCTS, INVOICES, EMPLOYEES, DEPARTMENTS, SURVEYS, ACTIVITIES`.
2. `maxRows` defaults to **100** when the request omits it.
3. The `sql-generation` prompt is resolved with `{tables}` and `{question}`, then a suffix is
   appended with the dialect (default `STANDARD`) and max rows.
4. `ChatClient` generates the SQL; `stripFences(...)` removes markdown fences. On any generation
   failure a deterministic **fallback** is used: `SELECT * FROM <table> LIMIT <maxRows>`.
5. `AiSqlValidator.validate(sql, allowList, maxRows)` runs; if invalid the request fails with
   `SwValidationException` (`400 VALIDATION_ERROR`) naming the warnings.
6. If `execute == true` the normalized SQL runs through `AiSqlExecutor`; otherwise execution is
   skipped and the answer explains that.
7. The final `naturalLanguageAnswer` is assembled from the question, SQL and a preview of the first
   5 rows — it is **not** a second LLM call.

### Validation rules (`AiSqlValidator`)

| Rule | Behaviour |
|------|-----------|
| Empty / null SQL | Rejected ("SQL is empty"). |
| Max length | Rejected above 10 000 characters. |
| Multiple statements / trailing `;` | Rejected (semicolons outside parentheses counted). |
| Read-only kind required | Must contain `SELECT`, `WITH`, `EXPLAIN`, `DESCRIBE`, `DESC` or `SHOW`. |
| Banned operations | `INSERT, UPDATE, DELETE, DROP, ALTER, CREATE, MERGE, TRUNCATE, GRANT, REVOKE, RENAME, REPLACE, UPSERT, EXEC, EXECUTE, COPY, LOAD, ATTACH, DETACH, OUTFILE, DUMPFILE`. |
| Comments | `--`, `/*`, `*/` rejected. |
| Sleep/delay | `pg_sleep`, `sleep(`, `benchmark(`, `waitfor delay` rejected. |
| Table allowlist | Tables referenced after `FROM`/`JOIN` must be in the allowlist. |
| Missing `LIMIT` | `LIMIT <maxRows>` appended to the normalized SQL. |
| `LIMIT` > `maxRows` | Capped to `maxRows` and flagged. |

### Execution controls (`AiSqlExecutor` / `DemoSqlDatabase`)

- Isolated H2 in-memory database (`jdbc:h2:mem:aisqldemo;DB_CLOSE_DELAY=-1;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE`), seeded once from `sql/ai-sql-demo.sql`.
- Connection is set `readOnly(true)` with `autoCommit(false)`.
- `Statement.setQueryTimeout(5)` (hard 5-second limit) and `Statement.setMaxRows(maxRows)`.
- `SQLException` is wrapped as `SwExternalServiceException`.
- Values are normalized (dates/timestamps to ISO strings, `BigDecimal` rendered as plain strings).

Demo schema tables: `CUSTOMERS`, `PRODUCTS`, `ORDERS`, `INVOICES`, `DEPARTMENTS`, `EMPLOYEES`,
`SURVEYS`, `ACTIVITIES`.

## API Specification

All `/api/v1/**` paths are `authenticated()` in
`src/main/java/com/nexusai/platform/security/SecurityConfig.java`.

| Method | Path | Auth | Description |
|--------|------|------|-------------|
| POST | `/api/v1/ai/sql` | Authenticated | Generate, validate and (optionally) execute read-only SQL from a natural-language question. |

Request (`AiSqlRequest`):

```json
{
  "question": "Show me the top 10 customers by revenue.",
  "dialect": "STANDARD",
  "tablesAllowList": ["CUSTOMERS", "ORDERS"],
  "maxRows": 100,
  "execute": true,
  "model": "gemini-2.5-flash"
}
```

Field rules: `question` required, max 5 000; `dialect` max 100; `tablesAllowList` optional (defaults
to the built-in allowlist); `maxRows` 1–1 000 (defaults to 100); `execute` optional (execution is
skipped unless `true`); `model` max 80.

Response (`AiSqlResponse`):

```json
{
  "question": "Show me the top 10 customers by revenue.",
  "generatedSql": "SELECT c.name, SUM(o.total_amount) AS revenue FROM customers c JOIN orders o ON o.customer_id = c.id GROUP BY c.name ORDER BY revenue DESC LIMIT 10",
  "validated": true,
  "validationWarnings": [],
  "executed": true,
  "rowsReturned": 10,
  "executionLatencyMs": 6,
  "columns": [
    { "name": "NAME", "type": "CHARACTER VARYING", "nullable": 1 },
    { "name": "REVENUE", "type": "NUMERIC", "nullable": 1 }
  ],
  "rows": [
    { "NAME": "Acme Corp", "REVENUE": "9495.00" }
  ],
  "naturalLanguageAnswer": "For the question: Show me the top 10 customers by revenue.\nExecuted SQL: ...\nRows returned: 10.\nPreview (first 5 rows):\n  Row 1: [Acme Corp, 9495.00]\n...",
  "totalLatencyMs": 842,
  "model": "gemini-2.5-flash"
}
```

When generation succeeds but validation fails, the endpoint returns `400` with
`code = VALIDATION_ERROR` and the validator warnings in the message. When `execute` is `false`,
`executed = false`, `rowsReturned = 0` and the answer states execution was skipped.

## Configuration

| Property | Env var | Default | Description |
|----------|---------|---------|-------------|
| `ai.chat.model` | `AI_CHAT_MODEL` | *(empty)* | Model reported when the request omits `model`. |
| `spring.ai.google.genai.api-key` | `SPRING_AI_GOOGLE_GENAI_API_KEY` | *(empty)* | Provider API key for SQL generation. |
| `spring.ai.google.genai.chat.options.model` | `SPRING_AI_GOOGLE_GENAI_CHAT_MODEL` | `gemini-2.5-flash` | Underlying generation model. |

There is **no** `ai.sql.*` configuration namespace in the codebase: the table allowlist and max rows
are supplied per request (with code-level defaults), and the H2 demo database URL/credentials are
compile-time constants in `DemoSqlDatabase`. Rate limiting: `/api/v1/ai/sql` is mapped to the `SQL`
bucket by `RateLimitWebFilter`, which has no dedicated property and falls back to
`rate-limit.defaults-requests-per-minute`.

## Dependencies

From `build.gradle`:

| Dependency | Why |
|------------|-----|
| `org.springframework.boot:spring-boot-starter-jdbc` | `DriverManagerDataSource` / `ScriptUtils` for the isolated demo database. |
| `com.h2database:h2` (runtimeOnly) | In-memory H2 engine running in PostgreSQL compatibility mode. |
| `org.springframework.ai:spring-ai-starter-model-google-genai` | `ChatClient` used for SQL generation. |
| `org.springframework.boot:spring-boot-starter-webflux` | Reactive `Mono`-returning controller. |
| `org.springframework.boot:spring-boot-starter-validation` | Bean Validation on `AiSqlRequest`. |

## Usage

Generate and execute (JWT assumed for `/api/v1/**`):

```bash
curl -s -X POST http://localhost:8080/api/v1/ai/sql \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer $TOKEN" \
  -d '{"question":"Show me the top 10 customers by revenue.","execute":true,"maxRows":10}'
```

Generate only (no DB access):

```bash
curl -s -X POST http://localhost:8080/api/v1/ai/sql \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer $TOKEN" \
  -d '{"question":"How many employees are in each department?","execute":false}'
```

Restrict the allowlist:

```bash
curl -s -X POST http://localhost:8080/api/v1/ai/sql \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer $TOKEN" \
  -d '{"question":"List premium customers.","tablesAllowList":["CUSTOMERS"],"execute":true}'
```

A question that generates a write/DDL statement (e.g. `DELETE FROM customers`) is rejected by the
validator with `400 VALIDATION_ERROR`.

## Testing

| Test class | Coverage |
|------------|----------|
| `src/test/java/com/nexusai/platform/sql/AiSqlValidatorTest.java` | Valid `SELECT` gets a `LIMIT` appended; `DELETE`/`DROP`/`UPDATE` rejected by keyword; semicolon rejected; line and block comments rejected; `pg_sleep`/`sleep(` rejected; off-allowlist table rejected by name; missing `LIMIT` appended; oversized `LIMIT` capped; blank and null SQL invalid. |

## Related

- Learning doc: `[docs/learning/14-production.md](../../learning/14-production.md)`
- Rate limiting of `/api/v1/ai/sql`: `[docs/features/rate-limiting/README.md](../rate-limiting/README.md)`
- Resilience of AI calls: `[docs/features/resilience/README.md](../resilience/README.md)`
- Decision record: `docs/adr/ADR-010-AI-SQL-security-model.md`
