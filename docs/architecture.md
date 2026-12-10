# Architecture

HydroPilot provides an LLM-based runtime architecture for organizing and coordinating heterogeneous resources in digital twin water systems. The architecture integrates three core mechanisms: unified resource abstraction, policy-guided domain agent construction, and evaluation-guided experience adaptation.

## 1. Unified Resource Abstraction

The Unified Resource Abstraction Model (URAM) provides a consistent mechanism for representing, invoking, and transferring results across heterogeneous digital twin resources.

Resource instances are characterized by semantic descriptions and input/output contracts. Each resource category provides a corresponding action set and execution adapter, enabling agents to identify relevant resources and invoke their underlying capabilities.

The [`AiRuntimeToolExecutor`](../src/uram/abstraction/AiRuntimeToolExecutor.java) interface defines the common abstraction for category-level resource execution. Each executor provides `RuntimeToolDefinition` objects containing tool specifications and their corresponding execution mechanisms.

The [`AiRuntimeToolExecutorFactory`](../src/uram/abstraction/AiRuntimeToolExecutorFactory.java) manages resource executor selection according to `AiToolType`.

### Resource Categories

| Category | Agent-facing tool | Main operations |
|---|---|---|
| Data | `data_runtime` | Schema inspection and data query |
| Knowledge | `knowledge_runtime` | Dataset selection and knowledge retrieval |
| Model | `model_runtime` | Contract inspection, input construction, and model execution |
| Water Network | `water_graph_runtime` | Network node queries, relationship analysis, path search, and connectivity analysis |
| Workflow | `business_flow_runtime` | Contract inspection and workflow execution |
| Visualization | `visualization_runtime` | Visualization intent recognition, plan construction, and rendering |

### Result Reference Mechanism

The result reference mechanism supports structured data transfer between successive resource invocations.

Structured runtime objects can be stored together with schema and summary metadata, allowing subsequent resource calls to retrieve and process intermediate results through reference keys.

The [`RedisRuntimeRefStoreService`](../src/uram/reference/RedisRuntimeRefStoreService.java) implements reference generation, structured result storage, metadata retrieval, and expiration management.

Resource executors can also return direct results when appropriate, such as retrieved knowledge chunks, graph information, and visualization status.

## 2. Policy-Guided Domain Agent Construction

Domain agents are constructed by combining a large language model, Agent Policy, and bound resource instances.

Agent Policy defines the agent's operational responsibilities, supported tasks, resource-use rules, and output requirements. Resource binding establishes the collection of digital twin capabilities available to the agent.

The domain agent runtime consists of the following components:

- Agent configuration and resource binding.
- Category-level tool context construction.
- Agent Policy and system prompt composition.
- LLM-driven task planning and resource invocation.
- Execution trace recording and experience integration.

The [`AiAgentSingleEntity`](../src/agent/configuration/AiAgentSingleEntity.java) defines domain agent configuration and resource associations.

The [`SingleAgentToolProviderFactory`](../src/agent/runtime/SingleAgentToolProviderFactory.java) constructs category-level tool contexts according to the resources bound to each domain agent.

During execution, domain agents organize task-relevant resources according to operational requirements, Agent Policy, resource contracts, and runtime results. Different domain agents can reuse the underlying resource execution mechanisms while maintaining distinct operational responsibilities.

## 3. Evaluation-Guided Experience Adaptation

The experience adaptation mechanism integrates execution quality evaluation, structured experience extraction, semantic retrieval, and feedback-based updating.

Execution records provide evidence for multidimensional quality assessment. Qualified historical runs are processed to extract reusable execution strategies, which provide guidance for subsequent tasks.

```mermaid
flowchart TD
    A[Domain Agent Execution] --> B[Execution Trace Recording]
    B --> C[Execution Quality Evaluation]
    C --> D{Experience Enabled}
    D -->|Yes| E{Historical Experience Used}
    E -->|No| F[Experience Admission Assessment]
    E -->|Yes| G[Experience Consistency Assessment]
    F -->|Qualified| H[Structured Experience Extraction]
    G -->|Eligible for Revision| I[Experience Evolution]
    H --> J[Experience Repository]
    I --> J
    J --> K[Semantic Experience Retrieval]
    K --> L[Experience-Guided Task Execution]
    L --> A
```

### Execution Quality Evaluation

Execution quality is assessed using task outcomes, execution trajectories, Agent Policy, and applicable historical experience.

The evaluation mechanism considers five primary dimensions:

- Mission Success
- Workflow Compliance
- Decision Traceability
- Risk Identification
- Decision Reliability

Experience Consistency is additionally evaluated when historical experience is applied.

### Experience Formation

Reusable execution strategies are extracted from qualified historical runs. Structured experience describes task patterns, capability sequences, resource invocation strategies, parameter guidelines, execution constraints, and applicable conditions.

### Experience Retrieval and Evolution

Structured experience records are associated with semantic vector representations to support similarity-based retrieval.

Agent-specific vector collections organize historical experience according to domain agent identity. Retrieved experience is incorporated into subsequent execution contexts, while feedback-based evolution supports the refinement of existing strategies.

## 4. Technology Architecture

| Technology | Function |
|---|---|
| Java 17 | Core backend implementation |
| Spring Boot | Backend services and runtime management |
| LangChain4j | LLM integration and agent tool execution |
| Jackson | Structured data serialization and transformation |
| Hutool | Utility functions and data processing |
| MyBatis-Plus | Relational data access |
| Redis | Runtime result reference storage |
| Neo4j | Water network representation and relationship queries |
| Milvus | Semantic retrieval and experience indexing |

The core runtime modules integrate with platform services for database access, knowledge retrieval, model execution, workflow processing, and visualization.

## 5. Related Documentation

- [Implementation](implementation.md)
- [Host Dependencies](host-dependencies.md)
- [Source Inventory](source-inventory.md)

These documents provide further details on the implementation mechanisms, service dependencies, and source code organization.
