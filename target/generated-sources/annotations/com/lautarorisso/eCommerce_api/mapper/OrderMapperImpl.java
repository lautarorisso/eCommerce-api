package com.lautarorisso.eCommerce_api.mapper;

import com.lautarorisso.eCommerce_api.dto.response.OrderDto;
import com.lautarorisso.eCommerce_api.dto.response.OrderItemDto;
import com.lautarorisso.eCommerce_api.enums.OrderStatus;
import com.lautarorisso.eCommerce_api.enums.PaymentMethod;
import com.lautarorisso.eCommerce_api.enums.ReturnReason;
import com.lautarorisso.eCommerce_api.model.OrderEntity;
import com.lautarorisso.eCommerce_api.model.OrderItemEntity;
import com.lautarorisso.eCommerce_api.model.UserEntity;
import java.math.BigDecimal;
import java.time.Instant;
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
public class OrderMapperImpl implements OrderMapper {

    @Autowired
    private OrderItemMapper orderItemMapper;

    @Override
    public OrderDto toDto(OrderEntity order) {
        if ( order == null ) {
            return null;
        }

        Long userId = null;
        Long id = null;
        List<OrderItemDto> items = null;
        BigDecimal totalPrice = null;
        OrderStatus status = null;
        Instant createdAt = null;
        PaymentMethod paymentMethod = null;
        Instant reservationExpiresAt = null;
        String paymentStatus = null;
        String shippingAddress = null;
        String trackingNumber = null;
        Instant paidAt = null;
        Instant shippedAt = null;
        Instant deliveredAt = null;
        ReturnReason returnReason = null;
        String returnComment = null;
        Instant returnRequestedAt = null;
        String returnTrackingNumber = null;
        String returnRejectionReason = null;
        Instant returnedAt = null;

        userId = orderUserId( order );
        id = order.getId();
        items = orderItemEntityListToOrderItemDtoList( order.getItems() );
        totalPrice = order.getTotalPrice();
        status = order.getStatus();
        createdAt = toInstant( order.getCreatedAt() );
        paymentMethod = order.getPaymentMethod();
        reservationExpiresAt = toInstant( order.getReservationExpiresAt() );
        paymentStatus = order.getPaymentStatus();
        shippingAddress = order.getShippingAddress();
        trackingNumber = order.getTrackingNumber();
        paidAt = toInstant( order.getPaidAt() );
        shippedAt = toInstant( order.getShippedAt() );
        deliveredAt = toInstant( order.getDeliveredAt() );
        returnReason = order.getReturnReason();
        returnComment = order.getReturnComment();
        returnRequestedAt = toInstant( order.getReturnRequestedAt() );
        returnTrackingNumber = order.getReturnTrackingNumber();
        returnRejectionReason = order.getReturnRejectionReason();
        returnedAt = toInstant( order.getReturnedAt() );

        Long reservationSecondsLeft = secondsLeft(order);

        OrderDto orderDto = new OrderDto( id, items, totalPrice, status, createdAt, userId, paymentMethod, reservationExpiresAt, reservationSecondsLeft, paymentStatus, shippingAddress, trackingNumber, paidAt, shippedAt, deliveredAt, returnReason, returnComment, returnRequestedAt, returnTrackingNumber, returnRejectionReason, returnedAt );

        return orderDto;
    }

    private Long orderUserId(OrderEntity orderEntity) {
        UserEntity user = orderEntity.getUser();
        if ( user == null ) {
            return null;
        }
        return user.getId();
    }

    protected List<OrderItemDto> orderItemEntityListToOrderItemDtoList(List<OrderItemEntity> list) {
        if ( list == null ) {
            return null;
        }

        List<OrderItemDto> list1 = new ArrayList<OrderItemDto>( list.size() );
        for ( OrderItemEntity orderItemEntity : list ) {
            list1.add( orderItemMapper.toDto( orderItemEntity ) );
        }

        return list1;
    }
}
