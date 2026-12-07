package ro.demo.usersbackend.server.reservation;

import java.util.List;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.hibernate.Session;

import ro.demo.usersbackend.common.Constants;
import ro.demo.usersbackend.core.persistence.WithSessionAndTransaction;
import ro.demo.usersbackend.entity.LoadUnit;
import ro.demo.usersbackend.entity.Location;
import ro.demo.usersbackend.entity.RetrievalOrder;
import ro.demo.usersbackend.entity.RetrievalOrderStatus;
import ro.demo.usersbackend.entity.StockItem;
import ro.demo.usersbackend.entity.TransportOrder;
import ro.demo.usersbackend.entity.TransportOrderStatus;
import ro.demo.usersbackend.repository.LoadUnitRepository;
import ro.demo.usersbackend.repository.LocationRepository;
import ro.demo.usersbackend.server.mfs.StationControl;
import ro.demo.usersbackend.server.process.AbstractProcess;

// un tote cu marfa lipsa ramane in QC pana cand orderul lui e rezervat din nou, dupa pleaca spre PTTS ca sursa
// si se repickuieste impreuna cu marfa lipsa in tote-ul gol din PTTT
public class QualityCheckReleaseProcess extends AbstractProcess {
	private static final Logger log = LogManager.getLogger(QualityCheckReleaseProcess.class);

	public QualityCheckReleaseProcess() {
		super("qualityCheckReleaseProcess");
	}

	@Override
	protected void doAction() {
		try {
			boolean isReadyToLeave = new WithSessionAndTransaction<Boolean>() {
				@Override
				protected void executeBusinessLogic(Session session) {
					setReturnValue(sendToPickingStationIfReserved(session));
				}
			}.run();

			if (isReadyToLeave) {
				StationControl.getInstance().release(Constants.QC, Constants.QC_MISSING_ITEMS_EXIT);
			}
		} catch (Exception e) {
			log.error("QC: cannot check the tote waiting for stock: {}", e.toString());
		}
	}

	private boolean sendToPickingStationIfReserved(Session session) {
		List<LoadUnit> totesAtQc = new LoadUnitRepository(session).findByLocationName(Constants.QC);
		if (totesAtQc.isEmpty()) {
			return false;
		}

		LoadUnit tote = totesAtQc.get(0);
		RetrievalOrder order = findReservedOrder(tote);
		if (order == null || order.getStatus() != RetrievalOrderStatus.ACTIVE || isLeavingQc(session, tote)) {
			return false;
		}

		if (order.getPickingLocation() == null) {
			log.warn("QC: order {} of tote {} has no picking station, the tote stays in QC", order.getOrderId(),
					tote.getBarcode());
			return false;
		}

		Location pickingStation = order.getPickingLocation();
		Location qc = new LocationRepository(session).findByName(Constants.QC).orElseThrow();

		finishActiveTransportOrders(session, tote);
		tote.setShippingOrder(null);
		session.persist(new TransportOrder(qc, pickingStation, TransportOrderStatus.ACTIVE, tote));
		log.info("QC: order {} reserved again, tote {} goes to {} as source", order.getOrderId(), tote.getBarcode(),
				pickingStation.getName());
		return true;
	}

	private RetrievalOrder findReservedOrder(LoadUnit tote) {
		for (StockItem item : tote.getStockItems()) {
			if (item.getReservation() != null) {
				return item.getReservation().getRetrievalOrderLine().getOrder();
			}
		}
		return null;
	}

	private boolean isLeavingQc(Session session, LoadUnit tote) {
		return findActiveTransportOrders(session, tote).stream()
				.anyMatch(order -> Constants.QC.equals(order.getSource().getName()));
	}

	private void finishActiveTransportOrders(Session session, LoadUnit tote) {
		for (TransportOrder activeOrder : findActiveTransportOrders(session, tote)) {
			activeOrder.setStatus(TransportOrderStatus.FINISHED);
			log.info("QC: old transport order {} of tote {} to {} finished", activeOrder.getId(), tote.getBarcode(),
					activeOrder.getTarget().getName());
		}
	}

	private List<TransportOrder> findActiveTransportOrders(Session session, LoadUnit tote) {
		return session.createNamedQuery(TransportOrder.FIND_ACTIVE_BY_LOAD_UNIT, TransportOrder.class)
				.setParameter("loadUnit", tote).setParameter("status", TransportOrderStatus.ACTIVE)
				.getResultList();
	}
}
