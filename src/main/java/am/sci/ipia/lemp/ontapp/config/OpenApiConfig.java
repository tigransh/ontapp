package am.sci.ipia.lemp.ontapp.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.servers.Server;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI customOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("LEMP Ontology Application API")
                        .description("REST API for LEMP ontology application with SPARQL querying, knowledge chunk processing, and RDF visualization")
                        .version("1.0.0")
                        .contact(new Contact()
                                .name("LEMP Team")
                                .email("lemp@example.com"))
                        .license(new License()
                                .name("MIT License")
                                .url("https://opensource.org/licenses/MIT")))
                .servers(List.of(
                        new Server()
                                .url("http://localhost:8080")
                                .description("Development server"),
                        new Server()
                                .url("https://api.lemp.example.com")
                                .description("Production server")
                ));
    }
}
