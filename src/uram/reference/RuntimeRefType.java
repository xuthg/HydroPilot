/*
 * Original runtime object types used by the reference store.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.constant;

public enum RuntimeRefType {

    TABLE,
    TIMESERIES,
    JSON,
    MODEL_INPUT,
    MODEL_OUTPUT,
    BUSINESS_FLOW_OUTPUT,
    KNOWLEDGE_RESULT,
    GRAPH_RESULT
}
