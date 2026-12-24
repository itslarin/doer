package com.example.doer.ledger

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * ADR-0018 / REQ-LEDGER-006: произвольное число одновременно открытых счетов.
 * Финальная схема после миграции счетов не содержит глобального ограничения
 * «один genesis на систему» и singleton-якоря: уникальность genesis — только
 * в разрезе account_id, строк-якорей столько же, сколько счетов.
 */
class AccountsSchemaTest {

    private val accountsSql: String =
        javaClass.getResourceAsStream("/db/changelog/ledger/2026-12-18-accounts.sql")
            ?.bufferedReader()?.use { it.readText() }
            ?: error("нет db/changelog/ledger/2026-12-18-accounts.sql")

    private val master: String =
        javaClass.getResourceAsStream("/db/changelog/db.changelog-master.yaml")
            ?.bufferedReader()?.use { it.readText() }
            ?: error("нет db/changelog/db.changelog-master.yaml")

    @Test
    fun `глобальный уникальный индекс genesis удалён, genesis уникален по счёту`() {
        assertTrue(
            Regex("""DROP\s+INDEX\s+ux_ledger_event_envelope_opened\s*;""").containsMatchIn(accountsSql),
            "старый глобальный индекс genesis не удаляется",
        )
        assertTrue(
            Regex(
                """CREATE\s+UNIQUE\s+INDEX\s+ux_ledger_event_envelope_opened_per_account\s+""" +
                    """ON\s+ledger_event\s*\(\s*account_id\s*\)\s*WHERE\s+event_type\s*=\s*'ENVELOPE_OPENED'""",
                RegexOption.IGNORE_CASE,
            ).containsMatchIn(accountsSql),
            "нет частичного уникального индекса genesis по account_id",
        )
    }

    @Test
    fun `нет singleton-якоря и глобального ограничения на число счетов`() {
        assertFalse(
            accountsSql.contains("ck_ledger_envelope_anchor_singleton"),
            "в схеме остался singleton-якорь",
        )
        assertTrue(
            Regex("""CREATE\s+TABLE\s+ledger_envelope_anchor\s*\(\s*account_id\s+UUID\s+NOT\s+NULL\s*,""",
                RegexOption.IGNORE_CASE).containsMatchIn(accountsSql),
            "якорь должен быть строкой на счёт (PK по account_id)",
        )
        assertTrue(
            Regex("""CONSTRAINT\s+pk_ledger_envelope_anchor\s+PRIMARY\s+KEY\s*\(\s*account_id\s*\)""",
                RegexOption.IGNORE_CASE).containsMatchIn(accountsSql),
            "PK якоря должен быть account_id",
        )
        val accountTable = Regex("""CREATE\s+TABLE\s+account\s*\((.*?)\);""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(accountsSql)?.groupValues?.get(1)
            ?: error("нет CREATE TABLE account")
        assertTrue(
            accountTable.contains("pk_account PRIMARY KEY (id)"),
            "таблица account должна иметь PK id без уникального ограничения-одиночки",
        )
    }

    @Test
    fun `миграция счетов применяется после init-ledger`() {
        val initIdx = master.indexOf("2026-12-14-init-ledger.sql")
        val accountsIdx = master.indexOf("2026-12-18-accounts.sql")
        assertTrue(initIdx >= 0 && accountsIdx > initIdx, "порядок миграций в master нарушен")
    }
}
