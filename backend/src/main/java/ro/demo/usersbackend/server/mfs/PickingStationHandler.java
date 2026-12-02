package ro.demo.usersbackend.server.mfs;

import java.util.List;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.hibernate.Session;

import ro.demo.usersbackend.common.Constants;
import ro.demo.usersbackend.core.persistence.WithSessionAndTransaction;
import ro.demo.usersbackend.entity.LoadUnit;
import ro.demo.usersbackend.entity.RetrievalOrder;
import ro.demo.usersbackend.entity.RetrievalOrderStatus;
import ro.demo.usersbackend.entity.StockItem;
import ro.demo.usersbackend.entity.TransportOrder;
import ro.demo.usersbackend.entity.TransportOrderStatus;
import ro.demo.usersbackend.repository.LoadUnitRepository;
import ro.demo.usersbackend.repository.LocationRepository;
import ro.demo.usersbackend.repository.TransportOrderRepository;
import ro.demo.usersbackend.service.PickingConfig;

public abstract class PickingStationHandler extends DecisionPointHandler {
	private static final Logger log = LogManager.getLogger(PickingStationHandler.class);

	protected PickingStationHandler(String point) {
		super(point);
	}

	@Override
	protected int decide(String loadUnitBarcode, String target) {
		if (!point.equals(target)) {
			return 1;
		}

		return new WithSessionAndTransaction<Integer>() {
			@Override
			protected void executeBusinessLogic(Session session) {
				PickingConfig config = PickingConfig.getBySourceLocation(point);
				String station = config.getPickingTargetLocation();
				LocationRepository locations = new LocationRepository(session);
				LoadUnit loadUnit = new LoadUnitRepository(session).findByBarcode(loadUnitBarcode).get();

				boolean forThisStation = false;
				boolean stationFree = canTakeNewOrder(session, station);
				for (StockItem item : loadUnit.getStockItems()) {
					if (item.getReservation() == null) {
						continue;
					}
					RetrievalOrder order = item.getReservation().getRetrievalOrderLine().getOrder();
					if (!order.isAutomatic()) {
						continue;
					}
					if (order.getPickingLocation() == null && stationFree) {
						order.setPickingLocation(locations.findByName(station).get());
						stationFree = false;
						log.info("{}: order {} allocated to {}", point, order.getOrderId(), station);
					}
					if (order.getPickingLocation() != null && station.equals(order.getPickingLocation().getName())) {
						forThisStation = true;
					}
				}

				boolean enter = forThisStation && hasRoom(session, station, loadUnitBarcode);
				String next = enter ? station : config.getTargetLocationAfterConfirm();
				new TransportOrderRepository(session).save(new TransportOrder(locations.findByName(point).get(),
						locations.findByName(next).get(), TransportOrderStatus.ACTIVE, loadUnit));
				setReturnValue(enter ? 0 : 1);
			}
		}.run();
	}

	private boolean canTakeNewOrder(Session session, String ptts) {
		long inProgress = session
				.createNamedQuery(RetrievalOrder.COUNT_IN_PROGRESS_BY_PICKING_LOCATION, Long.class)
				.setParameter("station", ptts)
				.setParameterList("done", List.of(RetrievalOrderStatus.PICKED, RetrievalOrderStatus.FINISHED))
				.getSingleResult();
		return inProgress < Constants.MAX_ORDERS_PER_STATION;
	}

	private boolean hasRoom(Session session, String ptts, String barcode) {
		long inStation = session.createNamedQuery(LoadUnit.COUNT_BY_LOCATION_NAME, Long.class)
				.setParameter("name", ptts).getSingleResult();
		long inLane = session.createNamedQuery(TransportOrder.COUNT_IN_LANE_TO_TARGET, Long.class)
				.setParameter("active", TransportOrderStatus.ACTIVE).setParameter("target", ptts)
				.setParameter("point", point).setParameter("barcode", barcode).getSingleResult();
		return inStation + inLane < Constants.PTTS_LANE_SLOTS + 1;
	}
}
