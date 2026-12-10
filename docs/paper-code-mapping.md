# Core Module Guide

This document provides an overview of the core implementation modules of HydroPilot and their corresponding source code entry points.

## 1. Unified Resource Abstraction

The resource abstraction layer provides consistent interfaces for representing and invoking heterogeneous digital twin resources.

| Module | Source code | Function |
|---|---|---|
| Resource abstraction | [`AiRuntimeToolExecutor`](../src/uram/abstraction/AiRuntimeToolExecutor.java) | Common interface for category-level resource execution. |
| Executor factory | [`AiRuntimeToolExecutorFactory`](../src/uram/abstraction/AiRuntimeToolExecutorFactory.java) | Resource executor registration and selection. |
| Data | [`DatabaseRuntimeToolExecutor`](../src/uram/data/DatabaseRuntimeToolExecutor.java) | Semantic data inspection and database query execution. |
| Knowledge | [`KnowledgeRuntimeToolExecutor`](../src/uram/knowledge/KnowledgeRuntimeToolExecutor.java) | Knowledge dataset selection and semantic retrieval. |
| Model | [`ModelRuntimeToolExecutor`](../src/uram/model/ModelRuntimeToolExecutor.java) | Model contract inspection, input construction, and execution. |
| Water Network | [`WaterGraphRuntimeToolExecutor`](../src/uram/network/WaterGraphRuntimeToolExecutor.java) | Water network object identification and graph-based queries. |
| Workflow | [`BusinessFlowRuntimeToolExecutor`](../src/uram/workflow/BusinessFlowRuntimeToolExecutor.java) | Business workflow inspection and execution. |
| Visualization | [`VisualizationRuntimeToolExecutor`](../src/uram/visualization/VisualizationRuntimeToolExecutor.java) | Visualization intent recognition and rendering coordination. |

### Result Reference and Data Adaptation

| Module | Source code | Function |
|---|---|---|
| Reference storage | [`RedisRuntimeRefStoreService`](../src/uram/reference/RedisRuntimeRefStoreService.java) | Structured runtime result storage and reference management. |
| Reference metadata | [`RuntimeRefDTO`](../src/uram/reference/RuntimeRefDTO.java) | Reference identifiers, schema descriptions, and result summaries. |
| Structural data adaptation | [`ModelDataAdapterServiceImpl`](../src/uram/adaptation/ModelDataAdapterServiceImpl.java) | Structural matching between upstream outputs and downstream inputs. |
| Model input adaptation | [`RuntimeModelInputAdapter`](../src/uram/adaptation/RuntimeModelInputAdapter.java) | Transformation of structured inputs into model request parameters. |
| Model execution pipeline | [`ModelRuntimePipelineServiceImpl`](../src/uram/model/ModelRuntimePipelineServiceImpl.java) | Model invocation, output processing, and result reference generation. |

## 2. Policy-Guided Domain Agent Construction

The domain agent module organizes resource binding, Agent Policy composition, LLM-driven execution, and execution trace recording.

| Module | Source code | Function |
|---|---|---|
| Agent configuration | [`AiAgentSingleEntity`](../src/agent/configuration/AiAgentSingleEntity.java) | Domain agent configuration and resource associations. |
| Runtime context | [`SingleAgentRuntimeContext`](../src/agent/runtime/SingleAgentRuntimeContext.java) | Management of bound resources and execution context. |
| Tool provider | [`SingleAgentToolProviderFactory`](../src/agent/runtime/SingleAgentToolProviderFactory.java) | Construction of category-level tool contexts. |
| Agent execution | [`SingleAgentRuntimeExecutor`](../src/agent/runtime/SingleAgentRuntimeExecutor.java) | Policy composition, LLM invocation, resource coordination, and runtime lifecycle management. |
| Execution recorder | [`AgentRunRecorderImpl`](../src/agent/trace/AgentRunRecorderImpl.java) | Execution evidence collection and run recording. |
| Execution trace | [`AgentRunTraceDTO`](../src/agent/trace/AgentRunTraceDTO.java) | Structured representation of resource invocation trajectories. |

## 3. Evaluation-Guided Experience Adaptation

The experience adaptation module integrates execution quality evaluation, structured experience formation, semantic retrieval, and feedback-based evolution.

### Execution Quality Evaluation

| Module | Source code | Function |
|---|---|---|
| Evaluation service | [`AgentRunEvaluatorServiceImpl`](../src/experience/evaluation/AgentRunEvaluatorServiceImpl.java) | Execution quality evaluation and result processing. |
| LLM-based evaluator | [`AgentLlmJudgeServiceImpl`](../src/experience/evaluation/AgentLlmJudgeServiceImpl.java) | Evaluation context construction and multidimensional assessment. |
| Evaluation metrics | [`AgentEvalMetricEnum`](../src/experience/evaluation/AgentEvalMetricEnum.java) | Evaluation dimensions and scoring weights. |

### Experience Formation

| Module | Source code | Function |
|---|---|---|
| Experience pipeline | [`ExperiencePipelineServiceImpl`](../src/experience/ExperiencePipelineServiceImpl.java) | Evaluation-guided experience admission and lifecycle coordination. |
| Experience extraction | [`LlmExperienceExtractor`](../src/experience/extraction/LlmExperienceExtractor.java) | Extraction of reusable strategies from historical executions. |
| Task pattern | [`ExperienceTaskPatternDTO`](../src/experience/extraction/ExperienceTaskPatternDTO.java) | Structured representation of reusable task characteristics. |
| Execution strategy | [`ExperienceFactsDTO`](../src/experience/extraction/ExperienceFactsDTO.java) | Resource sequences, parameter guidelines, constraints, and applicability conditions. |

### Experience Retrieval and Evolution

| Module | Source code | Function |
|---|---|---|
| Semantic indexing | [`ExperienceRecallTextBuilder`](../src/experience/retrieval/ExperienceRecallTextBuilder.java) | Construction of searchable experience descriptions. |
| Experience retrieval | [`ExperienceEmbeddingServiceImpl`](../src/experience/retrieval/ExperienceEmbeddingServiceImpl.java) | Semantic indexing, similarity retrieval, and vector lifecycle management. |
| Experience reuse | [`SingleAgentRuntimeExecutor`](../src/agent/runtime/SingleAgentRuntimeExecutor.java) | Integration of retrieved experience into task execution contexts. |
| Experience evolution | [`ExperienceEvolutionServiceImpl`](../src/experience/evolution/ExperienceEvolutionServiceImpl.java) | Feedback-based assessment and refinement of existing execution strategies. |

## 4. Module Relationships

The three core mechanisms form an integrated task execution and experience adaptation architecture:

- Unified resource abstraction provides consistent access to heterogeneous digital twin capabilities.
- Policy-guided domain agents organize and invoke resources according to task requirements.
- Evaluation-guided experience adaptation evaluates execution quality and extracts reusable strategies.
- Retrieved experience provides additional guidance for subsequent domain agent execution.

## 5. Related Documentation

- [Architecture](architecture.md)
- [Implementation](implementation.md)
- [Technology Dependencies and Integration](host-dependencies.md)
- [Source Inventory](source-inventory.md)
