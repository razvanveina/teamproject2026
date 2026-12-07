package ro.demo.usersbackend.repository;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.hibernate.Session;

import ro.demo.usersbackend.common.Constants;
import ro.demo.usersbackend.entity.InventoryOrder;
import ro.demo.usersbackend.entity.InventoryOrderStatus;

public class InventoryOrderRepository extends BaseRepository<InventoryOrder, Long> {

	private static final Pattern CODE_PATTERN = Pattern.compile("IO-(\\d{4})");

	public InventoryOrderRepository(Session session) {
		super(session, InventoryOrder.class);
	}

	public String nextCode() {
		int highest = 0;
		for (String code : session.createNamedQuery(InventoryOrder.CODES_LIKE, String.class)
				.setParameter("pattern", "IO-____").getResultList()) {
			Matcher matcher = CODE_PATTERN.matcher(code);
			if (matcher.matches()) {
				highest = Math.max(highest, Integer.parseInt(matcher.group(1)));
			}
		}
		return String.format(Constants.INVENTORY_ORDER_CODE, highest + 1);
	}

	public Optional<InventoryOrder> findByCodeAndStatus(String code, InventoryOrderStatus status) {
		return session.createNamedQuery(InventoryOrder.BY_CODE_AND_STATUS, InventoryOrder.class)
				.setParameter("code", code).setParameter("status", status).uniqueResultOptional();
	}

	public boolean existsByCode(String code) {
		return session.createNamedQuery(InventoryOrder.COUNT_BY_CODE, Long.class).setParameter("code", code)
				.getSingleResult() > 0;
	}
}