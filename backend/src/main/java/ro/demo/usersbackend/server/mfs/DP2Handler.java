package ro.demo.usersbackend.server.mfs;

import org.hibernate.Session;

import ro.demo.usersbackend.common.Constants;
import ro.demo.usersbackend.common.Queries;
import ro.demo.usersbackend.core.persistence.WithSessionAndTransaction;
import ro.demo.usersbackend.entity.LoadUnit;
import ro.demo.usersbackend.entity.Location;
import ro.demo.usersbackend.entity.StockItem;
import ro.demo.usersbackend.entity.TransportOrder;
import ro.demo.usersbackend.entity.TransportOrderStatus;
import ro.demo.usersbackend.repository.LoadUnitRepository;
import ro.demo.usersbackend.repository.LocationRepository;
import ro.demo.usersbackend.repository.TransportOrderRepository;

public class DP2Handler extends DecisionPointHandler {

	public DP2Handler() {
		super(Constants.DP2);
	}

	// DP2 decide singur pentru un tote fara TO (rezervat -> bucla, liber -> TPT1), nu il tine pe loc
	@Override
	protected boolean holdsTotesWithoutOrder() {
		return false;
	}

	// 0 = DP2 -> TPT1 (C5) ; 1 = DP2 -> IP1 (C4), bucla
	// iese la TPT1 daca TO-ul e spre TPT1 sau spre o locatie din afara benzii (ex.
	// PICK), altfel (PTTS, PTTT) mai face o tura
	// fara TO: gol sau cu stoc pentru un order automat -> bucla, altfel TPT1
	@Override
	protected int decide(String loadUnitBarcode, String target) {
		if (target != null && (target.startsWith("PICK") || Constants.TPT1.equals(target))) {
			// tote-ul mergea in depozit, dar intre timp ReservationService i-a rezervat marfa pentru un order
			// automat (rezerva si de pe banda): nu-l mai bagam in depozit, face o tura spre statii
			// tote-ul de la QC merge mereu in depozit, il scoate AutomaticRetrievalService cand orderul e rezervat
			if (hasAutomaticStock(loadUnitBarcode) && !isComingFromQc(loadUnitBarcode)) {
				return sendToLoop(loadUnitBarcode);
			}
			return 0;
		}
		if (target != null && !Constants.DP2.equals(target)) {
			return 1;
		}

		return new WithSessionAndTransaction<Integer>() {

			@Override
			protected void executeBusinessLogic(Session session) {
				boolean sendToStrage = true;
				LocationRepository locationRepository = new LocationRepository(session);

				LoadUnit loadUnit = new LoadUnitRepository(session).findByBarcode(loadUnitBarcode).get();

				Location dp = locationRepository.findByName(Constants.DP2).get();
				Location storage = locationRepository.findByName(Constants.TPT1).get();
				Location nextPoint = locationRepository.findByName(Constants.DP10).get();

				if (loadUnit.getStockItems().isEmpty()) {
					setReturnValue(1);
					return;
				}

				for (StockItem item : loadUnit.getStockItems()) {
					if (item.getReservation() != null) {
						sendToStrage = false;
					}
				}

				Location target;
				if (sendToStrage) {
					target = storage;
					setReturnValue(0);
				} else {
					target = nextPoint;
					setReturnValue(1);
				}
				finishOpenOrders(session, loadUnit);
				new TransportOrderRepository(session)
						.save(new TransportOrder(dp, target, TransportOrderStatus.ACTIVE, loadUnit));
			}
		}.run();
	}

	// tote-ul are marfa rezervata pentru un order automat
	private boolean hasAutomaticStock(String loadUnitBarcode) {
		return new WithSessionAndTransaction<Boolean>() {
			@Override
			protected void executeBusinessLogic(Session session) {
				setReturnValue(session.createNamedQuery(Queries.COUNT_AUTOMATIC_BY_LOAD_UNIT_BARCODE, Long.class)
						.setParameter("barcode", loadUnitBarcode).getSingleResult() > 0);
			}
		}.run();
	}

	private boolean isComingFromQc(String loadUnitBarcode) {
		return new WithSessionAndTransaction<Boolean>() {
			@Override
			protected void executeBusinessLogic(Session session) {
				LoadUnit loadUnit = new LoadUnitRepository(session).findByBarcode(loadUnitBarcode).get();
				setReturnValue(session.createNamedQuery(TransportOrder.FIND_ACTIVE_BY_LOAD_UNIT, TransportOrder.class)
						.setParameter("loadUnit", loadUnit).setParameter("status", TransportOrderStatus.ACTIVE)
						.getResultList().stream().anyMatch(order -> Constants.QC.equals(order.getSource().getName())));
			}
		}.run();
	}

	// TO-ul vechi (spre depozit) se inchide, tote-ul primeste TO spre DP10 si merge pe bucla (raspuns 1)
	private int sendToLoop(String loadUnitBarcode) {
		return new WithSessionAndTransaction<Integer>() {
			@Override
			protected void executeBusinessLogic(Session session) {
				LocationRepository locationRepository = new LocationRepository(session);
				LoadUnit loadUnit = new LoadUnitRepository(session).findByBarcode(loadUnitBarcode).get();
				finishOpenOrders(session, loadUnit);
				new TransportOrderRepository(session).save(new TransportOrder(locationRepository.findByName(Constants.DP2)
						.get(), locationRepository.findByName(Constants.DP10).get(), TransportOrderStatus.ACTIVE, loadUnit));
				setReturnValue(1);
			}
		}.run();
	}
}