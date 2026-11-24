package com.quanxiaoha.vector.store.config;

import org.springframework.ai.anthropic.AnthropicChatModel;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * ChatClient 配置。
 * <p>
 * 对话模型走 MiniMax 的 Anthropic 兼容接口（base-url = https://api.minimaxi.com/anthropic）。
 * 这里显式指定 {@link AnthropicChatModel} 而不是笼统的 ChatModel，
 * 避免和向量模型用的 OpenAI 兼容客户端产生多个候选导致注入歧义。
 * <p>
 * 如果配置了 OpenAI 兼容的对话模型（{@code spring.ai.openai.chat.model}），
 * 会把它作为<b>备用模型</b>：主模型因为内容审核拒收、或服务端出错时自动切换，
 * 细节见 {@link FallbackChatModel}。
 *
 * @Author: CFY
 * @create: 2026-11-22
 */
@Configuration
public class ChatClientConfig {

    private static final Logger log = LoggerFactory.getLogger(ChatClientConfig.class);

    /**
     * 初始化 ChatClient 客户端。
     * <p>
     * 默认只有 MiniMax 一个对话模型。项目里的百炼 API Key 是给向量模型用的、额度有限，
     * <b>默认不拿它做对话</b>；需要备用模型时，把 {@code app.model.fallback-enabled} 打开，
     * 并确保 {@code spring.ai.openai.chat.model} 指向一个可用模型。
     * <p>
     * 备用模型的作用：联网搜索抓回来的网页内容不可控，不同厂商的内容审核口径不一样，
     * MiniMax 拒收（{@code input new_sensitive}）时能自动切到另一家，接口不至于整个挂掉。
     *
     * @param anthropicChatModel MiniMax 对话模型
     * @param openAiChatModel    备用对话模型
     * @param fallbackEnabled    是否启用备用模型
     * @return ChatClient
     */
    @Bean
    @Primary
    public ChatClient chatClient(AnthropicChatModel anthropicChatModel,
                                 ObjectProvider<OpenAiChatModel> openAiChatModel,
                                 @Value("${app.model.fallback-enabled:false}") boolean fallbackEnabled) {
        OpenAiChatModel fallback = fallbackEnabled ? openAiChatModel.getIfAvailable() : null;
        if (fallback != null) {
            log.info("## 对话模型：MiniMax（主）+ OpenAI 兼容（备用）");
            return ChatClient.builder(new FallbackChatModel(anthropicChatModel, fallback)).build();
        }
        log.info("## 对话模型：MiniMax（未启用备用模型）");
        return ChatClient.builder(anthropicChatModel).build();
    }

}
