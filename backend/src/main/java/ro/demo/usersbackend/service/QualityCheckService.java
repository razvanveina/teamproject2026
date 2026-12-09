package ro.demo.usersbackend.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.hibernate.Session;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import ro.demo.usersbackend.common.Constants;
import ro.demo.usersbackend.controller.DataController;
import ro.demo.usersbackend.core.persistence.WithSessionAndTransaction;
import ro.demo.usersbackend.dto.QualityCheckStockItemResponse;
import ro.demo.usersbackend.dto.QualityCheckToteResponse;
import ro.demo.usersbackend.entity.ArticlePackagingUnitType;
import ro.demo.usersbackend.entity.LoadUnit;
import ro.demo.usersbackend.entity.Location;
import ro.demo.usersbackend.entity.RetrievalOrder;
import ro.demo.usersbackend.entity.RetrievalOrderStatus;
import ro.demo.usersbackend.entity.StockAdjustmentReason;
import ro.demo.usersbackend.entity.StockItem;
import ro.demo.usersbackend.entity.TransportOrder;
import ro.demo.usersbackend.entity.TransportOrderStatus;
import ro.demo.usersbackend.repository.LoadUnitRepository;
import ro.demo.usersbackend.repository.LocationRepository;
import ro.demo.usersbackend.repository.TransportOrderRepository;
import ro.demo.usersbackend.server.mfs.StationControl;
import ro.demo.usersbackend.server.mfs.ToteColors;
import ro.demo.usersbackend.server.reservation.ReservationService;

@Service
public class QualityCheckService {
	private static final Logger log = LoggerFactory.getLogger(DataController.class);

	public QualityCheckService(PickingService pickingService) {
		super();
	}

	public QualityCheckToteResponse getLoadUnit() {
		return new WithSessionAndTransaction<QualityCheckToteResponse>() {

			@Override
			protected void executeBusinessLogic(Session session) {
				LoadUnit loadUnit = getLoadUnit(session);
				setReturnValue(loadUnit == null ? null : toResponse(loadUnit));
			}
		}.run();
	}

	private QualityCheckToteResponse toResponse(LoadUnit loadUnit) {
		List<QualityCheckStockItemResponse> stockItems = new ArrayList<>();
		for (StockItem stockItem : loadUnit.getStockItems()) {
			Long reservationId = null;
			String retrievalOrderId = null;
			if (stockItem.getReservation() != null) {
				reservationId = stockItem.getReservation().getId();
				retrievalOrderId = stockItem.getReservation().getRetrievalOrderLine().getOrder().getOrderId();
			}
			ArticlePackagingUnitType packaging = stockItem.getArticlePackagingUnitType();
			stockItems.add(new QualityCheckStockItemResponse(stockItem.getId(), packaging.getArticle().getDescription(),
					stockItem.getQuantity(), packaging.getPackagingUnitType().getName(), reservationId,
					retrievalOrderId));
		}
		return new QualityCheckToteResponse(loadUnit.getBarcode(), stockItems);
	}

	public void confirm() throws Exception {
		new WithSessionAndTransaction<Void>() {

			@Override
			protected void executeBusinessLogic(Session session) {
				createTransportOrder(session, Constants.QC, Constants.DP14);
			}
		}.run();

		StationControl.getInstance().release(Constants.QC, Constants.QC_PASSED_EXIT);
	}

	public void reportDifferences(Map<Long, Integer> difference) throws Exception {
		ToteLeavingQc toteLeavingQc = new WithSessionAndTransaction<ToteLeavingQc>() {

			@Override
			protected void executeBusinessLogic(Session session) {
				List<String> items = new ArrayList<>();
				LoadUnit loadUnit = getLoadUnit(session);

				RetrievalOrder order = loadUnit.getStockItems().get(0).getReservation().getRetrievalOrderLine()
						.getOrder();

				for (StockItem item : new ArrayList<>(loadUnit.getStockItems())) {
					if (!difference.containsKey(item.getId())) {
						continue;
					}

					if (difference.get(item.getId()) > 0) {
						addSurplus(session, loadUnit, item, difference.get(item.getId()));
						continue;
					}

					int newQuantity = item.getQuantity() + difference.get(item.getId());
					if (newQuantity < 0) {
						throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
								"Stock item " + item.getId() + " has only " + item.getQuantity() + ", cannot declare "
										+ -difference.get(item.getId()) + " missing");
					}
					new StockAdjustmentService().saveForStockItem(session, item, newQuantity,
							StockAdjustmentReason.MISSING.name());
					if (newQuantity > 0) {
						item.setQuantity(newQuantity);
					} else {
						deleteStockItem(session, loadUnit, item);
					}
				}

				boolean hasMissingPieces = difference.values().stream().anyMatch(quantity -> quantity < 0);
				if (hasMissingPieces) {
					ReservationService reservationService = new ReservationService();
					boolean reserved = reservationService.reserve(session, order, items);
					if (reserved) {
						log.info("missing stock for order {} reserved", order.getId());
						items.forEach(item -> log.info(item));
					} else {
						order.setStatus(RetrievalOrderStatus.NEW);
						log.info("no stock yet for the missing items of order {}", order.getOrderId());
					}
				} else {
					order.setStatus(RetrievalOrderStatus.ACTIVE);
				}

				if (loadUnit.getStockItems().isEmpty()) {
					freeEmptyTote(session, loadUnit);
					setReturnValue(new ToteLeavingQc(loadUnit.getBarcode(), Constants.TOTE_EMPTY));
				} else {
					sendToPickingZone(session, loadUnit);
					setReturnValue(new ToteLeavingQc(loadUnit.getBarcode(), Constants.TOTE_SOURCE));
				}
			}
		}.run();

