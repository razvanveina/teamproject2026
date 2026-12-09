package ro.demo.usersbackend.security;

import java.util.List;

import org.hibernate.Session;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import ro.demo.usersbackend.common.Constants;
import ro.demo.usersbackend.core.persistence.WithSessionAndTransaction;
import ro.demo.usersbackend.entity.Account;
import ro.demo.usersbackend.entity.Role;
import ro.demo.usersbackend.repository.AccountRepository;
import ro.demo.usersbackend.repository.RoleRepository;
import ro.demo.usersbackend.service.AuthService;

@Component
public class Admin implements CommandLineRunner {
	private static final String USERNAME = "123";
	private static final String PASSWORD = "123";
	private static final List<String> ADMINISTRATORS = List.of(USERNAME, "rve", "spo", "rni", "aba", "aca", "mta",
			"fto");
	private final PasswordEncoder encoder;

	public Admin(PasswordEncoder encoder) {
		this.encoder = encoder;
	}

	@Override
	public void run(String... args) {
		new WithSessionAndTransaction<>() {
			@Override
			protected void executeBusinessLogic(Session session) {
				createUser(session, USERNAME, PASSWORD);
				createUser(session, "rve", "rve");
				createUser(session, "spo", "spo");
				createUser(session, "rni", "rni");
				createUser(session, "aba", "aba");
				createUser(session, "aca", "aca");
				createUser(session, "mta", "mta");
				createUser(session, "fto", "fto");
				createRoles(session);
				assignAdministrators(session);
			}

		}.run();
	}

	public void createUser(Session session, String username, String password) {
		Account admin = new Account(username, encoder.encode(password));
		AccountRepository ar = new AccountRepository(session);
		if (!ar.existsByUsername(username)) {
			ar.insert(admin);
		}
	}

	// cate un rol pentru administrare si pentru fiecare fereastra; altele se pot adauga din dialogul Roles
	private void createRoles(Session session) {
		createRole(session, Constants.ADMINISTRATION_ROLE);
		for (String window : AuthService.ALL_WINDOWS) {
			createRole(session, window);
		}
	}

	private void createRole(Session session, String name) {
		RoleRepository roleRepository = new RoleRepository(session);
		if (roleRepository.findByName(name).isEmpty()) {
			roleRepository.insert(new Role(name));
		}
	}

	private void assignAdministrators(Session session) {
		for (String username : ADMINISTRATORS) {
			assignRole(session, username, Constants.ADMINISTRATION_ROLE);
		}
	}

	private void assignRole(Session session, String username, String roleName) {
		Account account = new AccountRepository(session).findByUsername(username).orElse(null);
		Role role = new RoleRepository(session).findByName(roleName).orElse(null);
		if (account == null || role == null) {
			return;
		}
		if (!account.getRoles().contains(role)) {
			account.getRoles().add(role);
		}
	}
}
