package ro.demo.usersbackend.dto;

public record SimStationResponse(SimToteResponse source, SimToteResponse target, String orderId, String consolidation,
		String takenBy) {
}