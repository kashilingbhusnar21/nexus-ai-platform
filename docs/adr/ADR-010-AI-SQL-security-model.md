# ADR-010 AI SQL security model

## Status

PROPOSED

## Context

AI SQL takes unstructured natural language from the user, asks an LLM to generate a SQL query, executes it against a real database, and interprets the result back to the user in natural language. Without strict controls, this capability exposes the full attack surface of the backing database: arbitrary writes, schema exfiltration, data enumeration, stored-procedure abuse, time-based blind SQLi, and resource-exhaustion through heavy joins or recursive CTEs. The AI SQL module must be demonstrably safer than "LLM as SQL client": every generated query must be validated, restricted, sandboxed, and bounded before it ever reaches the database.

## Decision

AI SQL is executed under the following non-negotiable security model. (1) Dedicated read-only database credentials with SELECT-only grants on an allowlist of tables; no write grants, no DDL, no stored procedure execution, no system catalog access beyond the allowlisted schemas. (2) Allowlisted tables and columns declared in configuration (`ai.sql.tables`, `ai.sql.tables[n].columns`) and a metadata-only schema summary exposed to the LLM prompt so it never guesses column names. (3) SQL parser validation rejects outright any statement containing INSERT, UPDATE, DELETE, DROP, ALTER, TRUNCATE, CREATE, MERGE, and additionally enforces: no `UNION` unless explicitly enabled, no `INTO`, no `EXEC`/`CALL`, no non-SELECT keywords in the leading token position. (4) Statement-level `QUERY_TIMEOUT`, `MAX_ROWS`, and `FETCH_SIZE` applied on every execution, so even a valid-but-pathological query cannot starve the connection pool or return a multi-GB result. (5) Result sets are capped at `ai.sql.max-rows` (default 100) and total response bytes at `ai.sql.max-bytes` before LLM interpretation, so the LLM prompt cannot be inflated with a huge join result. (6) Every execution is logged with correlation ID, user, generated SQL (sanitised of parameters), row count, byte count, duration, and outcome — SQL parameter bindings are never logged. (7) AI SQL endpoints require the `AI_OPERATOR` or `ADMIN` role; `USER` role is denied by default. (8) The LLM is instructed to respond "I cannot answer this question with the available data" rather than guessing or inferring schema beyond the provided metadata summary, and a post-generation schema check rejects queries that reference any table or column outside the allowlist even if the parser missed them.

## Alternatives

TBD in later phases

## Trade-offs

TBD in later phases

## Consequences

- SQL execution is bounded in blast-radius: read-only, allowlisted schema, hard limits on rows/bytes/time.
- Failures have stable error codes: `AI_SQL_REJECTED_KEYWORD`, `AI_SQL_REJECTED_TABLE`, `AI_SQL_REJECTED_COLUMN`, `AI_SQL_ROW_LIMIT`, `AI_SQL_TIMEOUT`, `AI_SQL_RESULT_TOO_LARGE`, so clients and dashboards can distinguish "bad question" from "bad parser" from "database slow".
- The AI SQL module is safe to demo and safe to ship behind role-based access; it is never exposed to unauthenticated or low-privilege clients.
- Test suite includes negative cases that attempt writes, DDL, cross-tenant leaks, heavy joins, and recursive CTEs, asserting every one is rejected before execution.
