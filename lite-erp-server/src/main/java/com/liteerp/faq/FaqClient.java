package com.liteerp.faq;

import com.liteerp.common.context.TraceContext;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * FAQ Platform 开放接口客户端（LiteERP 侧）。
 *
 * <p>只用 JDK 自带 HttpClient 与 javax.crypto，不引入额外依赖。
 * AppSecret 只在本类使用，绝不写日志。请求体只序列化一次，签名与发送共用同一字符串。</p>
 */
public class FaqClient {

    private static final Logger log = LoggerFactory.getLogger(FaqClient.class);

    private static final String ASK = "/openapi/v1/qa/ask";
    private static final String ASK_STREAM = "/openapi/v1/qa/ask/stream";
    private static final String FEEDBACK = "/openapi/v1/qa/feedback";

    private final FaqProperties props;
    private final ObjectMapper objectMapper;
    private final HttpClient http;

    public FaqClient(FaqProperties props, ObjectMapper objectMapper) {
        this.props = props;
        this.objectMapper = objectMapper;
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(props.timeoutMs()))
                .version(HttpClient.Version.HTTP_1_1)
                .build();
    }

    /** 普通问答：阻塞返回完整答案。 */
    public FaqAskResult ask(String question, Integer topK, String sessionId) {
        requireConfigured();
        String body = askBody(question, topK, sessionId);
        String json = execute(ASK, body);
        return parseAskResult(json);
    }

    /**
     * 流式问答：把 FAQ Platform 的 SSE 事件原样回调，事件名与 data JSON 与上游一致。
     *
     * @param consumer 回调 (event, dataJson)
     */
    public void askStream(String question, Integer topK, String sessionId, BiConsumer<String, String> consumer) {
        requireConfigured();
        String body = askBody(question, topK, sessionId);
        executeStream(ASK_STREAM, body, consumer);
    }

    /** 提交反馈。 */
    public void feedback(String traceId, Long faqId, boolean useful, String remark) {
        requireConfigured();
        String body = feedbackBody(traceId, faqId, useful, remark);
        execute(FEEDBACK, body);
    }

    // ==================== 内部实现 ====================

    private void requireConfigured() {
        if (!props.configured()) {
            throw new FaqException("NOT_CONFIGURED", 0, "FAQ 服务未配置，请在 liteerp.faq 中配置 appId/appSecret");
        }
    }

    private String askBody(String question, Integer topK, String sessionId) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("question", question);
        if (topK != null) {
            body.put("topK", topK);
        }
        if (sessionId != null && !sessionId.isBlank()) {
            body.put("sessionId", sessionId);
        }
        return toJson(body);
    }

    private String feedbackBody(String traceId, Long faqId, boolean useful, String remark) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("useful", useful);
        if (traceId != null && !traceId.isBlank()) {
            body.put("traceId", traceId);
        }
        if (faqId != null && faqId > 0) {
            body.put("faqId", faqId);
        }
        if (remark != null && !remark.isBlank()) {
            body.put("remark", remark);
        }
        return toJson(body);
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (IOException ex) {
            throw new FaqException("SERIALIZE_FAILED", 0, "请求体序列化失败", ex);
        }
    }

    private String execute(String path, String body) {
        FaqException last = null;
        int attempts = Math.max(1, props.maxAttempts());
        for (int attempt = 1; attempt <= attempts; attempt++) {
            // nonce 每次尝试都要换：它是防重放的一次性凭证
            String timestamp = String.valueOf(System.currentTimeMillis());
            String nonce = UUID.randomUUID().toString().replace("-", "");
            String signature = FaqSignature.sign(props.appId(), props.appSecret(), "POST", path, timestamp, nonce, body);

            HttpRequest.Builder builder = HttpRequest.newBuilder()
                    .uri(URI.create(props.baseUrl() + path))
                    .timeout(Duration.ofMillis(props.timeoutMs()))
                    .header("Content-Type", "application/json; charset=utf-8")
                    .header("X-App-Id", props.appId())
                    .header("X-Timestamp", timestamp)
                    .header("X-Nonce", nonce)
                    .header("X-Signature", signature);
            // 透传本端 traceId：签名不覆盖该头，加上不影响验签；FAQ 侧会复用它，
            // 这样 ERP 日志与 FAQ 日志是同一条链
            String traceId = TraceContext.get();
            if (traceId != null && !traceId.isBlank()) {
                builder.header("X-Trace-Id", traceId);
            }
            HttpRequest request = builder.POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                    .build();

            try {
                HttpResponse<String> resp = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                String respBody = resp.body() == null ? "" : resp.body();
                String code = readCode(respBody);
                if (resp.statusCode() / 100 == 2 && "OK".equals(code)) {
                    return respBody;
                }
                String message = readMessage(respBody);
                FaqException ex = new FaqException(
                        code == null ? "HTTP_" + resp.statusCode() : code,
                        resp.statusCode(),
                        message == null ? abbreviate(respBody) : message,
                        retryable(code, resp.statusCode()));
                if (!ex.retryable()) {
                    throw ex;
                }
                last = ex;
            } catch (IOException ex) {
                log.warn("[faq] FAQ 服务连接失败：{}", ex.toString());
                last = new FaqException("NETWORK", -1, "智能助手服务暂时不可用，请稍后再试", true, ex);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new FaqException("INTERRUPTED", -1, "FAQ 请求被中断", false, ex);
            }

            if (attempt < attempts) {
                sleepQuietly(200L * (1L << (attempt - 1)));
            }
        }
        throw last == null ? new FaqException("UNKNOWN", -1, "FAQ 请求失败") : last;
    }

    private void executeStream(String path, String body, BiConsumer<String, String> consumer) {
        String timestamp = String.valueOf(System.currentTimeMillis());
        String nonce = UUID.randomUUID().toString().replace("-", "");
        String signature = FaqSignature.sign(props.appId(), props.appSecret(), "POST", path, timestamp, nonce, body);

        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(props.baseUrl() + path))
                .timeout(Duration.ofMillis(props.timeoutMs()))
                .header("Content-Type", "application/json; charset=utf-8")
                .header("X-App-Id", props.appId())
                .header("X-Timestamp", timestamp)
                .header("X-Nonce", nonce)
                .header("X-Signature", signature);
        String traceId = TraceContext.get();
        if (traceId != null && !traceId.isBlank()) {
            builder.header("X-Trace-Id", traceId);
        }
        HttpRequest request = builder.POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();

        try {
            HttpResponse<InputStream> resp = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
            if (resp.statusCode() / 100 != 2) {
                String text = readAll(resp.body());
                String code = readCode(text);
                throw new FaqException(
                        code == null ? "HTTP_" + resp.statusCode() : code,
                        resp.statusCode(),
                        readMessage(text) == null ? abbreviate(text) : readMessage(text),
                        false);
            }
            parseSse(resp.body(), consumer);
        } catch (IOException ex) {
            log.warn("[faq] FAQ 流式连接失败：{}", ex.toString());
            throw new FaqException("NETWORK", -1, "智能助手服务暂时不可用，请稍后再试", true, ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new FaqException("INTERRUPTED", -1, "FAQ 流式请求被中断", false, ex);
        }
    }

    /** 解析 SSE：空行分隔事件，event: 与 data: 行组成一个事件。 */
    private void parseSse(InputStream in, BiConsumer<String, String> consumer) throws IOException {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String event = "message";
            StringBuilder data = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isEmpty()) {
                    if (data.length() > 0) {
                        consumer.accept(event, data.toString());
                    }
                    event = "message";
                    data.setLength(0);
                } else if (line.startsWith("event:")) {
                    event = line.substring(6).trim();
                } else if (line.startsWith("data:")) {
                    if (data.length() > 0) {
                        data.append('\n');
                    }
                    data.append(line.substring(5).trim());
                }
            }
            if (data.length() > 0) {
                consumer.accept(event, data.toString());
            }
        }
    }

    private FaqAskResult parseAskResult(String json) {
        try {
            JsonNode root = objectMapper.readTree(json);
            JsonNode data = root.path("data");
            String source = data.path("source").asText(null);
            String answer = data.path("answer").asText(null);
            String traceId = data.path("traceId").asText(null);
            long costMs = data.path("costMs").asLong(0);
            String suggestion = data.path("suggestion").asText(null);
            return new FaqAskResult(source, answer, traceId, costMs, suggestion);
        } catch (IOException ex) {
            throw new FaqException("PARSE_FAILED", 0, "FAQ 响应解析失败", ex);
        }
    }

    private static boolean retryable(String code, int status) {
        if (code != null) {
            return switch (code) {
                case "SYS500", "PLUGIN503", "RATE429", "IDEMPOTENT409" -> true;
                default -> false;
            };
        }
        return status == 429 || status >= 500;
    }

    private static String readCode(String json) {
        return readStringField(json, "code");
    }

    private static String readMessage(String json) {
        return readStringField(json, "message");
    }

    private static String readStringField(String json, String field) {
        if (json == null) {
            return null;
        }
        int key = json.indexOf("\"" + field + "\"");
        if (key < 0) {
            return null;
        }
        int colon = json.indexOf(':', key + field.length() + 2);
        if (colon < 0) {
            return null;
        }
        int start = colon + 1;
        while (start < json.length() && Character.isWhitespace(json.charAt(start))) {
            start++;
        }
        if (start >= json.length() || json.charAt(start) != '"') {
            return null;
        }
        int end = start + 1;
        while (end < json.length() && json.charAt(end) != '"') {
            if (json.charAt(end) == '\\') {
                end++;
            }
            end++;
        }
        return end <= json.length() ? json.substring(start + 1, end) : null;
    }

    private static String readAll(InputStream in) throws IOException {
        try (InputStream input = in) {
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static void sleepQuietly(long millis) {
        if (millis <= 0) {
            return;
        }
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    private static String abbreviate(String s) {
        if (s == null) {
            return "";
        }
        return s.length() <= 200 ? s : s.substring(0, 200) + "…";
    }

    /** FAQ Platform 返回的错误，或客户端侧传输错误。 */
    public static class FaqException extends RuntimeException {

        private final String code;
        private final int httpStatus;
        private final boolean retryable;

        public FaqException(String code, int httpStatus, String message) {
            this(code, httpStatus, message, false, null);
        }

        public FaqException(String code, int httpStatus, String message, boolean retryable) {
            this(code, httpStatus, message, retryable, null);
        }

        public FaqException(String code, int httpStatus, String message, Throwable cause) {
            this(code, httpStatus, message, false, cause);
        }

        public FaqException(String code, int httpStatus, String message, boolean retryable, Throwable cause) {
            super(message, cause);
            this.code = code;
            this.httpStatus = httpStatus;
            this.retryable = retryable;
        }

        public String code() {
            return code;
        }

        public int httpStatus() {
            return httpStatus;
        }

        public boolean retryable() {
            return retryable;
        }
    }
}
