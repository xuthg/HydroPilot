/*
 * Uses the previous experience and current execution evidence to decide whether an experience needs revision and to generate the revised structure.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.service.impl;

import cn.codeluo.swcbs.aigc.constant.ModelProviderFormatEnums;
import cn.codeluo.swcbs.aigc.dto.ExperienceEvolutionResultDTO;
import cn.codeluo.swcbs.aigc.dto.ExperienceExtractResultDTO;
import cn.codeluo.swcbs.aigc.entity.AiAgentExperienceEntity;
import cn.codeluo.swcbs.aigc.entity.AiAgentRunEntity;
import cn.codeluo.swcbs.aigc.service.ExperienceEvolutionService;
import cn.codeluo.swcbs.aigc.support.provider.ModelProvider;
import cn.codeluo.swcbs.aigc.support.util.JSONRepairUtil;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.request.ResponseFormat;
import dev.langchain4j.model.chat.request.ResponseFormatType;
import dev.langchain4j.model.chat.request.json.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.tuple.Triple;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;

@Slf4j
@Service
@RequiredArgsConstructor
public class ExperienceEvolutionServiceImpl implements ExperienceEvolutionService {

    private final ModelProvider modelProvider;

    private final ObjectMapper objectMapper;

    @Override
    public ExperienceEvolutionResultDTO evolve(
            AiAgentRunEntity run,
            AiAgentExperienceEntity oldExperience
    ) {

        if (run == null
                || oldExperience == null) {

            return null;
        }

        String prompt =
                buildPrompt(
                        run,
                        oldExperience
                );

        JsonSchema jsonSchema =
                buildJsonSchema();

        String json;

        try {

            json =
                    callJsonLLM(
                            run.getModelName(),
                            prompt,
                            jsonSchema
                    );

        } catch (Exception e) {

            log.error(
"Experience evolution model call failed, runId={}",
                    run.getRunId(),
                    e
            );

            return null;
        }

        try {

            return parseResponse(
                    json
            );

        } catch (Exception e) {

            log.warn(
"Parse experience evolution result failed, runId={}, json={}",
                    run.getRunId(),
                    json,
                    e
            );

            return null;
        }

    }

    private String callJsonLLM(
            String modelName,
            String prompt,
            JsonSchema jsonSchema
    ) {

        Triple<ChatModel, ?, String> triple =
                modelProvider.getAiJSONAssistant(
                        modelName
                );

        ChatRequest.Builder builder =
                ChatRequest.builder();

        if (Objects.equals(
                triple.getRight(),
                ModelProviderFormatEnums.OPENAI.getFormat()
        )) {

            builder.messages(
                            List.of(
                                    UserMessage.from(prompt)
                            )
                    )
                    .responseFormat(
                            ResponseFormat.builder()
                                    .type(
                                            ResponseFormatType.JSON
                                    )
                                    .jsonSchema(
                                            jsonSchema
                                    )
                                    .build()
                    );

        } else {

            builder.messages(
                    List.of(
                            SystemMessage.from(
"你必须只输出合法JSON，不要输出Markdown，不要输出解释。"
                            ),
                            UserMessage.from(prompt)
                    )
            );

        }

        String text =
                triple.getLeft()
                        .chat(
                                builder.build()
                        )
                        .aiMessage()
                        .text();

        return JSONRepairUtil.repair(
                text
        );
    }

    private String buildPrompt(
            AiAgentRunEntity run,
            AiAgentExperienceEntity oldExperience
    ) {

        return """
                你是智能体经验优化专家。
                
                你的任务：
                判断当前已有经验是否需要演进。
                
                判断原则：
                
                1.
                如果失败原因不是经验导致：
                例如：
                - 服务异常
                - 数据不存在
                - 网络问题
                - 外部系统故障
                
                则：
                needEvolution=false
                
                
                2.
                如果已有经验缺少：
                - 工具调用步骤
                - 参数构造规则
                - 执行约束
                - 异常处理经验
                
                则：
                needEvolution=true
                
                
                【历史经验】
                
                %s
                
                
                【本次运行】
                
                用户问题：
                %s
                
                工具轨迹：
                %s
                
                运行评分：
                %s
                

                输出JSON：
                {
                  "needEvolution":true/false,
                  "reason":"",
                  "experience":{
                      "taskPattern":{},
                      "experienceSummary":"",
                      "facts":{}
                  }
                }
                
                如果needEvolution=false，
                experience输出null。
                
                """
                .formatted(
                        oldExperience.getExtractedJson(),
                        run.getUserQuestion(),
                        run.getTraceJson(),
                        run.getOverallScore()
                );

    }

    private JsonSchema buildJsonSchema() {

        return JsonSchema.builder()

                .name(
"agent_experience_evolution"
                )

                .rootElement(
                        JsonObjectSchema.builder()

                                .addProperty(
"needEvolution",
                                        JsonBooleanSchema.builder()
                                                .build()
                                )

                                .addStringProperty(
"reason",
"判断是否需要演进的原因"
                                )

                                .addProperty(
"experience",
                                        experienceSchema()
                                )

                                .required(
"needEvolution",
"reason",
"experience"
                                )

                                .build()
                )

                .build();

    }

    private JsonObjectSchema experienceSchema() {

        return JsonObjectSchema.builder()

                .addProperty(
"taskPattern",
                        taskPatternSchema()
                )

                .addStringProperty(
"experienceSummary",
"经验摘要"
                )

                .addProperty(
"facts",
                        factsSchema()
                )

                .required(
"taskPattern",
"experienceSummary",
"facts"
                )

                .build();

    }

    private JsonObjectSchema factsSchema() {

        return JsonObjectSchema.builder()

                .addProperty(
"capabilities",
                        stringArraySchema()
                )

                .addProperty(
"toolSequence",
                        stringArraySchema()
                )

                .addProperty(
"toolParameterGuidelines",
                        toolParameterGuidelinesSchema()
                )

                .addProperty(
"constraints",
                        stringArraySchema()
                )

                .addProperty(
"avoidRules",
                        stringArraySchema()
                )

                .addProperty(
"applicableConditions",
                        stringArraySchema()
                )

                .required(
"capabilities",
"toolSequence",
"toolParameterGuidelines",
"constraints",
"avoidRules",
"applicableConditions"
                )

                .build();

    }

    private JsonArraySchema toolParameterGuidelinesSchema() {

        JsonObjectSchema item =
                JsonObjectSchema.builder()

                        .addStringProperty(
"toolName",
"工具名称"
                        )

                        .addStringProperty(
"guideline",
"工具参数构造经验"
                        )

                        .required(
"toolName",
"guideline"
                        )

                        .build();

        return JsonArraySchema.builder()

                .items(item)

                .build();

    }

    private JsonArraySchema stringArraySchema() {

        return JsonArraySchema.builder()

                .items(
                        JsonStringSchema.builder()
                                .build()
                )

                .build();

    }

    private ExperienceEvolutionResultDTO parseResponse(
            String json
    ) {

        try {

            JsonNode root =
                    objectMapper.readTree(json);

            if (!(root instanceof ObjectNode)) {

                throw new IllegalArgumentException(
"经验演进结果不是JSON对象"
                );
            }

            return objectMapper.treeToValue(
                    root,
                    ExperienceEvolutionResultDTO.class
            );

        } catch (Exception e) {

            throw new IllegalStateException(
"解析经验演进结果失败",
                    e
            );

        }
    }

    private JsonObjectSchema taskPatternSchema() {

        JsonArraySchema semanticTagsSchema =
                JsonArraySchema.builder()
                        .items(
                                JsonStringSchema.builder()
                                        .build()
                        )
                        .build();

        JsonObjectSchema attributeItemSchema =
                JsonObjectSchema.builder()

                        .addStringProperty(
"name",
"扩展属性名称，例如metric、temporalScope"
                        )

                        .addStringProperty(
"value",
"扩展属性值"
                        )

                        .required(
"name",
"value"
                        )

                        .build();

        JsonArraySchema attributesSchema =
                JsonArraySchema.builder()
                        .items(
                                attributeItemSchema
                        )
                        .build();

        return JsonObjectSchema.builder()

                .addStringProperty(
"name",
"规范化任务名称，不包含具体对象名称、编码、时间等临时信息"
                )

                .addStringProperty(
"intent",
"任务核心意图，例如查询、预测、分析、诊断"
                )

                .addStringProperty(
"targetType",
"任务作用对象类型，例如水库、地块、模型"
                )

                .addStringProperty(
"resultType",
"任务结果类型，例如预测结果、分析结果、数据记录"
                )

                .addProperty(
"semanticTags",
                        semanticTagsSchema
                )

                .addProperty(
"attributes",
                        attributesSchema
                )

                .required(
"name",
"intent",
"targetType",
"resultType",
"semanticTags",
"attributes"
                )

                .build();
    }

}
