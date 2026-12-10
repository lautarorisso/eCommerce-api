package com.lautarorisso.eCommerce_api.mapper;

import com.lautarorisso.eCommerce_api.dto.response.CartItemDto;
import com.lautarorisso.eCommerce_api.model.CartItemEntity;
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
public class CartItemMapperImpl implements CartItemMapper {

    @Override
    public CartItemDto toDto(CartItemEntity item) {
        if ( item == null ) {
            return null;
        }

        Long productId = null;
        String productName = null;
        Long id = null;
        Integer quantity = null;
        BigDecimal unitPrice = null;
        BigDecimal subtotal = null;

        productId = itemProductId( item );
        productName = itemProductName( item );
        id = item.getId();
        quantity = item.getQuantity();
        unitPrice = item.getUnitPrice();
        subtotal = item.getSubtotal();

        CartItemDto cartItemDto = new CartItemDto( id, productId, productName, quantity, unitPrice, subtotal );

        return cartItemDto;
    }

    private Long itemProductId(CartItemEntity cartItemEntity) {
        ProductEntity product = cartItemEntity.getProduct();
        if ( product == null ) {
            return null;
        }
        return product.getId();
    }

    private String itemProductName(CartItemEntity cartItemEntity) {
        ProductEntity product = cartItemEntity.getProduct();
        if ( product == null ) {
            return null;
        }
        return product.getName();
    }
}
