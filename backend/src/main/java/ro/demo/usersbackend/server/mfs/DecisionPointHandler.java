package ro.demo.usersbackend.server.mfs;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.activemq.ActiveMQConnectionFactory;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.hibernate.Session;

import jakarta.jms.JMSContext;
import ro.demo.usersbackend.common.Constants;
import ro.demo.usersbackend.core.persistence.WithSessionAndTransaction;
import ro.demo.usersbackend.entity.ConsolidationOrder;
import ro.demo.usersbackend.entity.ConsolidationStatus;
import ro.demo.usersbackend.entity.LoadUnit;
import ro.demo.usersbackend.entity.Location;
import ro.demo.usersbackend.entity.RetrievalOrder;
import ro.demo.usersbackend.entity.StockItem;
import ro.demo.usersbackend.entity.TransportOrder;
import ro.demo.usersbackend.entity.TransportOrderStatus;
import ro.demo.usersbackend.messaging.Broker;
import ro.demo.usersbackend.messaging.MfsMessages;
import ro.demo.usersbackend.messaging.MfsMessages.Arrived;
import ro.demo.usersbackend.repository.LoadUnitRepository;
import ro.demo.usersbackend.repository.LocationRepository;
import ro.demo.usersbackend.server.picking.StationPresence;
import ro.demo.usersbackend.service.PickingConfig;

public abstract class DecisionPointHandler extends PointHandler {
	private static final Logger log = LogManager.getLogger(DecisionPointHandler.class);

	private final String point;
	private static final int WAIT = -1;
	private final Map<String, Long> waitingSince = new HashMap<>();

	protected DecisionPointHandler(String point) {
		super(point);
		this.point = point;
	}

	// 0 = drumu default, 1 = alternativa, WAIT = asteapta la DP
	protected abstract int decide(String loadUnit, String target) throws Exception;

	@Override
	public void handle(String telegram) throws Exception {
		Arrived arrived = MfsMessages.fromJson(telegram, Arrived.class);
		String target = activeTarget(arrived.loadUnit());

		super.handle(telegram);

		if (!isKnownLoadUnit(arrived.loadUnit())) {
			sendReply(Constants.HOLD);
			log.error("{}: load unit {} does not exist in the backend, held at {}", point, arrived.loadUnit(), point);
			return;
		}

		if (target == null && holdsTotesWithoutOrder() && hasStock(arrived.loadUnit())) {
			sendReply(Constants.HOLD);
			log.error("{}: load unit {} has stock but no active transport order, held at {}", point, arrived.loadUnit(),
					point);
			return;
		}

		// la o eroare in decide (ex. lipseste o locatie in baza) raspundem Hold, altfel
		// simulatorul nu primeste
		// nimic si intreaba la nesfarsit; in log se vede exact ce DP, ce tote si ce
		// eroare
		int decision;
		try {
			decision = decide(arrived.loadUnit(), target);
		} catch (RuntimeException e) {
			sendReply(Constants.HOLD);
			log.error("{}: decision for load unit {} failed, held: {}", point, arrived.loadUnit(), e.toString());
			return;
		}
		String reply = decision == WAIT ? Constants.HOLD : String.valueOf(decision);

		sendReply(reply);
		log.info("{}: load unit {} going to {}, reply {}", point, arrived.loadUnit(), target, reply);
	}

	// un tote cu marfa si fara TO e tinut pe loc (Hold); DP-urile care stiu singure
	// unde il trimit (DP2, EMPTY)
	// suprascriu metoda si intorc false
	protected boolean holdsTotesWithoutOrder() {
		return true;
	}

	private void sendReply(String reply) {
		try (JMSContext context = new ActiveMQConnectionFactory(Broker.URL).createContext()) {
			context.createProducer().send(context.createQueue(point), reply);
			log.info("SERVER -> SIM [{}] {}", point, reply);
		}
	}

	private boolean isKnownLoadUnit(String barcode) {
		return new WithSessionAndTransaction<Boolean>() {
			@Override
			protected void executeBusinessLogic(Session session) {
				setReturnValue(session.createNamedQuery(LoadUnit.BY_BARCODE, LoadUnit.class)
						.setParameter("barcode", barcode).uniqueResultOptional().isPresent());
			}
		}.run();
	}

