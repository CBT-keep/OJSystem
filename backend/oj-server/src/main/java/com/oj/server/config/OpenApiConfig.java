package com.oj.server.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * OpenApi 配置类
 * 用于生成 OpenApi 文档，方便接口测试和使用
 */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI ojOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("OJ 后端 API")
                        .version("1.0.0")
                        .description("校内/班级在线评测系统首期后端接口（开发联调用）"))
                .components(new Components().addSecuritySchemes("bearerAuth", new SecurityScheme()
                        .type(SecurityScheme.Type.HTTP)
                        .scheme("bearer")
                        .bearerFormat("JWT")));
    }
}
