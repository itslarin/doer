package com.example.doer.control.application

import com.example.doer.control.AccountConfigStore
import com.example.doer.control.AccountConfigVersion
import com.example.doer.control.AccountMembership
import com.example.doer.control.AccountOpenAuthority
import com.example.doer.control.AccountOpening
import com.example.doer.control.AccountOperation
import com.example.doer.control.ConfigKind
import com.example.doer.control.ControlReject
import com.example.doer.control.ControlResult
import com.example.doer.control.ControlStore
import com.example.doer.control.OpenedAccount
import com.example.doer.control.Role
import com.example.doer.control.TransactionRunner
import com.example.doer.control.User
import com.example.doer.control.domain.AccountOpeningRules
import com.example.doer.control.domain.ConfigChange
import com.example.doer.control.domain.ConfigChangeClassifier
import com.example.doer.control.domain.OpeningDecision
import com.example.doer.ledger.LedgerPort
import com.example.doer.risk.RiskConstitution
import com.example.doer.risk.RiskConstitutionJson
import com.example.doer.shared.AccountId
import com.example.doer.shared.ClockPort
import com.example.doer.shared.Ids
import com.example.doer.shared.LedgerEvent
import com.example.doer.shared.Money
import com.example.doer.shared.OpeningId
import com.example.doer.shared.UserId
import java.time.Duration

/**
 * Граница CAP-CONTROL: роли/членство и холодное открытие счёта (ADR-0022,
 * ADR-0023, ADR-0026).
 *
 * Все изменяющие операции проверяют права до записи и при отказе не оставляют
 * побочных эффектов. Открытие счёта — явная cold-операция: отдельного рабочего
 * входа для открытия счёта нет (детектор холодного состояния ждёт Q-0011).
 * Количественных барьеров открытия нет (ADR-0026): проверяется только право
 * `ACCOUNT_OPEN`. Открытие атомарно создаёт `account` + якорь + genesis
 * `EnvelopeOpened` + членство `OWNER` + запись журнала открытий; отказ не создаёт ничего.
 */
