package ro.demo.usersbackend.server.mfs;

import ro.demo.usersbackend.common.Constants;

public class DP11Handler extends DecisionPointHandler {
	public DP11Handler() {
		super(Constants.DP11);
	}

	@Override
	protected int decide(String loadUnit, String target) {
		return decideForZone(loadUnit, target, Constants.PTTT1);
	}
}
