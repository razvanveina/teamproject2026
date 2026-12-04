package ro.demo.usersbackend.entity;

import org.hibernate.annotations.NamedQuery;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;

@Entity
@NamedQuery(name = Workplace.COUNT_BY_NAME_OR_IP, //
		query = "select count(w) from Workplace w where w.name = :name or w.ip = :ip")
public class Workplace {
	public static final String COUNT_BY_NAME_OR_IP = "Workplace.countByNameOrIp";

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, unique = true)
	private String name;

	@Column(nullable = false, unique = true)
	private String ip;

	public Workplace() {
		super();
	}

	public Workplace(String name, String ip) {
		super();
		this.name = name;
		this.ip = ip;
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

	public String getIp() {
		return ip;
	}

	public void setIp(String ip) {
		this.ip = ip;
	}
}
