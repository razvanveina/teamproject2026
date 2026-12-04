package ro.demo.usersbackend.server.mfs;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import ro.demo.usersbackend.common.Constants;
import ro.demo.usersbackend.messaging.MfsMessages;
import ro.demo.usersbackend.messaging.MfsMessages.Arrived;

// capatul benzii C87: tote-ul gol iese din simulator si ramane in locatia EMPTY_TOTES
// PointHandler ii pune locatia si inchide TO-ul spre EMPTY_TOTES, apoi il eliberam ca sa dispara din sim
public class EmptyTotesHandler extends PointHandler {
	private static final Logger log = LogManager.getLogger(EmptyTotesHandler.class);

	public EmptyTotesHandler() {
		super(Constants.EMPTY_TOTES);
	}

	@Override
	public void handle(String telegram) throws Exception {
		super.handle(telegram);
		String barcode = MfsMessages.fromJson(telegram, Arrived.class).loadUnit();
		StationControl.getInstance().release(Constants.EMPTY_TOTES);
		log.info("{}: tote {} left the conveyor", Constants.EMPTY_TOTES, barcode);
	}
}
