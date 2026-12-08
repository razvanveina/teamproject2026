package ro.demo.usersbackend.sim;

import java.awt.Point;
import java.io.EOFException;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Scanner;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Lock;
import java.util.stream.Collectors;

import org.apache.activemq.ActiveMQConnectionFactory;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import jakarta.jms.JMSConsumer;
import jakarta.jms.JMSContext;
import jakarta.jms.JMSException;
import jakarta.jms.Message;
import jakarta.jms.Queue;
import jakarta.jms.TemporaryQueue;
import jakarta.jms.TextMessage;
import ro.demo.usersbackend.common.Constants;
import ro.demo.usersbackend.messaging.Broker;
import ro.demo.usersbackend.messaging.MfsMessages;
import ro.demo.usersbackend.messaging.MfsMessages.LoadUnitInfo;
import ro.demo.usersbackend.messaging.MfsMessages.SetupLoadUnit;

public class Sim {

	private static final Path SNAPSHOT = Path.of("sim-snapshot.bin");
	private static final Path SNAPSHOT_TMP = Path.of("sim-snapshot.bin.tmp");

	static {
		System.setProperty(Constants.LOG_CONFIGURATION_PROPERTY, Constants.LOG_CONFIGURATION_FILE);
		System.setProperty(Constants.LOG_NAME_PROPERTY, Constants.SIM_LOG_NAME);
	}

	private static final Logger log = LogManager.getLogger(Sim.class);
	private final List<Entity> entities = new ArrayList<>();

//	private Sim sim;
	private Queue outQueue;
	private JMSConsumer consumer;
	private JMSContext context;

	private boolean skipSave = false;
	// cereri createLU care n-au incaput (inceputul benzii era ocupat); le
	// reincercam, nu le pierdem
	private final List<String> pendingCreates = new ArrayList<>();
	private final List<Long> pendingSince = new ArrayList<>();

	public static void main(String[] args) throws IOException {
		Sim sim = new Sim();
		sim.run(args);
		SimWindow window = new SimWindow(sim);
		window.open(sim::save);

		sim.initComms();
		new Thread(sim::listen).start();

		new CustomHttpServer(sim);

		Runtime.getRuntime().addShutdownHook(new Thread(sim::save));
		Executors.newSingleThreadScheduledExecutor().scheduleWithFixedDelay(sim::save, 5, 5, TimeUnit.SECONDS);
		new Thread(() -> {
			Scanner in = new Scanner(System.in);
			try {
				while (in.hasNextLine()) {
					if (in.nextLine().trim().equalsIgnoreCase("stop")) {
						System.exit(0);
					}
				}
			} finally {
				in.close();
			}
		}).start();
	}

	public void initComms() {
		try {
			context = new ActiveMQConnectionFactory(Broker.CLIENT_URL).createContext();
			consumer = context.createConsumer(context.createQueue(MfsMessages.FRONTEND_REQUEST_QUEUE));
			outQueue = context.createQueue(MfsMessages.FRONTEND_RESPONSE_QUEUE);

		} catch (Exception e) {
			log.error("Exception", e);
		}
	}

	private void listen() {
		while (true) {
			try {
				retryPendingCreates();
				Message message = consumer.receive(Constants.CREATE_LU_RETRY);
				if (message instanceof TextMessage text) {
					String request = text.getText();
					if (request.equals(Constants.GET_ENTITIES)) {
						String response = entities.stream().map(Entity::getName).collect(Collectors.joining(","));
						put(response);
					} else if (request.startsWith(Constants.CREATE_LU)) {
						if (!createLoadUnit(request)) {
							pendingCreates.add(request);
							pendingSince.add(System.currentTimeMillis());
							log.warn("{}: no room, retrying", request);
						}
					} else if (request.startsWith(Constants.TOTE_STATE)) {
						// culoarea unui tote: gol / de la decanting / partial / gata de shipping
						String[] s = request.split(" ");
						Entity.setToteState(s[1], s[2]);
					}
				}
			} catch (Exception e) {
				log.error("Exception", e);
			}
		}
	}

	// "createLU barcode entitate tip"; false daca entitatea nu l-a putut lua acum
	// (ex. banda plina la inceput)
	private boolean createLoadUnit(String request) {
		String[] s = request.split(" ");
		for (Entity entity : entities) {
			if (entity.hasLoadUnit(s[1])) {
				log.error("{}: load unit {} is already in the simulator", request, s[1]);
				return true;
			}
		}
		for (Entity entity : entities) {
			if (entity.getName().equals(s[2])) {
				return entity.addLoadUnit(new SimLoadUnit(s[1], s.length > 3 ? s[3] : Constants.TOTE_TYPE), this);
			}
		}
		log.error("{}: no entity {}", request, s[2]);
		return true;
	}

	// in ordinea in care au venit; renuntam dupa CREATE_LU_GIVE_UP (ex. barcode-ul
	// e deja in sim)
	private void retryPendingCreates() {
		int i = 0;
		while (i < pendingCreates.size()) {
			String request = pendingCreates.get(i);
			if (createLoadUnit(request)) {
				log.info("{}: created after retry", request);
			} else if (System.currentTimeMillis() - pendingSince.get(i) > Constants.CREATE_LU_GIVE_UP) {
				log.error("{}: still no room, given up", request);
			} else {
				i++;
				continue;
			}
			pendingCreates.remove(i);
			pendingSince.remove(i);
		}
	}

	private void put(String message) {
		context.createProducer().send(outQueue, message);
		log.info(message);
	}

