# ledger Specification

## ADDED Requirements

### Requirement: REQ-LEDGER-008 Канонический MarketKey в событиях ledger
Нормативность: MUST.
`OrderPlaced` (`LegIntent`) хранит рынок каноническим `MarketKey`: `LedgerEventCodec` кодирует строку `<sport>:<family>:<period>[:<params>]` в `leg.market` payload и декодирует с проверкой грамматики; `*` в ключе ноги запрещён, legacy enum не поддерживается. `LedgerFold`/`PositionSettled` не меняются.
Источник: `ADR-0047` (п. 8, 10), `Q-0053`, `REQ-LEDGER-004`,
`REQ-LEDGER-007`.

#### Scenario: Round-trip ключей футбола и баскетбола
- **WHEN** `OrderPlaced` с `leg.market` `football:1x2:ft` или `basketball:totals:ft:220.5` сериализуется в строку ledger и декодируется
- **THEN** payload содержит каноническую строку ключа в `leg.market`
- **AND** декодированное событие совпадает с исходным

#### Scenario: Невалидный ключ отклоняется
- **WHEN** payload `ORDER_PLACED` содержит `1X2`, `basketball:spread:ft:*` или строку вне грамматики `MarketKey`
- **THEN** декодирование завершается ошибкой
- **AND** значение не подменяется допустимым рынком

#### Scenario: Свёртка и push не меняются
- **WHEN** в ledger записан `PositionSettled(payout=stake, profit=0)`
- **THEN** свёртка возвращает ставку и не считает позицию убытком
- **AND** формат и семантика остальных событий ledger не зависят от вида спорта