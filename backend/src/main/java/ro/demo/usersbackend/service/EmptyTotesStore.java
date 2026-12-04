package ro.demo.usersbackend.service;

import java.util.List;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.hibernate.Session;

import ro.demo.usersbackend.common.Constants;
import ro.demo.usersbackend.entity.LoadUnit;
import ro.demo.usersbackend.entity.LoadUnitType;
import ro.demo.usersbackend.entity.Location;
import ro.demo.usersbackend.entity.TransportOrder;
import ro.demo.usersbackend.entity.TransportOrderStatus;
import ro.demo.usersbackend.repository.LoadUnitRepository;
import ro.demo.usersbackend.repository.TransportOrderRepository;

// Empty Totes Zone: locatia EMPTY_TOTES tine tote-urile goale care nu sunt pe banda
// EMPTY trimite acolo tote-urile goale in plus (peste MAX_EMPTY_TOTES_ON_CONVEYOR), iar de aici ies inapoi pe
// banda prin TPS3 cand sunt prea putine (sub MIN_EMPTY_TOTES_ON_CONVEYOR)
public final class EmptyTotesStore {
	private static final Logger log = LogManager.getLogger(EmptyTotesStore.class);

	private EmptyTotesStore() {
	}

	// completeaza EMPTY_TOTES pana la EMPTY_TOTES_AT_START tote-uri goale (dupa InitialDataCreator / Clean database)
	public static void fill(Session session) {
		Location store = location(session, Constants.EMPTY_TOTES);
		long existing = session.createNamedQuery(LoadUnit.COUNT_BY_LOCATION_NAME, Long.class)
				.setParameter("name", Constants.EMPTY_TOTES).getSingleResult();
		LoadUnitRepository loadUnitRepository = new LoadUnitRepository(session);
		for (long i = existing; i < Constants.EMPTY_TOTES_AT_START; i++) {
			LoadUnit tote = new LoadUnit();
			tote.setBarcode(newToteBarcode(session, loadUnitRepository));
			tote.setType(LoadUnitType.TOTE);
			tote.setLocation(store);
			loadUnitRepository.insert(tote);
		}
		log.info("Empty totes: {} empty totes in {}", Math.max(existing, Constants.EMPTY_TOTES_AT_START),
				Constants.EMPTY_TOTES);
	}

	// sub MIN_EMPTY_TOTES_ON_CONVEYOR tote-uri goale pe banda (numarate si cele deja pornite din EMPTY_TOTES):
	// tote-uri goale din EMPTY_TOTES primesc TO NEW spre EMPTY; procesul de retrieval trimite GET-ul la TPS3
	public static void sendToConveyor(Session session) {
		long onConveyor = session.createNamedQuery(LoadUnit.COUNT_EMPTY_TOTES_ON_POINTS, Long.class)
				.setParameter("tote", LoadUnitType.TOTE).setParameterList("points", Constants.CONVEYOR_POINTS)
				.getSingleResult();
		long leaving = session.createNamedQuery(TransportOrder.COUNT_OPEN_BY_SOURCE_NAME, Long.class)
				.setParameter("source", Constants.EMPTY_TOTES)
				.setParameterList("open", Constants.OPEN_TRANSPORT_STATUSES).getSingleResult();
		long missing = Constants.MIN_EMPTY_TOTES_ON_CONVEYOR - onConveyor - leaving;
		if (missing <= 0) {
			return;
		}

		Location store = location(session, Constants.EMPTY_TOTES);
		Location empty = location(session, Constants.EMPTY);
		TransportOrderRepository transportOrderRepository = new TransportOrderRepository(session);
		List<LoadUnit> totes = new LoadUnitRepository(session).findByLocationName(Constants.EMPTY_TOTES);
		int sent = 0;
		for (LoadUnit tote : totes) {
			if (sent >= missing) {
				break;
			}
			if (!tote.getStockItems().isEmpty() || !transportOrderRepository.findActiveAndNewByLoadUnit(tote).isEmpty()) {
				continue;
			}
			session.persist(new TransportOrder(store, empty, TransportOrderStatus.NEW, tote));
			sent++;
		}
		if (sent > 0) {
			log.info("Empty totes: {} empty totes on the conveyor, {} sent from {}", onConveyor, sent,
					Constants.EMPTY_TOTES);
		} else if (totes.isEmpty()) {
			log.warn("Empty totes: only {} empty totes on the conveyor and none left in {}", onConveyor,
					Constants.EMPTY_TOTES);
		}
	}

	private static Location location(Session session, String name) {
		return session.createNamedQuery(Location.BY_NAME, Location.class).setParameter("name", name)
				.getSingleResult();
	}

	// acelasi fel de barcode ca la decanting (TOTE_SEQUENCE); sarim peste cele folosite deja
	private static String newToteBarcode(Session session, LoadUnitRepository loadUnitRepository) {
		String barcode;
		do {
			Long next = session
					.createNativeQuery("SELECT " + Constants.TOTE_SEQUENCE + ".NEXTVAL FROM DUAL", Long.class)
					.getSingleResult();
			barcode = String.format(Constants.TOTE_BARCODE, next);
		} while (loadUnitRepository.findByBarcode(barcode).isPresent());
		return barcode;
	}
}
