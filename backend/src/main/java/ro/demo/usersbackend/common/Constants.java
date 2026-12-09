package ro.demo.usersbackend.common;

import java.awt.Color;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import ro.demo.usersbackend.entity.RetrievalOrderStatus;
import ro.demo.usersbackend.entity.TransportOrderStatus;

public final class Constants {

	private Constants() {
	}

	// rolul care da acces la tot (Accounts, dialoguri si toate ferestrele)
	public static final String ADMINISTRATION_ROLE = "administration";

	// transit locations
	public static final String IN = "IN";
	public static final String OUT1 = "OUT1";
	public static final String OUT2 = "OUT2";
	public static final List<String> OUT_POINTS = List.of(OUT1, OUT2);
	public static final String DECANTING = "DECANTING";
	public static final String CONVEYOR = "CONVEYOR";
	public static final String PICKING = "PICKING";
	public static final String EMPTY_TOTES = "EMPTY_TOTES";
	public static final String PICKING_AREA = "PICKING_AREA";

	// punctele de pe conveyor
	public static final String IP1 = "IP1";
	public static final String IP2 = "IP2";
	public static final String IP3 = "IP3"; // pe C03, anunta ca tote-ul de la decanting a ajuns pe banda
	public static final String IP4 = "IP4";
	public static final String IP5 = "IP5";
	public static final String IP6 = "IP6";
	public static final String IP7 = "IP7";
	public static final String IP8 = "IP8";
	public static final String IP9 = "IP9";
	public static final String IP10 = "IP10";
	public static final String IP11 = "IP11";
	public static final String IP12 = "IP12";
	public static final String IP13 = "IP13";
	public static final String IP14 = "IP14";
	public static final String IP15 = "IP15";
	public static final String IP16 = "IP16";
	public static final String IP17 = "IP17";
	public static final String IP18 = "IP18";
	public static final String IP19 = "IP19";
	public static final String IP20 = "IP20";
	public static final String IP21 = "IP21";

	public static final String DP1 = "DP1";
	public static final String DP2 = "DP2";
	public static final String DP3 = "DP3";
	public static final String DP4 = "DP4";
	public static final String DP5 = "DP5";
	public static final String DP6 = "DP6";
	public static final String DP7 = "DP7";
	public static final String DP8 = "DP8";
	public static final String DP9 = "DP9";
	public static final String DP10 = "DP10";
	public static final String DP11 = "DP11";
	public static final String DP12 = "DP12";
	public static final String DP13 = "DP13";
	public static final String DP14 = "DP14";
	public static final String DP15 = "DP15";
	public static final String DP16 = "DP16";
	public static final String DP17 = "DP17";
	public static final String DP18 = "DP18";
	public static final String DP19 = "DP19";
	public static final String DP20 = "DP20";
	public static final String DP21 = "DP21";
	public static final String DP22 = "DP22"; // pe C03, spre Decanting Zone (deocamdata doar desenat, merge mereu in
												// sus)

	public static final String TPS1 = "TPS1";
	public static final String TPS2 = "TPS2"; // intrarea pe banda de la decanting
	public static final String TPS3 = "TPS3"; // intrarea pe banda din Empty Totes Zone (tote-uri goale)
	public static final String TPT2 = "TPT2"; // iesirea spre decanting (deocamdata doar desenat)
	public static final String TPT1 = "TPT1";

	public static final String EMPTY = "EMPTY";
	public static final String PTTS1 = "PTTS1";
	public static final String PTTS2 = "PTTS2";
	public static final String PTTS3 = "PTTS3";
	public static final String PTTT1 = "PTTT1";
	public static final String PTTT2 = "PTTT2";
	public static final String PTTT3 = "PTTT3";
	public static final String PTTS4 = "PTTS4";
	public static final String PTTT4 = "PTTT4";
	public static final String PTTS5 = "PTTS5";
	public static final String PTTT5 = "PTTT5";

	public static final String QC = "QC";

	public static final String GP1 = "GP1";
	public static final String GP2 = "GP2";
	public static final String GP3 = "GP3";
	public static final String GP4 = "GP4";
	public static final String GP5 = "GP5";
	public static final String GP6 = "GP6";
	public static final String GP7 = "GP7";
	public static final String GP8 = "GP8";
	public static final String GP9 = "GP9";
	public static final String GP10 = "GP10";

	// banda din fata fiecarui OUT pe care apare cartonul; merge inainte (IP14 ->
	// C84) spre gate-uri
	public static final Map<String, String> CARTON_LINE_BY_OUT = Map.of("OUT1", "C79", "OUT2", "C80");
	public static final String GATE_LINE_START = "C79";

	public static final List<String> PTTS_POINTS = List.of(PTTS1, PTTS2, PTTS3, PTTS4, PTTS5);
	public static final List<String> PTTT_POINTS = List.of(PTTT1, PTTT2, PTTT3, PTTT4, PTTT5);

