package com.hookahmixer.mix;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;

@Configuration
class ClaudeConfig {

    /** Lazy, so that the catalogue works without Claude credentials. */
    @Bean
    @Lazy
    AnthropicClient anthropicClient(@Value("${mixologist.api-key}") String apiKey) {
        if (apiKey.isBlank()) {
            return AnthropicOkHttpClient.fromEnv(); // uses the "ant auth login" profile
        }
        return AnthropicOkHttpClient.builder().fromEnv().apiKey(apiKey).build();
    }
}
