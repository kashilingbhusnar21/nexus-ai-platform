# Nexus AI Platform

**Specification Version:** 1.0  
**Status:** Active Development  
**Primary Goal:** Build a comprehensive, production-grade Spring AI reference application.

---

# 1. Project Overview

Build a comprehensive **Nexus AI Platform** demonstrating the major capabilities of Spring AI through a single, well-architected application.

The application must not be a collection of disconnected proof-of-concepts.

It should be designed as a **production-quality reference architecture** that demonstrates how an enterprise Java/Spring developer can build AI-enabled applications using Spring AI.

The project should also serve as a learning platform for:

- Spring AI
- LLM integration
- Prompt engineering
- RAG
- Vector databases
- Embeddings
- Tool calling
- MCP
- AI agents/workflows
- Multimodal AI
- AI observability
- AI security
- AI application architecture

The project should be suitable as a **portfolio-level System Architect project**.

---

# 2. Mandatory Technology Stack

Use the following technology stack.

## Backend

- Java 25
- Spring Boot `4.1.0-SNAPSHOT`
- Spring AI
- Maven
- Spring Web
- Spring Validation
- Spring Security
- Spring Actuator
- Micrometer
- OpenAPI / Swagger

## AI

Spring AI must be the primary AI abstraction layer.

Support architecture for:

- OpenAI
- Azure OpenAI
- Google Gemini
- Anthropic
- Ollama
- OpenAI-compatible models

The initial implementation may use one provider.

Provider-specific code must not leak throughout the application.

---

# 3. Critical Compatibility Requirement

Before implementing functionality:

1. Verify that Spring Boot `4.1.0-SNAPSHOT` is compatible with the selected Spring AI version.
2. Verify Java 25 compatibility.
3. Verify every Spring AI API used by the implementation.
4. Do not invent Spring AI classes, annotations, methods, configuration properties, or interfaces.
5. If an API has changed between Spring AI versions, use the API available in the actual configured dependency version.
6. Do not downgrade Spring Boot or Java without explicitly documenting the reason.

If compatibility problems are discovered, stop and document them before making architectural changes.

---

# 4. Architecture Principles

Follow these principles throughout the project.

## 4.1 Modular architecture

Organize the code by capability/domain.

Recommended structure:

```text
src/main/java/com/example/springai/

├── NexusAiApplication.java
│
├── config/
├── security/
├── common/
├── exception/
├── controller/
├── dto/
├── model/
│
├── chat/
├── memory/
├── prompt/
├── rag/
├── embedding/
├── vectorstore/
├── tools/
├── mcp/
├── multimodal/
├── structured/
├── sql/
├── observability/
└── admin/
```

Do not create a single giant `AiService`.

---

# 5. Architectural Layers

Use clear separation between:

```text
Controller
    ↓
Application Service
    ↓
Domain / AI Service
    ↓
Infrastructure
```

Where appropriate:

```text
REST API
    ↓
Application Layer
    ↓
Domain Layer
    ↓
Spring AI
    ↓
LLM / Vector Store / MCP / Tools
```

Controllers must not contain business logic.

---

# 6. Configuration

Use Spring configuration properties rather than scattering configuration throughout the codebase.

Support:

```text
application.yml
application-local.yml
application-docker.yml
application-test.yml
```

Externalize:

```text
LLM API keys
LLM model
Redis configuration
Embedding model
Vector dimensions
MCP configuration
JWT configuration
RAG configuration
Rate limits
AI timeouts
```

Never hardcode secrets.

Use environment variables.

Example:

```yaml
AI_API_KEY: ${AI_API_KEY}
REDIS_HOST: ${REDIS_HOST:localhost}
REDIS_PORT: ${REDIS_PORT:6379}
```

---

# 7. Core Feature Set

The application must eventually demonstrate all of the following:

- Basic Chat
- Streaming Chat
- Chat Memory
- Conversation Management
- Prompt Templates
- System Prompts
- Few-shot Prompts
- Structured Output
- Entity Extraction
- Classification
- Summarization
- Embeddings
- Vector Store
- Redis Vector Store
- Semantic Search
- Metadata Filtering
- RAG
- Conversational RAG
- Advanced RAG
- RAG Citations
- Tool Calling
- Custom AI Tools
- MCP Server
- MCP Client
- MCP Tools
- MCP Resources
- MCP Prompts
- Multimodal AI
- AI SQL
- AI Observability
- Security
- Rate Limiting
- Resilience
- Testing
- Docker
- OpenAPI

