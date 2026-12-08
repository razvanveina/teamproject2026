package ro.demo.usersbackend.server.reservation;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.hibernate.Session;

import ro.demo.usersbackend.common.Constants;
import ro.demo.usersbackend.common.Queries;
import ro.demo.usersbackend.core.persistence.WithSessionAndTransaction;
import ro.demo.usersbackend.entity.Area;
import ro.demo.usersbackend.entity.Article;
import ro.demo.usersbackend.entity.ArticlePackagingUnitType;
import ro.demo.usersbackend.entity.ConsolidationStatus;
import ro.demo.usersbackend.entity.Reservation;
import ro.demo.usersbackend.entity.RetrievalOrder;
import ro.demo.usersbackend.entity.RetrievalOrderLine;
import ro.demo.usersbackend.entity.RetrievalOrderLineStatus;
import ro.demo.usersbackend.entity.RetrievalOrderStatus;
import ro.demo.usersbackend.entity.StockItem;
import ro.demo.usersbackend.repository.AreaRepository;
import ro.demo.usersbackend.server.process.AbstractProcess;

public class ReservationService extends AbstractProcess {
	private static final Logger log = LogManager.getLogger(ReservationService.class);

	public ReservationService() {
		super("reservationService");
	}

	public static void main(String[] args) {
		new ReservationService().start();
	}

	@Override
	public void doAction() {
		try {
			List<String> orderIds = new WithSessionAndTransaction<List<String>>() {
				@Override
				protected void executeBusinessLogic(Session session) {
					setReturnValue(session.createNamedQuery(RetrievalOrder.ORDER_IDS_BY_STATUS, String.class)
							.setParameter("status", RetrievalOrderStatus.NEW).getResultList());
				}
			}.run();

			for (String orderId : orderIds) {
				process(orderId);
			}
		} catch (Exception e) {
			log.error("cannot scan retrieval orders: {}", e.toString());
		}
	}

	private void process(String orderId) {
		try {
			List<String> items = new ArrayList<>();
			boolean reserved = new WithSessionAndTransaction<Boolean>() {
				@Override
				protected void executeBusinessLogic(Session session) {
					RetrievalOrder order = session.createNamedQuery(RetrievalOrder.BY_ORDER_ID, RetrievalOrder.class)
							.setParameter("id", orderId).getSingleResult();
					setReturnValue(reserve(session, order, items));
				}
			}.run();
			if (reserved) {
				log.info("order {} reserved", orderId);
				items.forEach(item -> log.info(item));
			}
		} catch (Exception e) {
			log.error("order {} not processed {}", orderId, e.toString());
		}
	}

	public boolean reserve(Session session, RetrievalOrder order, List<String> items) {
		for (RetrievalOrderLine line : order.getLines()) {
			int available = findAvailableStock(session, line.getArticle()).stream()
					.mapToInt(StockItem::getTotalQuantity).sum();
			if (available < missingPieces(line)) {
				log.warn("order {} skipped, article {} has {} available, needs {}", order.getOrderId(),
						line.getArticle().getBarcode(), available, missingPieces(line));
				return false;
			}
		}

		for (RetrievalOrderLine line : order.getLines()) {
			if (missingPieces(line) > 0) {
				reserveLine(session, line, items);
			}
		}
		order.setStatus(RetrievalOrderStatus.ACTIVE);
		return true;
	}

	private void reserveLine(Session session, RetrievalOrderLine line, List<String> items) {
		int remaining = missingPieces(line);

		for (StockItem item : findReservableStock(session, line)) {
			if (remaining == 0) {
				break;
			}

			int pieces = wholePackagePieces(item, remaining);
			if (pieces == 0) {
				continue;
			}

			reservePieces(session, item, pieces, line, items);
			remaining -= pieces;
		}

		for (StockItem item : findAvailableStock(session, line.getArticle())) {
			if (remaining == 0) {
				break;
			}

			StockItem opened = openPackage(session, item);
			int pieces = Math.min(opened.getTotalQuantity(), remaining);
			reservePieces(session, opened, pieces, line, items);
			remaining -= pieces;
		}

		if (remaining > 0) {
			throw new IllegalStateException("article " + line.getArticle().getBarcode() + " is short by " + remaining);
		}
		line.setStatus(RetrievalOrderLineStatus.ACTIVE);
	}

