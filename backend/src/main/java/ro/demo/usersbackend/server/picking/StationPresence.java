package ro.demo.usersbackend.server.picking;

import ro.demo.usersbackend.common.Constants;
import ro.demo.usersbackend.service.PickingLocks;

// tote-urile vin doar la statiile unde sta cineva: un om in ecranul de picking
// sau autoOperator (auto1, auto2, ... pe statiile din AUTO_OPERATOR_STATIONS)
public class StationPresence {
	private final PickingLocks locks = new PickingLocks();

	// station: 1..5
	public boolean isStaffed(int station) {
		return locks.isOccupied(station);
	}

	// dupa numele punctului (PTTSx sau PTTTx)
	public boolean isStaffed(String point) {
		int index = Constants.PTTS_POINTS.indexOf(point);
		if (index < 0) {
			index = Constants.PTTT_POINTS.indexOf(point);
		}
		return index >= 0 && isStaffed(index + 1);
	}
}