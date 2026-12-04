package ro.demo.usersbackend.service;

import java.time.Instant;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

import org.springframework.stereotype.Component;

import ro.demo.usersbackend.common.Constants;

@Component
public class PickingLocks {
	private record Holder(String user, Instant lastSeen) {
	}

	// static: aceeasi evidenta pentru ecranul de picking (bean-ul Spring) si pentru AutoOperator (instanta lui),
	// altfel AutoOperator lucreaza si pe zona pe care sta un operator
	private static final Map<Integer, Holder> zones = new HashMap<>();

	public String occupyZone(int zone, String user) {
		synchronized (zones) {
			Instant now = Instant.now();
			Holder holder = zones.get(zone);
			if (holder != null && !holder.user().equals(user)
					&& holder.lastSeen().plus(Constants.SIM_PICKING_LOCK).isAfter(now)) {
				return holder.user();
			}
			// un user sta intr-o singura zona
			Iterator<Map.Entry<Integer, Holder>> entries = zones.entrySet().iterator();
			while (entries.hasNext()) {
				Map.Entry<Integer, Holder> entry = entries.next();
				if (entry.getKey() != zone && entry.getValue().user().equals(user)) {
					entries.remove();
				}
			}
			zones.put(zone, new Holder(user, now));
			return null;
		}
	}

	public void leaveZone(int zone, String user) {
		synchronized (zones) {
			Holder holder = zones.get(zone);
			if (holder != null && holder.user().equals(user)) {
				zones.remove(zone);
			}
		}
	}
}
