package com.lautarorisso.eCommerce_api.dto.response;

import java.math.BigDecimal;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Product information")
public record ProductDto(
    @Schema(description = "Product ID", example = "1")
    Long id,

    @Schema(description = "Product name", example = "Wireless Mouse")
    String name,

    @Schema(description = "Product description", example = "Ergonomic wireless mouse with USB receiver")
    String description,

    @Schema(description = "Unit price", example = "29.99")
    BigDecimal unitPrice,

    @Schema(description = "Available stock: can be sold right now", example = "100")
    Integer stock,

    @Schema(description = "Stock set aside by unpaid orders", example = "2")
    Integer reservedStock,

    @Schema(description = "Stock already sold (payment confirmed)", example = "8")
    Integer soldStock,

    @Schema(description = "Category ID", example = "1")
    Long categoryId,

    @Schema(description = "Category name", example = "Electronics")
    String categoryName,

    @Schema(description = "Product image URL, if any", example = "/img/products/mouse.svg")
    String imageUrl) {
}
