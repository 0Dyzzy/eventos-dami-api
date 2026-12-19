package com.eventosdami.api.config;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.util.StringUtils;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

	/** Claim del token que indica el rol del usuario (B2C custom attribute). */
	private static final String CLAIM_ROL = "extension_Role";

	/**
	 * URI del documento JWKS del tenant (paso 6: campo {@code jwks_uri} de la
	 * metadata OIDC). Se usa para validar la firma del token JWT.
	 */
	@Value("${app.security.jwt.jwk-set-uri:https://duocazure20zi.b2clogin.com/duocazure20zi.onmicrosoft.com/discovery/v2.0/keys?p=b2c_1_eventos_dami_login}")
	private String jwkSetUri;

	@Bean
	SecurityFilterChain filterChain(HttpSecurity http,
			JwtAuthenticationConverter jwtAuthenticationConverter) throws Exception {
		http
			.csrf(csrf -> csrf.disable())
			.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
			.authorizeHttpRequests(authorize -> authorize
				.requestMatchers("/health").permitAll()
				// El cliente puede ver la cartelera y comprar entradas.
				.requestMatchers(HttpMethod.GET, "/api/eventos", "/api/eventos/*")
					.hasAnyRole("ADMIN", "CLIENTE")
				.requestMatchers(HttpMethod.POST, "/api/compras")
					.hasAnyRole("ADMIN", "CLIENTE")
				// El cliente puede generar el PDF del resumen, publicarlo para que el
				// consumidor lo suba a S3, descargarlo y consultar el resumen guardado.
				.requestMatchers(HttpMethod.GET,
						"/api/compras/*/resumen",
						"/api/compras/*/resumen/s3",
						"/api/compras/*/resumen/guardado")
					.hasAnyRole("ADMIN", "CLIENTE")
				.requestMatchers(HttpMethod.POST, "/api/compras/*/resumen")
					.hasAnyRole("ADMIN", "CLIENTE")
				// El resto de los endpoints es exclusivo del administrador.
				.anyRequest().hasRole("ADMIN"))
			.oauth2ResourceServer(oauth2 -> oauth2
				.jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter)));
		return http.build();
	}

	/**
	 * Decodifica y valida el JWT con las llaves públicas publicadas en
	 * {@code jwkSetUri} (verifica firma, expiración, etc.).
	 */
	@Bean
	JwtDecoder jwtDecoder() {
		return NimbusJwtDecoder.withJwkSetUri(jwkSetUri).build();
	}

	/**
	 * Convierte el claim {@code extension_Role} en autoridades
	 * {@code ROLE_ADMIN} / {@code ROLE_CLIENTE}. Acepta el claim como texto
	 * ({@code "admin"}) o como arreglo ({@code ["admin"]}) y no distingue
	 * mayúsculas de minúsculas.
	 */
	@Bean
	JwtAuthenticationConverter jwtAuthenticationConverter() {
		JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
		converter.setJwtGrantedAuthoritiesConverter(this::autoridadesDesdeRol);
		return converter;
	}

	private Collection<GrantedAuthority> autoridadesDesdeRol(Jwt jwt) {
		Collection<String> roles = new ArrayList<>();

		Object claim = jwt.getClaim(CLAIM_ROL);
		if (claim instanceof String texto) {
			roles.add(texto);
		}
		else if (claim instanceof Collection<?> valores) {
			for (Object valor : valores) {
				if (valor != null) {
					roles.add(valor.toString());
				}
			}
		}

		List<GrantedAuthority> autoridades = new ArrayList<>();
		for (String valor : roles) {
			for (String rol : valor.split("[,\\s]+")) {
				if (StringUtils.hasText(rol)) {
					String autoridad = "ROLE_" + rol.trim().toUpperCase();
					if (autoridades.stream().noneMatch(a -> a.getAuthority().equals(autoridad))) {
						autoridades.add(new SimpleGrantedAuthority(autoridad));
					}
				}
			}
		}
		return autoridades;
	}

}
