# Host application dependencies

The source tree is a method-oriented selection of the existing HydroPilot backend. It retains the original package names and production service contracts. It is intentionally not a self-contained Maven or Gradle project: the host application, actual resource implementations, project-specific records and configuration are withheld. No substitute services, stubs, credentials or build descriptors are fabricated.

## Integration boundaries

| Component | Responsibilities outside this collection |
|---|---|
| Domain-agent host | Request/result and event DTOs, LLM provider, chat memory, policy/Skill persistence and resource lookup services. |
| Data resources | Datasource connection and query execution, table/field metadata, graph-assisted table relationships, database dialect and terminology definitions. |
| Knowledge resources | Dataset registration and document ingestion, embedding model, retrieval and QA strategies, vector storage. |
| Professional models | Actual model-service implementations, model registry loading and project-specific endpoint and contract records. |
| Water network | Graph registration, node/relation definitions and actual Neo4j topology data. |
| Workflow and visualization | Workflow definitions and host engine, visualization plan builders and renderers, web event transport and frontend. |
| Evaluation and experience | Relational persistence services, configured inference and embedding models, Milvus-backed vector store and lifecycle configuration. |

The selected Java source uses Spring/Spring Boot services and events, LangChain4j, Lombok, Jackson, Hutool, MyBatis-Plus, Spring Data Redis, Neo4j client, OkHttp, and SQL parsing libraries. Specific dependency versions and full host build metadata were not included in the supplied materials; no guessed version lock or independent installation procedure is provided.

## Explicit host imports

The following index lists internal fully qualified imports not declared among the 76 selected files. It includes some unused imports inherited from the source. Wildcard and same-package references are not exhaustively represented by this static list. It is a dependency boundary aid, not a promise that resolving these imports alone makes the repository runnable.

