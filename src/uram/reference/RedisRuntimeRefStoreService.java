/*
 * Stores complete runtime objects with schema, summary and expiration metadata in Redis; returns a lightweight reference.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.service.impl;

import cn.codeluo.swcbs.aigc.constant.RuntimeRefType;
import cn.codeluo.swcbs.aigc.dto.RuntimeRefDTO;
import cn.codeluo.swcbs.aigc.service.RuntimeRefStoreService;
import cn.codeluo.swcbs.aigc.support.executor.RuntimeRefSaveContext;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;

@Service
@RequiredArgsConstructor
public class RedisRuntimeRefStoreService  implements RuntimeRefStoreService {

    private static final String REDIS_PREFIX = "ai:runtime:ref:";

    private final StringRedisTemplate stringRedisTemplate;
    private final ObjectMapper objectMapper;

    @Override
    public RuntimeRefDTO saveJson(
            RuntimeRefType refType,
            Object data,
            Map<String, Object> schema,
            Map<String, Object> summary,
            RuntimeRefSaveContext context,
            Duration ttl
    ) {
        try {
            String refKey = refType.name().toLowerCase()
                    + "_"
                    + UUID.randomUUID().toString().replace("-", "");

            String storageKey = REDIS_PREFIX + refKey;

            LocalDateTime expireAt =
                    LocalDateTime.now().plusSeconds(ttl.toSeconds());

            Map<String, Object> store = new LinkedHashMap<>();

            store.put("refKey", refKey);
            store.put("refType", refType.name());

            store.put(
"agentId",
                    context == null ? null : context.getAgentId()
            );

            store.put(
"conversationId",
                    context == null ? null : context.getConversationId()
            );

            store.put(
"taskId",
                    context == null ? null : context.getTaskId()
            );

            store.put("storageType", "REDIS");
            store.put("storageKey", storageKey);
            store.put("schema", schema);
            store.put("summary", summary);
            store.put("expireAt", expireAt);
            // Keep the complete object in Redis, not in the returned metadata DTO.
            store.put("data", data);

            String json = objectMapper.writeValueAsString(store);

            stringRedisTemplate.opsForValue()
                    .set(storageKey, json, ttl);

            return RuntimeRefDTO.builder()
                    .refKey(refKey)
                    .refType(refType)
                    .agentId(context == null ? null : context.getAgentId())
                    .conversationId(context == null ? null : context.getConversationId())
                    .taskId(context == null ? null : context.getTaskId())
                    .storageType("REDIS")
                    .storageKey(storageKey)
                    .schema(schema)
                    .summary(summary)
                    .expireAt(expireAt)
                    .build();

        } catch (Exception e) {
            throw new RuntimeException("保存RuntimeRef失败", e);
        }
    }

    @Override
    public Object getData(String refKey) {
        try {
            String storageKey = REDIS_PREFIX + refKey;

            String json = stringRedisTemplate.opsForValue().get(storageKey);

            if (json == null) {
                throw new IllegalStateException(
"RuntimeRef数据已过期或不存在：" + refKey
                );
            }

            Map<String, Object> store =
                    objectMapper.readValue(
                            json,
                            new TypeReference<Map<String, Object>>() {}
                    );

            return store.get("data");

        } catch (Exception e) {
            throw new RuntimeException(
"读取RuntimeRef失败：" + refKey,
                    e
            );
        }
    }

    @Override
    public RuntimeRefDTO getMeta(String refKey) {
        try {
            String storageKey = REDIS_PREFIX + refKey;

            String json = stringRedisTemplate.opsForValue().get(storageKey);

            if (json == null) {
                throw new IllegalArgumentException(
"RuntimeRef不存在或已过期：" + refKey
                );
            }

            Map<String, Object> store =
                    objectMapper.readValue(
                            json,
                            new TypeReference<Map<String, Object>>() {}
                    );

            return RuntimeRefDTO.builder()
                    .refKey(refKey)
                    .refType(
                            RuntimeRefType.valueOf(
                                    Objects.toString(store.get("refType"))
                            )
                    )
                    .agentId(Objects.toString(store.get("agentId"), null))
                    .conversationId(
                            Objects.toString(store.get("conversationId"), null)
                    )
                    .taskId(Objects.toString(store.get("taskId"), null))
                    .storageType("REDIS")
                    .storageKey(storageKey)
                    .schema(
                            objectMapper.convertValue(
                                    store.get("schema"),
                                    new TypeReference<Map<String, Object>>() {}
                            )
                    )
                    .summary(
                            objectMapper.convertValue(
                                    store.get("summary"),
                                    new TypeReference<Map<String, Object>>() {}
                            )
                    )
                    .expireAt(
                            objectMapper.convertValue(
                                    store.get("expireAt"),
                                    LocalDateTime.class
                            )
                    )
                    .build();

        } catch (Exception e) {
            throw new RuntimeException(
"读取RuntimeRef元数据失败：" + refKey,
                    e
            );
        }
    }
}
