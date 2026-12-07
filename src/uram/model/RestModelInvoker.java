/*
 * Dispatches configured professional model requests through HTTP and parses structured responses. URLs and credentials are provided by the host.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.support.executor;

import cn.codeluo.swcbs.aigc.dto.ModelInvokeRequestDTO;
import cn.codeluo.swcbs.aigc.dto.ModelLibraryDTO;
import cn.hutool.core.util.StrUtil;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import okhttp3.*;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriUtils;

import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
@RequiredArgsConstructor
public class RestModelInvoker {

    private static final MediaType JSON =
            MediaType.parse("application/json; charset=utf-8");

    private static final Pattern URL_PATTERN = Pattern.compile(
"^(https?://[^/?#]+)([^?#]*)(.*)$",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern PATH_PARAM_PATTERN =
            Pattern.compile("\\{([^{}]+)\\}");

    private final OkHttpClient modelOkHttpClient =
            new OkHttpClient.Builder()
                    .connectTimeout(120, TimeUnit.SECONDS)
                    .readTimeout(120, TimeUnit.SECONDS)
                    .writeTimeout(120, TimeUnit.SECONDS)
                    .build();

    private final ObjectMapper objectMapper;

    public Object invoke(
            ModelLibraryDTO model,
            ModelInvokeRequestDTO request,
            String token) {

        if (model == null) {
            throw new IllegalArgumentException("模型配置不能为空");
        }

        try {
            Request httpRequest = buildRequest(
                    model,
                    request,
                    token
            );

            try (Response response =
                         modelOkHttpClient.newCall(httpRequest).execute()) {

                String body = response.body() == null
                        ? ""
                        : response.body().string();

                if (!response.isSuccessful()) {
                    throw new IllegalStateException(
"模型调用失败，HTTP状态码："
                                    + response.code()
                                    + "，响应："
                                    + body
                    );
                }

                if (StrUtil.isBlank(body)) {
                    return Map.of();
                }

                return objectMapper.readValue(
                        body,
                        Object.class
                );
            }

        } catch (Exception e) {
            throw new RuntimeException(
"模型HTTP调用失败：" + model.getName(),
                    e
            );
        }
    }

    private Request buildRequest(
            ModelLibraryDTO model,
            ModelInvokeRequestDTO invokeRequest,
            String token) throws JsonProcessingException {

        if (model == null || StrUtil.isBlank(model.getApiUrl())) {
            throw new IllegalArgumentException("模型API地址不能为空");
        }

        if (invokeRequest == null) {
            throw new IllegalArgumentException("模型调用请求不能为空");
        }

        String method = StrUtil.blankToDefault(
                model.getHttpMethod(),
"POST"
        ).trim().toUpperCase(Locale.ROOT);

        if (!Set.of("GET", "POST", "PUT", "PATCH").contains(method)) {
            throw new IllegalArgumentException(
"不支持的模型请求方法：" + method
            );
        }

        Request.Builder builder = new Request.Builder();

        applyHeaders(
                builder,
                invokeRequest.getHeaders()
        );

        if (StrUtil.isNotBlank(token)) {

            String accessToken = token.trim();

            if (accessToken.regionMatches(
                    true, 0, "Bearer ", 0, 7)) {

                accessToken = accessToken.substring(7).trim();
            }

            builder.header(
"Authorization",
"Bearer " + accessToken
            );

        }

        HttpUrl url = buildRequestUrl(
                model.getApiUrl(),
                invokeRequest.getParams()
        );

        builder.url(url);

        if ("GET".equals(method)) {

            return builder
                    .get()
                    .build();
        }

// ==================== POST / PUT / PATCH ====================

        String bodyJson = objectMapper.writeValueAsString(
                invokeRequest.getBody() == null
                        ? Map.of()
                        : invokeRequest.getBody()
        );

        RequestBody body = RequestBody.create(
                bodyJson,
                JSON
        );

        return builder
                .method(method, body)
                .build();
    }

    private HttpUrl buildRequestUrl(
            String apiUrl,
            Map<String, Object> params) {

        if (StrUtil.isBlank(apiUrl)) {
            throw new IllegalArgumentException(
"模型API地址不能为空"
            );
        }

        apiUrl = apiUrl.trim();

        Map<String, Object> remainingParams =
                new LinkedHashMap<>();

        if (params != null) {

            params.forEach((key, value) -> {

                if (StrUtil.isNotBlank(key)) {
                    remainingParams.put(
                            key.trim(),
                            value
                    );
                }
            });
        }

        String resolvedUrl = resolvePathParams(
                apiUrl,
                remainingParams
        );

        HttpUrl base = HttpUrl.parse(resolvedUrl);

        if (base == null) {
            throw new IllegalArgumentException(
"非法模型API地址：" + resolvedUrl
            );
        }

        HttpUrl.Builder builder = base.newBuilder();

        remainingParams.forEach((key, value) -> {

            if (StrUtil.isBlank(key) || value == null) {
                return;
            }

            builder.addQueryParameter(
                    key,
                    Objects.toString(value)
            );
        });

        return builder.build();
    }

    private String resolvePathParams(
            String apiUrl,
            Map<String, Object> params) {

        Matcher urlMatcher = URL_PATTERN.matcher(apiUrl);

        if (!urlMatcher.matches()) {
            throw new IllegalArgumentException(
"非法模型API地址：" + apiUrl
            );
        }

        String baseUrl = urlMatcher.group(1);
        String path = urlMatcher.group(2);
        String suffix = urlMatcher.group(3);

        if (baseUrl.contains("{") || baseUrl.contains("}")) {
            throw new IllegalArgumentException(
"模型API主机地址不支持动态参数"
            );
        }

        Matcher matcher = PATH_PARAM_PATTERN.matcher(path);

        StringBuffer resolvedPath = new StringBuffer();

        Set<String> usedPathKeys = new HashSet<>();

        while (matcher.find()) {

            String key = matcher.group(1).trim();

            Object value = params.get(key);

            if (value == null
                    || StrUtil.isBlank(value.toString())) {

                throw new IllegalArgumentException(
"缺少模型API路径参数：" + key
                );
            }

            if (!(value instanceof CharSequence)
                    && !(value instanceof Number)
                    && !(value instanceof Boolean)
                    && !(value instanceof Character)) {

                throw new IllegalArgumentException(
"模型API路径参数必须为基本数据类型：" + key
                );
            }

            String rawValue = value.toString();

            if (".".equals(rawValue)
                    || "..".equals(rawValue)) {

                throw new IllegalArgumentException(
"非法模型API路径参数：" + key
                );
            }

            String encodedValue = UriUtils.encodePathSegment(
                    rawValue,
                    StandardCharsets.UTF_8
            );

            matcher.appendReplacement(
                    resolvedPath,
                    Matcher.quoteReplacement(encodedValue)
            );

            usedPathKeys.add(key);
        }

        matcher.appendTail(resolvedPath);

        if (resolvedPath.indexOf("{") >= 0
                || resolvedPath.indexOf("}") >= 0) {

            throw new IllegalArgumentException(
"模型API路径参数模板格式错误：" + path
            );
        }

        for (String key : usedPathKeys) {
            params.remove(key);
        }

        return baseUrl + resolvedPath + suffix;
    }

    private void applyHeaders(
            Request.Builder builder,
            Map<String, String> headers) {

        if (headers != null) {

            headers.forEach((k, v) -> {

                if (StrUtil.isBlank(k)) {
                    return;
                }

                if ("Authorization".equalsIgnoreCase(k)) {
                    return;
                }

                builder.header(
                        k,
                        Objects.toString(v, "")
                );
            });
        }

        builder.header(
"Content-Type",
"application/json"
        );
    }
}
