package com.shopflow.inventory.api;

import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import com.shopflow.common.web.servlet.ProblemDetailsExceptionHandler;
import com.shopflow.common.web.servlet.ServletI18nConfiguration;

/** Lỗi thành application/problem+json có code và correlationId (6.5, 6.7); ngôn ngữ theo Accept-Language (6.9). */
@Configuration(proxyBeanMethods = false)
@Import({ProblemDetailsExceptionHandler.class, ServletI18nConfiguration.class})
public class ApiConfiguration {
}
