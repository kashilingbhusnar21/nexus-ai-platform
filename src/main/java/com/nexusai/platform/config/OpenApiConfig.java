package com.nexusai.platform.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    private static final String BEARER_SCHEME = "bearerAuth";

    @Bean
    public OpenAPI nexusAiPlatformOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("Nexus AI Platform API")
                        .version("0.1.0-SNAPSHOT")
                        .description("AI-powered reference platform demonstrating chat, streaming, conversation "
                                + "memory, structured output, tool calling, RAG, vector search, MCP, multimodal "
                                + "and AI SQL.")
                        .contact(new Contact().name("Platform Team")))
                .addSecurityItem(new SecurityRequirement().addList(BEARER_SCHEME))
                .components(new Components()
                        .addSecuritySchemes(BEARER_SCHEME,
                                new SecurityScheme()
                                        .type(SecurityScheme.Type.HTTP)
                                        .scheme("bearer")
                                        .bearerFormat("JWT")));
    }
}