class ControlService(
    private val store: ControlStore,
    private val ledger: LedgerPort,
    private val clock: ClockPort,
    private val openAuthority: AccountOpenAuthority,
    private val transactions: TransactionRunner,
    private val configStore: AccountConfigStore,
    private val controlChangeDelay: Duration? = null,
) {
    init {
        require(controlChangeDelay == null || controlChangeDelay > Duration.ZERO) {
            "controlChangeDelay должен быть положительным"
        }
    }
    fun createUser(userId: UserId): User =
        transactions.inTransaction { store.createUser(userId) }

    fun findUser(userId: UserId): User? = store.findUser(userId)

    fun memberships(accountId: AccountId): List<AccountMembership> = store.memberships(accountId)

    fun membership(accountId: AccountId, userId: UserId): AccountMembership? =
        store.membership(accountId, userId)

    /** Проверка роли на границе до выполнения операции; отказ не меняет состояние. */
    fun authorize(
        actorId: UserId,
        accountId: AccountId,
        operation: AccountOperation,
    ): ControlResult<Unit> {
        val code = denial(actorId, accountId, operation)
        return if (code == null) {
            ControlResult.Ok(Unit)
        } else {
            ControlResult.Rejected(code, "роль не допускает $operation для счёта ${accountId.value}")
        }
    }

    /** Владелец назначает `WORK`/`VIEW` только своего счёта; второй `OWNER` отклоняется. */
    fun grantMembership(
        actorId: UserId,
        accountId: AccountId,
        targetUserId: UserId,
        role: Role,
    ): ControlResult<AccountMembership> = transactions.inTransaction {
        denial(actorId, accountId, AccountOperation.MANAGE_MEMBERSHIP)?.let { code ->
            return@inTransaction ControlResult.Rejected(
                code,
                "назначать членство может только владелец счёта ${accountId.value}",
            )
        }
        if (role == Role.OWNER) {
            return@inTransaction ControlResult.Rejected(
                ControlReject.SECOND_OWNER,
                "у счёта ${accountId.value} уже есть владелец",
            )
        }
        if (store.findUser(targetUserId) == null) {
            return@inTransaction ControlResult.Rejected(
                ControlReject.USER_NOT_FOUND,
                "пользователь ${targetUserId.value} не существует",
            )
        }
        val existing = store.membership(accountId, targetUserId)
        if (existing != null) {
            if (existing.role == role) {
                return@inTransaction ControlResult.Ok(existing)
            }
            return@inTransaction ControlResult.Rejected(
                ControlReject.ALREADY_MEMBER,
                "пользователь ${targetUserId.value} уже имеет роль ${existing.role} в счёте ${accountId.value}",
            )
        }
        val membership = AccountMembership(accountId, targetUserId, role)
        store.insertMembership(membership)
        ControlResult.Ok(membership)
    }

    /** Владелец отзывает `WORK`/`VIEW` только своего счёта; владельца отозвать нельзя. */
    fun revokeMembership(
        actorId: UserId,
        accountId: AccountId,
        targetUserId: UserId,
    ): ControlResult<AccountMembership> = transactions.inTransaction {
        denial(actorId, accountId, AccountOperation.MANAGE_MEMBERSHIP)?.let { code ->
            return@inTransaction ControlResult.Rejected(
                code,
                "отзывать членство может только владелец счёта ${accountId.value}",
            )
        }
        val target = store.membership(accountId, targetUserId)
            ?: return@inTransaction ControlResult.Rejected(
                ControlReject.MEMBERSHIP_NOT_FOUND,
                "у пользователя ${targetUserId.value} нет членства в счёте ${accountId.value}",
            )
        if (target.role == Role.OWNER) {
            return@inTransaction ControlResult.Rejected(
                ControlReject.OWNER_CANNOT_BE_REVOKED,
                "владелец счёта ${accountId.value} не отзывается",
            )
        }
        store.deleteMembership(accountId, targetUserId)
        ControlResult.Ok(target)
    }

    /**
     * Холодная операция изменения конфигурации счёта (REQ-CONTROL-001/002,
     * ADR-0004, ADR-0027). `RISK_CONSTITUTION` классифицируется по лимитам
     * (`ConfigChangeClassifier`): ужесточение мгновенно (и отменяет ожидающие
     * ослабления), ослабление — с задержкой; смешанное/несравнимое —
     * `MIXED_CONFIG_CHANGE`. Остальные виды всегда отложены (потенциальное
     * ослабление). Без `control_change_delay` отложенная операция отклоняется
     * `CONTROL_DELAY_NOT_CONFIGURED` (fail closed, `Q-0041`). Отказ не пишет версий.
     */
    fun configureAccount(
        actorId: UserId,
        accountId: AccountId,
        kind: ConfigKind,
        version: String,
        payload: String,
    ): ControlResult<AccountConfigVersion> = transactions.inTransaction {
        denial(actorId, accountId, AccountOperation.CONFIGURE)?.let { code ->
            return@inTransaction ControlResult.Rejected(
                code,
                "менять конфигурацию может только WORK/OWNER счёта ${accountId.value}",
            )
        }
        require(version.isNotBlank()) { "версия конфигурации не может быть пустой" }
        require(payload.isNotBlank()) { "payload конфигурации не может быть пустым" }
        val now = clock.now()
        val immediate = when (kind) {
            ConfigKind.RISK_CONSTITUTION -> {
                val next = decodeConstitution(accountId, version, payload)
                val active = configStore.activeAt(accountId, kind, now)
                val previous = active?.let { decodeConstitution(accountId, it.version, it.payload) }
                when (ConfigChangeClassifier.classifyRiskConstitution(previous, next)) {
                    ConfigChange.TIGHTENING -> true
                    ConfigChange.LOOSENING -> false
                    ConfigChange.MIXED -> return@inTransaction ControlResult.Rejected(
                        ControlReject.MIXED_CONFIG_CHANGE,
                        "изменение конституции счёта ${accountId.value} смешивает ужесточение и ослабление",
                    )
                }
            }

            ConfigKind.STRATEGY, ConfigKind.STAKING_POLICY, ConfigKind.DETECTOR -> false
        }
        val effectiveAt = if (immediate) {
            now
        } else {
            val delay = controlChangeDelay ?: return@inTransaction ControlResult.Rejected(
                ControlReject.CONTROL_DELAY_NOT_CONFIGURED,
                "control_change_delay не задан: отложенная операция отклонена (fail closed)",
            )
            now.plus(delay)
        }
        if (immediate) {
            configStore.cancelPending(accountId, now)
        }
        val stored = AccountConfigVersion(
            accountId = accountId,
            kind = kind,
            version = version,
            payload = payload,
            createdAt = now,
            effectiveAt = effectiveAt,
        )
        configStore.append(stored)
        ControlResult.Ok(stored)
    }

    private fun decodeConstitution(accountId: AccountId, version: String, payload: String): RiskConstitution {
        val decoded = RiskConstitutionJson.decode(payload)
        require(decoded.accountId == accountId) {
            "payload конституции относится к счёту ${decoded.accountId.value}, а не ${accountId.value}"
        }
        require(decoded.version == version) {
            "версия в payload (${decoded.version}) не совпадает с версией операции ($version)"
        }
        return decoded
    }

    /**
     * Холодное открытие счёта с правом `ACCOUNT_OPEN` (ADR-0026: без количественных
     * барьеров и без задержки после останова). Владелец указывается явно и получает
     * `OWNER`; инициатор членства не получает (ADR-0022).
     */
    fun openAccount(
        actorId: UserId,
        ownerId: UserId,
        genesisAmount: Money,
    ): ControlResult<OpenedAccount> {
        require(genesisAmount.isPositive) { "genesisAmount должен быть положительным" }
        return transactions.inTransaction {
            val decision = AccountOpeningRules.check(
                hasOpenRight = openAuthority.canOpen(actorId),
                linkedStops = store.accountStopsFor(setOf(actorId, ownerId)),
            )
            if (decision is OpeningDecision.Rejected) {
                return@inTransaction ControlResult.Rejected(decision.code, decision.detail)
            }
            if (store.findUser(actorId) == null) {
                return@inTransaction ControlResult.Rejected(
                    ControlReject.USER_NOT_FOUND,
                    "инициатор ${actorId.value} не существует",
                )
            }
            if (store.findUser(ownerId) == null) {
                return@inTransaction ControlResult.Rejected(
                    ControlReject.USER_NOT_FOUND,
                    "владелец ${ownerId.value} не существует",
                )
            }
            val now = clock.now()
            val relatedStopped = (decision as OpeningDecision.Allowed).relatedStoppedAccountId

            val accountId = AccountId(Ids.newId().toString())
            val opening = AccountOpening(
                openingId = OpeningId(Ids.newId().toString()),
                accountId = accountId,
                actorId = actorId,
                ownerId = ownerId,
                openedAt = now,
                genesisAmount = genesisAmount,
                relatedStoppedAccountId = relatedStopped,
            )
            store.insertAccount(accountId)
            store.insertAnchor(accountId)
            ledger.append(LedgerEvent.EnvelopeOpened(now, accountId, genesisAmount))
            store.insertMembership(AccountMembership(accountId, ownerId, Role.OWNER))
            store.appendOpening(opening)
            ControlResult.Ok(OpenedAccount(accountId, opening))
        }
    }

    private fun denial(
        actorId: UserId,
        accountId: AccountId,
        operation: AccountOperation,
    ): ControlReject? {
        val membership = store.membership(accountId, actorId) ?: return ControlReject.ACCESS_DENIED
        return if (membership.role in allowedRoles(operation)) null else ControlReject.ACCESS_DENIED
    }

    private fun allowedRoles(operation: AccountOperation): Set<Role> = when (operation) {
        AccountOperation.READ -> setOf(Role.OWNER, Role.WORK, Role.VIEW)
        AccountOperation.CONFIGURE, AccountOperation.STOP_START -> setOf(Role.OWNER, Role.WORK)
        AccountOperation.MANAGE_MEMBERSHIP -> setOf(Role.OWNER)
    }
}
