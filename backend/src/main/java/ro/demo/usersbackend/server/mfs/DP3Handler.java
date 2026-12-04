package ro.demo.usersbackend.server.mfs;

import org.hibernate.Session;

import ro.demo.usersbackend.common.Constants;
import ro.demo.usersbackend.core.persistence.WithSessionAndTransaction;
import ro.demo.usersbackend.entity.StockItem;

public class DP3Handler extends DecisionPointHandler {

	public DP3Handler() {
		super(Constants.DP3);
	}

	// 0 = DP3 -> DP1 (C10) ; 1 = DP3 -> EMPTY (C11)
	@Override
	protected int decide(String loadUnit, String target) {
		if (target != null) {
			// spre bucla de jos (C11 -> EMPTY): tote-urile spre un PTTT si cele trimise spre EMPTY (ex. scoase din
			// EMPTY_TOTES), altfel un tote cu TO spre EMPTY s-ar invarti la nesfarsit pe bucla de sus
			return Constants.PTTT_POINTS.contains(target) || Constants.EMPTY.equals(target) ? 1 : 0;
		}

		long stockItems = new WithSessionAndTransaction<Long>() {
			@Override
			protected void executeBusinessLogic(Session session) {
				setReturnValue(session.createNamedQuery(StockItem.COUNT_BY_LOAD_UNIT_BARCODE, Long.class)
						.setParameter("barcode", loadUnit).getSingleResult());
			}
		}.run();
		return stockItems == 0 ? 1 : 0;
	}
}