---

# 8. Chat Module

Create:

```text
chat/
```

Implement:

```text
ChatService
ChatController
ChatRequest
ChatResponse
StreamingChatService
```

REST APIs:

```text
POST /api/v1/chat

POST /api/v1/chat/stream

POST /api/v1/chat/conversation

GET /api/v1/chat/conversations/{conversationId}

DELETE /api/v1/chat/conversations/{conversationId}
```

Support:

- system prompt
- user message
- conversation ID
- model selection
- temperature where supported
- max output tokens
- streaming
- chat history

Do not expose Spring AI internal classes directly through REST responses.

---

# 9. Streaming Chat

Use Server-Sent Events where appropriate.

Endpoint:

```text
POST /api/v1/chat/stream
```

Support:

- progressive token/chunk delivery
- errors
- timeout
- client disconnect
- cancellation

The API must not wait for the complete model response before sending data.

---

# 10. Conversation Memory

Create:

```text
memory/
```

Implement:

```text
ConversationMemoryService
```

Support:

- conversation ID
- message history
- retrieval
- message persistence
- conversation deletion
- expiration
- maximum history size

Use Redis where appropriate.

Prevent unlimited conversation history.

Configuration:

```yaml
ai:
  memory:
    max-messages: 20
    ttl: 3600
```

---

# 11. Prompt Management

Create:

```text
prompt/
```

Store prompt templates under:

```text
src/main/resources/prompts/
```

Examples:

```text
chat-system.st
rag-system.st
summarization.st
classification.st
sql-generation.st
```

Demonstrate:

- system prompts
- user prompts
- templates
- variables
- few-shot examples

Prompts should not be hardcoded inside Java classes when they are reusable.

---

# 12. Structured Output

Demonstrate conversion of LLM output into strongly typed Java objects.

Examples:

```text
Person
Company
Address
Invoice
Customer
Complaint
```

Example endpoint:

```text
POST /api/v1/ai/extract
```

Request:

```json
{
  "text": "John Smith is a 35 year old software engineer."
}
```

Response:

```json
{
  "name": "John Smith",
  "age": 35,
  "profession": "Software Engineer"
}
```

Use Spring AI structured output capabilities available in the selected version.

Avoid manually parsing JSON when Spring AI provides a suitable structured-output mechanism.

---

# 13. Summarization

Implement:

```text
POST /api/v1/ai/summarize
```

Support:

```text
SHORT
DETAILED
BULLET
EXECUTIVE
```

Use reusable prompt templates.

---

# 14. Classification

Implement:

```text
POST /api/v1/ai/classify
```

Example:

```json
{
  "text": "I cannot login to my account."
}
```

Return structured output:

```json
{
  "category": "AUTHENTICATION",
  "priority": "HIGH",
  "confidence": 0.92
}
```

---

# 15. Embeddings

Create:

```text
embedding/
```

Implement:

```text
EmbeddingService
EmbeddingController
```

Endpoint:

```text
POST /api/v1/embeddings
```

Request:

```json
{
  "text": "Spring Boot is a Java framework."
}
```

The service must support configurable embedding models.

Do not unnecessarily return massive vectors in the default API response.

---

# 16. Vector Store

Create:

```text
vectorstore/
```

Define an abstraction around vector storage.

Initial implementation:

```text
Redis Vector Store
```

Future implementations should be possible for:

```text
PGVector
Qdrant
Pinecone
Milvus
OpenSearch
Elasticsearch
```

Business logic must not depend directly on Redis APIs.

---

# 17. Redis

Use Redis Stack / a Redis deployment with vector search support.

Redis will be used for:

- vector storage
- similarity search
- chat memory where appropriate
- caching
- optional rate limiting

Provide Docker Compose configuration.

Example:

```text
docker-compose.yml
```

Redis must be configurable through environment variables.

---

# 18. RAG Architecture

Implement the following pipeline:

```text
Document
    ↓
Document Reader
    ↓
Document Parser
    ↓
Text Splitter
    ↓
Metadata
    ↓
Embedding Model
    ↓
Redis Vector Store
```

