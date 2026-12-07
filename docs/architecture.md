# Architecture and scope

The manuscript (Sections 2 and 3) describes a browser/server platform whose runtime connects heterogeneous digital twin resources. The present collection concerns selected backend research mechanisms. The Vue 3 interface and deployment infrastructure remain outside the disclosure scope.

## 1. Unified resource abstraction (URAM)

The category-level resource adapter exposes actions to the agent. Instance descriptions and input/output metadata guide selection, while the host performs the actual database query, retrieval, professional computation, graph query, workflow execution or visualization. The common [`AiRuntimeToolExecutor`](../src/uram/abstraction/AiRuntimeToolExecutor.java) interface returns category-level `RuntimeToolDefinition` pairs of tool specification and executor. [`AiRuntimeToolExecutorFactory`](../src/uram/abstraction/AiRuntimeToolExecutorFactory.java) resolves the registered implementation by `AiToolType`. The selected enum and concrete adapters cover all six categories listed below.

| Category | Agent-facing tool | Main action or operation |
|---|---|---|
| Data | `data_runtime` | `inspect`, `query` |
| Knowledge | `knowledge_runtime` | Dataset selection and retrieval |
| Model | `model_runtime` | `inspect_contract`, `build_input`, `run` |
| Water Network | `water_graph_runtime` | `find_node`, `node_context`, `neighborhood`, `path_between`, `reachable`, `supplies_to`, `count_by_type` |
| Workflow | `business_flow_runtime` | `inspect_contract`, `run` |
| Visualization | `visualization_runtime` | Intent classification, plan construction and rendering |

A result reference is a lightweight handle to a structured runtime object. The available call sites store typed results, schema and summary metadata, with a two-hour TTL in several adapters. The caller can pass the key to a downstream model or visualization tool rather than transferring the complete intermediate object through the LLM. Not every resource returns a key: knowledge returns retrieved chunks directly; graph results may include inline graph data as well; visualization returns rendering information. [`RedisRuntimeRefStoreService`](../src/uram/reference/RedisRuntimeRefStoreService.java) implements the original storage mechanism: it generates a typed UUID reference, stores the full object plus metadata as JSON under `ai:runtime:ref:` and applies the supplied TTL. The metadata DTO omits the full object. Agent, conversation and task identifiers are metadata, not an authorization check.

## 2. Policy-guided domain agent

The runtime loads configured resource instances, a domain-agent configuration and enabled Skill content. It assembles a tool provider and a system prompt, invokes the selected LLM, and records execution evidence through before/after tool callbacks. When experience retrieval is enabled, the best returned candidate is included as extra guidance. [`AiAgentSingleEntity`](../src/agent/configuration/AiAgentSingleEntity.java) stores the bound resource identifiers and Skill identifier. [`SingleAgentToolProviderFactory`](../src/agent/runtime/SingleAgentToolProviderFactory.java) constructs the six category-level tool contexts for the bound instances. Visualization is provided as an internal capability. The actual case-study policy is deliberately not disclosed.

## 3. Evaluation-guided experience adaptation

```mermaid
flowchart TD
  A[Agent execution] --> B[Run recorder and tool evidence]
  B --> C[Run completed event]
  C --> D[LLM judge and weighted evaluation]
  D --> E{Experience enabled}
  E -->|yes| F[Evaluated event and experience pipeline]
  F --> G{Historical experience used}
  G -->|no| H[Admission gate and LLM extraction]
  G -->|yes| I[Check active state lock and consistency]
  I -->|eligible and low consistency| J[LLM evolution decision]
  H -->|valuable| K[Relational experience and vector index]
  J -->|revision needed| K
  K --> L[Agent-specific similarity retrieval]
  L --> A
```

The implementation stores structured experience content in relational records and indexes searchable task text through a vector store. Each agent uses a separate collection named `agent_experience_` plus its identifier. See the actual extraction, evaluation, retrieval and evolution implementations for field definitions and decision conditions. External services remain host dependencies; the diagram is not a deployable workflow specification.

## Platform dependencies outside this repository

The production system integrates Spring Boot, LangChain4j, Jackson, Hutool, MyBatis-Plus, relational data sources (the manuscript describes Druid and AnyLine), Neo4j, Redis, Milvus, an object/document store, a workflow engine, and model services. The source selection does not include service registration, a complete persistence layer, datasource drivers/configuration, provider credentials, model binaries, vector-store configuration, GIS/frontend code, or deployment descriptors. These omissions are intentional. See [host dependencies](host-dependencies.md) for the interfaces with the original application. The selection is not an independent deployment.
