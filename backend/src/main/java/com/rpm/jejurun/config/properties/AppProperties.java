package com.rpm.jejurun.config.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app")
public record AppProperties(
        String frontendOrigin,
        String dataDir,
        Agent agent,
        double defaultPaceMinPerKm,
        PublicData publicData,
        Kakao kakao
) {
    public record Agent(String model, long maxTokens, int maxToolCalls) {}

    public record PublicData(String serviceKey) {}

    public record Kakao(String restApiKey) {}
}
