package ro.demo.usersbackend.controller;

import java.util.Map;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import ro.demo.usersbackend.dto.SimConfirmRequest;
import ro.demo.usersbackend.dto.SimStationResponse;
import ro.demo.usersbackend.dto.SimToteFullRequest;
import ro.demo.usersbackend.service.SimPickingService;

// adresele statiei de picking din simulator, logica e in SimPickingService
@RestController
@RequestMapping("/api/sim-picking")
public class SimPickingController {
	private final SimPickingService simPickingService;
	private static final Logger log = LogManager.getLogger(SimPickingController.class);

	public SimPickingController(SimPickingService simPickingService) {
		this.simPickingService = simPickingService;
	}

	@GetMapping("/stations")
	public int stationCount() {
		return simPickingService.stationCount();
	}

	@GetMapping("/station")
	public SimStationResponse findStation(@RequestParam(defaultValue = "1") int station, Authentication authentication) {
		return simPickingService.findStation(station, authentication.getName());
	}

	@PostMapping("/leave")
	public void leave(@RequestParam int station, Authentication authentication) {
		log.info("Sim picking: {} left zone {}", authentication.getName(), station);
		simPickingService.leave(station, authentication.getName());
	}
	
	@PostMapping("/confirm")
	public ResponseEntity<Map<String, String>> confirm(@RequestBody SimConfirmRequest request, Authentication authentication) {
		int station = request.station() == null ? 1 : request.station();
		log.info("Sim picking: {} confirmed tote {} into tote {} in zone {}", authentication.getName(),
				request.sourceTote(), request.targetTote(), station);
		try {
			return ResponseEntity.ok(Map.of("message",
					simPickingService.confirm(station, request.sourceTote(), request.targetTote(), authentication.getName())));
		} catch (ResponseStatusException e) {
			log.error("Sim picking: {}", e.getReason());
			return ResponseEntity.badRequest().body(Map.of("message", e.getReason()));
		}
	}

	@PostMapping("/tote-full")
	public ResponseEntity<Map<String, String>> toteFull(@RequestBody SimToteFullRequest request,
			Authentication authentication) {
		int station = request.station() == null ? 1 : request.station();
		int pieces = request.pieces() == null ? 0 : request.pieces();
		log.info("Sim picking: {} pressed Tote Full for tote {}, {} pieces fit, zone {}", authentication.getName(),
				request.targetTote(), pieces, station);
		try {
			return ResponseEntity.ok(Map.of("message", simPickingService.toteFull(station, request.sourceTote(),
					request.targetTote(), pieces, authentication.getName())));
		} catch (ResponseStatusException e) {
			log.error("Sim picking: {}", e.getReason());
			return ResponseEntity.badRequest().body(Map.of("message", e.getReason()));
		}
	}

}
