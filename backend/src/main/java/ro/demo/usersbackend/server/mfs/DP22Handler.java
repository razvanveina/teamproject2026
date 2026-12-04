package ro.demo.usersbackend.server.mfs;

import ro.demo.usersbackend.common.Constants;

// DP22 pe C03: 0 = C90 in sus spre IP3, 1 = C89 spre TPT2 in Decanting Zone
// deocamdata doar desenat: trimite mereu in sus; logica pentru tote-urile goale spre decanting vine mai tarziu
public class DP22Handler extends DecisionPointHandler {
	public DP22Handler() {
		super(Constants.DP22);
	}

	// nu tine pe loc tote-urile fara TO, ca pana acum C03 (le trimite in sus)
	@Override
	protected boolean holdsTotesWithoutOrder() {
		return false;
	}

	@Override
	protected int decide(String loadUnit, String target) {
		return 0;
	}
}
