package ro.demo.usersbackend.service;

import java.util.ArrayList;
import java.util.List;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.hibernate.Session;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import ro.demo.usersbackend.common.Constants;
import ro.demo.usersbackend.core.persistence.WithSessionAndTransaction;
import ro.demo.usersbackend.dto.SimItemResponse;
import ro.demo.usersbackend.dto.SimStationResponse;
import ro.demo.usersbackend.dto.SimToteResponse;
import ro.demo.usersbackend.entity.ArticlePackagingUnitType;
import ro.demo.usersbackend.entity.ConsolidationOrder;
import ro.demo.usersbackend.entity.ConsolidationOrderLine;
import ro.demo.usersbackend.entity.ConsolidationStatus;
import ro.demo.usersbackend.entity.LoadUnit;
import ro.demo.usersbackend.entity.Location;
import ro.demo.usersbackend.entity.Reservation;
import ro.demo.usersbackend.entity.RetrievalOrder;
import ro.demo.usersbackend.entity.RetrievalOrderLine;
import ro.demo.usersbackend.entity.RetrievalOrderLineStatus;
import ro.demo.usersbackend.entity.RetrievalOrderStatus;
import ro.demo.usersbackend.entity.StockItem;
import ro.demo.usersbackend.entity.TransportOrder;
import ro.demo.usersbackend.entity.TransportOrderStatus;
import ro.demo.usersbackend.repository.LoadUnitRepository;
import ro.demo.usersbackend.repository.LocationRepository;
import ro.demo.usersbackend.repository.TransportOrderRepository;
import ro.demo.usersbackend.server.mfs.StationControl;
import ro.demo.usersbackend.server.mfs.ToteColors;

// statia de picking din simulator: tote-ul sursa sta pe PTTS1, tote-ul tinta pe PTTT1
@Service
public class SimPickingService {
	private static final Logger log = LogManager.getLogger(SimPickingService.class);

	private final PickingLocks locks;

	public SimPickingService(PickingLocks locks) {
		super();
		this.locks = locks;
	}

	public int stationCount() {
		return Constants.PTTS_POINTS.size();
	}

	public SimStationResponse findStation(int station, String user) {
		stationPoint(Constants.PTTS_POINTS, station);
		String takenBy = locks.occupyZone(station, user);
		if (takenBy != null) {
			return new SimStationResponse(null, null, null, null, takenBy);
		}
		return new WithSessionAndTransaction<SimStationResponse>() {
			@Override
			protected void executeBusinessLogic(Session session) {
				String ptts = stationPoint(Constants.PTTS_POINTS, station);
				LoadUnit source = findToteAt(session, ptts);
				LoadUnit target = findToteAt(session, stationPoint(Constants.PTTT_POINTS, station));

				String orderId = null;
				if (source != null && target != null) {
					RetrievalOrder order = chooseOrder(source, target, ptts);
					if (order != null) {
						orderId = order.getOrderId();
					}
				}

				String consolidation = session
						.createNamedQuery(ConsolidationOrder.FIND_UNFINISHED_AT_STATION, ConsolidationOrder.class)
						.setParameter("station", ptts).setParameter("finished", ConsolidationStatus.FINISHED)
						.uniqueResultOptional()
						.map(order -> order.getArticlePackagingUnitType().getArticle().getDescription()).orElse(null);
				setReturnValue(
						new SimStationResponse(toResponse(source), toResponse(target), orderId, consolidation, null));
			}
		}.run();
	}

	// tote-ul care are locatia egala cu punctul; null daca nu e niciunul
	private LoadUnit findToteAt(Session session, String point) {
		List<LoadUnit> totes = new LoadUnitRepository(session).findByLocationName(point);
		if (totes.isEmpty()) {
			return null;
		}
		// tote-ul confirmat ramane pe punct in baza pana ajunge la urmatorul punct;
		// aratam tote-ul care nu pleaca
		for (LoadUnit tote : totes) {
			if (!isLeaving(session, tote, point)) {
				return tote;
			}
		}
		// toate pleaca (confirmate, inca nu au ajuns la punctul urmator): statia
		// asteapta tote-ul urmator
		return null;
	}

