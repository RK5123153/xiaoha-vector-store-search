package com.quanxiaoha.vector.store.config;

import com.quanxiaoha.vector.store.util.ModelErrors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import reactor.core.publisher.Flux;

/**
 * 带备用模型的对话模型装饰器。
 * <p>
 * <b>为什么需要</b>：联网搜索抓回来的网页内容是「不可控输入」，
 * 不同厂商的内容审核口径不一样 —— MiniMax 就遇到过
 * {@code input new_sensitive (1026)} 这种直接拒收整段输入的情况。
 * 换模型（教程里换 qwen-turbo）能绕开，但换模型不应该让整个应用的两套模型配置都改掉。
 * <p>
 * 这里做成装饰器：主模型（MiniMax）先上，失败时自动切到备用模型（百炼 qwen），
 * 对上层完全透明 —— {@code ChatClient}、Advisor、RAG 接口都不知道中间发生过切换。
 *
 * @param primary  主模型
 * @param fallback 备用模型，为 null 时不做切换
 * @Author: CFY
 * @create: 2026-11-24
 */
public class FallbackChatModel implements ChatModel {

    private static final Logger log = LoggerFactory.getLogger(FallbackChatModel.class);

    private final ChatModel primary;
    private final ChatModel fallback;

    public FallbackChatModel(ChatModel primary, ChatModel fallback) {
        this.primary = primary;
        this.fallback = fallback;
    }

    @Override
    public ChatResponse call(Prompt prompt) {
        try {
            return primary.call(prompt);
        } catch (Exception e) {
            if (!canFallback(e)) {
                throw e;
            }
            log.warn("## 主模型调用失败（{}），改用备用模型", ModelErrors.isContentRejected(e) ? "内容审核拒收" : e.getMessage());
            return fallback.call(promptForFallback(prompt));
        }
    }

    @Override
    public Flux<ChatResponse> stream(Prompt prompt) {
        return primary.stream(prompt)
                .onErrorResume(e -> {
                    if (!canFallback(e)) {
                        return Flux.error(e);
                    }
                    log.warn("## 主模型调用失败（{}），改用备用模型",
                            ModelErrors.isContentRejected(e) ? "内容审核拒收" : e.getMessage());
                    return fallback.stream(promptForFallback(prompt));
                });
    }

    /**
     * 把主模型的参数原样透出去。
     * <p>
     * <b>这一步千万别漏</b>：{@code ChatModel.getOptions()} 的默认实现返回的是
     * <b>空</b> {@code ChatOptions}，不转发的话，ChatClient 合并参数时
     * 会把模型名（MiniMax-M3）、max_tokens、temperature 全丢掉，
     * 客户端只能用自己兜底的默认模型 —— 表现就是「模型答非所问、吐出推理过程」。
     */
    @Override
    public ChatOptions getOptions() {
        return primary.getOptions();
    }

    @Override
    public ChatOptions getDefaultOptions() {
        return primary.getDefaultOptions();
    }

    /**
     * 是否可以切换到备用模型。
     */
    private boolean canFallback(Throwable e) {
        // 没有备用模型就没什么可切的
        return fallback != null;
    }

    /**
     * 换成备用模型的参数重新组装提示词。
     * <p>
     * 关键点：两个厂商的 {@link ChatOptions} 不通用（模型名、参数都不一样），
     * 直接把主模型的 options 带过去会让备用模型用错模型名，
     * 所以这里换成<b>备用模型自己的默认参数</b>，只保留消息内容。
     */
    private Prompt promptForFallback(Prompt prompt) {
        ChatOptions options = fallback.getDefaultOptions();
        if (options == null) {
            return new Prompt(prompt.getInstructions());
        }
        return new Prompt(prompt.getInstructions(), options);
    }

}
