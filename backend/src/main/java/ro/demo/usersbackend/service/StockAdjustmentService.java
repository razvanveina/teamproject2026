package ro.demo.usersbackend.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.hibernate.Session;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import ro.demo.usersbackend.dto.ScannedInventoryItemRequest;
import ro.demo.usersbackend.entity.Article;
import ro.demo.usersbackend.entity.ArticlePackagingUnitType;
import ro.demo.usersbackend.entity.InventoryOrder;
import ro.demo.usersbackend.entity.InventoryOrderLine;
import ro.demo.usersbackend.entity.InventoryOrderLineStatus;
import ro.demo.usersbackend.entity.InventoryOrderStatus;
import ro.demo.usersbackend.entity.LoadUnit;
import ro.demo.usersbackend.entity.PackagingUnitType;
import ro.demo.usersbackend.entity.Reservation;
import ro.demo.usersbackend.entity.RetrievalOrder;
import ro.demo.usersbackend.entity.RetrievalOrderLine;
import ro.demo.usersbackend.entity.RetrievalOrderLineStatus;
import ro.demo.usersbackend.entity.RetrievalOrderStatus;
import ro.demo.usersbackend.entity.StockAdjustment;
import ro.demo.usersbackend.entity.StockAdjustmentReason;
import ro.demo.usersbackend.entity.StockItem;
import ro.demo.usersbackend.repository.ArticlePackagingUnitTypeRepository;
import ro.demo.usersbackend.repository.ArticleRepository;
import ro.demo.usersbackend.repository.InventoryOrderLineRepository;
import ro.demo.usersbackend.repository.InventoryOrderRepository;
import ro.demo.usersbackend.repository.PackagingUnitTypeRepository;
import ro.demo.usersbackend.repository.ReservationRepository;
import ro.demo.usersbackend.repository.StockAdjustmentRepository;
import ro.demo.usersbackend.repository.StockItemRepository;

// dupa inventar: compara ce s-a numarat cu ce e in DB, salveaza diferentele (StockAdjustment)
// si corecteaza stocul; daca lipseste marfa rezervata, orderele active se rezerva din nou
public class StockAdjustmentService {
	private static final Logger log = LoggerFactory.getLogger(StockAdjustmentService.class);

	// diferentele dintre stocul locatiei liniei si ce s-a scanat
	public void createAdjustments(Session session, InventoryOrderLine line, List<ScannedInventoryItemRequest> scanned) {
		Map<ItemKey, ScannedInventoryItemRequest> scannedItems = getScannedItems(scanned);
		Map<ItemKey, Integer> expectedQuantities = getExpectedQuantities(
				new StockItemRepository(session).findByLocation(line.getLocation()));
		Set<ItemKey> allItems = new LinkedHashSet<>(expectedQuantities.keySet());
		allItems.addAll(scannedItems.keySet());

		StockAdjustmentRepository adjustmentRepository = new StockAdjustmentRepository(session);
		for (ItemKey key : allItems) {
			int expected = expectedQuantities.getOrDefault(key, 0);
			ScannedInventoryItemRequest scannedItem = scannedItems.get(key);
			int counted = scannedItem == null ? 0 : scannedItem.quantity();
			int difference = counted - expected;
			if (difference != 0) {
				adjustmentRepository
						.insert(createDifference(session, line, key, scannedItem, expected, counted, difference));
			}
		}
	}

	// locatie gasita goala: tot stocul asteptat devine diferenta (numarat 0)
	public void createMissingAdjustments(Session session, InventoryOrderLine line) {
		StockAdjustmentRepository adjustmentRepository = new StockAdjustmentRepository(session);
		Map<ItemKey, Integer> expectedQuantities = getExpectedQuantities(
				new StockItemRepository(session).findByLocation(line.getLocation()));
		for (Map.Entry<ItemKey, Integer> expected : expectedQuantities.entrySet()) {
			adjustmentRepository.insert(createDifference(session, line, expected.getKey(), null, expected.getValue(), 0,
					-expected.getValue()));
		}
	}

