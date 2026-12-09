package ro.demo.usersbackend.server.automatic;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.web.server.ResponseStatusException;

import ro.demo.usersbackend.common.Constants;
import ro.demo.usersbackend.dto.DecantingItem;
import ro.demo.usersbackend.dto.DecantingResponse;
import ro.demo.usersbackend.dto.DecantingTransferRequest;
import ro.demo.usersbackend.dto.FinishReceivingRequest;
import ro.demo.usersbackend.dto.LoadUnitResponse;
import ro.demo.usersbackend.dto.PackageOption;
import ro.demo.usersbackend.dto.ReceivingOrderLineResponse;
import ro.demo.usersbackend.dto.ReceivingOrderResponse;
import ro.demo.usersbackend.dto.ScannedPackage;
import ro.demo.usersbackend.dto.SimStationResponse;
import ro.demo.usersbackend.dto.TransportOrderResponse;
import ro.demo.usersbackend.entity.TransportOrderStatus;
import ro.demo.usersbackend.server.mfs.StationControl;
import ro.demo.usersbackend.server.process.AbstractProcess;
import ro.demo.usersbackend.service.DecantingService;
import ro.demo.usersbackend.service.LoadUnitService;
import ro.demo.usersbackend.service.PickingLocks;
import ro.demo.usersbackend.service.ReceivingService;
import ro.demo.usersbackend.service.SimPickingService;
import ro.demo.usersbackend.service.TransportOrderService;

// face automat pasii operatorilor, pentru teste:
// transporturi manuale (paleti / tote-uri), decanting, confirm la picking, shipping la OUT si scanarea etichetei
// nu porneste singur la start, se porneste din pagina Processes
public class AutoOperatorProcess extends AbstractProcess {
	private static final Logger log = LogManager.getLogger(AutoOperatorProcess.class);
	private static final boolean SPLIT_ORDERS_FOR_TEST = true;

	public static final String NAME = "autoOperator";
	private static final String USER = Constants.AUTO_OPERATOR_USER;
	private static final long LABEL_WAIT = 500;
	private static final int TRANSPORTS_PER_CYCLE = 5;

	private final TransportOrderService transports = new TransportOrderService();
	private final DecantingService decanting = new DecantingService();
	private final SimPickingService picking = new SimPickingService(new PickingLocks());
	private final LoadUnitService loadUnits = new LoadUnitService();
	private final ReceivingService receiving = new ReceivingService();

	// carton -> eticheta (orderId) care asteapta sa fie PRINTED
	private final Map<String, String> waitingLabels = new HashMap<>();
	// cartoane trimise la gate in tura asta: lista de la OUT e citita la inceputul
	// turei si inca le contine
	private final Set<String> sentThisCycle = new HashSet<>();

	public AutoOperatorProcess() {
		super(NAME);
	}

	@Override
	protected void doAction() {
		receiveAll();
		runTransportOrders(false); // paleti si cartoane (Transport App)
		runTransportOrders(true); // tote-uri (Tote Transport)
		decantAll();
		pickOnStations();
		shipToteAtOut();
		sendPrintedCartons();
	}

	// ca muncitorul: scaneaza load unit-ul (NEW -> ACTIVE), apoi locatia tinta
	// (ACTIVE -> FINISHED)
	private void runTransportOrders(boolean tote) {
		for (int i = 0; i < TRANSPORTS_PER_CYCLE; i++) {
			Optional<TransportOrderResponse> next = tote ? transports.findNextToteOrder(USER)
					: transports.findNextOrder(USER);
			if (next.isEmpty()) {
				return;
			}
			TransportOrderResponse order = next.get();
			try {
				if (order.status() == TransportOrderStatus.NEW) {
					order = transports.scan(order.id(), order.palletBarcode(), USER);
				}
				transports.scan(order.id(), order.destinationLocation(), USER);
				log.info("Auto operator: transport {} moved {} to {}", order.id(), order.palletBarcode(),
						order.destinationLocation());
			} catch (ResponseStatusException e) {
				// il lasam pentru ciclul urmator, sa nu ne invartim pe acelasi transport
				log.warn("Auto operator: transport {} {}", order.id(), e.getReason());
				return;
			} catch (RuntimeException e) {
				log.error("Auto operator: transport {} {}", order.id(), e.toString());
				return;
			}
		}
	}

