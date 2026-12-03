package ro.demo.usersbackend.server.mfs;

import ro.demo.usersbackend.common.Constants;

public class DP10Handler extends DecisionPointHandler {

	public DP10Handler() {
		super(Constants.DP10);
	}

	@Override
	protected int decide(String loadUnitBarcode, String target) {
		return decideForPickingStation(loadUnitBarcode, target);
	}
}
