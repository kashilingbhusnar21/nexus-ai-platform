# Spring AI Guide

## Overview

Spring AI integrates AI capabilities into Spring applications. It provides abstractions for:

- Chat models (synchronous and streaming)
- Embedding models
- Vector stores
- Tool calling
- Prompt templating
- Structured output
- MCP integration

## Core Concepts

### ChatClient
Use `ChatClient.Builder` to create requests. Supports `.system()`, `.user()`, `.tools()`, `.advisors()`, and `.entity()` for structured output.

### Prompt Templates
Spring AI ships with a StringTemplate engine. Placeholder syntax is `{variable}`. Store reusable templates under `src/main/resources/prompts/*.st`.

### RAG Pipeline
A typical retrieval augmented generation flow looks like:

1. Load documents (PDF, markdown, HTML, etc.)
2. Split into chunks with configurable overlap
3. Embed chunks with an embedding model
4. Store vectors in a vector database
5. At query time, embed the question and run a similarity search
6. Build a prompt from retrieved context + question
7. Call the LLM and return the answer with citations

### Tool Calling
Use `@Tool` and `@ToolParam` annotations on Spring beans. Methods must have explicit, validated parameters and bounded execution time.

### MCP - Model Context Protocol
MCP defines a standard way for AI systems to:
- Discover tools
- Read resources via URIs
- Reuse named prompts

This reference platform exposes an MCP surface via `/api/v1/mcp/*`.

## Observability

Enable Micrometer tracing and metrics:

- Add `micrometer-tracing-bridge-brave`
- Expose Actuator endpoints
- Use common metric names: `ai.chat.requests`, `ai.chat.latency`, `ai.rag.requests`, etc.

## Security Recommendations

- Never expose raw Spring AI objects over REST.
- Validate inputs and tool arguments.
- Cap max tokens and max tool calls per request.
- Treat RAG documents and tool output as untrusted.
- Apply rate limiting and read-only SQL safety rules.
