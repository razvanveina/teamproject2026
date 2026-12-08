package ro.demo.usersbackend.service;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.hibernate.Session;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import ro.demo.usersbackend.core.persistence.WithSessionAndTransaction;
import ro.demo.usersbackend.dto.AuthResponse;
import ro.demo.usersbackend.dto.LoginRequest;
import ro.demo.usersbackend.entity.Account;
import ro.demo.usersbackend.entity.AccountRole;
import ro.demo.usersbackend.entity.Role;
import ro.demo.usersbackend.repository.AccountRepository;
import ro.demo.usersbackend.repository.AccountRoleRepository;
import ro.demo.usersbackend.security.JwtService;

@Service
public class AuthService {
	private static final List<String> ALL_WINDOWS = List.of("receiving", "decanting", "transport", "toteTransport",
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
				List<Role> accountRoles = new ArrayList<>();
				for (AccountRole accountRole : new AccountRoleRepository(session).findByAccount(found)) {
					accountRoles.add(accountRole.getRole());
				}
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
			if (role.isAdministration()) {
				return true;
			}
		}
		return false;
	}

	private static List<String> windowsOf(List<Role> roles) {
		if (isAdministrator(roles)) {
			return ALL_WINDOWS;
		}
		Set<String> windows = new HashSet<>();
		for (Role role : roles) {
			addIf(windows, role.isReceiving(), "receiving");
			addIf(windows, role.isDecanting(), "decanting");
			addIf(windows, role.isTransport(), "transport");
			addIf(windows, role.isToteTransport(), "toteTransport");
			addIf(windows, role.isShipping(), "shipping");
			addIf(windows, role.isInventory(), "inventory");
			addIf(windows, role.isPicking(), WorkplaceService.PICKING_WINDOW);
			addIf(windows, role.isQualityCheck(), "qualityCheck");
		}
		List<String> ordered = new ArrayList<>();
		for (String window : ALL_WINDOWS) {
			if (windows.contains(window)) {
				ordered.add(window);
			}
		}
		return ordered;
	}

	private static void addIf(Set<String> windows, boolean flag, String window) {
		if (flag) {
			windows.add(window);
		}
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
