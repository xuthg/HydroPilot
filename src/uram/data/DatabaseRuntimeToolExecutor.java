/*
 * Category-level data tool: semantic schema inspection, graph-assisted SQL context construction, SQL generation, query execution, and result referencing.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.support.executor;

import cn.codeluo.swcbs.aigc.constant.AiToolType;
import cn.codeluo.swcbs.aigc.constant.ModelProviderFormatEnums;
import cn.codeluo.swcbs.aigc.constant.RuntimeRefType;
import cn.codeluo.swcbs.aigc.dto.*;
import cn.codeluo.swcbs.aigc.entity.AiChatRecordEntity;
import cn.codeluo.swcbs.aigc.entity.AiDataEntity;
import cn.codeluo.swcbs.aigc.entity.AiDataFieldEntity;
import cn.codeluo.swcbs.aigc.mapper.AiDataTableMapper;
import cn.codeluo.swcbs.aigc.service.*;
import cn.codeluo.swcbs.aigc.support.function.Chat2SqlFunctionCalling;
import cn.codeluo.swcbs.aigc.support.function.FunctionCalling;
import cn.codeluo.swcbs.aigc.support.provider.ModelProvider;
import cn.codeluo.swcbs.aigc.support.util.*;
import cn.codeluo.swcbs.common.core.util.R;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.date.DateUtil;
import cn.hutool.core.util.ReflectUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.memory.ChatMemory;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.request.ResponseFormat;
import dev.langchain4j.model.chat.request.json.JsonObjectSchema;
import dev.langchain4j.model.chat.request.json.JsonSchema;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.service.tool.ToolExecutor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.sf.jsqlparser.JSQLParserException;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.statement.Statement;
import net.sf.jsqlparser.statement.Statements;
import net.sf.jsqlparser.statement.select.Select;
import org.anyline.entity.DataRow;
import org.anyline.entity.DataSet;
import org.anyline.metadata.Column;
import org.apache.commons.lang3.tuple.Triple;
import org.springframework.stereotype.Component;

import java.lang.reflect.Field;
import java.time.Duration;
import java.util.*;
import java.util.stream.Collectors;

import static cn.codeluo.swcbs.aigc.constant.AiPromptField.systemTime;
import static cn.codeluo.swcbs.aigc.constant.PromptCodeConstants.*;
import static cn.codeluo.swcbs.aigc.constant.PromptCodeConstants.OCR_SYSTEM_JSON;
import static dev.langchain4j.data.message.SystemMessage.systemMessage;
import static dev.langchain4j.data.message.UserMessage.userMessage;
import static dev.langchain4j.model.chat.request.ResponseFormatType.JSON;

@Component
@RequiredArgsConstructor
@Slf4j
public class DatabaseRuntimeToolExecutor implements AiRuntimeToolExecutor<AiDataEntity> {

    private final ObjectMapper objectMapper;

    private final RuntimeRefStoreService runtimeRefStoreService;

    private final AiDataTableMapper dataTableMapper;

    private final ModelProvider modelProvider;

    private final TableGraphService graphService;

    private final AiDataService aiDataService;

    private final AiDatasourceService datasourceService;

    private static final java.time.ZoneId BUSINESS_ZONE =
            java.time.ZoneId.of("Asia/Shanghai");

    private static final java.time.format.DateTimeFormatter DATE_TIME_FORMATTER =
            java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @Override
    public AiToolType type() {
        return AiToolType.DATABASE;
    }

    @Override
    public List<RuntimeToolDefinition> buildTools(AiDataEntity config, SingleAgentRuntimeContext context) {

        if (config == null) {
            return List.of();
        }

        return List.of(dataRuntime(config, context));
    }

    private String buildDataRuntimeDescription(AiDataEntity config) {
        String datasetName = StrUtil.blankToDefault(
                config.getDatasetName(),
                String.valueOf(config.getDataId())
        );

        String description = StrUtil.blankToDefault(
                config.getDescription(),
"无"
        );

        return """
            数据运行时工具，用于完成数据能力判断和结构化数据查询。

            当前绑定数据资源：
            - 名称：%s
            - 说明：%s

            本工具包含两个 action：

            【inspect】
            作用：
            判断当前数据资源是否支持用户问题，并筛选相关表和字段。

            何时调用：
            当用户问题涉及数据库、指标、测站、设备、水位、流量、雨量、时序数据、历史数据、实时数据等结构化数据时，
            应先调用 inspect。

            参数：
            - action = inspect
            - question

            返回：
            - can_answer：当前数据资源是否可能支撑该问题；
            - matched_tables：相关表和字段；
            - sql_context_key：候选表字段上下文 key。

            【query】
            作用：
            根据 inspect 返回的 sql_context_key 生成 SQL 并执行查询。

            何时调用：
            当 inspect 返回 can_answer=true，且需要真实查询结果时调用。

            参数：
            - action = query
            - question
            - sql_context_key
            - result_schema_hint，可选。用于提示 SQL 尽量通过 AS 输出更适合后续模型输入或分析展示的字段名。

            result_schema_hint 示例：
            {
              "time": "时间",
              "value": "指标值",
              "station_name": "测站名称"
            }

            query 返回：
            - summary：查询结果摘要；
            - schema：查询结果字段结构；
            - data_key：完整查询结果在 RuntimeStore 中的引用 key。

            注意：
            - 不要跳过 inspect 直接 query。
            - 不要自己编造表名、字段名或 SQL。
            - 如果查询结果将作为模型输入，应根据模型输入字段要求提供 result_schema_hint。
            - result_schema_hint 不是字段白名单，不限制查询其他必要字段。
            - 如果 query 返回 data_key，说明完整结果已保存；回答时优先依据 summary/schema。
            """.formatted(datasetName, description);
    }

    private RuntimeToolDefinition dataRuntime(AiDataEntity config, SingleAgentRuntimeContext context) {
        JsonObjectSchema schema = JsonObjectSchema.builder()
                .addStringProperty("action", "inspect/query")
                .addStringProperty("question", "用户的数据查询问题")
                .addStringProperty("sql_context_key", "inspect动作返回的SQL上下文key，query动作必填")
                .addStringProperty("result_schema_hint", "可选，期望查询结果字段结构JSON字符串。用于提示SQL尽量通过AS输出更符合后续分析或模型输入的字段名，例如 {\"time\":\"时间字段\",\"value\":\"指标值\",\"device_name\":\"设备名称\"}")
                .required("action", "question")
                .build();

        ToolSpecification specification = ToolSpecification.builder()
                .name("data_runtime")
                .description(buildDataRuntimeDescription(config))
                .parameters(schema)
                .build();

        ToolExecutor executor = (request, memoryId) -> {
            try {
                Map<String, Object> args = TransformUtils.parseArgs(request.arguments());

                String action = Objects.toString(args.get("action"), null);

                if (StrUtil.isBlank(action)) {
                    throw new IllegalArgumentException("action不能为空");
                }

                return switch (action) {
                    case "inspect" -> doInspectDataCapabilities(config, context, args);
                    case "query" -> doExecuteSemanticSql(config, context, args);
                    default -> throw new IllegalArgumentException("不支持的数据运行时动作：" + action);
                };

            } catch (Exception e) {
                throw new RuntimeException("执行失败：" + e.getMessage());
            }
        };

        return new RuntimeToolDefinition(specification, executor);
    }

    private String doInspectDataCapabilities(AiDataEntity config,
                                             SingleAgentRuntimeContext context,
                                             Map<String, Object> args) throws Exception {

        String question = Objects.toString(args.get("question"), null);
        if (StrUtil.isBlank(question)) {
            throw new IllegalArgumentException("question不能为空");
        }

        String[] tableNames = config.getTableName();
        String dsName = config.getDsName();

        List<TableFieldsDTO> tablesWithFields =
                dataTableMapper.getTablesWithFields(dsName, CollUtil.toList(tableNames));

        String tableContext = renderTablesForPrompt(tablesWithFields);
        String prompt = buildInspectPrompt(question, tableContext);

        AiNoMemoryAssistantService assistant =
                modelProvider.getAiNoMemoryAssistant().getValue();

        String llmJson = assistant.chat(prompt);

        DataCapabilityResultDTO capabilityResult =
                objectMapper.readValue(llmJson, DataCapabilityResultDTO.class);

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("can_answer", Boolean.TRUE.equals(capabilityResult.getCanAnswer()));
        summary.put("matched_table_count", CollUtil.size(capabilityResult.getMatchedTables()));

        RuntimeRefDTO ref = runtimeRefStoreService.saveJson(
                RuntimeRefType.JSON,
                capabilityResult,
                Map.of(
"type", "sql_context",
"question", question
                ),
                summary,
                RuntimeRefSaveContext.builder()
                        .agentId(String.valueOf(context.getAgent().getSingleAgentId()))
                        .conversationId(context.getChatMessage().getConversationId())
                        .build(),
                Duration.ofHours(2)
        );

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("status", "success");
        result.put("tool", "data_runtime");
        result.put("action", "inspect");
        result.put("can_answer", capabilityResult.getCanAnswer());
        result.put("matched_tables", capabilityResult.getMatchedTables());
        result.put("missing_info", capabilityResult.getMissingInfo());
        result.put("analysis", capabilityResult.getAnalysis());
        result.put("sql_context_key", ref.getRefKey());

        return objectMapper.writeValueAsString(result);
    }

    private String doExecuteSemanticSql(AiDataEntity config,
                                        SingleAgentRuntimeContext context,
                                        Map<String, Object> args) throws Exception {

        String question = Objects.toString(args.get("question"), null);
        String sqlContextKey = Objects.toString(args.get("sql_context_key"), null);
        String resultSchemaHint = Objects.toString(args.get("result_schema_hint"), null);

        if (StrUtil.isBlank(question)) {
            throw new IllegalArgumentException("question不能为空");
        }

        if (StrUtil.isBlank(sqlContextKey)) {
            throw new IllegalArgumentException("sql_context_key不能为空，请先调用 data_runtime action=inspect");
        }

        Object data = runtimeRefStoreService.getData(sqlContextKey);

        DataCapabilityResultDTO capabilityResult =
                objectMapper.convertValue(data, DataCapabilityResultDTO.class);

        List<String> tableNames = Optional.ofNullable(capabilityResult.getMatchedTables())
                .orElse(List.of())
                .stream()
                .map(DataCapabilityResultDTO.MatchedTable::getTableName)
                .filter(StrUtil::isNotBlank)
                .distinct()
                .toList();

        if (CollUtil.isEmpty(tableNames)) {
            throw new IllegalArgumentException("sql_context_key中没有候选表");
        }

        List<GraphTableDTO> graphTables =
                graphService.findRelatedTablesWithFields(config.getDataId(), tableNames);

        List<GraphTableDTO> filteredTables =
                filterGraphTablesByMatchedFields(graphTables, capabilityResult);

        String tableSchema = graphTableSchema(filteredTables);

        if (StrUtil.isBlank(tableSchema)) {
            throw new RuntimeException("没有识别到相关表");
        }

        String terminologies = aiDataService.queryTerminology(config.getDataId());
        String dsType = StrUtil.blankToDefault(config.getDsType(), "mysql");

        String currentTime = java.time.ZonedDateTime.now(BUSINESS_ZONE)
                .format(DATE_TIME_FORMATTER);

        String sqlPrompt = buildSqlGeneratePrompt(
                question,
                tableSchema,
                terminologies,
                dsType,
                currentTime,
                resultSchemaHint
        );

        AiNoMemoryAssistantService assistant =
                modelProvider.getAiNoMemoryAssistant().getValue();

        String sql = assistant.chat(sqlPrompt);
        sql = cleanSql(sql);
        sql = validateSelectSql(sql);

        R<DataSet> execSQLResult =
                datasourceService.executeQuery(config.getDsName(), sql);

        if (execSQLResult == null || !execSQLResult.isOk()) {
            throw new RuntimeException(
                    execSQLResult == null
                            ? "SQL执行失败"
                            : execSQLResult.getMsg()
            );
        }

        DataSet dataSet = execSQLResult.getData();

        List<Map<String, Object>> rows = convertDataSet(dataSet);

        Map<String, Object> schemaMap = inferResultSchema(dataSet);

        Map<String, Object> summary = summarizeSqlResult(dataSet, rows,sql);

        RuntimeRefDTO ref = runtimeRefStoreService.saveJson(
                RuntimeRefType.TABLE,
                rows,
                schemaMap,
                summary,
                RuntimeRefSaveContext.builder()
                        .agentId(String.valueOf(context.getAgent().getSingleAgentId()))
                        .conversationId(context.getChatMessage().getConversationId())
                        .taskId(null)
                        .build(),
                Duration.ofHours(2)
        );

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("status", "success");
        result.put("tool", "data_runtime");
        result.put("action", "query");
//        result.put("sql", sql);
        result.put("summary", summary);
        result.put("schema", schemaMap);
        result.put("data_key", ref.getRefKey());
        result.put("expire_at", ref.getExpireAt());

        return objectMapper.writeValueAsString(result);
    }

    private String renderTablesForPrompt(List<TableFieldsDTO> tables) {
        StringBuilder sb = new StringBuilder();

        for (TableFieldsDTO table : tables) {
            sb.append("表名: ").append(table.getTableName()).append("\n");
            sb.append("表说明: ")
                    .append(StrUtil.blankToDefault(table.getVirtualComment(), table.getTableComment()))
                    .append("\n");

            if (StrUtil.isNotBlank(table.getRestriction())) {
                sb.append("限制: ").append(table.getRestriction()).append("\n");
            }

            sb.append("字段:\n");

            if (CollUtil.isNotEmpty(table.getFields())) {
                table.getFields().stream()
                        .filter(f -> !"0".equals(f.getIsSearch()))
                        .forEach(f -> {
                            sb.append("- ")
                                    .append(f.getFieldName())
                                    .append(" | ")
                                    .append(f.getFieldType())
                                    .append(" | ")
                                    .append(StrUtil.blankToDefault(f.getVirtualComment(), f.getFieldComment()));

                            if (StrUtil.isNotBlank(f.getForeignKey())) {
                                sb.append(" | 外键: ").append(f.getForeignKey());
                            }

                            sb.append("\n");
                        });
            }

            sb.append("\n");
        }

        return sb.toString();
    }

    private String buildInspectPrompt(String question, String tableContext) {
        return """
                你是数据能力分析器。你的任务不是回答用户问题，也不是生成SQL。
                你只需要判断当前数据表和字段是否能够支撑用户问题，并筛选出生成SQL所需的最小表字段集合。
                
                用户问题：
                %s
                
                当前可用数据表和字段：
                %s
                
                请只输出 JSON，不要输出 Markdown，不要解释。
                
                JSON 格式：
                {
                  "can_answer": true/false,
                  "matched_tables": [
                    {
                      "table_name": "",
                      "reason": "",
                      "matched_fields": ["字段1", "字段2"]
                    }
                  ],
                  "missing_info": ["缺失的信息"],
                  "analysis": "一句话说明"
                }
                
                判断规则：
                1. 如果能通过一个或多个表字段组合回答，can_answer=true。
                2. 如果缺少核心对象、时间字段、指标字段或必要关联字段，can_answer=false。
                3. matched_tables 只保留真正相关的表，不要全选。
                4. matched_fields 必须包含生成 SQL 所需的全部字段，不只是业务指标字段。
                5. matched_fields 必须包含：
                   - 用户问题直接需要的指标字段；
                   - WHERE 条件需要的对象字段、时间字段、状态字段、过滤条件信息；
                   - JOIN 需要的主键、外键、关联字段；
                   - GROUP BY、ORDER BY、聚合统计可能需要的字段；
                   - 能唯一识别对象的编码字段或名称字段。
                6. 如果一个字段带有外键关系，且该字段用于关联查询，应保留该字段。
                7. 如果问题涉及时间范围，必须保留可用于时间过滤或排序的字段。
                8. 如果问题涉及某个设备、测站、断面、水库、泵站等对象，必须保留可识别该对象的字段。
                9. matched_fields 应尽量精简，但不能遗漏 SQL 生成所必需的字段。
                """.formatted(question, tableContext);
    }

    private List<TableFieldsDTO> filterMatchedTables(
            List<TableFieldsDTO> allTables,
            DataCapabilityResultDTO result
    ) {
        if (result == null || CollUtil.isEmpty(result.getMatchedTables())) {
            return List.of();
        }

        Map<String, Set<String>> tableToFields = result.getMatchedTables().stream()
                .collect(Collectors.toMap(
                        DataCapabilityResultDTO.MatchedTable::getTableName,
                        t -> new HashSet<>(Optional.ofNullable(t.getMatchedFields()).orElse(List.of())),
                        (a, b) -> {
                            a.addAll(b);
                            return a;
                        }
                ));

        return allTables.stream()
                .filter(t -> tableToFields.containsKey(t.getTableName()))
                .map(t -> {
                    Set<String> fields = tableToFields.get(t.getTableName());

                    List<AiDataFieldEntity> filteredFields = Optional.ofNullable(t.getFields())
                            .orElse(List.of())
                            .stream()
                            .filter(f -> fields.contains(f.getFieldName()))
                            .toList();

                    TableFieldsDTO copy = new TableFieldsDTO();
                    copy.setTableName(t.getTableName());
                    copy.setDsName(t.getDsName());
                    copy.setTableId(t.getTableId());
                    copy.setVirtualComment(t.getVirtualComment());
                    copy.setTableComment(t.getTableComment());
                    copy.setRestriction(t.getRestriction());
                    copy.setFields(filteredFields);
                    return copy;
                })
                .toList();
    }

    private List<GraphTableDTO> filterGraphTablesByMatchedFields(
            List<GraphTableDTO> graphTables,
            DataCapabilityResultDTO capabilityResult
    ) {

        if (CollUtil.isEmpty(graphTables)
                || capabilityResult == null
                || CollUtil.isEmpty(capabilityResult.getMatchedTables())) {
            return graphTables;
        }

        Map<String, Set<String>> matchedFieldMap =
                capabilityResult.getMatchedTables()
                        .stream()
                        .filter(t -> StrUtil.isNotBlank(t.getTableName()))
                        .collect(Collectors.toMap(
                                DataCapabilityResultDTO.MatchedTable::getTableName,
                                t -> new HashSet<>(
                                        Optional.ofNullable(t.getMatchedFields())
                                                .orElse(List.of())
                                ),
                                (a, b) -> {
                                    a.addAll(b);
                                    return a;
                                }
                        ));

        for (GraphTableDTO table : graphTables) {

            Set<String> matchedFields =
                    matchedFieldMap.getOrDefault(table.getTableName(), Set.of());

            List<GraphTableDTO.GraphFieldDTO> filteredFields =
                    Optional.ofNullable(table.getFields())
                            .orElse(List.of())
                            .stream()
                            .filter(field -> shouldKeepField(field, matchedFields))
                            .toList();

            table.setFields(filteredFields);
        }

        return graphTables;
    }

    private boolean shouldKeepField(
            GraphTableDTO.GraphFieldDTO field,
            Set<String> matchedFields
    ) {

        if (matchedFields.contains(field.getFieldName())) {
            return true;
        }

        return StrUtil.isNotBlank(field.getForeignTable())
                || StrUtil.isNotBlank(field.getForeignColumn());

    }

    private String graphTableSchema(List<GraphTableDTO> tables) {

        List<GraphTableDTO> filtered = tables.stream()
                .filter(t -> t.getFields() != null && !t.getFields().isEmpty())
                .toList();

        return PromptBuilder.render(
                GRAPH_TABLE_SCHEMA,
                Map.of("tables", filtered)
        );
    }

    private String buildSqlGeneratePrompt(
            String question,
            String tableSchema,
            String terminologies,
            String dsType,
            String currentTime,
            String resultSchemaHint
    ) {
        return """
                你是一个严谨的数据库 SQL 生成器，只负责生成 SQL，不负责回答用户问题。
                
                # 用户问题
                %s
                
                # 当前时间
                %s
                
                # 数据库类型
                %s
                
                # 术语字典
                %s
                
                # 期望输出字段结构
                %s
                
                # 可用数据库 Schema
                %s
                
                # 生成要求
                1. 只能生成一条 SELECT 查询语句。
                2. 只能使用【可用数据库 Schema】中出现的表名和字段名。
                3. 如果需要多表关联，必须使用 Schema 中提供的关联字段，不允许臆造 JOIN 条件。
                4. 如果用户问题涉及时间范围，应优先选择语义最匹配的时间字段进行过滤。
                5. 如果用户使用了业务术语，应结合【术语字典】理解术语含义。
                6. 按照数据库的类型使用使用其语法。
                7. 不允许生成 INSERT、UPDATE、DELETE、DROP、ALTER、TRUNCATE、CREATE、GRANT、REVOKE 等语句。
                8. 不允许使用不存在的表、字段、函数。
                9. 不要使用 SELECT *，必须明确列出字段。
                10. 如果【期望输出字段结构】不为空，对于其中语义能够匹配的字段，SELECT 应尽量通过 AS 输出对应字段名， 以便后续模型输入直接复用，但这不限制你查询其他必要字段。
                11. 如果问题无法基于当前 Schema 可靠生成 SQL，请只返回：
                    /* CANNOT_ANSWER: 具体原因 */
                12. 只输出 SQL，不要输出 Markdown，不要解释，不要加代码块。
                """.formatted(
                StrUtil.nullToEmpty(question),
                StrUtil.nullToEmpty(currentTime),
                StrUtil.blankToDefault(dsType, "mysql"),
                StrUtil.blankToDefault(terminologies, "无"),
                StrUtil.blankToDefault(resultSchemaHint, "无"),
                StrUtil.nullToEmpty(tableSchema)
        );
    }

    private String cleanSql(String sql) {
        if (sql == null) {
            return "";
        }

        String cleaned = sql.trim();

        if (cleaned.startsWith("```")) {
            cleaned = cleaned.replaceAll("(?i)^```sql", "")
                    .replaceAll("^```", "")
                    .replaceAll("```$", "")
                    .trim();
        }

        return cleaned;
    }

    private String validateSelectSql(String sql) {

        Statement statement = null;
        try {
            statement = CCJSqlParserUtil.parse(sql);
        } catch (JSQLParserException e) {
            throw new IllegalArgumentException(StrUtil.format("SQL: {} 解析失败", sql));
        }
        if (statement instanceof Select) {
            return statement.toString();
        }

        throw new IllegalArgumentException(
                StrUtil.format("仅支持SELECT查询，当前SQL类型: {}", statement.getClass().getSimpleName())
        );
    }

    private List<Map<String, Object>> convertDataSet(DataSet<?> dataSet) {

        if (dataSet == null || dataSet.isEmpty()) {
            return List.of();
        }

        return dataSet.stream()
                .filter(DataRow.class::isInstance)
                .map(DataRow.class::cast)
                .map(row -> {
                    Map<String, Object> map = new LinkedHashMap<>();

                    row.forEach((key, value) -> {
                        map.put(String.valueOf(key), normalizeSqlValue(value));
                    });

                    return map;
                })
                .toList();
    }

    private Object normalizeSqlValue(Object value) {

        if (value == null) {
            return null;
        }

        if (value instanceof java.sql.Timestamp timestamp) {
            return timestamp.toLocalDateTime().format(DATE_TIME_FORMATTER);
        }

        if (value instanceof java.sql.Date date) {
            return date.toLocalDate().toString();
        }

        if (value instanceof java.sql.Time time) {
            return time.toLocalTime().toString();
        }

        if (value instanceof java.time.LocalDateTime localDateTime) {
            return localDateTime.format(DATE_TIME_FORMATTER);
        }

        if (value instanceof java.time.LocalDate localDate) {
            return localDate.toString();
        }

        if (value instanceof java.time.OffsetDateTime offsetDateTime) {
            return offsetDateTime
                    .atZoneSameInstant(BUSINESS_ZONE)
                    .format(DATE_TIME_FORMATTER);
        }

        if (value instanceof java.time.ZonedDateTime zonedDateTime) {
            return zonedDateTime
                    .withZoneSameInstant(BUSINESS_ZONE)
                    .format(DATE_TIME_FORMATTER);
        }

        if (value instanceof java.util.Date date) {
            return java.time.LocalDateTime.ofInstant(
                    date.toInstant(),
                    BUSINESS_ZONE
            ).format(DATE_TIME_FORMATTER);
        }

        return value;
    }

    private Map<String, Object> inferResultSchema(DataSet<?> dataSet) {

        Map<String, Object> schema = new LinkedHashMap<>();

        schema.put("type", "table");

        schema.put("row_count", dataSet == null ? 0 : dataSet.size());

        if (dataSet == null || dataSet.isEmpty()) {
            schema.put("fields", List.of());
            return schema;
        }

        List<Map<String, Object>> fields = new ArrayList<>();

        LinkedHashMap<String, Column> metadatas = dataSet.getMetadatas();

        if (metadatas != null) {

            for (Map.Entry<String, Column> entry : metadatas.entrySet()) {

                Column column = entry.getValue();

                Map<String, Object> field = new LinkedHashMap<>();

                field.put("name", entry.getKey());

                if (column != null) {
                    field.put("type", column.getTypeName());
                    field.put("jdbcType", column.getJdbcType());
                    field.put("comment", column.getComment());
                }

                fields.add(field);
            }
        }

        schema.put("fields", fields);

        return schema;
    }

    private Map<String, Object> summarizeSqlResult(
            DataSet<?> dataSet,
            List<Map<String, Object>> rows,
            String sql
    ) {

        Map<String, Object> summary =
                new LinkedHashMap<>();

        summary.put(
"row_count",
                dataSet == null ? 0 : dataSet.size()
        );

        if (dataSet != null) {

            summary.put("success", dataSet.isResult());

            if (StrUtil.isNotBlank(dataSet.getMessage())) {
                summary.put("message", dataSet.getMessage());
            }
        }

        if (CollUtil.isEmpty(rows)) {

            summary.put(
"preview",
                    List.of()
            );

            return summary;
        }
        summary.put("sql", sql);
        summary.put(
"preview",
                RuntimePreviewUtils.compactValue(rows)
        );

        return summary;
    }
}