	private synchronized void save() {
		if (skipSave) {
			return;
		}

		Lock lock = Entity.LOCK.writeLock();
		try {
			if (!lock.tryLock(2, TimeUnit.SECONDS)) {
				return;
			}
			List<EntityState> states;
			SimLayout layout;
			try {
				states = entities.stream().map(Entity::snapshot).filter(s -> !s.loadUnits().isEmpty()).toList();
				layout = collectLayout();
			} finally {
				lock.unlock();
			}
			try (ObjectOutputStream out = new ObjectOutputStream(Files.newOutputStream(SNAPSHOT_TMP))) {
				out.writeObject(states);
				out.writeObject(layout);
			}
			Files.move(SNAPSHOT_TMP, SNAPSHOT, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (Exception e) {
			log.error("snapshot not saved", e);
		}
	}

	void clearLoadUnits() {
		Lock lock = Entity.LOCK.writeLock();
		try {
			if (!lock.tryLock(2, TimeUnit.SECONDS)) {
				log.warn("simulator reset skipped, entities busy");
				return;
			}
			try {
				entities.forEach(Entity::clear);
			} finally {
				lock.unlock();
			}
			log.info("simulator reset: all load units removed");
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	void removeLoadUnit(String barcode) {
		Lock lock = Entity.LOCK.writeLock();
		try {
			if (!lock.tryLock(2, TimeUnit.SECONDS)) {
				log.warn("load unit {} not removed, entities busy", barcode);
				return;
			}
			boolean isRemoved = false;
			try {
				for (Entity entity : entities) {
					if (entity.removeLoadUnit(barcode)) {
						isRemoved = true;
					}
				}
			} finally {
				lock.unlock();
			}
			if (isRemoved) {
				log.info("load unit {} removed from the simulator", barcode);
			} else {
				log.warn("load unit {} not found in the simulator", barcode);
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	@SuppressWarnings("unchecked")
	private void restore() {
		if (!Files.exists(SNAPSHOT)) {
			return;
		}
		try (ObjectInputStream in = new ObjectInputStream(Files.newInputStream(SNAPSHOT))) {
			List<EntityState> states = (List<EntityState>) in.readObject();
			SimLayout layout = readLayout(in);
			if (layout != null) {
				applyLayout(layout);
			}
			for (EntityState state : states) {
				entities.stream().filter(e -> e.getName().equals(state.name())).forEach(e -> e.restore(state));
			}
			log.info("snapshot restored from " + SNAPSHOT.toAbsolutePath() + ", " + states.size() + " entities");
		} catch (Exception e) {
			log.error("snapshot not restored", e);
		}
	}

	private SimLayout collectLayout() {
		List<ConveyorLayout> conveyorLayouts = new ArrayList<>();
		List<PointLayout> pointLayouts = new ArrayList<>();
		for (Entity entity : entities) {
			if (entity instanceof Conveyor conveyor && conveyor.isEdited()) {
				conveyorLayouts.add(conveyor.layout());
			} else if (entity instanceof ServerPoint serverPoint && serverPoint.isEdited()) {
				pointLayouts.add(serverPoint.layout());
			}
		}
		return new SimLayout(conveyorLayouts, pointLayouts);
	}

	private SimLayout readLayout(ObjectInputStream in) throws IOException, ClassNotFoundException {
		try {
			return (SimLayout) in.readObject();
		} catch (EOFException e) {
			log.info("snapshot has no layout, keeping the original layout");
			return null;
		}
	}

	private void applyLayout(SimLayout layout) {
		for (ConveyorLayout conveyorLayout : layout.conveyorLayouts()) {
			if (entityNamed(conveyorLayout.name()) instanceof Conveyor conveyor) {
				conveyor.applyLayout(conveyorLayout);
			}
		}
		for (PointLayout pointLayout : layout.pointLayouts()) {
			if (entityNamed(pointLayout.name()) instanceof ServerPoint serverPoint) {
				serverPoint.applyLayout(pointLayout);
			}
		}
	}

	private <T extends Entity> T add(T entity) {
		entities.add(entity);
		return entity;
	}

	private Entity entityNamed(String name) {
		for (Entity entity : entities) {
			if (entity.getName().equals(name)) {
				return entity;
			}
		}
		return null;
	}

	// punctul e ocupat: cautam loc pe benzile dinainte, intai cea mai apropiata,
	// apoi tot mai in spate

	private boolean queueBeforePoint(Entity point, SimLoadUnit loadUnit) {
		Deque<Entity> toVisit = new ArrayDeque<>(point.getSource());
		Set<Entity> visited = new HashSet<>();
		while (!toVisit.isEmpty()) {
			Entity upstream = toVisit.poll();
			if (!visited.add(upstream)) {
				continue;
			}
			if (upstream instanceof Conveyor conveyor && conveyor.queueAtEnd(loadUnit)) {
				return true;
			}
			toVisit.addAll(upstream.getSource());
		}
		return false;
	}

	// butonul Setup: golim simulatorul si punem pe puncte load unit-urile pe care
	// DB-ul le are acolo
	void setupFromServer() {
		List<SetupLoadUnit> loadUnits = requestSetup();
		if (loadUnits == null) {
			return;
		}
		clearLoadUnits();

		int placed = 0;
		int queued = 0;
		// sub write lock, ca nimic sa nu se miste pe benzi cat le umplem
		Lock lock = Entity.LOCK.writeLock();
		lock.lock();
		try {
			for (SetupLoadUnit setupLoadUnit : loadUnits) {
				Entity point = entityNamed(setupLoadUnit.point());
				if (point == null) {
					log.warn("setup: point {} is not in the simulator, {} skipped", setupLoadUnit.point(),
							setupLoadUnit.loadUnit());
					continue;
				}
				SimLoadUnit simLoadUnit = new SimLoadUnit(setupLoadUnit.loadUnit(), setupLoadUnit.loadUnitType());
				if (point.addLoadUnit(simLoadUnit, this)) {
					placed++;
				} else if (queueBeforePoint(point, simLoadUnit)) {
					queued++;
					log.info("setup: {} is busy, {} waits on the belt before it", setupLoadUnit.point(),
							setupLoadUnit.loadUnit());
				} else if (queueBeforePoint(point, simLoadUnit)) {
					queued++;
					log.info("setup: {} is busy, {} waits on a belt upstream", setupLoadUnit.point(),
							setupLoadUnit.loadUnit());
				} else {
					log.warn("setup: {} and the belts before it are full, {} skipped", setupLoadUnit.point(),
							setupLoadUnit.loadUnit());
				}
			}
		} finally {
			lock.unlock();
		}
		log.info("setup: {} placed on points, {} waiting on belts, {} load units from the server", placed, queued,
				loadUnits.size());
	}

	private List<SetupLoadUnit> requestSetup() {
		try (JMSContext setupContext = new ActiveMQConnectionFactory(Broker.URL).createContext()) {
			TemporaryQueue replyQueue = setupContext.createTemporaryQueue();
			TextMessage request = setupContext.createTextMessage(Constants.SETUP);
			request.setJMSReplyTo(replyQueue);

			try (JMSConsumer replies = setupContext.createConsumer(replyQueue)) {
				setupContext.createProducer().send(setupContext.createQueue(MfsMessages.SETUP_REQUEST_QUEUE), request);
				// ActiveMQ Classic nu suporta receiveBody, luam mesajul si citim textul
				Message reply = replies.receive(Constants.SETUP_TIMEOUT);
				if (!(reply instanceof TextMessage text)) {
					log.warn("setup: no reply from the server in {} ms", Constants.SETUP_TIMEOUT);
					return null;
				}
				return List.of(MfsMessages.fromJson(text.getText(), SetupLoadUnit[].class));
			}
		} catch (JMSException e) {
			log.error("setup: request failed", e);
			return null;
		}
	}

	public LoadUnitInfo requestLoadUnitInfo(String barcode) {
		try (JMSContext infoContext = new ActiveMQConnectionFactory(Broker.URL).createContext()) {
			TemporaryQueue replyQueue = infoContext.createTemporaryQueue();
			TextMessage request = infoContext.createTextMessage(barcode);
			request.setJMSReplyTo(replyQueue);

			try (JMSConsumer replies = infoContext.createConsumer(replyQueue)) {
				infoContext.createProducer().send(infoContext.createQueue(MfsMessages.LOAD_UNIT_INFO_REQUEST_QUEUE),
						request);
				Message reply = replies.receive(Constants.LOAD_UNIT_INFO_TIMEOUT);
				if (!(reply instanceof TextMessage text)) {
					log.warn("load unit info: no reply from the server for {} in {} ms", barcode,
							Constants.LOAD_UNIT_INFO_TIMEOUT);
					return null;
				}
				return MfsMessages.fromJson(text.getText(), LoadUnitInfo.class);
			}
		} catch (JMSException e) {
			log.error("load unit info: request for {} failed", barcode, e);
			return null;
		}
	}

	public void run(String[] args) {
		Conveyor c1 = add(new Conveyor("C01", new Point(58, 440), 560, 300, 120, 300, 120, 560));
		Conveyor c2 = add(new Conveyor("C02", new Point(654, 524), 560, 560, 768, 560));
		Conveyor c3 = add(new Conveyor("C03", new Point(1764, 500), 1728, 560, 1728, 430)); // IP12 -> DP22
		Conveyor c90 = add(new Conveyor("C90", new Point(1764, 365), 1728, 430, 1728, 300)); // DP22 -> IP3
		Conveyor c89 = add(new Conveyor("C89", new Point(1814, 475), 1728, 430, 1900, 430)); // DP22 -> TPT2 (decanting)
		Conveyor c4 = add(new Conveyor("C04", new Point(654, 345), 768, 300, 560, 300));
		Conveyor c5 = add(new Conveyor("C05", new Point(804, 220), 768, 300, 768, 130));
		Conveyor c6 = add(new Conveyor("C06", new Point(498, 220), 560, 130, 560, 300));
		Conveyor c7 = add(new Conveyor("C07", new Point(498, 705), 560, 560, 560, 690, 664, 690));
		Conveyor c8 = add(new Conveyor("C08", new Point(804, 630), 664, 690, 768, 690, 768, 560));
		Conveyor c9 = add(new Conveyor("C09", new Point(1800, 945), 1728, 900, 1900, 900));
		Conveyor c10 = add(new Conveyor("C10", new Point(172, 524), 120, 560, 240, 560));
		Conveyor c11 = add(new Conveyor("C11", new Point(58, 730), 120, 560, 120, 900));
		Conveyor c12 = add(new Conveyor("C12", new Point(172, 945), 120, 900, 240, 900));
		Conveyor c87 = add(new Conveyor("C87", new Point(-82, 820), 120, 900, -120, 900, -120, 700)); // EMPTY ->
																										// EMPTY_TOTES
		Conveyor c88 = add(new Conveyor("C88", new Point(0, 528), -120, 560, 120, 560)); // TPS3 -> DP3

		Conveyor c14 = add(new Conveyor("C14", new Point(1800, 262), 1900, 300, 1728, 300));
		Conveyor c15 = add(new Conveyor("C15", new Point(1250, 345), 1728, 300, 768, 300));
		Conveyor c16 = add(new Conveyor("C16", new Point(498, 840), 560, 900, 560, 770, 664, 770));
		Conveyor c17 = add(new Conveyor("C17", new Point(804, 805), 664, 770, 768, 770, 768, 900));
		Conveyor c18 = add(new Conveyor("C18", new Point(650, 945), 560, 900, 768, 900));
		Conveyor c19 = add(new Conveyor("C19", new Point(808, 524), 768, 560, 880, 560));
		Conveyor c20 = add(new Conveyor("C20", new Point(828, 705), 880, 560, 880, 690, 984, 690));
		Conveyor c21 = add(new Conveyor("C21", new Point(1124, 630), 984, 690, 1088, 690, 1088, 560));
		Conveyor c22 = add(new Conveyor("C22", new Point(970, 524), 880, 560, 1088, 560));
		Conveyor c23 = add(new Conveyor("C23", new Point(1128, 524), 1088, 560, 1200, 560));
		Conveyor c24 = add(new Conveyor("C24", new Point(1148, 705), 1200, 560, 1200, 690, 1304, 690));
		Conveyor c25 = add(new Conveyor("C25", new Point(1444, 630), 1304, 690, 1408, 690, 1408, 560));
		Conveyor c26 = add(new Conveyor("C26", new Point(1290, 524), 1200, 560, 1408, 560));
		Conveyor c27 = add(new Conveyor("C27", new Point(808, 945), 768, 900, 880, 900));
		Conveyor c28 = add(new Conveyor("C28", new Point(828, 865), 880, 900, 880, 770, 984, 770));
		Conveyor c29 = add(new Conveyor("C29", new Point(1124, 805), 984, 770, 1088, 770, 1088, 900));
		Conveyor c30 = add(new Conveyor("C30", new Point(970, 945), 880, 900, 1088, 900));
		Conveyor c31 = add(new Conveyor("C31", new Point(1128, 945), 1088, 900, 1200, 900));
		Conveyor c32 = add(new Conveyor("C32", new Point(1148, 865), 1200, 900, 1200, 770, 1304, 770));
		Conveyor c33 = add(new Conveyor("C33", new Point(1444, 805), 1304, 770, 1408, 770, 1408, 900));
		Conveyor c34 = add(new Conveyor("C34", new Point(1290, 945), 1200, 900, 1408, 900));
		// Conveyor c35 = add(new Conveyor("C35", new Point(2240, 1010), 2100, 900,
		// 2200, 900, 2200, 1120, 2000, 1120));
		Conveyor c13 = add(new Conveyor("C13", new Point(790, 1045), 1728, 900, 1728, 1000, 120, 1000, 120, 900));
		// Conveyor c43 = add(new Conveyor("C43", new Point(1960, 960), 2100, 900, 2100,
		// 1000, 1753, 1000));

		Conveyor c56 = add(new Conveyor("C56", new Point(178, 630), 240, 560, 240, 690, 344, 690));
		Conveyor c57 = add(new Conveyor("C57", new Point(484, 630), 344, 690, 448, 690, 448, 560));
		Conveyor c58 = add(new Conveyor("C58", new Point(334, 524), 240, 560, 448, 560));
		Conveyor c59 = add(new Conveyor("C59", new Point(488, 524), 448, 560, 560, 560));
		Conveyor c60 = add(new Conveyor("C60", new Point(178, 840), 240, 900, 240, 770, 344, 770));
		Conveyor c61 = add(new Conveyor("C61", new Point(484, 805), 344, 770, 448, 770, 448, 900));
		Conveyor c62 = add(new Conveyor("C62", new Point(330, 945), 240, 900, 448, 900));
		Conveyor c63 = add(new Conveyor("C63", new Point(488, 945), 448, 900, 560, 900));

		Conveyor c64 = add(new Conveyor("C64", new Point(1448, 524), 1408, 560, 1520, 560));
		Conveyor c65 = add(new Conveyor("C65", new Point(1468, 705), 1520, 560, 1520, 690, 1624, 690));
		Conveyor c66 = add(new Conveyor("C66", new Point(1764, 640), 1624, 690, 1728, 690, 1728, 560));
		Conveyor c67 = add(new Conveyor("C67", new Point(1610, 524), 1520, 560, 1728, 560));
		Conveyor c68 = add(new Conveyor("C68", new Point(1448, 945), 1408, 900, 1520, 900));
		Conveyor c69 = add(new Conveyor("C69", new Point(1468, 865), 1520, 900, 1520, 770, 1624, 770));
		Conveyor c70 = add(new Conveyor("C70", new Point(1764, 805), 1624, 770, 1728, 770, 1728, 900));
		Conveyor c71 = add(new Conveyor("C71", new Point(1610, 945), 1520, 900, 1728, 900));

		// zona de shipping: change -> DP15 -> DP14 -> OUT1 (sus) / OUT2 (jos)
		// OUT1 iese in sus spre IP9, OUT2 iese in jos spre C13 (simetric)
		Conveyor c75 = add(new Conveyor("C75", new Point(2000, 945), 1900, 900, 2100, 900, 2100, 800)); // change ->
																										// DP15 (pe jos,
																										// apoi in sus)
		Conveyor c82 = add(new Conveyor("C82", new Point(2200, 765), 2100, 800, 2300, 800)); // DP15 -> DP14
		Conveyor c77 = add(new Conveyor("C77", new Point(2240, 750), 2300, 800, 2300, 700, 2475, 700)); // DP14 -> OUT1
		Conveyor c78 = add(new Conveyor("C78", new Point(2240, 850), 2300, 800, 2300, 900, 2475, 900)); // DP14 -> OUT2
		Conveyor c79 = add(new Conveyor("C79", new Point(2686, 750), 2475, 700, 2650, 700, 2650, 800)); // OUT1 -> IP14
																										// (cartoane,
																										// mai tarziu)
		Conveyor c80 = add(new Conveyor("C80", new Point(2686, 850), 2475, 900, 2650, 900, 2650, 800)); // OUT2 -> IP14
																										// (cartoane,
																										// mai tarziu)
		Conveyor c84 = add(new Conveyor("C84", new Point(2836, 960), 2650, 800, 2800, 800, 2800, 1120, 2000, 1120)); // IP14
																														// ->
																														// GP1
		// (goale, sus)
		Conveyor c86 = add(new Conveyor("C86", new Point(2100, 1045), 2475, 900, 2475, 1000, 1753, 1000)); // OUT2 ->
																											// C13
																											// (goale,
																											// jos)

		// linia de gate-uri: GP1 (x 1600) .. GP10 (x 430), din 130 in 130
		Conveyor c36 = add(new Conveyor("C36", new Point(1915, 1165), 2000, 1120, 1830, 1120));
		Conveyor c37 = add(new Conveyor("C37", new Point(1745, 1165), 1830, 1120, 1660, 1120));
		Conveyor c38 = add(new Conveyor("C38", new Point(1575, 1165), 1660, 1120, 1490, 1120));
		Conveyor c44 = add(new Conveyor("C44", new Point(1405, 1165), 1490, 1120, 1320, 1120));
		Conveyor c45 = add(new Conveyor("C45", new Point(1235, 1165), 1320, 1120, 1150, 1120));
		Conveyor c46 = add(new Conveyor("C46", new Point(1065, 1165), 1150, 1120, 980, 1120));
		Conveyor c47 = add(new Conveyor("C47", new Point(895, 1165), 980, 1120, 810, 1120));
		Conveyor c48 = add(new Conveyor("C48", new Point(725, 1165), 810, 1120, 640, 1120));
		Conveyor c49 = add(new Conveyor("C49", new Point(555, 1165), 640, 1120, 470, 1120));

		// benzile in jos spre gate-uri
		Conveyor c39 = add(new Conveyor("C39", new Point(1950, 1280), 2000, 1120, 2000, 1440));
		Conveyor c40 = add(new Conveyor("C40", new Point(1780, 1280), 1830, 1120, 1830, 1440));
		Conveyor c41 = add(new Conveyor("C41", new Point(1610, 1280), 1660, 1120, 1660, 1440));
		Conveyor c42 = add(new Conveyor("C42", new Point(1440, 1280), 1490, 1120, 1490, 1440));
		Conveyor c50 = add(new Conveyor("C50", new Point(1270, 1280), 1320, 1120, 1320, 1440));
		Conveyor c51 = add(new Conveyor("C51", new Point(1100, 1280), 1150, 1120, 1150, 1440));
		Conveyor c52 = add(new Conveyor("C52", new Point(930, 1280), 980, 1120, 980, 1440));
		Conveyor c53 = add(new Conveyor("C53", new Point(760, 1280), 810, 1120, 810, 1440));
		Conveyor c54 = add(new Conveyor("C54", new Point(590, 1280), 640, 1120, 640, 1440));
		Conveyor c55 = add(new Conveyor("C55", new Point(420, 1280), 470, 1120, 470, 1440));

		Conveyor c72 = add(new Conveyor("C72", new Point(1840, 855), 1900, 900, 1900, 800)); // DP16 -> QC
		Conveyor c73 = add(new Conveyor("C73", new Point(2000, 785), 1900, 800, 2100, 800)); // QC -> DP15
		// C85 se adauga inaintea lui C74: banda laterala se deseneaza peste ea si se
		// vede legatura
		Conveyor c85 = add(new Conveyor("C85", new Point(1802, 610), 2475, 700, 2475, 560, 1728, 560)); // OUT1 -> IP12
																										// (sus, prin
																										// dreptul QC)
		Conveyor c74 = add(new Conveyor("C74", new Point(1840, 690), 1900, 800, 1900, 585)); // QC -> sus pe C85
		Conveyor c91 = add(new Conveyor("C91", new Point(2135, 680), 2100, 800, 2100, 585)); // DP15 -> sus pe C85

		InfoPoint ip1 = add(new InfoPoint(Constants.IP1, 560, 300, true));
		InfoPoint ip2 = add(new InfoPoint(Constants.IP2, 768, 560));
		InfoPoint ip3 = add(new InfoPoint(Constants.IP3, 1728, 300));
		InfoPoint ip4 = add(new InfoPoint(Constants.IP4, 768, 900, true));
		InfoPoint ip5 = add(new InfoPoint(Constants.IP5, 1088, 560));
		InfoPoint ip6 = add(new InfoPoint(Constants.IP6, 1088, 900, true));
		InfoPoint ip7 = add(new InfoPoint(Constants.IP7, 1408, 560));
		InfoPoint ip10 = add(new InfoPoint(Constants.IP10, 448, 560));
		InfoPoint ip11 = add(new InfoPoint(Constants.IP11, 448, 900, true));
		InfoPoint ip12 = add(new InfoPoint(Constants.IP12, 1728, 560));
		// DP22: 0 = C90 in sus spre IP3 (default), 1 = C89 spre TPT2 in Decanting Zone
		// (deocamdata doar desenat)
		DecisionPoint dp22 = add(new DecisionPoint(Constants.DP22, 1728, 430));
		// TPT2: tote-ul gol sta aici cat se face decanting in el, apoi e mutat pe TPS2
		// si pleaca de acolo pe banda
		StationPoint tpt2 = add(new StationPoint(Constants.TPT2, 1900, 430, true));
		InfoPoint ip13 = add(new InfoPoint(Constants.IP13, 1408, 900, true));
		InfoPoint ip14 = add(new InfoPoint(Constants.IP14, 2650, 800, true));

		// EMPTY: 0 = C12 pe bucla de jos (default), 1 = C87 spre EMPTY_TOTES (prea
		// multe tote-uri goale pe banda)
		DecisionPoint e = add(new DecisionPoint(Constants.EMPTY, 120, 900));

		TargetTransportPoint emptyTotes = add(new TargetTransportPoint(Constants.EMPTY_TOTES, -120, 700, true));
		// de aici serverul scoate tote-uri goale pe banda cand sunt prea putine (GET pe
		// coada lui TPS3)

		SourceTransportPoint tps3 = add(
				new SourceTransportPoint(Constants.TPS3, MfsMessages.EMPTY_TOTES_REQUEST_QUEUE, -120, 560, true));

		DecisionPoint dp1 = add(new DecisionPoint(Constants.DP1, 560, 560));
		DecisionPoint dp2 = add(new DecisionPoint(Constants.DP2, 768, 300, true));
		DecisionPoint dp3 = add(new DecisionPoint(Constants.DP3, 120, 560));
		DecisionPoint dp4 = add(new DecisionPoint(Constants.DP4, 560, 900, true));
		DecisionPoint dp5 = add(new DecisionPoint(Constants.DP5, 880, 560));
		DecisionPoint dp6 = add(new DecisionPoint(Constants.DP6, 880, 900, true));
		DecisionPoint dp7 = add(new DecisionPoint(Constants.DP7, 1200, 560));
		DecisionPoint dp8 = add(new DecisionPoint(Constants.DP8, 1200, 900, true));
		DecisionPoint dp9 = add(new DecisionPoint(Constants.DP9, 1728, 900, true));
		DecisionPoint dp10 = add(new DecisionPoint(Constants.DP10, 240, 560));
		DecisionPoint dp11 = add(new DecisionPoint(Constants.DP11, 240, 900, true));
		DecisionPoint dp12 = add(new DecisionPoint(Constants.DP12, 1520, 560));
		DecisionPoint dp13 = add(new DecisionPoint(Constants.DP13, 1520, 900, true));
		DecisionPoint dp14 = add(new DecisionPoint(Constants.DP14, 2300, 800, true));
		DecisionPoint dp16 = add(new DecisionPoint(Constants.DP16, 1900, 900, true));
		DecisionPoint dp15 = add(new DecisionPoint(Constants.DP15, 2100, 800));
		StationPoint out1 = add(new StationPoint(Constants.OUT1, 2475, 700));
		StationPoint out2 = add(new StationPoint(Constants.OUT2, 2475, 900, true));
		DecisionPoint gp1 = add(new DecisionPoint(Constants.GP1, 2000, 1120));
		DecisionPoint gp2 = add(new DecisionPoint(Constants.GP2, 1830, 1120));
		DecisionPoint gp3 = add(new DecisionPoint(Constants.GP3, 1660, 1120));
		DecisionPoint gp4 = add(new DecisionPoint(Constants.GP4, 1490, 1120));
		DecisionPoint gp5 = add(new DecisionPoint(Constants.GP5, 1320, 1120));
		DecisionPoint gp6 = add(new DecisionPoint(Constants.GP6, 1150, 1120));
		DecisionPoint gp7 = add(new DecisionPoint(Constants.GP7, 980, 1120));
		DecisionPoint gp8 = add(new DecisionPoint(Constants.GP8, 810, 1120));
		DecisionPoint gp9 = add(new DecisionPoint(Constants.GP9, 640, 1120));
		DecisionPoint gp10 = add(new DecisionPoint(Constants.GP10, 470, 1120));

		SourceTransportPoint tps1 = add(new SourceTransportPoint(Constants.TPS1, MfsMessages.REQUEST_QUEUE, 560, 130));
		SourceTransportPoint tps2 = add(
				new SourceTransportPoint(Constants.TPS2, MfsMessages.DECANTING_REQUEST_QUEUE, 1900, 300));

		TargetTransportPoint tpt1 = add(new TargetTransportPoint(Constants.TPT1, 768, 130));

		StationPoint ptts1 = add(new StationPoint(Constants.PTTS1, 344, 690));
		StationPoint pttt1 = add(new StationPoint(Constants.PTTT1, 344, 770));
		StationPoint ptts2 = add(new StationPoint(Constants.PTTS2, 664, 690));
		StationPoint pttt2 = add(new StationPoint(Constants.PTTT2, 664, 770));
		StationPoint ptts3 = add(new StationPoint(Constants.PTTS3, 984, 690));
		StationPoint pttt3 = add(new StationPoint(Constants.PTTT3, 984, 770));
		StationPoint ptts4 = add(new StationPoint(Constants.PTTS4, 1304, 690));
		StationPoint pttt4 = add(new StationPoint(Constants.PTTT4, 1304, 770));
		StationPoint ptts5 = add(new StationPoint(Constants.PTTS5, 1624, 690));
		StationPoint pttt5 = add(new StationPoint(Constants.PTTT5, 1624, 770));
		StationPoint qc = add(new StationPoint(Constants.QC, 1900, 800));
		GatePoint gate1 = add(new GatePoint(Constants.CONVEYOR_GATES.get(0), 2000, 1440, true));
		GatePoint gate2 = add(new GatePoint(Constants.CONVEYOR_GATES.get(1), 1830, 1440, true));
		GatePoint gate3 = add(new GatePoint(Constants.CONVEYOR_GATES.get(2), 1660, 1440, true));
		GatePoint gate4 = add(new GatePoint(Constants.CONVEYOR_GATES.get(3), 1490, 1440, true));
		GatePoint gate5 = add(new GatePoint(Constants.CONVEYOR_GATES.get(4), 1320, 1440, true));
		GatePoint gate6 = add(new GatePoint(Constants.CONVEYOR_GATES.get(5), 1150, 1440, true));
		GatePoint gate7 = add(new GatePoint(Constants.CONVEYOR_GATES.get(6), 980, 1440, true));
		GatePoint gate8 = add(new GatePoint(Constants.CONVEYOR_GATES.get(7), 810, 1440, true));
		GatePoint gate9 = add(new GatePoint(Constants.CONVEYOR_GATES.get(8), 640, 1440, true));
		GatePoint gate10 = add(new GatePoint(Constants.CONVEYOR_GATES.get(9), 470, 1440, true));

		c6.getSource().add(tps1);
		ip1.getSource().add(c6);
		ip1.getSource().add(c4);

		c1.getSource().add(ip1);
		dp3.getSource().add(c1);
		dp3.getSource().add(c88); // tote-urile goale din Empty Totes Zone intra in DP3, care decide sus sau jos
		c10.getSource().add(dp3);
		dp10.getSource().add(c10);
		zone(dp10, c56, ptts1, c57, c58, ip10);
		c59.getSource().add(ip10);
		dp1.getSource().add(c59);

		// DP3: 0 = C10 spre DP1 (default), 1 = C11 spre EMPTY
		dp3.getTarget().add(c10);
		dp3.getTarget().add(c11);

		// DP1: 0 = C7 spre PTTS2 (default), 1 = C2 spre IP2 (bucla)
		zone(dp1, c7, ptts2, c8, c2, ip2);

		c19.getSource().add(ip2);
		dp5.getSource().add(c19);
		zone(dp5, c20, ptts3, c21, c22, ip5);
		c23.getSource().add(ip5);
		dp7.getSource().add(c23);
		zone(dp7, c24, ptts4, c25, c26, ip7);
		c64.getSource().add(ip7);
		dp12.getSource().add(c64);
		zone(dp12, c65, ptts5, c66, c67, ip12);

		c3.getSource().add(ip12);
		// IP3 pe C03: primeste de pe C03 (bucla) si de pe C14 (decanting)
		dp22.getSource().add(c3);
		dp22.getTarget().add(c90);
		dp22.getTarget().add(c89);
		c90.getSource().add(dp22);
		c89.getSource().add(dp22);
		tpt2.getSource().add(c89);
		ip3.getSource().add(c90);
		ip3.getSource().add(c14);
		c14.getSource().add(tps2);
		c15.getSource().add(ip3);
		dp2.getSource().add(c15);

		// DP2: 0 = C5 spre TPT1 (default), 1 = C4 spre IP1 (bucla)
		dp2.getTarget().add(c5);
		dp2.getTarget().add(c4);

		c4.getSource().add(dp2);
		c5.getSource().add(dp2);

		tpt1.getSource().add(c5);

		// c43.getSource().add(out);

		c11.getSource().add(dp3);
		e.getSource().add(c11);
		e.getSource().add(c13);
		e.getTarget().add(c12);
		e.getTarget().add(c87);
		c12.getSource().add(e);
		c87.getSource().add(e);
		emptyTotes.getSource().add(c87);
		c88.getSource().add(tps3);

		dp11.getSource().add(c12);
		zone(dp11, c60, pttt1, c61, c62, ip11);
		c63.getSource().add(ip11);
		dp4.getSource().add(c63);
		zone(dp4, c16, pttt2, c17, c18, ip4);
		c27.getSource().add(ip4);
		dp6.getSource().add(c27);
		zone(dp6, c28, pttt3, c29, c30, ip6);
		c31.getSource().add(ip6);
		dp8.getSource().add(c31);
		zone(dp8, c32, pttt4, c33, c34, ip13);
		c68.getSource().add(ip13);
		dp13.getSource().add(c68);
		zone(dp13, c69, pttt5, c70, c71, dp9);
		// IP8: 0 = C09 spre OUT (default), 1 = C13 spre EMPTY (tote-uri goale)
		dp9.getTarget().add(c9);
		dp9.getTarget().add(c13);
		c9.getSource().add(dp9);
		c13.getSource().add(dp9);
		// C43 (de la OUT) intra din lateral in C13, in coltul de sub IP8
		// c13.joinFromSide(c43, 1728, 1000);

		c9.getTarget().add(dp16);
		dp16.getSource().add(c9);
		dp16.getTarget().add(c75);
		dp16.getTarget().add(c72);
		c72.getSource().add(dp16);
		c72.getTarget().add(qc);
		qc.getSource().add(c72);
		qc.getTarget().add(c73);
		qc.getTarget().add(c74);
		c73.getSource().add(qc);
		c74.getSource().add(qc);
		c85.joinFromSide(c74, 1900, 560); // QC -> sus (marfa lipsa)
		c85.getTarget().add(ip12);
		ip12.getSource().add(c85);

		// linia de gate-uri: C35 -> GP1 -> C36 -> GP2 -> ... -> GP10
		// gp1.getSource().add(c35);
		// linia de gate-uri: C84 -> GP1 -> C36 -> GP2 -> ... -> GP10
		c36.getSource().add(gp1);
		gp2.getSource().add(c36);
		c37.getSource().add(gp2);
		gp3.getSource().add(c37);
		c38.getSource().add(gp3);
		gp4.getSource().add(c38);
		c44.getSource().add(gp4);
		gp5.getSource().add(c44);
		c45.getSource().add(gp5);
		gp6.getSource().add(c45);
		c46.getSource().add(gp6);
		gp7.getSource().add(c46);
		c47.getSource().add(gp7);
		gp8.getSource().add(c47);
		c48.getSource().add(gp8);
		gp9.getSource().add(c48);
		c49.getSource().add(gp9);
		gp10.getSource().add(c49);

		// GP: 0 = continua pe linie, 1 = coboara la gate; GP10 are doar banda in jos
		gp1.getTarget().add(c36);
		gp1.getTarget().add(c39);
		gp2.getTarget().add(c37);
		gp2.getTarget().add(c40);
		gp3.getTarget().add(c38);
		gp3.getTarget().add(c41);
		gp4.getTarget().add(c44);
		gp4.getTarget().add(c42);
		gp5.getTarget().add(c45);
		gp5.getTarget().add(c50);
		gp6.getTarget().add(c46);
		gp6.getTarget().add(c51);
		gp7.getTarget().add(c47);
		gp7.getTarget().add(c52);
		gp8.getTarget().add(c48);
		gp8.getTarget().add(c53);
		gp9.getTarget().add(c49);
		gp9.getTarget().add(c54);
		gp10.getTarget().add(c55);

		c39.getSource().add(gp1);
		c40.getSource().add(gp2);
		c41.getSource().add(gp3);
		c42.getSource().add(gp4);
		c50.getSource().add(gp5);
		c51.getSource().add(gp6);
		c52.getSource().add(gp7);
		c53.getSource().add(gp8);
		c54.getSource().add(gp9);
		c55.getSource().add(gp10);

		gate1.getSource().add(c39);
		gate2.getSource().add(c40);
		gate3.getSource().add(c41);
		gate4.getSource().add(c42);
		gate5.getSource().add(c50);
		gate6.getSource().add(c51);
		gate7.getSource().add(c52);
		gate8.getSource().add(c53);
		gate9.getSource().add(c54);
		gate10.getSource().add(c55);

		// de la change (partea lui Mihai) spre zona de shipping
		c75.getSource().add(dp16);
		dp15.getSource().add(c73); // din QC
		dp15.getSource().add(c75); // din DP16, direct spre shipping
		dp15.getTarget().add(c82); // 0 = dreapta spre DP14 / shipping
		dp15.getTarget().add(c91); // 1 = C91 sus pe C85
		c82.getSource().add(dp15);
		c91.getSource().add(dp15);
		c85.joinFromSide(c91, 2100, 560);
		dp14.getSource().add(c82);

		// DP14: 0 = C77 spre OUT1 (sus, default), 1 = C78 spre OUT2 (jos)
		dp14.getTarget().add(c77);
		dp14.getTarget().add(c78);
		c77.getSource().add(dp14);
		c78.getSource().add(dp14);
		out1.getSource().add(c77);
		out2.getSource().add(c78);

		// OUT1 -> sus spre IP9, OUT2 -> jos in C13 (tote-uri goale, simetric)
		c85.getSource().add(out1); // OUT1 urca pe C85
		c86.getSource().add(out2);
		c13.joinFromSide(c86, 1728, 1000);

		// IP14 -> C84 spre gate-uri; C79/C80 (de la OUT1/OUT2) raman pentru cartoane,
		// cand le cream la OUT
		ip14.getSource().add(c79);
		ip14.getSource().add(c80);

		c84.getSource().add(ip14);
		gp1.getSource().add(c84);

		if (args.length > 0) {
			if ("--new".equals(args[0])) {
				try {
					Files.deleteIfExists(SNAPSHOT);
				} catch (IOException e1) {
					log.error("snapshot not deleted {}", e1.toString());
				}
			} else if ("--skipsave".equals(args[0])) {
				skipSave = true;
			}
		} else {
			restore();
		}
		entities.forEach(Entity::start);
	}

	private void zone(DecisionPoint dp, Conveyor in, StationPoint station, Conveyor out, Conveyor bypass,
			ServerPoint ip) {
		dp.getTarget().add(in);
		dp.getTarget().add(bypass);
		in.getSource().add(dp);
		bypass.getSource().add(dp);
		station.getSource().add(in);
		out.getSource().add(station);
		ip.getSource().add(out);
		ip.getSource().add(bypass);
	}

	public String getJSON() {
		List<String> items = new ArrayList<>();
		for (int i = 0; i < entities.size(); i++) {
			items.add(entities.get(i).toJSON(i));
		}
		return "[\n" + String.join(",\n", items) + "\n]";
	}

	public List<Entity> getEntities() {
		return entities;
	}
}