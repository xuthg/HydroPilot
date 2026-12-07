# Verification and release limitations

## Review checks

- The selection contains 76 unique Java source files, with one public top-level type per file and original package identifiers retained where provided. All 76 files passed a Java compiler front-end syntax-only parse with `--release 17`; it does **not** resolve imports, run annotation processors, verify integration signatures, compile a complete application or test execution behavior.
- The source selection was checked for obvious hard-coded credential patterns, network endpoints, project identifiers and omitted feature branches. This is a limited static review, not a security or intellectual-property audit. Runtime paths may consume credentials and log information in the host application. Package/service names remain for traceability; the author and rights holder must review disclosure before release.
- The three prompt text copies are derived from the supplied Java text blocks. The Java source is authoritative. The actual project Policy, model contracts, operational data, original test traces and numerical experiments were not supplied for disclosure and are not fabricated.
- Source pruning removed scheduled-result handling and voice, MCP loading, marketplace reusable-artifact lookup, UI-specific tool-event formatting and deployment-specific tenant/token context plumbing. Generic model HTTP authorization is still supported by the original invocation code. No replacement platform was built. Removed methods and edited boundaries are described in the source inventory. The new tool provider retains only the six paper resource categories. The two original illustrative resource-tool descriptions use neutral identifiers in place of specific station names. Explicit imports referring to selected classes were checked against their declared packages; no package-name conflict was found.

## Manuscript-to-current-source differences to confirm before publication

| Topic | Manuscript description | Observed supplied implementation |
|---|---|---|
| Experience-formation quality | Section 2.3.2 describes screening based on a mean across five core dimensions and tool count. | `AgentRunEvaluatorServiceImpl.calculateOverall` computes a weighted mean over applicable metrics (0.25/0.20/0.25/0.15/0.15), excluding experience consistency; `shouldLearn` additionally requires successful execution and at least 3 calls, with score >=85. |
| Reuse success | Section 2.3.2 describes retaining experience when both execution quality and Experience Consistency meet criteria. | `ExperiencePipelineServiceImpl.experienceReuseSuccess` checks only consistency >=85. Missing/negative/lower consistency triggers diagnosis when the existing record is active and unlocked. |
| Extraction evidence | Section 2.3.2 says the extraction model receives evaluation rationale. | `LlmExperienceExtractor.buildPrompt` includes the overall score and execution statistics but not `judgeReason`. |
| Evolution evidence | Section 2.3.2 describes evaluation rationale as input to diagnosis. | `ExperienceEvolutionServiceImpl.buildPrompt` includes prior experience JSON, user request, raw trace JSON and overall score, not `judgeReason` or a separately formatted consistency score. |
| Judge evidence | Sections 2.3.1 and 3.2.3 describe execution evidence and policy context. | `AgentLlmJudgeServiceImpl.buildToolCallTrace` omits `trace.getResult()` even though the trace record retains it. The evaluator loads current enabled Skill rules rather than a policy snapshot persisted in the run entity. |
| Model contracts | Sections 2.1 and 3.2.1 describe input/output contracts. | The supplied `ModelRuntimeToolExecutor.inspectContract` returns `input_schema`; its `output_schema` line is commented out. The restored model pipeline retains declared output exports in its output-reference schema. |
| Result references | Section 2.1 describes a generalized reference mechanism. | Several adapters use references; knowledge returns chunks directly and graph/visualization outputs do not all use the same reference-only contract. |

These observations are not a determination that the reported experimental results are incorrect. The exact experimental revision and raw run records have not been verified. Do not change thresholds, scoring, prompts or historical results to disguise a discrepancy. Confirm the version actually used in the paper and revise the prose or release selection as appropriate.

## Additional source limitations retained for faithful review

- The restored Redis implementation retrieves data and metadata using a reference key without checking agent, conversation or task ownership. Those identifiers are metadata only. The selected source is not an access-control boundary.

- The extractor's `normalizeTaskPattern` currently tests `attributes.isObject()` even though the DTO and JSON Schema use an array of name/value objects. An array can therefore be replaced with an empty array. This behavior is retained; confirm it against the experimental revision.
- The evolution prompt instructs the LLM to return `experience=null` if no revision is required, whereas the JSON Schema declares an object for that property. The output schema also does not explicitly request the nested `valuable` flag; the internal DTO defaults it to true. These details are preserved rather than silently fixed.
- The ordinary runtime selects the first vector-search match after requesting a maximum of three with a minimum score of 0.85; no extra reranking is shown. The index update uses best-effort compensating operations, not a cross-store atomic transaction.
- The repeated-call fingerprint sorts top-level argument keys only. It is a heuristic signal, not a guarantee that every repeated semantic operation is recognized.
- The SQL statement check only establishes a SELECT statement at the parser level. It should not be presented as a complete security boundary. Direct model tool selection is scoped by bound resources, while workflow execution receives the host's model list; the source selection is not evidence of comprehensive tenant isolation or authorization.
- Several host services and shared types are deliberately absent, as described in [host dependencies](host-dependencies.md). All 24 previously pending source files have been restored from the original Java archive. No independent compilation, reproducibility or deployment guarantee is made.

## Release checklist

1. The selected 76-file inventory is complete. Review the documented scope cuts and verify any pasted definitions whose package/import declarations were completed from context.
2. Confirm the exact experiment revision, actual evaluation configuration, and any paper/source wording discrepancies. Do not add fabricated examples or results.
3. Review every selected source file and prompt for project confidentiality, third-party obligations, and ownership/authorization; select a license only with the rights holder's approval.
4. Re-run static checks and, if the full authorized host is available, integration checks. Keep the public README accurate about the deliberately non-standalone scope.