Query:

```text
Question
    ↓
Query Processing
    ↓
Embedding
    ↓
Vector Search
    ↓
Metadata Filtering
    ↓
Top K Documents
    ↓
Context Construction
    ↓
Prompt
    ↓
LLM
    ↓
Answer + Sources
```

---

# 19. Document Ingestion

Implement:

```text
POST /api/v1/rag/documents
POST /api/v1/rag/documents/upload

GET /api/v1/rag/documents

DELETE /api/v1/rag/documents/{documentId}
```

Support at least:

```text
TXT
PDF
Markdown
HTML
```

Use Spring AI document readers/loaders where appropriate.

---

# 20. Document Chunking

Make chunking configurable.

Example:

```yaml
rag:
  chunking:
    chunk-size: 1000
    overlap: 200
```

Allow different text splitter strategies to be introduced later.

Store metadata:

```text
documentId
fileName
contentType
source
pageNumber
category
tenantId
createdAt
```

---

# 21. RAG Query

Endpoint:

```text
POST /api/v1/rag/query
```

Request:

```json
{
  "question": "What is the company's leave policy?",
  "topK": 5,
  "conversationId": "abc-123"
}
```

Response:

```json
{
  "answer": "...",
  "sources": [
    {
      "documentId": "doc-1",
      "fileName": "employee-handbook.pdf",
      "page": 4,
      "score": 0.91
    }
  ]
}
```

The LLM must be instructed to answer using retrieved context.

If the required information cannot be found, the response should clearly state that sufficient information was not found.

Do not encourage hallucination.

---

# 22. Advanced RAG

Implement extensible support for:

### Query Rewriting

```text
Original Question
        ↓
Query Rewriter
        ↓
Optimized Search Query
```

### Multi-query Retrieval

Generate multiple queries and combine results.

### Metadata Filtering

Example:

```text
category = HR
department = Finance
documentType = POLICY
```

### Reranking

Create an abstraction for reranking.

### Context Compression

Remove irrelevant retrieved content before sending it to the model.

### Conversational RAG

Combine:

```text
Conversation Memory
        +
Query Rewriting
        +
Vector Retrieval
        +
LLM
```

---

# 23. RAG Citations

Every RAG response should expose source metadata.

Source object:

```json
{
  "documentId": "...",
  "fileName": "...",
  "page": 4,
  "chunkId": "...",
  "score": 0.91
}
```

Do not expose internal vector-store implementation details.

---

# 24. Tool Calling

Create:

```text
tools/
```

Implement examples:

```text
CalculatorTool
WeatherTool
DateTimeTool
CustomerTool
ProductSearchTool
```

The LLM should decide when a tool should be invoked.

Example:

```text
User
 ↓
LLM
 ↓
WeatherTool
 ↓
Tool Result
 ↓
LLM
 ↓
Final Response
```

Clearly document the lifecycle.

---

# 25. Tool Security

Every tool must have:

- input validation
- authorization where appropriate
- timeout
- maximum execution time
- safe error handling
- controlled output size

Prevent uncontrolled tool execution.

Prevent tool loops.

Configure maximum tool calls per request.

---

# 26. Database Tool

Implement a safe database tool demonstration.

Supported operations should be allowlisted.

Example:

```text
getCustomerById
searchCustomers
getProductById
```

Do not expose arbitrary SQL execution.

---

# 27. AI SQL

Create a separate demonstration module.

Pipeline:

```text
Natural Language
       ↓
LLM
       ↓
SQL Generation
       ↓
SQL Validation
       ↓
Read-only Execution
       ↓
Result
       ↓
LLM
       ↓
Natural Language Answer
```

Example:

```text
Show me the top 10 customers by revenue.
```

Security requirements:

Reject:

```text
INSERT
UPDATE
DELETE
DROP
ALTER
TRUNCATE
CREATE
MERGE
```

Also enforce:

- read-only DB credentials
- table allowlist
- column allowlist
- query timeout
- result-size limit
- maximum rows
- SQL parser/validation where practical

---

# 28. MCP Server

Implement an MCP Server using the MCP support provided by the selected Spring AI version.

Expose MCP Tools:

