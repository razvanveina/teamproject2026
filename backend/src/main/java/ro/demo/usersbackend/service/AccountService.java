package ro.demo.usersbackend.service;

import java.time.Duration;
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
import ro.demo.usersbackend.dto.AccountResponse;
import ro.demo.usersbackend.dto.CreateAccountRequest;
import ro.demo.usersbackend.dto.RoleResponse;
import ro.demo.usersbackend.entity.Account;
import ro.demo.usersbackend.entity.Role;
import ro.demo.usersbackend.repository.AccountRepository;
import ro.demo.usersbackend.repository.RoleRepository;

@Service
public class AccountService {
	private static final Duration ONLINE_WINDOW = Duration.ofMinutes(1);

	private final PasswordEncoder encoder;

	public AccountService(PasswordEncoder encoder) {
		this.encoder = encoder;
	}

	private AccountResponse toResponse(Account a) {
		boolean online = a.getLastSeen() != null && a.getLastSeen().isAfter(LocalDateTime.now().minus(ONLINE_WINDOW));
		List<RoleResponse> roles = new ArrayList<>();
		for (Role role : a.getRoles()) {
			roles.add(toRoleResponse(role));
		}
		return new AccountResponse(a.getId(), a.getUsername(), online, roles);
	}

	private RoleResponse toRoleResponse(Role role) {
		return new RoleResponse(role.getId(), role.getName());
	}

	public List<AccountResponse> findAll() {
		return new WithSessionAndTransaction<List<AccountResponse>>() {
			@Override
			protected void executeBusinessLogic(Session session) {
				List<AccountResponse> accounts = new ArrayList<>();
				for (Account account : new AccountRepository(session).findAllOrderByUsername()) {
					accounts.add(toResponse(account));
				}
				setReturnValue(accounts);
			}
		}.run();
	}

	public List<RoleResponse> findRoles() {
		return new WithSessionAndTransaction<List<RoleResponse>>() {
			@Override
			protected void executeBusinessLogic(Session session) {
				List<RoleResponse> roles = new ArrayList<>();
				for (Role role : new RoleRepository(session).findAllOrderByName()) {
					roles.add(toRoleResponse(role));
				}
				setReturnValue(roles);
			}
		}.run();
	}

	public AccountResponse create(CreateAccountRequest request) {
		String username = request.username().trim();
		Account account = new Account(username, encoder.encode(request.password()));
		boolean created = new WithSessionAndTransaction<Boolean>() {
			@Override
			protected void executeBusinessLogic(Session session) {
				AccountRepository ar = new AccountRepository(session);
				if (ar.existsByUsername(username)) {
					setReturnValue(false);
					return;
				}
				ar.insert(account);
				setReturnValue(true);
			}
		}.run();
		if (!created) {
			throw new ResponseStatusException(HttpStatus.CONFLICT, "Username " + username + " already exists.");
		}
		return new AccountResponse(account.getId(), account.getUsername(), false, List.of());
	}

	public void delete(Long id, String currentUsername) {
		Account account = new WithSessionAndTransaction<Account>() {
			@Override
			protected void executeBusinessLogic(Session session) {
				AccountRepository ar = new AccountRepository(session);
				Account found = ar.findById(id).orElse(null);
				if (found != null && !found.getUsername().equals(currentUsername)) {
					// legaturile din ACCOUNT_ROLE se sterg odata cu contul
					ar.delete(found);
				}
				setReturnValue(found);
			}
		}.run();
		if (account == null) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Account " + id + " not found.");
		}
		if (account.getUsername().equals(currentUsername)) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "You cannot delete your own account.");
		}
	}

	public AccountResponse addRole(Long id, Long roleId) {
		return new WithSessionAndTransaction<AccountResponse>() {
			@Override
			protected void executeBusinessLogic(Session session) {
				Account account = findAccount(session, id);
				Role role = new RoleRepository(session).findById(roleId).orElseThrow(
						() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Role " + roleId + " not found."));
				if (!account.getRoles().contains(role)) {
					account.getRoles().add(role);
				}
				setReturnValue(toResponse(account));
			}
		}.run();
	}

	public AccountResponse removeRole(Long id, Long roleId, String currentUsername) {
		return new WithSessionAndTransaction<AccountResponse>() {
			@Override
			protected void executeBusinessLogic(Session session) {
				Account account = findAccount(session, id);
				Role removed = null;
				for (Role role : account.getRoles()) {
					if (role.getId().equals(roleId)) {
						removed = role;
					}
				}
				if (removed != null) {
					if (account.getUsername().equals(currentUsername) && isAdministration(removed)
							&& !hasOtherAdministrationRole(account.getRoles(), removed)) {
						throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
								"You cannot remove the last administration role from your own account.");
					}
					account.getRoles().remove(removed);
				}
				setReturnValue(toResponse(account));
			}
		}.run();
	}

	private boolean hasOtherAdministrationRole(List<Role> roles, Role removed) {
		for (Role role : roles) {
			if (role != removed && isAdministration(role)) {
				return true;
			}
		}
		return false;
	}

	private boolean isAdministration(Role role) {
		return Constants.ADMINISTRATION_ROLE.equals(role.getName());
	}

	private Account findAccount(Session session, Long id) {
		return new AccountRepository(session).findById(id)
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Account " + id + " not found."));
	}

	public void heartbeat(String username) {
		setLastSeen(username, LocalDateTime.now());
	}

	public void logout(String username) {
		setLastSeen(username, null);
	}

	private void setLastSeen(String username, LocalDateTime lastSeen) {
		new WithSessionAndTransaction<>() {
			@Override
			protected void executeBusinessLogic(Session session) {
				new AccountRepository(session).findByUsername(username).ifPresent(a -> a.setLastSeen(lastSeen));
			}
		}.run();
	}
}
