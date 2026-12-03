package ro.demo.usersbackend.controller;

import java.util.List;
import java.util.Map;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import ro.demo.usersbackend.common.Constants;
import ro.demo.usersbackend.dto.LoadUnitResponse;
import ro.demo.usersbackend.server.mfs.StationControl;
import ro.demo.usersbackend.service.LoadUnitService;

@RestController
@RequestMapping("/api/shipping")
public class ShippingController {
	private static final Logger log = LogManager.getLogger(ShippingController.class);

	private static final Object SHIPPING_LOCK = new Object();

	private final LoadUnitService loadUnitService;

	public ShippingController(LoadUnitService loadUnitService) {
		super();
		this.loadUnitService = loadUnitService;
	}

	@GetMapping("/{barcode}")
	public LoadUnitResponse findByOrderId(@PathVariable String barcode, Authentication authentication) {
		log.info("Shipping: {} scanned load unit {}", authentication.getName(), barcode);
		try {
			synchronized (SHIPPING_LOCK) {
				return loadUnitService.findByBarcode(barcode, authentication.getName());
			}
		} catch (ResponseStatusException e) {
			log.warn("Shipping: scan rejected {}", e.getReason());
			throw e;
		} catch (Exception e) {
			log.error("Shipping: exception: {}", e.getMessage());
			throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, e.getMessage());
		}
	}

	@PutMapping("/{barcode}/finish")
	public Map<String, String> confirmLoadUnit(@PathVariable String barcode,
			@RequestParam(required = false) String carton, Authentication authentication) {
		log.info("Shipping: {} confirmed load unit {}", authentication.getName(), barcode);
		boolean releaseOut = false;
		try {
			synchronized (SHIPPING_LOCK) {
				releaseOut = loadUnitService.finishLoadUnit(barcode, authentication.getName(), carton);
			}
		} catch (ResponseStatusException e) {
			log.warn("Shipping: confirm rejected {}", e.getReason());
			throw e;
		} catch (Exception e) {
			log.error("Shipping: exception: {}", e.getMessage());
			throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, e.getMessage());
		}

		if (releaseOut) {
			try {
				StationControl.getInstance().release(Constants.OUT);
				log.info("Shipping: tote {} released from {}", barcode, Constants.OUT);
			} catch (Exception e) {
				log.error("Shipping: tote {} not released from {} {}", barcode, Constants.OUT, e.toString());
				throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Order shipped, but tote " + barcode
						+ " could not be released from " + Constants.OUT + ": " + e.getMessage());
			}
		}

		// cutia unui order cu mai multe cutii nu are inca eticheta: asteapta la OUT pana e gata ultima
		String labelCarton = carton == null || carton.isBlank() ? barcode : carton;
		Map<String, String> label = loadUnitService.getLabelStatus(labelCarton, authentication.getName());
		if (Constants.STATUS_MISSING.equals(label.get("status"))) {
			return Map.of("labelLater", "true", "message", "Carton " + labelCarton + " is packed, but order "
					+ label.get("label") + " has more boxes. Put it aside, its label prints when the last box is packed");
		}
		return Map.of("labelLater", "false", "message", "");
	}

	@GetMapping("/{barcode}/label")
	public Map<String, String> getLabelStatus(@PathVariable String barcode, Authentication authentication) {
		synchronized (SHIPPING_LOCK) {
			return loadUnitService.getLabelStatus(barcode, authentication.getName());
		}
	}

	@PutMapping("/{barcode}/label")
	public void confirmLabel(@PathVariable String barcode, @RequestParam("label") String scannedLabel,
			Authentication authentication) {
		log.info("Shipping: {} scanned label {} for carton {}", authentication.getName(), scannedLabel, barcode);
		try {
			synchronized (SHIPPING_LOCK) {
				loadUnitService.confirmLabelAndSendCartonToGate(barcode, scannedLabel, authentication.getName());
			}
			log.info("Shipping: carton {} sent to the gate", barcode);
		} catch (ResponseStatusException e) {
			log.warn("Shipping: label rejected {}", e.getReason());
			throw e;
		} catch (Exception e) {
			log.error("Shipping: exception: {}", e.getMessage());
			throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, e.getMessage());
		}
	}

	@PutMapping("/{barcode}/reprint")
	public void reprintLabel(@PathVariable String barcode, Authentication authentication) {
		log.info("Shipping: {} reprints the label for carton {}", authentication.getName(), barcode);
		try {
			synchronized (SHIPPING_LOCK) {
				loadUnitService.reprintLabel(barcode, authentication.getName());
			}
		} catch (ResponseStatusException e) {
			log.warn("Shipping: reprint rejected {}", e.getReason());
			throw e;
		} catch (Exception e) {
			log.error("Shipping: exception: {}", e.getMessage());
			throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, e.getMessage());
		}
	}

	@PutMapping("/{barcode}/release")
	public void releaseLoadUnit(@PathVariable String barcode, Authentication authentication) {
		log.info("Shipping: {} released load unit {}", authentication.getName(), barcode);
		synchronized (SHIPPING_LOCK) {
			loadUnitService.releaseLoadUnit(barcode, authentication.getName());
		}
	}

	@PostMapping("/{tote}/carton")
	public LoadUnitResponse assignGeneratedCarton(@PathVariable String tote, Authentication authentication) {
		try {
			synchronized (SHIPPING_LOCK) {
				LoadUnitResponse carton = loadUnitService.chooseCarton(tote, authentication.getName());
				log.info("Shipping: {} got carton {} for tote {}", authentication.getName(), carton.barcode(), tote);
				return carton;
			}
		} catch (ResponseStatusException e) {
			log.warn("Shipping: carton not assigned {}", e.getReason());
			throw e;
		}
	}

	@GetMapping("/at-out")
	public List<Map<String, String>> loadUnitsAtOut() {
		return loadUnitService.findLoadUnitsAtOut();
	}
}