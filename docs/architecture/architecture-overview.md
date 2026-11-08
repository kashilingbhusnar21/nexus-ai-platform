# Architecture Overview

This document presents the C4 architecture views for the Nexus AI Platform.

## C4 Context Diagram

```mermaid
flowchart TB
    subgraph Legend["Legend"]
        direction LR
        U["<b>Person</b><br/>User / Admin"]
        S["<b>System</b><br/>Nexus AI Platform"]
        E["<b>External System</b><br/>LLM Provider, Redis, MCP Servers, DB"]
    end

    User["<b>End User / Developer</b><br/>REST / Browser / Swagger UI"]
    Admin["<b>AI Operator / Admin</b><br/>Admin APIs, Observability, Docs"]
    MCP["<b>External MCP Clients</b><br/>IDEs, Agents, Other Apps"]

    App["<b>Nexus AI Platform</b><br/>Java 25 · Spring Boot 4.1<br/>Chat · RAG · Tools · MCP · SQL · Multimodal"]

    LLM["<b>LLM Providers</b><br/>OpenAI · Azure OpenAI · Gemini · Anthropic · Ollama"]
    Redis["<b>Redis Stack</b><br/>Vector Store · Chat Memory · Cache · Rate Limit"]
    MCPServer["<b>External MCP Servers</b><br/>Custom tools · CRM · ERP · Internal"]
    Database["<b>Read-Only RDBMS</b><br/>AI SQL demo data"]

    User -->|REST / SSE / OpenAPI| App
    Admin -->|REST / Actuator / Swagger| App
    MCP -->|MCP wire protocol| App

    App -->|Chat / Embedding / Structured / Tools / MCP| LLM
    App -->|HNSW Search · KV · TTL| Redis
    App -->|MCP Tools / Resources / Prompts| MCPServer
    App -->|Read-only SELECT only| Database
```

## C4 Container Diagram

