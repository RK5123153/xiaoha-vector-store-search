package com.quanxiaoha.vector.store.util;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 大模型调用失败时的判定与友好提示。
 * <p>
 * 联网搜索抓回来的网页内容是「不可控输入」，里面什么都有。
 * 实测 MiniMax 的内容审核就拒绝过某些页面：
 * {@code 500: {"type":"error","error":{"type":"api_error","message":"input new_sensitive (1026)"}}}。
 * <p>
 * <b>注意</b>：这个错误信息往往不在最外层异常上。
 * 流式调用时 Spring AI 会把它包一层
 * {@code IllegalStateException("Stream processing failed)}，
 * 真正的原因藏在 {@code Caused by} 里 ——
 * 所以判定必须<b>沿着 cause 链往下找</b>，只看最外层 message 会漏判。
 *
 * @Author: CFY
 * @create: 2026-11-23
 */
public final class ModelErrors {

    private static final Logger log = LoggerFactory.getLogger(ModelErrors.class);

    /**
     * 触发了模型侧内容审核的特征串。
     */
    private static final String SENSITIVE_HINT = "sensitive";

    /**
     * 触发限流的特征串。
     */
    private static final String[] RATE_LIMIT_HINTS = {"RateLimit", "rate limit", "429"};

    private ModelErrors() {
    }

    /**
     * 判断异常是不是「模型内容审核拒收」。
     *
     * @param e 模型调用异常
     * @return true 表示是内容审核拒收
     */
    public static boolean isContentRejected(Throwable e) {
        return findMessage(e, SENSITIVE_HINT) != null;
    }

    /**
     * 判断异常是不是「被限流了」。
     *
     * @param e 模型调用异常
     * @return true 表示是限流
     */
    public static boolean isRateLimited(Throwable e) {
        for (String hint : RATE_LIMIT_HINTS) {
            if (findMessage(e, hint) != null) {
                return true;
            }
        }
        return false;
    }

    /**
     * 把异常翻译成给用户看的提示。
     *
     * @param e 模型调用异常
     * @return 友好的提示文案
     */
    public static String friendlyMessage(Throwable e) {
        if (isContentRejected(e)) {
            log.warn("## 模型内容审核拒绝了本次请求（抓取的网页内容触发了审核）：{}", rootMessage(e));
            return "抓取到的网页内容触发了模型的安全审核，换个关键词或稍后再试。";
        }
        if (isRateLimited(e)) {
            log.warn("## 模型调用被限流：{}", rootMessage(e));
            return "模型调用过于频繁（触发限流），请稍后再试。";
        }
        log.error("## 模型调用失败", e);
        return "模型调用失败，请稍后重试。";
    }

    /**
     * 沿着 cause 链找包含指定特征串的异常信息。
     */
    private static String findMessage(Throwable e, String keyword) {
        // 最多往下找 10 层，防止 cause 链成环
        Throwable current = e;
        for (int depth = 0; current != null && depth < 10; depth++) {
            String message = current.getMessage();
            if (message != null && message.contains(keyword)) {
                return message;
            }
            if (current.getCause() == current) {
                break;
            }
            current = current.getCause();
        }
        return null;
    }

    /**
     * 取最底层异常的描述，日志里用得上。
     */
    private static String rootMessage(Throwable e) {
        Throwable current = e;
        for (int depth = 0; current != null && depth < 10; depth++) {
            if (current.getCause() == null || current.getCause() == current) {
                return current.getMessage();
            }
            current = current.getCause();
        }
        return e == null ? "" : e.getMessage();
    }

}