	// fiecare articol de pe palet / carton, cu toata cantitatea, intr-un tote nou
	private void decantAll() {
		for (Map<String, String> waiting : decanting.findLoadUnitsAtDecanting()) {
			String barcode = waiting.get("barcode");
			try {
				DecantingResponse state = decanting.start(barcode);
				for (DecantingItem item : state.items()) {
					if (item.quantity() <= 0) {
						continue;
					}
					DecantingResponse moved = decanting
							.transfer(new DecantingTransferRequest(barcode, item.packagingBarcode(), item.quantity()));
					log.info("Auto operator: decanted {} x {} from {} into tote {}", item.quantity(),
							item.packagingBarcode(), barcode, moved.toteBarcode());
				}
			} catch (ResponseStatusException e) {
				log.warn("Auto operator: decanting {} {}", barcode, e.getReason());
			} catch (RuntimeException e) {
				log.error("Auto operator: decanting {} {}", barcode, e.toString());
			}
		}
	}

	// autoOperator lucreaza ca un operator pe statiile din AUTO_OPERATOR_STATIONS
	// (momentan doar zona 5), cu cate un user pe statie: auto1, auto2, ...
	// face Confirm la picking si goleste tote-urile venite la consolidare;
	// tine zona (findStation o reocupa la fiecare tura), nu intra daca e deja
	// un om pe ea, iar un om ii poate lua zona oricand
	private void pickOnStations() {
		for (int station : Constants.AUTO_OPERATOR_STATIONS) {
			String user = USER + station;
			try {
				SimStationResponse zone = picking.findStation(station, user);
				if (zone.source() == null || zone.target() == null) {
					continue; // niciun tote in zona sau sta un om pe ea
				}
				String message = SPLIT_ORDERS_FOR_TEST
						? splitOrConfirm(station, zone.source().barcode(), zone.target().barcode(), user)
						: picking.confirm(station, zone.source().barcode(), zone.target().barcode(), user);
				log.info("Auto operator: zone {} {}", station, message);
			} catch (ResponseStatusException e) {
				log.warn("Auto operator: zone {} {}", station, e.getReason());
			} catch (RuntimeException e) {
				log.error("Auto operator: zone {} {}", station, e.toString());
			}
		}
	}

	// tote-ul de la OUT cu order PICKED: scan, carton, confirm, eliberam OUT
	private void shipToteAtOut() {
		sentThisCycle.clear();
		for (Map<String, String> waiting : loadUnits.findLoadUnitsAtOut()) {
			String barcode = waiting.get("barcode");
			// cartonul deja expediat asteapta doar eticheta; nu-l mai trecem o data prin
			// shipping
			if (waitingLabels.containsKey(barcode) || sentThisCycle.contains(barcode)) {
				continue;
			}
			try {
				loadUnits.findByBarcode(barcode, USER);
				String carton = barcode;
				if ("TOTE".equals(waiting.get("type"))) {
					LoadUnitResponse generated = loadUnits.chooseCarton(barcode, USER);
					carton = generated.barcode();
				}
				String releaseOut = loadUnits.finishLoadUnit(barcode, USER, carton);
				if (releaseOut != null) {
					StationControl.getInstance().release(releaseOut);
				}
				waitingLabels.put(carton, waiting.get("order"));
				log.info("Auto operator: {} shipped in carton {} for order {}", barcode, carton, waiting.get("order"));
				// eticheta se printeaza in cateva sute de ms; trimitem cartonul in acelasi
				// ciclu, nu la urmatorul
				Thread.sleep(LABEL_WAIT);
				sendPrintedCartons();
			} catch (ResponseStatusException e) {
				log.warn("Auto operator: shipping {} {}", barcode, e.getReason());
			} catch (Exception e) {
				log.error("Auto operator: shipping {} {}", barcode, e.toString());
			}
			// mergem mai departe: si celalalt OUT poate avea un tote care asteapta
		}
	}

