# Implementation

This document describes the implementation of HydroPilot, including unified resource abstraction, domain agent execution, execution quality evaluation, and experience adaptation.

## 1. Unified Resource Abstraction

### 1.1 Common Resource Interface

The [`AiRuntimeToolExecutor`](../src/uram/abstraction/AiRuntimeToolExecutor.java) interface defines the common abstraction for resource execution through resource category identification and tool construction.

[`RuntimeToolDefinition`](../src/uram/abstraction/RuntimeToolDefinition.java) associates tool specifications with their corresponding execution callbacks.

[`AiRuntimeToolExecutorFactory`](../src/uram/abstraction/AiRuntimeToolExecutorFactory.java) manages executor selection according to resource categories, providing a consistent mechanism for integrating heterogeneous digital twin capabilities.

### 1.2 Result Reference Mechanism

The [`RuntimeRefStoreService`](../src/uram/reference/RuntimeRefStoreService.java) interface provides structured result storage and retrieval through three principal operations:

- `saveJson`: stores structured runtime results and generates references.
- `getData`: retrieves structured results using reference keys.
- `getMeta`: retrieves result metadata.

[`RedisRuntimeRefStoreService`](../src/uram/reference/RedisRuntimeRefStoreService.java) implements reference generation, JSON storage, metadata management, and expiration control.

The [`RuntimeRefDTO`](../src/uram/reference/RuntimeRefDTO.java) contains reference identifiers, resource types, execution context identifiers, storage information, schema descriptions, result summaries, and expiration times.

[`RuntimePreviewUtils`](../src/uram/reference/RuntimePreviewUtils.java) constructs compact result previews through recursive list sampling and string truncation.

The mechanism supports structured data transfer between successive resource invocations. Downstream resources can retrieve the required intermediate results through reference keys and perform data extraction or transformation according to their input requirements.

## 2. Resource Execution

### 2.1 Data Resources

[`DatabaseRuntimeToolExecutor`](../src/uram/data/DatabaseRuntimeToolExecutor.java) provides two principal actions:

- `inspect`: identifies task-relevant tables and fields using semantic metadata.
- `query`: constructs and executes database queries according to the identified data requirements.

The inspection process analyzes table descriptions, field descriptions, and resource metadata. Relevant information is stored as a structured capability context.

During query execution, the executor retrieves the capability context, obtains related table relationships, constructs SQL generation context, and invokes the LLM to generate a query. The generated statement undergoes SELECT statement validation before execution through the datasource service.

Query results are stored through the result reference mechanism, together with schema information and compact previews.

Database authorization and query execution controls are managed at the datasource integration layer.

### 2.2 Knowledge Resources

[`KnowledgeRuntimeToolExecutor`](../src/uram/knowledge/KnowledgeRuntimeToolExecutor.java) implements knowledge resource selection and retrieval.

When multiple knowledge datasets are bound to a domain agent, semantic retrieval is used to identify the relevant dataset. The retrieval process operates within the datasets associated with the agent.

Knowledge retrieval is performed through the corresponding retrieval or question-answering strategy. Retrieved knowledge chunks are returned to the agent as contextual information for task analysis and decision support.

### 2.3 Model Resources

[`ModelRuntimeToolExecutor`](../src/uram/model/ModelRuntimeToolExecutor.java) organizes professional model execution through three principal actions:

| Action | Function |
|---|---|
| `inspect_contract` | Identifies the model and retrieves its input contract. |
| `build_input` | Constructs model inputs from explicit values or referenced results. |
| `run` | Executes the model using the prepared input. |

Model inputs can be constructed through direct parameter assignment, result reference retrieval, explicit path extraction, and structural field mapping.

The [`ModelRuntimePipelineService`](../src/uram/model/ModelRuntimePipelineService.java) interface defines the professional model execution pipeline.

[`ModelRuntimePipelineServiceImpl`](../src/uram/model/ModelRuntimePipelineServiceImpl.java) coordinates input retrieval, request construction, model invocation, output schema generation, and result reference storage.

### 2.4 Structural Data Adaptation

[`ModelDataAdapterServiceImpl`](../src/uram/adaptation/ModelDataAdapterServiceImpl.java) implements rule-based structural matching between upstream model outputs and downstream model inputs.

Candidate output fields are evaluated according to their compatibility with the target input contract.

| Matching criterion | Score |
|---|---:|
| Matching data type | 3 |
| Case-insensitive field name match | 3 |
| Normalized field name match | 2 |
| Exact child-field match | 2 |
| Normalized child-field match | 1 |

