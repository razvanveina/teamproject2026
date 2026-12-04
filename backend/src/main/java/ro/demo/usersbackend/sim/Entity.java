package ro.demo.usersbackend.sim;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReadWriteLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import ro.demo.usersbackend.common.Constants;

public abstract class Entity implements Runnable {
	private static final Logger log = LogManager.getLogger(Entity.class);

	static final ReadWriteLock LOCK = new ReentrantReadWriteLock(true);

	protected String name;
	private List<Entity> source = new ArrayList<>();
	private List<Entity> target = new ArrayList<>();
	private final Map<String, Rectangle> drawnToteShapes = new HashMap<>();
	private static final Set<String> HIGHLIGHTED = ConcurrentHashMap.newKeySet();

	public Entity(String name) {
		this.setName(name);
	}

	public void start() {
		new Thread(this, name).start();
	}

	public EntityState snapshot() {
		return new EntityState(name, new ArrayList<>(getLoadUnits()), null, false);
	}

	public void restore(EntityState state) {
	}

	public String toJSON(int id) {
		List<String> loadUnits = getLoadUnits().stream().map(lu -> "\"" + lu.barcode() + "\"").toList();
		return "{\"id\":" + id + ",\"name\":\"" + name + "\",\"loadUnits\":[" + String.join(",", loadUnits) + "]}";
	}

	public List<SimLoadUnit> getLoadUnits() {
		return List.of();
	}

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public List<Entity> getSource() {
		return source;
	}

	public void setSource(List<Entity> source) {
		this.source = source;
	}

	public List<Entity> getTarget() {
		return target;
	}

	public void setTarget(List<Entity> target) {
		this.target = target;
	}

	public abstract SimLoadUnit getAvailableLU();

	public SimLoadUnit getAvailableLU(Entity asking) {
		return getAvailableLU();
	}

	public boolean addLoadUnit(SimLoadUnit addedLoadUnit, Sim sim) {
		for (Entity entity : sim.getEntities()) {
			if (entity.hasLoadUnit(addedLoadUnit.barcode())) {
				log.error("Cannot make load unit with barcode " + addedLoadUnit.barcode()
						+ " as it is already in the simulator.");
				return false;
			}
		}
		return true;
	}

	public abstract boolean hasLoadUnit(String barcode);

	public abstract boolean removeLoadUnit(String barcode);

	@Override
	public void run() {
		while (true) {
//			for (Entity e : source) {
//
//			}

			try {
				Thread.sleep(1000);
			} catch (InterruptedException e) {
				// TODO Auto-generated catch block
				e.printStackTrace();
			}
		}
	}

	private boolean isCarton(SimLoadUnit loadUnit) {
		return Constants.CARTON_TYPE.equals(loadUnit.type());
	}

	protected void clearDrawnTotes() {
		drawnToteShapes.clear();
	}

	public Optional<String> toteBarcodeAt(Point drawingPoint) {
		return drawnToteShapes.entrySet().stream().filter(entry -> entry.getValue().contains(drawingPoint))
				.map(Map.Entry::getKey).findFirst();
	}

	// starea fiecarui tote, primita de la server (toteState); lipsa = gol
	private static final Map<String, String> TOTE_STATES = new ConcurrentHashMap<>();

	// starile bifate in Highlight; cele debifate se deseneaza neutru
	static {
		HIGHLIGHTED.addAll(
				List.of(Constants.TOTE_SOURCE, Constants.TOTE_EMPTY, Constants.TOTE_PARTIAL, Constants.TOTE_READY));
	}

	public static void setToteState(String barcode, String state) {
		TOTE_STATES.put(barcode, state);
	}

	public static void setHighlighted(String state, boolean on) {
		if (on) {
			HIGHLIGHTED.add(state);
		} else {
			HIGHLIGHTED.remove(state);
		}
	}

	public static Color colorOfState(String state) {
		return switch (state) {
		case Constants.TOTE_EMPTY -> Constants.TOTE_EMPTY_COLOR;
		case Constants.TOTE_PARTIAL -> Constants.TOTE_PARTIAL_COLOR;
		case Constants.TOTE_READY -> Constants.TOTE_READY_COLOR;
		default -> Constants.TOTE_COLOR;
		};
	}

	private Color colorOf(SimLoadUnit loadUnit) {
		if (isCarton(loadUnit)) {
			return Constants.CARTON_COLOR;
		}
		String state = TOTE_STATES.getOrDefault(loadUnit.barcode(), Constants.TOTE_EMPTY);
		return HIGHLIGHTED.contains(state) ? colorOfState(state) : Constants.TOTE_PLAIN_COLOR;
	}

	protected void tote(Graphics2D g, SimLoadUnit loadUnit, double x, double y) {
		if (loadUnit == null) {
			return;
		}
		String barcode = loadUnit.barcode();
		int tx = (int) (x - SimWindow.TOTE / 2.0);
		int ty = (int) (y - SimWindow.TOTE / 2.0);
		drawnToteShapes.put(barcode, new Rectangle(tx, ty, SimWindow.TOTE, SimWindow.TOTE));
		g.setColor(colorOf(loadUnit));
		g.fillRect(tx, ty, SimWindow.TOTE, SimWindow.TOTE);
		g.setColor(Color.BLACK);
		g.setStroke(new BasicStroke(1.75f));
		g.drawRect(tx, ty, SimWindow.TOTE, SimWindow.TOTE);

		float size = SimWindow.NAME.getSize2D();
		g.setFont(SimWindow.NAME);
		while (g.getFontMetrics().stringWidth(barcode) > SimWindow.TOTE - 3 && size > 5f) {
			size -= 0.5f;
			g.setFont(SimWindow.NAME.deriveFont(size));
		}
		int w = g.getFontMetrics().stringWidth(barcode);
		g.drawString(barcode, (int) x - w / 2, (int) y + 3);
	}

	public void clear() {
		restore(new EntityState(name, List.of(), null, false));
	}
}
