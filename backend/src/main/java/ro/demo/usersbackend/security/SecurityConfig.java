package ro.demo.usersbackend.security;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import com.nimbusds.jose.jwk.source.ImmutableSecret;

import ro.demo.usersbackend.service.WorkplaceService;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

	private static final List<String> COMMON_PATHS = List.of("POST /api/accounts/heartbeat",
			"POST /api/accounts/logout", "/api/log/**");
	private static final Map<String, List<String>> WINDOW_PATHS = Map.of("transport",
			List.of("/api/transport-orders/**"), "toteTransport", List.of("/api/transport-orders/**"), "receiving",
			List.of("/api/receiving/**", "GET /api/data/ReceivingOrder/**", "GET /api/dialogs/**"), "decanting",
			List.of("/api/decanting/**"), "shipping", List.of("/api/shipping/**"), "inventory",
			List.of("/api/inventory-orders/**", "GET /api/data/Article/**", "GET /api/data/ArticlePackagingUnitType/**",
					"GET /api/data/PackagingUnitType/**", "GET /api/data/StockItem/**", "GET /api/data/LoadUnit/**"),
			WorkplaceService.PICKING_WINDOW, List.of("/api/sim-picking/**", "/api/picking/**"), "qualityCheck",
			List.of("/api/quality-check/**"));
	private static final AntPathMatcher MATCHER = new AntPathMatcher();

	@Bean
	SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
		return http.csrf(csrf -> csrf.disable()).cors(Customizer.withDefaults())
				.sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
				.authorizeHttpRequests(a -> a.requestMatchers("/error", "/auth/**", "/api/events/subscribe").permitAll()
						.anyRequest()
						.access((authentication,
								context) -> new AuthorizationDecision(isAllowed(authentication.get(),
										context.getRequest().getMethod(), context.getRequest().getRequestURI()))))
				.oauth2ResourceServer(o -> o.jwt(Customizer.withDefaults())).build();
	}

	private static boolean isAllowed(Authentication authentication, String method, String path) {
		if (!(authentication instanceof JwtAuthenticationToken jwt)) {
			return false;
		}
		if (COMMON_PATHS.stream().anyMatch(rule -> matches(rule, method, path))) {
			return true;
		}
		String workplace = jwt.getToken().getClaimAsString("workplace");
		if (workplace == null && Boolean.TRUE.equals(jwt.getToken().getClaimAsBoolean("administration"))) {
			return true;
		}
		List<String> windows = workplace != null ? List.of(WorkplaceService.windowOf(workplace))
				: jwt.getToken().getClaimAsStringList("windows");
		if (windows == null) {
			return false;
		}
		return windows.stream().flatMap(window -> WINDOW_PATHS.getOrDefault(window, List.of()).stream())
				.anyMatch(rule -> matches(rule, method, path));
	}

	private static boolean matches(String rule, String method, String path) {
		int space = rule.indexOf(' ');
		if (space < 0) {
			return MATCHER.match(rule, path);
		}
		return rule.substring(0, space).equals(method) && MATCHER.match(rule.substring(space + 1), path);
	}

	@Bean
	CorsConfigurationSource corsConfigurationSource() {
		CorsConfiguration config = new CorsConfiguration();
		// CORS pentru tot backend-ul (nu mai punem @CrossOrigin pe controllere):
		// orice pc din retea care deschide aplicatia web de pe portul 4200 (vezi
		// api.config.ts),
		// ca sa mearga cand un singur om hosteaza pentru toata echipa
		config.setAllowedOriginPatterns(List.of("http://*:4200"));
		config.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE"));
		config.setAllowedHeaders(List.of("Authorization", "Content-Type"));
		UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
		source.registerCorsConfiguration("/**", config);
		return source;
	}

	@Bean
	PasswordEncoder passwordEncoder() {
		return new BCryptPasswordEncoder();
	}

	@Bean
	SecretKey jwtSecretKey(@Value("${app.jwt.secret}") String secret) {
		return new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
	}

	@Bean
	JwtEncoder jwtEncoder(SecretKey key) {
		return new NimbusJwtEncoder(new ImmutableSecret<>(key));
	}

	@Bean
	JwtDecoder jwtDecoder(SecretKey key) {
		return NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
	}
}
