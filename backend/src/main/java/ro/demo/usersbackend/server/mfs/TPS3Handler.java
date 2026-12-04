package ro.demo.usersbackend.server.mfs;

import ro.demo.usersbackend.common.Constants;

// intrarea pe banda din Empty Totes Zone: tote-ul gol scos din EMPTY_TOTES primeste locatia TPS3
public class TPS3Handler extends PointHandler {
	public TPS3Handler() {
		super(Constants.TPS3);
	}
}
