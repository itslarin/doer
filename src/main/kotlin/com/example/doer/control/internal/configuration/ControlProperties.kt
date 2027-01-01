package com.example.doer.control.internal.configuration

import org.springframework.boot.context.properties.ConfigurationProperties

/**
 * Bootstrap-конфигурация CAP-CONTROL: список пользователей с глобальным правом
 * `ACCOUNT_OPEN` (назначается вне доменной модели, ADR-0022). Пустой список — fail closed.
 */
@ConfigurationProperties(prefix = "doer.control")
data class ControlProperties(
    val accountOpenUserIds: List<String> = emptyList(),
    /** Длительность задержки ослабления/старта в секундах (Q-0041); null — fail closed. */
    val controlChangeDelaySeconds: Long? = null,
)
