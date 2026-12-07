# Prompt index

The Java source is canonical. The three `.txt` files here are read-only copies of the supplied automatic runtime text blocks, in the original Chinese, retaining `%s` placeholders. They are not project-specific Agent Policies or newly authored example prompts. Java constructs runtime substitutions and JSON schemas in the corresponding methods. The source selection does not redistribute the actual irrigation-management Policy, user queries, tool results or historical experience records.

| Prompt | Text copy | Source method |
|---|---|---|
| Execution quality evaluation | [execution-quality-evaluation.txt](execution-quality-evaluation.txt) | [AgentLlmJudgeServiceImpl.buildJudgePrompt](../src/experience/evaluation/AgentLlmJudgeServiceImpl.java) |
| Experience extraction | [experience-extraction.txt](experience-extraction.txt) | [LlmExperienceExtractor.buildPrompt](../src/experience/extraction/LlmExperienceExtractor.java) |
| Experience evolution | [experience-evolution.txt](experience-evolution.txt) | [ExperienceEvolutionServiceImpl.buildPrompt](../src/experience/evolution/ExperienceEvolutionServiceImpl.java) |

Domain-agent policy composition is dynamic: see [`SingleAgentRuntimeExecutor`](../src/agent/runtime/SingleAgentRuntimeExecutor.java), particularly `buildSystemPrompt`, `buildSkillOnlySystemPrompt`, `buildDefaultSystemPrompt`, `appendExperienceContext` and `buildExperienceContext`. The configured domain-specific Skill text is loaded from the host and is not part of this collection. The manual evaluation variant (`judgeManual`) is preserved in the same judge implementation because its role in the offline experiments has not been verified; it is not represented by the automatic judge text copy. Resource tool descriptions and input schemas remain embedded in the corresponding six resource executors; they are not duplicated here. Non-paper voice and marketplace-related prompt clauses were removed together with those branches; no core evaluation, extraction, or evolution prompts were translated or substituted.