	private boolean hasStock(String barcode) {
		return new WithSessionAndTransaction<Boolean>() {
			@Override
			protected void executeBusinessLogic(Session session) {
				setReturnValue(session.createNamedQuery(StockItem.COUNT_BY_LOAD_UNIT_BARCODE, Long.class)
						.setParameter("barcode", barcode).getSingleResult() > 0);
			}
		}.run();
	}

	// un tote are un singur drum: inainte de un TO nou, TO-urile lui inca active
	// (ex. ramase dupa ce s-au schimbat
	// zonele) trec pe FINISHED, altfel deciziile DP-urilor le numara ca tote-uri pe
	// drum
	protected void finishOpenOrders(Session session, LoadUnit loadUnit) {
		for (TransportOrder order : session
				.createNamedQuery(TransportOrder.FIND_ACTIVE_BY_LOAD_UNIT, TransportOrder.class)
				.setParameter("loadUnit", loadUnit).setParameter("status", TransportOrderStatus.ACTIVE)
				.getResultList()) {
			order.setStatus(TransportOrderStatus.FINISHED);
			log.warn("{}: old transport order {} of load unit {} to {} finished", point, order.getId(),
					loadUnit.getBarcode(), order.getTarget().getName());
		}
	}

	private String activeTarget(String loadUnit) {
		return new WithSessionAndTransaction<String>() {
			@Override
			protected void executeBusinessLogic(Session session) {
				setReturnValue(session.createNamedQuery(TransportOrder.FIND_ACTIVE_TARGET_NAME, String.class)
						.setParameter("barcode", loadUnit).setParameter("active", TransportOrderStatus.ACTIVE)
						.setMaxResults(1).uniqueResultOptional().orElse(null));
			}
		}.run();
	}

	// pentru DP-urile din fata unui PTTT (DP4, DP6, DP8): 0 = in zona, 1 = mai
	// departe
	// 1. zona lui asteapta target (sursa in PTTS, PTTT gol) -> intra
	// 2. zona lui e goala dar nu asteapta, iar o zona de dupa asteapta -> trece
	// 3. altfel: intra daca zona lui e goala; daca are deja un tote, intra doar
	// cand
	// toate zonele de dupa au cel putin unul si mai e loc
	// cand intra primeste un TO spre PTTT, ca sa fie numarat in zona
	protected int decideForZone(String loadUnit, String target, String pttt) {
		if (target != null) {
			return pttt.equals(target) ? 0 : 1;
		}

		return new WithSessionAndTransaction<Integer>() {
			@Override
			protected void executeBusinessLogic(Session session) {
				long inZone = countInZone(session, pttt);
				List<String> zonesAfter = Constants.PTTT_POINTS.subList(Constants.PTTT_POINTS.indexOf(pttt) + 1,
						Constants.PTTT_POINTS.size());
				boolean zonesAfterHaveOne = zonesAfter.stream().allMatch(next -> countInZone(session, next) > 0);
				boolean zoneAfterWaits = zonesAfter.stream().anyMatch(next -> waitsForTarget(session, next));

				boolean full = inZone >= Constants.PTTT_LANE_SLOTS + 1;
				boolean fillEmptyZonesFirst = inZone > 0 && !zonesAfterHaveOne;
				boolean leaveForWaitingZone = inZone == 0 && !waitsForTarget(session, pttt) && zoneAfterWaits;
				if (full || fillEmptyZonesFirst || leaveForWaitingZone) {
					setReturnValue(1);
					return;
				}

				LoadUnit tote = session.createNamedQuery(LoadUnit.BY_BARCODE, LoadUnit.class)
						.setParameter("barcode", loadUnit).getSingleResult();
				Location zone = session.createNamedQuery(Location.BY_NAME, Location.class).setParameter("name", pttt)
						.getSingleResult();
				finishOpenOrders(session, tote);
				session.persist(new TransportOrder(tote.getLocation(), zone, TransportOrderStatus.ACTIVE, tote));
				setReturnValue(0);
			}
		}.run();
	}