```text
getCustomer
searchCustomers
calculate
getWeather
searchProducts
```

Expose MCP Resources where supported:

```text
customer://{id}
product://{id}
documentation://spring-ai
```

Expose MCP Prompts:

```text
customer-summary
product-analysis
technical-analysis
```

Document how an external MCP client can connect.

---

# 29. MCP Client

Implement an MCP Client.

The application should be able to connect to configurable external MCP servers.

Configuration example:

```yaml
mcp:
  servers:
    - name: demo-server
      url: ${MCP_SERVER_URL}
```

The MCP Client should:

1. connect to the MCP server
2. discover tools
3. discover resources/prompts where supported
4. expose tools to the AI layer
5. allow the LLM to invoke MCP tools

Clearly document:

```text
Application
     ↓
MCP Client
     ↓
MCP Server
     ↓
MCP Tool
     ↓
External System
```

---

# 30. Multimodal AI

Implement an example for models supporting multimodal input.

Endpoint:

```text
POST /api/v1/ai/image-analyze
```

Support:

```text
image + text question
```

Example:

```text
"Describe the contents of this image."
```

Keep multimodal model/provider configuration isolated.

---

# 31. Security

Use Spring Security.

Implement JWT-based authentication.

Roles:

```text
USER
ADMIN
AI_OPERATOR
```

Example protected routes:

```text
/api/v1/admin/**
```

must require ADMIN.

AI operations should be authorized according to the user's role.

Never log:

- passwords
- API keys
- JWT tokens
- sensitive information

---

# 32. API Validation

Use Jakarta Bean Validation.

Validate:

- request body
- query parameters
- IDs
- file size
- file type
- topK
- prompt length
- conversation IDs
- pagination parameters

Return consistent API errors.

---

# 33. Error Handling

Implement:

```text
GlobalExceptionHandler
ApiError
ErrorCode
```

Response:

```json
{
  "timestamp": "2026-09-14T12:00:00Z",
  "status": 400,
  "code": "INVALID_REQUEST",
  "message": "Invalid request.",
  "path": "/api/v1/chat"
}
```

Handle:

- validation errors
- LLM failures
- provider errors
- timeouts
- rate limits
- vector store failures
- MCP failures
- tool failures
- authentication failures
- authorization failures

Never expose stack traces in production responses.

---

# 34. Resilience

Implement appropriate resilience mechanisms.

Support:

- timeouts
- retries
- circuit breakers where appropriate
- fallback handling

Do not blindly retry LLM calls.

Retry only transient failures.

Handle:

```text
HTTP 429
HTTP 5xx
timeouts
connection errors
provider errors
```

---

# 35. Rate Limiting

Protect expensive AI APIs:

```text
/chat
/chat/stream
/rag/query
/embeddings
/image-analyze
```

Make limits configurable.

Redis may be used for distributed rate limiting.

---

# 36. Caching

Use Redis for appropriate caching scenarios.

Potential candidates:

```text
embeddings
frequently repeated queries
configuration
lookup data
```

Do not blindly cache conversational responses.

---

# 37. Observability

Use:

```text
Spring Boot Actuator
Micrometer
Micrometer Tracing
```

Track:

```text
AI request count
AI request latency
LLM latency
LLM errors
token usage
embedding latency
vector search latency
RAG latency
tool execution latency
MCP latency
```

Example metric names:

```text
ai.chat.requests
ai.chat.latency
ai.rag.requests
ai.rag.retrieval.latency
ai.embedding.latency
ai.tool.calls
ai.mcp.calls
```

Every request should have a correlation ID.

---

# 38. AI Request Logging

Log structured information:

```text
correlationId
requestId
conversationId
operation
model
latency
tokenUsage
status
```

Do not log full prompts/responses by default if they may contain sensitive data.

Make detailed AI logging configurable.

---

# 39. API Documentation

Use OpenAPI / Swagger.

Group APIs using:

```text
Chat
RAG
Documents
Embeddings
AI
Tools
MCP
Memory
Admin
Health
```

Every endpoint should document:

- summary
- description
- request
- response
- error responses

---

# 40. Testing Strategy

Testing is mandatory.

## Unit Tests

Test:

```text
ChatService
RagService
EmbeddingService
ToolService
McpService
MemoryService
PromptService
```

