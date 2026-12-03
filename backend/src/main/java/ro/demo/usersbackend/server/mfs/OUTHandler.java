package ro.demo.usersbackend.server.mfs;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.hibernate.Session;

import ro.demo.usersbackend.core.persistence.WithSessionAndTransaction;
import ro.demo.usersbackend.entity.StockItem;
import ro.demo.usersbackend.messaging.MfsMessages;
import ro.demo.usersbackend.messaging.MfsMessages.Arrived;

public class OUTHandler extends PointHandler {
	private static final Logger log = LogManager.getLogger(OUTHandler.class);

	private final String out;

	// un handler pentru fiecare OUT (OUT1, OUT2)
	public OUTHandler(String out) {
		super(out);
		this.out = out;
	}

	@Override
	public void handle(String telegram) throws Exception {
		super.handle(telegram);

		String barcode = MfsMessages.fromJson(telegram, Arrived.class).loadUnit();
		long reserved = new WithSessionAndTransaction<Long>() {
			@Override
			protected void executeBusinessLogic(Session session) {
				setReturnValue(session.createNamedQuery(StockItem.COUNT_RESERVED_BY_LOAD_UNIT_BARCODE, Long.class)
						.setParameter("barcode", barcode).getSingleResult());
			}
		}.run();

		if (reserved == 0) {
			log.warn("{}: tote {} has nothing to ship, released", out, barcode);
			StationControl.getInstance().release(out);
		} else {
			log.info("{}: tote {} waits for shipping", out, barcode);
		}
	}
}