	// pentru DP-urile din fata unui PTTS (DP1, DP5, DP7): 0 = in statie, 1 = mai
	// departe, WAIT = asteapta la DP, intra tote-ul cu TO spre PTTS-ul lui, si daca
	// zona e full, asteapta PTTS_WAIT si mai da o tura si incearca din nou atunci
	protected int decideForStation(String loadUnit, String target, String ptts) {
		if (!ptts.equals(target)) {
			return 1;
		}

		boolean room = new WithSessionAndTransaction<Boolean>() {
			@Override
			protected void executeBusinessLogic(Session session) {
				setReturnValue(hasRoom(session, ptts, loadUnit));
			}
		}.run();

		if (room) {
			waitingSince.remove(loadUnit);
			return 0;
		}
		long since = waitingSince.computeIfAbsent(loadUnit, barcode -> System.currentTimeMillis());
		if (System.currentTimeMillis() - since < Constants.PTTS_WAIT) {
			return WAIT;
		}
		waitingSince.remove(loadUnit);
		return 1;
	}

	// Pick zone-urile nu lasa sa intre alte tote-uri daca deja s-a inceput
	// pickingul pentru un order in ele
	protected int decideForPickingStation(String loadUnitBarcode, String target) {
		String ownStation = PickingConfig.getBySourceLocation(point).getPickingTargetLocation();
		String ownTarget = Constants.PTTT_POINTS.get(Constants.PTTS_POINTS.indexOf(ownStation));

		// tote-ul are deja TO spre statia asta (consolidare sau vine de la qc) nu i se
		// mai
		// face TO nou;
		// intra daca nu se lucreaza pe alt order si e loc pe banda statiei, altfel
		// mai face o tura
		if (ownStation.equals(target)) {
			return new WithSessionAndTransaction<Integer>() {
				@Override
				protected void executeBusinessLogic(Session session) {
					boolean enters = !targetBusyWithOtherOrder(session, loadUnitBarcode, ownStation, ownTarget)
							&& hasRoom(session, ownStation, loadUnitBarcode);
					if (!enters) {
						log.info("{}: {} is busy or its lane is full, load unit {} goes on", point, ownStation,
								loadUnitBarcode);
					}
					setReturnValue(enters ? 0 : 1);
				}
			}.run();
		}

		if (!point.equals(target)) {
			return 1;
		}

		return new WithSessionAndTransaction<Integer>() {
			@Override
			protected void executeBusinessLogic(Session session) {
				LocationRepository locationRepository = new LocationRepository(session);
				LoadUnit loadUnit = new LoadUnitRepository(session).findByBarcode(loadUnitBarcode).get();
				PickingConfig ownConfig = PickingConfig.getBySourceLocation(point);
				String ownStation = ownConfig.getPickingTargetLocation();
				Location ownStationLocation = locationRepository.findByName(ownStation).get();
				boolean hasAutomaticOrder = false;
				boolean isEnteringOwnStation = false;

				for (StockItem item : loadUnit.getStockItems()) {
					if (item.getReservation() == null) {
						continue;
					}
					RetrievalOrder order = item.getReservation().getRetrievalOrderLine().getOrder();
					if (!order.isAutomatic()) {
						continue;
					}
					hasAutomaticOrder = true;
					if (order.getPickingLocation() == null) {
						if (!isStationFree(session, ownStationLocation)
								|| !new StationPresence().isStaffed(ownStation)) {
							log.info("{}: {} is busy or nobody works there, retrieval order {} stays without station",
									point, ownStation, order.getId());
							continue;
						}
						order.setPickingLocation(ownStationLocation);
						log.info("{}: retrieval order {} assigned to station {}", point, order.getId(), ownStation);
					}
					if (ownStation.equals(order.getPickingLocation().getName())) {
						isEnteringOwnStation = true;
						break;
					}
				}

				if (isEnteringOwnStation && targetBusyWithOtherOrder(session, loadUnitBarcode, ownStation, ownTarget)) {
					log.info("{}: {} works on another order, load unit {} goes on", point, ownTarget, loadUnitBarcode);
					isEnteringOwnStation = false;
				}

				if (isEnteringOwnStation && !hasRoom(session, ownStation, loadUnitBarcode)) {
					log.info("{}: lane to {} is full, load unit {} goes on", point, ownStation, loadUnitBarcode);
					isEnteringOwnStation = false;
				}

				String nextTargetName;
				if (isEnteringOwnStation) {
					nextTargetName = ownStation;
				} else if (hasAutomaticOrder) {
					nextTargetName = ownConfig.getTargetLocationAfterConfirm();
				} else {
					nextTargetName = Constants.DP2;
				}

				Location here = locationRepository.findByName(point).get();
				Location nextTarget = locationRepository.findByName(nextTargetName).get();
				finishOpenOrders(session, loadUnit);
				session.persist(new TransportOrder(here, nextTarget, TransportOrderStatus.ACTIVE, loadUnit));
				log.info("{}: load unit {} gets a transport order to {}", point, loadUnitBarcode, nextTargetName);
				setReturnValue(isEnteringOwnStation ? 0 : 1);
			}
		}.run();
	}

