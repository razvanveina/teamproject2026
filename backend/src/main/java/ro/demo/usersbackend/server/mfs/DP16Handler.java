package ro.demo.usersbackend.server.mfs;

import org.hibernate.Session;

import ro.demo.usersbackend.common.Constants;
import ro.demo.usersbackend.core.persistence.WithSessionAndTransaction;
import ro.demo.usersbackend.entity.LoadUnit;
import ro.demo.usersbackend.entity.RetrievalOrder;
import ro.demo.usersbackend.repository.LoadUnitRepository;

public class DP16Handler extends DecisionPointHandler {
	public DP16Handler() {
		super(Constants.DP16);
	}

	// 1 = sus spre QC, 0 = dreapta spre gate-uri (DP15)
	@Override
	protected int decide(String loadUnitBarcode, String target) {
		return new WithSessionAndTransaction<Integer>() {
			@Override
			protected void executeBusinessLogic(Session session) {
				LoadUnit loadUnit = new LoadUnitRepository(session).findByBarcode(loadUnitBarcode).get();

				RetrievalOrder order = loadUnit.getStockItems().get(0).getReservation().getRetrievalOrderLine()
						.getOrder();

				if (order.isQc()) {
					setReturnValue(1);
				} else {
					setReturnValue(0);
				}
			}
		}.run();
	}
}
