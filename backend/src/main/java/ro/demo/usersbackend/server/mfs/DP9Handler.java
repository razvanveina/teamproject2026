package ro.demo.usersbackend.server.mfs;

import ro.demo.usersbackend.common.Constants;

public class DP9Handler extends DecisionPointHandler {
	public DP9Handler() {
		super(Constants.DP9);
	}

	// 0 = DP9 -> OUT (C09) ; 1 = DP9 -> EMPTY (C13)
	// la OUT merg doar tote-urile cu TO spre OUT (comenzi complete), restul (goale)
	// se intorc la EMPTY
	@Override
	protected int decide(String loadUnit, String target) {
		return target != null && Constants.OUT_POINTS.contains(target) ? 0 : 1;
	}
}