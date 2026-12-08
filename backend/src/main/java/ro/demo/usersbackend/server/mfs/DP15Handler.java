package ro.demo.usersbackend.server.mfs;

import ro.demo.usersbackend.common.Constants;

// DP15: 0 = C82 spre DP14 / shipping, 1 = C91 sus pe C85
// tote-urile spre un OUT merg la shipping; restul urca pe C91
public class DP15Handler extends DecisionPointHandler {

	public DP15Handler() {
		super(Constants.DP15);
	}

	// un tote ramas gol in QC nu mai are TO, nu-l tinem pe loc
	@Override
	protected boolean holdsTotesWithoutOrder() {
		return false;
	}

	@Override
	protected int decide(String loadUnitBarcode, String target) {
		return target != null && Constants.OUT_POINTS.contains(target) ? 0 : 1;
	}
}
