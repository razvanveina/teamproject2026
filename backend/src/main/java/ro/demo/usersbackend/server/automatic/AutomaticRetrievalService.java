package ro.demo.usersbackend.server.automatic;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.apache.activemq.ActiveMQConnectionFactory;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.hibernate.Session;

import com.fasterxml.jackson.databind.JsonNode;

import jakarta.jms.JMSConsumer;
import jakarta.jms.JMSContext;
import jakarta.jms.JMSException;
import jakarta.jms.Message;
import jakarta.jms.TextMessage;
import ro.demo.usersbackend.common.Constants;
import ro.demo.usersbackend.common.Queries;
import ro.demo.usersbackend.core.persistence.WithSessionAndTransaction;
import ro.demo.usersbackend.entity.Area;
import ro.demo.usersbackend.entity.LoadUnit;
import ro.demo.usersbackend.entity.LoadUnitType;
import ro.demo.usersbackend.entity.Location;
import ro.demo.usersbackend.entity.Reservation;
import ro.demo.usersbackend.entity.RetrievalOrder;
import ro.demo.usersbackend.entity.RetrievalOrderLine;
import ro.demo.usersbackend.entity.RetrievalOrderStatus;
import ro.demo.usersbackend.entity.StorageLocation;
import ro.demo.usersbackend.entity.TransportOrder;
import ro.demo.usersbackend.entity.TransportOrderStatus;
import ro.demo.usersbackend.messaging.Broker;
import ro.demo.usersbackend.messaging.MfsMessages;
import ro.demo.usersbackend.messaging.MfsMessages.AckGet;
import ro.demo.usersbackend.messaging.MfsMessages.Get;
import ro.demo.usersbackend.repository.AreaRepository;
import ro.demo.usersbackend.repository.TransportOrderRepository;
import ro.demo.usersbackend.server.mfs.LUCHandler;
import ro.demo.usersbackend.server.mfs.TelegramHandling;
import ro.demo.usersbackend.server.process.AbstractProcess;
import ro.demo.usersbackend.service.EmptyTotesStore;

public class AutomaticRetrievalService extends AbstractProcess {
	private static final Logger log = LogManager.getLogger(AutomaticRetrievalService.class);

	// conexiunea la broker si consumerul de raspunsuri traiesc cat procesul, nu le
	// refacem la fiecare tura
	private final JMSContext context;
	private final JMSConsumer replies;
	private final LUCHandler lucHandler = new LUCHandler();

	public AutomaticRetrievalService() {
		super("automaticRetrievalService");
		context = new ActiveMQConnectionFactory(Broker.URL).createContext();
		replies = context.createConsumer(context.createQueue(MfsMessages.RESPONSE_QUEUE));
	}

	@Override
	protected void doAction() {
		try {
			createTransportOrders();
			refillEmptyTotes();
			sendRequests();
			receiveReplies();
		} catch (Exception e) {
			log.error("Automatic retrieval: {}", e.toString());
		}
	}

	// prea putine tote-uri goale pe banda: TO-uri NEW din EMPTY_TOTES spre EMPTY,
	// trimise apoi de sendRequests
	private void refillEmptyTotes() {
		new WithSessionAndTransaction<Void>() {
			@Override
			protected void executeBusinessLogic(Session session) {
				EmptyTotesStore.sendToConveyor(session);
			}
		}.run();
	}

	// ACK_GET confirma ca TPS1 a luat tote-ul, restul telegramelor (ARRIVED) merg
	// la handlerul punctului
	// citim mesajele cel mult REPLIES_TIME_LIMIT pe tura: cand multe tote-uri merg
	// pe banda mesajele
	// vin continuu, iar fara limita bucla nu se mai termina si nu se mai trimit
	// tote-uri noi pe banda
	private void receiveReplies() throws JMSException {
		long until = System.currentTimeMillis() + Constants.REPLIES_TIME_LIMIT;
		Message message;
		while (System.currentTimeMillis() < until && (message = replies.receive(Constants.ACK_GET_WAIT)) != null) {
			try {
				String text = ((TextMessage) message).getText();
				log.info("SIM -> SERVER [{}] {}", MfsMessages.RESPONSE_QUEUE, text);
				JsonNode node = MfsMessages.fromJson(text, JsonNode.class);
				if ("ACK_GET".equals(node.path("type").asText())) {
					AckGet ack = MfsMessages.fromJson(text, AckGet.class);
					new WithSessionAndTransaction<>() {
						@Override
						protected void executeBusinessLogic(Session session) {
							confirmGet(session, ack);
						}
					}.run();
				} else if (Constants.CREATED.equals(node.path("type").asText())) {
					lucHandler.handle(text);
				} else if (Constants.DECIDE.equals(node.path("type").asText())) {
					// DP-ul trimite si ARRIVED; decizia se ia acolo, DECIDE nu mai are nimic de
					// facut
					continue;
				} else {
					TelegramHandling.getInstance().route(node.path("point").asText(), text);
				}
			} catch (Exception e) {
				log.error("Automatic retrieval: reply not processed", e);
			}
		}
	}

