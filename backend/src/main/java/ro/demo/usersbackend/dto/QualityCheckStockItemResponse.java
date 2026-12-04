package ro.demo.usersbackend.dto;

public record QualityCheckStockItemResponse(Long stockItemId, String articleDescription, int quantity,
		String packagingTypeName,
		String retrievalOrderId) {
}
