package ro.demo.usersbackend.server.mfs;

import org.apache.activemq.ActiveMQConnectionFactory;

import jakarta.jms.JMSContext;
import ro.demo.usersbackend.common.Constants;
import ro.demo.usersbackend.entity.LoadUnit;
import ro.demo.usersbackend.entity.LoadUnitType;
import ro.demo.usersbackend.entity.RetrievalOrderStatus;
import ro.demo.usersbackend.messaging.Broker;
import ro.demo.usersbackend.messaging.MfsMessages;

// trimite la sim "toteState <barcode> <stare>" ca sa coloreze tote-ul
public final class ToteColors {

	private ToteColors() {
	}

	public static void send(String barcode, String state) {
		try (JMSContext context = new ActiveMQConnectionFactory(Broker.URL).createContext()) {
			context.createProducer().send(context.createQueue(MfsMessages.FRONTEND_REQUEST_QUEUE),
					Constants.TOTE_STATE + " " + barcode + " " + state);
		}
	}

	// starea din DB: gol -> gri, cu marfa pentru un order -> galben/verde, altfel
	// albastru
	public static void send(LoadUnit loadUnit) {
		if (loadUnit.getType() == LoadUnitType.CARTON) {
			return;
		}
		String state;
		if (loadUnit.getStockItems().isEmpty()) {
			state = Constants.TOTE_EMPTY;
		} else if (loadUnit.getShippingOrder() != null) {
			state = loadUnit.getShippingOrder().getStatus() == RetrievalOrderStatus.PICKED ? Constants.TOTE_READY
					: Constants.TOTE_PARTIAL;
		} else {
			state = Constants.TOTE_SOURCE;
		}
		send(loadUnit.getBarcode(), state);
	}
}