	// e loc pe banda statiei: tote-ul din statie + cele deja intrate pe banda spre
	// ea
	private boolean hasRoom(Session session, String ptts, String barcode) {
		long inStation = session.createNamedQuery(LoadUnit.COUNT_BY_LOCATION_NAME, Long.class)
				.setParameter("name", ptts).getSingleResult();
		long inLane = session.createNamedQuery(TransportOrder.COUNT_IN_LANE_TO_TARGET, Long.class)
				.setParameter("active", TransportOrderStatus.ACTIVE).setParameter("target", ptts)
				.setParameter("point", point).setParameter("barcode", barcode).getSingleResult();
		return inStation + inLane < Constants.PTTS_LANE_SLOTS + 1;
	}

	private boolean isStationFree(Session session, Location station) {
		long unfinishedOrders = session
				.createNamedQuery(RetrievalOrder.COUNT_UNFINISHED_AT_PICKING_LOCATION, Long.class)
				.setParameter("pickingLocation", station)
				.setParameterList("finished", Constants.FINISHED_RETRIEVAL_STATUSES).getSingleResult();
		long unfinishedConsolidations = session
				.createNamedQuery(ConsolidationOrder.COUNT_UNFINISHED_AT_STATION, Long.class)
				.setParameter("station", station).setParameter("finished", ConsolidationStatus.FINISHED)
				.getSingleResult();
		return unfinishedOrders == 0 && unfinishedConsolidations == 0;
	}

	// zona asteapta target: are sursa in PTTS (sau pe drum spre el) si PTTT-ul e
	// gol
	private boolean waitsForTarget(Session session, String pttt) {
		String ptts = Constants.PTTS_POINTS.get(Constants.PTTT_POINTS.indexOf(pttt));
		return countInZone(session, pttt) == 0 && countInZone(session, ptts) > 0;
	}

	// cate tote-uri are punctul: in el + pe drum spre el (cu TO deschis)
	private long countInZone(Session session, String point) {
		return session.createNamedQuery(LoadUnit.COUNT_BY_LOCATION_NAME, Long.class).setParameter("name", point)
				.getSingleResult()
				+ session.createNamedQuery(TransportOrder.COUNT_OPEN_BY_TARGET_NAME, Long.class)
						.setParameter("target", point).setParameterList("open", Constants.OPEN_TRANSPORT_STATUSES)
						.getSingleResult();
	}

	// tote-ul tinta din PTTT are deja marfa pentru un order care nu e in tote-ul
	// sursa (pentru statia asta)
	private boolean targetBusyWithOtherOrder(Session session, String loadUnit, String ptts, String pttt) {
		LoadUnit source = session.createNamedQuery(LoadUnit.BY_BARCODE, LoadUnit.class)
				.setParameter("barcode", loadUnit).getSingleResult();
		Set<Long> sourceOrders = new HashSet<>();
		for (StockItem item : source.getStockItems()) {
			if (item.getReservation() != null) {
				RetrievalOrder order = item.getReservation().getRetrievalOrderLine().getOrder();
				if (order.getPickingLocation() != null && ptts.equals(order.getPickingLocation().getName())) {
					sourceOrders.add(order.getId());
				}
			}
		}
		for (LoadUnit targetTote : session.createNamedQuery(LoadUnit.BY_LOCATION_NAME, LoadUnit.class)
				.setParameter("name", pttt).getResultList()) {
			for (StockItem item : targetTote.getStockItems()) {
				if (item.getReservation() != null
						&& !sourceOrders.contains(item.getReservation().getRetrievalOrderLine().getOrder().getId())) {
					return true;
				}
			}
		}
		return false;
	}
}