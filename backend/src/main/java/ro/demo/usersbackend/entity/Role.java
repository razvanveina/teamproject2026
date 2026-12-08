package ro.demo.usersbackend.entity;

import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.NamedQueries;
import org.hibernate.annotations.NamedQuery;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;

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

	@ColumnDefault("0")
	@Column(nullable = false)
	private boolean administration;

	@ColumnDefault("0")
	@Column(nullable = false)
	private boolean receiving;

	@ColumnDefault("0")
	@Column(nullable = false)
	private boolean decanting;

	@ColumnDefault("0")
	@Column(nullable = false)
	private boolean transport;

	@ColumnDefault("0")
	@Column(nullable = false)
	private boolean toteTransport;

	@ColumnDefault("0")
	@Column(nullable = false)
	private boolean shipping;

	@ColumnDefault("0")
	@Column(nullable = false)
	private boolean inventory;

	@ColumnDefault("0")
	@Column(nullable = false)
	private boolean picking;

	@ColumnDefault("0")
	@Column(nullable = false)
	private boolean qualityCheck;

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

	public boolean isAdministration() {
		return administration;
	}

	public void setAdministration(boolean administration) {
		this.administration = administration;
	}

	public boolean isReceiving() {
		return receiving;
	}

	public void setReceiving(boolean receiving) {
		this.receiving = receiving;
	}

	public boolean isDecanting() {
		return decanting;
	}

	public void setDecanting(boolean decanting) {
		this.decanting = decanting;
	}

	public boolean isTransport() {
		return transport;
	}

	public void setTransport(boolean transport) {
		this.transport = transport;
	}

	public boolean isToteTransport() {
		return toteTransport;
	}

	public void setToteTransport(boolean toteTransport) {
		this.toteTransport = toteTransport;
	}

	public boolean isShipping() {
		return shipping;
	}

	public void setShipping(boolean shipping) {
		this.shipping = shipping;
	}

	public boolean isInventory() {
		return inventory;
	}

	public void setInventory(boolean inventory) {
		this.inventory = inventory;
	}

	public boolean isPicking() {
		return picking;
	}

	public void setPicking(boolean picking) {
		this.picking = picking;
	}

	public boolean isQualityCheck() {
		return qualityCheck;
	}

	public void setQualityCheck(boolean qualityCheck) {
		this.qualityCheck = qualityCheck;
	}
}
