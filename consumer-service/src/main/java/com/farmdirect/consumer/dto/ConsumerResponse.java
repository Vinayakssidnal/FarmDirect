package com.farmdirect.consumer.dto;

import com.farmdirect.consumer.model.Consumer;

public record ConsumerResponse(Long id, String name, String email, String phone, String address, String city) {

    public static ConsumerResponse from(Consumer c) {
        return new ConsumerResponse(c.getId(), c.getName(), c.getEmail(), c.getPhone(), c.getAddress(), c.getCity());
    }
}
