package ro.demo.usersbackend.entity;

import org.hibernate.annotations.NamedQueries;
import org.hibernate.annotations.NamedQuery;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;

@Entity
@NamedQueries({ //
		@NamedQuery(name = "AccountRole.findByAccount", //
				query = "from AccountRole ar where ar.account = :account order by ar.role.name"), //
		@NamedQuery(name = "AccountRole.findByAccountAndRole", //
				query = "from AccountRole ar where ar.account.id = :accountId and ar.role.id = :roleId") //
})
public class AccountRole {
	public static final String BY_ACCOUNT = "AccountRole.findByAccount";
	public static final String BY_ACCOUNT_AND_ROLE = "AccountRole.findByAccountAndRole";

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne
	@JoinColumn(name = "account_id", nullable = false)
	private Account account;

	@ManyToOne
	@JoinColumn(name = "role_id", nullable = false)
	private Role role;

	public AccountRole() {
		super();
	}

	public AccountRole(Account account, Role role) {
		super();
		this.account = account;
		this.role = role;
	}

	public Long getId() {
		return id;
	}

	public Account getAccount() {
		return account;
	}

	public void setAccount(Account account) {
		this.account = account;
	}

	public Role getRole() {
		return role;
	}

	public void setRole(Role role) {
		this.role = role;
	}
}
