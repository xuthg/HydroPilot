# HydroPilot

HydroPilot is an LLM-based agent platform for orchestrating heterogeneous resources in digital twin water systems. It enables domain agents to organize and invoke existing data, knowledge, professional models, water networks, workflows, and visualization capabilities according to operational task requirements.

## Core Features

### Unified Resource Abstraction

The Unified Resource Abstraction Model (URAM) provides consistent representation, invocation, and result transfer mechanisms for heterogeneous digital twin resources through semantic descriptions, input/output contracts, execution adapters, and result references.

### Policy-Guided Domain Agent Construction

Domain agents are constructed through Agent Policy and resource binding. This mechanism supports task-oriented resource selection, execution planning, and coordinated invocation of domain-specific capabilities.

### Evaluation-Guided Experience Adaptation

A multidimensional execution quality evaluation mechanism supports the extraction of reusable execution strategies from qualified historical runs. Experience retrieval, reuse, and feedback-based adaptation provide guidance for subsequent tasks.

## Repository Structure

| Directory | Description |
|---|---|
| `src/uram/` | Unified resource abstraction, resource executors, result references, model contracts, and data adaptation. |
| `src/agent/` | Domain agent configuration, resource binding, policy composition, runtime execution, and execution tracing. |
| `src/experience/` | Execution quality evaluation, experience extraction, semantic retrieval, and feedback-based adaptation. |
| `prompts/` | Prompt templates for execution evaluation, experience extraction, and experience evolution. |
| `docs/` | Software architecture, implementation mechanisms, source code organization, and technical documentation. |

## Technology Stack

- Java 17
- Spring Boot
- LangChain4j
- MySQL
- Redis
- Neo4j
- Milvus

## Documentation

The `docs/` directory provides technical documentation covering the platform architecture, resource abstraction, domain agent execution, experience adaptation, and source code organization.

## Software Availability

This repository provides selected core Java implementations and technical documentation of HydroPilot for research and technical reference. The source modules are designed for integration with the corresponding host platform services.
