package ro.demo.usersbackend.server.mfs;

import org.hibernate.Session;

import ro.demo.usersbackend.common.Constants;
import ro.demo.usersbackend.core.persistence.WithSessionAndTransaction;
import ro.demo.usersbackend.entity.LoadUnit;
import ro.demo.usersbackend.entity.LoadUnitType;

public class DP15Handler extends DecisionPointHandler {
	public DP15Handler() {
		super(Constants.DP15);
	}

	// 0 = sus spre C03 (tote-uri goale), 1 = jos spre gate-uri (cartoane)
	@Override
	protected int decide(String loadUnit, String target) {
		return new WithSessionAndTransaction<Integer>() {
			@Override
			protected void executeBusinessLogic(Session session) {
				LoadUnit unit = session.createNamedQuery(LoadUnit.BY_BARCODE, LoadUnit.class)
						.setParameter("barcode", loadUnit).getSingleResult();
				setReturnValue(unit.getType() == LoadUnitType.CARTON ? 1 : 0);
			}
		}.run();
	}
}