package ai.arena.apagent.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration
public class InfrastructureConfig {
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
