package ro.demo.usersbackend.server.mfs;

import org.hibernate.Session;

import ro.demo.usersbackend.common.Constants;
import ro.demo.usersbackend.core.persistence.WithSessionAndTransaction;
import ro.demo.usersbackend.entity.LoadUnit;
import ro.demo.usersbackend.repository.LoadUnitRepository;

public class DP16Handler extends DecisionPointHandler {
	// QC oprit pentru teste: DP16 trimite totul spre shipping; true cand QC e gata
//	public static final boolean QC_ENABLED = false;

	public DP16Handler() {
		super(Constants.DP16);
	}

	// 0 = C72 sus spre QC, 1 = C75 dreapta spre shipping (ordinea din Sim)
	@Override
	protected int decide(String loadUnitBarcode, String target) {
//		if (!QC_ENABLED) {
//			return 0; // QC oprit: nu se verifica nimic, tot ce vine merge la shipping
//		}
		return new WithSessionAndTransaction<Integer>() {
			@Override
			protected void executeBusinessLogic(Session session) {
				LoadUnit loadUnit = new LoadUnitRepository(session).findByBarcode(loadUnitBarcode).orElse(null);
				boolean qc = loadUnit != null
						&& loadUnit.getStockItems().stream().filter(item -> item.getReservation() != null)
								.anyMatch(item -> item.getReservation().getRetrievalOrderLine().getOrder().isQc());
				setReturnValue(qc ? 1 : 0);
			}
		}.run();
	}
}
