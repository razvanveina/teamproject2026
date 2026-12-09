package ro.demo.usersbackend.sim;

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
		new SimConfig(this).build();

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
