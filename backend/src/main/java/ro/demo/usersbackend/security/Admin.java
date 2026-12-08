package ro.demo.usersbackend.security;

import java.util.List;

import org.hibernate.Session;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import ro.demo.usersbackend.core.persistence.WithSessionAndTransaction;
import ro.demo.usersbackend.entity.Account;
import ro.demo.usersbackend.entity.AccountRole;
import ro.demo.usersbackend.entity.Role;
import ro.demo.usersbackend.repository.AccountRepository;
import ro.demo.usersbackend.repository.AccountRoleRepository;
import ro.demo.usersbackend.repository.RoleRepository;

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

	private void createRoles(Session session) {
		Role administrator = new Role("administrator");
		administrator.setAdministration(true);
		administrator.setReceiving(true);
		administrator.setDecanting(true);
		administrator.setTransport(true);
		administrator.setToteTransport(true);
		administrator.setShipping(true);
		administrator.setInventory(true);
		administrator.setPicking(true);
		administrator.setQualityCheck(true);
		createRole(session, administrator);

		Role receiving = new Role("receivingUser");
		receiving.setReceiving(true);
		createRole(session, receiving);

		Role decanting = new Role("decantingUser");
		decanting.setDecanting(true);
		createRole(session, decanting);

		Role transport = new Role("transportUser");
		transport.setTransport(true);
		createRole(session, transport);

		Role toteTransport = new Role("toteTransportUser");
		toteTransport.setToteTransport(true);
		createRole(session, toteTransport);

		Role shipping = new Role("shippingUser");
		shipping.setShipping(true);
		createRole(session, shipping);

		Role inventory = new Role("inventoryUser");
		inventory.setInventory(true);
		createRole(session, inventory);

		Role picking = new Role("pickingUser");
		picking.setPicking(true);
		createRole(session, picking);

		Role qualityCheck = new Role("qualityCheckUser");
		qualityCheck.setQualityCheck(true);
		createRole(session, qualityCheck);
	}

	private void createRole(Session session, Role role) {
		RoleRepository roleRepository = new RoleRepository(session);
		if (roleRepository.findByName(role.getName()).isEmpty()) {
			roleRepository.insert(role);
		}
	}

	private void assignAdministrators(Session session) {
		for (String username : ADMINISTRATORS) {
			assignRole(session, username, "administrator");
		}
	}

	private void assignRole(Session session, String username, String roleName) {
		Account account = new AccountRepository(session).findByUsername(username).orElse(null);
		Role role = new RoleRepository(session).findByName(roleName).orElse(null);
		if (account == null || role == null) {
			return;
		}
		AccountRoleRepository accountRoleRepository = new AccountRoleRepository(session);
		if (accountRoleRepository.findByAccountAndRole(account.getId(), role.getId()).isEmpty()) {
			accountRoleRepository.insert(new AccountRole(account, role));
		}
	}
}
