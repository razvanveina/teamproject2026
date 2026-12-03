package ro.demo.usersbackend.server.mfs;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.hibernate.Session;

import ro.demo.usersbackend.common.Constants;
import ro.demo.usersbackend.core.persistence.WithSessionAndTransaction;
import ro.demo.usersbackend.entity.LoadUnit;
import ro.demo.usersbackend.entity.StorageLocation;
import ro.demo.usersbackend.entity.TransportOrder;
import ro.demo.usersbackend.entity.TransportOrderErrorReason;
import ro.demo.usersbackend.entity.TransportOrderStatus;
import ro.demo.usersbackend.messaging.MfsMessages;
import ro.demo.usersbackend.messaging.MfsMessages.Arrived;
import ro.demo.usersbackend.server.transport.ToteTransportService;

public class TPT1Handler extends PointHandler {
	private static final Logger log = LogManager.getLogger(TPT1Handler.class);

	public TPT1Handler() {
		super(Constants.TPT1);
	}

	// tote-ul cu TO spre o locatie din afara benzii (PICK) iese din simulator
	// il punem in locatia tinta, terminam TO-ul si dupa commit eliberam TPT1
	@Override
	public void handle(String telegram) throws Exception {
		super.handle(telegram);

		String barcode = MfsMessages.fromJson(telegram, Arrived.class).loadUnit();
		boolean delivered = new WithSessionAndTransaction<Boolean>() {
			@Override
			protected void executeBusinessLogic(Session session) {
				setReturnValue(deliver(session, barcode));
			}
		}.run();

		if (delivered) {
			StationControl.getInstance().release(Constants.TPT1);
		}
	}

	private boolean deliver(Session session, String barcode) {
		LoadUnit loadUnit = session.createNamedQuery(LoadUnit.BY_BARCODE, LoadUnit.class)
				.setParameter("barcode", barcode).uniqueResultOptional().orElse(null);
		if (loadUnit == null) {
			return false;
		}

		for (TransportOrder order : session
				.createNamedQuery(TransportOrder.FIND_ACTIVE_BY_LOAD_UNIT, TransportOrder.class)
				.setParameter("loadUnit", loadUnit).setParameter("status", TransportOrderStatus.ACTIVE)
				.getResultList()) {
			if (!Constants.CONVEYOR_POINTS.contains(order.getTarget().getName())) {
				// locul a fost ales cand tote-ul a plecat; daca intre timp l-a ocupat alt tote, TO-ul
				// trece pe ERROR si tote-ul primeste mai jos un loc liber nou
				if (order.getTarget() instanceof StorageLocation && order.getTarget().getLoadUnit() != null
						&& !order.getTarget().getLoadUnit().equals(loadUnit)) {
					order.setErrorReason(TransportOrderErrorReason.TARGET_LOCATION_OCCUPIED);
					order.setStatus(TransportOrderStatus.ERROR);
					log.warn("{}: {} is taken by {}, transport order {} set to ERROR", Constants.TPT1,
							order.getTarget().getName(), order.getTarget().getLoadUnit().getBarcode(), order.getId());
					break;
				}
				loadUnit.setLocation(order.getTarget());
				order.setStatus(TransportOrderStatus.FINISHED);
				log.info("{}: load unit {} delivered to {}, transport order {} finished", Constants.TPT1, barcode,
						order.getTarget().getName(), order.getId());
				return true;
			}
		}

		if (loadUnit.getStockItems().isEmpty()) {
			return false;
		}

		StorageLocation place = ToteTransportService.choosePickingPlace(session, loadUnit);
		if (place == null) {
			log.warn("{}: no free picking location for load unit {}, it stays", Constants.TPT1, barcode);
			return false;
		}

		session.persist(new TransportOrder(loadUnit.getLocation(), place, TransportOrderStatus.FINISHED, loadUnit));
		loadUnit.setLocation(place);
		log.info("{}: load unit {} delivered to {}", Constants.TPT1, barcode, place.getName());
		return true;
	}
}