	// stocul load unit-ului devine cel numarat
	public void updateStock(Session session, LoadUnit loadUnit, List<ScannedInventoryItemRequest> scanned) {
		List<StockItem> stockItems = new StockItemRepository(session).findByLoadUnitOrderByIdAsc(loadUnit);
		if (!stockItems.isEmpty()) {
			for (Reservation reservation : new ReservationRepository(session).findByStockItemIn(stockItems)) {
				reservation.getStockItem().setReservation(reservation);
			}
		}
		updateExistingStockItems(session, loadUnit, stockItems, getScannedItems(scanned));
	}

	// orderele ACTIVE cu rezervari pe aceste stock item-uri: rezervarile se sterg,
	// orderul redevine NEW
	public void requeueActiveOrders(Session session, List<StockItem> stockItems) {
		Set<RetrievalOrder> ordersToRequeue = new LinkedHashSet<>();
		for (StockItem stockItem : stockItems) {
			Reservation reservation = stockItem.getReservation();
			if (reservation == null) {
				continue;
			}

			RetrievalOrder order = reservation.getRetrievalOrderLine().getOrder();
			if (order.getStatus() == RetrievalOrderStatus.ACTIVE) {
				ordersToRequeue.add(order);
			}
		}

		ReservationRepository reservationRepository = new ReservationRepository(session);
		for (RetrievalOrder order : ordersToRequeue) {
			List<Reservation> reservations = new ArrayList<>();
			for (RetrievalOrderLine line : order.getLines()) {
				for (Reservation reservation : line.getReservations()) {
					reservation.getStockItem().setReservation(null);
					reservations.add(reservation);
				}
				line.getReservations().clear();
				line.setStatus(RetrievalOrderLineStatus.NEW);
			}

			session.flush();
			reservations.forEach(reservationRepository::delete);
			order.setStatus(RetrievalOrderStatus.NEW);
			log.warn("Released reservations for order {} after an inventory shortage; queued it for re-reservation.",
					order.getOrderId());
		}
	}

	private void updateExistingStockItems(Session session, LoadUnit loadUnit, List<StockItem> stockItems,
			Map<ItemKey, ScannedInventoryItemRequest> scannedItems) {
		if (loadUnit == null) {
			if (!scannedItems.isEmpty()) {
				log.warn("Cannot update StockItems because load unit was not found.");
			}
			return;
		}

		StockItemRepository stockItemRepository = new StockItemRepository(session);
		Map<ItemKey, List<StockItem>> itemsByKey = new LinkedHashMap<>();
		for (StockItem stockItem : stockItems) {
			itemsByKey.computeIfAbsent(ItemKey.of(stockItem), key -> new ArrayList<>()).add(stockItem);
		}

		Set<ItemKey> allItems = new LinkedHashSet<>(itemsByKey.keySet());
		allItems.addAll(scannedItems.keySet());

		for (ItemKey key : allItems) {
			List<StockItem> existingItems = itemsByKey.getOrDefault(key, List.of());
			ScannedInventoryItemRequest scanned = scannedItems.get(key);
			int countedQuantity = scanned == null ? 0 : scanned.quantity();

			int reservedQuantity = getReservedQuantity(existingItems);
			if (countedQuantity < reservedQuantity) {
				requeueActiveOrders(session, existingItems);
				reservedQuantity = getReservedQuantity(existingItems);
			}

			if (countedQuantity < reservedQuantity) {
				reconcileShortage(session, existingItems, countedQuantity, key);
				continue;
			}

			existingItems.stream().filter(stockItem -> stockItem.getReservation() == null)
					.forEach(stockItemRepository::delete);

			int unreservedCountedQuantity = countedQuantity - reservedQuantity;
			if (unreservedCountedQuantity <= 0) {
				continue;
			}

			Optional<ArticlePackagingUnitType> articlePackagingUnitType = existingItems.stream()
					.map(StockItem::getArticlePackagingUnitType).findFirst();
			if (articlePackagingUnitType.isEmpty()) {
				articlePackagingUnitType = new ArticlePackagingUnitTypeRepository(session)
						.findByArticleBarcodeAndPackagingName(key.articleBarcode(), key.packagingUnitName());
			}

			if (articlePackagingUnitType.isPresent()) {
				stockItemRepository
						.insert(new StockItem(articlePackagingUnitType.get(), unreservedCountedQuantity, loadUnit));
			} else {
				log.warn("Skipping stock update for unknown article/package: {} / {}", key.articleBarcode(),
						key.packagingUnitName());
			}
		}
	}

