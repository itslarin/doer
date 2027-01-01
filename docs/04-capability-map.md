---
id: CAPMAP
status: draft
maturity: L1-outlined
updated: 2027-01-01
sources: [DOMAIN, ARCH, RES-01, RES-LEDGER, J-01..J-08, ADR-0017, ADR-0018, ADR-0019, ADR-0022, ADR-0024, ADR-0025, ADR-0026, ADR-0027, ADR-0028, ADR-0029, ADR-0030, ADR-0040, ADR-0047, ADR-0049, ADR-0050, ADR-0051]
open_questions: [Q-0005, Q-0007, Q-0008, Q-0019, Q-0024, Q-0042, Q-0043, Q-0044, Q-0048, Q-0055, Q-0057, Q-0058, Q-0059]
---

# Карта capability

| ID | Отвечает за | Не владеет | Journeys | Статус |
|---|---|---|---|---|
| `CAP-INTAKE` | Publication→Signal, адаптеры источников, дедуп, TTL, эскалация | оценкой, сайзингом, разрешением имён | J-02, J-03 | план: live-приоритет; `Q-0057`, `Q-0059` |
| `CAP-CATALOG` | идентичность Event/Market/Selection, алиасы, venue-specific типы рынков, матчинг; спортивные типы/ключи видов спорта и каталог NBA (`basketball`) | ценами, результатами | J-01, J-02, J-03, J-07 | реализовано (paper/архив) |
| `CAP-FEED` | временные ряды PriceQuote/Result, исторические коэффициенты, нормализация схем, `MarketLinePort`; feed-адаптер баскетбола (`basketball`) | идентичностью, решениями | J-01, J-07 | реализовано (CSV/архив); live-адаптер — план |
| `CAP-STRATEGY` | SignalAssessment, композиция, IntentAssessment, версии стратегий; баскетбольные стратегии (`basketball`) | размером, лимитами | J-01, J-07 | реализовано: `baseline-elo-form`, `totals-poisson-ou25`, `basketball-totals-pace-ou`, заглушки |
| `CAP-STAKING` | StakingPolicy-плагины, размер от Available счёта | лимитами, допуском | J-01, J-07 | реализовано (flat/fixed/lower/upper) |
| `CAP-RISK` | конституция счёта, потолки, `BetDecision`, единый risk-гейт | политиками сайзинга | J-01, J-05, J-06 | реализовано; live-допуск — `Q-0058` |
| `CAP-DETECT` | Detector-плагины, `Observation` | решениями, лимитами | J-01, J-05 | план |
| `CAP-EXEC` | Venue-адаптеры, Order/Fill, отмена, перепроверка цены | размером, лимитами, истиной о деньгах | J-01, J-05 | paper реализован; live-адаптер — план |
| `CAP-LEDGER` | append-only события счёта, проекции Bankroll/Exposure/Available/Reserved/Position по счёту; правила расчёта исходов вида спорта и запись расчёта (`PUSH`, `basketball` FT) | решениями | J-01, J-06, J-08 | реализовано |
| `CAP-VALIDATE` | backtest, OOS, CLV, MC сайзинга, стресс, `PolicyCertificate`; исследовательский слой гипотез; исследовательский консенсусный CLV и paper-прогоны баскетбола (`basketball`, `MVP-0b`) | стратегиями и политиками как объектами | J-07 | реализовано (paper); параллельно, не блокер live |
| `CAP-REPORT` | отчёты, track record Source/Strategy, метрики по счёту, учёт открытий | сырыми данными | J-08 | реализовано |
| `CAP-CONTROL` | версии конфигурации счёта, отложенное ослабление, cold-state, AL × paper/live, стоп, роли/членство, журнал открытий | содержанием стратегий и лимитов | J-04, J-05 | реализовано (paper) |

### Deprecated capability

Вид спорта — измерение, а не capability (`ADR-0050`). Прежние баскетбольные
capability помечены `deprecated`; требования влиты в общие capability.

