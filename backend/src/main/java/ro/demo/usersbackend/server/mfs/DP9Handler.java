package ro.demo.usersbackend.server.mfs;

import ro.demo.usersbackend.common.Constants;

public class DP9Handler extends DecisionPointHandler {
	public DP9Handler() {
		super(Constants.DP9);
	}

	// 0 = DP9 -> C09 (spre OUT, iar prin DP16 -> DP15 -> C91 si spre TPT1) ; 1 =
	// DP9 -> EMPTY (C13)
	// la C09 merg tote-urile cu TO spre OUT (comenzi complete) si spre TPT1
	// (consolidari); restul (goale) se intorc la EMPTY
	@Override
	protected int decide(String loadUnit, String target) {
		return target != null && (Constants.OUT_POINTS.contains(target) || Constants.TPT1.equals(target)) ? 0 : 1;
	}
}