	private void reconcileShortage(Session session, List<StockItem> stockItems, int countedQuantity, ItemKey key) {
		StockItemRepository stockItemRepository = new StockItemRepository(session);
		int remaining = countedQuantity;
		for (StockItem stockItem : stockItems) {
			if (stockItem.getReservation() == null) {
				stockItemRepository.delete(stockItem);
				continue;
			}

			int previousQuantity = stockItem.getQuantity();
			int correctedQuantity = Math.min(previousQuantity, remaining);
			stockItem.setQuantity(correctedQuantity);
			remaining -= correctedQuantity;

			RetrievalOrder order = stockItem.getReservation().getRetrievalOrderLine().getOrder();
			log.warn(
					"Inventory shortage for reserved order {} (status {}): article/package {} / {} corrected from {} to {}.",
					order.getOrderId(), order.getStatus(), key.articleBarcode(), key.packagingUnitName(),
					previousQuantity, correctedQuantity);
		}
	}

	private StockAdjustment createDifference(Session session, InventoryOrderLine line, ItemKey key,
			ScannedInventoryItemRequest scanned, int expected, int counted, int difference) {
		Article article = new ArticleRepository(session).findByBarcode(key.articleBarcode()).orElse(null);
		PackagingUnitType packagingUnitType = new PackagingUnitTypeRepository(session)
				.findByName(key.packagingUnitName()).orElse(null);
		ArticlePackagingUnitType articlePackagingUnitType = new ArticlePackagingUnitTypeRepository(session)
				.findByArticleBarcodeAndPackagingName(key.articleBarcode(), key.packagingUnitName()).orElse(null);

		StockAdjustment inventoryDifference = new StockAdjustment();
		inventoryDifference.setInventoryOrderLine(line);
		inventoryDifference.setArticle(article);
		inventoryDifference.setArticleBarcode(key.articleBarcode());
		inventoryDifference.setArticleDescription(
				scanned != null && scanned.articleDescription() != null ? scanned.articleDescription()
						: article != null ? article.getDescription() : null);
		inventoryDifference.setPackagingUnitType(packagingUnitType);
		inventoryDifference.setArticlePackagingUnitType(articlePackagingUnitType);
		inventoryDifference.setExpectedQuantity(expected);
		inventoryDifference.setCountedQuantity(counted);
		inventoryDifference.setDifferenceQuantity(difference);
		inventoryDifference.setReasonMessage(StockAdjustmentReason.INVENTORY);
		return inventoryDifference;
	}

	// acelasi articol+ambalaj scanat de mai multe ori se aduna intr-un singur rand
	private Map<ItemKey, ScannedInventoryItemRequest> getScannedItems(List<ScannedInventoryItemRequest> items) {
		Map<ItemKey, ScannedInventoryItemRequest> scannedItems = new LinkedHashMap<>();
		for (ScannedInventoryItemRequest item : items) {
			ItemKey key = new ItemKey(item.articleBarcode(), item.packagingUnitName());
			ScannedInventoryItemRequest previous = scannedItems.get(key);
			if (previous == null) {
				scannedItems.put(key, item);
			} else {
				String description = previous.articleDescription() != null ? previous.articleDescription()
						: item.articleDescription();
				scannedItems.put(key, new ScannedInventoryItemRequest(item.articleBarcode(), description,
						item.packagingUnitName(), previous.quantity() + item.quantity()));
			}
		}
		return scannedItems;
	}

