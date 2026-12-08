package ro.demo.usersbackend.repository;

import java.util.List;
import java.util.Optional;

import org.hibernate.Session;

import ro.demo.usersbackend.entity.Role;

public class RoleRepository extends BaseRepository<Role, Long> {
	public RoleRepository(Session session) {
		super(session, Role.class);
	}

	public Optional<Role> findByName(String name) {
		return session.createNamedQuery(Role.BY_NAME, Role.class).setParameter("name", name).uniqueResultOptional();
	}

	public List<Role> findAllOrderByName() {
		return session.createNamedQuery(Role.ALL_ORDER_BY_NAME, Role.class).list();
	}
}
