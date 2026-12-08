package ro.demo.usersbackend.repository;

import java.util.List;
import java.util.Optional;

import org.hibernate.Session;

import ro.demo.usersbackend.entity.Account;
import ro.demo.usersbackend.entity.AccountRole;

public class AccountRoleRepository extends BaseRepository<AccountRole, Long> {
	public AccountRoleRepository(Session session) {
		super(session, AccountRole.class);
	}

	public List<AccountRole> findByAccount(Account account) {
		return session.createNamedQuery(AccountRole.BY_ACCOUNT, AccountRole.class).setParameter("account", account)
				.list();
	}

	public Optional<AccountRole> findByAccountAndRole(Long accountId, Long roleId) {
		return session.createNamedQuery(AccountRole.BY_ACCOUNT_AND_ROLE, AccountRole.class)
				.setParameter("accountId", accountId).setParameter("roleId", roleId).uniqueResultOptional();
	}
}
