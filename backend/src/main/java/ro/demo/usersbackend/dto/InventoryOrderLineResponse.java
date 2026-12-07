package ro.demo.usersbackend.dto;

import java.util.List;

import ro.demo.usersbackend.entity.InventoryOrderLine;

public record InventoryOrderLineResponse(Long id, Long locationId, Long loadUnitId, String loadUnitBarcode,
		String loadUnitType, String locationName, String status, List<ScannedInventoryItemRequest> items) {
	public static InventoryOrderLineResponse from(InventoryOrderLine line, List<ScannedInventoryItemRequest> items) {
		Long loadUnitId = line.getLoadUnit() == null ? null : line.getLoadUnit().getId();
		Long locationId = line.getLocation() == null ? null : (long) line.getLocation().getId();
		String locationName = line.getLocationName() != null ? line.getLocationName()
				: line.getLocation() == null ? null : line.getLocation().getName();
		return new InventoryOrderLineResponse(line.getId(), locationId, loadUnitId, line.getLoadUnitBarcode(),
				line.getLoadUnitType(), locationName, line.getStatus().name(), items);
	}
}
