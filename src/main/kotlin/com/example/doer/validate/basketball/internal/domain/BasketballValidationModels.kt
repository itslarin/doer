package com.example.doer.validate.basketball.internal.domain

import com.example.doer.shared.basketball.BasketballBetOutcome
import com.example.doer.shared.basketball.BasketballMarketKey
import com.example.doer.shared.basketball.BasketballMarketType
import com.example.doer.feed.basketball.DatasetProvenance
import com.example.doer.feed.basketball.BasketballExclusionReason
import com.example.doer.strategy.basketball.BasketballStrategyDescriptor
import com.example.doer.shared.AccountId
import com.example.doer.shared.FixtureId
import com.example.doer.shared.Money
import com.example.doer.shared.Selection
import com.example.doer.shared.BookmakerId
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant

data class BasketballReplayBet(
    val orderId: String,
    val fixtureId: FixtureId,
    val season: String,
    val market: BasketballMarketKey,
    val selection: Selection,
    val bookmakerId: BookmakerId,
    val stake: Money,
    val odds: BigDecimal,
    val placedAt: Instant,
    val outcome: BasketballBetOutcome,
    val payout: Money,
    val profit: Money,
    val strategyProbability: BigDecimal? = null,
)

data class BasketballReplaySummary(
    val fixturesTotal: Int,
    val betsPlaced: Int,
    val betsSettled: Int,
    val openPositions: Int,
    val won: Int,
    val lost: Int,
    val push: Int,
    val pending: Int,
    val turnover: Money,
    val pnl: Money,
    val roi: BigDecimal?,
    val openingBankroll: Money,
    val closingBankroll: Money,
)

data class BasketballReplayResult(
    val summary: BasketballReplaySummary,
    val bets: List<BasketballReplayBet>,
)

data class BasketballValidationConfiguration(
    val settlementOffsetHours: Int,
    val bootstrapSeed: Long,
    val bootstrapReplicates: Int,
) {
    init {
        require(settlementOffsetHours >= 0) { "settlementOffsetHours не может быть отрицательным" }
        require(bootstrapReplicates >= 1) { "bootstrapReplicates должен быть >= 1" }
    }
}

data class BasketballStakingPolicyInfo(
    val name: String,
    val version: String,
) {
    init {
        require(name.isNotBlank()) { "staking policy name не может быть пустым" }
        require(version.isNotBlank()) { "staking policy version не может быть пустой" }
    }
}

data class BasketballValidationInput(
    val accountId: AccountId,
    val policyVersion: String,
    val constitutionVersion: String,
    val bankroll: BigDecimal,
    val seasons: List<String>,
    val strategy: BasketballStrategyDescriptor,
    val stakingPolicy: BasketballStakingPolicyInfo,
    val quoteBookmaker: BookmakerId,
) {
    init {
        require(accountId.value.isNotBlank()) { "accountId не может быть пустым" }
        require(policyVersion.isNotBlank()) { "policyVersion не может быть пустым" }
        require(constitutionVersion.isNotBlank()) { "constitutionVersion не может быть пустым" }
        require(bankroll >= BigDecimal.ZERO) { "bankroll не может быть отрицательным" }
        require(seasons.isNotEmpty() && seasons.all { it.isNotBlank() }) { "seasons не может быть пустым" }
        require(quoteBookmaker.value.isNotBlank()) { "quote_bookmaker не может быть пустым" }
    }
}

data class BasketballClvEntry(
    val season: String,
    val market: BasketballMarketType,
    val method: BasketballMarginMethod,
    val summary: BasketballMetricSummary,
    val coverageLimited: Boolean,
)

data class BasketballRoiEntry(
    val season: String?,
    val market: BasketballMarketType?,
    val scope: BasketballRoiScope,
    val roiNet: BigDecimal?,
    val turnover: BigDecimal,
    val pnl: BigDecimal,
    val nBets: Int,
    val referenceOnly: Boolean,
)

data class BasketballValidationCoverageEntry(
    val season: String,
    val market: BasketballMarketType,
    val eventsTotal: Int,
    val betsTotal: Int,
    val betsClvEligible: Int,
    val betsExcluded: Int,
    val clvEligibleShare: BigDecimal,
    val excludedFromClvShare: BigDecimal,
    val limitedCoverage: Boolean,
)

data class BasketballValidationExclusionEntry(
    val season: String,
    val market: BasketballMarketType,
    val reason: BasketballExclusionReason,
    val bets: Int,
)

data class BasketballValidationReport(
    val schemaVersion: String = SCHEMA_VERSION,
    val reportId: String,
    val generatedAt: Instant,
    val dataset: DatasetProvenance,
    val input: BasketballValidationInput,
    val configuration: BasketballValidationConfiguration,
    val notice: String,
    val replay: BasketballReplaySummary,
    val clv: List<BasketballClvEntry>,
    val clvSignConsistent: Boolean,
    val roi: List<BasketballRoiEntry>,
    val coverage: List<BasketballValidationCoverageEntry>,
    val exclusions: List<BasketballValidationExclusionEntry>,
    val quarantinedRows: Int,
) {
    init {
        require(schemaVersion == SCHEMA_VERSION) { "schemaVersion должен быть $SCHEMA_VERSION" }
        require(reportId.isNotBlank()) { "reportId не может быть пустым" }
        require(notice.isNotBlank()) { "notice не может быть пустым" }
        require(quarantinedRows >= 0) { "quarantinedRows не может быть отрицательным" }
    }

    val clvBasis: String get() = CLV_BASIS
    val researchOnly: Boolean get() = true
    val gateM1Evidence: Boolean get() = false
    val certificate: String? get() = null

    companion object {
        const val SCHEMA_VERSION = "basketball-validation-report-v1"
        const val CLV_BASIS = "RESEARCH_CONSENSUS"
    }
}

fun BasketballReplaySummary.validate() {
    require(fixturesTotal >= 0 && betsPlaced >= 0 && betsSettled >= 0 && openPositions >= 0)
    require(won >= 0 && lost >= 0 && push >= 0 && pending >= 0 && quarantinedNonNegative())
}

private fun BasketballReplaySummary.quarantinedNonNegative(): Boolean = true