	// eticheta PRINTED -> o "scanam" si cartonul pleaca spre gate
	private void sendPrintedCartons() {
		for (Map.Entry<String, String> entry : Map.copyOf(waitingLabels).entrySet()) {
			String carton = entry.getKey();
			try {
				// ca operatorul: scaneaza intai cartonul (orderul lui devine al userului auto),
				// apoi eticheta;
				// altfel, dupa ce am scanat alt tote la celalalt OUT, eticheta e respinsa cu
				// "Scan the load unit first"
				loadUnits.findByBarcode(carton, USER);
				String status = loadUnits.getLabelStatus(carton, USER).get("status");
				if (!"PRINTED".equals(status)) {
					continue;
				}
				loadUnits.confirmLabelAndSendCartonToGate(carton, entry.getValue(), USER);
				waitingLabels.remove(carton);
				sentThisCycle.add(carton);
				log.info("Auto operator: carton {} sent to the gate", carton);
			} catch (ResponseStatusException e) {
				log.warn("Auto operator: label {} {}", carton, e.getReason());
				waitingLabels.remove(carton);
			} catch (RuntimeException e) {
				log.error("Auto operator: label {} {}", carton, e.toString());
			}
		}
	}

	// ca la Receiving: pentru fiecare order neterminat scanam pachetele pentru tot
	// ce lipseste si dam Finish
	// -> se creeaza paletul si TO-ul spre depozit (il face apoi runTransportOrders)
	private void receiveAll() {
		for (String orderId : receiving.findOpenOrderIds()) {
			try {
				ReceivingOrderResponse order = receiving.findByOrderId(orderId);
				List<PackageOption> options = receiving.findPackageOptions(orderId);
				List<ScannedPackage> packages = new ArrayList<>();

				for (ReceivingOrderLineResponse line : order.lines()) {
					int missing = line.quantity() - line.receivedQuantity();
					if (missing <= 0) {
						continue;
					}
					List<ScannedPackage> forLine = packagesFor(line.barcode(), missing, options);
					if (forLine == null) {
						log.warn("Auto operator: receiving {} article {} - {} pieces cannot be made from its packages",
								orderId, line.barcode(), missing);
						continue;
					}
					packages.addAll(forLine);
				}

				if (packages.isEmpty()) {
					continue;
				}
				ReceivingOrderResponse result = receiving.updateOrder(new FinishReceivingRequest(orderId, packages));
				log.info("Auto operator: receiving {} finished with {} package types, order is {}", orderId,
						packages.size(), result.status());
			} catch (ResponseStatusException e) {
				log.warn("Auto operator: receiving {} {}", orderId, e.getReason());
			} catch (RuntimeException e) {
				log.error("Auto operator: receiving {} {}", orderId, e.toString());
			}
		}
	}

	// acoperim cantitatea cu pachetele articolului, de la cel mai mare in jos; null
	// daca nu iese exact
	private List<ScannedPackage> packagesFor(String articleBarcode, int missing, List<PackageOption> options) {
		List<PackageOption> forArticle = options.stream().filter(o -> o.articleBarcode().equals(articleBarcode))
				.filter(o -> o.quantity() > 0).sorted(Comparator.comparingInt(PackageOption::quantity).reversed())
				.toList();

		List<ScannedPackage> packages = new ArrayList<>();
		int left = missing;
		for (PackageOption option : forArticle) {
			int count = left / option.quantity();
			if (count > 0) {
				packages.add(new ScannedPackage(option.barcode(), count));
				left -= count * option.quantity();
			}
		}
		return left == 0 ? packages : null;
	}

	// Tote Full cu 1 bucata; daca n-are ce imparti (a mai ramas o singura bucata
	// sau nimic de luat aici)
	// toteFull refuza si facem Confirm normal
	private String splitOrConfirm(int station, String source, String target, String user) {
		try {
			return picking.toteFull(station, source, target, 1, user);
		} catch (ResponseStatusException e) {
			return picking.confirm(station, source, target, user);
		}
	}
}