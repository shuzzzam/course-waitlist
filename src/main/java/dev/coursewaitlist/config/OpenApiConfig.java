package dev.coursewaitlist.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {
    @Bean
    OpenAPI courseWaitlistApi() {
        return new OpenAPI().info(new Info().title("CourseWaitlist").version("1.0")
                .description("Admissions and atomic FIFO promotion for one offering."));
    }
}
