# Implementation notes

This guide describes the actual supplied code, not an independent reimplementation. Source links point to the selected original-source-based implementation. The inventory documents selection edits and the host dependency notes explain external application interfaces.

## Resource execution

### Common abstraction and result references

[`AiRuntimeToolExecutor`](../src/uram/abstraction/AiRuntimeToolExecutor.java) declares the resource category and `buildTools(config, context)`. [`RuntimeToolDefinition`](../src/uram/abstraction/RuntimeToolDefinition.java) pairs the tool specification with its executable callback. [`AiRuntimeToolExecutorFactory`](../src/uram/abstraction/AiRuntimeToolExecutorFactory.java) selects the first registered executor matching the resource type and rejects unregistered categories. These interfaces are shared by all six concrete executors.

[`RuntimeRefStoreService`](../src/uram/reference/RuntimeRefStoreService.java) provides `saveJson`, `getData` and `getMeta`. [`RedisRuntimeRefStoreService`](../src/uram/reference/RedisRuntimeRefStoreService.java) uses a type-prefixed UUID, stores the complete JSON object and reference metadata under a Redis key, and applies the caller-supplied TTL. The return object is a [`RuntimeRefDTO`](../src/uram/reference/RuntimeRefDTO.java) containing the key, category, origin identifiers, storage metadata, schema, summary and expiration time, not the complete data. The caller can retrieve the complete data by key. Several adapters specify two hours; the store itself takes a TTL argument. [`RuntimePreviewUtils`](../src/uram/reference/RuntimePreviewUtils.java) samples up to 10 list elements and truncates strings beyond 300 characters recursively; it does not enforce a total context size limit. The reference implementation does not perform caller authorization on reads.

### Data

[`DatabaseRuntimeToolExecutor`](../src/uram/data/DatabaseRuntimeToolExecutor.java) exposes `inspect` and `query`. Inspection collects semantic table and field metadata and invokes an LLM to identify task-relevant tables/fields. It stores the capability context as a typed JSON reference. Query retrieves that context, expands related tables through the graph service, selects matched and relationship fields, constructs SQL context with terminology and dialect information, invokes an LLM for SQL, checks that the parsed statement is a SELECT, and executes the query through the host datasource service. Result metadata, preview and reference are returned. The SELECT check is not a complete authorization or SQL sandbox.

### Knowledge

[`KnowledgeRuntimeToolExecutor`](../src/uram/knowledge/KnowledgeRuntimeToolExecutor.java) uses the only bound dataset directly or selects a dataset through a semantic search restricted to the bound dataset identifiers. It delegates retrieval to the host standard question-answer or retrieval strategy. Retrieved chunks are returned directly, not universally converted into runtime references.

### Model and adaptation

[`ModelRuntimeToolExecutor`](../src/uram/model/ModelRuntimeToolExecutor.java) enumerates bound model metadata, selects a model by its tool name, constructs inputs from literal values or upstream references, and delegates the final computation to [`ModelRuntimePipelineService`](../src/uram/model/ModelRuntimePipelineService.java). The original `inspect_contract` implementation returns the input schema; the output-schema line is commented out. `run` accepts an `input_key` and optional `input_path`.

[`ModelDataAdapterServiceImpl`](../src/uram/adaptation/ModelDataAdapterServiceImpl.java) reads declared exports from reference schema metadata and scores each candidate against a target input: type match +3, case-insensitive name match +3 (otherwise normalized name match +2), exact child-field match +2 and normalized child-field match +1. The highest positive scoring export is selected. No exports or nonpositive score returns the original object. A recursive search extracts an export by its name; missing or ambiguous matches throw exceptions rather than being silently resolved. Explicit path extraction and field mapping are performed in the model executor. This is rule-based structural matching, not learned semantic alignment or full schema validation.

[`RuntimeModelInputAdapter`](../src/uram/adaptation/RuntimeModelInputAdapter.java) maps model inputs to the configured HTTP headers, path/query parameters and request body; it handles string, number, boolean, object and array conversion. [`RestModelInvoker`](../src/uram/model/RestModelInvoker.java) performs HTTP dispatch, response checking and JSON parsing. It uses configured endpoints and optional session bearer credentials; no endpoint or credential is provided. Marketplace-specific branches were removed.

[`ModelRuntimePipelineServiceImpl`](../src/uram/model/ModelRuntimePipelineServiceImpl.java) retrieves the object by `inputKey`, optionally extracts a dot-separated map path, requires a JSON-object input, and delegates request preparation to the input adapter and invocation to `RestModelInvoker`. It uses the host session's access token when provided through the original request context. It constructs output schema metadata from the registered output declarations, including `exports`, builds a compact summary, and stores the complete response as `MODEL_OUTPUT` for two hours. The result DTO contains the output key, summary, schema and expiry. The output export declarations support subsequent structural matching. No actual professional-model source or project endpoint is included.

### Water network, workflow and visualization

[`WaterGraphRuntimeToolExecutor`](../src/uram/network/WaterGraphRuntimeToolExecutor.java) resolves typed objects within the bound graph and supports object context, graph neighborhoods, paths, reachability, water supply and counts. Exact/name/alias matching and disambiguation are implemented in the source. Certain reachability/neighborhood fallback branches relax query criteria, so the tool is not a proof of strict topological constraint enforcement in every case.

[`BusinessFlowRuntimeToolExecutor`](../src/uram/workflow/BusinessFlowRuntimeToolExecutor.java) exposes contract inspection and execution for registered workflows, resolves a bound workflow by ID or unambiguous name, validates declared required input keys and delegates to the host TinyFlow executor. The resulting object is retained by reference. Workflow definitions and professional computation internals are not disclosed.

