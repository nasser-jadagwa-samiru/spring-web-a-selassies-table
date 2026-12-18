package com.selassies.table.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.servers.Server;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI selassiesTableApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("Selassie's Table: Reservations API")
                        .version("1.1.0")
                        .description("Tables and reservations, plus a retry-safe way to "
                                + "reserve a table (POST /api/booking-requests). Every error uses "
                                + "the ApiError shape; code and alternatives appear only where "
                                + "they apply."))
                .servers(List.of(new Server().url("http://localhost:8080")));
    }
}