	// tote-ul e pe banda; TO-ul ramane ACTIVE pana ajunge la DP1 (il inchide
	// PointHandler)
	private void confirmGet(Session session, AckGet ack) {
		TransportOrder order = session.find(TransportOrder.class, ack.transportOrderId());
		if (order == null || order.getStatus() != TransportOrderStatus.ACTIVE) {
			log.warn("Automatic retrieval: ACK_GET for order {} ignored", ack.transportOrderId());
			return;
		}
		log.info("Automatic retrieval: ACK_GET, load unit {} is on the conveyor, going to {}",
				order.getLoadUnit().getBarcode(), order.getTarget().getName());
	}

	// to-urile NEW spre DP10, EMPTY, PTTS (in functie de caz): in tranzactie le
	// trecem pe ACTIVE si pregatim
	// GET-ul,
	// dupa commit trimitem GET-ul (in afara tranzactiei)
	private void sendRequests() {
		List<Long> orderIds = new WithSessionAndTransaction<List<Long>>() {
			@Override
			protected void executeBusinessLogic(Session session) {
				setReturnValue(session.createNamedQuery(TransportOrder.FIND_IDS_TO_SEND_TO_CONVEYOR, Long.class)
						.setParameter("status", TransportOrderStatus.NEW)
						.setParameterList("stations", conveyorTargets()).setParameter("decanting", Constants.DECANTING)
						.setParameter("tote", LoadUnitType.TOTE).getResultList());
			}
		}.run();
		log.info("Automatic retrieval: {} orders to send {}", orderIds.size(), orderIds);

		for (

		Long orderId : orderIds) {
			try {
				Get message = new WithSessionAndTransaction<Get>() {
					@Override
					protected void executeBusinessLogic(Session session) {
						TransportOrder order = session.find(TransportOrder.class, orderId);
						order.setStatus(TransportOrderStatus.ACTIVE);
						setReturnValue(new Get("GET", orderId, order.getLoadUnit().getBarcode(),
								order.getLoadUnit().getType().toString(), order.getSource().getName()));
					}
				}.run();

				// de la decanting tote-ul intra pe banda prin TPS2, din EMPTY_TOTES prin TPS3,
				// restul prin TPS1
				String queueName = MfsMessages.REQUEST_QUEUE;
				if (Constants.DECANTING.equals(message.location())) {
					queueName = MfsMessages.DECANTING_REQUEST_QUEUE;
				} else if (Constants.EMPTY_TOTES.equals(message.location())) {
					queueName = MfsMessages.EMPTY_TOTES_REQUEST_QUEUE;
				}
				context.createProducer().send(context.createQueue(queueName), MfsMessages.toJson(message));
				log.info("SERVER -> SIM [{}] {}", queueName, MfsMessages.toJson(message));
				log.info("Automatic retrieval: sent {}", MfsMessages.toJson(message));
			} catch (RuntimeException e) {
				log.error("Automatic retrieval: order {} not sent {}", orderId, e.toString());
			}
		}
	}

	// retrieval (DP10), toteuri goale (EMPTY), consolidare (PTTS)
	private List<String> conveyorTargets() {
		List<String> targets = new ArrayList<>(Constants.PTTS_POINTS);
		targets.add(Constants.DP10);
		targets.add(Constants.EMPTY);
		return targets;
	}

