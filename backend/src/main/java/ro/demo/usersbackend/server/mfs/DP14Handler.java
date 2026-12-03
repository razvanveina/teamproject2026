package ro.demo.usersbackend.server.mfs;

import ro.demo.usersbackend.common.Constants;

public class DP14Handler extends DecisionPointHandler {
	public DP14Handler() {
		super(Constants.DP14);
	}

	// 0 = OUT1 (sus, default), 1 = OUT2 (jos)
	@Override
	protected int decide(String loadUnit, String target) {
		return Constants.OUT2.equals(target) ? 1 : 0;
	}
}
