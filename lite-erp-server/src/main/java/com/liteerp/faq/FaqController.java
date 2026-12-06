package com.liteerp.faq;

import com.liteerp.common.api.Result;
import com.liteerp.common.context.TraceContext;
import jakarta.annotation.PreDestroy;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * FAQ 接入代理接口。AppSecret 不落前端：前端只访问本同源接口，由后端签名转发 FAQ Platform。
 *
 * <p>接口挂在本登录态下（SecurityConfig 的 {@code anyRequest().authenticated()} 已覆盖），
 * 且不加 {@code @AuditLog}，问答与反馈不会刷审计日志。</p>
 */
@RestController
@RequestMapping("/api/faq")
@ConditionalOnProperty(prefix = "liteerp.faq", name = "enabled", havingValue = "true")
public class FaqController {

    private static final Logger log = LoggerFactory.getLogger(FaqController.class);

    private static final long STREAM_TIMEOUT_MS = 60_000L;

    private final FaqClient faqClient;
    private final FaqGuard guard;
    private final ExecutorService streamExecutor;

    public FaqController(FaqClient faqClient, FaqGuard guard) {
        this.faqClient = faqClient;
        this.guard = guard;
        AtomicInteger seq = new AtomicInteger();
        this.streamExecutor = Executors.newCachedThreadPool(runnable -> {
            Thread thread = new Thread(runnable, "faq-stream-" + seq.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        });
    }

    @PreDestroy
    public void shutdown() {
        streamExecutor.shutdownNow();
    }

    /** 普通问答：阻塞返回完整答案。 */
    @PostMapping("/ask")
    public Result<FaqAskResult> ask(@Valid @RequestBody FaqAskRequest request) {
        FaqGuard.GuardResult input = guard.checkQuestion(request.question());
        if (!input.allowed()) {
            log.info("[faq] 问题被护栏拦截 verdict={} 摘要={}", input.verdict(), snippet(request.question()));
            return Result.ok(rejected(input));
        }
        try {
            FaqAskResult result = faqClient.ask(request.question(), request.topK(), request.sessionId());
            FaqGuard.GuardResult output = guard.checkAnswer(result.answer());
            if (!output.allowed()) {
                log.warn("[faq] 答案被护栏替换 verdict={} traceId={}", output.verdict(), result.traceId());
                return Result.ok(new FaqAskResult("FALLBACK", output.reply(), result.traceId(), result.costMs(), null));
            }
            return Result.ok(result);
        } catch (FaqClient.FaqException ex) {
            log.warn("[faq] 问答失败 code={} msg={}", ex.code(), ex.getMessage());
            return Result.fail(500, ex.getMessage());
        }
    }

    /** 流式问答：SSE 透传 FAQ Platform 的 start / delta / done / error 事件。 */
    @PostMapping(value = "/ask/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter askStream(@Valid @RequestBody FaqAskRequest request) {
        SseEmitter emitter = new SseEmitter(STREAM_TIMEOUT_MS);
        FaqGuard.GuardResult input = guard.checkQuestion(request.question());
        if (!input.allowed()) {
            // 拦截的问题不发起上游请求，直接按 SSE 协议合成一轮问答，
            // 前端事件处理逻辑（delta 追加、done 取 traceId）不用改。
            log.info("[faq] 流式问题被护栏拦截 verdict={} 摘要={}", input.verdict(), snippet(request.question()));
            streamExecutor.execute(TraceContext.wrap(() -> sendSynthetic(emitter, input.reply())));
            return emitter;
        }
        // faq-stream-N 与请求线程不同，必须把 traceId 带过去，否则流式日志里没有号
        streamExecutor.execute(TraceContext.wrap(() -> {
            try {
                faqClient.askStream(request.question(), request.topK(), request.sessionId(), (event, data) -> {
                    try {
                        emitter.send(SseEmitter.event().name(event).data(data));
                    } catch (Exception ex) {
                        // 客户端已断开，停止后续发送
                        throw new StreamClosedException(ex);
                    }
                });
                emitter.complete();
            } catch (StreamClosedException ex) {
                // 客户端主动关闭，正常结束
            } catch (FaqClient.FaqException ex) {
                log.warn("[faq] 流式问答失败 code={} msg={}", ex.code(), ex.getMessage());
                sendError(emitter, ex.getMessage());
            } catch (Exception ex) {
                log.warn("[faq] 流式问答异常", ex);
                sendError(emitter, "FAQ 服务异常，请稍后重试");
            }
        }));
        return emitter;
    }

    /** 提交有用 / 无用反馈。 */
    @PostMapping("/feedback")
    public Result<Void> feedback(@Valid @RequestBody FaqFeedbackRequest request) {
        try {
            faqClient.feedback(request.traceId(), request.faqId(), Boolean.TRUE.equals(request.useful()), request.remark());
            return Result.ok();
        } catch (FaqClient.FaqException ex) {
            log.warn("[faq] 反馈提交失败 code={} msg={}", ex.code(), ex.getMessage());
            return Result.fail(500, ex.getMessage());
        }
    }

    private static void sendError(SseEmitter emitter, String message) {
        try {
            emitter.send(SseEmitter.event().name("error").data(Map.of("message", message)));
        } catch (Exception ignored) {
            // 客户端已断开
        }
        emitter.complete();
    }

    /** 拦截后的同步回复：source 用 FALLBACK，前端按普通答案展示，不做错误处理。 */
    private static FaqAskResult rejected(FaqGuard.GuardResult guardResult) {
        return new FaqAskResult("FALLBACK", guardResult.reply(), currentTraceId(), 0, null);
    }

    /** 拦截后的流式回复：合成 start / delta / done，事件结构与上游一致。 */
    private void sendSynthetic(SseEmitter emitter, String text) {
        String traceId = currentTraceId();
        try {
            emitter.send(SseEmitter.event().name("start").data(Map.of("traceId", traceId)));
            emitter.send(SseEmitter.event().name("delta").data(Map.of("text", text)));
            emitter.send(SseEmitter.event().name("done").data(Map.of(
                    "traceId", traceId, "source", "FALLBACK", "costMs", 0)));
            emitter.complete();
        } catch (Exception ex) {
            // 客户端已断开或发送失败，直接结束
            emitter.completeWithError(ex);
        }
    }

    private static String currentTraceId() {
        String traceId = TraceContext.get();
        if (traceId != null && !traceId.isBlank()) {
            return traceId;
        }
        return UUID.randomUUID().toString().replace("-", "").substring(0, 16);
    }

    /** 日志只留摘要：被拦截的问题可能涉及违规内容，不整段落盘。 */
    private static String snippet(String question) {
        String text = question == null ? "" : question.strip();
        return text.length() <= 24 ? text : text.substring(0, 24) + "…";
    }

    /** 内部标记：SSE 客户端断开时中断透传。 */
    private static final class StreamClosedException extends RuntimeException {
        StreamClosedException(Throwable cause) {
            super(cause);
        }
    }
}
