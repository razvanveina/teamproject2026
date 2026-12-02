package ro.demo.usersbackend.server.mfs;

import ro.demo.usersbackend.common.Constants;

public class DP7Handler extends DecisionPointHandler {

	public DP7Handler() {
		super(Constants.DP7);
	}

	@Override
	protected int decide(String loadUnitBarcode, String target) {
		return decideForPickingStation(loadUnitBarcode, target);
	}
}
