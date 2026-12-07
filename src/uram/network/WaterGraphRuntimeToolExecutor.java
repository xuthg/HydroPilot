/*
 * Category-level water-network tool: resolves graph objects and performs topology, neighborhood, path, and supply queries.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.support.executor;

import cn.codeluo.swcbs.aigc.constant.AiToolType;
import cn.codeluo.swcbs.aigc.constant.RuntimeRefType;
import cn.codeluo.swcbs.aigc.constant.WaterGraphNodeType;
import cn.codeluo.swcbs.aigc.constant.WaterGraphRelationType;
import cn.codeluo.swcbs.aigc.dto.RuntimeRefDTO;
import cn.codeluo.swcbs.aigc.entity.AiKnowledgeGraphCanvasEntity;
import cn.codeluo.swcbs.aigc.service.RuntimeRefStoreService;
import cn.codeluo.swcbs.aigc.support.util.TransformUtils;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.model.chat.request.json.JsonObjectSchema;
import dev.langchain4j.service.tool.ToolExecutor;
import lombok.RequiredArgsConstructor;
import org.neo4j.driver.types.Node;
import org.neo4j.driver.types.Path;
import org.neo4j.driver.types.Relationship;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.neo4j.core.Neo4jClient;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Component
@RequiredArgsConstructor
public class WaterGraphRuntimeToolExecutor
        implements AiRuntimeToolExecutor<AiKnowledgeGraphCanvasEntity> {

    @Qualifier("waterGraphNeo4jClient")
    private final Neo4jClient waterGraphNeo4jClient;

    private final ObjectMapper objectMapper;

    private final RuntimeRefStoreService runtimeRefStoreService;

    private static final int PATH_MAX_HOPS = 30;

    @Override
    public AiToolType type() {
        return AiToolType.GRAPH;
    }

    @Override
    public List<RuntimeToolDefinition> buildTools(AiKnowledgeGraphCanvasEntity graph,
                                                  SingleAgentRuntimeContext context) {
        if (graph == null || graph.getId() == null) {
            return List.of();
        }

        return List.of(waterGraphRuntime(graph, context));
    }

    private RuntimeToolDefinition waterGraphRuntime(AiKnowledgeGraphCanvasEntity graph
            ,SingleAgentRuntimeContext context) {
        JsonObjectSchema schema = JsonObjectSchema.builder()
                .addStringProperty("action", """
                        通用水网图查询动作：
                        find_node = 根据名称/编码查找节点；
                        node_context = 查询节点一跳直接关系；
                        neighborhood = 查询节点指定方向的一跳邻域；
                        path_between = 查询两个节点之间路径；
                        reachable = 查询从节点出发沿指定关系可达的节点；
                        supplies_to = 查询主要枢纽（如泵站、水厂）的外部实际供水去向（自动穿透内部细节节点）；
                        count_by_type = 对查询结果按节点类型统计。
                        """)
                .addStringProperty("question", "用户原始问题，原样传入")
                .addStringProperty("start", "主体/起点节点名称或编码")
                .addStringProperty("end", "终点节点名称或编码，仅 path_between 使用")
                .addStringProperty("direction", "方向：in/out/both。in=来源/上游/进水侧，out=去向/下游/供水/影响侧，both=双向")
                .addStringProperty("target_node_types", "可选，目标节点类型JSON数组，必须来自节点类型枚举，例如 [\"Pump\",\"Sensor\",\"Terminal\"],不确定时不要填")
                .addStringProperty("relation_types", "可选，关系类型JSON数组，必须来自关系类型枚举，例如 [\"FLOWS_TO\",\"HAS_PART\"],不确定时不要填")
                .required("action", "question")
                .build();

        ToolSpecification specification = ToolSpecification.builder()
                .name("water_graph_runtime")
                .description(buildWaterGraphDescription(graph))
                .parameters(schema)
                .build();

        ToolExecutor executor = (request, memoryId) -> {
            try {
                Map<String, Object> args = TransformUtils.parseArgs(request.arguments());
                args.put("graph_id", graph.getId());

                String action = Objects.toString(args.get("action"), null);

                return switch (action) {
                    case "find_node" -> findNode(args, context);
                    case "node_context" -> nodeContext(args, context);
                    case "neighborhood" -> neighborhood(args, context);
                    case "path_between" -> pathBetween(args, context);
                    case "reachable" -> reachable(args, context);
                    case "supplies_to" -> suppliesTo(args, context);
                    case "count_by_type" -> countByType(args, context);
                    default -> throw new IllegalArgumentException("不支持的水网图动作：" + action);
                };

            } catch (Exception e) {
                throw new RuntimeException("执行失败：" + e.getMessage());
            }
        };

        return new RuntimeToolDefinition(specification, executor);
    }

    private String buildWaterGraphDescription(AiKnowledgeGraphCanvasEntity graph) {
        String nodeTypes = Arrays.stream(WaterGraphNodeType.values())
                .map(t -> t.getCode() + "(" + t.getName() + ")")
                .collect(Collectors.joining("、"));

        String relationTypes = WaterGraphRelationType.formatForPrompt();

        return """
                水网关系运行时工具，用于查询当前智能体绑定水网中的节点、关系、路径、上下游、影响范围和类型统计。

                当前绑定水网：
                - 名称：%s
                - 说明：%s

                本工具是通用图查询工具，不是固定问答工具。

                action选择与语义化智能指南（请根据用户问题意图智能选择最匹配的动作，不要生硬堆叠规则）：
                - find_node：【模糊查找/确认】节点名称模糊、简写、不确定或可能重名时使用，用来锁定真实的节点。
                - node_context：【单节点一跳关联属性】查询单个节点直接相连的 1 跳非物理流向关系（如设备的直接管理部门、某仪表的安装位置等属性关联）。
                - neighborhood：【单节点一跳局部物理拓扑】查询某个物理节点直接进水、出水（1跳内）的直接相邻节点，适用于探寻与其直接相接的物理管网拓扑。
                - path_between：【双节点路径与连通性通道】当用户问题中显式或隐式同时提到了两个不同的节点（如“A到B的路径”、“A和B之间经过什么”、“A是否能供水给B”），需要分析两者在水网中的连接路径时，应当智能选择此动作，并同时填入 start 和 end 字段。
                - reachable：【单节点多跳整体影响范围/源头溯源】以某个节点为核心，沿着关系链做多跳传导分析。适用于分析“某闸阀关断后下游会影响哪些设备”或者“某末端的进水源头长距离可以追溯到哪里”。
                - supplies_to：【主要枢纽的外部实际供水去向】当用户查询“某泵站/某水厂的水供到哪里了”或“某主要水源/枢纽的供水范围”时，由于此类枢纽节点在图谱中属于 Area (区域) 或包含了复杂的内部结构（如内部的水泵、阀门、前池等内部子节点），直接查询下游会查询到各种内部设备节点（如前池、进水阀等微观节点），因此必须智能选择此动作。此动作会自动穿透这些内部子节点细节，获取其外部的蓄水池、高位水池或用水末端等真实供水目的地。
                - count_by_type：【按类型统计】对查询结果中的节点按节点类型进行数量统计。

                direction规则：
                - in：来源、上游、进水侧。
                - out：去向、下游、供水、影响侧。
                - both：双向关系。

                target_node_types：
                - 只用于过滤返回节点类型。
                - 必须来自节点类型枚举。
                - 不确定时可以不填。

                relation_types：
                - 用于限定查询走哪些边。
                - 必须来自关系类型枚举。
                - 问供水、来源、去向、路径、影响时，通常使用 FLOWS_TO。
                - 问设备组成、泵站有哪些设备时，通常使用 HAS_PART。
                - 问测点/设备安装位置时，通常使用 INSTALLED_ON。
                - 问管理部门、管理单位时，通常使用 MANAGED_BY。
                - 问控制关系时，通常使用 CONTROLS。
                - CONNECTED_TO 仅表示一般物理连接，不表达供水方向。
                - 不确定时可以不填，由工具根据 action 自动选择默认关系。

                可用节点类型：
                %s

                可用关系类型：
                %s

                使用原则：
                - 不要编造水网关系。
                - 能用 start 表达主体节点时，不要拆成多个字段。
                - 如果用户问题中已经有较明确节点名称，可以直接根据问题所表达的具体意图智能选择 node_context、neighborhood、reachable、path_between 或 supplies_to。
                - path_between 才需要 end。
                - 判断关系时不仅看节点，也要结合边的 type 和边属性。
                - target_node_types 和 relation_types 是查询约束，不是必须参数；用户表达模糊时可以不填。
                - 返回 nodes、edges、relations 后，可继续用于数据查询、模型计算或可视化展示。
                """.formatted(
                StrUtil.blankToDefault(graph.getGraphName(), String.valueOf(graph.getId())),
                StrUtil.blankToDefault(graph.getRemark(), "无"),
                nodeTypes,
                relationTypes
        );
    }

    private String findNode(Map<String, Object> args,
                            SingleAgentRuntimeContext context) throws JsonProcessingException {
        Long graphId = graphId(args);
        String start = requiredStart(args);
        List<String> targetNodeTypes = parseTargetNodeTypes(args);

        List<NodeCandidate> candidates = findNodeCandidates(graphId, start, targetNodeTypes, 20);

        List<Map<String, Object>> nodes = candidates.stream()
                .map(this::candidateToMap)
                .toList();

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("matched_count", nodes.size());

        Map<String, Object> graphData = new LinkedHashMap<>();
        graphData.put("action", "find_node");
        graphData.put("query", start);
        graphData.put("target_node_types", targetNodeTypes);
        graphData.put("nodes", nodes);
        graphData.put("summary", summary);

        RuntimeRefDTO ref = saveGraphResult(context, "find_node", graphData, summary);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("status", "success");
        result.put("tool", "water_graph_runtime");
        result.put("action", "find_node");
        result.put("query", start);
        result.put("target_node_types", targetNodeTypes);
        result.put("matched_count", nodes.size());
        result.put("nodes", nodes);
        result.put("summary", summary);
        result.put("graph_key", ref.getRefKey());

        return objectMapper.writeValueAsString(result);
    }

    private GraphResult fetchPathsWithFallback(String primaryCypher,
                                               Map<String, Object> params,
                                               boolean allowFallback) {
        GraphResult graph = fetchPathsAsGraph(primaryCypher, params);

        if (CollUtil.isNotEmpty(graph.nodes()) || !allowFallback) {
            return graph;
        }

        Object graphId = params.get("graphId");

        String fallbackCypher = """
            MATCH (n)
            WHERE n.id = $nodeId AND n.graph_id = $graphId
            MATCH p = (n)-[*1..20]-(m)
            WHERE ALL(x IN nodes(p) WHERE x.graph_id = $graphId)
            RETURN p
            LIMIT 300
            """;

        return fetchPathsAsGraph(fallbackCypher, params);
    }

    private List<Map<String, Object>> fallbackFilterRelations(List<Map<String, Object>> relations,
                                                              List<String> targetNodeTypes) {
        if (CollUtil.isEmpty(targetNodeTypes)) {
            return relations;
        }

        List<Map<String, Object>> filtered = relations.stream()
                .filter(row -> matchTargetTypes((Map<String, Object>) row.get("target"), targetNodeTypes))
                .toList();

        return CollUtil.isNotEmpty(filtered) ? filtered : relations;
    }

    private String nodeContext(Map<String, Object> args,
                               SingleAgentRuntimeContext context) throws JsonProcessingException {
        ResolvedNode center = resolveSingle(args);
        Long graphId = graphId(args);
        List<String> targetNodeTypes = parseTargetNodeTypes(args);
        List<String> relationTypes = parseRelationTypes(args, "node_context");

        String relPattern = relationPattern(relationTypes, false);

        String cypher = """
        MATCH (n)
        WHERE n.id = $nodeId AND n.graph_id = $graphId
        MATCH (n)-%s-(m)
        WHERE m.graph_id = $graphId
        RETURN n, r, m, startNode(r) = n AS outgoing
        LIMIT 500
        """.formatted(relPattern);

        List<Map<String, Object>> relations = waterGraphNeo4jClient.query(cypher)
                .bindAll(params("nodeId", center.id(), "graphId", graphId))
                .fetch()
                .all()
                .stream()
                .map(this::toRelationRow)
                .filter(row -> matchTargetTypes((Map<String, Object>) row.get("target"), targetNodeTypes))
                .toList();

        Map<String, Object> summary = summarizeRelations(relations);

        Map<String, Object> graphData = new LinkedHashMap<>();
        graphData.put("action", "node_context");
        graphData.put("query_mode", "relation");
        graphData.put("center_node", center.node());
        graphData.put("relation_types", relationTypes);
        graphData.put("relations", relations);
        graphData.put("summary", summary);

        RuntimeRefDTO ref = saveGraphResult(context, "node_context", graphData, summary);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("status", "success");
        result.put("tool", "water_graph_runtime");
        result.put("action", "node_context");
        result.put("query_mode", "relation");
        result.put("center_node", center.node());
        result.put("relation_types", relationTypes);
        result.put("relation_count", relations.size());
        result.put("relations", relations);
        result.put("summary", summary);
        result.put("graph_key", ref.getRefKey());

        return objectMapper.writeValueAsString(result);
    }

    private RuntimeRefDTO saveGraphResult(
            SingleAgentRuntimeContext context,
            String action,
            Map<String, Object> graphData,
            Map<String, Object> summary) {

        Map<String, Object> schema = new LinkedHashMap<>();

        schema.put("type", "water_graph_result");
        schema.put("action", action);

        return runtimeRefStoreService.saveJson(
                RuntimeRefType.GRAPH_RESULT,
                graphData,
                schema,
                summary,
                RuntimeRefSaveContext.builder()
                        .agentId(String.valueOf(context.getAgent().getSingleAgentId()))
                        .conversationId(context.getChatMessage().getConversationId())
                        .build(),
                Duration.ofHours(2)
        );
    }

    private String neighborhood(Map<String, Object> args,
                                SingleAgentRuntimeContext context) throws JsonProcessingException {
        ResolvedNode center = resolveSingle(args);
        Long graphId = graphId(args);
        String direction = direction(args);
        List<String> targetNodeTypes = parseTargetNodeTypes(args);
        List<String> relationTypes = parseRelationTypes(args, "neighborhood");

        String relPattern = relationPattern(relationTypes, false);

        String pattern = switch (direction) {
            case "in" -> "MATCH (m)-" + relPattern + "->(n)";
            case "out" -> "MATCH (n)-" + relPattern + "->(m)";
            default -> "MATCH (n)-" + relPattern + "-(m)";
        };

        String cypher = """
            MATCH (n)
            WHERE n.id = $nodeId AND n.graph_id = $graphId
            %s
            WHERE m.graph_id = $graphId
            RETURN n, r, m, startNode(r) = n AS outgoing
            LIMIT 500
            """.formatted(pattern);

        List<Map<String, Object>> relations = waterGraphNeo4jClient.query(cypher)
                .bindAll(params("nodeId", center.id(), "graphId", graphId))
                .fetch()
                .all()
                .stream()
                .map(this::toRelationRow)
                .toList();

        relations = fallbackFilterRelations(relations, targetNodeTypes);

        Map<String, Object> summary = summarizeRelations(relations);

        Map<String, Object> graphData = new LinkedHashMap<>();
        graphData.put("action", "neighborhood");
        graphData.put("direction", direction);
        graphData.put("relation_types", relationTypes);
        graphData.put("center_node", center.node());
        graphData.put("relations", relations);
        graphData.put("summary", summary);

        RuntimeRefDTO ref = saveGraphResult(context, "neighborhood", graphData, summary);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("status", "success");
        result.put("tool", "water_graph_runtime");
        result.put("action", "neighborhood");
        result.put("direction", direction);
        result.put("relation_types", relationTypes);
        result.put("center_node", center.node());
        result.put("relations", relations);
        result.put("summary", summary);
        result.put("graph_key", ref.getRefKey());

        return objectMapper.writeValueAsString(result);
    }

    private String pathBetween(Map<String, Object> args,
                               SingleAgentRuntimeContext context) throws JsonProcessingException {
        ResolvedNode start = resolveSingle(args);

        String endText = Objects.toString(args.get("end"), null);
        if (StrUtil.isBlank(endText)) {
            throw new IllegalArgumentException("path_between动作必须提供end");
        }

        Map<String, Object> endArgs = new LinkedHashMap<>(args);
        endArgs.put("start", endText);
        ResolvedNode end = resolveSingle(endArgs);

        Long graphId = graphId(args);
        String direction = direction(args);
        List<String> relationTypes = parseRelationTypes(args, "path_between");
        String relPattern = relationPattern(relationTypes, true);

        String cypher = switch (direction) {
            case "out" -> """
                MATCH p = shortestPath((a)-%s->(b))
                WHERE a.id = $startId
                  AND b.id = $endId
                  AND a.graph_id = $graphId
                  AND b.graph_id = $graphId
                  AND ALL(x IN nodes(p) WHERE x.graph_id = $graphId)
                RETURN p
                LIMIT 1
                """.formatted(relPattern);
            case "in" -> """
                MATCH p = shortestPath((a)<-%s-(b))
                WHERE a.id = $startId
                  AND b.id = $endId
                  AND a.graph_id = $graphId
                  AND b.graph_id = $graphId
                  AND ALL(x IN nodes(p) WHERE x.graph_id = $graphId)
                RETURN p
                LIMIT 1
                """.formatted(relPattern);
            default -> """
                MATCH p = shortestPath((a)-%s-(b))
                WHERE a.id = $startId
                  AND b.id = $endId
                  AND a.graph_id = $graphId
                  AND b.graph_id = $graphId
                  AND ALL(x IN nodes(p) WHERE x.graph_id = $graphId)
                RETURN p
                LIMIT 1
                """.formatted(relPattern);
        };

        GraphResult graph = fetchPathsAsGraph(cypher, params(
"startId", start.id(),
"endId", end.id(),
"graphId", graphId
        ));

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("reachable", CollUtil.isNotEmpty(graph.edges()));
        summary.put("node_count", graph.nodes().size());
        summary.put("edge_count", graph.edges().size());

        Map<String, Object> graphData = new LinkedHashMap<>();
        graphData.put("action", "path_between");
        graphData.put("direction", direction);
        graphData.put("relation_types", relationTypes);
        graphData.put("start_node", start.node());
        graphData.put("end_node", end.node());
        graphData.put("reachable", CollUtil.isNotEmpty(graph.edges()));
        graphData.put("nodes", graph.nodes());
        graphData.put("edges", graph.edges());
        graphData.put("summary", summary);

        RuntimeRefDTO ref = saveGraphResult(context, "path_between", graphData, summary);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("status", "success");
        result.put("tool", "water_graph_runtime");
        result.put("action", "path_between");
        result.put("direction", direction);
        result.put("relation_types", relationTypes);
        result.put("start_node", start.node());
        result.put("end_node", end.node());
        result.put("reachable", CollUtil.isNotEmpty(graph.edges()));
        result.put("nodes", graph.nodes());
        result.put("edges", graph.edges());
        result.put("summary", summary);
        result.put("graph_key", ref.getRefKey());

        return objectMapper.writeValueAsString(result);
    }

    private String reachable(Map<String, Object> args,
                             SingleAgentRuntimeContext context) throws JsonProcessingException {
        ResolvedNode start = resolveSingle(args);
        Long graphId = graphId(args);
        String direction = direction(args);
        List<String> targetNodeTypes = parseTargetNodeTypes(args);
        List<String> relationTypes = parseRelationTypes(args, "reachable");
        String relPattern = relationPattern(relationTypes, true);

        String pattern = switch (direction) {
            case "in" -> "MATCH p = (m)-" + relPattern + "->(n)";
            case "both" -> "MATCH p = (n)-" + relPattern + "-(m)";
            default -> "MATCH p = (n)-" + relPattern + "->(m)";
        };

        String cypher = """
                MATCH (n)
                WHERE n.id = $nodeId AND n.graph_id = $graphId
                %s
                WHERE ALL(x IN nodes(p) WHERE x.graph_id = $graphId)
                RETURN p
                LIMIT 300
                """.formatted(pattern);

        GraphResult graph = fetchPathsWithFallback(
                cypher,
                params("nodeId", start.id(), "graphId", graphId),
                CollUtil.isNotEmpty(relationTypes)
        );

        List<Map<String, Object>> allNodes = graph.nodes().stream()
                .filter(n -> !Objects.equals(n.get("id"), start.id()))
                .toList();

        List<Map<String, Object>> nodes = allNodes.stream()
                .filter(n -> matchTargetTypes(n, targetNodeTypes))
                .toList();

        if (CollUtil.isEmpty(nodes) && CollUtil.isNotEmpty(targetNodeTypes)) {
            nodes = allNodes;
        }

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("node_count", nodes.size());
        summary.put("edge_count", graph.edges().size());

        Map<String, Object> graphData = new LinkedHashMap<>();
        graphData.put("action", "reachable");
        graphData.put("direction", direction);
        graphData.put("relation_types", relationTypes);
        graphData.put("start_node", start.node());
        graphData.put("nodes", nodes);
        graphData.put("edges", graph.edges());
        graphData.put("summary", summary);

        RuntimeRefDTO ref = saveGraphResult(
                context,
"reachable",
                graphData,
                summary
        );

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("status", "success");
        result.put("tool", "water_graph_runtime");
        result.put("action", "reachable");
        result.put("direction", direction);
        result.put("relation_types", relationTypes);
        result.put("start_node", start.node());
        result.put("nodes", nodes);
        result.put("edges", graph.edges());
        result.put("summary", summary);
        result.put("graph_key", ref.getRefKey());

        return objectMapper.writeValueAsString(result);
    }

    private String countByType(Map<String, Object> args,
                               SingleAgentRuntimeContext context) throws JsonProcessingException {
        ResolvedNode start = resolveSingle(args);
        Long graphId = graphId(args);
        String direction = direction(args);

        List<String> targetNodeTypes = parseTargetNodeTypes(args);
        if (CollUtil.isEmpty(targetNodeTypes)) {
            throw new IllegalArgumentException("count_by_type动作必须提供target_node_types");
        }

        List<String> relationTypes = parseRelationTypes(args, "count_by_type");
        String relPattern = relationPattern(relationTypes, true);

        String pattern = switch (direction) {
            case "in" -> "MATCH p = (m)-" + relPattern + "->(n)";
            case "both" -> "MATCH p = (n)-" + relPattern + "-(m)";
            default -> "MATCH p = (n)-" + relPattern + "->(m)";
        };

        String cypher = """
            MATCH (n)
            WHERE n.id = $nodeId AND n.graph_id = $graphId
            %s
            WHERE ALL(x IN nodes(p) WHERE x.graph_id = $graphId)
            RETURN DISTINCT m AS node
            """.formatted(pattern);

        List<Map<String, Object>> nodes = waterGraphNeo4jClient.query(cypher)
                .bindAll(params("nodeId", start.id(), "graphId", graphId))
                .fetch()
                .all()
                .stream()
                .map(row -> toNodeMap(row.get("node")))
                .filter(n -> matchTargetTypes(n, targetNodeTypes))
                .toList();

        Map<String, Long> countMap = nodes.stream()
                .map(n -> Objects.toString(n.get("type"), "UNKNOWN"))
                .filter(targetNodeTypes::contains)
                .collect(Collectors.groupingBy(
                        x -> x,
                        LinkedHashMap::new,
                        Collectors.counting()
                ));

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("total", nodes.size());
        summary.put("counts", countMap);

        Map<String, Object> graphData = new LinkedHashMap<>();
        graphData.put("action", "count_by_type");
        graphData.put("direction", direction);
        graphData.put("relation_types", relationTypes);
        graphData.put("start_node", start.node());
        graphData.put("counts", countMap);
        graphData.put("total", nodes.size());
        graphData.put("nodes", nodes);
        graphData.put("summary", summary);

        RuntimeRefDTO ref = saveGraphResult(context, "count_by_type", graphData, summary);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("status", "success");
        result.put("tool", "water_graph_runtime");
        result.put("action", "count_by_type");
        result.put("direction", direction);
        result.put("relation_types", relationTypes);
        result.put("start_node", start.node());
        result.put("counts", countMap);
        result.put("total", nodes.size());
        result.put("nodes", nodes);
        result.put("summary", summary);
        result.put("graph_key", ref.getRefKey());

        return objectMapper.writeValueAsString(result);
    }

    private ResolvedNode resolveSingle(Map<String, Object> args) {

        Long graphId = graphId(args);

        String start = requiredStart(args);

        List<NodeCandidate> candidates =
                findNodeCandidates(graphId, start, List.of(), 10);

        if (CollUtil.isEmpty(candidates)) {
            throw new IllegalArgumentException("未找到水网节点：" + start);
        }

        NodeCandidate best = candidates.get(0);

        List<NodeCandidate> sameBest = candidates.stream()
                .filter(c -> Objects.equals(c.score(), best.score()))
                .toList();

        if (sameBest.size() > 1) {

            List<Map<String, Object>> candidatesData =
                    sameBest.stream()
                            .map(this::candidateToMap)
                            .toList();

            throw new IllegalArgumentException(
"节点不唯一，请补充更准确名称或编码。候选节点："
                            + candidatesData
            );
        }

        return new ResolvedNode(best.id(), best.node());
    }

    private List<NodeCandidate> findNodeCandidates(Long graphId,
                                                   String keyword,
                                                   List<String> targetTypes,
                                                   int limit) {

        if (StrUtil.isBlank(keyword)) {
            return List.of();
        }

        String cypher = """
            MATCH (n)
            WHERE n.graph_id = $graphId
              AND (
                n.id = $keyword
                OR n.name = $keyword
                OR $keyword IN coalesce(n.alias, [])
                OR n.name CONTAINS $keyword
                OR any(a IN coalesce(n.alias, []) WHERE a CONTAINS $keyword)
                OR $keyword CONTAINS n.name
              )

            WITH n,
                 CASE
                   WHEN n.id = $keyword THEN 100
                   WHEN n.name = $keyword THEN 90
                   WHEN $keyword IN coalesce(n.alias, []) THEN 85
                   WHEN n.name CONTAINS $keyword THEN 70
                   WHEN $keyword CONTAINS n.name THEN 65
                   WHEN any(a IN coalesce(n.alias, []) WHERE a CONTAINS $keyword) THEN 60
                   ELSE 10
                 END AS score,

                 CASE
                   WHEN n.id = $keyword THEN 'id_exact'
                   WHEN n.name = $keyword THEN 'name_exact'
                   WHEN $keyword IN coalesce(n.alias, []) THEN 'alias_exact'
                   WHEN n.name CONTAINS $keyword THEN 'name_contains'
                   WHEN $keyword CONTAINS n.name THEN 'keyword_contains_name'
                   WHEN any(a IN coalesce(n.alias, []) WHERE a CONTAINS $keyword) THEN 'alias_contains'
                   ELSE 'weak'
                 END AS match_type

            RETURN n, score, match_type
            ORDER BY score DESC
            LIMIT %d
            """.formatted(limit);

        return waterGraphNeo4jClient.query(cypher)
                .bindAll(params("graphId", graphId, "keyword", keyword))
                .fetch()
                .all()
                .stream()
                .map(row -> {
                    Map<String, Object> node = toNodeMap(row.get("n"));
                    Integer score = intValue(row.get("score"));
                    String matchType = Objects.toString(row.get("match_type"), "");
                    String id = Objects.toString(node.get("id"), null);
                    return new NodeCandidate(id, node, score, matchType);
                })
                .filter(c -> matchTargetTypes(c.node(), targetTypes))
                .toList();
    }

    private Integer intValue(Object value) {
        if (value == null) {
            return 0;
        }

        if (value instanceof Number number) {
            return number.intValue();
        }

        return Integer.parseInt(String.valueOf(value));
    }

    private List<String> parseTargetNodeTypes(Map<String, Object> args) {
        Object raw = args.get("target_node_types");
        List<String> input = parseStringListQuietly(raw);

        if (raw != null && CollUtil.isNotEmpty(input)) {
            List<String> illegal = input.stream()
                    .filter(t -> !WaterGraphNodeType.contains(t))
                    .toList();

            if (CollUtil.isNotEmpty(illegal)) {
                throw new IllegalArgumentException("非法target_node_types：" + illegal
                        + "，可用类型：" + WaterGraphNodeType.codes());
            }
        }

        return input.stream()
                .filter(WaterGraphNodeType::contains)
                .toList();
    }

    private List<String> parseRelationTypes(Map<String, Object> args, String action) {
        Object raw = args.get("relation_types");
        List<String> input = parseStringListQuietly(raw);

        if (raw != null && CollUtil.isNotEmpty(input)) {
            List<String> illegal = input.stream()
                    .filter(t -> !WaterGraphRelationType.contains(t))
                    .toList();

            if (CollUtil.isNotEmpty(illegal)) {
                throw new IllegalArgumentException("非法relation_types：" + illegal
                        + "，可用类型：" + WaterGraphRelationType.codes());
            }
        }

        List<String> legal = input.stream()
                .filter(WaterGraphRelationType::contains)
                .toList();

        if (CollUtil.isNotEmpty(legal)) {
            return legal;
        }

        return defaultRelationTypes(action);
    }

    private List<String> defaultRelationTypes(String action) {
        return switch (action) {

            case "path_between", "reachable" ->
                    WaterGraphRelationType.traversableCodes();
            default ->
                    List.of();
        };
    }

    private String relationPattern(List<String> relationTypes,
                                   boolean variableLength) {

        if (CollUtil.isEmpty(relationTypes)) {
            return variableLength
                    ? "[*1.." + PATH_MAX_HOPS + "]"
                    : "[r]";
        }

        String types = relationTypes.stream()
                .map(t -> "`" + t.replace("`", "") + "`")
                .collect(Collectors.joining("|"));

        return variableLength
                ? "[:" + types + "*1.." + PATH_MAX_HOPS + "]"
                : "[r:" + types + "]";
    }

    private Map<String, Object> candidateToMap(NodeCandidate candidate) {
        Map<String, Object> map = new LinkedHashMap<>(candidate.node());
        map.put("match_score", candidate.score());
        map.put("match_type", candidate.matchType());
        return map;
    }

    private GraphResult fetchPathsAsGraph(String cypher, Map<String, Object> params) {
        Collection<Map<String, Object>> rows = waterGraphNeo4jClient.query(cypher)
                .bindAll(params)
                .fetch()
                .all();

        Map<String, Map<String, Object>> nodes = new LinkedHashMap<>();
        Map<String, Map<String, Object>> edges = new LinkedHashMap<>();

        for (Map<String, Object> row : rows) {
            Object p = row.get("p");
            if (!(p instanceof Path path)) {
                continue;
            }

            Map<Long, String> neo4jIdToBizId = new HashMap<>();

            for (Node node : path.nodes()) {
                Map<String, Object> nodeMap = toNodeMap(node);
                String nodeId = Objects.toString(nodeMap.get("id"), null);

                if (StrUtil.isNotBlank(nodeId)) {
                    nodes.put(nodeId, nodeMap);
                    neo4jIdToBizId.put(node.id(), nodeId);
                }
            }

            for (Relationship rel : path.relationships()) {
                Map<String, Object> edgeMap = toEdgeMap(rel, neo4jIdToBizId);
                String edgeId = Objects.toString(edgeMap.get("id"), null);

                if (StrUtil.isNotBlank(edgeId)) {
                    edges.put(edgeId, edgeMap);
                }
            }
        }

        return new GraphResult(new ArrayList<>(nodes.values()), new ArrayList<>(edges.values()));
    }

    private Map<String, Object> toRelationRow(Map<String, Object> row) {
        Map<String, Object> result = new LinkedHashMap<>();

        boolean outgoing = Boolean.TRUE.equals(row.get("outgoing"));

        result.put("source", outgoing ? toNodeMap(row.get("n")) : toNodeMap(row.get("m")));
        result.put("target", outgoing ? toNodeMap(row.get("m")) : toNodeMap(row.get("n")));
        result.put("relation", toEdgeMap(row.get("r")));
        result.put("direction", outgoing ? "out" : "in");

        return result;
    }

    private Map<String, Object> toNodeMap(Object obj) {
        Node node = (Node) obj;

        Map<String, Object> map = new LinkedHashMap<>();

        for (String key : node.keys()) {
            Object value;

            try {
                value = node.get(key).asObject();
            } catch (ClassCastException e) {
                value = node.get(key).asList(v -> v.asObject());
            }

            map.put(key, value);
        }

        map.put("labels", CollUtil.toList(node.labels()));

        return map;
    }

    private Map<String, Object> toEdgeMap(Object obj) {
        Relationship rel = (Relationship) obj;

        Map<String, Object> map = new LinkedHashMap<>();
        map.put("type", rel.type());

        for (String key : rel.keys()) {
            map.put(key, rel.get(key).asObject());
        }

        return map;
    }

    private Map<String, Object> toEdgeMap(Relationship rel,
                                          Map<Long, String> neo4jIdToBizId) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("type", rel.type());

        for (String key : rel.keys()) {
            map.put(key, rel.get(key).asObject());
        }

        String sourceId = neo4jIdToBizId.get(rel.startNodeId());
        String targetId = neo4jIdToBizId.get(rel.endNodeId());

        map.put("source_id", sourceId);
        map.put("target_id", targetId);
        map.put("id", rel.id()+"-"+sourceId + "-" + rel.type() + "-" + targetId);

        return map;
    }

    private boolean matchTargetTypes(Map<String, Object> node, List<String> targetTypes) {
        if (CollUtil.isEmpty(targetTypes)) {
            return true;
        }

        return targetTypes.contains(Objects.toString(node.get("type"), ""));
    }

    private Map<String, Object> summarizeRelations(List<Map<String, Object>> relations) {
        Map<String, Long> byRelation = relations.stream()
                .map(r -> (Map<String, Object>) r.get("relation"))
                .map(r -> Objects.toString(r.get("type"), "UNKNOWN"))
                .collect(Collectors.groupingBy(x -> x, LinkedHashMap::new, Collectors.counting()));

        Map<String, Long> byDirection = relations.stream()
                .map(r -> Objects.toString(r.get("direction"), "unknown"))
                .collect(Collectors.groupingBy(x -> x, LinkedHashMap::new, Collectors.counting()));

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("relation_count", relations.size());
        summary.put("by_relation_type", byRelation);
        summary.put("by_direction", byDirection);
        return summary;
    }

    private String requiredStart(Map<String, Object> args) {
        String start = Objects.toString(args.get("start"), null);
        if (StrUtil.isBlank(start)) {
            throw new IllegalArgumentException("start不能为空");
        }
        return start;
    }

    private String direction(Map<String, Object> args) {
        String direction = StrUtil.blankToDefault(Objects.toString(args.get("direction"), null), "both");
        if (!List.of("in", "out", "both").contains(direction)) {
            return "both";
        }
        return direction;
    }

    private Long graphId(Map<String, Object> args) {
        Object value = args.get("graph_id");
        if (value == null) {
            throw new IllegalArgumentException("graph_id不能为空");
        }
        return Long.valueOf(String.valueOf(value));
    }

    private List<String> parseStringList(Object obj) throws JsonProcessingException {
        if (obj == null) {
            return List.of();
        }

        if (obj instanceof String str) {
            if (StrUtil.isBlank(str)) {
                return List.of();
            }
            return objectMapper.readValue(str, new TypeReference<List<String>>() {});
        }

        return objectMapper.convertValue(obj, new TypeReference<List<String>>() {});
    }

    private List<String> parseStringListQuietly(Object obj) {
        try {
            return parseStringList(obj);
        } catch (Exception e) {
            return List.of();
        }
    }

    private Map<String, Object> params(Object... kv) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            map.put(String.valueOf(kv[i]), kv[i + 1]);
        }
        return map;
    }

    private record ResolvedNode(String id, Map<String, Object> node) {
    }

    private record GraphResult(List<Map<String, Object>> nodes,
                               List<Map<String, Object>> edges) {
    }

    private record NodeCandidate(String id,
                                 Map<String, Object> node,
                                 Integer score,
                                 String matchType) {
    }

    private String suppliesTo(Map<String, Object> args,
                              SingleAgentRuntimeContext context) throws JsonProcessingException {
        ResolvedNode start = resolveSingle(args);
        Long graphId = graphId(args);

        String cypher = """
        MATCH (n)
        WHERE n.id = $nodeId AND n.graph_id = $graphId
        OPTIONAL MATCH (parentArea:Area)-[:HAS_PART]->(n)
        WHERE parentArea.graph_id = $graphId
        WITH coalesce(parentArea, n) AS rootArea, n
        
        OPTIONAL MATCH (rootArea)-[:HAS_PART]->(internal)
        WHERE internal.graph_id = $graphId
        WITH [x IN collect(internal) WHERE x IS NOT NULL] + [n] AS allInternals, rootArea
        
        UNWIND allInternals AS src
        MATCH (src)-[:FLOWS_TO*1..20]->(dest)
        WHERE dest.graph_id = $graphId
          AND NOT (rootArea)-[:HAS_PART]->(dest)
          AND dest.id <> rootArea.id
        RETURN DISTINCT dest AS node
        LIMIT 100
        """;

        List<Map<String, Object>> nodes = waterGraphNeo4jClient.query(cypher)
                .bindAll(params("nodeId", start.id(), "graphId", graphId))
                .fetch()
                .all()
                .stream()
                .map(row -> toNodeMap(row.get("node")))
                .toList();

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("node_count", nodes.size());

        Map<String, Object> graphData = new LinkedHashMap<>();
        graphData.put("action", "supplies_to");
        graphData.put("start_node", start.node());
        graphData.put("nodes", nodes);
        graphData.put("summary", summary);

        RuntimeRefDTO ref = saveGraphResult(context, "supplies_to", graphData, summary);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("status", "success");
        result.put("tool", "water_graph_runtime");
        result.put("action", "supplies_to");
        result.put("start_node", start.node());
        result.put("nodes", nodes);
        result.put("node_count", nodes.size());
        result.put("summary", summary);
        result.put("graph_key", ref.getRefKey());

        return objectMapper.writeValueAsString(result);
    }
}
