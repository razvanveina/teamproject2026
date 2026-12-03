package ro.demo.usersbackend.server.mfs;

import ro.demo.usersbackend.common.Constants;

public class DP12Handler extends DecisionPointHandler {

	public DP12Handler() {
		super(Constants.DP12);
	}

	@Override
	protected int decide(String loadUnitBarcode, String target) {
		return decideForPickingStation(loadUnitBarcode, target);
	}
}
