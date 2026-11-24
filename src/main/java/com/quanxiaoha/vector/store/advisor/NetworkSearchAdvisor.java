package com.quanxiaoha.vector.store.advisor;

import com.quanxiaoha.vector.store.model.SearchResult;
import com.quanxiaoha.vector.store.service.NetworkSearchAssistantService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.AdvisorChain;
import org.springframework.ai.chat.client.advisor.api.BaseAdvisor;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * 联网搜索 Advisor：在把请求交给大模型之前，先联网搜一轮，把网页正文拼成「增强提示词」。
 * <p>
 * 实现 {@link BaseAdvisor} 而不是只实现 {@code StreamAdvisor}，好处有两个：
 * <ul>
 *   <li><b>流式与非流式都能用</b>：{@code BaseAdvisor} 同时实现了 {@code CallAdvisor} 和
 *       {@code StreamAdvisor}，非流式的 {@code /network/ask} 也能挂上它；</li>
 *   <li><b>不阻塞请求线程</b>：{@code BaseAdvisor} 默认把 {@link #before} 放到
 *       {@code Schedulers.boundedElastic()} 上执行。联网搜索 + 抓网页是几十秒的阻塞操作，
 *       放在请求线程里会把 Tomcat 的工作线程占死。</li>
 * </ul>
 * 提示词模板复用 {@code resources/prompts/network-search.st}，
 * 与 {@code /network/ask} 用的是同一份模板和同一套上下文拼装逻辑。
 *
 * @Author: CFY
 * @create: 2026-11-23
 */
@Component
public class NetworkSearchAdvisor implements BaseAdvisor {

    private static final Logger log = LoggerFactory.getLogger(NetworkSearchAdvisor.class);

    private final NetworkSearchAssistantService assistantService;

    public NetworkSearchAdvisor(NetworkSearchAssistantService assistantService) {
        this.assistantService = assistantService;
    }

    /**
     * 增强提示词：先联网搜索、抓正文、拼上下文，再把请求交给下一个 Advisor。
     * <p>
     * 联网搜索是「锦上添花」而不是「非做不可」：抓不到网页正文时原样放行，
     * 出异常也不让整个请求失败 —— 退化成普通问答总比直接报错强。
     *
     * @param request 原始请求
     * @param chain   Advisor 链
     * @return 替换了 user 消息的请求
     */
    @Override
    public ChatClientRequest before(ChatClientRequest request, AdvisorChain chain) {
        try {
            Prompt prompt = request.prompt();
            UserMessage userMessage = prompt.getUserMessage();
            if (userMessage == null || !StringUtils.hasText(userMessage.getText())) {
                return request;
            }
            String question = userMessage.getText();

            // 搜索 + 并发抓取网页正文
            List<SearchResult> pages = assistantService.searchPages(question);
            if (!hasContent(pages)) {
                log.warn("## 问题[{}]没抓到网页正文，用原问题提问", question);
                return request;
            }

            // 拼上下文 + 渲染提示词模板
            String enhanced = assistantService.buildPrompt(question, pages);
            log.info("## 增强提示词长度：{} 字符", enhanced.length());
            log.debug("## 增强提示词：\n{}", enhanced);

            // 保留原有的 system 消息，只把 user 消息换成增强后的
            List<Message> messages = new ArrayList<>(prompt.getSystemMessages());
            messages.add(new UserMessage(enhanced));
            // 用 mutate() 改，而不是 ChatClientRequest.builder() 重建 —— 后者会把请求里的
            // context、options 等信息全丢掉
            return request.mutate().prompt(new Prompt(messages)).build();
        } catch (Exception e) {
            log.warn("## 联网搜索增强失败，退化成普通问答：{}", e.getMessage());
            return request;
        }
    }

    @Override
    public ChatClientResponse after(ChatClientResponse response, AdvisorChain chain) {
        return response;
    }

    @Override
    public String getName() {
        return this.getClass().getSimpleName();
    }

    @Override
    public int getOrder() {
        return 1; // order 值越小，越先执行
    }

    private boolean hasContent(List<SearchResult> pages) {
        return pages != null && pages.stream().anyMatch(p -> p.pageContent() != null && !p.pageContent().isBlank());
    }

}
