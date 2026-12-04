package ro.demo.usersbackend.sim;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import jakarta.jms.JMSConsumer;
import jakarta.jms.JMSContext;
import jakarta.jms.JMSException;
import jakarta.jms.Message;
import jakarta.jms.TextMessage;
import ro.demo.usersbackend.common.Constants;
import ro.demo.usersbackend.messaging.MfsMessages;
import ro.demo.usersbackend.messaging.MfsMessages.AckGet;
import ro.demo.usersbackend.messaging.MfsMessages.Get;

public class SourceTransportPoint extends ServerPoint {

	private static final Logger log = LogManager.getLogger(SourceTransportPoint.class);

	private long loadedAt;
	private boolean acknowledged;
	private JMSConsumer consumer;
	private TimeKeeper timeKeeper = TimeKeeper.getInstance();
	// coada din care punctul isi ia GET-urile, fiecare intrare are coada ei
	private final String requestQueue;

	public SourceTransportPoint(String name, String requestQueue, int x, int y) {
		super(name, x, y);
		this.requestQueue = requestQueue;
	}

	public SourceTransportPoint(String name, String requestQueue, int x, int y, boolean labelBelow) {
		super(name, x, y, labelBelow);
		this.requestQueue = requestQueue;
	}

	@Override
	protected void connected(JMSContext context) {
		consumer = context.createConsumer(context.createQueue(requestQueue));
	}

	public synchronized void get(SimLoadUnit requestedLoadUnit) {
		get(requestedLoadUnit, null);
	}

	public synchronized void get(SimLoadUnit requestedLoadUnit, Long transportOrderId) {
		this.loadUnit = requestedLoadUnit;
		this.setTransportOrderId(transportOrderId);
		loadedAt = timeKeeper.currentSimulationTime();
		acknowledged = false;
		log.info(requestedLoadUnit.barcode() + " (" + requestedLoadUnit.type() + ") loaded");
		// tote-ul vine cu marfa (de la decanting la TPS2 sau de pe raft la TPS1):
		// albastru
		setToteState(requestedLoadUnit.barcode(), Constants.TOTE_SOURCE);
	}

	@Override
	protected void step() throws JMSException, InterruptedException {
		if (isEmpty()) {
			SimLoadUnit addedLoadUnit = nextArrivingLoadUnit();
			if (addedLoadUnit != null) {
				get(addedLoadUnit);
			} else {
				Message message = consumer.receive(100);
				if (message instanceof TextMessage text) {
					Get request = MfsMessages.fromJson(text.getText(), Get.class);
					get(new SimLoadUnit(request.loadUnit(), request.loadUnitType()), request.transportOrderId());
				}
			}
		} else {
			Thread.sleep(100);
		}

		synchronized (this) {
			if (loadUnit != null && !acknowledged && timeKeeper.currentSimulationTime() - loadedAt >= 2000) {
				acknowledged = true;
				if (getTransportOrderId() != null) {
					put(MfsMessages.toJson(new AckGet("ACK_GET", getTransportOrderId(), loadUnit.barcode())));
				}
				announceLU(loadUnit);
			}
		}
	}

	private synchronized boolean isEmpty() {
		return loadUnit == null;
	}

	@Override
	public synchronized SimLoadUnit getAvailableLU() {
		if (loadUnit == null || !acknowledged) {
			return null;
		}
		SimLoadUnit leavingLoadUnit = loadUnit;
		loadUnit = null;
		return leavingLoadUnit;
	}

	@Override
	protected boolean isReady() {
		return acknowledged;
	}

	@Override
	public synchronized void restore(EntityState state) {
		super.restore(state);
		loadedAt = timeKeeper.currentSimulationTime();
		acknowledged = state.ready();
	}
}
