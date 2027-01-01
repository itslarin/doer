package com.example.doer.control.internal.configuration

import com.example.doer.control.ControlStore
import com.example.doer.control.AccountConfigStore
import com.example.doer.control.TransactionRunner
import com.example.doer.control.AccountOpenAuthority
import com.example.doer.control.internal.application.ControlService
import com.example.doer.ledger.LedgerPort
import com.example.doer.risk.RiskConstitutionStore
import com.example.doer.shared.ClockPort
import com.example.doer.staking.StakingPolicyConfigStore
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.time.Duration
import java.time.Instant

/** Проводка CAP-CONTROL: bootstrap-право открытия, транзакции и cold-сервис. */
@Configuration
class ControlConfiguration {
    @Bean
    fun accountOpenAuthority(properties: ControlProperties): AccountOpenAuthority =
        AccountOpenAuthority { userId -> userId.value in properties.accountOpenUserIds }

    @Bean
    fun controlTransactionRunner(transactionManager: PlatformTransactionManager): TransactionRunner =
        object : TransactionRunner {
            private val template = TransactionTemplate(transactionManager)

            override fun <T> inTransaction(block: () -> T): T {
                @Suppress("UNCHECKED_CAST")
                return template.execute { block() } as T
            }
        }

    @Bean
    fun controlClock(): ClockPort = object : ClockPort {
        override fun now(): Instant = Instant.now()
    }

    @Bean
    fun controlService(
        store: ControlStore,
        ledger: LedgerPort,
        clock: ClockPort,
        openAuthority: AccountOpenAuthority,
        transactions: TransactionRunner,
        configStore: AccountConfigStore,
        riskConstitutionStore: RiskConstitutionStore,
        stakingPolicyConfigStore: StakingPolicyConfigStore,
        properties: ControlProperties,
    ): ControlService = ControlService(
        store = store,
        ledger = ledger,
        clock = clock,
        openAuthority = openAuthority,
        transactions = transactions,
        configStore = configStore,
        controlChangeDelay = properties.controlChangeDelaySeconds?.let { Duration.ofSeconds(it) },
        riskConstitutionStore = riskConstitutionStore,
        stakingPolicyConfigStore = stakingPolicyConfigStore,
    )
}
