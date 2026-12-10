# Technology Dependencies and Integration

HydroPilot integrates LLM-based agent execution with digital twin resource services through a modular backend architecture. Its core components interact with data management, knowledge retrieval, professional model services, water network representations, workflow engines, and visualization services through standardized interfaces.

## 1. Technology Stack

| Technology | Role |
|---|---|
| Java 17 | Core backend implementation |
| Spring Boot | Service management, dependency injection, and event-driven processing |
| LangChain4j | LLM integration, agent execution, and tool invocation |
| Lombok | Java entity and data transfer object management |
| Jackson | Structured data serialization and deserialization |
| Hutool | General utilities and data processing |
| MyBatis-Plus | Relational data access and persistence |
| MySQL | Resource metadata, agent configuration, execution records, and experience management |
| Redis | Structured runtime result storage and reference management |
| Neo4j | Water network representation and graph-based queries |
| Milvus | Semantic knowledge retrieval and experience indexing |
| OkHttp | HTTP-based professional model invocation |

## 2. Resource Service Integration

HydroPilot organizes heterogeneous digital twin capabilities through category-level resource executors.

| Resource category | Integrated services |
|---|---|
| Data | Datasource connections, semantic metadata, database queries, and structured result processing |
| Knowledge | Document management, embedding services, vector retrieval, and knowledge extraction |
| Model | Model registration, input/output contracts, RESTful model services, and structural data adaptation |
| Water Network | Graph-based engineering object representation, topology queries, and relationship analysis |
| Workflow | Workflow registration, parameter construction, and business process execution |
| Visualization | Visualization planning, structured data rendering, and result presentation |

The resource execution layer provides consistent invocation mechanisms while allowing each resource category to retain its domain-specific implementation.

## 3. Runtime Service Integration

The domain agent runtime connects resource management services with LLM-based task execution.

Its main service interfaces support:

- Domain agent configuration and resource binding.
- LLM provider management and tool context construction.
- Agent Policy composition and execution context management.
- Runtime result storage and cross-resource data transfer.
- Task execution recording and event-driven evaluation.

These interfaces support the coordinated execution of heterogeneous resources according to domain task requirements.

## 4. Evaluation and Experience Services

The evaluation and experience adaptation modules integrate relational persistence, LLM inference, and vector retrieval services.

Relational storage manages execution records, evaluation results, structured experience, and experience lifecycle information. Vector storage supports semantic retrieval of historical experience associated with individual domain agents.

Spring's event-driven mechanism connects task completion, execution quality evaluation, experience extraction, and feedback-based evolution.

## 5. Integration Architecture

The core Java modules are designed to integrate with the corresponding digital twin platform services through dependency injection and standardized service interfaces.

This architecture separates agent-oriented resource organization from the underlying implementations of professional models, data services, knowledge retrieval, and business workflows, supporting the reuse of existing digital twin capabilities across different domain tasks.

For further implementation details, see:

- [Architecture](architecture.md)
- [Implementation](implementation.md)
- [Source Inventory](source-inventory.md)
