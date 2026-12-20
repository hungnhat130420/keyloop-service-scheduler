package com.servicescheduler.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI serviceSchedulerOpenApi() {
        return new OpenAPI().info(new Info()
                .title("Unified Service Scheduler API")
                .version("1.0.0")
                .description("Book service appointments that reserve a qualified technician and a service bay."));
    }
}
