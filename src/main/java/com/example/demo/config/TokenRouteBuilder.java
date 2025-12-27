package com.example.demo.config;

import org.apache.camel.builder.RouteBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Base64;

@Component
public class TokenRouteBuilder extends RouteBuilder {

    @Value("{{keycloak.token-url}}")
    private String keycloakTokenUrl;

    @Value("{{secure.endpoint}}")
    private String secureEndpoint;

    @Override
    public void configure() throws Exception {
        restConfiguration()
                .component("servlet")
                .bindingMode("off")
                .port(8084)
                .contextPath("/") // Explicitly set to root context
                .apiContextPath("/api-doc")
                .apiProperty("api.title", "Demo API")
                .apiProperty("api.version", "1.0.0");

        rest("/start")
                .get()
                .description("Get access token from Keycloak using basic auth credentials")
                .produces("application/json")
                .to("direct:getToken");

        from("direct:getToken")
                .process(exchange -> {
                    String authHeader = exchange.getIn().getHeader("Authorization", String.class);
                    if (authHeader != null && authHeader.startsWith("Basic ")) {
                        String base64Credentials = authHeader.substring("Basic ".length());
                        String credentials = new String(Base64.getDecoder().decode(base64Credentials));
                        String[] parts = credentials.split(":", 2);
                        if (parts.length == 2) {
                            String clientId = parts[0];
                            String clientSecret = parts[1];

                            exchange.getIn().setHeader("Content-Type", "application/x-www-form-urlencoded");
                            exchange.getIn().setHeader("Authorization",
                                    "Basic " + Base64.getEncoder().encodeToString(
                                            (clientId + ":" + clientSecret).getBytes()));
                        }
                    }
                })
                .to("direct:fetchKeycloakToken")
                .to("direct:callSecureEndpoint");

        from("direct:fetchKeycloakToken")
                .setBody(constant("grant_type=client_credentials"))
                .toD(keycloakTokenUrl + "?bridgeEndpoint=true&throwExceptionOnFailure=false&httpMethod=POST")
                .process(exchange -> {
                    String response = exchange.getIn().getBody(String.class);
                    if (response != null && response.contains("\"access_token\":\"")) {
                        int start = response.indexOf("\"access_token\":\"");
                        if (start != -1) {
                            start += "\"access_token\":\"".length();
                            int end = response.indexOf("\"", start);
                            if (end != -1) {
                                String token = response.substring(start, end);
                                exchange.getIn().setBody(token);
                            }
                        }
                    }
                });

        from("direct:callSecureEndpoint")
                .setHeader("Authorization", simple("Bearer ${body}"))
                .toD(secureEndpoint + "?bridgeEndpoint=true&throwExceptionOnFailure=false");
    }
}