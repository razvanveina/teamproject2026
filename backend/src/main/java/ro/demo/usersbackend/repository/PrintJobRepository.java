package ro.demo.usersbackend.repository;

import java.util.Optional;

import org.hibernate.Session;

import ro.demo.usersbackend.entity.PrintJob;

public class PrintJobRepository extends BaseRepository<PrintJob, Long> {

	public PrintJobRepository(Session session) {
		super(session, PrintJob.class);
	}

	public Optional<PrintJob> findLatestByOrderId(String orderId) {
		return session.createNamedQuery(PrintJob.FIND_LATEST_BY_ORDER_ID, PrintJob.class)
				.setParameter("orderId", orderId).setMaxResults(1).uniqueResultOptional();
	}

	// un order poate avea mai multe cutii, fiecare cu eticheta ei
	public Optional<PrintJob> findLatestByCarton(String carton) {
		return session.createNamedQuery(PrintJob.FIND_LATEST_BY_CARTON, PrintJob.class)
				.setParameter("carton", carton).setMaxResults(1).uniqueResultOptional();
	}
}
