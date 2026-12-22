# HydroPilot Experimental Data

This directory provides experimental datasets and representative tool execution trajectories for HydroPilot.

## 1. Experimental Datasets

| File                         | Worksheet       | Description                                                  | Records |
| ---------------------------- | --------------- | ------------------------------------------------------------ | ------- |
| `execution_quality.xlsx`     | Normal          | Normal execution-quality evaluation (30 tasks, three runs per task) | 90      |
| `execution_quality.xlsx`     | Abnormal        | Controlled anomaly evaluation (four anomaly types, three cases per type) | 12      |
| `experience_adaptation.xlsx` | No_Experience   | Execution with experience retrieval disabled (25 tasks, three runs per task) | 75      |
| `experience_adaptation.xlsx` | With_Experience | Execution with experience retrieval enabled (25 tasks, three runs per task) | 75      |

The datasets provide execution-quality scores and runtime statistics used for experimental analysis and figure preparation.

## 2. Field Definitions

| Field                                | Description                                                  |
| ------------------------------------ | ------------------------------------------------------------ |
| `task_id`                            | Experimental task identifier                                 |
| `run_id`                             | Repetition number within a task                              |
| `query` / `question`                 | Original task request                                        |
| `case_id`                            | Controlled anomaly case identifier                           |
| `source_task_id`                     | Associated normal task identifier                            |
| `anomaly_type`                       | Controlled anomaly category                                  |
| `mission_success`                    | Mission Success score                                        |
| `workflow_compliance`                | Workflow Compliance score                                    |
| `decision_traceability`              | Decision Traceability score                                  |
| `risk_identification`                | Risk Identification score                                    |
| `decision_reliability`               | Decision Reliability score                                   |
| `resource_calls` / `tool_call_count` | Number of tool invocations                                   |
| `tool_success_count`                 | Number of successful tool invocations                        |
| `tool_failed_count`                  | Number of failed tool invocations                            |
| `duration_s`                         | Execution duration in milliseconds (original field name retained) |

Evaluation scores range from 0 to 100. A value of -1 indicates a non-applicable or missing score and is excluded from applicable-score averages.

## 3. Representative Tool Execution Trajectories

The `tool_call_examples.json` file provides six representative execution trajectories extracted from HydroPilot runtime records, comprising 27 tool invocations.

The examples cover data inspection and query, knowledge retrieval, professional model invocation, workflow execution, visualization, and multi-resource coordination.

Each trajectory includes:

- Original task request and English translation.
- LLM configuration and invocation statistics.
- Ordered tool invocations and execution actions.
- Input arguments and structured result excerpts.
- Intermediate result references.
- Execution status and duration.

Internal identifiers and resource references are anonymized while preserving their relationships within each trajectory. Status code `2` indicates successful execution in the provided examples.

The `figure_task_id` field associates each trajectory with its corresponding experimental task in the Normal worksheet of `execution_quality.xlsx` at the task level.

The spreadsheets contain the figure-preparation datasets, while the JSON file provides representative execution trajectories from runtime records.
## 4. Structured Experience Example

The `experience_examples.json` file provides an illustrative example of the structured experience representation used in HydroPilot, including task patterns, experience summaries, capability requirements, tool sequences, parameter construction guidelines, execution constraints, avoidance rules, and applicability conditions.
