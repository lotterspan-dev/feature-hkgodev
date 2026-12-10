package com.shopflow.order.application;

import java.util.UUID;

/** Người gọi đã xác thực: {@code sub} của JWT và có vai trò ADMIN hay không. */
public record Caller(UUID id, boolean admin) {
}