		ToteColors.send(toteLeavingQc.barcode(), toteLeavingQc.toteColor());
		StationControl.getInstance().release(Constants.QC, Constants.QC_MISSING_ITEMS_EXIT);
	}

	private void freeEmptyTote(Session session, LoadUnit tote) {
		finishActiveTransportOrders(session, tote);
		tote.setShippingOrder(null);
		log.info("QC: everything in tote {} is missing, it leaves QC as an empty tote", tote.getBarcode());
	}

	private void sendToPickingZone(Session session, LoadUnit tote) {
		finishActiveTransportOrders(session, tote);
		tote.setShippingOrder(null);
		LocationRepository locationRepository = new LocationRepository(session);
		Location qc = locationRepository.findByName(Constants.QC).orElseThrow();
		Location pickingZoneEntry = locationRepository.findByName(Constants.TPT1).orElseThrow();
		new TransportOrderRepository(session)
				.save(new TransportOrder(qc, pickingZoneEntry, TransportOrderStatus.ACTIVE, tote));
		log.info("QC: tote {} leaves QC to the picking zone through {}", tote.getBarcode(), Constants.TPT1);
	}

	private void finishActiveTransportOrders(Session session, LoadUnit tote) {
		for (TransportOrder activeOrder : session
				.createNamedQuery(TransportOrder.FIND_ACTIVE_BY_LOAD_UNIT, TransportOrder.class)
				.setParameter("loadUnit", tote).setParameter("status", TransportOrderStatus.ACTIVE).getResultList()) {
			activeOrder.setStatus(TransportOrderStatus.FINISHED);
			log.info("QC: old transport order {} of tote {} to {} finished", activeOrder.getId(), tote.getBarcode(),
					activeOrder.getTarget().getName());
		}
	}

	private void deleteStockItem(Session session, LoadUnit loadUnit, StockItem item) {
		new StockAdjustmentService().deleteWithReservation(session, item);
		log.info("QC: stock item {} deleted from tote {}, all of it is missing", item.getId(), loadUnit.getBarcode());
	}

	private void addSurplus(Session session, LoadUnit loadUnit, StockItem item, int surplus) {
		new StockAdjustmentService().saveForStockItem(session, item, item.getQuantity() + surplus,
				StockAdjustmentReason.SURPLUS.name());
		StockItem freeItem = new StockItem(item.getArticlePackagingUnitType(), surplus, loadUnit);
		session.persist(freeItem);
		loadUnit.getStockItems().add(freeItem);
		log.info("QC: {} surplus next to stock item {} in tote {}, added as free stock item {}", surplus, item.getId(),
				loadUnit.getBarcode(), freeItem.getId());
	}

	private LoadUnit getLoadUnit(Session session) {
		List<LoadUnit> loadUnits = new LoadUnitRepository(session).findByLocationName(Constants.QC);

		if (loadUnits.size() == 0) {
			return null;
		} else {
			return loadUnits.get(0);
		}
	}

	private void createTransportOrder(Session session, String from, String to) {
		LoadUnit loadUnit = getLoadUnit(session);

		LocationRepository locationRepository = new LocationRepository(session);

		Optional<Location> fromLocation = locationRepository.findByName(from);
		Optional<Location> toLocation = locationRepository.findByName(to);

		if (fromLocation.isEmpty()) {
			log.error("Location " + from + " not found.");
			throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Location " + from + " not found.");
		}

		if (toLocation.isEmpty()) {
			log.error("Location " + Constants.DP15 + " not found.");
			throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Location " + to + " not found.");
		}

		TransportOrder order = new TransportOrder(fromLocation.get(), toLocation.get(), TransportOrderStatus.ACTIVE,
				loadUnit);
		log.info("Created new transport order for load unit {} from {} to {}", loadUnit.getBarcode(), fromLocation,
				toLocation);
		new TransportOrderRepository(session).save(order);
	}

	private record ToteLeavingQc(String barcode, String toteColor) {
	}
}
