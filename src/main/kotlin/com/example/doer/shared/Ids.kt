package com.example.doer.shared

import com.fasterxml.uuid.Generators
import java.util.UUID

/**
 * ADR-0016 / Q-0030: личности записей (PK) — uuidv7, генерируются приложением.
 * JUG timeBasedEpochGenerator монотонен в пределах процесса (счётчик в случайных
 * битах внутри миллисекунды, RFC 9562). Единственное легальное DB-генерируемое
 * число в схеме — ledger.commit_seq, и оно не является id.
 */
object Ids {
    private val generator = Generators.timeBasedEpochGenerator()

    fun newId(): UUID = generator.generate()
}
