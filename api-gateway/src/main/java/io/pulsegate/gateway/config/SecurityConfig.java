package io.pulsegate.gateway.config;

import io.pulsegate.gateway.security.ApiKeyAuthenticationConverter;
import io.pulsegate.gateway.security.ApiKeyAuthenticationManager;
import io.pulsegate.gateway.security.ApiKeyVerificationClient;
import io.pulsegate.gateway.security.JsonErrorWriter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.SecurityWebFiltersOrder;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.ServerAuthenticationEntryPoint;
import org.springframework.security.web.server.authentication.AuthenticationWebFilter;
import org.springframework.security.web.server.authentication.ServerAuthenticationEntryPointFailureHandler;
import org.springframework.security.web.server.authorization.ServerAccessDeniedHandler;
import org.springframework.security.web.server.context.NoOpServerSecurityContextRepository;
import org.springframework.security.web.server.savedrequest.NoOpServerRequestCache;

@Configuration
@EnableWebFluxSecurity
public class SecurityConfig {

    static final String USER_SCOPE = "SCOPE_user";

    @Bean
    SecurityWebFilterChain securityWebFilterChain(ServerHttpSecurity http, ApiKeyVerificationClient apiKeyVerificationClient) {
        ServerAuthenticationEntryPoint entryPoint = (exchange, exception) ->
                JsonErrorWriter.write(exchange, HttpStatus.UNAUTHORIZED, exception.getMessage());
        ServerAccessDeniedHandler accessDeniedHandler = (exchange, exception) ->
                JsonErrorWriter.write(exchange, HttpStatus.FORBIDDEN, "Credential is not permitted to access this resource");

        AuthenticationWebFilter apiKeyFilter = new AuthenticationWebFilter(new ApiKeyAuthenticationManager(apiKeyVerificationClient));
        apiKeyFilter.setServerAuthenticationConverter(new ApiKeyAuthenticationConverter());
        apiKeyFilter.setAuthenticationFailureHandler(new ServerAuthenticationEntryPointFailureHandler(entryPoint));

        return http
                .csrf(ServerHttpSecurity.CsrfSpec::disable)
                .httpBasic(ServerHttpSecurity.HttpBasicSpec::disable)
                .formLogin(ServerHttpSecurity.FormLoginSpec::disable)
                .logout(ServerHttpSecurity.LogoutSpec::disable)
                .requestCache(cache -> cache.requestCache(NoOpServerRequestCache.getInstance()))
                .securityContextRepository(NoOpServerSecurityContextRepository.getInstance())
                .authorizeExchange(exchanges -> exchanges
                        .pathMatchers(HttpMethod.OPTIONS).permitAll()
                        .pathMatchers(HttpMethod.POST, "/api/auth/register", "/api/auth/login").permitAll()
                        .pathMatchers("/actuator/health/**", "/actuator/info", "/actuator/prometheus").permitAll()
                        // API keys are meant for automation against monitoring data, so they
                        // must never be able to mint more keys or manage workspace membership.
                        .pathMatchers("/api/auth/**", "/api/workspaces/**").hasAuthority(USER_SCOPE)
                        .pathMatchers("/api/**").authenticated()
                        .anyExchange().denyAll())
                .addFilterBefore(apiKeyFilter, SecurityWebFiltersOrder.AUTHENTICATION)
                .oauth2ResourceServer(resourceServer -> resourceServer
                        .jwt(Customizer.withDefaults())
                        .authenticationEntryPoint(entryPoint))
                .exceptionHandling(handling -> handling
                        .authenticationEntryPoint(entryPoint)
                        .accessDeniedHandler(accessDeniedHandler))
                .build();
    }

    /**
     * The decoder caches the auth service's JWK set and only refetches it when
     * a token arrives with an unknown key id, so validation is local for every
     * request after the first.
     */
    @Bean
    ReactiveJwtDecoder reactiveJwtDecoder(GatewaySecurityProperties properties) {
        NimbusReactiveJwtDecoder decoder = NimbusReactiveJwtDecoder
                .withJwkSetUri(properties.jwt().jwkSetUri())
                .jwsAlgorithm(SignatureAlgorithm.RS256)
                .build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(properties.jwt().issuer()));
        return decoder;
    }
}
