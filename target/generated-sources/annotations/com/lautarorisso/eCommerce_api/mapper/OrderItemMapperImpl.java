package com.lautarorisso.eCommerce_api.mapper;

import com.lautarorisso.eCommerce_api.dto.response.OrderItemDto;
import com.lautarorisso.eCommerce_api.model.OrderItemEntity;
import java.math.BigDecimal;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-12-10T01:14:05+0000",
    comments = "version: 1.6.3, compiler: javac, environment: Java 21.0.13.1 (Eclipse Adoptium)"
)
@Component
public class OrderItemMapperImpl implements OrderItemMapper {

    @Override
    public OrderItemDto toDto(OrderItemEntity item) {
        if ( item == null ) {
            return null;
        }

        Long productId = null;
        String productName = null;
        Integer quantity = null;
        BigDecimal unitPrice = null;
        BigDecimal subtotal = null;

        productId = item.getProductId();
        productName = item.getProductName();
        quantity = item.getQuantity();
        unitPrice = item.getUnitPrice();
        subtotal = item.getSubtotal();

        OrderItemDto orderItemDto = new OrderItemDto( productId, productName, quantity, unitPrice, subtotal );

        return orderItemDto;
    }
}