Use:

```text
JUnit 5
Mockito
```

---

# 41. Controller Tests

Use:

```text
MockMvc
```

Test:

- successful requests
- validation failures
- authentication
- authorization
- error handling

---

# 42. Integration Tests

Use Testcontainers.

Redis integration tests must use a real Redis container.

Do not rely only on mocks.

---

# 43. AI Integration Testing

Do not call real LLM providers during normal CI tests.

Create model abstractions/mocks.

Provide an optional profile:

```text
integration-ai
```

for real provider testing.

---

# 44. Sample Documents

Create:

```text
src/main/resources/sample-documents/
```

Include:

```text
company-policy.md
employee-handbook.md
spring-ai-guide.md
product-catalog.md
```

Provide an ingestion mechanism.

---

# 45. Docker

Create:

```text
Dockerfile
docker-compose.yml
```

Docker Compose should start:

```text
Spring AI Application
Redis Stack
```

Provide:

```bash
docker compose up -d
```

and:

```bash
docker compose down
```

instructions.

---

# 46. Frontend

If implementation capacity allows, create a simple React frontend.

Pages:

```text
Chat
Streaming Chat
RAG
Documents
Vector Search
Tools
MCP
Structured Output
Image Analysis
AI SQL
Observability
```

Backend implementation has priority.

The frontend should consume only documented REST APIs.

---

# 47. Documentation

Create:

```text
docs/
```

Structure:

```text
docs/
├── architecture/
│   ├── architecture-overview.md
│   ├── chat-architecture.md
│   ├── rag-architecture.md
│   ├── mcp-architecture.md
│   ├── tool-calling-architecture.md
│   ├── vector-store-architecture.md
│   ├── security-architecture.md
│   └── observability-architecture.md
│
├── learning/
│   ├── 01-chat.md
│   ├── 02-streaming.md
│   ├── 03-memory.md
│   ├── 04-prompt-engineering.md
│   ├── 05-structured-output.md
│   ├── 06-tool-calling.md
│   ├── 07-rag.md
│   ├── 08-vector-store.md
│   ├── 09-redis.md
│   ├── 10-mcp.md
│   ├── 11-multimodal.md
│   ├── 12-observability.md
│   ├── 13-security.md
│   └── 14-production.md
│
└── adr/
```

---

# 48. C4 Architecture

Because this project is intended to demonstrate System Architect skills, create C4 architecture documentation.

At minimum:

```text
Context Diagram
Container Diagram
Component Diagram
```

Use Mermaid where practical.

Example:

```mermaid
flowchart LR

    User --> API

    API --> Chat
    API --> RAG
    API --> Tools
    API --> MCP

    Chat --> LLM

    RAG --> Embedding
    RAG --> VectorStore

    VectorStore --> Redis

    Tools --> ExternalSystems

    MCP --> MCPServers
```

---

# 49. Architecture Decision Records

Create ADRs for important decisions.

Examples:

```text
ADR-001 Spring AI as AI abstraction layer
ADR-002 Redis as initial vector store
ADR-003 Modular architecture
ADR-004 MCP architecture
ADR-005 RAG architecture
ADR-006 Provider abstraction
ADR-007 Chat memory strategy
ADR-008 AI security strategy
ADR-009 AI observability strategy
ADR-010 AI SQL security model
```

Each ADR should explain:

```text
Context
Decision
Alternatives
Trade-offs
Consequences
```

---

# 50. Production Considerations

The application should be designed with production concerns in mind.

Consider:

- horizontal scaling
- stateless REST APIs
- Redis scalability
- vector index growth
- embedding throughput
- LLM rate limits
- token costs
- provider failures
- retry storms
- observability
- security
- tenant isolation
- data privacy
- prompt injection
- tool injection
- RAG poisoning
- sensitive document handling

---

# 51. AI Security

The implementation should explicitly consider:

## Prompt Injection

Treat retrieved documents and external content as untrusted.

## Tool Injection

Validate and authorize tool calls.

## RAG Poisoning

Do not blindly trust ingested documents.

## Sensitive Data

Avoid exposing confidential information.

## Output Validation

Validate structured outputs before returning them to clients.

---

# 52. Multi-Tenancy Readiness

The application does not need full multi-tenancy initially.

