package ro.demo.usersbackend.server.mfs;

import org.apache.activemq.ActiveMQConnectionFactory;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import jakarta.jms.JMSContext;
import ro.demo.usersbackend.common.Constants;
import ro.demo.usersbackend.messaging.Broker;

public final class StationControl {
	private static final Logger log = LogManager.getLogger(StationControl.class);

	private static StationControl instance;

	private StationControl() {
	}

	public static StationControl getInstance() {
		if (instance == null) {
			instance = new StationControl();
		}
		return instance;
	}

	// pickingu e gata, eliberam lu din statie (PTTS1 sau PTTT1)
	public void release(String station) throws Exception {
		sendRelease(station, Constants.RELEASE);
	}

	public void release(String station, String exitConveyor) throws Exception {
		sendRelease(station, Constants.RELEASE + Constants.RELEASE_EXIT_SEPARATOR + exitConveyor);
	}

	private void sendRelease(String station, String releaseMessage) throws Exception {
		try (JMSContext context = new ActiveMQConnectionFactory(Broker.URL).createContext()) {
			context.createProducer().send(context.createQueue(station), releaseMessage);
			log.info("SERVER -> SIM [{}] {}", station, releaseMessage);
		}
		log.info("{}: released", station);
	}
}