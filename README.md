# HydroPilot: core implementation

Selected companion source code for **HydroPilot: An LLM agent platform for orchestrating heterogeneous resources in digital twin water systems**.

HydroPilot organizes existing digital twin capabilities around domain-specific tasks. Its three core mechanisms are unified resource abstraction (URAM), policy-guided domain-agent construction and execution, and evaluation-guided experience adaptation. This repository provides the actual selected Java implementation of these mechanisms for methodological inspection and technical reference.

## Repository scope

The selection contains 76 Java source files, including the common resource interface and factory, all six category-level resource executors, the Redis result-reference implementation, model I/O adaptation and execution, agent configuration and tool binding, run recording, LLM-based evaluation, and experience formation, retrieval and feedback-based evolution. It includes the full set of source types selected for this disclosure from the author's supplied materials, excluding the ordinary web chat entry and unrelated engineering extensions.

The code is organized by research mechanism rather than by production Maven module. Original Java package identifiers are retained to make the implementation traceable. This is a **partial source release, not a standalone executable application**. The repository does not include the full host application or its dependency configuration. No independent build, deployment or experiment-reproduction claim is made.

## Repository guide

| Directory | Contents |
|---|---|
| [`src/uram/`](src/uram/) | Category abstraction and six resource adapters, Redis references, model contracts and structural input adaptation, model invocation pipeline. |
| [`src/agent/`](src/agent/) | Domain-agent configuration, category-level tool registration, policy composition, execution and trace recording. |
| [`src/experience/`](src/experience/) | Execution evaluation, structured experience extraction, semantic retrieval and feedback-based evolution. |
| [`prompts/`](prompts/) | Original automatic evaluation, extraction and evolution prompt text blocks and their source locations. |
| [`docs/`](docs/) | Architecture, implementation notes, paper-to-code mapping, source inventory, host dependencies and verification notes. |

Start with [architecture](docs/architecture.md), [implementation](docs/implementation.md) and [paper-to-code mapping](docs/paper-code-mapping.md). The [source inventory](docs/source-inventory.md) records the original-source provenance and the scope of each selection edit. The [host dependency notes](docs/host-dependencies.md) identify the interfaces with the withheld engineering application. See [verification and limitations](docs/verification.md) for current implementation details requiring author confirmation.

## What is not included

The operational database, actual irrigation Agent Policy, project-specific resource configurations, workflow definitions, live endpoints and credentials, professional hydrological/irrigation model implementations, original experimental tasks, trajectories and numerical data, complete backend/frontend, and deployment configuration are outside the disclosure scope. No examples, synthetic data, mock services, or fabricated experimental results are included.

Generic runtime prompts retain their original Chinese text; English documentation explains their roles. Non-research engineering features were removed from the selected source, and project-specific identifiers in two resource tool descriptions were replaced with neutral placeholders. Scoring rules, thresholds, reference handling and the actual research mechanisms have not been redesigned.

## Verification and availability

The supplied source is a development snapshot; its exact correspondence to the experimental revision of the manuscript has not been established. Java 17 syntax parsing and static source/package consistency checks were performed on the selected files. These checks do not establish compilation or execution of the complete application. Known differences between the current source and manuscript descriptions are recorded in the verification notes.

No software license has been selected or granted in this package. Publication and licensing of the selected source require approval from the appropriate rights holders.
