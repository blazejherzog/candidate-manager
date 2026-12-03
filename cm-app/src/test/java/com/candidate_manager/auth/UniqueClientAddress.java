package com.candidate_manager.auth;

import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.concurrent.atomic.AtomicInteger;

public final class UniqueClientAddress {

    private static final AtomicInteger NEXT_HOST_NUMBER = new AtomicInteger(1);
    private static final int OCTET_MASK = 0xFF;

    private UniqueClientAddress() {
    }

    public static String next() {
        int hostNumber = NEXT_HOST_NUMBER.getAndIncrement();
        return "10.%d.%d.%d".formatted(
                (hostNumber >> 16) & OCTET_MASK, (hostNumber >> 8) & OCTET_MASK, hostNumber & OCTET_MASK);
    }

    public static RequestPostProcessor fromUniqueClientAddress() {
        return fromClientAddress(next());
    }

    public static RequestPostProcessor fromClientAddress(String clientAddress) {
        return request -> {
            request.setRemoteAddr(clientAddress);
            return request;
        };
    }
}
