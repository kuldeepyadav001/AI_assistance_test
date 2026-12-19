package ai.arena.apagent.agent;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.restclient.RestClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;

import java.net.http.HttpClient;
import java.time.Duration;

@Configuration
@ConditionalOnProperty(name = "ap-agent.ai.enabled", havingValue = "true")
public class OllamaClientTimeoutConfig {
    @Bean
    RestClientCustomizer ollamaRestClientTimeouts(
            @Value("${ap-agent.ai.timeout-seconds:30}") int timeoutSeconds
    ) {
        if (timeoutSeconds < 1 || timeoutSeconds > 120) {
            throw new IllegalArgumentException("AI timeout must be between 1 and 120 seconds.");
        }
        var httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(Math.min(timeoutSeconds, 5)))
                .build();
        var requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofSeconds(timeoutSeconds));
        return builder -> builder.requestFactory(requestFactory);
    }
}
