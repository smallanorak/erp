package com.liteerp.faq;

import com.liteerp.common.api.Result;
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
    private final ExecutorService streamExecutor;

    public FaqController(FaqClient faqClient) {
        this.faqClient = faqClient;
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
        try {
            return Result.ok(faqClient.ask(request.question(), request.topK(), request.sessionId()));
        } catch (FaqClient.FaqException ex) {
            log.warn("[faq] 问答失败 code={} msg={}", ex.code(), ex.getMessage());
            return Result.fail(500, ex.getMessage());
        }
    }

    /** 流式问答：SSE 透传 FAQ Platform 的 start / delta / done / error 事件。 */
    @PostMapping(value = "/ask/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter askStream(@Valid @RequestBody FaqAskRequest request) {
        SseEmitter emitter = new SseEmitter(STREAM_TIMEOUT_MS);
        streamExecutor.execute(() -> {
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
        });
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

    /** 内部标记：SSE 客户端断开时中断透传。 */
    private static final class StreamClosedException extends RuntimeException {
        StreamClosedException(Throwable cause) {
            super(cause);
        }
    }
}
