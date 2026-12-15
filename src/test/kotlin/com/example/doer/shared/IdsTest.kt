package com.example.doer.shared

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.UUID

/**
 * ADR-0016: «монотонный app-side uuidv7» — не слово, а свойство.
 * v7: время в старших битах → естественный порядок UUID = порядок генерации.
 */
class IdsTest {

    @Test
    fun `версия 7 и корректный variant (RFC 9562)`() {
        repeat(1000) {
            val id = Ids.newId()
            assertEquals(7, id.version(), "uuidv7: version bits")
            assertEquals(2, id.variant(), "RFC 9562 variant")
        }
    }

    @Test
    fun `строгая монотонность в пределах процесса`() {
        val ids = Array(10_000) { Ids.newId() }
        for (i in 1 until ids.size) {
            assertTrue(ids[i].compareTo(ids[i - 1]) > 0,
                "нарушен порядок генерации на $i: ${ids[i - 1]} -> ${ids[i]}")
        }
    }
}
