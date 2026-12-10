package com.lautarorisso.eCommerce_api.mapper;

import com.lautarorisso.eCommerce_api.dto.request.CreateProductRequest;
import com.lautarorisso.eCommerce_api.dto.response.ProductDto;
import com.lautarorisso.eCommerce_api.model.ProductEntity;
import java.math.BigDecimal;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-12-10T01:14:05+0000",
    comments = "version: 1.6.3, compiler: javac, environment: Java 21.0.13.1 (Eclipse Adoptium)"
)
@Component
public class ProductMapperImpl implements ProductMapper {

    @Override
    public ProductDto toDto(ProductEntity product) {
        if ( product == null ) {
            return null;
        }

        Long id = null;
        String name = null;
        String description = null;
        BigDecimal unitPrice = null;
        Integer stock = null;
        Integer reservedStock = null;
        Integer soldStock = null;
        String imageUrl = null;

        id = product.getId();
        name = product.getName();
        description = product.getDescription();
        unitPrice = product.getUnitPrice();
        stock = product.getStock();
        reservedStock = product.getReservedStock();
        soldStock = product.getSoldStock();
        imageUrl = product.getImageUrl();

        Long categoryId = product.getCategory() != null ? product.getCategory().getId() : null;
        String categoryName = product.getCategory() != null ? product.getCategory().getName() : null;

        ProductDto productDto = new ProductDto( id, name, description, unitPrice, stock, reservedStock, soldStock, categoryId, categoryName, imageUrl );

        return productDto;
    }

    @Override
    public ProductEntity toEntity(CreateProductRequest request) {
        if ( request == null ) {
            return null;
        }

        String name = null;
        String description = null;
        BigDecimal unitPrice = null;
        Integer stock = null;

        name = request.name();
        description = request.description();
        unitPrice = request.unitPrice();
        stock = request.stock();

        ProductEntity productEntity = new ProductEntity( name, description, unitPrice, stock );

        return productEntity;
    }
}