| Host type | Selected classes referring to it by explicit import |
|---|---|
| `cn.codeluo.swcbs.aigc.constant.AgentOutputMode` | `AgentToolRuntimeContextDTO`, `SingleAgentRuntimeContext`, `SingleAgentRuntimeExecutor` |
| `cn.codeluo.swcbs.aigc.constant.AgentTypeEnum` | `AgentRunRecorderImpl`, `AgentRunRecorderService`, `AgentToolRuntimeContextDTO`, `SingleAgentRuntimeExecutor` |
| `cn.codeluo.swcbs.aigc.constant.EmbedBizTypeEnums` | `ExperienceEmbeddingServiceImpl`, `KnowledgeRuntimeToolExecutor` |
| `cn.codeluo.swcbs.aigc.constant.KnowledgeModeEnums` | `KnowledgeRuntimeToolExecutor` |
| `cn.codeluo.swcbs.aigc.constant.ModelProviderFormatEnums` | `AgentLlmJudgeServiceImpl`, `DatabaseRuntimeToolExecutor`, `ExperienceEvolutionServiceImpl`, `LlmExperienceExtractor`, `VisualizationRuntimeToolExecutor` |
| `cn.codeluo.swcbs.aigc.constant.RuntimeVisualizationType` | `VisualizationRuntimeToolExecutor` |
| `cn.codeluo.swcbs.aigc.constant.WaterGraphNodeType` | `WaterGraphRuntimeToolExecutor` |
| `cn.codeluo.swcbs.aigc.constant.WaterGraphRelationType` | `WaterGraphRuntimeToolExecutor` |
| `cn.codeluo.swcbs.aigc.dto.AiMessageResultDTO` | `AgentToolRuntimeContextDTO`, `BusinessFlowRuntimeToolExecutor`, `KnowledgeRuntimeToolExecutor`, `SingleAgentRuntimeContext`, `VisualizationRuntimeToolExecutor` |
| `cn.codeluo.swcbs.aigc.dto.AiSliceReCallDTO` | `KnowledgeRuntimeToolExecutor` |
| `cn.codeluo.swcbs.aigc.dto.AiSliceReCallRequestDTO` | `KnowledgeRuntimeToolExecutor` |
| `cn.codeluo.swcbs.aigc.dto.BusinessFlowInputDTO` | `BusinessFlowRuntimeToolExecutor` |
| `cn.codeluo.swcbs.aigc.dto.ChatMessageDTO` | `AgentRunRecorderImpl`, `AgentRunRecorderService`, `BusinessFlowRuntimeToolExecutor`, `KnowledgeRuntimeToolExecutor`, `SingleAgentRuntimeContext` |
| `cn.codeluo.swcbs.aigc.entity.AiBusinessLibrary` | `BusinessFlowRuntimeToolExecutor` |
| `cn.codeluo.swcbs.aigc.entity.AiChatRecordEntity` | `DatabaseRuntimeToolExecutor` |
| `cn.codeluo.swcbs.aigc.entity.AiDataEntity` | `DatabaseRuntimeToolExecutor` |
| `cn.codeluo.swcbs.aigc.entity.AiDataFieldEntity` | `DatabaseRuntimeToolExecutor` |
| `cn.codeluo.swcbs.aigc.entity.AiDatasetEntity` | `KnowledgeRuntimeToolExecutor` |
| `cn.codeluo.swcbs.aigc.entity.AiKnowledgeGraphCanvasEntity` | `WaterGraphRuntimeToolExecutor` |
| `cn.codeluo.swcbs.aigc.entity.AiSkillsEntity` | `AgentLlmJudgeServiceImpl`, `AgentRunEvaluatorServiceImpl` |
| `cn.codeluo.swcbs.aigc.mapper.AiDataTableMapper` | `DatabaseRuntimeToolExecutor` |
| `cn.codeluo.swcbs.aigc.mapper.AiSkillsFileMapper` | `SingleAgentRuntimeExecutor` |
| `cn.codeluo.swcbs.aigc.record.VisualizationEncoding` | `VisualizationRuntimeToolExecutor` |
| `cn.codeluo.swcbs.aigc.record.VisualizationIntent` | `VisualizationRuntimeToolExecutor` |
| `cn.codeluo.swcbs.aigc.record.VisualizationPlan` | `VisualizationRuntimeToolExecutor` |
| `cn.codeluo.swcbs.aigc.service.AiAgentExperienceService` | `AgentLlmJudgeServiceImpl`, `ExperienceEmbeddingServiceImpl` |
| `cn.codeluo.swcbs.aigc.service.AiAgentRunService` | `AgentRunRecorderImpl` |
| `cn.codeluo.swcbs.aigc.service.AiAssistantService` | `AgentLlmJudgeServiceImpl`, `VisualizationRuntimeToolExecutor` |
| `cn.codeluo.swcbs.aigc.service.AiModelLibraryService` | `BusinessFlowRuntimeToolExecutor` |
| `cn.codeluo.swcbs.aigc.service.AiSliceService` | `KnowledgeRuntimeToolExecutor` |
| `cn.codeluo.swcbs.aigc.service.EmbeddingStoreService` | `ExperienceEmbeddingServiceImpl`, `KnowledgeRuntimeToolExecutor` |
| `cn.codeluo.swcbs.aigc.support.executor.renderer.RuntimeVisualizationRenderer` | `VisualizationRuntimeToolExecutor` |
| `cn.codeluo.swcbs.aigc.support.executor.renderer.VisualizationPlanBuildContext` | `VisualizationRuntimeToolExecutor` |
| `cn.codeluo.swcbs.aigc.support.executor.renderer.VisualizationPlanBuilder` | `VisualizationRuntimeToolExecutor` |
| `cn.codeluo.swcbs.aigc.support.function.Chat2SqlFunctionCalling` | `DatabaseRuntimeToolExecutor` |
| `cn.codeluo.swcbs.aigc.support.function.FunctionCalling` | `DatabaseRuntimeToolExecutor` |
| `cn.codeluo.swcbs.aigc.support.handler.rag.strategy.UnifiedRagStrategy` | `KnowledgeRuntimeToolExecutor` |
| `cn.codeluo.swcbs.aigc.support.handler.rag.strategy.impl.StandardQuestionAnswerStrategy` | `KnowledgeRuntimeToolExecutor` |
| `cn.codeluo.swcbs.aigc.support.handler.rag.strategy.impl.StandardRetrievalStrategy` | `KnowledgeRuntimeToolExecutor` |
| `cn.codeluo.swcbs.aigc.support.provider.ChatMemoryAdvisorProvider` | `SingleAgentRuntimeExecutor` |
| `cn.codeluo.swcbs.aigc.support.provider.EmbeddingProvider` | `KnowledgeRuntimeToolExecutor` |
| `cn.codeluo.swcbs.aigc.support.provider.ModelProvider` | `AgentLlmJudgeServiceImpl`, `DatabaseRuntimeToolExecutor`, `ExperienceEmbeddingServiceImpl`, `ExperienceEvolutionServiceImpl`, `LlmExperienceExtractor`, `SingleAgentRuntimeExecutor`, `VisualizationRuntimeToolExecutor` |
| `cn.codeluo.swcbs.aigc.support.util.ChatMessageContextHolder` | `KnowledgeRuntimeToolExecutor` |
| `cn.codeluo.swcbs.aigc.support.util.JSONRepairUtil` | `AgentLlmJudgeServiceImpl`, `ExperienceEvolutionServiceImpl`, `LlmExperienceExtractor`, `VisualizationRuntimeToolExecutor` |
| `cn.codeluo.swcbs.aigc.support.util.TinyFlowExecutor` | `BusinessFlowRuntimeToolExecutor` |
| `cn.codeluo.swcbs.common.core.constant.enums.YesNoEnum` | `AgentRunEvaluatorServiceImpl`, `ExperienceEmbeddingServiceImpl`, `ExperiencePipelineServiceImpl`, `KnowledgeRuntimeToolExecutor`, `SingleAgentRuntimeExecutor` |
| `cn.codeluo.swcbs.common.core.util.R` | `DatabaseRuntimeToolExecutor` |

Other directly referenced host types include `SingleAgentRuntimeRequestDTO`, `AgentRuntimeResultDTO`, `DataCapabilityResultDTO`, registered-resource CRUD services and the host assistant interfaces, among others. These are intentionally not fabricated. The actual irrigation deployment, task set and experiment reproduction require additional authorized source, configuration and data.
