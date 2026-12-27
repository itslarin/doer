# feed Specification

## ADDED Requirements

### Requirement: REQ-FEED-012 Pinnacle closing OU 2.5 из CSV архива
Нормативность: MUST.
В схеме `AVG_2019_PLUS` колонки `PC>2.5`/`PC<2.5` нормализуются в
`PINNACLE`/`OU_2_5`/`CLOSING` (`OVER`/`UNDER`, `asOf = kickoff`); полная пара
помечает рынок `OU_2_5` как `clvEligible`, отсутствие пары пропускается,
неполная или невалидная пара помещается в карантин; `parserVersion` —
`feed-csv-v2`. Источник: `ADR-0046`, `Q-0049`, `RES-01`, `REQ-FEED-002`,
`REQ-FEED-006`, `REQ-FEED-007`.

#### Scenario: Нормализация Pinnacle closing OU 2.5
- **WHEN** строка схемы `AVG_2019_PLUS` содержит `PC>2.5` и `PC<2.5` с
  коэффициентами > 1 и overround 1.0–1.25
- **THEN** создаются две котировки `PINNACLE`/`OU_2_5`/`CLOSING` с временем
  `asOf = kickoff` и `asOfKnown = true`
- **AND** рынок `OU_2_5` этой строки помечен `clvEligible = true`

#### Scenario: Пустые и невалидные значения
- **WHEN** обе ячейки `PC` пусты
- **THEN** группа Pinnacle closing OU пропускается, а строка остаётся принятой
- **AND** при неполной паре, коэффициенте ≤ 1 или overround вне 1.0–1.25
  строка помещается в карантин с соответствующей причиной

#### Scenario: Частичные колонки и совместимость
- **WHEN** в заголовке есть только одна из колонок `PC>2.5`/`PC<2.5`
- **THEN** схема отклоняется как неполный Pinnacle closing
- **AND** существующие схемы без `PC`-колонок и Pinnacle closing X1X2
  продолжают разбираться без изменений