	private int missingPieces(RetrievalOrderLine line) {
		int reserved = 0;
		for (Reservation reservation : line.getReservations()) {
			reserved = reserved + reservation.getStockItem().getTotalQuantity();
		}
		return line.getQuantity() - reserved;
	}

	private void reservePieces(Session session, StockItem item, int pieces, RetrievalOrderLine line,
			List<String> items) {
		int packages = pieces / packageSize(item);
		Article article = line.getArticle();
		items.add("reserved " + article.getDescription() + " with id " + article.getBarcode() + " with package type "
				+ item.getArticlePackagingUnitType().getPackagingUnitType().getName() + " and quantity " + pieces);
		if (item.getQuantity() > packages) {
			item.setQuantity(item.getQuantity() - packages);
			StockItem split = new StockItem(item.getArticlePackagingUnitType(), packages, item.getLoadUnit());
			session.persist(split);
			reserveItem(session, split, line);
		} else {
			reserveItem(session, item, line);
		}
	}

	private StockItem openPackage(Session session, StockItem item) {
		ArticlePackagingUnitType piece = findPiecePackaging(session, item.getArticlePackagingUnitType().getArticle());
		int size = packageSize(item);

		if (item.getQuantity() <= 1) {
			item.setArticlePackagingUnitType(piece);
			item.setQuantity(size);
			return item;
		}

		item.setQuantity(item.getQuantity() - 1);
		StockItem opened = new StockItem(piece, size, item.getLoadUnit());
		session.persist(opened);
		return opened;
	}

	private ArticlePackagingUnitType findPiecePackaging(Session session, Article article) {
		return session.createNamedQuery(ArticlePackagingUnitType.SINGLE_UNIT_BY_ARTICLE, ArticlePackagingUnitType.class)
				.setParameter("article", article).setMaxResults(1).uniqueResultOptional().orElseThrow(
						() -> new IllegalStateException("article " + article.getBarcode() + " has no piece packaging"));
	}

	private void reserveItem(Session session, StockItem item, RetrievalOrderLine line) {
		Reservation reservation = new Reservation();
		reservation.setStockItem(item);
		reservation.setRetrievalOrderLine(line);
		session.persist(reservation);
		item.setReservation(reservation);
	}

	private List<StockItem> findReservableStock(Session session, RetrievalOrderLine line) {
		List<StockItem> stock = findAvailableStock(session, line.getArticle());
		if (reservablePieces(stock, missingPieces(line)) == missingPieces(line)) {
			return stock;
		}
		return stock.stream().sorted(Comparator.comparingInt(this::packageSize).reversed()).toList();
	}

	private int reservablePieces(List<StockItem> stock, int quantity) {
		int remaining = quantity;
		for (StockItem item : stock) {
			remaining -= wholePackagePieces(item, remaining);
		}
		return quantity - remaining;
	}

	private int wholePackagePieces(StockItem item, int quantity) {
		int size = packageSize(item);
		return Math.min(item.getTotalQuantity(), quantity) / size * size;
	}

	private int packageSize(StockItem item) {
		return item.getArticlePackagingUnitType().getPackagingUnitType().getQuantity();
	}

	// stocul liber al articolului: din depozit, din locatiile de picking si din tote-urile de pe partea de sus a
	// benzii (punctele din aria de picking); cel din zona de picking primul. Tote-urile dintr-un consolidation
	// order neterminat (sursa sau tinta) nu se iau
	private List<StockItem> findAvailableStock(Session session, Article article) {
		Area pickingArea = new AreaRepository(session).findByName(Constants.PICKING_AREA).orElse(null);
		return session.createNamedQuery(Queries.FIND_FREE_BY_ARTICLE, StockItem.class).setParameter("article", article)
				.setParameter("pick", Constants.PICK_PREFIX + "%").setParameter("pickingArea", pickingArea)
				.setParameter("finished", ConsolidationStatus.FINISHED).getResultList();
	}
}