The highest positively scored candidate is selected for data extraction. When no positively scored candidate is identified, the original structured object is retained for subsequent processing.

Explicit field mappings and result paths provide additional control over input construction. Missing or ambiguous extraction targets are handled through execution exceptions.

[`RuntimeModelInputAdapter`](../src/uram/adaptation/RuntimeModelInputAdapter.java) converts structured model inputs into the required HTTP headers, path parameters, query parameters, and request bodies.

[`RestModelInvoker`](../src/uram/model/RestModelInvoker.java) implements HTTP request execution, response validation, and structured response parsing.

Together, these components support data exchange and coordinated execution across professional model services.

### 2.5 Water Network Resources

[`WaterGraphRuntimeToolExecutor`](../src/uram/network/WaterGraphRuntimeToolExecutor.java) provides graph-based access to water infrastructure objects and their relationships.

Supported actions include:

| Action | Function |
|---|---|
| `find_node` | Identifies water network objects. |
| `node_context` | Retrieves object attributes and associated relationships. |
| `neighborhood` | Queries neighboring objects. |
| `path_between` | Identifies paths between water network objects. |
| `reachable` | Analyzes network reachability. |
| `supplies_to` | Queries water supply relationships. |
| `count_by_type` | Counts objects according to their categories. |

Object identification supports names, aliases, and object types. Graph query operations provide contextual information about water supply relationships, engineering objects, and network topology.

Reachability and neighborhood queries include fallback mechanisms for handling different query conditions.

### 2.6 Workflow Resources

[`BusinessFlowRuntimeToolExecutor`](../src/uram/workflow/BusinessFlowRuntimeToolExecutor.java) provides contract inspection and execution for registered business workflows.

The executor identifies the target workflow, validates required input parameters, and invokes the corresponding workflow execution service.

Structured workflow outputs are stored through the result reference mechanism and can be used by subsequent resource calls.

This mechanism enables domain agents to incorporate predefined water-management processes into task execution.

### 2.7 Visualization Resources

[`VisualizationRuntimeToolExecutor`](../src/uram/visualization/VisualizationRuntimeToolExecutor.java) converts structured runtime results into visualization requests.

The executor retrieves the referenced result and constructs a compact preview. An LLM identifies the visualization intent, after which the corresponding plan builder and renderer process the structured data.

Visualization capabilities support result interpretation and presentation during domain agent execution.

## 3. Domain Agent Construction and Execution

### 3.1 Agent Configuration and Resource Binding

[`AiAgentSingleEntity`](../src/agent/configuration/AiAgentSingleEntity.java) defines domain agent configuration, functional descriptions, policy associations, and resource bindings.

[`SingleAgentRuntimeContext`](../src/agent/runtime/SingleAgentRuntimeContext.java) manages the execution context, including bound resource instances and retrieved experience.

[`SingleAgentToolProviderFactory`](../src/agent/runtime/SingleAgentToolProviderFactory.java) constructs the category-level tool provider according to the resources associated with each domain agent.

This mechanism enables different domain agents to reuse the underlying resource execution services while maintaining domain-specific configurations.

### 3.2 Policy-Guided Execution

[`SingleAgentRuntimeExecutor`](../src/agent/runtime/SingleAgentRuntimeExecutor.java) coordinates domain agent initialization, resource loading, policy composition, LLM invocation, and execution lifecycle management.

The system prompt is constructed from configured Skill instructions or default platform-level execution rules. Retrieved historical experience is incorporated into the execution context when applicable.

The principal implementation methods include:

| Method | Function |
|---|---|
| `prepareRuntime` | Initializes the agent execution context. |
| `buildSystemPrompt` | Constructs the system prompt. |
| `buildSkillOnlySystemPrompt` | Constructs policy-based execution instructions. |
| `buildDefaultSystemPrompt` | Provides default execution rules. |
| `configureCommonAiService` | Configures LLM services and tool execution callbacks. |
| `loadExperienceContext` | Retrieves relevant historical experience. |

The runtime supports both streaming and blocking execution modes.

### 3.3 Execution Trace Recording

[`AgentRunRecorderImpl`](../src/agent/trace/AgentRunRecorderImpl.java) and [`AgentToolExecutionListener`](../src/agent/trace/AgentToolExecutionListener.java) record task execution information through runtime callbacks.

Execution records contain:

