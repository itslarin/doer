package com.example.doer.shared

import com.example.doer.shared.football.MatchResult
import com.example.doer.shared.football.Quote

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.reflect.KClass
import kotlin.reflect.full.memberProperties
import kotlin.reflect.full.primaryConstructor

/**
 * ADR-0017: счёт — граница изоляции. Каждое намерение, заявка и событие ledger
 * несут accountId; все ID-поля имеют суффикс Id.
 */
class AccountModelTest {

    private val idTypes: Set<KClass<*>> = setOf(
        AccountId::class, UserId::class, OpeningId::class, VenueId::class, BookmakerId::class,
        FixtureId::class, BundleId::class, OrderId::class,
    )

    private val accountScopedClasses: List<KClass<*>> = buildList {
        add(BundleIntent::class)
        add(OrderRequest::class)
        add(LedgerEvent.EnvelopeOpened::class)
        VenueLedgerEvent::class.sealedSubclasses.forEach(::add)
    }

    @Test
    fun `каждый объект счёта требует accountId типа AccountId`() {
        assertTrue(VenueLedgerEvent::class.sealedSubclasses.isNotEmpty(), "нет VenueLedgerEvent")
        accountScopedClasses.forEach { type ->
            val accountIdParam = type.primaryConstructor?.parameters
                ?.singleOrNull { it.name == "accountId" }
            assertTrue(accountIdParam != null, "${type.simpleName}: нет accountId")
            assertEquals(
                AccountId::class,
                accountIdParam!!.type.classifier,
                "${type.simpleName}: accountId не AccountId",
            )
        }
    }

    @Test
    fun `все ID-поля имеют суффикс Id`() {
        val classes = listOf(
            Quote::class, MatchResult::class, Assessment::class, LegIntent::class,
            BundleIntent::class, OrderRequest::class, OrderHandle::class,
            LedgerEvent.EnvelopeOpened::class,
            com.example.doer.control.AccountMembership::class,
            com.example.doer.control.AccountOpening::class,
            com.example.doer.control.AccountStop::class,
        ) + VenueLedgerEvent::class.sealedSubclasses
        val violations = classes.flatMap { type ->
            type.primaryConstructor?.parameters.orEmpty()
                .filter { it.type.classifier in idTypes }
                .filter { !it.name.orEmpty().endsWith("Id") }
                .map { "${type.simpleName}.${it.name}" }
        }
        assertTrue(violations.isEmpty(), "ID-поля без суффикса Id: $violations")
    }

    @Test
    fun `источник котировки — BookmakerId, не VenueId`() {
        val params = Quote::class.primaryConstructor?.parameters.orEmpty()
        val bookmaker = params.singleOrNull { it.name == "bookmakerId" }
        assertTrue(bookmaker != null, "Quote: нет bookmakerId")
        assertEquals(BookmakerId::class, bookmaker!!.type.classifier, "Quote.bookmakerId не BookmakerId")
        assertTrue(
            params.none { it.type.classifier == VenueId::class },
            "Quote не должен нести VenueId (ADR-0021)",
        )
    }

    @Test
    fun `в словаре событий ledger нет пополнения и переводов между счетами`() {
        val forbidden = LedgerEvent::class.sealedSubclasses.map { it.simpleName.orEmpty() } +
            VenueLedgerEvent::class.sealedSubclasses.map { it.simpleName.orEmpty() }
        assertEquals(
            emptyList<String>(),
            forbidden.filter { name ->
                val lower = name.lowercase()
                "deposit" in lower || "transfer" in lower || "topup" in lower
            },
        )
    }

    @Test
    fun `accountId доступен как свойство события ledger`() {
        val event: LedgerEvent = LedgerEvent.EnvelopeOpened(
            occurredAt = java.time.Instant.EPOCH,
            accountId = AccountId("a-1"),
            amount = Money.of("100"),
        )
        assertEquals(AccountId("a-1"), event.accountId)
        assertEquals(
            AccountId::class,
            LedgerEvent::class.memberProperties.single { it.name == "accountId" }
                .returnType.classifier,
        )
    }
}