	// totes din PICKING cu stoc rezervat pentru ro automat, fara to deschis
	private void createTransportOrders() {
		new WithSessionAndTransaction<List<RetrievalOrder>>() {
			@Override
			protected void executeBusinessLogic(Session session) {
				Optional<Area> pickingArea = new AreaRepository(session).findByName(Constants.PICKING_AREA);

				if (pickingArea.isEmpty()) {
					log.error("Could not find " + Constants.PICKING_AREA);
					return;
				}

				List<RetrievalOrder> orders = session
						.createNamedQuery(Queries.RETRIEVAL_ORDER_FIND_AUTOMATIC_BY_STATUS_AND_AREA,
								RetrievalOrder.class)
						.setParameterList("statuses",
								List.of(RetrievalOrderStatus.ACTIVE, RetrievalOrderStatus.STARTED))
						.setParameter("area", pickingArea.get())
						.setParameterList("open", Constants.OPEN_TRANSPORT_STATUSES).getResultList();

				for (RetrievalOrder order : orders) {
					if (hasStockComingFromStorage(session, order, pickingArea.get())) {
						log.debug("Automatic retrieval: order {} waits, part of its stock is still coming from storage",
								order.getOrderId());
						continue;
					}
					for (RetrievalOrderLine line : order.getLines()) {
						for (Reservation reservation : line.getReservations()) {
							try {
								LoadUnit loadUnit = reservation.getStockItem().getLoadUnit();
								Location location = loadUnit.getLocation();
								boolean isOnPickingShelf = location.getArea() == pickingArea.get()
										&& location instanceof StorageLocation;
								if (isOnPickingShelf && new TransportOrderRepository(session)
										.findActiveAndNewByLoadUnit(loadUnit).isEmpty()) {
									createTransportOrder(session, loadUnit);
								}
							} catch (RuntimeException e) {
								log.error("Automatic retrieval: load unit {} not processed {}",
										reservation.getStockItem().getLoadUnit().getId(), e.toString());
							}
						}
					}
				}
			}
		}.run();
	}

	private boolean hasStockComingFromStorage(Session session, RetrievalOrder order, Area pickingArea) {
		TransportOrderRepository transportOrderRepository = new TransportOrderRepository(session);
		for (RetrievalOrderLine line : order.getLines()) {
			for (Reservation reservation : line.getReservations()) {
				LoadUnit loadUnit = reservation.getStockItem().getLoadUnit();
				if (loadUnit.getShippingOrder() != null) {
					continue;
				}
				if (isInStorageOrDecanting(loadUnit.getLocation(), pickingArea)) {
					return true;
				}
				for (TransportOrder transportOrder : transportOrderRepository.findActiveAndNewByLoadUnit(loadUnit)) {
					if (isInStorageOrDecanting(transportOrder.getSource(), pickingArea)) {
						return true;
					}
				}
			}
		}
		return false;
	}

	private boolean isInStorageOrDecanting(Location location, Area pickingArea) {
		boolean isStorageOutsidePickingZone = location instanceof StorageLocation && location.getArea() != pickingArea;
		return isStorageOutsidePickingZone || Constants.DECANTING.equals(location.getName());
	}

	// tote-ul pleaca din locatia de picking direct spre DP10
	private void createTransportOrder(Session session, LoadUnit loadUnit) {
		Location dp10 = session.createNamedQuery(Location.BY_NAME, Location.class).setParameter("name", Constants.DP10)
				.uniqueResultOptional().orElse(null);
		if (dp10 == null) {
			log.error("Automatic retrieval: location {} is missing", Constants.DP10);
			return;
		}

		session.persist(new TransportOrder(loadUnit.getLocation(), dp10, TransportOrderStatus.NEW, loadUnit));
		log.info("Automatic retrieval: load unit {} goes from {} to {}", loadUnit.getBarcode(),
				loadUnit.getLocation().getName(), Constants.DP10);
	}

//	private Long automaticOrderId(LoadUnit tote) {
//		for (StockItem item : tote.getStockItems()) {
//			if (item.getReservation() != null) {
//				RetrievalOrder order = item.getReservation().getRetrievalOrderLine().getOrder();
//				if (order.isAutomatic()) {
//					return order.getId();
//				}
//			}
//		}
//		return null;
//	}
}