[`VisualizationRuntimeToolExecutor`](../src/uram/visualization/VisualizationRuntimeToolExecutor.java) retrieves an object by reference, obtains a compact preview, uses an LLM to determine visualization intent, and delegates plan construction and rendering to the host plan-builder/renderer services. The frontend and renderer implementations are outside the selection.

## Domain agent execution

[`AiAgentSingleEntity`](../src/agent/configuration/AiAgentSingleEntity.java) describes the configured agent and binds identifiers for data, knowledge, models, water network, workflows and policy. [`SingleAgentRuntimeContext`](../src/agent/runtime/SingleAgentRuntimeContext.java) holds the loaded resources and experience context. [`SingleAgentToolProviderFactory`](../src/agent/runtime/SingleAgentToolProviderFactory.java) registers only the six selected category-level tools through the common factory: the five configured categories and the built-in visualization capability. It preserves the original typed bindings, including list-valued knowledge, model and workflow configurations.

[`SingleAgentRuntimeExecutor`](../src/agent/runtime/SingleAgentRuntimeExecutor.java) assembles context from the domain-agent configuration and bound resources, then calls the tool-provider factory. The system prompt chooses configured Skill instructions when present and otherwise uses default platform-level rules. It appends retrieved experience context when available. Normal streaming and blocking paths retain their run lifecycle; voice, scheduling and MCP extensions have been excluded from this review selection. See `prepareRuntime`, `buildSystemPrompt`, `buildSkillOnlySystemPrompt`, `buildDefaultSystemPrompt`, `configureCommonAiService`, and `loadExperienceContext`.

[`AgentRunRecorderImpl`](../src/agent/trace/AgentRunRecorderImpl.java) and [`AgentToolExecutionListener`](../src/agent/trace/AgentToolExecutionListener.java) capture run metadata, ordered tool calls, arguments, result text, success/failure, duration, and use of experience. Redundant calls are flagged among successful invocations sharing the same tool name and top-level-key-sorted parameter JSON, using an MD5 fingerprint; only the first call in each group is nonredundant. Nested key ordering is not recursively normalized. The recorder stores the JSON trace alongside the run record. UI-specific tool-event formatting and scheduled-result persistence are excluded.

## Evaluation

The run-completion listener invokes [`AgentRunEvaluatorServiceImpl`](../src/experience/evaluation/AgentRunEvaluatorServiceImpl.java). [`AgentLlmJudgeServiceImpl`](../src/experience/evaluation/AgentLlmJudgeServiceImpl.java) builds the judge input from the user task, final answer, rendered trace, execution statistics, configured Skill rules, error information and any retrieved experience content. A JSON schema constrains the model response. The rendered trace contains arguments and status information, but the current judge does not append the raw tool result field.

The original [`AgentEvalMetricEnum`](../src/experience/evaluation/AgentEvalMetricEnum.java) specifies these weights:

| Core metric | Weight |
|---|---:|
| Mission Success | 0.25 |
| Workflow Compliance | 0.20 |
| Decision Traceability | 0.25 |
| Risk Identification | 0.15 |
| Decision Reliability | 0.15 |

Scores are normalized to the interval [0, 100], with -1 for missing/inapplicable values; applicable values are rounded to two decimals. The overall score is the weighted sum divided by the sum of applicable weights. If no core metric is applicable, the implementation returns zero. Experience Consistency is separately normalized and does not enter the weighted score. A judge-call or parse failure yields -1 for all dimensions and a fallback rationale.

## Experience formation, retrieval and evolution

[`ExperiencePipelineServiceImpl`](../src/experience/ExperiencePipelineServiceImpl.java) separates new experience formation from the processing of a run that used an existing experience.

- **Formation:** require at least 3 tool calls, SUCCESS run status, and overall score at least 85. Then invoke [`LlmExperienceExtractor`](../src/experience/extraction/LlmExperienceExtractor.java). Only a result with `valuable=true` is stored and indexed. The extractor uses user request, final response, trace, overall score and statistics to produce a task pattern and execution strategy.
- **Representation:** [`ExperienceTaskPatternDTO`](../src/experience/extraction/ExperienceTaskPatternDTO.java) stores the abstract name, intent, target type, result type, semantic tags and attributes. [`ExperienceFactsDTO`](../src/experience/extraction/ExperienceFactsDTO.java) stores capability stages, tool sequence, parameter guidelines, constraints, avoid rules and applicability conditions. The LLM is instructed not to retain task-specific objects, dates or values as reusable principles.
- **Retrieval:** [`ExperienceRecallTextBuilder`](../src/experience/retrieval/ExperienceRecallTextBuilder.java) builds the index text. [`ExperienceEmbeddingServiceImpl`](../src/experience/retrieval/ExperienceEmbeddingServiceImpl.java) calls the host embedding and vector-store services within an agent-specific collection. The ordinary agent runtime queries the original user request with `maxResults=3` and `minScore=0.85`, selects the first returned candidate, loads relational content and injects it into the runtime prompt. It records the experience ID. An additional structured-task-pattern retrieval overload is present but is not the observed ordinary-runtime call path.
- **Evolution:** for an existing, active and unlocked experience, a consistency score of at least 85 is considered successful reuse and preserves the experience. Missing, negative or lower scores enter the LLM evolution decision. The actual gate does not also require a high overall score. [`ExperienceEvolutionServiceImpl`](../src/experience/evolution/ExperienceEvolutionServiceImpl.java) asks whether a deviation arises from external conditions or deficiencies in the experience, and returns a decision and revised structured experience. The pipeline rechecks activation/lock state before storing a new record. The index service activates the new record, deactivates the old one, and removes the old vector, with best-effort compensation on failures. It retains the old relational record.

See [verification](verification.md) for important differences between these current source details and the manuscript description. No experiment-specific values, original traces or policy text are provided.