- Task requests and final responses.
- Resource invocation sequences.
- Tool arguments and execution results.
- Execution status and duration.
- Redundant invocation indicators.
- Historical experience usage.

Redundant successful invocations are identified using tool names and normalized parameter fingerprints.

The recorded execution trajectories provide evidence for subsequent execution quality evaluation and experience formation.

## 4. Execution Quality Evaluation

[`AgentRunEvaluatorServiceImpl`](../src/experience/evaluation/AgentRunEvaluatorServiceImpl.java) coordinates the evaluation process following agent execution.

[`AgentLlmJudgeServiceImpl`](../src/experience/evaluation/AgentLlmJudgeServiceImpl.java) constructs evaluation contexts from task requests, final responses, tool invocation arguments and status, execution statistics, configured policy rules, error information, and retrieved experience.

The evaluation response is organized using a structured JSON format.

### 4.1 Evaluation Dimensions

[`AgentEvalMetricEnum`](../src/experience/evaluation/AgentEvalMetricEnum.java) defines the five primary evaluation dimensions and their corresponding weights.

| Evaluation dimension | Weight |
|---|---:|
| Mission Success | 0.25 |
| Workflow Compliance | 0.20 |
| Decision Traceability | 0.25 |
| Risk Identification | 0.15 |
| Decision Reliability | 0.15 |

Applicable evaluation scores are normalized to the interval [0, 100].

The overall execution quality score is calculated as a weighted average of applicable evaluation dimensions. Inapplicable dimensions are excluded from the calculation.

Experience Consistency is evaluated separately when historical experience is used during task execution.

## 5. Evaluation-Guided Experience Adaptation

[`ExperiencePipelineServiceImpl`](../src/experience/ExperiencePipelineServiceImpl.java) coordinates experience formation and feedback-based adaptation according to execution quality evaluation.

### 5.1 Experience Formation

Historical runs are considered for experience formation when they satisfy the following conditions:

- Successful execution status.
- At least three tool invocations.
- An overall execution quality score of at least 85.

[`LlmExperienceExtractor`](../src/experience/extraction/LlmExperienceExtractor.java) analyzes the task request, final response, execution trajectory, overall evaluation score, and execution statistics to extract reusable execution strategies.

Experience candidates identified as valuable are stored and indexed.

### 5.2 Structured Experience Representation

Experience is represented through task patterns and execution facts.

[`ExperienceTaskPatternDTO`](../src/experience/extraction/ExperienceTaskPatternDTO.java) describes the general characteristics of a task, including its name, intent, target type, result type, semantic tags, and attributes.

[`ExperienceFactsDTO`](../src/experience/extraction/ExperienceFactsDTO.java) describes reusable execution strategies, including:

- Capability stages.
- Resource invocation sequences.
- Parameter construction guidelines.
- Execution constraints.
- Rules for avoiding inappropriate operations.
- Applicability conditions.

This representation abstracts reusable strategies from individual task executions.

### 5.3 Experience Retrieval

[`ExperienceRecallTextBuilder`](../src/experience/retrieval/ExperienceRecallTextBuilder.java) constructs semantic descriptions for experience indexing and retrieval.

[`ExperienceEmbeddingServiceImpl`](../src/experience/retrieval/ExperienceEmbeddingServiceImpl.java) integrates embedding models and vector storage to support agent-specific experience retrieval.

The domain agent runtime retrieves experience according to the current task request.

The runtime retrieval configuration uses a maximum of three candidates and a minimum similarity score of 0.85. The selected experience is loaded into the execution context to provide guidance for the current task.

### 5.4 Feedback-Based Experience Evolution

[`ExperienceEvolutionServiceImpl`](../src/experience/evolution/ExperienceEvolutionServiceImpl.java) analyzes historical experience and subsequent execution evidence to determine whether an existing strategy requires refinement.

The experience pipeline considers the activation state, lock state, and consistency evaluation of the existing experience.

A consistency score of at least 85 preserves the existing experience. Otherwise, eligible experience enters an LLM-based evolution assessment.

The evolution assessment distinguishes between deficiencies in reusable execution strategies and deviations caused by external execution conditions.

When a revised experience is accepted, the experience repository and corresponding vector index are updated. Historical records are retained to support experience lifecycle management.

## 6. Related Documentation

- [Architecture](architecture.md)
- [Technology Dependencies and Integration](host-dependencies.md)
- [Source Inventory](source-inventory.md)
