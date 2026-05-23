package com.rippletalk.config;

import io.swagger.v3.oas.models.*;
import io.swagger.v3.oas.models.info.*;
import io.swagger.v3.oas.models.security.*;
import io.swagger.v3.oas.models.servers.Server;
import io.swagger.v3.oas.models.tags.Tag;
import org.springdoc.core.models.GroupedOpenApi;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
public class OpenApiConfig {

    @Value("${server.port:8080}")
    private String serverPort;


    @Bean
    public OpenAPI openAPI() {
        return new OpenAPI()
                .info(apiInfo())
                .servers(servers())
                .components(securityComponents())
                .security(List.of(new SecurityRequirement().addList("BearerAuth")))
                .tags(apiTags());
    }


    @Bean
    public GroupedOpenApi v1AllApi() {
        return GroupedOpenApi.builder()
                .group("v1 — All endpoints")
                .pathsToMatch(ApiVersionConstants.V1 + "/**")
                .build();
    }

    @Bean
    public GroupedOpenApi v1AuthApi() {
        return GroupedOpenApi.builder()
                .group("v1 — Authentication")
                .pathsToMatch(ApiVersionConstants.V1_AUTH + "/**")
                .build();
    }

    @Bean
    public GroupedOpenApi v1MessagingApi() {
        return GroupedOpenApi.builder()
                .group("v1 — Messaging")
                .pathsToMatch(ApiVersionConstants.V1_MESSAGES + "/**")
                .build();
    }

    @Bean
    public GroupedOpenApi v1GroupsApi() {
        return GroupedOpenApi.builder()
                .group("v1 — Groups")
                .pathsToMatch(ApiVersionConstants.V1_GROUPS + "/**")
                .build();
    }


    private Info apiInfo() {
        return new Info()
                .title("Ripple Talk — Real-Time Chat API")
                .description("""
                        ## Overview
                        A production-grade real-time chat API built with **Spring Boot 3** and **WebSocket / STOMP**.

                        ### API Versioning
                        All REST endpoints are versioned via the URL path prefix `/api/v1/`.
                        When breaking changes are introduced, a new version (`/api/v2/`) will be added
                        while `/api/v1/` remains supported for a transition period.

                        | Version | Status | Base path |
                        |---------|--------|-----------|
                        | v1 | ✅ Current | `/api/v1/` |
                        | v2 | 🔜 Planned | `/api/v2/` |

                        ### Key features
                        - 🔐 JWT authentication with refresh-token rotation
                        - 💬 1-to-1 private messaging via WebSocket user queues
                        - 👥 Group messaging via pub/sub topics (up to 256 members)
                        - 📨 Read receipts, typing indicators, message edit & delete
                        - 🛡️ Token-bucket rate limiting (Bucket4j)
                        - 📍 Presence tracking via Redis TTL

                        ### Authentication
                        1. Call **POST /api/v1/auth/login** or **POST /api/v1/auth/register**.
                        2. Copy the `accessToken` from the response.
                        3. Click **Authorize 🔒** and enter `Bearer <token>`.

                        ### WebSocket
                        Connect to `ws://localhost:8080/ws-chat` using SockJS + STOMP.
                        Pass your access token in the `Authorization` STOMP header on CONNECT.
                        """)
                .version("1.0.0")
                .contact(new Contact()
                        .name("Ripple Talk Team")
                        .email("api-support@rippletalk.com")
                        .url("https://github.com/rippletalk/ripple-talk"))
                .license(new License()
                        .name("MIT License")
                        .url("https://opensource.org/licenses/MIT"));
    }

    private List<Server> servers() {
        return List.of(
                new Server()
                        .url("http://localhost:" + serverPort)
                        .description("Local development server"),
                new Server()
                        .url("https://api.rippletalk.com")
                        .description("Production server")
        );
    }

    private Components securityComponents() {
        return new Components()
                .addSecuritySchemes("BearerAuth",
                        new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .name("BearerAuth")
                                .description(
                                        "JWT access token obtained from **POST /api/v1/auth/login** or " +
                                        "**POST /api/v1/auth/register**. Prefix with `Bearer `. " +
                                        "Tokens expire after **15 minutes** — use **POST /api/v1/auth/refresh** " +
                                        "to get a new one without re-authenticating."));
    }

    private List<Tag> apiTags() {
        return List.of(
                new Tag().name("Authentication")
                        .description("Public endpoints — no Bearer token required. Base: `/api/v1/auth`"),
                new Tag().name("Messages")
                        .description("Conversation history, edit and delete. Real-time delivery over WebSocket. Base: `/api/v1/messages`"),
                new Tag().name("Groups")
                        .description("Group management: create, members, roles, invite links. Base: `/api/v1/groups`")
        );
    }
}
