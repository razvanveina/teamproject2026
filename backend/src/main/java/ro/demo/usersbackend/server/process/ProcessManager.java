package ro.demo.usersbackend.server.process;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import ro.demo.usersbackend.common.Constants;
import ro.demo.usersbackend.dto.ProcessResponse;
import ro.demo.usersbackend.server.automatic.AutoOperatorProcess;
import ro.demo.usersbackend.server.automatic.AutomaticRetrievalService;
import ro.demo.usersbackend.server.automatic.ConsolidationProcess;
import ro.demo.usersbackend.server.host.HostReceivingProcess;
import ro.demo.usersbackend.server.host.HostRetrievalProcess;
import ro.demo.usersbackend.server.printing.PrintingService;
import ro.demo.usersbackend.server.replenishment.ReplenishmentProcess;
import ro.demo.usersbackend.server.reservation.QualityCheckReleaseProcess;
import ro.demo.usersbackend.server.reservation.ReservationService;
import ro.demo.usersbackend.server.transport.ToteTransportService;

public class ProcessManager {
	private final AbstractProcess[] processes = { new HostReceivingProcess(), new HostRetrievalProcess(),
			new ReservationService(), new ToteTransportService(), new ReplenishmentProcess(),
			new AutomaticRetrievalService(), new PrintingService(), new AutoOperatorProcess(),
			new QualityCheckReleaseProcess(), new ConsolidationProcess() };
	private final Map<String, Thread> threads = new HashMap<>();

	private static ProcessManager instance;

	private ProcessManager() {

	}

	public static ProcessManager getInstance() {
		if (instance == null) {
			instance = new ProcessManager();
		}
		return instance;
	}

	public synchronized void startAll() {
		for (AbstractProcess process : processes) {
			// autoOperator si consolidarea (pana e gata Confirm-ul ei) se pornesc manual
			// din Processes
			if (!AutoOperatorProcess.NAME.equals(process.getName())
					&& !Constants.CONSOLIDATION_PROCESS.equals(process.getName())) {
				start(process.getName());
			}
		}
	}

	public synchronized List<ProcessResponse> findAll() {
		List<ProcessResponse> result = new ArrayList<>();
		for (AbstractProcess process : processes) {
			result.add(toResponse(process));
		}
		return result;
	}

	private ProcessResponse toResponse(AbstractProcess process) {
		Thread thread = threads.get(process.getName());
		String status;

		if (thread == null || !thread.isAlive() || process.stop) {
			status = "STOPPED";
		} else if (process.paused) {
			status = "PAUSED";
		} else {
			status = "RUNNING";
		}
		return new ProcessResponse(process.getName(), status);
	}

	// returnam null daca nu gasim procesul cu numele respectiv
	public synchronized ProcessResponse start(String name) {
		AbstractProcess process = find(name);
		if (process == null) {
			return null;
		}

		process.paused = false;
		process.stop = false;

		Thread thread = threads.get(process.getName());
		if (thread == null || !thread.isAlive()) {
			thread = new Thread(process::start, name);
			thread.setDaemon(true);
			threads.put(name, thread);
			thread.start();
		}
		return toResponse(process);
	}

	private AbstractProcess find(String name) {
		for (AbstractProcess process : processes) {
			if (process.getName().equals(name)) {
				return process;
			}
		}
		return null;
	}

	public synchronized ProcessResponse stop(String name) {
		AbstractProcess process = find(name);
		if (process == null) {
			return null;
		}

		process.stop();
		return toResponse(process);
	}

	public synchronized ProcessResponse pause(String name) {
		AbstractProcess process = find(name);
		if (process == null) {
			return null;
		}

		process.paused = true;
		return toResponse(process);
	}
}