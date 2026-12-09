package ro.demo.usersbackend.entity;

import java.util.ArrayList;
import java.util.List;

import org.hibernate.annotations.NamedQueries;
import org.hibernate.annotations.NamedQuery;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;

@Entity
@NamedQueries({ //
		@NamedQuery(name = ConsolidationOrder.COUNT_UNFINISHED_AT_STATION, //
				query = "select count(c) from ConsolidationOrder c where c.station = :station and c.status <> :finished"), //
		@NamedQuery(name = ConsolidationOrder.FIND_UNFINISHED_AT_STATION, //
				query = "from ConsolidationOrder c where c.station.name = :station and c.status <> :finished") //
})
public class ConsolidationOrder {
	public static final String COUNT_UNFINISHED_AT_STATION = "ConsolidationOrder.countUnfinishedAtStation";
	public static final String FIND_UNFINISHED_AT_STATION = "ConsolidationOrder.findUnfinishedAtStation";

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne
	@JoinColumn(name = "article_packaging_unit_type_id", nullable = false)
	private ArticlePackagingUnitType articlePackagingUnitType;

	@ManyToOne
	@JoinColumn(name = "target_load_unit_id", nullable = false)
	private LoadUnit targetLoadUnit;

	@ManyToOne
	@JoinColumn(name = "station_id")
	private Location station;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private ConsolidationStatus status;

	@OneToMany(mappedBy = "consolidationOrder", cascade = CascadeType.ALL)
	private List<ConsolidationOrderLine> lines = new ArrayList<>();

	public Long getId() {
		return id;
	}

	public ArticlePackagingUnitType getArticlePackagingUnitType() {
		return articlePackagingUnitType;
	}

	public void setArticlePackagingUnitType(ArticlePackagingUnitType articlePackagingUnitType) {
		this.articlePackagingUnitType = articlePackagingUnitType;
	}

	public LoadUnit getTargetLoadUnit() {
		return targetLoadUnit;
	}

	public void setTargetLoadUnit(LoadUnit targetLoadUnit) {
		this.targetLoadUnit = targetLoadUnit;
	}

	public Location getStation() {
		return station;
	}

	public void setStation(Location station) {
		this.station = station;
	}

	public ConsolidationStatus getStatus() {
		return status;
	}

	public void setStatus(ConsolidationStatus status) {
		this.status = status;
	}

	public List<ConsolidationOrderLine> getLines() {
		return lines;
	}

	public void setLines(List<ConsolidationOrderLine> lines) {
		this.lines = lines;
	}
}