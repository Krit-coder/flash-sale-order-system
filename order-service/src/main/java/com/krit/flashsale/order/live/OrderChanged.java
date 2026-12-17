package com.krit.flashsale.order.live;

import com.krit.flashsale.order.dto.OrderResponse;

/** Spring application event: "this order's state changed". Not a Kafka event. */
public record OrderChanged(OrderResponse order) {}