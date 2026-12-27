# validate Specification

## ADDED Requirements

### Requirement: REQ-VALIDATE-014 Спортивно-нейтральные страты валидации
Нормативность: MUST.
`Stratum.market` — общий `MarketKey`; порядок страт — по ключу и лиге. Футбольный слой маппит `X1X2` → `football:1x2:ft`, `OU_2_5` → `football:ou:ft:2.5`; `Strata`/Holm/`GateM1`/`PolicyCertificate` не зависят от вида спорта. `validate-report.schema.json` сериализует `Stratum.market` строкой `MarketKey`; legacy enum не поддерживается; условия Gate M1 не меняются.
Источник: `ADR-0047` (п. 4, 10), `Q-0052`, `Q-0053`,
`REQ-VALIDATE-002`, `REQ-VALIDATE-003`.

#### Scenario: Футбольные страты переводятся в MarketKey
- **WHEN** футбольный отчёт валидации формирует страты `X1X2/EPL` и `OU_2_5/EPL`
- **THEN** страты ключуются `Stratum(MarketKey("football:1x2:ft"), "EPL")` и `Stratum(MarketKey("football:ou:ft:2.5"), "EPL")`
- **AND** порядок страт и Holm детерминированы по ключу и лиге, а не по ordinal вида спорта

#### Scenario: Сертификат несёт MarketKey-страты
- **WHEN** `GateM1` выдаёт `PolicyCertificate` по футбольному out-of-sample отчёту
- **THEN** `admitted_strata` содержит `Stratum` с каноническими `MarketKey`
- **AND** `validate-report.schema.json` принимает эти страты, условия Gate M1 не изменены

#### Scenario: Баскетбольный CLV не даёт сертификат
- **WHEN** сформирован отчёт баскетбольного исследовательского CLV
- **THEN** `GateM1` не вызывается и `PolicyCertificate` не выдаётся
- **AND** Pinnacle-эталон и запрет суррогатов для Gate M1 остаются неизменными