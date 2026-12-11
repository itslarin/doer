---
id: STATE
updated: 2026-12-10
---
# Где мы

**Фаза:** S1 завершена (черновики, ревью не проведено). Следующая — S2.
**Продукт:** автономная система ставок на события. Защита = полнота делегирования.
**Режим:** AL-1 paper. Реальные деньги под gate M1.

## Зрелость артефактов
| Артефакт | Статус | Maturity |
|---|---|---|
| `00-vision.md` | draft | L1-outlined |
| `01-scope.md` | draft | L1-outlined |
| `02-glossary.md` | draft | L1-outlined |
| `03-domain-model.md` | draft | L1-outlined |
| `journeys/J-01…J-08` | draft | L1-outlined |
| `04-capability-map.md` | — | нет |
| `05-nfr.md` | — | нет |
| `openspec/specs/` | пусто | — |

## Capability — кандидаты
`CAP-INTAKE`, `CAP-CATALOG`, `CAP-STRATEGY`, `CAP-STAKING`, `CAP-RISK`,
`CAP-DETECT`, `CAP-EXEC`, `CAP-LEDGER`, `CAP-VALIDATE`, `CAP-REPORT`. Утверждаются на S2.

## Решения-кандидаты
| ID | Суть |
|---|---|
| ADR-0001 | единый risk-гейт для всех режимов |
| ADR-0002 | ввод человека — данные, не команды |
| ADR-0003 | внешний сигнал — гипотеза |
| ADR-0004 | ужесточение мгновенно, ослабление с задержкой |
| ADR-0005 | прибыль на горизонте, оптимизируется ROI |
| ADR-0006 | закрытый конверт; отсутствие события `DEPOSIT` |
| ADR-0007 | StakingPolicy — плагин без ограничений на класс; допуск по сертификату |
| ADR-0008 | Order / Fill / Position + append-only Ledger; путь к lay и cash-out |
| ADR-0009 | механизм вместо запрета: Detector → Policy → Constitution |

## Блокирует S2
**Q-0005** (реалистичный ROI vs цель), **Q-0006** (объём выборки), **Q-0008** (валюта).
Начать S2 с разрешения Q-0005, иначе карта capability строится на непроверенной экономике.

## Следующая сессия — S2
**Цель:** карта capability + NFR.
**Exit:** каждая capability покрывает ≥1 journey; у каждого journey есть владелец;
NFR измеримы; MVP-срез утверждён; Q-0005 закрыт решением о классе площадок и целевом ROI.
