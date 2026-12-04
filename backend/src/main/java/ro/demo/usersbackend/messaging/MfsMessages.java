package ro.demo.usersbackend.messaging;

import java.util.List;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

public final class MfsMessages {
	// server -> simulator
	public static final String REQUEST_QUEUE = "MFS_REQUEST";
	// simulator -> server
	public static final String RESPONSE_QUEUE = "MFS_RESPONSE";

	// frontend -> simulator
	public static final String FRONTEND_REQUEST_QUEUE = "MFS_REQUEST_FRONTEND";
	// simulator -> frontend
	public static final String FRONTEND_RESPONSE_QUEUE = "MFS_RESPONSE_FRONTEND";
	// server -> simulator, doar pentru intrarea de la decanting (TPS2)
	public static final String DECANTING_REQUEST_QUEUE = "MFS_REQUEST_DECANTING";
	// server -> simulator, doar pentru intrarea din Empty Totes Zone (TPS3)
	public static final String EMPTY_TOTES_REQUEST_QUEUE = "MFS_REQUEST_EMPTY_TOTES";
	// simulator -> server, butonul Setup; raspunsul vine pe coada temporara din
	// JMSReplyTo
	public static final String SETUP_REQUEST_QUEUE = "MFS_SETUP_REQUEST";
	public static final String LOAD_UNIT_INFO_REQUEST_QUEUE = "MFS_LOAD_UNIT_INFO_REQUEST";

	private static final ObjectMapper MAPPER = new ObjectMapper();

	private MfsMessages() {
	}

	// de ex
	// {"type":"GET","transportOrderId":1,"loadUnit":"00001","loadUnitType":"TOTE","location":"HBW010010101"}
	public record Get(String type, Long transportOrderId, String loadUnit, String loadUnitType, String location) {
	}

	// de ex {"type":"ACK_GET","transportOrderId":1,"loadUnit":"00001"}
	public record AckGet(String type, Long transportOrderId, String loadUnit) {
	}

	// de ex {"type":"ARRIVED","point":"IP1","loadUnit":"00001"}
	public record Arrived(String type, String point, String loadUnit) {
	}

	// de ex
	// {"type":"ARRIVED","point":"IP1","loadUnit":"00001","loadUnitType":"TOTE"}
	public record Created(String type, String point, String loadUnit, String loadUnitType) {
	}

	// de ex {"point":"DP4","loadUnit":"000002","loadUnitType":"TOTE"}
	public record SetupLoadUnit(String point, String loadUnit, String loadUnitType) {
	}

	public record LoadUnitInfo(String loadUnit, String loadUnitType, String orderId, List<LoadUnitInfoItem> items) {
	}

	public record LoadUnitInfoItem(String article, String packaging, int quantity, int piecesPerBox, String orderId) {
	}

	public static String toJson(Object message) {
		try {
			return MAPPER.writeValueAsString(message);
		} catch (JsonProcessingException e) {
			throw new IllegalStateException("cannot write the message: " + e.getMessage(), e);
		}
	}

	public static <T> T fromJson(String json, Class<T> type) {
		try {
			return MAPPER.readValue(json, type);
		} catch (JsonProcessingException e) {
			throw new IllegalArgumentException("cannot read the message " + json + ": " + e.getMessage(), e);
		}
	}
}