	private Map<ItemKey, Integer> getExpectedQuantities(List<StockItem> stockItems) {
		Map<ItemKey, Integer> quantities = new LinkedHashMap<>();
		for (StockItem stockItem : stockItems) {
			quantities.merge(ItemKey.of(stockItem), stockItem.getQuantity(), Integer::sum);
		}
		return quantities;
	}

	private int getReservedQuantity(List<StockItem> stockItems) {
		return stockItems.stream().filter(stockItem -> stockItem.getReservation() != null)
				.mapToInt(StockItem::getQuantity).sum();
	}

	// o diferenta gasita la picking sau la QC (DAMAGED / MISSING) pe un singur
	// stock item:
	// se salveaza ca un inventar terminat pe tote-ul lui, ca sa apara la fel ca
	// diferentele de la inventar
	public void saveForStockItem(Session session, StockItem item, int found, String reason) {
		LocalDateTime now = LocalDateTime.now();
		InventoryOrder inventoryOrder = new InventoryOrder();
		inventoryOrder.setCreatedAt(now);
		inventoryOrder.setReasonMessage(reason);
		inventoryOrder.setCode("PICKING-" + item.getId() + "-" + System.currentTimeMillis());
		inventoryOrder.setStatus(InventoryOrderStatus.FINISHED);
		inventoryOrder.setFinishedAt(now);
		inventoryOrder = new InventoryOrderRepository(session).save(inventoryOrder);

		LoadUnit loadUnit = item.getLoadUnit();
		InventoryOrderLine line = new InventoryOrderLine();
		line.setInventoryOrder(inventoryOrder);
		line.setLoadUnit(loadUnit);
		line.setLoadUnitBarcode(loadUnit.getBarcode());
		line.setLoadUnitType(loadUnit.getType().toString());
		line.setLocation(loadUnit.getLocation());
		line.setLocationName(loadUnit.getLocation() == null ? null : loadUnit.getLocation().getName());
		line.setStatus(InventoryOrderLineStatus.FINISHED);
		line.setCompletedAt(now);
		line = new InventoryOrderLineRepository(session).save(line);

		ArticlePackagingUnitType packaging = item.getArticlePackagingUnitType();
		StockAdjustment adjustment = new StockAdjustment();
		adjustment.setInventoryOrderLine(line);
		adjustment.setArticle(packaging.getArticle());
		adjustment.setArticleBarcode(packaging.getArticle().getBarcode());
		adjustment.setArticleDescription(packaging.getArticle().getDescription());
		adjustment.setArticlePackagingUnitType(packaging);
		adjustment.setPackagingUnitType(packaging.getPackagingUnitType());
		adjustment.setExpectedQuantity(item.getQuantity());
		adjustment.setCountedQuantity(found);
		adjustment.setDifferenceQuantity(found - item.getQuantity());
		adjustment.setReasonMessage(StockAdjustmentReason.valueOf(reason));
		new StockAdjustmentRepository(session).save(adjustment);
	}

	// stock item-ul dispare de tot, impreuna cu rezervarea lui (nu s-a gasit nimic
	// din el)
	public void deleteWithReservation(Session session, StockItem item) {
		Reservation reservation = item.getReservation();
		if (reservation != null) {
			reservation.getRetrievalOrderLine().getReservations().remove(reservation);
			item.setReservation(null);
			new ReservationRepository(session).delete(reservation);
		}
		item.getLoadUnit().getStockItems().remove(item);
		new StockItemRepository(session).delete(item);
	}

	// un articol intr-un anumit ambalaj: cheia dupa care comparam numarat vs DB
	private record ItemKey(String articleBarcode, String packagingUnitName) {

		static ItemKey of(StockItem stockItem) {
			ArticlePackagingUnitType packaging = stockItem.getArticlePackagingUnitType();
			return new ItemKey(packaging.getArticle().getBarcode(), packaging.getPackagingUnitType().getName());
		}
	}
}