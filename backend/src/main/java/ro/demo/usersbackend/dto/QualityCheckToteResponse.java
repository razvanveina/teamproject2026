package ro.demo.usersbackend.dto;

import java.util.List;

public record QualityCheckToteResponse(String barcode, List<QualityCheckStockItemResponse> stockItems) {
}
