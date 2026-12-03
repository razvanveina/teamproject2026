package ro.demo.usersbackend.server.mfs;

import ro.demo.usersbackend.common.Constants;

public class DP14Handler extends DecisionPointHandler {
	public DP14Handler() {
		super(Constants.DP14);
	}

	// 0 = OUT2 (mijloc, default), 1 = OUT1 (sus), 2 = OUT3 (jos)
	@Override
	protected int decide(String loadUnit, String target) {
		if (Constants.OUT1.equals(target)) {
			return 1;
		}
		if (Constants.OUT3.equals(target)) {
			return 2;
		}
		return 0;
	}
}