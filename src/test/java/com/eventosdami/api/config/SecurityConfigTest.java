package com.eventosdami.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;

class SecurityConfigTest {

	private final JwtAuthenticationConverter converter = new SecurityConfig().jwtAuthenticationConverter();

	@Test
	void convierteElClaimExtensionRoleEnAutoridadAdmin() {
		Jwt jwt = jwtConRol("admin");

		assertThat(authorities(jwt)).containsExactly("ROLE_ADMIN");
	}

	@Test
	void convierteElClaimExtensionRoleEnAutoridadCliente() {
		Jwt jwt = jwtConRol("cliente");

		assertThat(authorities(jwt)).containsExactly("ROLE_CLIENTE");
	}

	@Test
	void aceptaElClaimComoArregloYSinImportarMayusculas() {
		Jwt jwt = Jwt.withTokenValue("token")
				.header("alg", "none")
				.claim("extension_Role", List.of("Admin", "CLIENTE"))
				.build();

		assertThat(authorities(jwt)).containsExactly("ROLE_ADMIN", "ROLE_CLIENTE");
	}

	@Test
	void sinClaimDeRolNoOtorgaAutoridades() {
		Jwt jwt = Jwt.withTokenValue("token")
				.header("alg", "none")
				.claim("sub", "usuario")
				.build();

		assertThat(authorities(jwt)).isEmpty();
	}

	private Jwt jwtConRol(String rol) {
		return Jwt.withTokenValue("token")
				.header("alg", "none")
				.claim("extension_Role", rol)
				.build();
	}

	private List<String> authorities(Jwt jwt) {
		AbstractAuthenticationToken token = converter.convert(jwt);
		return token.getAuthorities().stream()
				.map(GrantedAuthority::getAuthority)
				.filter(a -> a.startsWith("ROLE_"))
				.sorted()
				.toList();
	}

}
