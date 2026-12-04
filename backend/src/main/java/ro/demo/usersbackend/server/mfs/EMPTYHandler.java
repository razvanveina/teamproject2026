package ro.demo.usersbackend.server.mfs;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.hibernate.Session;

import ro.demo.usersbackend.common.Constants;
import ro.demo.usersbackend.core.persistence.WithSessionAndTransaction;
import ro.demo.usersbackend.entity.LoadUnit;
import ro.demo.usersbackend.entity.LoadUnitType;
import ro.demo.usersbackend.entity.Location;
import ro.demo.usersbackend.entity.TransportOrder;
import ro.demo.usersbackend.entity.TransportOrderStatus;

// EMPTY: 0 = C12, ramane pe bucla de jos (default); 1 = C87, iese in EMPTY_TOTES
// un tote gol iese de pe banda cand sunt deja prea multe tote-uri goale pe ea, ca sa nu se blocheze benzile
public class EMPTYHandler extends DecisionPointHandler {
	private static final Logger log = LogManager.getLogger(EMPTYHandler.class);

	public EMPTYHandler() {
		super(Constants.EMPTY);
	}

	// tote-urile cu marfa trec mai departe ca pana acum, nu le tinem pe loc
	@Override
	protected boolean holdsTotesWithoutOrder() {
		return false;
	}

	@Override
	protected int decide(String loadUnitBarcode, String target) {
		if (target != null) {
			return Constants.EMPTY_TOTES.equals(target) ? 1 : 0;
		}

		return new WithSessionAndTransaction<Integer>() {
			@Override
			protected void executeBusinessLogic(Session session) {
				LoadUnit tote = session.createNamedQuery(LoadUnit.BY_BARCODE, LoadUnit.class)
						.setParameter("barcode", loadUnitBarcode).getSingleResult();
				if (!tote.getStockItems().isEmpty()) {
					setReturnValue(0);
					return;
				}

				long emptyOnConveyor = session.createNamedQuery(LoadUnit.COUNT_EMPTY_TOTES_ON_POINTS, Long.class)
						.setParameter("tote", LoadUnitType.TOTE)
						.setParameterList("points", Constants.CONVEYOR_POINTS).getSingleResult();
				if (emptyOnConveyor <= Constants.MAX_EMPTY_TOTES_ON_CONVEYOR) {
					setReturnValue(0);
					return;
				}

				Location here = session.createNamedQuery(Location.BY_NAME, Location.class)
						.setParameter("name", Constants.EMPTY).getSingleResult();
				Location emptyTotes = session.createNamedQuery(Location.BY_NAME, Location.class)
						.setParameter("name", Constants.EMPTY_TOTES).getSingleResult();
				finishOpenOrders(session, tote);
				session.persist(new TransportOrder(here, emptyTotes, TransportOrderStatus.ACTIVE, tote));
				log.info("{}: {} empty totes on the conveyor, tote {} goes to {}", Constants.EMPTY, emptyOnConveyor,
						loadUnitBarcode, Constants.EMPTY_TOTES);
				setReturnValue(1);
			}
		}.run();
	}
}
