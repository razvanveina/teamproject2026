package ro.demo.usersbackend.server.mfs;

import ro.demo.usersbackend.common.Constants;

public class DP15Handler extends DecisionPointHandler {
	public DP15Handler() {
		super(Constants.DP15);
	}

	// DP15 la mijloc, dupa QC: aduna tote-urile de la QC (C73) si de pe banda de jos (C75)
	// si le trimite pe singura iesire, C82 spre DP14 (zona de shipping)
	@Override
	protected int decide(String loadUnit, String target) {
		return 0;
	}
}
