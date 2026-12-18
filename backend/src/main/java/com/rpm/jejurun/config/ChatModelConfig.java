package com.rpm.jejurun.config;

import com.rpm.jejurun.config.properties.AppProperties;
import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.rpm.jejurun.agent.llm.AnthropicChatModel;
import com.rpm.jejurun.agent.llm.ChatModel;
import com.rpm.jejurun.agent.llm.GeminiChatModel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 에이전트가 쓸 AI 모델 고르기 (application.yml의 app.agent.provider, 환경변수 AGENT_PROVIDER).
 *  - anthropic: Claude API (ANTHROPIC_API_KEY, 유료)
 *  - gemini:    Google Gemini API (GEMINI_API_KEY, AI Studio 무료 티어 있음)
 *  - 비워 두면: Gemini 키만 있으면 gemini, 아니면 anthropic
 */
@Configuration
public class ChatModelConfig {

    private static final Logger log = LoggerFactory.getLogger(ChatModelConfig.class);

    /**
     * ANTHROPIC_API_KEY를 OS 환경변수 또는 backend/.env에서 읽습니다 (application.yml의 app.anthropic.api-key).
     * SDK의 fromEnv()는 OS 환경변수만 보기 때문에 .env 값을 따로 넘깁니다. 키는 서버에만 둡니다.
     */
    @Bean
    public AnthropicClient anthropicClient(@Value("${app.anthropic.api-key:}") String apiKey) {
        AnthropicOkHttpClient.Builder builder = AnthropicOkHttpClient.builder().fromEnv()
                .timeout(java.time.Duration.ofSeconds(60))   // #14: Gemini와 같은 기준
                .maxRetries(1);
        if (!apiKey.isBlank()) builder.apiKey(apiKey);
        return builder.build();
    }

    @Bean
    public ChatModel chatModel(AppProperties props, AnthropicClient anthropic,
                               @Value("${app.agent.provider:}") String provider,
                               @Value("${app.anthropic.api-key:}") String anthropicKey,
                               @Value("${app.gemini.api-key:}") String geminiKey,
                               @Value("${app.gemini.model:}") String geminiModel,
                               @Value("${app.gemini.temperature:}") String geminiTemperature,
                               @Value("${app.gemini.thinking-level:}") String geminiThinkingLevel) {
        String chosen = provider.isBlank()
                ? (!geminiKey.isBlank() && anthropicKey.isBlank() ? "gemini" : "anthropic")
                : provider.trim().toLowerCase();
        ChatModel model = switch (chosen) {
            case "gemini" -> {
                if (geminiKey.isBlank()) {
                    log.warn("AGENT_PROVIDER=gemini인데 GEMINI_API_KEY가 없어요. /api/chat이 실패합니다.");
                }
                Double temperature = geminiTemperature.isBlank() ? null : Double.valueOf(geminiTemperature.trim());
                String thinkingLevel = geminiThinkingLevel.isBlank() ? null : geminiThinkingLevel.trim();
                yield new GeminiChatModel(geminiKey, geminiModel, (int) props.agent().maxTokens(), temperature, thinkingLevel);
            }
            case "anthropic" -> new AnthropicChatModel(anthropic, props.agent().model(), props.agent().maxTokens());
            default -> throw new IllegalStateException("AGENT_PROVIDER는 anthropic 또는 gemini: " + provider);
        };
        log.info("에이전트 모델: {}", model.name());
        return model;
    }
}