| ID | Заменено на | Примечание |
|---|---|---|
| `CAP-BASKETBALL` | `CAP-CATALOG`, `CAP-LEDGER` | типы/ключ и каталог NBA → `REQ-CATALOG-008..009`; FT-расчёт и `PUSH` → `REQ-LEDGER-009` (`ADR-0050`) |
| `CAP-BASKETBALL-FEED` | `CAP-FEED` | `REQ-FEED-013..015` (`ADR-0050`) |
| `CAP-BASKETBALL-STRATEGY` | `CAP-STRATEGY` | `REQ-STRATEGY-013..017` (`ADR-0050`) |
| `CAP-BASKETBALL-VALIDATE` | `CAP-VALIDATE` | `REQ-VALIDATE-015..017` (`ADR-0050`) |

Соответствие capability пакетам кода и назначение модулей — `docs/architecture.md`.

## Владение journeys

J-01 → STRATEGY · J-02, J-03 → INTAKE · J-04, J-05 → CONTROL · J-06 → LEDGER ·
J-07 → VALIDATE · J-08 → REPORT.

## Граница изоляции счетов

`Account` — изолированный закрытый банкролл (`ADR-0017`): собственный genesis,
конституция, политика, лимиты, сертификат, track record и отчётность; пополнение
и переводы между счетами невыразимы. Число счетов произвольно; исчерпание одного
останавливает только его. Открытие нового счёта — холодная операция с правом
`ACCOUNT_OPEN` (`ADR-0018`, `ADR-0019`, `ADR-0022`), количественных барьеров нет
(`ADR-0026`); журнал открытий отдельно от касаний. Gate M1,
`PolicyCertificate` и M4 — на счёт (`ADR-0020`).

## Текущий контур

- **Единый исполнитель (paper/архив):** `catalog` → `feed` → `strategy` →
  `staking` → `risk` (единый `AccountRiskGate`) → `exec` (paper) → `ledger` →
  `report`/`control`. `MarketKey` — общий спортивно-нейтральный ключ в
  денежно-рисковом контуре (`ADR-0047`). Спортивные слои кода — подпакеты
  `*.football` и `*.basketball` внутри capability-модулей, общие механизмы —
  в корне модулей (`ADR-0050`, `ADR-0051`).
- **Валидация (`CAP-VALIDATE`):** replay-бэктест, CLV (Shin основной +
  proportional контроль; `ADR-0012`), gate M1 как исследовательская метрика
  (`ADR-0010`, `ADR-0024`), протокол гипотез и append-only реестр
  (`ADR-0040`, `ADR-0042`, `ADR-0044`).
- **Баскетбол `MVP-0b` (`ADR-0047`, `ADR-0050`):** вид спорта — измерение внутри
  общих capability (`catalog`, `feed`, `strategy`, `ledger`, `validate`), а не
  отдельный модуль; только NBA, free/open архив Odds-API.io 2025-26 (CC BY 4.0),
  рынки только FT; исследовательский консенсусный CLV (≥3 букмекеров, не
  Gate M1); `basketball-totals-pace-ou`. H1/четверти — `Q-0055`.
- **Live-контур (`ADR-0049`):** приоритет — live feed линий, `CAP-INTAKE`
  сигналов и live `CAP-EXEC`. Адаптеров live в коде пока нет; площадки/API —
  `Q-0057`, критерии допуска — `Q-0058`, сигналы — `Q-0059`.
- **План:** `CAP-DETECT` — плагины наблюдений.

## Исследование

`docs/research/results-ledger.md`: все проверенные стратегии и кандидаты дали
отрицательный ROI/CLV (футбольный baseline, `totals-poisson-ou25`, движение
линии, баскетбольные стратегии). Найденного края нет; это не блокирует live
(`ADR-0049`) и не ослабляет метрики `ADR-0010`/`ADR-0024`.

## Зафиксированные границы

- Футбольный `MVP-0`: только одиночные ставки, рынки 1X2 и тотал 2.5; рынок и
  лига — размерности стратификации, не ограничения скоупа; азиатский гандикап
  отложен.
- Статистика: страты рынок×лига, cluster bootstrap по событиям, поправка на
  множественное тестирование, PIT-фичи; порядок — калибровка → CLV → ROI.
- Человек не касается денег в рабочем цикле; открытие счёта — вне счётчика
  касаний (`NFR-05`). «Ввод человека = данные» обеспечивается отсутствием
  операций, а не проверками.
