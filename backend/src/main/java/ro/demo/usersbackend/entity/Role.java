package ro.demo.usersbackend.entity;

import org.hibernate.annotations.NamedQueries;
import org.hibernate.annotations.NamedQuery;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;

// un rol = un rand in baza de date, doar cu nume; numele e fereastra pe care o deschide
// (receiving, decanting, ...) sau "administration"
@Entity
@NamedQueries({ //
		@NamedQuery(name = "Role.findByName", //
				query = "from Role r where r.name = :name"), //
		@NamedQuery(name = "Role.findAllOrderByName", //
				query = "from Role r order by r.name")//
})
public class Role {
	public static final String BY_NAME = "Role.findByName";
	public static final String ALL_ORDER_BY_NAME = "Role.findAllOrderByName";

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, unique = true, length = 50)
	private String name;

	public Role() {
		super();
	}

	public Role(String name) {
		super();
		this.name = name;
	}

	public Long getId() {
		return id;
	}

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}
}
