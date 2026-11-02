package com.portfolio.taskqueue.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI taskQueueOpenApi() {
        return new OpenAPI()
                .info(
                        new Info()
                                .title("Simple Task Queue API")
                                .version("1.0")
                                .description(
                                        "API REST para enfileiramento e processamento simulado de tarefas em background.")
                                .contact(
                                        new Contact()
                                                .name("Augusto Emiliano")
                                                .url("https://github.com/augustoemiliano")));
    }
}