	public static final List<String> CONVEYOR_POINTS = List.of(TPS1, TPS2, TPS3, TPT1, IP1, IP2, IP3, IP4, IP5, IP6,
			IP7, IP8, IP10, IP11, IP12, IP13, IP14, IP15, IP16, IP17, IP18, IP19, IP20, IP21, DP1, DP2, DP3, DP4, DP5,
			DP6, DP7, DP8, DP9, DP10, DP11, DP12, DP13, DP14, DP15, DP16, DP17, DP18, DP19, DP20, DP21, DP22, EMPTY,
			PTTS1, PTTS2, PTTS3, PTTT1, PTTT2, PTTT3, PTTS4, PTTS5, PTTT4, PTTT5, QC, GP1, GP2, GP3, GP4, GP5, GP6, GP7,
			GP8, GP9, GP10);

	public static final List<String> PICKING_AREA_LOCATIONS = List.of(TPS1, TPS2, TPT1, IP3, DP2, IP1, DP3, DP1, PTTS1,
			PTTS2, PTTS3, IP2, DP5, IP5, DP7, IP7, PTTS4, PTTS5, DP10, IP10, DP12, IP12, DP22);

	public static final int PTTT_LANE_SLOTS = 3;
	// peste atatea tote-uri goale pe banda, EMPTY le trimite pe C87 in EMPTY_TOTES
	// (5 zone x 4 locuri in fata PTTT)
	public static final int MAX_EMPTY_TOTES_ON_CONVEYOR = 20;
	// sub atatea tote-uri goale pe banda, serverul scoate tote-uri goale din
	// EMPTY_TOTES prin TPS3
	public static final int MIN_EMPTY_TOTES_ON_CONVEYOR = 15;
	// cate tote-uri goale sunt in EMPTY_TOTES dupa InitialDataCreator / Clean
	// database
	public static final int EMPTY_TOTES_AT_START = 25;
	public static final int PTTS_LANE_SLOTS = 3;

	// location names
	public static final String PICK_PREFIX = "PICK";
	public static final String PICK_NAME = "PICK%03d%02d"; // x, y
	public static final String HBW_NAME = "HBW%02d%03d%02d%02d"; // aisle, x, y, z
	public static final String GATE_NAME = "GATE%02d";

	public static final List<String> CONVEYOR_GATES = List.of(String.format(GATE_NAME, 1), String.format(GATE_NAME, 2),
			String.format(GATE_NAME, 3), String.format(GATE_NAME, 4), String.format(GATE_NAME, 5),
			String.format(GATE_NAME, 6), String.format(GATE_NAME, 7), String.format(GATE_NAME, 8),
			String.format(GATE_NAME, 9), String.format(GATE_NAME, 10));

	// to care nu sunt finalizate (new sau active)
	public static final List<TransportOrderStatus> OPEN_TRANSPORT_STATUSES = List.of(TransportOrderStatus.NEW,
			TransportOrderStatus.ACTIVE);
	public static final List<RetrievalOrderStatus> FINISHED_RETRIEVAL_STATUSES = List.of(RetrievalOrderStatus.PICKED,
			RetrievalOrderStatus.FINISHED);

	// statiile pe care autoOperator le ocupa
	public static final List<Integer> AUTO_OPERATOR_STATIONS = List.of(/* 1, 2, 3, 4, */ 5);

	// barcode-uri
	public static final String TOTE_SEQUENCE = "TOTE_SEQUENCE";
	public static final String TOTE_BARCODE = "%06d";
	public static final String LOAD_UNIT_SEQUENCE = "LOADUNIT_SEQUENCE";
	public static final String LOAD_UNIT_BARCODE = "%05d";

	// mesaje dintre sv si sim
	public static final String RELEASE = "release";
	public static final String RELEASE_EXIT_SEPARATOR = ":";
	public static final String QC_PASSED_EXIT = "C73";
	public static final String QC_MISSING_ITEMS_EXIT = "C74";
	public static final String HOLD = "Hold";
	public static final String GET_ENTITIES = "getEntities";
	public static final String CREATE_LU = "createLU";
	public static final String CREATED = "Created";
	public static final String DECIDE = "DECIDE"; // mesajul DP-ului din sim, in afara de ARRIVED
	public static final String SETUP = "SETUP";

	// logging
	public static final String LOG_CONFIGURATION_PROPERTY = "log4j2.configurationFile";
	public static final String LOG_CONFIGURATION_FILE = "log4j2-spring.xml";
	public static final String LOG_NAME_PROPERTY = "logName";
	public static final String SIM_LOG_NAME = "sim";
	public static final String AUTO_OPERATOR_USER = "auto";

	public static final int SIM_LAYOUT_MARGIN = 60;
	public static final int SIM_BUTTON_BAR_HEIGHT = 60;

	// timings

