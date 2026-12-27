# risk Specification

## ADDED Requirements

### Requirement: REQ-RISK-004 Спортивно-нейтральный MarketKey в риск-контуре
Нормативность: MUST.
`MarketKey` — общий ключ `<sport>:<family>:<period>[:<params>]`. `LegIntent.market`, `RiskConstitution.allowedMarkets`, `Stratum.market`, `PolicyCertificate` используют `MarketKey`. `allowed_markets` допускает ключ или wildcard `*` в `params`; гейт сравнивает структурно, `*` в ключе ноги запрещён; legacy enum отклоняется; семантику проверяет спортивный модуль.
Источник: `ADR-0047` (п. 3, 10), `Q-0053`, `REQ-RISK-001`, `REQ-RISK-002`,
`REQ-RISK-003`.

#### Scenario: Футбольная конституция и ключ ноги
- **WHEN** конституция содержит `allowed_markets` `["football:1x2:ft", "football:ou:ft:2.5"]`
- **THEN** гейт допускает `LegIntent.market` `football:1x2:ft` и `football:ou:ft:2.5`
- **AND** отклоняет `football:ou:ft:3.5` с кодом `MARKET_NOT_ALLOWED`

#### Scenario: Wildcard линии для баскетбольного рынка
- **WHEN** конституция счёта содержит `allowed_markets` `["basketball:ml:ft", "basketball:spread:ft:*"]`
- **THEN** гейт допускает `basketball:spread:ft:-3.5` и `basketball:spread:ft:2`
- **AND** отклоняет `basketball:totals:ft:220.5` с кодом `MARKET_NOT_ALLOWED`

#### Scenario: Невалидный или wildcard-ключ в ноге
- **WHEN** `allowed_markets` содержит строку вне канонической грамматики или
  `LegIntent.market` содержит `*`
- **THEN** декодирование конституции или граница спортивного модуля отклоняет ключ
- **AND** гейт не подменяет ключ значением по умолчанию

#### Scenario: Страта и сертификат хранят MarketKey
- **WHEN** `Stratum` или `PolicyCertificate` кодируются и декодируются
- **THEN** `market` сериализуется канонической строкой `MarketKey` и переживает round-trip
- **AND** общий контур не разбирает спортивный смысл ключа; legacy `X1X2`/`OU_2_5` отклоняется