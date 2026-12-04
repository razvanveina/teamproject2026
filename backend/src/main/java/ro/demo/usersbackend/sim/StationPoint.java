package ro.demo.usersbackend.sim;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import jakarta.jms.JMSConsumer;
import jakarta.jms.JMSContext;
import jakarta.jms.JMSException;
import jakarta.jms.Message;
import ro.demo.usersbackend.common.Constants;

public class StationPoint extends ServerPoint {

	private static final Logger log = LogManager.getLogger(StationPoint.class);

	private boolean released;
	private String releasedExitName;
	private JMSConsumer consumer;

	public StationPoint(String name, int x, int y) {
		super(name, x, y);
	}

	public StationPoint(String name, int x, int y, boolean labelBelow) {
		super(name, x, y, labelBelow);
	}

	@Override
	protected void connected(JMSContext context) {
		consumer = context.createConsumer(context.createQueue(name));
	}

	@Override
	protected void step() throws JMSException {
		Message message = consumer.receive(100);

		synchronized (this) {
			if (loadUnit == null) {
				pull();
				return;
			}
			if (message != null && !released) {
				released = true;
				releasedExitName = findExitName(message);
				log.info(name + ": " + loadUnit.barcode() + " released"
						+ (releasedExitName == null ? "" : " to " + releasedExitName));
			}
		}
	}

	private String findExitName(Message message) throws JMSException {
		String releaseMessage = message.getBody(String.class);
		String exitPrefix = Constants.RELEASE + Constants.RELEASE_EXIT_SEPARATOR;
		if (releaseMessage == null || !releaseMessage.startsWith(exitPrefix)) {
			return null;
		}
		return releaseMessage.substring(exitPrefix.length());
	}

	private void pull() {
		SimLoadUnit arrivingLoadUnit = nextArrivingLoadUnit();
		if (arrivingLoadUnit == null) {
			return;
		}
		loadUnit = arrivingLoadUnit;
		released = false;
		releasedExitName = null;
		log.info(arrivingLoadUnit.barcode() + " arrived at " + name);
		announceLU(arrivingLoadUnit);
	}

	@Override
	public synchronized SimLoadUnit getAvailableLU(Entity asking) {
		if (releasedExitName != null && !releasedExitName.equals(asking.getName())) {
			return null;
		}
		return getAvailableLU();
	}

	@Override
	public synchronized SimLoadUnit getAvailableLU() {
		if (loadUnit == null || !released) {
			return null;
		}
		SimLoadUnit leavingLoadUnit = loadUnit;
		loadUnit = null;
		released = false;
		releasedExitName = null;
		return leavingLoadUnit;
	}

	@Override
	protected boolean isReady() {
		return released;
	}

	@Override
	public synchronized void restore(EntityState state) {
		super.restore(state);
		released = state.ready();
	}
}
