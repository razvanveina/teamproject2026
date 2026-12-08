package ro.demo.usersbackend.server.automatic;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.hibernate.Session;

import ro.demo.usersbackend.common.Constants;
import ro.demo.usersbackend.common.Queries;
import ro.demo.usersbackend.core.persistence.WithSessionAndTransaction;
import ro.demo.usersbackend.entity.Area;
import ro.demo.usersbackend.entity.ArticlePackagingUnitType;
import ro.demo.usersbackend.entity.ConsolidationOrder;
import ro.demo.usersbackend.entity.ConsolidationOrderLine;
import ro.demo.usersbackend.entity.ConsolidationStatus;
import ro.demo.usersbackend.entity.LoadUnit;
import ro.demo.usersbackend.entity.LoadUnitType;
import ro.demo.usersbackend.entity.Location;
import ro.demo.usersbackend.entity.RetrievalOrder;
import ro.demo.usersbackend.entity.StockItem;
import ro.demo.usersbackend.entity.TransportOrder;
import ro.demo.usersbackend.entity.TransportOrderStatus;
import ro.demo.usersbackend.repository.AreaRepository;
import ro.demo.usersbackend.repository.LoadUnitRepository;
import ro.demo.usersbackend.repository.LocationRepository;
import ro.demo.usersbackend.server.process.AbstractProcess;

public class ConsolidationProcess extends AbstractProcess {
	private static final Logger log = LogManager.getLogger(ConsolidationProcess.class);

	public ConsolidationProcess() {
		super(Constants.CONSOLIDATION_PROCESS);
	}

	@Override
	protected void doAction() {
		try {
			new WithSessionAndTransaction<>() {
				@Override
				protected void executeBusinessLogic(Session session) {
					startConsolidationAtFreeStation(session);
				}
			}.run();
		} catch (Exception e) {
			log.error("Consolidation: {}", e.toString());
		}
	}

	// ne uitam sa vedem daca avem statie free sa i facem consolidare
	private void startConsolidationAtFreeStation(Session session) {
		LocationRepository locationRepository = new LocationRepository(session);
		for (int i = 0; i < Constants.PTTS_POINTS.size(); i++) {
			Location station = locationRepository.findByName(Constants.PTTS_POINTS.get(i)).orElseThrow();
			LoadUnit target = findTargetToteIfStationFree(session, station, Constants.PTTT_POINTS.get(i));
			if (target != null) {
				List<LoadUnit> sources = chooseTotesToConsolidate(session);
				if (!sources.isEmpty()) {
					createConsolidationOrder(session, station, target, sources);
				}
				return;
			}
		}
	}

	// statia e libera daca nu se fac picking sau consolidare neterminate si are in
	// PTTT un singur tote, gol
	// returneaza targetu consolidarii sau null daca statia nu e libera
	private LoadUnit findTargetToteIfStationFree(Session session, Location station, String pttt) {
		long unfinishedOrders = session
				.createNamedQuery(RetrievalOrder.COUNT_UNFINISHED_AT_PICKING_LOCATION, Long.class)
				.setParameter("pickingLocation", station)
				.setParameterList("finished", Constants.FINISHED_RETRIEVAL_STATUSES).getSingleResult();
		long unfinishedConsolidations = session
				.createNamedQuery(ConsolidationOrder.COUNT_UNFINISHED_AT_STATION, Long.class)
				.setParameter("station", station).setParameter("finished", ConsolidationStatus.FINISHED)
				.getSingleResult();
		List<LoadUnit> totes = new LoadUnitRepository(session).findByLocationName(pttt);
		if (unfinishedOrders > 0 || unfinishedConsolidations > 0 || totes.size() != 1
				|| !totes.get(0).getStockItems().isEmpty()) {
			return null;
		}
		return totes.get(0);
	}

	// toteurile aceluiasi articol, de la cea mai putina cantitate in sus, cat timp
	// impreuna au cel mult 20 buc
	// si regula ca trebe cel putin doua, altfel returneaza lista goala
	private List<LoadUnit> chooseTotesToConsolidate(Session session) {
		Area pickingArea = new AreaRepository(session).findByName(Constants.PICKING_AREA).orElseThrow();
		Map<ArticlePackagingUnitType, List<LoadUnit>> totesByArticle = new LinkedHashMap<>();
		for (LoadUnit tote : session.createNamedQuery(Queries.FIND_CONSOLIDATION_CANDIDATES, LoadUnit.class)
				.setParameter("tote", LoadUnitType.TOTE).setParameter("area", pickingArea)
				.setParameterList("open", Constants.OPEN_TRANSPORT_STATUSES).getResultList()) {
			if (countPieces(tote) < Constants.CONSOLIDATION_TOTE_PIECES) {
				totesByArticle.computeIfAbsent(articlePackagingUnitTypeOf(tote), article -> new ArrayList<>())
						.add(tote);
			}
		}

		for (List<LoadUnit> totes : totesByArticle.values()) {
			totes.sort(Comparator.comparingInt(this::countPieces));
			List<LoadUnit> sources = new ArrayList<>();
			int total = 0;
			for (LoadUnit tote : totes) {
				if (total + countPieces(tote) > Constants.CONSOLIDATION_TOTE_PIECES) {
					break;
				}
				sources.add(tote);
				total += countPieces(tote);
			}
			if (sources.size() >= 2) {
				return sources;
			}
		}
		return List.of();
	}

	private void createConsolidationOrder(Session session, Location station, LoadUnit target, List<LoadUnit> sources) {
		ConsolidationOrder order = new ConsolidationOrder();
		order.setArticlePackagingUnitType(articlePackagingUnitTypeOf(sources.get(0)));
		order.setTargetLoadUnit(target);
		order.setStation(station);
		order.setStatus(ConsolidationStatus.ACTIVE);
		for (LoadUnit source : sources) {
			ConsolidationOrderLine line = new ConsolidationOrderLine();
			line.setConsolidationOrder(order);
			line.setSourceLoadUnit(source);
			line.setQuantity(countPieces(source));
			line.setStatus(ConsolidationStatus.NEW);
			order.getLines().add(line);
			session.persist(new TransportOrder(source.getLocation(), station, TransportOrderStatus.NEW, source));
		}
		session.persist(order);
		log.info("Consolidation: {}, {} totes go to {}, target tote {}",
				order.getArticlePackagingUnitType().getBarcode(), sources.size(), station.getName(),
				target.getBarcode());
	}

	private int countPieces(LoadUnit tote) {
		return tote.getStockItems().stream().mapToInt(StockItem::getQuantity).sum();
	}

	private ArticlePackagingUnitType articlePackagingUnitTypeOf(LoadUnit tote) {
		return tote.getStockItems().get(0).getArticlePackagingUnitType();
	}
}