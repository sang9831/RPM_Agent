package com.rpm.jejurun.config;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AnthropicConfig {

    /**
     * ANTHROPIC_API_KEY를 OS 환경변수 또는 backend/.env에서 읽습니다 (application.yml의 app.anthropic.api-key).
     * SDK의 fromEnv()는 OS 환경변수만 보기 때문에 .env 값을 따로 넘깁니다. 키는 서버에만 둡니다.
     */
    @Bean
    public AnthropicClient anthropicClient(@Value("${app.anthropic.api-key:}") String apiKey) {
        AnthropicOkHttpClient.Builder builder = AnthropicOkHttpClient.builder().fromEnv();
        if (!apiKey.isBlank()) builder.apiKey(apiKey);
        return builder.build();
    }
}