	// are un TO activ care pleaca chiar din punctul asta (facut la Confirm)
	private boolean isLeaving(Session session, LoadUnit tote, String point) {
		for (TransportOrder order : session
				.createNamedQuery(TransportOrder.FIND_ACTIVE_BY_LOAD_UNIT, TransportOrder.class)
				.setParameter("loadUnit", tote).setParameter("status", TransportOrderStatus.ACTIVE).getResultList()) {
			if (point.equals(order.getSource().getName())) {
				return true;
			}
		}
		return false;
	}

	// tote-ul cu tot ce e in el, pentru ecran
	private SimToteResponse toResponse(LoadUnit tote) {
		if (tote == null) {
			return null;
		}
		List<SimItemResponse> items = new ArrayList<>();
		for (StockItem item : tote.getStockItems()) {
			ArticlePackagingUnitType packaging = item.getArticlePackagingUnitType();
			String orderId = null;
			if (item.getReservation() != null) {
				orderId = item.getReservation().getRetrievalOrderLine().getOrder().getOrderId();
			}
			items.add(new SimItemResponse(packaging.getArticle().getDescription(), packaging.getBarcode(),
					item.getQuantity(), packaging.getPackagingUnitType().getQuantity(), orderId));
		}
		return new SimToteResponse(tote.getBarcode(), items);
	}