However, architecture should be ready for:

```text
tenantId
```

in:

- conversations
- documents
- vector metadata
- authorization
- retrieval filters

Never allow one tenant's RAG documents to leak into another tenant's results.

---

# 53. Performance Requirements

Design for:

- asynchronous document ingestion
- batch embedding
- efficient vector search
- bounded context size
- bounded conversation history
- streaming responses
- connection pooling
- Redis pooling
- timeouts

Avoid unnecessary LLM calls.

---

# 54. Implementation Phases

Do NOT implement the entire application in one operation.

Follow these phases.

## Phase 1 — Architecture

Create:

```text
pom.xml
project structure
configuration
README
architecture documentation
C4 diagrams
ADR structure
```

Do not implement all features yet.

Verify dependency compatibility.

---

## Phase 2 — Infrastructure

Implement:

```text
configuration
Redis
logging
exception handling
validation
security foundation
Actuator
OpenAPI
```

Run tests.

---

## Phase 3 — Chat

Implement:

```text
Chat
Streaming
Memory
Prompt Templates
```

Run tests.

---

## Phase 4 — Structured AI

Implement:

```text
Structured Output
Extraction
Classification
Summarization
```

Run tests.

---

## Phase 5 — Tools

Implement:

```text
Tool Calling
Custom Tools
Safe Database Tools
```

Run tests.

---

## Phase 6 — RAG

Implement:

```text
Document ingestion
Document processing
Chunking
Embeddings
Redis Vector Store
Similarity Search
Metadata Filtering
RAG
Citations
```

Run tests.

---

## Phase 7 — Advanced RAG

Implement:

```text
Query Rewriting
Multi-query Retrieval
Reranking abstraction
Context Compression
Conversational RAG
```

Run tests.

---

## Phase 8 — MCP

Implement:

```text
MCP Server
MCP Tools
MCP Resources
MCP Prompts
MCP Client
```

Run tests.

---

## Phase 9 — Multimodal

Implement:

```text
Image understanding
Multimodal prompts
```

Run tests.

---

## Phase 10 — AI SQL

Implement:

```text
Natural Language
SQL generation
SQL validation
Read-only execution
Result interpretation
```

Apply all security restrictions.

---

## Phase 11 — Production Hardening

Implement:

```text
Observability
Metrics
Tracing
Rate limiting
Resilience
Security hardening
Caching
```

---

## Phase 12 — Docker + Integration

Complete:

```text
Dockerfile
Docker Compose
Testcontainers
Integration tests
```

---

## Phase 13 — Documentation

Complete:

```text
README
Architecture documentation
Learning documentation
ADRs
API documentation
Troubleshooting
Deployment documentation
```

---

# 55. Development Rules for Trae AI

These rules are mandatory.

## Rule 1 — Do not invent APIs

Never assume a Spring AI API exists.

Verify it against the actual dependency version.

---

## Rule 2 — Do not blindly copy old examples

Spring AI evolves quickly.

Examples from older versions may not work with the selected version.

Always adapt to the actual dependency version.

---

## Rule 3 — Compile frequently

After every major implementation step run:

```bash
mvn clean test
```

Fix all errors before continuing.

---

## Rule 4 — Do not hide errors

Never suppress compilation or test failures.

Never remove functionality simply to make the build pass.

---

## Rule 5 — Do not create fake implementations

Do not create placeholder classes pretending to implement functionality.

If functionality cannot be implemented because of dependency limitations, document it.

---

## Rule 6 — Do not change versions silently

Do not change:

```text
Java 25
Spring Boot 4.1.0-SNAPSHOT
```

without documenting the reason.

---

## Rule 7 — No hardcoded secrets

Never commit:

```text
API keys
passwords
JWT secrets
tokens
credentials
```

---

## Rule 8 — Constructor injection

Use constructor injection.

Avoid field injection.

---

## Rule 9 — DTO boundaries

Do not expose persistence entities or Spring AI internal objects directly through REST APIs.

---

## Rule 10 — Production-quality code

Prefer:

```text
readability
maintainability
testability
observability
security
resilience
```

over clever or unnecessarily short code.

---

# 56. Definition of Done

A feature is complete only when all of the following exist:

