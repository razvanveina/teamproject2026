package ro.demo.usersbackend.controller;

import java.util.Map;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import ro.demo.usersbackend.dto.QualityCheckToteResponse;
import ro.demo.usersbackend.service.QualityCheckService;

@RestController
@RequestMapping("/api/quality-check")
public class QualityCheckController {
	private static final Logger log = LogManager.getLogger(ReceivingController.class);
	private QualityCheckService qualityCheckService;

	public QualityCheckController(QualityCheckService qualityCheckService) {
		super();
		this.qualityCheckService = qualityCheckService;
	}

	@GetMapping
	public QualityCheckToteResponse getLoadUnit() {
		return qualityCheckService.getLoadUnit();
	}

	@PostMapping("/confirm")
	public void confirm() {
		try {
			qualityCheckService.confirm();
		} catch (ResponseStatusException e) {
			log.error(e.getMessage());
			throw e;
		} catch (Exception e) {
			log.error(e.getMessage());
			throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Something went wrong");
		}
	}

	@PostMapping("/differences")
	public void reportDifferences(@RequestBody Map<Long, Integer> difference) throws Exception {
		qualityCheckService.reportDifferences(difference);
	}
}
