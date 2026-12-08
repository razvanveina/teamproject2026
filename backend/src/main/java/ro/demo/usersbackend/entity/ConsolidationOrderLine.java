package ro.demo.usersbackend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;

@Entity
public class ConsolidationOrderLine {
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(optional = false)
	@JoinColumn(name = "consolidation_order_id", nullable = false)
	private ConsolidationOrder consolidationOrder;

	@ManyToOne
	@JoinColumn(name = "source_load_unit_id", nullable = false)
	private LoadUnit sourceLoadUnit;

	// cantitatea din tote-ul sursa cand s a creat consolidarea
	@Column(nullable = false)
	private int quantity;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private ConsolidationStatus status;

	public Long getId() {
		return id;
	}

	public ConsolidationOrder getConsolidationOrder() {
		return consolidationOrder;
	}

	public void setConsolidationOrder(ConsolidationOrder consolidationOrder) {
		this.consolidationOrder = consolidationOrder;
	}

	public LoadUnit getSourceLoadUnit() {
		return sourceLoadUnit;
	}

	public void setSourceLoadUnit(LoadUnit sourceLoadUnit) {
		this.sourceLoadUnit = sourceLoadUnit;
	}

	public int getQuantity() {
		return quantity;
	}

	public void setQuantity(int quantity) {
		this.quantity = quantity;
	}

	public ConsolidationStatus getStatus() {
		return status;
	}

	public void setStatus(ConsolidationStatus status) {
		this.status = status;
	}
}