	// muncitorul a mutat marfa din tote-ul de sus in cel de jos si a apasat Confirm
	// mutam in tinta doar marfa rezervata pentru orderul ales de chooseOrder
	// (acelasi order pe care il arata si ecranul)
	// sursa primeste un TO dupa ce a ramas in ea (routeSource), apoi release
	// tinta primeste un TO spre OUT si release doar cand orderul e complet
	public String confirm(int station, String sourceBarcode, String targetBarcode, String user) {
		stationPoint(Constants.PTTS_POINTS, station);
		String takenBy = locks.occupyZone(station, user);
		if (takenBy != null) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Zone " + station + " is used by " + takenBy);
		}
		return new WithSessionAndTransaction<String>() {
			@Override
			protected void executeBusinessLogic(Session session) {
				String ptts = stationPoint(Constants.PTTS_POINTS, station);
				String pttt = stationPoint(Constants.PTTT_POINTS, station);
				LoadUnit source = findToteAt(session, sourceBarcode, ptts);
				LoadUnit target = findToteAt(session, targetBarcode, pttt);
				checkNotLeaving(session, source, ptts);

				ConsolidationOrderLine consolidationLine = findConsolidationLine(session, source, ptts);
				if (consolidationLine != null) {
					setReturnValue(confirmConsolidation(session, consolidationLine, source, target, ptts, pttt));
					return;
				}
				if (!session.createNamedQuery(ConsolidationOrder.FIND_UNFINISHED_AT_STATION, ConsolidationOrder.class)
						.setParameter("station", ptts).setParameter("finished", ConsolidationStatus.FINISHED)
						.getResultList().isEmpty()) {
					log.warn("Sim picking: tote {} is at {} during a consolidation, but it is not part of it",
							sourceBarcode, ptts);
				}

				RetrievalOrder order = chooseOrder(source, target, ptts);
				if (order == null) {
					routeSource(session, source, ptts);
					release(ptts);
					setReturnValue("Tote " + sourceBarcode + " has nothing to pick here, it goes on");
					return;
				}

				int moved = 0;
				for (StockItem item : source.getStockItems()) {
					if (item.getReservation() != null && item.getReservation().getRetrievalOrderLine().getOrder()
							.getOrderId().equals(order.getOrderId())) {
						item.setLoadUnit(target);
						moved++;
						log.info("Sim picking: stock item {} moved from {} to {} for order {}", item.getId(),
								sourceBarcode, targetBarcode, order.getOrderId());
					}
				}

				if (moved == 0) {
					routeSource(session, source, ptts);
					release(ptts);
					setReturnValue(
							"Tote " + sourceBarcode + " has nothing for order " + order.getOrderId() + ", it goes on");
					return;
				}

				if (order.getPickedBy() == null) {
					order.setPickedBy(user);
				}
				target.setShippingOrder(order);
				updateStatus(order);
				routeSource(session, source, ptts);
				// sursa: gri daca a ramas goala; tinta: verde daca orderul e gata, altfel
				// galben
				boolean sourceEmpty = source.getStockItems().stream()
						.noneMatch(item -> item.getLoadUnit().getBarcode().equals(source.getBarcode()));
				ToteColors.send(source.getBarcode(), sourceEmpty ? Constants.TOTE_EMPTY : Constants.TOTE_SOURCE);
				ToteColors.send(target.getBarcode(),
						order.getStatus() == RetrievalOrderStatus.PICKED ? Constants.TOTE_READY
								: Constants.TOTE_PARTIAL);
				release(ptts);
				if (order.getStatus() == RetrievalOrderStatus.PICKED) {
					String out = chooseOut(session);
					new TransportOrderRepository(session).insert(new TransportOrder(location(session, pttt),
							location(session, out), TransportOrderStatus.ACTIVE, target));
					release(pttt);
					setReturnValue(
							"order " + order.getOrderId() + " is complete, tote " + targetBarcode + " goes to " + out);
					return;
				}
				setReturnValue("moved to " + targetBarcode + ", the order " + order.getOrderId() + " needs more totes");
			}
		}.run();
	}

	private ConsolidationOrderLine findConsolidationLine(Session session, LoadUnit source, String ptts) {
		return session.createNamedQuery(ConsolidationOrderLine.FIND_BY_SOURCE_AT_STATION, ConsolidationOrderLine.class)
				.setParameter("source", source).setParameter("status", ConsolidationStatus.NEW)
				.setParameter("station", ptts).uniqueResultOptional().orElse(null);
	}

	private String confirmConsolidation(Session session, ConsolidationOrderLine line, LoadUnit source, LoadUnit target,
			String ptts, String pttt) {
		ConsolidationOrder order = line.getConsolidationOrder();
		if (!order.getTargetLoadUnit().getId().equals(target.getId())) {
			log.warn("Sim picking: consolidation {}, tote {} is not the target, expected {}", order.getId(),
					target.getBarcode(), order.getTargetLoadUnit().getBarcode());
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tote " + target.getBarcode()
					+ " is not the consolidation target, the target is " + order.getTargetLoadUnit().getBarcode());
		}

		for (StockItem item : source.getStockItems()) {
			item.setLoadUnit(target);
		}
		line.setStatus(ConsolidationStatus.FINISHED);
		log.info("Sim picking: consolidation {}, tote {} emptied into {}", order.getId(), source.getBarcode(),
				target.getBarcode());
		routeSource(session, source, ptts);
		ToteColors.send(source.getBarcode(), Constants.TOTE_EMPTY);
		release(ptts);

		long remaining = order.getLines().stream().filter(other -> other.getStatus() != ConsolidationStatus.FINISHED)
				.count();
		if (remaining > 0) {
			log.info("Sim picking: consolidation {} waits for {} more totes", order.getId(), remaining);
			return "moved to " + target.getBarcode() + ", the consolidation needs more totes";
		}
		order.setStatus(ConsolidationStatus.FINISHED);
		new TransportOrderRepository(session).insert(new TransportOrder(location(session, pttt),
				location(session, Constants.TPT1), TransportOrderStatus.ACTIVE, target));
		release(pttt);
		log.info("Sim picking: consolidation {} finished, tote {} goes back to storage", order.getId(),
				target.getBarcode());
		return "consolidation complete, tote " + target.getBarcode() + " goes back to storage";
	}

	// Tote Full: in tote-ul tinta mai incap doar pieces bucati din marfa orderului
	// care e in sursa
	// mutam exact atatea (la nevoie impartim un stock item), tinta pleaca la OUT,
	// sursa ramane in statie,
	// iar restul merge in urmatorul tote gol care vine in PTTT (cu Confirm sau iar
	// cu Tote Full)
	// pieces = 0: tinta e deja plina cu marfa orderului de la un tote sursa de
	// dinainte
	public String toteFull(int station, String sourceBarcode, String targetBarcode, int pieces, String user) {
		stationPoint(Constants.PTTS_POINTS, station);
		String takenBy = locks.occupyZone(station, user);
		if (takenBy != null) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Zone " + station + " is used by " + takenBy);
		}
		return new WithSessionAndTransaction<String>() {
			@Override
			protected void executeBusinessLogic(Session session) {
				String ptts = stationPoint(Constants.PTTS_POINTS, station);
				String pttt = stationPoint(Constants.PTTT_POINTS, station);
				LoadUnit source = findToteAt(session, sourceBarcode, ptts);
				LoadUnit target = findToteAt(session, targetBarcode, pttt);
				checkNotLeaving(session, source, ptts);

				RetrievalOrder order = chooseOrder(source, target, ptts);
				if (order == null) {
					throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
							"Tote " + sourceBarcode + " has nothing to pick here, press Confirm");
				}

				// marfa orderului din sursa si cate bucati are in total
				List<StockItem> items = new ArrayList<>();
				int total = 0;
				for (StockItem item : source.getStockItems()) {
					if (item.getReservation() != null
							&& item.getReservation().getRetrievalOrderLine().getOrder().getId().equals(order.getId())) {
						items.add(item);
						total = total + item.getTotalQuantity();
					}
				}
				if (pieces < 0 || pieces >= total) {
					throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter how many of the " + total
							+ " pieces fit in tote " + targetBarcode + ". If all of them fit, press Confirm");
				}
				if (pieces == 0 && !order.equals(target.getShippingOrder())) {
					throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
							"Tote " + targetBarcode + " is empty, put at least one piece in it");
				}

				int remaining = pieces;
				for (StockItem item : items) {
					if (remaining == 0) {
						break;
					}
					if (item.getTotalQuantity() <= remaining) {
						remaining = remaining - item.getTotalQuantity();
						item.setLoadUnit(target);
					} else {
						splitInto(session, item, remaining, target);
						remaining = 0;
					}
				}
				log.info("Sim picking: {} pieces moved from {} to {} for order {}, tote {} is full", pieces,
						sourceBarcode, targetBarcode, order.getOrderId(), targetBarcode);

				if (order.getPickedBy() == null) {
					order.setPickedBy(user);
				}
				target.setShippingOrder(order);
				updateStatus(order);
				String out = chooseOut(session);
				new TransportOrderRepository(session).insert(new TransportOrder(location(session, pttt),
						location(session, out), TransportOrderStatus.ACTIVE, target));
				release(pttt);
				ToteColors.send(targetBarcode, Constants.TOTE_READY); // plin, merge spre OUT
				setReturnValue("Tote " + targetBarcode + " goes to " + out + ", put the other " + (total - pieces)
						+ " pieces of order " + order.getOrderId() + " in the next tote");
			}
		}.run();
	}

	// muta in tinta doar pieces bucati din item; restul ramane in sursa, rezervat
	// pe aceeasi linie
	// daca bucatile nu ies din pachete intregi, deschidem pachetele (item-ul trece
	// pe bucati)
	private void splitInto(Session session, StockItem item, int pieces, LoadUnit target) {
		int size = item.getArticlePackagingUnitType().getPackagingUnitType().getQuantity();
		if (pieces % size != 0) {
			item.setQuantity(item.getTotalQuantity());
			item.setArticlePackagingUnitType(piecePackaging(session, item));
			size = 1;
		}
		item.setQuantity(item.getQuantity() - pieces / size);
		StockItem moved = new StockItem(item.getArticlePackagingUnitType(), pieces / size, target);
		session.persist(moved);

		RetrievalOrderLine line = item.getReservation().getRetrievalOrderLine();
		Reservation reservation = new Reservation();
		reservation.setStockItem(moved);
		reservation.setRetrievalOrderLine(line);
		session.persist(reservation);
		moved.setReservation(reservation);
		line.getReservations().add(reservation); // ca updateStatus sa vada si partea mutata acum
	}

	private ArticlePackagingUnitType piecePackaging(Session session, StockItem item) {
		return session.createNamedQuery(ArticlePackagingUnitType.SINGLE_UNIT_BY_ARTICLE, ArticlePackagingUnitType.class)
				.setParameter("article", item.getArticlePackagingUnitType().getArticle()).setMaxResults(1)
				.uniqueResultOptional().orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Article "
						+ item.getArticlePackagingUnitType().getArticle().getBarcode() + " has no piece packaging"));
	}

	// sursa a fost deja confirmata si pleaca (are TO activ), dar baza o vede pe
	// PTTS pana ajunge la
	// urmatorul punct; un release acum ar da drumul tote-ului urmator, neconfirmat
	// doar un TO care pleaca chiar din statia asta (facut la Confirm); un TO ramas
	// activ spre alta statie
	// (ex. dupa ce s-au schimbat zonele) nu inseamna ca tote-ul pleaca
	private void checkNotLeaving(Session session, LoadUnit source, String ptts) {
		if (isLeaving(session, source, ptts)) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
					"Tote " + source.getBarcode() + " is already leaving, wait for the next tote");
		}
	}

	public void leave(int station, String user) {
		locks.leaveZone(station, user);
	}

	private String stationPoint(List<String> points, int station) {
		if (station < 1 || station > points.size()) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No picking zone " + station);
		}
		return points.get(station - 1);
	}

	// TO-ul tote-ului sursa, dupa ce a ramas in el:
	// gol sau stoc pentru un order automat -> urmatorul DP din PickingConfig, care
	// decide mai departe,
	// altfel (stoc liber sau pentru un order manual) -> TPT1, de unde merge inapoi
	// in picking
	// e creat direct ACTIVE: tote-ul e deja pe banda, il inchide PointHandler cand
	// ajunge
	private void routeSource(Session session, LoadUnit source, String from) {
		// un tote are un singur drum: daca are deja un TO activ (Confirm apasat de doua
		// ori), nu mai cream altul
		List<TransportOrder> activeOrders = session
				.createNamedQuery(TransportOrder.FIND_ACTIVE_BY_LOAD_UNIT, TransportOrder.class)
				.setParameter("loadUnit", source).setParameter("status", TransportOrderStatus.ACTIVE).getResultList();
		if (!activeOrders.isEmpty()) {
			log.warn("Sim picking: tote {} already goes to {}, no second transport order", source.getBarcode(),
					activeOrders.get(0).getTarget().getName());
			return;
		}

		boolean empty = true;
		Long automaticOrder = null;
		// source.getStockItems() inca vede ce tocmai am mutat in tinta, deci numaram
		// doar ce e tot in sursa
		for (StockItem item : source.getStockItems()) {
			if (item.getLoadUnit().getBarcode().equals(source.getBarcode())) {
				empty = false;
				if (item.getReservation() != null && automaticOrder == null) {
					RetrievalOrder order = item.getReservation().getRetrievalOrderLine().getOrder();
					if (order.isAutomatic()) {
						automaticOrder = order.getId();
					}
				}
			}
		}

		String barcode = source.getBarcode();
		String next;
		if (empty || automaticOrder != null) {
			// gol sau cu marfa pentru un order automat: merge la urmatorul DP, care decide
			// mai departe
			next = PickingConfig.getByPickingTargetLocation(from).getTargetLocationAfterConfirm();
		} else {
			// stoc liber sau pentru un order manual: iese de pe banda
			next = Constants.TPT1;
		}

		new TransportOrderRepository(session).insert(new TransportOrder(location(session, from),
				location(session, next), TransportOrderStatus.ACTIVE, source));
		log.info("Sim picking: tote {} goes from {} to {}", barcode, from, next);
	}

	// OUT-ul cu cele mai putine tote-uri (aflate acolo sau pe drum spre el, cu TO
	// deschis)
	private String chooseOut(Session session) {
		String best = Constants.OUT_POINTS.get(0);
		long bestCount = Long.MAX_VALUE;
		for (String out : Constants.OUT_POINTS) {
			long count = session.createNamedQuery(LoadUnit.COUNT_BY_LOCATION_NAME, Long.class).setParameter("name", out)
					.getSingleResult()
					+ session.createNamedQuery(TransportOrder.COUNT_OPEN_BY_TARGET_NAME, Long.class)
							.setParameter("target", out).setParameterList("open", Constants.OPEN_TRANSPORT_STATUSES)
							.getSingleResult();
			if (count < bestCount) {
				best = out;
				bestCount = count;
			}
		}
		return best;
	}

	private Location location(Session session, String name) {
		return new LocationRepository(session).findByName(name)
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
						"Location " + name + " is missing"));
	}

	// ii spunem simulatorului sa dea drumul tote-ului din punct
	// daca nu merge, exceptia anuleaza si mutarea stocului si TO-ul (tranzactia se
	// intoarce)
	private void release(String point) {
		try {
			StationControl.getInstance().release(point);
		} catch (Exception e) {
			throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
					"Cannot release " + point + ": " + e.getMessage());
		}
		log.info("Sim picking: {} released", point);
	}

	// tote-ul cu barcode-ul dat trebuie sa fie chiar in punctul asteptat
	private LoadUnit findToteAt(Session session, String barcode, String point) {
		LoadUnit tote = new LoadUnitRepository(session).findByBarcode(barcode)
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cannot find tote " + barcode));
		if (!tote.getLocation().getName().equals(point)) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
					"Tote " + barcode + " is not on " + point + " anymore, wait for the screen to refresh");
		}
		return tote;
	}

	// orderul pentru care e rezervata marfa din tote (primul stock item rezervat);
	// null daca nu e nimic rezervat
	private RetrievalOrder findOrder(LoadUnit tote) {
		for (StockItem item : tote.getStockItems()) {
			if (item.getReservation() != null) {
				return item.getReservation().getRetrievalOrderLine().getOrder();
			}
		}
		return null;
	}

	// orderul pe care lucreaza statia: al tintei daca are deja ceva in ea,
	// altfel primul order automat din sursa care e alocat statiei asteia;
	// orderele manuale nu se iau aici
	// null daca nu e nimic de luat
	private RetrievalOrder chooseOrder(LoadUnit source, LoadUnit target, String ptts) {
		RetrievalOrder targetOrder = findOrder(target);
		if (targetOrder != null) {
			return targetOrder;
		}
		for (StockItem item : source.getStockItems()) {
			if (item.getReservation() != null) {
				RetrievalOrder order = item.getReservation().getRetrievalOrderLine().getOrder();
				if (order.isAutomatic() && order.getPickingLocation() != null
						&& ptts.equals(order.getPickingLocation().getName())) {
					return order;
				}
			}
		}
		return null;
	}

	// linia e PICKED cand are toata cantitatea in tote-urile tinta ale orderului,
	// STARTED cand are
	// doar o parte
	// orderul e PICKED cand toate liniile sunt PICKED, altfel STARTED
	private void updateStatus(RetrievalOrder order) {
		boolean complete = true;
		for (RetrievalOrderLine line : order.getLines()) {
			int pieces = piecesPicked(line, order);
			if (pieces >= line.getQuantity()) {
				line.setStatus(RetrievalOrderLineStatus.PICKED);
			} else {
				complete = false;
				if (pieces > 0) {
					line.setStatus(RetrievalOrderLineStatus.STARTED);
				}
			}
		}
		if (complete) {
			order.setStatus(RetrievalOrderStatus.PICKED);
		} else {
			order.setStatus(RetrievalOrderStatus.STARTED);
		}
	}

	// cate bucati rezervate pentru linie sunt deja in tote-urile tinta ale
	// orderului (shippingOrder),
	// adica si in cele trimise deja la OUT
	// mergem prin rezervari si nu prin target.getStockItems(), pentru ca lista aia
	// nu vede mutarile facute acum
	private int piecesPicked(RetrievalOrderLine line, RetrievalOrder order) {
		int pieces = 0;
		for (Reservation reservation : line.getReservations()) {
			StockItem item = reservation.getStockItem();
			if (order.equals(item.getLoadUnit().getShippingOrder())) {
				pieces = pieces + item.getTotalQuantity();
			}
		}
		return pieces;
	}
}