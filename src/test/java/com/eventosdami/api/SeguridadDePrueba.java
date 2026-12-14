package com.eventosdami.api;

/**
 * Datos compartidos por las pruebas que levantan la aplicación completa y, por
 * tanto, necesitan el {@code JwtDecoder} que exige {@code SecurityConfig}.
 * <p>
 * La URI está fingida y nunca se consulta: {@code NimbusJwtDecoder} resuelve las
 * llaves al validar un token real, y aquí nadie valida uno (las pruebas entran con
 * el post-procesador {@code jwt()} de spring-security-test). Solo hace falta que el
 * bean exista para que la cadena de seguridad se pueda construir.
 */
public final class SeguridadDePrueba {

	/**
	 * Propiedad lista para {@code @SpringBootTest(properties = SeguridadDePrueba.JWKS)}.
	 */
	public static final String JWKS =
			"spring.security.oauth2.resourceserver.jwt.jwk-set-uri="
			+ "https://duoc-test.b2clogin.com/duoc-test.onmicrosoft.com/discovery/v2.0/keys?p=B2C_Test";

	private SeguridadDePrueba() {
	}

}