```mermaid
flowchart TB
    Client["<b>Clients</b><br/>React UI · Swagger UI · curl · MCP Clients"]

    subgraph Platform["Nexus AI Platform (Spring Boot 4.1)"]
        direction TB

        subgraph Edge["Edge & Presentation"]
            REST["<b>REST Controllers</b><br/>/api/v1/chat, /rag, /embeddings,<br/>/ai/*, /tools, /mcp, /memory, /admin"]
            SSE["<b>SSE Streaming</b><br/>/api/v1/chat/stream,<br/>/api/v1/rag/query/stream"]
            Swagger["<b>OpenAPI / Swagger UI</b><br/>/v3/api-docs · /swagger-ui.html"]
            Actuator["<b>Spring Boot Actuator</b><br/>/actuator/* · Metrics · Tracing · Health"]
        end

        subgraph Security["Security & Cross-cutting"]
            Sec["<b>Spring Security (JWT)</b><br/>Auth · Roles · CSRF · CORS"]
            RL["<b>Rate Limiting</b><br/>Redis-backed per user/tenant"]
            Val["<b>Validation · Global Exception Handler</b><br/>Bean Validation · ApiError · ErrorCode"]
            Obs["<b>Observability</b><br/>Micrometer · Tracing · Correlation ID · Audit"]
            Cache["<b>Caching</b><br/>Redis Cache Manager · Embedding cache"]
        end

        subgraph AppLayer["Application Services"]
            ChatSvc["<b>Chat Module</b><br/>ChatService · StreamingChatService"]
            MemSvc["<b>Memory Module</b><br/>ConversationMemoryService"]
            PromptSvc["<b>Prompt Module</b><br/>PromptTemplateService · ST templates"]
            StructSvc["<b>Structured Module</b><br/>Extract · Classify · Summarize"]
            ToolSvc["<b>Tools Module</b><br/>Calculator · Weather · DateTime · Customer · Product · DB Tools"]
            RagSvc["<b>RAG Module</b><br/>IngestionPipeline · QueryPipeline<br/>Advanced stages: Rewrite · MultiQuery · Rerank · Compress"]
            EmbedSvc["<b>Embedding Module</b><br/>EmbeddingService"]
            VSSvc["<b>Vector Store Module</b><br/>VectorStore port · Redis impl"]
            MCPApp["<b>MCP Module</b><br/>McpServer registry · McpClient connector · ToolAggregator"]
            MMApp["<b>Multimodal Module</b><br/>Image analysis service"]
            SQLApp["<b>AI SQL Module</b><br/>NL → SQL → Validate → Execute → Interpret"]
            AdminSvc["<b>Admin Module</b><br/>Health · Config · Stats · Feature toggles"]
        end

        subgraph AI["Spring AI Abstraction Layer"]
            ChatModel["<b>ChatModel</b><br/>Provider auto-config: OpenAI · Gemini · Anthropic · Ollama"]
            EmbedModel["<b>EmbeddingModel</b><br/>Provider auto-config"]
            ChatClient["<b>ChatClient</b><br/>Builder · Prompt · Call · Stream"]
            CM["<b>ChatMemory</b><br/>Spring AI memory SPI"]
            ST["<b>Prompt Templates</b><br/>StringTemplate · ST resources"]
            StructOut["<b>Structured Output</b><br/>BeanOutputConverter / StructuredOutput"]
            ToolCb["<b>Tool Calling</b><br/>@Tool / ToolCallback · Function Calling"]
            MCP["<b>MCP</b><br/>McpServer · McpClient"]
            MM["<b>Multimodal</b><br/>Image prompt · Media handling"]
            VS["<b>VectorStore SPI</b><br/>RedisVectorStore impl"]
        end
    end

    subgraph Infra["External Infrastructure"]
        direction LR
        LLM["<b>LLM Provider APIs</b><br/>OpenAI · Azure OpenAI · Gemini · Anthropic · Ollama"]
        Redis2["<b>Redis Stack</b><br/>Vector index · JSON · Search · KV + TTL"]
        MCPS["<b>External MCP Servers</b><br/>Stdio / HTTP transport"]
        DB["<b>RDBMS (AI SQL)</b><br/>Read-only user · Allowlisted schema"]
    end

    Client -->|HTTP/SSE| REST
    Client -->|HTTP/SSE| SSE
    Client -->|HTTP| Swagger
    Client -->|HTTP| Actuator

    REST --> Sec
    SSE --> Sec
    Swagger -.-> REST
    Actuator -.-> Obs

    Sec --> Val
    Val --> RL
    RL --> Cache
    Cache --> ChatSvc
    Cache --> MemSvc
    Cache --> PromptSvc
    Cache --> StructSvc
    Cache --> ToolSvc
    Cache --> RagSvc
    Cache --> EmbedSvc
    Cache --> VSSvc
    Cache --> MCPApp
    Cache --> MMApp
    Cache --> SQLApp
    Cache --> AdminSvc

    ChatSvc --> ChatClient
    MemSvc --> CM
    PromptSvc --> ST
    StructSvc --> StructOut
    ToolSvc --> ToolCb
    RagSvc --> EmbedModel
    RagSvc --> VS
    RagSvc --> ChatClient
    EmbedSvc --> EmbedModel
    VSSvc --> VS
    MCPApp --> MCP
    MMApp --> MM
    SQLApp --> ChatClient

    ChatClient --> ChatModel
    ChatClient --> ToolCb
    ChatClient --> CM
    ChatClient --> ST
    ChatClient --> StructOut
    ChatClient --> MCP
    ChatClient --> MM
    VS --> EmbedModel

    ChatModel --> LLM
    EmbedModel --> LLM
    MCP --> MCPS
    CM --> Redis2
    VS --> Redis2
    RL --> Redis2
    Cache --> Redis2
    SQLApp --> DB
```