```text
Implementation
REST API / demonstration
Unit tests
Integration tests where applicable
Configuration
Documentation
Error handling
Logging
Validation
```

---

# 57. Final Acceptance Tests

The following workflows must work.

## Test 1 — Chat

```text
Client
 ↓
POST /api/v1/chat
 ↓
Spring AI
 ↓
LLM
 ↓
Response
```

---

## Test 2 — Streaming

```text
Client
 ↓
Streaming API
 ↓
LLM
 ↓
SSE chunks
 ↓
Client
```

---

## Test 3 — RAG Ingestion

```text
Document
 ↓
Chunking
 ↓
Embedding
 ↓
Redis Vector Store
```

---

## Test 4 — RAG Query

```text
Question
 ↓
Embedding
 ↓
Vector Search
 ↓
Retrieved Context
 ↓
LLM
 ↓
Answer + Citations
```

---

## Test 5 — Tool Calling

```text
Question
 ↓
LLM
 ↓
Tool
 ↓
Tool Result
 ↓
LLM
 ↓
Answer
```

---

## Test 6 — MCP

```text
Application
 ↓
MCP Client
 ↓
MCP Server
 ↓
MCP Tool
 ↓
Result
 ↓
LLM
 ↓
Answer
```

---

## Test 7 — Multimodal

```text
Image + Question
 ↓
Multimodal Model
 ↓
Structured Response
```

---

## Test 8 — AI SQL

```text
Natural Language
 ↓
LLM
 ↓
SQL
 ↓
SQL Validation
 ↓
Read-only Database
 ↓
Result
 ↓
LLM
 ↓
Answer
```

---

# 58. Final Project Deliverables

At completion the repository must contain:

```text
├── pom.xml
├── README.md
├── Dockerfile
├── docker-compose.yml
│
├── src/
│
├── docs/
│   ├── architecture/
│   ├── learning/
│   └── adr/
│
├── sample-documents/
│
└── test/
```

The README must explain:

1. Project overview
2. Architecture
3. Technology stack
4. Feature list
5. Configuration
6. Environment variables
7. Redis setup
8. LLM setup
9. MCP setup
10. Running locally
11. Running with Docker
12. Running tests
13. API documentation
14. Example requests
15. Architecture diagrams
16. Security considerations
17. Production considerations
18. Known limitations
19. Future enhancements

---

# 59. Final Implementation Report

When all phases are complete, produce:

## Architecture Summary

Explain the final architecture.

## Feature Matrix

```text
Feature                  Status
------------------------------------------------
Chat                     COMPLETE
Streaming                COMPLETE
Memory                   COMPLETE
Prompt Templates         COMPLETE
Structured Output        COMPLETE
Tool Calling             COMPLETE
RAG                      COMPLETE
Redis Vector Store       COMPLETE
Advanced RAG             COMPLETE
MCP Server               COMPLETE
MCP Client               COMPLETE
Multimodal               COMPLETE
AI SQL                   COMPLETE
Security                 COMPLETE
Observability             COMPLETE
Testing                  COMPLETE
Docker                   COMPLETE
Documentation            COMPLETE
```

## API Inventory

List every REST endpoint.

## Dependency Inventory

Explain important Maven dependencies and why they are used.

## Configuration

Document all environment variables.

## Test Results

Provide:

```text
mvn clean test
mvn clean package
```

results.

## Known Limitations

Clearly identify anything that could not be implemented because of:

- Spring AI limitations
- model/provider limitations
- infrastructure limitations
- compatibility issues

Do not claim a feature is complete if it is not actually working.

---

# 60. First Action

When this specification is provided to Trae AI:

**DO NOT start implementing the complete application immediately.**

First perform:

### Step 1

Inspect the repository.

### Step 2

Analyze the required technology versions.

### Step 3

Verify:

```text
Java 25
Spring Boot 4.1.0-SNAPSHOT
Spring AI compatibility
Maven compatibility
Redis compatibility
```

### Step 4

Produce:

```text
Architecture proposal
Module structure
Dependency plan
Configuration plan
Implementation roadmap
Potential compatibility risks
```

### Step 5

Wait for confirmation before proceeding to implementation.

After confirmation, implement **Phase 1 only**.

Do not proceed automatically to Phase 2.

---

# END OF SPECIFICATION