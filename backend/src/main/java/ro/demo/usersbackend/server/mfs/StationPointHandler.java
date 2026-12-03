package ro.demo.usersbackend.server.mfs;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.hibernate.Session;

import ro.demo.usersbackend.core.persistence.WithSessionAndTransaction;
import ro.demo.usersbackend.entity.LoadUnit;
import ro.demo.usersbackend.entity.TransportOrder;
import ro.demo.usersbackend.entity.TransportOrderStatus;
import ro.demo.usersbackend.messaging.MfsMessages;
import ro.demo.usersbackend.messaging.MfsMessages.Arrived;

// punctele statiilor de picking (PTTS1..3, PTTT1..3): tote-ul sta pe punct pana primeste release
// release-ul il da ecranul statiei la Confirm; daca simulatorul a fost repornit intre timp, release-ul
// s-a pierdut si tote-ul reapare pe punct (Setup). Il recunoastem dupa TO-ul activ care pleaca deja
// din acest punct (facut la Confirm) si ii dam iar release.
public class StationPointHandler extends PointHandler {
	private static final Logger log = LogManager.getLogger(StationPointHandler.class);

	private final String point;

	public StationPointHandler(String point) {
		super(point);
		this.point = point;
	}

	@Override
	public void handle(String telegram) throws Exception {
		super.handle(telegram);

		String barcode = MfsMessages.fromJson(telegram, Arrived.class).loadUnit();
		boolean alreadyConfirmed = new WithSessionAndTransaction<Boolean>() {
			@Override
			protected void executeBusinessLogic(Session session) {
				LoadUnit tote = session.createNamedQuery(LoadUnit.BY_BARCODE, LoadUnit.class)
						.setParameter("barcode", barcode).uniqueResultOptional().orElse(null);
				boolean leaving = false;
				if (tote != null) {
					for (TransportOrder order : session
							.createNamedQuery(TransportOrder.FIND_ACTIVE_BY_LOAD_UNIT, TransportOrder.class)
							.setParameter("loadUnit", tote).setParameter("status", TransportOrderStatus.ACTIVE)
							.getResultList()) {
						if (point.equals(order.getSource().getName())) {
							leaving = true;
						}
					}
				}
				setReturnValue(leaving);
			}
		}.run();

		if (alreadyConfirmed) {
			log.warn("{}: tote {} was already confirmed, release sent again", point, barcode);
			StationControl.getInstance().release(point);
		}
	}
}
