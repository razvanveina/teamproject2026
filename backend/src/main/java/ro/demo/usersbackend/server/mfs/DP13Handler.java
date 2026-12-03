package ro.demo.usersbackend.server.mfs;

import ro.demo.usersbackend.common.Constants;

public class DP13Handler extends DecisionPointHandler {
	public DP13Handler() {
		super(Constants.DP13);
	}

	@Override
	protected int decide(String loadUnit, String target) {
		return decideForZone(loadUnit, target, Constants.PTTT5);
	}
}
