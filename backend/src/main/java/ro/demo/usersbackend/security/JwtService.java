package ro.demo.usersbackend.security;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

@Service
public class JwtService {

	private final JwtEncoder encoder;

	public JwtService(JwtEncoder encoder) {
		this.encoder = encoder;
	}

	public String createToken(String username, String ip, String host, String workplace, List<String> windows,
			boolean administration) {
		Instant now = Instant.now();
		JwtClaimsSet.Builder builder = JwtClaimsSet.builder().subject(username).issuedAt(now)
				.expiresAt(now.plus(8, ChronoUnit.HOURS)).claim("ip", ip).claim("windows", windows)
				.claim("administration", administration);
		if (host != null) {
			builder.claim("host", host);
		}
		if (workplace != null) {
			builder.claim("workplace", workplace);
		}
		JwtClaimsSet claims = builder.build();
		return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
				.getTokenValue();
	}
}
