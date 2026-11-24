package com.quanxiaoha.vector.store.config;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.web.servlet.config.annotation.AsyncSupportConfigurer;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Spring MVC 异步支持配置。
 * <p>
 * 项目里 {@code /rag/generateStream}、{@code /network/askStream}、{@code /network/chat}
 * 都是 {@code Flux<String>} 流式接口，由 Spring MVC 异步处理。
 * <p>
 * <b>为什么必须显式指定执行器</b>：Spring MVC 找异步执行器用的是
 * {@code getBeanProvider(AsyncTaskExecutor.class).getIfUnique()}，要求<b>全局唯一</b>。
 * 本项目为了抓网页、解析 HTML 定义了两个 {@code ThreadPoolTaskExecutor}，
 * 「唯一」就不成立了，MVC 会退回到默认的 {@code SimpleAsyncTaskExecutor} ——
 * 那是<b>每个请求新建一个线程</b>的实现，并发一上来就是灾难，启动日志里也会打警告：
 * <pre>
 * Performing asynchronous handling through the default Spring MVC SimpleAsyncTaskExecutor.
 * This executor is not suitable for production use under load.
 * </pre>
 * 这里显式告诉 MVC 用哪个池子。
 *
 * @Author: CFY
 * @create: 2026-11-24
 */
@Configuration
public class WebMvcAsyncConfig implements WebMvcConfigurer {

    /**
     * 异步请求超时时间（毫秒）。
     * <p>
     * 流式接口要先联网搜索、抓网页、调大模型，第一个字出来之前可能要几十秒，
     * 这里给足余量，免得刚把耗时活干完连接就被容器掐了。
     */
    private static final long ASYNC_TIMEOUT_MILLIS = 300_000L;

    private final ThreadPoolTaskExecutor mvcAsyncExecutor;

    public WebMvcAsyncConfig(@Qualifier("mvcAsyncExecutor") ThreadPoolTaskExecutor mvcAsyncExecutor) {
        this.mvcAsyncExecutor = mvcAsyncExecutor;
    }

    @Override
    public void configureAsyncSupport(AsyncSupportConfigurer configurer) {
        configurer.setTaskExecutor(mvcAsyncExecutor);
        configurer.setDefaultTimeout(ASYNC_TIMEOUT_MILLIS);
    }

}
