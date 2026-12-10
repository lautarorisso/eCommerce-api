package com.lautarorisso.eCommerce_api.mapper;

import com.lautarorisso.eCommerce_api.dto.response.CartDto;
import com.lautarorisso.eCommerce_api.dto.response.CartItemDto;
import com.lautarorisso.eCommerce_api.enums.CartStatus;
import com.lautarorisso.eCommerce_api.model.CartEntity;
import com.lautarorisso.eCommerce_api.model.CartItemEntity;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.processing.Generated;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-12-10T01:14:05+0000",
    comments = "version: 1.6.3, compiler: javac, environment: Java 21.0.13.1 (Eclipse Adoptium)"
)
@Component
public class CartMapperImpl implements CartMapper {

    @Autowired
    private CartItemMapper cartItemMapper;

    @Override
    public CartDto toDto(CartEntity cart) {
        if ( cart == null ) {
            return null;
        }

        Long id = null;
        List<CartItemDto> items = null;
        CartStatus status = null;

        id = cart.getId();
        items = cartItemEntityListToCartItemDtoList( cart.getItems() );
        status = cart.getStatus();

        BigDecimal total = cart.calculateTotal();

        CartDto cartDto = new CartDto( id, items, status, total );

        return cartDto;
    }

    protected List<CartItemDto> cartItemEntityListToCartItemDtoList(List<CartItemEntity> list) {
        if ( list == null ) {
            return null;
        }

        List<CartItemDto> list1 = new ArrayList<CartItemDto>( list.size() );
        for ( CartItemEntity cartItemEntity : list ) {
            list1.add( cartItemMapper.toDto( cartItemEntity ) );
        }

        return list1;
    }
}
