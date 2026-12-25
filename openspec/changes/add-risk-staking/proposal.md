# add-risk-staking

## Why
Тонкий исполнитель умеет открывать счёт, вести ledger, check-and-reserve и
валидацию, но `CAP-RISK`/`CAP-STAKING` остаются заглушками скелета
(`MinimalRiskGate`/`FlatStakingPolicy` с общими параметрами), `PolicyCertificate`
пока только результат валидации, а не активное ограничение, и нет per-account версий
конфигурации и стопа/старта (`REQ-CONTROL-001…002`). Без этого нельзя честно
исполнять `ADR-0017`/`ADR-0020` (изоляция правил и сертификата на счёт) и
`ADR-0004` (асимметрия изменений).

## What Changes
- `RiskConstitution` — per-account неизменяемая конфигурация с количественными
  лимитами (контракт `design/risk-constitution.schema.json`, значения — параметры
  `Q-0014`, без значений по умолчанию); `RiskPort.decide(intent, RiskContext)` —
  единый гейт для автономного и ручного режима, отказ с типизированным кодом.
- `StakingPolicy` — per-account плагин с дескриптором `(name, version)` и явными
  параметрами (`design/staking-policy-config.schema.json`); `StakingPolicyRegistry`
  разрешает политику по счёту; `StakingContext` только из проекций своего счёта;
  нет политики — ставка не предлагается (`POLICY_NOT_CONFIGURED`).
- `PolicyCertificate`/`PolicyTriple` — канонические типы в `risk`; активная проверка
  `CertificateAdmission` (чужой/устаревший сертификат не допускается; paper не
  требует допуск, live обязан требовать по текущей тройке).
- Независимые append-only версии конфигурации счёта (`Strategy`, `StakingPolicy`,
  `RiskConstitution`, `Detector`): изменение одного счёта не меняет другие, прежние
  версии сохраняются, сертификат аннулируется.
- Стоп/старт счёта и асимметрия `ADR-0004`: стоп и ужесточение мгновенно (стоп
  прекращает новые ордера, отменяет незавершённые, освобождает резерв, matched-позиции
  доживают до расчёта), старт и ослабление — с задержкой `control_change_delay`
  (`Q-0041`); отмена ожидающего ослабления мгновенна; другие счета не затрагиваются.
- `LedgerTransaction`/`LedgerFold`: проекция незавершённых ордеров (`OpenOrder`,
  `openOrders()`) для гейта конституции и стопа.

## Capabilities
### Modified Capabilities
- `risk`: `REQ-RISK-001`, `REQ-RISK-002`, `REQ-RISK-003` — контракт конституции,
  `RiskContext` и активный сертификат.
- `staking`: `REQ-STAKING-001`, `REQ-STAKING-002` — per-account политика и её версии.
- `control`: `REQ-CONTROL-001`, `REQ-CONTROL-002` — append-only версии конфигурации,
  отложенное ослабление/старт, стоп с отменой ордеров и освобождением резерва.

## Impact
- Спецификации: дельты `risk`, `staking`, `control` в этом change.
- Документы: `ADR-0027`, `docs/questions.md` (`Q-0041`), `docs/STATE.md`,
  `docs/05-nfr.md`, сессия 23.
- Код: `risk` (`RiskPort`, `RiskContext`, `AccountRiskGate`, `RiskConstitution`,
  `CertificateAdmission`, перенос `PolicyTriple`/`PolicyCertificate` из `validate`),
  `staking` (`StakingPolicyRegistry`, конфиг/резолвер, `FlatStakingPolicy` без
  дефолта), `control` (версии конфигурации, статус/стоп/старт), `ledger`
  (`OpenOrder`/`openOrders`), `exec` (`OrderReservationService`), миграции
  `risk`/`staking`/`control`, вызовы `ReplayRunner`/`RunValidation`/`SizingStress`.
- Вне среза: `CAP-REPORT` полные метрики, `CAP-INTAKE`/`CAP-CATALOG` (MVP-2), live
  (адаптеров нет, `ADR-0013`), числовые значения `Q-0014`/`Q-0041`, модель
  корреляции `Q-0015`, экспрессы `Q-0021`, частичное исполнение `Q-0020`.
