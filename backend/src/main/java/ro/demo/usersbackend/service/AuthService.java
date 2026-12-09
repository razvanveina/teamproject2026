package ro.demo.usersbackend.service;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import org.hibernate.Session;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import ro.demo.usersbackend.common.Constants;
import ro.demo.usersbackend.core.persistence.WithSessionAndTransaction;
import ro.demo.usersbackend.dto.AuthResponse;
import ro.demo.usersbackend.dto.LoginRequest;
import ro.demo.usersbackend.entity.Account;
import ro.demo.usersbackend.entity.Role;
import ro.demo.usersbackend.repository.AccountRepository;
import ro.demo.usersbackend.security.JwtService;

@Service
public class AuthService {
	// ferestrele aplicatiei; fiecare are un rol cu acelasi nume
	public static final List<String> ALL_WINDOWS = List.of("receiving", "decanting", "transport", "toteTransport",
			"shipping", "inventory", WorkplaceService.PICKING_WINDOW, "qualityCheck");

	private final PasswordEncoder encoder;
	private final JwtService jwtService;
	private final WorkplaceService workplaceService;

	public AuthService(PasswordEncoder encoder, JwtService jwtService, WorkplaceService workplaceService) {
		this.encoder = encoder;
		this.jwtService = jwtService;
		this.workplaceService = workplaceService;
	}

	public AuthResponse login(LoginRequest request, String remoteAddress) {
		String workplace = workplaceService.findNameFor(remoteAddress);
		String window = WorkplaceService.windowOf(workplace);
		List<Role> roles = new WithSessionAndTransaction<List<Role>>() {
			@Override
			protected void executeBusinessLogic(Session session) {
				Account found = new AccountRepository(session).findByUsername(request.username())
						.filter(a -> encoder.matches(request.password(), a.getPasswordHash())).orElse(null);
				if (found == null) {
					setReturnValue(null);
					return;
				}
				// copie incarcata cat timp sesiunea e deschisa
				List<Role> accountRoles = new ArrayList<>(found.getRoles());
				if (isPermitted(accountRoles, window)) {
					found.setLastSeen(LocalDateTime.now());
				}
				setReturnValue(accountRoles);
			}
		}.run();
		if (roles == null) {
			throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "invalid credentials");
		}
		String username = request.username();
		if (windowsOf(roles).isEmpty()) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN,
					"Account " + username + " has no roles. Ask an administrator to assign one.");
		}
		if (!isPermitted(roles, window)) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN,
					"Account " + username + " has no role for the " + workplace + " workstation.");
		}
		return new AuthResponse(jwtService.createToken(username, remoteAddress, hostOf(remoteAddress), workplace,
				windowsOf(roles), isAdministrator(roles)), username, workplace);
	}

	private static boolean isPermitted(List<Role> roles, String window) {
		List<String> windows = windowsOf(roles);
		return window == null ? !windows.isEmpty() : windows.contains(window);
	}

	private static boolean isAdministrator(List<Role> roles) {
		for (Role role : roles) {
			if (Constants.ADMINISTRATION_ROLE.equals(role.getName())) {
				return true;
			}
		}
		return false;
	}

	// ferestrele contului = numele rolurilor lui, in ordinea din ALL_WINDOWS; un rol fara fereastra e ignorat
	private static List<String> windowsOf(List<Role> roles) {
		if (isAdministrator(roles)) {
			return ALL_WINDOWS;
		}
		List<String> names = new ArrayList<>();
		for (Role role : roles) {
			names.add(role.getName());
		}
		List<String> windows = new ArrayList<>();
		for (String window : ALL_WINDOWS) {
			if (names.contains(window)) {
				windows.add(window);
			}
		}
		return windows;
	}

	private String hostOf(String remoteAddress) {
		try {
			String host = InetAddress.getByName(remoteAddress).getCanonicalHostName();
			return host.equals(remoteAddress) ? null : host;
		} catch (UnknownHostException e) {
			return null;
		}
	}
}
