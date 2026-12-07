package ro.demo.usersbackend.dto;

import java.time.LocalDateTime;
import java.util.List;

import ro.demo.usersbackend.entity.InventoryOrder;

public record InventoryOrderResponse(Long id, String code, LocalDateTime createdAt, LocalDateTime finishedAt,
		String status, List<InventoryOrderLineResponse> lines) {
	public static InventoryOrderResponse from(InventoryOrder order, List<InventoryOrderLineResponse> lines) {
		return new InventoryOrderResponse(order.getId(), order.getCode(), order.getCreatedAt(), order.getFinishedAt(),
				order.getStatus().name(), lines);
	}
}
