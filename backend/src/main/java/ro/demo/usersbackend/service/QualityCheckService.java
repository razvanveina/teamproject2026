package ro.demo.usersbackend.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.hibernate.Session;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import ro.demo.usersbackend.common.Constants;
import ro.demo.usersbackend.core.persistence.WithSessionAndTransaction;
import ro.demo.usersbackend.dto.QualityCheckStockItemResponse;
import ro.demo.usersbackend.dto.QualityCheckToteResponse;
import ro.demo.usersbackend.entity.ArticlePackagingUnitType;
import ro.demo.usersbackend.entity.LoadUnit;
import ro.demo.usersbackend.entity.Location;
import ro.demo.usersbackend.entity.Reservation;
import ro.demo.usersbackend.entity.RetrievalOrder;
import ro.demo.usersbackend.entity.StockItem;
import ro.demo.usersbackend.entity.TransportOrder;
import ro.demo.usersbackend.entity.TransportOrderStatus;
import ro.demo.usersbackend.repository.LoadUnitRepository;
import ro.demo.usersbackend.repository.LocationRepository;
import ro.demo.usersbackend.repository.TransportOrderRepository;

@Service
public class QualityCheckService {
	public QualityCheckToteResponse getLoadUnit() {
		return new WithSessionAndTransaction<QualityCheckToteResponse>() {

			@Override
			protected void executeBusinessLogic(Session session) {
				List<LoadUnit> loadUnits = new LoadUnitRepository(session).findByLocationName(Constants.QC);

				if (loadUnits.size() == 0) {
					setReturnValue(null);
				} else {
					setReturnValue(toResponse(loadUnits.get(0)));
				}
			}
		}.run();
	}

	private QualityCheckToteResponse toResponse(LoadUnit loadUnit) {
		List<QualityCheckStockItemResponse> stockItems = new ArrayList<>();
		for (StockItem stockItem : loadUnit.getStockItems()) {
			String retrievalOrderId = null;
			if (stockItem.getReservation() != null) {
				retrievalOrderId = stockItem.getReservation().getRetrievalOrderLine().getOrder().getOrderId();
			}
			ArticlePackagingUnitType packaging = stockItem.getArticlePackagingUnitType();
			stockItems.add(new QualityCheckStockItemResponse(stockItem.getId(),
					packaging.getArticle().getDescription(), stockItem.getQuantity(),
					packaging.getPackagingUnitType().getName(), retrievalOrderId));
		}
		return new QualityCheckToteResponse(loadUnit.getBarcode(), stockItems);
	}

	public void confirm() {
		new WithSessionAndTransaction<Void>() {

			@Override
			protected void executeBusinessLogic(Session session) {
				LoadUnit loadUnit = new LoadUnitRepository(session).findByLocationName(Constants.QC).get(0);

				LocationRepository locationRepository = new LocationRepository(session);

				Optional<Location> qc = locationRepository.findByName(Constants.QC);
				Optional<Location> dp15 = locationRepository.findByName(Constants.DP15);

				if (qc.isEmpty()) {
					throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Location " + Constants.QC + " not found.");
				}

				if (dp15.isEmpty()) {
					throw new ResponseStatusException(HttpStatus.NOT_FOUND,
							"Location " + Constants.DP15 + " not found.");
				}

				TransportOrder order = new TransportOrder(qc.get(), dp15.get(), TransportOrderStatus.ACTIVE, loadUnit);

				new TransportOrderRepository(session).save(order);
			}
		}.run();
	}

	public void missing(Map<Long, Integer> difference) {
		new WithSessionAndTransaction<Void>() {

			@Override
			protected void executeBusinessLogic(Session session) {
				LoadUnit loadUnit = new LoadUnitRepository(session).findByLocationName(Constants.QC).get(0);
				RetrievalOrder order = loadUnit.getStockItems().get(0).getReservation().getRetrievalOrderLine()
						.getOrder();

				for (StockItem item : loadUnit.getStockItems()) {
					if (!difference.containsKey(item.getId())) {
						continue;
					}

					item.setQuantity(item.getQuantity() + difference.get(item.getId()));

					Reservation reservation = new Reservation();
				}
			}
		};

	}
}