	public static final long PTTS_WAIT = 10000;
	public static final long PROCESS_INTERVAL = 2000;
	public static final long DECISION_TIMEOUT = 10000;
	public static final long SETUP_TIMEOUT = 5000; // cat asteapta simulatorul raspunsul serverului la Setup
	public static final long LOAD_UNIT_INFO_TIMEOUT = 5000;
	public static final long HOLD_RETRY_INTERVAL = 3000; // cat de des intreaba un DP pentru un tote oprit
	public static final long INFO_POINT_DWELL = 1000; // cat sta un tote pe un info point
	public static final long TPS1_ACK_DELAY = 2000; // TPS1 confirma GET dupa asta
	public static final long ACK_GET_WAIT = 1000; // cat asteapta sv pentru urmatorul reply
	public static final long REPLIES_TIME_LIMIT = 3000; // cat citeste sv mesajele simulatorului pe o tura
	public static final Duration SIM_PICKING_LOCK = Duration.ofSeconds(30);
	public static final long GATE_DWELL = 2000; // cat sta un carton pe gate inainte sa iasa din sim
	public static final double CONVEYOR_SPEED = 70; // viteza generala a benzilor, pixeli pe secunda
	public static final Double[] CONVEYOR_SPEED_FACTORS = { 0.01, 0.25, 0.5, 1.0, 2.0, 3.0, 5.0, 10.0 };
	public static final int ANCHOR_SIZE = 10;
	public static final int NO_ANCHOR = -1;
	public static final int MIN_ANCHOR_COUNT = 2;
	public static final int TOTE_SPACING = 52; // tote + gap
	public static final int MIN_CONVEYOR_CAPACITY = 1;
	public static final int CONVEYOR_LABEL_OFFSET = 36;
	public static final int TOTE_GAP = 7; // spatiu intre doua cutii pe banda
	public static final long CREATE_LU_RETRY = 500; // cat de des reincearca sim-ul un createLU care n-a incaput
	public static final long CREATE_LU_GIVE_UP = 60000; // dupa cat renunta

	// load unit types din sim
	public static final String TOTE_TYPE = "TOTE";
	public static final String CARTON_TYPE = "CARTON";

	// sim window
	public static final Color TOTE_COLOR = new Color(120, 165, 215);
	public static final Color TOTE_EMPTY_COLOR = new Color(140, 140, 140);
	public static final Color TOTE_PARTIAL_COLOR = new Color(240, 225, 48);
	public static final Color TOTE_READY_COLOR = new Color(110, 190, 110);
	public static final Color TOTE_PLAIN_COLOR = new Color(120, 165, 215);

	// server -> sim: "toteState <barcode> <stare>", sim-ul coloreaza tote-ul
	public static final String TOTE_STATE = "toteState";
	public static final String TOTE_SOURCE = "SOURCE";
	public static final String TOTE_EMPTY = "EMPTY";
	public static final String TOTE_PARTIAL = "PARTIAL";
	public static final String TOTE_READY = "READY";
	public static final Color CARTON_COLOR = new Color(185, 140, 100);
	public static final Color HELD_POINT_COLOR = new Color(255, 225, 110);
	public static final String PICKING_ZONE_LABEL = "Picking Station";
	public static final String DECANTING_ZONE_LABEL = "Decanting Station";
	public static final String EMPTY_TOTES_ZONE_LABEL = "Empty Totes";
	public static final String ADD_LOAD_UNIT = "Add Load Unit";

	// printing
	public static final String PDF_OUTPUT_FOLDER = "prints";
	public static final String PREFIX = "Shipping_Document_";
	public static final String STATUS_MISSING = "MISSING";
	public static final String PDF_EXTENSION = ".pdf";
	public static final String SHIPPING_DOCUMENT_TITLE = "Shipping Document";
	public static final String ORDER_ID_TITLE = "Order ID: ";
	public static final String DESTINATION_TITLE = "Destination: ";
	public static final String ARTICLE_HEADER = "Article";
	public static final String QUANTITY_HEADER = "Quantity";

	// campurile din json-ul etichetei
	public static final String ORDER_ID = "orderId";
	public static final String DESTINATION = "destination";
	public static final String LINES = "lines";
	public static final String ARTICLE = "article";
	public static final String QUANTITY = "quantity";

	// host testing
	public static final String HOST_CONFIG_FILE = "/config.ini";
	public static final String HOST_RECEIVING_FOLDER = "host_receiving_folder";
	public static final String HOST_RETRIEVAL_FOLDER = "host_retrieval_folder";

	public static final String CARTON_SEQUENCE = "CARTON_SEQUENCE";
	public static final String CARTON_BARCODE = "5%05d"; // 500001, 500002, ...
	public static final String CARTON = "carton"; // cheia din datele etichetei
	public static final String CARTON_TITLE = "Carton: ";
	public static final String BOX = "box"; // a cata cutie a orderului e (din datele etichetei)
	public static final String BOXES = "boxes"; // cate cutii are orderul
	public static final String BOX_TITLE = "Box %d of %d";
	public static final String BOX_FILE_SUFFIX = "_box%d"; // Shipping_Document_T0011_box2.pdf

	public static final int TEST_INVENTORY_LINES = 3; // cate locatii are o comanda de inventar de test
	public static final String INVENTORY_ORDER_CODE = "IO-%04d";

	public static final String CONSOLIDATION_PROCESS = "consolidationProcess";
	public static final int CONSOLIDATION_TOTE_PIECES = 20;
}